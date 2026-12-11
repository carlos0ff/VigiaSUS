import {
  ChangeDetectionStrategy, Component, DestroyRef, ElementRef, NgZone, afterNextRender, computed, effect, inject, input,
  output, signal, viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import maplibregl from 'maplibre-gl';
import { MalhaGeojson, MapaService } from '../../../services/mapa.service';
import { COR_SEM_DADO, COR_ZERO, Classe, caixaDe, classificar, corDe } from '../../mapa/escala';
import { Formato, formatar } from '../formato';
import { Barra, GraficoBarras } from './grafico-barras';

type Caixa = [number, number, number, number];
/** Mesmo enquadramento do mapa nacional (pages/mapa/mapa.ts). */
const LIMITES_BRASIL: Caixa = [-74.2, -33.9, -28.6, 5.4];
interface Rotulo {
  codigo: number;
  marcador: maplibregl.Marker;
  elemento: HTMLButtonElement;
}

/** Fundo e contornos por tema; no escuro, os mesmos tons do mapa nacional (/app). */
const CORES_TEMA = {
  escuro: { fundo: '#111827', limite: '#d6d3d1', halo: '#0b1120', semDado: COR_SEM_DADO, zero: COR_ZERO },
  claro: { fundo: '#ffffff', limite: '#475569', halo: '#ffffff', semDado: '#e2e8f0', zero: '#f1f5f9' },
};

/**
 * Distribuição geográfica por UF no MapLibre, com a malha oficial do IBGE e a mesma escala
 * do mapa nacional (/app): quantis em azul sequencial e siglas com o valor sobre cada UF.
 * Cada rótulo é um botão (teclado e leitor de tela) que filtra o recorte pela UF.
 * Sem a malha, mostra as UFs em barras em vez de um mapa incompleto.
 */
@Component({
  selector: 'app-mapa-ufs',
  imports: [GraficoBarras],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (estado() === 'erro') {
      <p class="aviso">Malha do IBGE indisponível; as UFs aparecem em lista.</p>
      <app-grafico-barras [itens]="barras()" [formato]="formato()" titulo="Contratos por UF" acao="Filtrar por"
        [selecionada]="selecionada()" [limite]="27" (escolher)="escolher.emit($event)" />
    } @else {
      <div class="moldura" role="group"
        [attr.aria-label]="'Mapa de contratos por UF, por ' + (formato() === 'moeda' ? 'valor' : 'quantidade') + '. Cada sigla filtra pela UF.'">
        <div #container class="mapa"></div>
        @if (estado() === 'carregando') { <div class="carregando" role="status">Carregando a malha do IBGE…</div> }
        @if (dica(); as d) {
          <div class="dica" [style.left.px]="d.x" [style.top.px]="d.y" aria-hidden="true">
            <strong>{{ d.nome }}</strong><span>{{ d.texto }}</span><span>{{ d.contratos }} contratos</span>
          </div>
        }
      </div>
      @if (classes().length) {
        <ul class="legenda" aria-label="Legenda">
          @for (c of classes(); track c.cor) {
            <li><i [style.background]="c.maximo === 0 ? zero() : c.cor"></i>{{ c.maximo === 0 ? 'Nenhum' : faixa(c) }}</li>
          }
        </ul>
      }
    }
  `,
  styles: `
    :host { display: block; }
    .moldura { position: relative; height: 380px; border-radius: 6px; overflow: hidden; border: 1px solid var(--ci-borda); }
    .mapa { position: absolute; inset: 0; }
    .carregando { position: absolute; inset: 0; display: grid; place-items: center; font-size: 12px; color: var(--ci-texto-2); }
    .dica { position: absolute; z-index: 3; display: flex; flex-direction: column; gap: 1px; padding: 6px 9px; pointer-events: none;
      border: 1px solid var(--ci-borda-forte); border-radius: 6px; background: var(--ci-superficie-elevada); box-shadow: var(--ci-sombra);
      font-size: 12px; color: var(--ci-texto-2); white-space: nowrap; transform: translate(12px, -50%); }
    .dica strong { color: var(--ci-texto); font-weight: 600; }
    .dica span:nth-of-type(1) { color: var(--ci-texto); font-variant-numeric: tabular-nums; }
    .legenda { display: flex; flex-wrap: wrap; gap: 4px 12px; margin: 8px 0 0; padding: 0; list-style: none; font-size: 11px;
      color: var(--ci-texto-2); font-variant-numeric: tabular-nums; }
    .legenda li { display: inline-flex; align-items: center; gap: 5px; }
    .legenda i { width: 12px; height: 8px; border-radius: 2px; }
    .aviso { margin: 0 0 8px; font-size: 12px; color: var(--ci-texto-2); }
    :host ::ng-deep button.rotulo-uf { font: inherit; line-height: 1.1; margin: 0; }
    :host ::ng-deep .compacto button.rotulo-uf .rotulo-uf-valor { display: none; }
    :host ::ng-deep button.rotulo-uf.oculto:not(:focus-visible) { opacity: 0; pointer-events: none; }
    :host ::ng-deep button.rotulo-uf:focus-visible { outline: 2px solid var(--ci-foco); outline-offset: 1px; }
    :host ::ng-deep button.rotulo-uf.ativo { border-color: #ffffff; box-shadow: 0 0 0 1px #ffffff; }
  `,
})
export class MapaUfs {
  private servico = inject(MapaService);
  private zona = inject(NgZone);
  private container = viewChild<ElementRef<HTMLDivElement>>('container');

  valores = input.required<{ uf: string; contratos: number; valor: number }[]>();
  formato = input<Formato>('numero');
  selecionada = input<string | null>(null);
  tema = input<'escuro' | 'claro'>('escuro');
  escolher = output<string>();

  estado = signal<'carregando' | 'pronto' | 'erro'>('carregando');
  dica = signal<{ x: number; y: number; nome: string; texto: string; contratos: string } | null>(null);
  private ufs = toSignal(this.servico.ufsBase(), { initialValue: [] });
  private mapa: maplibregl.Map | null = null;
  private malha: MalhaGeojson | null = null;
  private carregado = signal(false);
  private rotulos: Rotulo[] = [];
  private selecionadaId: number | null = null;
  private hoverId: number | null = null;

  private metrica = (v: { contratos: number; valor: number }) => (this.formato() === 'moeda' ? v.valor : v.contratos);
  private porUf = computed(() => new Map(this.valores().map((v) => [v.uf, v])));
  private siglas = computed(() => new Map(this.ufs().map((u) => [u.codigoIbge, u.siglaUf?.toUpperCase() ?? ''])));
  zero = computed(() => CORES_TEMA[this.tema()].zero);
  classes = computed<Classe[]>(() => classificar(this.valores().map(this.metrica)));
  barras = computed<Barra[]>(() =>
    [...this.valores()].sort((a, b) => this.metrica(b) - this.metrica(a)).map((v) => ({
      chave: v.uf, rotulo: v.uf, valor: this.metrica(v), detalhe: v.contratos.toLocaleString('pt-BR') + ' contratos',
    })));

  constructor() {
    const destroy = inject(DestroyRef);
    afterNextRender(() => {
      this.servico.malha('ufs').subscribe((malha) => {
        if (!malha?.features?.length) {
          this.estado.set('erro');
          return;
        }
        this.malha = malha;
        this.criar();
      });
      // O cartão muda de largura com a grade e com a janela: o mapa acompanha e reenquadra o Brasil.
      const observador = new ResizeObserver(() => this.reenquadrar());
      const moldura = this.container()?.nativeElement.parentElement;
      if (moldura) observador.observe(moldura);
      destroy.onDestroy(() => observador.disconnect());
    });
    destroy.onDestroy(() => {
      this.rotulos.forEach((r) => r.marcador.remove());
      this.mapa?.remove();
    });
    // Recolore quando mudam valores, métrica, seleção, tema ou as siglas das UFs.
    effect(() => {
      this.valores(); this.formato(); this.selecionada(); this.tema();
      if (this.carregado() && this.siglas().size) this.aplicar();
    });
  }

  faixa(c: Classe) {
    const de = formatar(c.minimo, this.formato()), ate = formatar(c.maximo, this.formato());
    return de === ate ? de : de + ' – ' + ate;
  }

  private criar() {
    const elemento = this.container()?.nativeElement;
    if (!elemento || !this.malha) return;
    const caixas = this.malha.features.map((f) => caixaDe(f.geometry) as Caixa);
    const cores = CORES_TEMA[this.tema()];
    this.zona.runOutsideAngular(() => {
      const mapa = new maplibregl.Map({
        container: elemento,
        style: { version: 8, sources: {}, layers: [{ id: 'fundo', type: 'background', paint: { 'background-color': cores.fundo } }] },
        bounds: (this.caixaBrasil = LIMITES_BRASIL),
        fitBoundsOptions: { padding: 12 },
        attributionControl: false,
        dragRotate: false,
        pitchWithRotate: false,
        // A rolagem do mouse continua rolando a página; o zoom fica nos botões, no duplo clique e na pinça.
        scrollZoom: false,
        // Sem maxBounds: num cartão largo ele forçaria um zoom maior e cortaria o Brasil em cima e embaixo.
        minZoom: 1.5,
      });
      mapa.touchZoomRotate.disableRotation();
      mapa.addControl(new maplibregl.NavigationControl({ showCompass: false }), 'bottom-right');
      mapa.addControl(new maplibregl.AttributionControl({ customAttribution: 'Malha: IBGE', compact: true }), 'bottom-left');
      mapa.on('load', () => {
        mapa.addSource('ufs', { type: 'geojson', data: this.malha as never, promoteId: 'codarea' });
        mapa.addLayer({
          id: 'ufs-cor', type: 'fill', source: 'ufs',
          paint: {
            'fill-color': ['coalesce', ['feature-state', 'cor'], cores.semDado],
            'fill-opacity': ['case', ['boolean', ['feature-state', 'hover'], false], 0.8, 1],
          },
        });
        mapa.addLayer({
          id: 'ufs-limite', type: 'line', source: 'ufs',
          paint: { 'line-color': cores.limite, 'line-opacity': 0.55, 'line-width': ['interpolate', ['linear'], ['zoom'], 3, 0.6, 7, 1.6] },
        });
        // Seleção como no mapa nacional: halo por baixo e linha branca por cima.
        const selecionada: maplibregl.ExpressionSpecification = ['boolean', ['feature-state', 'selecionado'], false];
        mapa.addLayer({ id: 'uf-destaque-halo', type: 'line', source: 'ufs',
          paint: { 'line-color': cores.halo, 'line-opacity': 0.85, 'line-width': ['case', selecionada, 6, 0] } });
        mapa.addLayer({ id: 'uf-destaque', type: 'line', source: 'ufs',
          paint: { 'line-color': '#ffffff', 'line-width': ['case', selecionada, 2.6, 0] } });
        mapa.on('mousemove', 'ufs-cor', (e) => this.passar(Number(e.features?.[0]?.id), e.point));
        mapa.on('mouseleave', 'ufs-cor', () => this.passar(null));
        mapa.on('click', 'ufs-cor', (e) => this.emitir(Number(e.features?.[0]?.id)));
        this.criarRotulos(caixas);
        mapa.on('zoomend', () => this.arrumarRotulos());
        mapa.on('moveend', () => this.arrumarRotulos());
        this.reenquadrar();
        this.zona.run(() => {
          this.estado.set('pronto');
          this.carregado.set(true);
        });
      });
      this.mapa = mapa;
    });
  }

  private caixaBrasil: Caixa | null = null;

  private reenquadrar() {
    if (!this.mapa || !this.caixaBrasil) return;
    this.mapa.resize();
    this.mapa.fitBounds(this.caixaBrasil, { padding: 16, animate: false });
  }

  /** Rótulos legíveis no cartão: só a sigla em zoom pequeno e, se ainda colidirem, some o da UF menor. */
  private arrumarRotulos() {
    const mapa = this.mapa;
    if (!mapa) return;
    this.container()?.nativeElement.classList.toggle('compacto', mapa.getZoom() < 4.6);
    const valor = (r: Rotulo) => {
      const v = this.porUf().get(this.siglas().get(r.codigo) ?? '');
      return v ? this.metrica(v) : 0;
    };
    const visiveis: DOMRect[] = [];
    for (const r of [...this.rotulos].sort((a, b) => valor(b) - valor(a))) {
      r.elemento.classList.remove('oculto');
      const caixa = r.elemento.getBoundingClientRect();
      const colide = visiveis.some((o) => caixa.left < o.right && caixa.right > o.left && caixa.top < o.bottom && caixa.bottom > o.top);
      if (colide && r.elemento.getAttribute('aria-pressed') !== 'true') r.elemento.classList.add('oculto');
      else visiveis.push(caixa);
    }
  }

  private emitir(codigo: number) {
    const sigla = this.siglas().get(codigo);
    if (sigla) this.zona.run(() => this.escolher.emit(sigla));
  }

  /** Sigla e valor sobre cada UF (estilo .rotulo-uf do mapa nacional), como botões focáveis. */
  private criarRotulos(caixas: Caixa[]) {
    if (!this.mapa || !this.malha) return;
    this.malha.features.forEach((f, i) => {
      const codigo = Number(f.properties.codarea);
      const c = caixas[i];
      const elemento = document.createElement('button');
      elemento.type = 'button';
      elemento.className = 'rotulo-uf';
      const sigla = document.createElement('span');
      sigla.className = 'rotulo-uf-sigla';
      const valor = document.createElement('span');
      valor.className = 'rotulo-uf-valor';
      elemento.append(sigla, valor);
      elemento.addEventListener('click', (ev) => {
        ev.stopPropagation();
        this.emitir(codigo);
      });
      const marcador = new maplibregl.Marker({ element: elemento })
        .setLngLat([(c[0] + c[2]) / 2, (c[1] + c[3]) / 2]).addTo(this.mapa!);
      this.rotulos.push({ codigo, marcador, elemento });
    });
  }

  private passar(id: number | null, ponto?: { x: number; y: number }) {
    if (!this.mapa) return;
    if (this.hoverId != null && this.hoverId !== id) this.mapa.setFeatureState({ source: 'ufs', id: this.hoverId }, { hover: false });
    this.hoverId = id != null && Number.isFinite(id) ? id : null;
    this.mapa.getCanvas().style.cursor = this.hoverId != null ? 'pointer' : '';
    if (this.hoverId == null || !ponto) {
      this.zona.run(() => this.dica.set(null));
      return;
    }
    this.mapa.setFeatureState({ source: 'ufs', id: this.hoverId }, { hover: true });
    const sigla = this.siglas().get(this.hoverId) ?? '';
    const nome = this.ufs().find((u) => u.codigoIbge === this.hoverId)?.nome;
    const v = this.porUf().get(sigla);
    this.zona.run(() => this.dica.set({
      x: ponto.x, y: ponto.y, nome: (nome ? nome + ' · ' : '') + sigla,
      texto: formatar(v ? this.metrica(v) : 0, this.formato(), false),
      contratos: (v?.contratos ?? 0).toLocaleString('pt-BR'),
    }));
  }

  /** Cores no estado de cada feição (sem recarregar a geometria), rótulos e seleção. */
  private aplicar() {
    const mapa = this.mapa;
    if (!mapa || !this.malha || !mapa.getSource('ufs')) return;
    const cores = CORES_TEMA[this.tema()];
    mapa.setPaintProperty('fundo', 'background-color', cores.fundo);
    mapa.setPaintProperty('ufs-cor', 'fill-color', ['coalesce', ['feature-state', 'cor'], cores.semDado]);
    mapa.setPaintProperty('ufs-limite', 'line-color', cores.limite);
    mapa.setPaintProperty('uf-destaque-halo', 'line-color', cores.halo);
    const classes = this.classes();
    for (const f of this.malha.features) {
      const codigo = Number(f.properties.codarea);
      const v = this.porUf().get(this.siglas().get(codigo) ?? '');
      const cor = corDe(v ? this.metrica(v) : null, classes);
      mapa.setFeatureState({ source: 'ufs', id: codigo },
        { cor: cor === COR_ZERO ? cores.zero : cor === COR_SEM_DADO ? cores.semDado : cor });
    }
    for (const r of this.rotulos) {
      const sigla = this.siglas().get(r.codigo) ?? String(r.codigo);
      const v = this.porUf().get(sigla);
      const ativo = sigla === this.selecionada();
      r.elemento.querySelector('.rotulo-uf-sigla')!.textContent = sigla;
      r.elemento.querySelector('.rotulo-uf-valor')!.textContent = v ? formatar(this.metrica(v), this.formato()) : '—';
      r.elemento.setAttribute('aria-label', 'Filtrar por ' + sigla + ': ' + formatar(v ? this.metrica(v) : 0, this.formato(), false) +
        ', ' + (v?.contratos ?? 0).toLocaleString('pt-BR') + ' contratos');
      r.elemento.setAttribute('aria-pressed', String(ativo));
      r.elemento.classList.toggle('ativo', ativo);
    }
    const id = this.selecionada() ? [...this.siglas()].find(([, s]) => s === this.selecionada())?.[0] ?? null : null;
    if (this.selecionadaId != null && this.selecionadaId !== id) mapa.setFeatureState({ source: 'ufs', id: this.selecionadaId }, { selecionado: false });
    if (id != null) mapa.setFeatureState({ source: 'ufs', id }, { selecionado: true });
    this.selecionadaId = id;
    this.arrumarRotulos();
  }
}
