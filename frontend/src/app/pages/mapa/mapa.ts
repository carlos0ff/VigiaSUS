import {
  Component, ElementRef, NgZone, OnDestroy, afterNextRender, computed, inject, signal, viewChild,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import maplibregl, { GeoJSONSource, MapGeoJSONFeature } from 'maplibre-gl';
import {
  CamadaMapa, DadosCamada, MalhaGeojson, MapaService, PainelMunicipio, ResumoNacional,
} from '../../services/mapa.service';
import { Localidade } from '../../models';
import {
  COR_SEM_DADO, Classe, caixaDe, classificar, corDe, formatar, normalizar, unirCaixas,
} from './escala';

type Caixa = [number, number, number, number];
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
  imports: [RouterLink],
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

  carregando = signal(true);
  erro = signal<string | null>(null);

  camadas = signal<CamadaMapa[]>([]);
  camadaAtiva = signal<string>('');
  dados = signal<DadosCamada | null>(null);
  classes = signal<Classe[]>([]);
  resumo = signal<ResumoNacional | null>(null);

  municipiosBase = new Map<number, Localidade>();
  ufsBase = signal<Localidade[]>([]);

  nivel = signal<Nivel>('brasil');
  regiaoAtual = signal<string | null>(null);
  ufAtual = signal<Localidade | null>(null);
  municipioAtual = signal<PainelMunicipio | null>(null);
  carregandoPainel = signal(false);

  dica = signal<{ x: number; y: number; nome: string; detalhe: string; valor: string } | null>(null);

  busca = signal('');
  encontrados = signal<Encontrado[]>([]);

  readonly regioes = REGIOES;
  readonly corSemDado = COR_SEM_DADO;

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
        layers: [{ id: 'fundo', type: 'background', paint: { 'background-color': '#0b0f17' } }],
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
        paint: { 'line-color': '#0b0f17', 'line-width': ['interpolate', ['linear'], ['zoom'], 3, 0.15, 7, 0.6] },
      });
      mapa.addLayer({
        id: 'ufs-limite', type: 'line', source: 'ufs',
        paint: { 'line-color': '#cbd5e1', 'line-opacity': 0.55, 'line-width': ['interpolate', ['linear'], ['zoom'], 3, 0.6, 7, 1.6] },
      });
      mapa.addLayer({
        id: 'municipio-destaque', type: 'line', source: 'municipios',
        paint: {
          'line-color': '#ffffff',
          'line-width': ['case', ['boolean', ['feature-state', 'selecionado'], false], 2.2,
            ['boolean', ['feature-state', 'hover'], false], 1.2, 0],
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
    for (const r of this.rotulosUf) {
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

    this.zona.run(() => this.dica.set({
      x: ponto.x, y: ponto.y,
      nome: base?.nome ?? id,
      detalhe: base ? `${base.siglaUf} · IBGE ${id}` : `IBGE ${id}`,
      valor: valor === null || valor === undefined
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
    this.mapa?.fitBounds(caixa, { padding: 40, duration: 700 });
  }

  irParaMunicipio(codigo: number): void {
    const base = this.municipiosBase.get(codigo);
    const caixa = this.caixasMunicipio.get(codigo);
    if (!base) return;

    const uf = this.ufsBase().find(u => u.codigoIbge === base.codigoUf) ?? null;
    this.nivel.set('municipio');
    this.regiaoAtual.set(base.regiao);
    this.ufAtual.set(uf);

    if (this.mapa) {
      if (this.selecionadoId) this.mapa.setFeatureState({ source: 'municipios', id: this.selecionadoId }, { selecionado: false });
      this.selecionadoId = String(codigo);
      this.mapa.setFeatureState({ source: 'municipios', id: this.selecionadoId }, { selecionado: true });
      if (caixa) this.mapa.fitBounds(caixa, { padding: 120, maxZoom: 9, duration: 700 });
    }

    this.carregandoPainel.set(true);
    this.municipioAtual.set(null);
    this.service.municipio(codigo).subscribe(painel => {
      this.municipioAtual.set(painel);
      this.carregandoPainel.set(false);
    });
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
