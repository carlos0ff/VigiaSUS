import {
  Component, ElementRef, NgZone, OnDestroy, afterNextRender, computed, inject, signal, viewChild,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { HttpClient } from '@angular/common/http';
import { BlocoFinancasComponent } from './bloco-financas';
import { forkJoin } from 'rxjs';
import maplibregl, { GeoJSONSource, MapGeoJSONFeature } from 'maplibre-gl';
import {
  CamadaMapa, DadosCamada, ItemFiscalizacao, MalhaGeojson, MapaService, PainelMunicipio, PainelUf, ResumoNacional,
} from '../../services/mapa.service';
import { Localidade } from '../../models';
import {
  COR_SEM_DADO, Classe, caixaDe, classificar, corDe, formatar, normalizar, unirCaixas,
} from './escala';

type Caixa = [number, number, number, number];

/** Situação de um município numa camada de cobertura. */
export type SituacaoCobertura = 'sem-coleta' | 'sem-alertas' | 'com-alertas' | 'erro';
/** Duas coberturas: a do monitoramento (indicadores) e a da coleta nacional de contratos do PNCP. */
export type FonteCobertura = 'monitoramento' | 'contratos';
const CORES_COBERTURA: Record<SituacaoCobertura, string> = {
  'sem-coleta': COR_SEM_DADO, 'sem-alertas': '#5b6bff', 'com-alertas': '#fbbf24', 'erro': '#f87171',
};
const ROTULOS_COBERTURA: Record<SituacaoCobertura, string> = {
  'sem-coleta': 'sem coleta', 'sem-alertas': 'coletado sem alertas', 'com-alertas': 'com alertas',
  'erro': 'coletado, análise com erro',
};
const URL_COBERTURA: Record<FonteCobertura, string> = {
  monitoramento: '/api/monitoramento/cobertura/municipios',
  contratos: '/api/intelligence/public/nacional/municipios',
};
type Nivel = 'brasil' | 'regiao' | 'uf' | 'municipio';

/** Resultado da busca por município, UF ou código IBGE. */
interface Encontrado {
  tipo: 'uf' | 'municipio';
  codigo: number;
  rotulo: string;
  detalhe: string;
}

/** Rótulo de UF desenhado sobre o mapa, como na referência. */
interface RotuloUf {
  sigla: string;
  codigo: number;
  centro: [number, number];
  marcador: maplibregl.Marker;
  elemento: HTMLDivElement;
}

const REGIOES = ['Norte', 'Nordeste', 'Centro-Oeste', 'Sudeste', 'Sul'];
const LIMITES_BRASIL: Caixa = [-74.2, -33.9, -28.6, 5.4];

/**
 * Mapa nacional interativo: malha oficial do IBGE com camadas de dados por município.
 *
 * A hierarquia é Brasil → Região → UF → Município. Em escala nacional, um
 * clique leva ao estado; dentro do estado, abre o painel do município. Não há
 * mapa de fundo de terceiros: o país é desenhado só com os limites oficiais,
 * e a cor de cada polígono vem do valor que o backend devolveu para aquele
 * código IBGE.
 *
 * A cor usa a taxa por habitantes sempre que a camada a admite. Pintar
 * contagens absolutas destacaria só as capitais e não diria nada sobre a
 * oferta em cada lugar.
 */
@Component({
  selector: 'app-mapa',
  imports: [RouterLink, BlocoFinancasComponent],
  templateUrl: './mapa.html',
})
export class MapaComponent implements OnDestroy {
  private service = inject(MapaService);
  private zona = inject(NgZone);
  private container = viewChild<ElementRef<HTMLDivElement>>('mapa');

  private mapa: maplibregl.Map | null = null;
  private malhaMunicipios: MalhaGeojson | null = null;
  private caixasMunicipio = new Map<number, Caixa>();
  private caixasUf = new Map<number, Caixa>();
  private rotulosUf: RotuloUf[] = [];
  private hoverId: string | null = null;
  private selecionadoId: string | null = null;
  private ufSelecionadaId: string | null = null;

  carregando = signal(true);
  erro = signal<string | null>(null);

  camadas = signal<CamadaMapa[]>([]);
  camadaAtiva = signal<string>('');
  dados = signal<DadosCamada | null>(null);
  classes = signal<Classe[]>([]);
  resumo = signal<ResumoNacional | null>(null);
  contratosMonitorados = toSignal(this.service.contratosMonitorados(), { initialValue: null });

  municipiosBase = new Map<number, Localidade>();
  ufsBase = signal<Localidade[]>([]);

  nivel = signal<Nivel>('brasil');
  regiaoAtual = signal<string | null>(null);
  ufAtual = signal<Localidade | null>(null);
  municipioAtual = signal<PainelMunicipio | null>(null);
  carregandoPainel = signal(false);
  /** Painel do estado aberto, somando os municípios dele. */
  ufPainel = signal<PainelUf | null>(null);
  carregandoUf = signal(false);
  private pedidoUf = 0;

  dica = signal<{ x: number; y: number; nome: string; detalhe: string; valor: string } | null>(null);

  busca = signal('');
  encontrados = signal<Encontrado[]>([]);

  readonly regioes = REGIOES;
  readonly corSemDado = COR_SEM_DADO;

  // ─── Cobertura ──────────────────────────────────────────────────────────
  private http = inject(HttpClient);
  readonly coresCobertura = CORES_COBERTURA;
  readonly rotulosCobertura = ROTULOS_COBERTURA;
  readonly situacoesCobertura = Object.keys(CORES_COBERTURA) as SituacaoCobertura[];
  /** Camada de cobertura ativa: pinta por situação, e não por valor. */
  cobertura = signal<{ fonte: FonteCobertura; situacoes: Map<string, SituacaoCobertura>; ufs: Map<string, { total: number; coletados: number; comAlertas: number }> } | null>(null);
  contagemCobertura = computed(() => {
    const c = this.cobertura();
    const n: Record<SituacaoCobertura, number> = { 'sem-coleta': 0, 'sem-alertas': 0, 'com-alertas': 0, 'erro': 0 };
    if (c) for (const s of c.situacoes.values()) n[s]++;
    return n;
  });

  mostrarCobertura(fonte: FonteCobertura): void {
    this.camadaAtiva.set('cobertura-' + fonte);
    this.http.get<{ codigo: number; uf: string; situacao: SituacaoCobertura }[]>(URL_COBERTURA[fonte]).subscribe({
      next: lista => {
        const situacoes = new Map<string, SituacaoCobertura>();
        const ufs = new Map<string, { total: number; coletados: number; comAlertas: number }>();
        for (const m of lista) {
          situacoes.set(String(m.codigo), m.situacao);
          const u = ufs.get(m.uf) ?? { total: 0, coletados: 0, comAlertas: 0 };
          u.total++;
          if (m.situacao !== 'sem-coleta') u.coletados++;
          if (m.situacao === 'com-alertas') u.comAlertas++;
          ufs.set(m.uf, u);
        }
        this.dados.set(null);
        this.classes.set([]);
        this.erro.set(null);
        this.cobertura.set({ fonte, situacoes, ufs });
        this.aplicarCores();
      },
      error: () => this.erro.set('O serviço de cobertura não respondeu. Nenhuma situação foi pintada.'),
    });
  }

  camadaInfo = computed(() => this.dados()?.camada ?? this.camadas().find(c => c.codigo === this.camadaAtiva()) ?? null);

  /** Camadas agrupadas por categoria, na ordem em que o backend as devolve. */
  grupos = computed(() => {
    const grupos = new Map<string, CamadaMapa[]>();
    for (const c of this.camadas()) {
      if (!grupos.has(c.categoria)) grupos.set(c.categoria, []);
      grupos.get(c.categoria)!.push(c);
    }
    return [...grupos.entries()].map(([categoria, itens]) => ({ categoria, itens }));
  });

  constructor() {
    afterNextRender(() => this.iniciar());
  }

  ngOnDestroy(): void {
    this.rotulosUf.forEach(r => r.marcador.remove());
    this.mapa?.remove();
  }

  // ─── Inicialização ──────────────────────────────────────────────────────

  private iniciar(): void {
    forkJoin({
      municipios: this.service.malha('municipios'),
      ufs: this.service.malha('ufs'),
      camadas: this.service.camadas(),
      base: this.service.municipiosBase(),
      ufsBase: this.service.ufsBase(),
      resumo: this.service.resumo(),
    }).subscribe(r => {
      // Cards, camadas e busca não dependem da geometria: aparecem mesmo
      // quando só a malha falhou.
      r.base.forEach(m => this.municipiosBase.set(m.codigoIbge, m));
      this.ufsBase.set(r.ufsBase);
      this.camadas.set(r.camadas);
      this.resumo.set(r.resumo);

      if (!r.municipios?.features || !r.ufs?.features) {
        this.erro.set('Não foi possível carregar a malha geográfica do IBGE pelo backend. Nenhum mapa é desenhado no lugar.');
        this.carregando.set(false);
        return;
      }

      this.malhaMunicipios = r.municipios;

      r.municipios.features.forEach(f => this.caixasMunicipio.set(Number(f.properties.codarea), caixaDe(f.geometry)));
      r.ufs.features.forEach(f => this.caixasUf.set(Number(f.properties.codarea), caixaDe(f.geometry)));

      this.zona.runOutsideAngular(() => this.criarMapa(r.municipios!, r.ufs!));

      const primeira = r.camadas.find(c => c.disponivel && c.categoria === 'Unidades de saúde')
        ?? r.camadas.find(c => c.disponivel);
      if (primeira) this.selecionarCamada(primeira);
      this.carregando.set(false);
    });
  }

  private criarMapa(municipios: MalhaGeojson, ufs: MalhaGeojson): void {
    const elemento = this.container()?.nativeElement;
    if (!elemento) return;

    const mapa = new maplibregl.Map({
      container: elemento,
      style: {
        version: 8,
        sources: {},
        layers: [{ id: 'fundo', type: 'background', paint: { 'background-color': '#000000' } }],
      },
      bounds: LIMITES_BRASIL,
      fitBoundsOptions: { padding: 24 },
      attributionControl: false,
      dragRotate: false,
      pitchWithRotate: false,
      maxBounds: [[-90, -45], [-15, 15]],
    });
    mapa.touchZoomRotate.disableRotation();
    mapa.addControl(new maplibregl.NavigationControl({ showCompass: false }), 'bottom-right');
    mapa.addControl(new maplibregl.AttributionControl({ customAttribution: 'Malha: IBGE' }), 'bottom-left');

    mapa.on('load', () => {
      mapa.addSource('municipios', { type: 'geojson', data: municipios as never, promoteId: 'codarea' });
      mapa.addSource('ufs', { type: 'geojson', data: ufs as never, promoteId: 'codarea' });

      mapa.addLayer({
        id: 'municipios-cor', type: 'fill', source: 'municipios',
        paint: {
          'fill-color': ['coalesce', ['feature-state', 'cor'], COR_SEM_DADO],
          'fill-opacity': ['case', ['boolean', ['feature-state', 'hover'], false], 0.75, 1],
        },
      });
      mapa.addLayer({
        id: 'municipios-limite', type: 'line', source: 'municipios',
        paint: { 'line-color': '#000000', 'line-width': ['interpolate', ['linear'], ['zoom'], 3, 0.15, 7, 0.6] },
      });
      mapa.addLayer({
        id: 'ufs-limite', type: 'line', source: 'ufs',
        paint: { 'line-color': '#d4d4d4', 'line-opacity': 0.55, 'line-width': ['interpolate', ['linear'], ['zoom'], 3, 0.6, 7, 1.6] },
      });
      // Destaques em duas camadas: um halo escuro por baixo e a linha branca por
      // cima. Branco é a cor de maior contraste sobre toda a escala azul (do
      // azul-marinho ao azul-claro), e o halo o separa até das classes mais claras.
      const ufSelecionada: maplibregl.ExpressionSpecification = ['boolean', ['feature-state', 'selecionado'], false];
      mapa.addLayer({
        id: 'uf-destaque-halo', type: 'line', source: 'ufs',
        paint: { 'line-color': '#000000', 'line-opacity': 0.85, 'line-width': ['case', ufSelecionada, 6, 0] },
      });
      mapa.addLayer({
        id: 'uf-destaque', type: 'line', source: 'ufs',
        paint: { 'line-color': '#ffffff', 'line-width': ['case', ufSelecionada, 2.6, 0] },
      });
      const municipioSelecionado: maplibregl.ExpressionSpecification = ['boolean', ['feature-state', 'selecionado'], false];
      mapa.addLayer({
        id: 'municipio-destaque-halo', type: 'line', source: 'municipios',
        paint: { 'line-color': '#000000', 'line-opacity': 0.85, 'line-width': ['case', municipioSelecionado, 6, 0] },
      });
      mapa.addLayer({
        id: 'municipio-destaque', type: 'line', source: 'municipios',
        paint: {
          'line-color': '#ffffff',
          'line-width': ['case', municipioSelecionado, 3,
            ['boolean', ['feature-state', 'hover'], false], 1.4, 0],
        },
      });

      this.criarRotulosUf(ufs);
      this.aplicarCores();

      mapa.on('mousemove', 'municipios-cor', e => this.aoPassar(e.features?.[0], e.point));
      mapa.on('mouseleave', 'municipios-cor', () => this.aoSair());
      mapa.on('click', 'municipios-cor', e => this.aoClicar(e.features?.[0]));
    });

    this.mapa = mapa;
  }

  /** Siglas das UFs sobre o mapa, com o valor da camada ativa, como na referência. */
  private criarRotulosUf(ufs: MalhaGeojson): void {
    if (!this.mapa) return;
    const siglas = new Map(this.ufsBase().map(u => [u.codigoIbge, u.siglaUf ?? '']));

    for (const feicao of ufs.features) {
      const codigo = Number(feicao.properties.codarea);
      const caixa = this.caixasUf.get(codigo)!;
      const centro: [number, number] = [(caixa[0] + caixa[2]) / 2, (caixa[1] + caixa[3]) / 2];

      const elemento = document.createElement('div');
      elemento.className = 'rotulo-uf';
      elemento.addEventListener('click', ev => {
        ev.stopPropagation();
        this.zona.run(() => this.irParaUf(codigo));
      });

      const marcador = new maplibregl.Marker({ element: elemento }).setLngLat(centro).addTo(this.mapa);
      this.rotulosUf.push({ sigla: siglas.get(codigo) ?? String(codigo), codigo, centro, marcador, elemento });
    }
  }

  // ─── Camadas ────────────────────────────────────────────────────────────

  selecionarCamada(camada: CamadaMapa): void {
    if (!camada.disponivel) return;
    this.cobertura.set(null);
    this.camadaAtiva.set(camada.codigo);
    this.service.dados(camada.codigo).subscribe(dados => {
      this.dados.set(dados);
      if (!dados) {
        this.erro.set('O backend não devolveu os dados desta camada.');
        return;
      }
      this.erro.set(null);
      const valores = Object.values(dados.municipios).map(p => this.valorDeCor(p, dados));
      this.classes.set(classificar(valores.filter((v): v is number => v !== null)));
      this.aplicarCores();
    });
  }

  /** O que pinta o polígono: a taxa quando a camada a usa, o valor bruto quando não. */
  private valorDeCor(p: { valor: number; taxa: number | null }, dados: DadosCamada): number | null {
    return dados.camada.usaTaxa ? p.taxa : p.valor;
  }

  /** Grava a cor de cada município no estado da feição, sem recarregar a geometria. */
  private aplicarCores(): void {
    const mapa = this.mapa;
    const dados = this.dados();
    if (!mapa || !mapa.getSource('municipios') || !this.malhaMunicipios) return;

    const cobertura = this.cobertura();
    if (cobertura) {
      for (const f of this.malhaMunicipios.features) {
        const id = f.properties.codarea;
        mapa.setFeatureState({ source: 'municipios', id }, { cor: CORES_COBERTURA[cobertura.situacoes.get(id) ?? 'sem-coleta'] });
      }
      this.atualizarRotulosUf();
      return;
    }
    const classes = this.classes();
    for (const f of this.malhaMunicipios.features) {
      const id = f.properties.codarea;
      const ponto = dados?.municipios[id];
      const valor = ponto && dados ? this.valorDeCor(ponto, dados) : null;
      mapa.setFeatureState({ source: 'municipios', id }, { cor: corDe(valor, classes) });
    }
    this.atualizarRotulosUf();
  }

  private atualizarRotulosUf(): void {
    const dados = this.dados();
    const cobertura = this.cobertura();
    for (const r of this.rotulosUf) {
      if (cobertura) {
        // Na cobertura, o estado mostra a fração de municípios coletados.
        const u = cobertura.ufs.get(r.sigla);
        r.elemento.innerHTML = `<span class="rotulo-uf-sigla">${r.sigla}</span>` +
          (u ? `<span class="rotulo-uf-valor">${Math.round((100 * u.coletados) / u.total)}%</span>` : '');
        continue;
      }
      const ponto = dados?.ufs[String(r.codigo)];
      const valor = ponto && dados ? (dados.camada.usaTaxa ? ponto.taxa : ponto.valor) : null;
      r.elemento.innerHTML =
        `<span class="rotulo-uf-sigla">${r.sigla}</span>` +
        (valor !== null && valor !== undefined
          ? `<span class="rotulo-uf-valor">${formatar(valor, dados!.camada.unidadeCor)}</span>`
          : '');
    }
  }

  // ─── Interação ──────────────────────────────────────────────────────────

  private aoPassar(feicao: MapGeoJSONFeature | undefined, ponto: { x: number; y: number }): void {
    if (!feicao || !this.mapa) return;
    const id = String(feicao.id ?? feicao.properties['codarea']);
    this.mapa.getCanvas().style.cursor = 'pointer';

    if (this.hoverId !== id) {
      if (this.hoverId) this.mapa.setFeatureState({ source: 'municipios', id: this.hoverId }, { hover: false });
      this.mapa.setFeatureState({ source: 'municipios', id }, { hover: true });
      this.hoverId = id;
    }

    const base = this.municipiosBase.get(Number(id));
    const dados = this.dados();
    const p = dados?.municipios[id];
    const valor = p && dados ? (dados.camada.usaTaxa ? p.taxa : p.valor) : null;

    const cobertura = this.cobertura();
    this.zona.run(() => this.dica.set({
      x: ponto.x, y: ponto.y,
      nome: base?.nome ?? id,
      detalhe: base ? `${base.siglaUf} · IBGE ${id}` : `IBGE ${id}`,
      valor: cobertura
        ? ROTULOS_COBERTURA[cobertura.situacoes.get(id) ?? 'sem-coleta']
        : valor === null || valor === undefined
        ? 'sem dado no período'
        : `${formatar(valor, dados!.camada.unidadeCor)} ${dados!.camada.unidadeCor ?? ''}`
          + (dados!.camada.usaTaxa && p ? ` · ${formatar(p.valor, dados!.camada.unidade)} no total` : ''),
    }));
  }

  private aoSair(): void {
    if (this.mapa) {
      this.mapa.getCanvas().style.cursor = '';
      if (this.hoverId) this.mapa.setFeatureState({ source: 'municipios', id: this.hoverId }, { hover: false });
    }
    this.hoverId = null;
    this.zona.run(() => this.dica.set(null));
  }

  /** Em escala nacional ou regional, o clique leva ao estado; dentro dele, ao município. */
  private aoClicar(feicao: MapGeoJSONFeature | undefined): void {
    if (!feicao) return;
    const codigo = Number(feicao.id ?? feicao.properties['codarea']);
    const codigoUf = Math.floor(codigo / 100_000);

    this.zona.run(() => {
      if (this.nivel() === 'brasil' || this.nivel() === 'regiao' || this.ufAtual()?.codigoIbge !== codigoUf) {
        this.irParaUf(codigoUf);
      } else {
        this.irParaMunicipio(codigo);
      }
    });
  }

  irParaBrasil(): void {
    this.nivel.set('brasil');
    this.regiaoAtual.set(null);
    this.ufAtual.set(null);
    this.fecharPainel();
    this.fecharUf();
    this.mapa?.fitBounds(LIMITES_BRASIL, { padding: 24, duration: 700 });
  }

  irParaRegiao(regiao: string): void {
    const caixas = this.ufsBase()
      .filter(u => u.regiao === regiao)
      .map(u => this.caixasUf.get(u.codigoIbge))
      .filter((c): c is Caixa => !!c);
    if (!caixas.length) return;

    this.nivel.set('regiao');
    this.regiaoAtual.set(regiao);
    this.ufAtual.set(null);
    this.fecharPainel();
    this.fecharUf();
    this.mapa?.fitBounds(unirCaixas(caixas), { padding: 32, duration: 700 });
  }

  irParaUf(codigoUf: number): void {
    const uf = this.ufsBase().find(u => u.codigoIbge === codigoUf) ?? null;
    const caixa = this.caixasUf.get(codigoUf);
    if (!uf || !caixa) return;

    this.nivel.set('uf');
    this.regiaoAtual.set(uf.regiao);
    this.ufAtual.set(uf);
    this.fecharPainel();
    this.mapa?.fitBounds(caixa, { padding: this.margemComPainel(40), duration: 700 });
    this.carregarUf(codigoUf);
  }

  /** Busca o painel do estado; ignora respostas de cliques anteriores. */
  private carregarUf(codigoUf: number): void {
    this.marcarUf(codigoUf);
    if (this.ufPainel()?.codigoIbge === codigoUf) return;
    const pedido = ++this.pedidoUf;
    this.ufPainel.set(null);
    this.carregandoUf.set(true);
    this.service.uf(codigoUf).subscribe(painel => {
      if (pedido !== this.pedidoUf) return;
      this.ufPainel.set(painel);
      this.carregandoUf.set(false);
    });
  }

  /**
   * Margem do enquadramento descontando o painel de detalhe, que se sobrepõe
   * ao mapa: à direita no desktop, embaixo no celular.
   */
  private margemComPainel(base: number): maplibregl.PaddingOptions {
    const largura = this.container()?.nativeElement.clientWidth ?? 0;
    const altura = this.container()?.nativeElement.clientHeight ?? 0;
    if (window.innerWidth <= 768) {
      return { top: base / 2, left: base / 2, right: base / 2, bottom: Math.min(altura * 0.62, altura - base) };
    }
    return { top: base, bottom: base, left: base, right: Math.min(base + 368, Math.max(base, largura - 200)) };
  }

  /** Destaca o contorno do estado aberto (ou nenhum, com nulo). */
  private marcarUf(codigoUf: number | null): void {
    if (!this.mapa?.getSource('ufs')) return;
    if (this.ufSelecionadaId) this.mapa.setFeatureState({ source: 'ufs', id: this.ufSelecionadaId }, { selecionado: false });
    this.ufSelecionadaId = codigoUf === null ? null : String(codigoUf);
    if (this.ufSelecionadaId) this.mapa.setFeatureState({ source: 'ufs', id: this.ufSelecionadaId }, { selecionado: true });
  }

  fecharUf(): void {
    this.marcarUf(null);
    this.pedidoUf++;
    this.ufPainel.set(null);
    this.carregandoUf.set(false);
  }

  irParaMunicipio(codigo: number): void {
    const base = this.municipiosBase.get(codigo);
    const caixa = this.caixasMunicipio.get(codigo);
    if (!base) return;

    const uf = this.ufsBase().find(u => u.codigoIbge === base.codigoUf) ?? null;
    this.nivel.set('municipio');
    this.regiaoAtual.set(base.regiao);
    this.ufAtual.set(uf);
    if (uf) this.carregarUf(uf.codigoIbge);

    if (this.mapa) {
      if (this.selecionadoId) this.mapa.setFeatureState({ source: 'municipios', id: this.selecionadoId }, { selecionado: false });
      this.selecionadoId = String(codigo);
      this.mapa.setFeatureState({ source: 'municipios', id: this.selecionadoId }, { selecionado: true });
      if (caixa) this.mapa.fitBounds(caixa, { padding: this.margemComPainel(120), maxZoom: 9, duration: 700 });
    }

    this.carregandoPainel.set(true);
    this.municipioAtual.set(null);
    this.fiscalizacao.set([]);
    this.municipioPedido = codigo;
    this.service.municipio(codigo).subscribe(painel => {
      this.municipioAtual.set(painel);
      this.carregandoPainel.set(false);
    });
    this.service.fiscalizacaoMunicipio(codigo).subscribe(itens => {
      if (this.municipioPedido === codigo) this.fiscalizacao.set(itens.filter(i => i.disponivel));
    });
  }

  /** Contratos, sanções e fornecedores do município selecionado (serviço de inteligência). */
  fiscalizacao = signal<ItemFiscalizacao[]>([]);
  private municipioPedido: number | null = null;
  /** Itens ainda sem fonte, sem os que a fiscalização já cobre. */
  indisponiveis(m: PainelMunicipio) {
    const cobertos = new Set(this.fiscalizacao().map(i => i.codigo));
    return m.indisponiveis.filter(p => !cobertos.has(p.codigo));
  }
  formatarFiscal(i: ItemFiscalizacao): string {
    const n = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 1 });
    const base = `${n.format(i.valor)} ${i.unidade.toLowerCase()}`;
    return i.taxa !== null ? `${base} · ${n.format(i.taxa)} por 10 mil hab.` : base;
  }

  fecharPainel(): void {
    if (this.mapa && this.selecionadoId) {
      this.mapa.setFeatureState({ source: 'municipios', id: this.selecionadoId }, { selecionado: false });
    }
    this.selecionadoId = null;
    this.municipioAtual.set(null);
    this.carregandoPainel.set(false);
    if (this.nivel() === 'municipio') this.nivel.set(this.ufAtual() ? 'uf' : 'brasil');
  }

  // ─── Busca ──────────────────────────────────────────────────────────────

  /** Busca local: UFs e municípios já estão carregados para nomear a malha. */
  aoBuscar(texto: string): void {
    this.busca.set(texto);
    const termo = normalizar(texto);
    if (termo.length < 2) {
      this.encontrados.set([]);
      return;
    }

    const resultados: Encontrado[] = [];
    for (const uf of this.ufsBase()) {
      if (normalizar(uf.nome).includes(termo) || normalizar(uf.siglaUf ?? '') === termo) {
        resultados.push({ tipo: 'uf', codigo: uf.codigoIbge, rotulo: uf.nome, detalhe: `Estado · ${uf.siglaUf}` });
      }
    }

    const porCodigo = /^\d{6,7}$/.test(termo);
    for (const m of this.municipiosBase.values()) {
      const casa = porCodigo
        ? String(m.codigoIbge).startsWith(termo)
        : normalizar(m.nome).includes(termo);
      if (casa) {
        resultados.push({
          tipo: 'municipio', codigo: m.codigoIbge, rotulo: m.nome,
          detalhe: `${m.siglaUf} · IBGE ${m.codigoIbge}`,
        });
      }
      if (resultados.length >= 12) break;
    }
    this.encontrados.set(resultados);
  }

  escolher(item: Encontrado): void {
    this.busca.set('');
    this.encontrados.set([]);
    if (item.tipo === 'uf') this.irParaUf(item.codigo);
    else this.irParaMunicipio(item.codigo);
  }

  // ─── Formatação ─────────────────────────────────────────────────────────

  fmt(valor: number | null | undefined, unidade: string | null): string {
    return formatar(valor, unidade);
  }

  fmtNumero(valor: number | null | undefined): string {
    return valor === null || valor === undefined ? '—' : valor.toLocaleString('pt-BR');
  }

  fmtData(iso: string | null): string {
    if (!iso) return '—';
    return new Date(iso).toLocaleString('pt-BR', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });
  }
}
