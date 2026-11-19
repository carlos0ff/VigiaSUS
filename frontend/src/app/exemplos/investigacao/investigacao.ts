import { Component, ElementRef, computed, signal, viewChild } from '@angular/core';
import { NgStyle } from '@angular/common';
import {
  CONEXOES_EXEMPLO, ENTIDADES_EXEMPLO, Entidade, INSIGHTS_EXEMPLO, Insight, Natureza, Nivel, Severidade,
  TipoEntidade,
} from '../dados-exemplo';
import { COR_NIVEL, SEVERIDADE, TIPO, entidade, selo, valorCurto } from '../apresentacao';
import { caixaDosPontos, posicionar } from './layout-grafo';

type Aba = 'insights' | 'detalhe';
type Filtro = 'todos' | Severidade;

const NIVEIS: Nivel[] = [0, 1, 2, 3, 4];

/** Cor e traço de cada natureza de vínculo, como na legenda do grafo original. */
export const NATUREZA: Record<Natureza, { rotulo: string; cor: string; traco: string | null }> = {
  legitimo: { rotulo: 'Fluxo comum', cor: '#78716c', traco: null },
  suspeito: { rotulo: 'Contrato suspeito', cor: '#a78bfa', traco: '6 4' },
  desvio: { rotulo: 'Desvio de finalidade', cor: '#facc15', traco: null },
};

interface Caixa { x: number; y: number; w: number; h: number; }

/**
 * Investigação de exemplo: grafo de vínculos em volta de um alvo fictício,
 * lista de insights por severidade e o detalhe da entidade escolhida.
 */
@Component({
  selector: 'app-exemplo-investigacao',
  imports: [NgStyle],
  templateUrl: './investigacao.html',
})
export class ExemploInvestigacaoComponent {
  readonly niveis = NIVEIS;
  readonly corNivel = COR_NIVEL;
  readonly severidade = SEVERIDADE;
  readonly tipo = TIPO;
  readonly selo = selo;
  readonly valorCurto = valorCurto;
  readonly entidade = entidade;

  readonly natureza = NATUREZA;
  readonly naturezas = Object.keys(NATUREZA) as Natureza[];
  readonly tiposLegenda = Object.keys(TIPO) as TipoEntidade[];

  private posicoes = posicionar(ENTIDADES_EXEMPLO, CONEXOES_EXEMPLO);
  /** Enquadramento inicial, com folga à esquerda para a legenda não cobrir nós. */
  private caixaInicial: Caixa = (() => {
    const c = caixaDosPontos([...this.posicoes.values()], 90);
    return { x: c.x - 170, y: c.y, w: c.w + 170, h: c.h };
  })();
  private svg = viewChild<ElementRef<SVGSVGElement>>('svg');
  private arraste: { x: number; y: number; caixa: Caixa; moveu: boolean } | null = null;

  /** Grau de cada entidade, para o tamanho do nó. */
  private grau = CONEXOES_EXEMPLO.reduce((m, c) => {
    m.set(c.origem, (m.get(c.origem) ?? 0) + 1);
    m.set(c.destino, (m.get(c.destino) ?? 0) + 1);
    return m;
  }, new Map<string, number>());

  aba = signal<Aba>('insights');
  filtro = signal<Filtro>('todos');
  niveisVisiveis = signal<Set<Nivel>>(new Set(NIVEIS));
  caixa = signal<Caixa>({ ...this.caixaInicial });
  selecionada = signal<string>(ENTIDADES_EXEMPLO[0].id);
  insightAberto = signal<string | null>(null);
  /** Nó sob o cursor: realça a vizinhança dele enquanto o mouse estiver em cima. */
  emFoco = signal<string | null>(null);

  viewBox = computed(() => {
    const c = this.caixa();
    return `${c.x} ${c.y} ${c.w} ${c.h}`;
  });

  nos = computed(() => {
    const visiveis = this.niveisVisiveis();
    return ENTIDADES_EXEMPLO
      .filter(e => visiveis.has(e.nivel))
      .map(e => ({
        ...e, ...this.posicoes.get(e.id)!, rotulo: abreviar(e.nome),
        raio: e.nivel === 0 ? 20 : Math.min(14, 6 + (this.grau.get(e.id) ?? 1) * 1.5),
      }));
  });

  arestas = computed(() => {
    const ids = new Set(this.nos().map(n => n.id));
    return CONEXOES_EXEMPLO
      .filter(c => ids.has(c.origem) && ids.has(c.destino))
      .map(c => {
        const a = this.posicoes.get(c.origem)!;
        const b = this.posicoes.get(c.destino)!;
        const nat = NATUREZA[c.natureza ?? 'legitimo'];
        // A linha para antes do nó de destino, para a seta ficar visível.
        const dx = b.x - a.x, dy = b.y - a.y, d = Math.max(Math.hypot(dx, dy), 1);
        const recuo = (entidade(c.destino)?.nivel === 0 ? 22 : 14) + 4;
        const angulo = Math.atan2(dy, dx) * 180 / Math.PI;
        return {
          ...c, cor: nat.cor, traco: nat.traco, natureza: c.natureza ?? 'legitimo',
          x1: a.x, y1: a.y, x2: b.x - (dx / d) * recuo, y2: b.y - (dy / d) * recuo,
          mx: (a.x + b.x) / 2, my: (a.y + b.y) / 2,
          // Rótulo acompanha a linha, sem ficar de cabeça para baixo.
          angulo: angulo > 90 || angulo < -90 ? angulo + 180 : angulo,
        };
      });
  });

  /**
   * Entidades em destaque, por prioridade: o nó sob o cursor e seus vizinhos,
   * as do insight aberto, ou a selecionada no detalhe. Nulo quando nada está
   * em foco: o grafo aparece inteiro, sem nada esmaecido.
   */
  destaque = computed<Set<string> | null>(() => {
    const foco = this.emFoco();
    if (foco) return this.vizinhanca(foco);
    const aberto = INSIGHTS_EXEMPLO.find(i => i.id === this.insightAberto());
    if (this.aba() === 'insights') return aberto ? new Set(aberto.entidades) : null;
    return this.vizinhanca(this.selecionada());
  });

  /** Se a entidade aparece com força total (nada em foco, ou ela está no foco). */
  ativo(id: string): boolean {
    const d = this.destaque();
    return d === null || d.has(id);
  }

  /** Se a ligação faz parte do foco atual (e então mostra o rótulo). */
  ligacaoEmFoco(origem: string, destino: string): boolean {
    const d = this.destaque();
    return d !== null && d.has(origem) && d.has(destino);
  }

  private vizinhanca(id: string): Set<string> {
    const vizinhos = CONEXOES_EXEMPLO
      .filter(c => c.origem === id || c.destino === id)
      .flatMap(c => [c.origem, c.destino]);
    return new Set([id, ...vizinhos]);
  }

  contagem = computed(() => {
    const c: Record<Filtro, number> = { todos: INSIGHTS_EXEMPLO.length, critico: 0, alto: 0, medio: 0 };
    for (const i of INSIGHTS_EXEMPLO) c[i.severidade]++;
    return c;
  });

  insights = computed(() => {
    const f = this.filtro();
    return INSIGHTS_EXEMPLO.filter(i => f === 'todos' || i.severidade === f);
  });

  exposicao = INSIGHTS_EXEMPLO.reduce((s, i) => s + i.valor, 0);
  totalFontes = new Set(INSIGHTS_EXEMPLO.flatMap(i => i.fontes)).size;
  filtros: Filtro[] = ['todos', 'critico', 'alto', 'medio'];

  atual = computed<Entidade | undefined>(() => entidade(this.selecionada()));

  insightsDaAtual = computed<Insight[]>(() =>
    INSIGHTS_EXEMPLO.filter(i => i.entidades.includes(this.selecionada())));

  conexoesDaAtual = computed(() => {
    const id = this.selecionada();
    return CONEXOES_EXEMPLO
      .filter(c => c.origem === id || c.destino === id)
      .map(c => ({ relacao: c.relacao, outra: entidade(c.origem === id ? c.destino : c.origem)! }));
  });

  rotuloFiltro(f: Filtro): string {
    return f === 'todos' ? 'Todos' : SEVERIDADE[f].rotulo;
  }

  alternarNivel(n: Nivel): void {
    const s = new Set(this.niveisVisiveis());
    if (s.has(n)) s.delete(n); else s.add(n);
    this.niveisVisiveis.set(s);
  }

  /** Aproxima (fator > 1) ou afasta mantendo fixo o ponto dado, em coordenadas do grafo. */
  aproximar(fator: number, foco?: { x: number; y: number }): void {
    const c = this.caixa();
    const w = Math.min(this.caixaInicial.w * 3, Math.max(this.caixaInicial.w / 6, c.w / fator));
    const k = w / c.w;
    const f = foco ?? { x: c.x + c.w / 2, y: c.y + c.h / 2 };
    this.caixa.set({ x: f.x - (f.x - c.x) * k, y: f.y - (f.y - c.y) * k, w, h: c.h * k });
  }

  ajustar(): void {
    this.caixa.set({ ...this.caixaInicial });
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
    // Escala da tela para o grafo, respeitando o "meet" do viewBox.
    const escala = Math.max(a.caixa.w / el.clientWidth, a.caixa.h / el.clientHeight);
    this.caixa.set({ ...a.caixa, x: a.caixa.x - dx * escala, y: a.caixa.y - dy * escala });
  }

  terminarArraste(): void {
    // Mantém o estado por um instante para o clique no nó saber que houve arraste.
    const a = this.arraste;
    this.arraste = null;
    if (a?.moveu) this.acabouDeArrastar = true;
    setTimeout(() => (this.acabouDeArrastar = false));
  }

  private acabouDeArrastar = false;

  clicarNo(id: string): void {
    if (this.acabouDeArrastar) return;
    this.abrirEntidade(id);
  }

  /** Converte coordenadas da tela em coordenadas do grafo. */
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

  abrirEntidade(id: string): void {
    this.selecionada.set(id);
    this.aba.set('detalhe');
  }

  alternarInsight(id: string): void {
    this.insightAberto.set(this.insightAberto() === id ? null : id);
  }
}

function abreviar(nome: string): string {
  return nome.length > 22 ? nome.slice(0, 21) + '…' : nome;
}
