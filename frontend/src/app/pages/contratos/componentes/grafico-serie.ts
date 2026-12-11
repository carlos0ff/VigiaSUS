import {
  ChangeDetectionStrategy, Component, DestroyRef, ElementRef, afterNextRender, computed, inject, input, signal,
} from '@angular/core';
import { Formato, formatar, mesCurto, mesLongo } from '../formato';

export interface Serie {
  id: string;
  nome: string;
  /** Cor da linha (variável CSS). */
  cor: string;
  tracejada?: boolean;
}

export interface PontoSerie {
  mes: string;
  valores: Record<string, number>;
}

const ALTURA = 200;
const MARGEM = { topo: 12, direita: 12, base: 24, esquerda: 56 };

/**
 * Série mensal em linhas (um eixo só), com cruz de leitura e tooltip ao passar o ponteiro
 * ou navegar pelo teclado (setas). Legenda sempre visível para mais de uma série.
 */
@Component({
  selector: 'app-grafico-serie',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (series().length > 1) {
      <ul class="legenda" aria-label="Legenda">
        @for (s of series(); track s.id) {
          <li><span class="amostra" [class.tracejada]="s.tracejada" [style.border-color]="s.cor"></span>{{ s.nome }}</li>
        }
      </ul>
    }
    @if (pontos().length > 1) {
      <div class="area" tabindex="0" role="img" [attr.aria-label]="descricao()"
        (pointermove)="mover($event)" (pointerleave)="ativo.set(null)" (keydown)="tecla($event)" (blur)="ativo.set(null)">
        <svg [attr.width]="largura()" [attr.height]="altura" aria-hidden="true">
          @for (t of escalaY().marcas; track t.valor) {
            <line class="grade" [attr.x1]="margem.esquerda" [attr.x2]="largura() - margem.direita" [attr.y1]="t.y" [attr.y2]="t.y" />
            <text class="eixo" [attr.x]="margem.esquerda - 8" [attr.y]="t.y + 4" text-anchor="end">{{ t.texto }}</text>
          }
          @for (r of rotulosX(); track r.i) {
            <text class="eixo" [attr.x]="r.x" [attr.y]="altura - 6" text-anchor="middle">{{ r.texto }}</text>
          }
          @for (l of linhas(); track l.serie.id) {
            <path class="linha" [attr.d]="l.d" [attr.stroke]="l.serie.cor" [attr.stroke-dasharray]="l.serie.tracejada ? '5 4' : null" />
          }
          @if (leitura(); as a) {
            <line class="cruz" [attr.x1]="a.x" [attr.x2]="a.x" [attr.y1]="margem.topo" [attr.y2]="altura - margem.base" />
            @for (v of a.valores; track v.serie.id) {
              <circle [attr.cx]="a.x" [attr.cy]="v.y" r="4" [attr.fill]="v.serie.cor" class="marcador" />
            }
          }
        </svg>
        @if (leitura(); as a) {
          <div class="tooltip" role="presentation" [style.left.px]="a.xTooltip">
            <strong>{{ a.titulo }}</strong>
            @for (v of a.valores; track v.serie.id) {
              <span><i [style.background]="v.serie.cor"></i>{{ v.serie.nome }}<b>{{ v.texto }}</b></span>
            }
          </div>
        }
      </div>
      <p class="sr-only" aria-live="polite">{{ leitura()?.anuncio || '' }}</p>
    } @else {
      <p class="vazio">{{ pontos().length ? 'Só um mês no recorte: amplie o período para ver a evolução.' : 'Nenhum dado no recorte.' }}</p>
    }
  `,
  styles: `
    :host { display: block; min-width: 0; }
    .legenda { display: flex; flex-wrap: wrap; gap: 4px 14px; list-style: none; margin: 0 0 6px; padding: 0; font-size: 12px; color: var(--ci-texto-2); }
    .legenda li { display: inline-flex; align-items: center; gap: 6px; }
    .amostra { width: 16px; border-top: 2px solid; }
    .amostra.tracejada { border-top-style: dashed; }
    .area { position: relative; outline: none; border-radius: 6px; touch-action: pan-y; }
    .area:focus-visible { box-shadow: 0 0 0 2px var(--ci-foco); }
    svg { display: block; overflow: visible; }
    .grade { stroke: var(--ci-grade); stroke-width: 1; }
    .eixo { fill: var(--ci-texto-3); font-size: 11px; font-variant-numeric: tabular-nums; }
    .linha { fill: none; stroke-width: 2; stroke-linejoin: round; stroke-linecap: round; }
    .cruz { stroke: var(--ci-texto-3); stroke-width: 1; stroke-dasharray: 2 3; }
    .marcador { stroke: var(--ci-superficie); stroke-width: 2; }
    .tooltip { position: absolute; top: 4px; z-index: 2; display: flex; flex-direction: column; gap: 2px; min-width: 168px;
      padding: 8px 10px; border-radius: 6px; border: 1px solid var(--ci-borda-forte); background: var(--ci-superficie-elevada);
      box-shadow: var(--ci-sombra); font-size: 12px; color: var(--ci-texto-2); pointer-events: none; }
    .tooltip strong { color: var(--ci-texto); font-weight: 600; margin-bottom: 2px; }
    .tooltip span { display: flex; align-items: center; gap: 6px; }
    .tooltip i { width: 8px; height: 8px; border-radius: 2px; }
    .tooltip b { margin-left: auto; padding-left: 12px; color: var(--ci-texto); font-weight: 500; font-variant-numeric: tabular-nums; }
    .vazio { margin: 0; padding: 24px 0; font-size: 12px; color: var(--ci-texto-2); }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
  `,
})
export class GraficoSerie {
  private elemento = inject(ElementRef<HTMLElement>);
  series = input.required<Serie[]>();
  pontos = input.required<PontoSerie[]>();
  formato = input<Formato>('moeda');
  titulo = input('Evolução mensal');

  readonly altura = ALTURA;
  readonly margem = MARGEM;
  largura = signal(600);
  ativo = signal<number | null>(null);

  constructor() {
    const destroy = inject(DestroyRef);
    afterNextRender(() => {
      const observador = new ResizeObserver(([e]) => this.largura.set(Math.max(280, Math.floor(e.contentRect.width))));
      observador.observe(this.elemento.nativeElement);
      destroy.onDestroy(() => observador.disconnect());
    });
  }

  private x = computed(() => {
    const n = this.pontos().length, w = this.largura();
    const util = w - MARGEM.esquerda - MARGEM.direita;
    return (i: number) => MARGEM.esquerda + (n > 1 ? (i * util) / (n - 1) : util / 2);
  });

  escalaY = computed(() => {
    const valores = this.pontos().flatMap((p) => this.series().map((s) => p.valores[s.id] ?? 0));
    const maximo = Math.max(1, ...valores);
    // Passo "redondo" para 4 linhas de grade.
    const bruto = maximo / 4, potencia = 10 ** Math.floor(Math.log10(bruto));
    const passo = [1, 2, 2.5, 5, 10].map((m) => m * potencia).find((p) => p >= bruto) ?? bruto;
    const topo = passo * Math.ceil(maximo / passo);
    const util = ALTURA - MARGEM.topo - MARGEM.base;
    const y = (v: number) => MARGEM.topo + util - (v / topo) * util;
    const marcas = [];
    for (let v = 0; v <= topo + passo / 2; v += passo) marcas.push({ valor: v, y: y(v), texto: formatar(v, this.formato()) });
    return { y, marcas };
  });

  linhas = computed(() => {
    const x = this.x(), { y } = this.escalaY();
    return this.series().map((serie) => ({
      serie,
      d: this.pontos().map((p, i) => (i ? 'L' : 'M') + x(i).toFixed(1) + ' ' + y(p.valores[serie.id] ?? 0).toFixed(1)).join(' '),
    }));
  });

  rotulosX = computed(() => {
    const n = this.pontos().length, x = this.x();
    const cabem = Math.max(2, Math.floor((this.largura() - MARGEM.esquerda) / 56));
    const passo = Math.max(1, Math.ceil(n / cabem));
    return this.pontos()
      .map((p, i) => ({ i, x: x(i), texto: mesCurto(p.mes) }))
      .filter((r) => (n - 1 - r.i) % passo === 0);
  });

  leitura = computed(() => {
    const i = this.ativo();
    const p = i == null ? null : this.pontos()[i];
    if (!p || i == null) return null;
    const x = this.x()(i), { y } = this.escalaY();
    const valores = this.series().map((serie) => ({
      serie, y: y(p.valores[serie.id] ?? 0), texto: formatar(p.valores[serie.id] ?? 0, this.formato(), false),
    }));
    const titulo = mesLongo(p.mes);
    return {
      x, valores, titulo,
      xTooltip: x + 184 > this.largura() ? x - 184 : x + 12,
      anuncio: titulo + ': ' + valores.map((v) => v.serie.nome + ' ' + v.texto).join('; '),
    };
  });

  descricao = computed(() => {
    const p = this.pontos();
    if (!p.length) return this.titulo();
    return this.titulo() + ', ' + mesLongo(p[0].mes) + ' a ' + mesLongo(p[p.length - 1].mes) +
      '. Use as setas para ler cada mês.';
  });

  mover(evento: PointerEvent) {
    const n = this.pontos().length;
    if (n < 2) return;
    const caixa = (evento.currentTarget as HTMLElement).getBoundingClientRect();
    const util = this.largura() - MARGEM.esquerda - MARGEM.direita;
    const i = Math.round(((evento.clientX - caixa.left - MARGEM.esquerda) / util) * (n - 1));
    this.ativo.set(Math.max(0, Math.min(n - 1, i)));
  }

  tecla(evento: KeyboardEvent) {
    const n = this.pontos().length, atual = this.ativo();
    const passos: Record<string, number> = { ArrowRight: 1, ArrowLeft: -1 };
    if (evento.key in passos) {
      evento.preventDefault();
      this.ativo.set(Math.max(0, Math.min(n - 1, (atual ?? (evento.key === 'ArrowLeft' ? n : -1)) + passos[evento.key])));
    } else if (evento.key === 'Home' || evento.key === 'End') {
      evento.preventDefault();
      this.ativo.set(evento.key === 'Home' ? 0 : n - 1);
    } else if (evento.key === 'Escape') {
      this.ativo.set(null);
    }
  }
}
