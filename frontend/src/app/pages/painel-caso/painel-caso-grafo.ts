import { Component, ElementRef, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { NgStyle } from '@angular/common';
import { CasoStore, Sancao } from './caso.store';
import { Entidade, Indicio, Nivel, TipoEntidade, formatarDocumento, nomeFonte } from './caso-dados';
import { caixaDosPontos, posicionar } from './layout-grafo';

type Aba = 'insights' | 'detalhe';
type Natureza = 'registrado' | 'indicio';

const NIVEIS: Nivel[] = [0, 1, 2, 3, 4];

export const COR_NIVEL: Record<Nivel, string> = {
  0: '#5b6bff', 1: '#5b6bff', 2: '#8b97ff', 3: '#a78bfa', 4: '#a3a3a3',
};

export const TIPO: Record<TipoEntidade, { rotulo: string; cor: string }> = {
  orgao: { rotulo: 'Órgão', cor: '#5b6bff' },
  contrato: { rotulo: 'Contrato', cor: '#818cf8' },
  empresa: { rotulo: 'Fornecedor (empresa)', cor: '#a78bfa' },
  pessoa: { rotulo: 'Fornecedor (pessoa física)', cor: '#bfdbfe' },
  registro: { rotulo: 'Registro', cor: '#a3a3a3' },
};

const NATUREZA: Record<Natureza, { rotulo: string; cor: string; traco: string | null }> = {
  registrado: { rotulo: 'Vínculo registrado na fonte', cor: '#78716c', traco: null },
  indicio: { rotulo: 'Envolvido em indício', cor: '#facc15', traco: '6 4' },
};

/** Cor da confiança declarada pela regra do servidor. */
const COR_CONFIANCA: Record<string, string> = { alto: '#facc15', alta: '#facc15', moderado: '#a78bfa', moderada: '#a78bfa', baixo: '#a3a3a3', baixa: '#a3a3a3' };

interface Caixa { x: number; y: number; w: number; h: number; }

/**
 * Grafo de vínculos, indícios e detalhe da investigação aberta.
 *
 * Mesmo desenho da antiga tela de exemplo. Nós e ligações vêm do grafo que o
 * servidor monta a partir dos registros oficiais; os indícios são os alertas
 * das regras do servidor, sempre apresentados como hipótese para verificação.
 */
@Component({
  selector: 'app-painel-caso-grafo',
  imports: [NgStyle],
  templateUrl: './painel-caso-grafo.html',
})
export class PainelCasoGrafoComponent {
  store = inject(CasoStore);

  readonly corNivel = COR_NIVEL;
  readonly tipo = TIPO;
  readonly natureza = NATUREZA;
  readonly naturezas = Object.keys(NATUREZA) as Natureza[];
  readonly nomeFonte = nomeFonte;
  readonly formatarDocumento = formatarDocumento;

  private svg = viewChild<ElementRef<SVGSVGElement>>('svg');
  private arraste: { x: number; y: number; caixa: Caixa; moveu: boolean } | null = null;
  private acabouDeArrastar = false;

  aba = signal<Aba>('insights');
  filtro = signal<string>('todos');
  niveisVisiveis = signal<Set<Nivel>>(new Set(NIVEIS));
  selecionada = signal<string | null>(null);
  indicioAberto = signal<string | null>(null);
  emFoco = signal<string | null>(null);

  sancoes = signal<Sancao[] | null>(null);
  carregandoSancoes = signal(false);

  private entidades = computed(() => this.store.caso()?.entidades ?? []);
  private conexoes = computed(() => this.store.caso()?.conexoes ?? []);
  indicios = computed(() => this.store.caso()?.indicios ?? []);
  private porId = computed(() => new Map(this.entidades().map(e => [e.id, e])));

  private posicoes = computed(() => posicionar(this.entidades(), this.conexoes()));
  /** Enquadramento inicial, com folga à esquerda para a legenda não cobrir nós. */
  private caixaInicial = computed<Caixa>(() => {
    const c = caixaDosPontos([...this.posicoes().values()], 90);
    return { x: c.x - 170, y: c.y, w: c.w + 170, h: c.h };
  });
  caixa = signal<Caixa>({ x: -300, y: -300, w: 600, h: 600 });

  private grau = computed(() => this.conexoes().reduce((m, c) => {
    m.set(c.origem, (m.get(c.origem) ?? 0) + 1);
    m.set(c.destino, (m.get(c.destino) ?? 0) + 1);
    return m;
  }, new Map<string, number>()));

  /** Níveis que existem nesta investigação. */
  niveis = computed(() => NIVEIS.filter(n => this.entidades().some(e => e.nivel === n)));
  tiposLegenda = computed(() => (Object.keys(TIPO) as TipoEntidade[]).filter(t => this.entidades().some(e => e.tipo === t)));

  constructor() {
    // Nova investigação: reenquadra e limpa a seleção.
    effect(() => {
      const inicial = this.caixaInicial();
      untracked(() => {
        this.caixa.set({ ...inicial });
        this.niveisVisiveis.set(new Set(NIVEIS));
        this.selecionada.set(this.entidades().find(e => e.nivel === 0)?.id ?? null);
        this.indicioAberto.set(null);
        this.aba.set('insights');
      });
    });
  }

  viewBox = computed(() => {
    const c = this.caixa();
    return `${c.x} ${c.y} ${c.w} ${c.h}`;
  });

  nos = computed(() => {
    const visiveis = this.niveisVisiveis();
    const pos = this.posicoes();
    return this.entidades()
      .filter(e => visiveis.has(e.nivel))
      .map(e => ({
        ...e, ...pos.get(e.id)!, rotulo: abreviar(e.nome),
        raio: e.nivel === 0 ? 20 : Math.min(14, 6 + (this.grau().get(e.id) ?? 1) * 1.5),
      }));
  });

  arestas = computed(() => {
    const ids = new Set(this.nos().map(n => n.id));
    const pos = this.posicoes();
    return this.conexoes()
      .filter(c => ids.has(c.origem) && ids.has(c.destino))
      .map(c => {
        const a = pos.get(c.origem)!;
        const b = pos.get(c.destino)!;
        const natureza: Natureza = c.emIndicio ? 'indicio' : 'registrado';
        const nat = NATUREZA[natureza];
        const dx = b.x - a.x, dy = b.y - a.y, d = Math.max(Math.hypot(dx, dy), 1);
        const recuo = (this.porId().get(c.destino)?.nivel === 0 ? 22 : 14) + 4;
        const angulo = Math.atan2(dy, dx) * 180 / Math.PI;
        return {
          ...c, cor: nat.cor, traco: nat.traco, natureza,
          x1: a.x, y1: a.y, x2: b.x - (dx / d) * recuo, y2: b.y - (dy / d) * recuo,
          mx: (a.x + b.x) / 2, my: (a.y + b.y) / 2,
          angulo: angulo > 90 || angulo < -90 ? angulo + 180 : angulo,
        };
      });
  });

  destaque = computed<Set<string> | null>(() => {
    const foco = this.emFoco();
    if (foco) return this.vizinhanca(foco);
    const aberto = this.indicios().find(i => i.id === this.indicioAberto());
    if (this.aba() === 'insights') return aberto ? new Set(aberto.entidades) : null;
    const sel = this.selecionada();
    return sel ? this.vizinhanca(sel) : null;
  });

  ativo(id: string): boolean {
    const d = this.destaque();
    return d === null || d.has(id);
  }

  ligacaoEmFoco(origem: string, destino: string): boolean {
    const d = this.destaque();
    return d !== null && d.has(origem) && d.has(destino);
  }

  private vizinhanca(id: string): Set<string> {
    const vizinhos = this.conexoes()
      .filter(c => c.origem === id || c.destino === id)
      .flatMap(c => [c.origem, c.destino]);
    return new Set([id, ...vizinhos]);
  }

  // ─── Indícios ─────────────────────────────────────────────────────────────

  /** Filtros por grau de confiança, só os que existem nos indícios. */
  filtros = computed(() => ['todos', ...new Set(this.indicios().map(i => i.confianca))]);

  contagem(f: string): number {
    return f === 'todos' ? this.indicios().length : this.indicios().filter(i => i.confianca === f).length;
  }

  indiciosFiltrados = computed(() => {
    const f = this.filtro();
    return this.indicios().filter(i => f === 'todos' || i.confianca === f);
  });

  valorIndicios = computed(() => this.indicios().reduce((s, i) => s + (i.valor ?? 0), 0));

  corConfianca(c: string): string {
    return COR_CONFIANCA[c] ?? '#a3a3a3';
  }

  rotuloFiltro(f: string): string {
    return f === 'todos' ? 'Todos' : 'Confiança ' + f;
  }

  // ─── Detalhe ──────────────────────────────────────────────────────────────

  atual = computed<Entidade | undefined>(() => {
    const id = this.selecionada();
    return id ? this.porId().get(id) : undefined;
  });

  indiciosDaAtual = computed<Indicio[]>(() => {
    const id = this.selecionada();
    return id ? this.indicios().filter(i => i.entidades.includes(id)) : [];
  });

  conexoesDaAtual = computed(() => {
    const id = this.selecionada();
    if (!id) return [];
    return this.conexoes()
      .filter(c => c.origem === id || c.destino === id)
      .map(c => ({ relacao: c.relacao, outra: this.porId().get(c.origem === id ? c.destino : c.origem)! }))
      .filter(c => c.outra);
  });

  evidencia(id?: string) {
    return id ? this.store.caso()?.evidencias.get(id) : undefined;
  }

  abrirEntidade(id: string): void {
    this.selecionada.set(id);
    this.aba.set('detalhe');
    this.sancoes.set(null);
    const e = this.porId().get(id);
    // Fornecedor com CNPJ: confere os cadastros oficiais de sanções.
    if (e?.tipo === 'empresa' && /^\d{14}$/.test(e.id)) {
      this.carregandoSancoes.set(true);
      this.store.sancoes(e.id).then(r => {
        if (this.selecionada() === id) {
          this.sancoes.set(r);
          this.carregandoSancoes.set(false);
        }
      });
    }
  }

  alternarIndicio(id: string): void {
    this.indicioAberto.set(this.indicioAberto() === id ? null : id);
  }

  // ─── Navegação no grafo ───────────────────────────────────────────────────

  alternarNivel(n: Nivel): void {
    const s = new Set(this.niveisVisiveis());
    if (s.has(n)) s.delete(n); else s.add(n);
    this.niveisVisiveis.set(s);
  }

  aproximar(fator: number, foco?: { x: number; y: number }): void {
    const c = this.caixa();
    const base = this.caixaInicial();
    const w = Math.min(base.w * 3, Math.max(base.w / 6, c.w / fator));
    const k = w / c.w;
    const f = foco ?? { x: c.x + c.w / 2, y: c.y + c.h / 2 };
    this.caixa.set({ x: f.x - (f.x - c.x) * k, y: f.y - (f.y - c.y) * k, w, h: c.h * k });
  }

  ajustar(): void {
    this.caixa.set({ ...this.caixaInicial() });
    this.niveisVisiveis.set(new Set(NIVEIS));
  }

  aoRolar(ev: WheelEvent): void {
    ev.preventDefault();
    this.aproximar(ev.deltaY < 0 ? 1.15 : 1 / 1.15, this.paraGrafo(ev.clientX, ev.clientY));
  }

  iniciarArraste(ev: PointerEvent): void {
    if (ev.button !== 0) return;
    this.arraste = { x: ev.clientX, y: ev.clientY, caixa: this.caixa(), moveu: false };
  }

  arrastar(ev: PointerEvent): void {
    const a = this.arraste;
    const el = this.svg()?.nativeElement;
    if (!a || !el) return;
    const dx = ev.clientX - a.x, dy = ev.clientY - a.y;
    if (!a.moveu && Math.hypot(dx, dy) < 4) return;
    if (!a.moveu) el.setPointerCapture(ev.pointerId);
    a.moveu = true;
    const escala = Math.max(a.caixa.w / el.clientWidth, a.caixa.h / el.clientHeight);
    this.caixa.set({ ...a.caixa, x: a.caixa.x - dx * escala, y: a.caixa.y - dy * escala });
  }

  terminarArraste(): void {
    const a = this.arraste;
    this.arraste = null;
    if (a?.moveu) this.acabouDeArrastar = true;
    setTimeout(() => (this.acabouDeArrastar = false));
  }

  clicarNo(id: string): void {
    if (this.acabouDeArrastar) return;
    this.abrirEntidade(id);
  }

  private paraGrafo(cx: number, cy: number): { x: number; y: number } | undefined {
    const el = this.svg()?.nativeElement;
    const m = el?.getScreenCTM();
    if (!el || !m) return undefined;
    const p = new DOMPoint(cx, cy).matrixTransform(m.inverse());
    return { x: p.x, y: p.y };
  }

  losango(r: number): string {
    return `0,${-r} ${r},0 0,${r} ${-r},0`;
  }

  selo(cor: string): Record<string, string> {
    return { color: cor, background: cor + '1a', border: `1px solid ${cor}55` };
  }

  reais(valor: number | string | null | undefined): string {
    const n = typeof valor === 'string' ? Number(valor) : valor;
    if (n === null || n === undefined || !Number.isFinite(n)) return '—';
    return n.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' });
  }

  valorCurto(valor: number): string {
    if (valor >= 1_000_000) return 'R$ ' + (valor / 1_000_000).toLocaleString('pt-BR', { maximumFractionDigits: 1 }) + ' mi';
    if (valor >= 1_000) return 'R$ ' + (valor / 1_000).toLocaleString('pt-BR', { maximumFractionDigits: 0 }) + ' mil';
    return this.reais(valor);
  }

  data(iso?: string | null): string {
    if (!iso) return '—';
    const [a, m, d] = iso.slice(0, 10).split('-');
    return d ? `${d}/${m}/${a}` : iso;
  }

  dataHora(segundos?: number): string {
    return segundos ? new Date(segundos * 1000).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' }) : '—';
  }
}

function abreviar(nome: string): string {
  return nome.length > 22 ? nome.slice(0, 21) + '…' : nome;
}
