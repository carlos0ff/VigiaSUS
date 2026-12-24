import {
  Component,
  computed,
  ElementRef,
  input,
  linkedSignal,
  signal,
  viewChild,
} from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { ContratoPublico } from './contrato-publico';
import { desenhar, fontesDoCaso, No, Relatorio } from './investigacao-dados';
import { InsightsPublicos } from './insights-publicos';
import { EventosPublicos } from './eventos-publicos';

export type { Registro, Relatorio } from './investigacao-dados';
type Vista = 'grafo' | 'insights' | 'fontes';
type Aba = 'insights' | 'detalhe' | 'tempo';

@Component({
  selector: 'app-grafo-publico',
  standalone: true,
  imports: [RouterLink, DatePipe, ContratoPublico, InsightsPublicos, EventosPublicos],
  templateUrl: './grafo-publico.html',
  styleUrls: ['./tema-investigacao.css', './grafo-publico.css', './rede-publica.css'],
})
export class GrafoPublico {
  relatorio = input.required<Relatorio>();
  telaInteira = input(false);
  vistaInicial = input<'grafo' | 'tempo'>('grafo');
  vista = signal<Vista>('grafo');
  aba = linkedSignal<Aba>(() => (this.vistaInicial() === 'tempo' ? 'tempo' : 'insights'));
  private painel = viewChild<ElementRef<HTMLElement>>('painel');
  selecao = signal('');
  readonly limite = 8;
  extras = signal<ReadonlySet<string>>(new Set());
  ocultos = signal<ReadonlySet<number>>(new Set());
  escala = signal(1);
  centro = signal({ x: 0, y: 0 });
  busca = signal('');
  modoRede = signal<'visual' | 'lista'>('visual');
  entidadesLista = computed(() => {
    const termo = this.busca().trim().toLocaleLowerCase('pt-BR');
    return this.nos().filter(
      (n) =>
        !termo ||
        n.nome.toLocaleLowerCase('pt-BR').includes(termo) ||
        n.id.toLocaleLowerCase('pt-BR').includes(termo),
    );
  });
  sobre = signal('');
  destacar = signal(true);
  soAlertas = signal(false);
  tiposOcultos = signal<ReadonlySet<string>>(new Set());
  posicoes = signal(new Map<string, { x: number; y: number }>());
  private arraste: {
    id: number;
    x: number;
    y: number;
    cx: number;
    cy: number;
    fator: number;
    no?: string;
  } | null = null;
  private moveu = false;
  readonly niveis = ['Órgão', 'Contratos', 'Fornecedores', 'Vínculos 2º grau', 'Vínculos 3º grau'];
  ordenados = computed(() =>
    [...this.relatorio().registros].sort(
      (a, b) =>
        (a.data || '\uffff').localeCompare(b.data || '\uffff') ||
        a.registro.localeCompare(b.registro),
    ),
  );
  lote = computed(() =>
    this.ordenados().filter((r, i) => i < this.limite || this.extras().has(r.id)),
  );
  desenho = computed(() => desenhar(this.lote(), this.relatorio().grafo));
  completo = computed(() => desenhar(this.ordenados(), this.relatorio().grafo, false));
  disponiveis = computed(() => new Set(this.desenho().nos.map((n) => n.nivel)));
  idsAlerta = computed(() => new Set(this.relatorio().alertas.flatMap((a) => a.documentos)));
  tipos = computed(() => [...new Map(this.desenho().nos.map((n) => [n.tipo, n.cor])).entries()]);
  comAlerta(n: No) {
    return n.registros.some((r) => this.idsAlerta().has(r.id));
  }
  nos = computed(() =>
    this.desenho().nos.filter(
      (n) =>
        !this.ocultos().has(n.nivel) &&
        !this.tiposOcultos().has(n.tipo) &&
        (!this.soAlertas() || this.comAlerta(n)),
    ),
  );
  arestas = computed(() => {
    const ids = new Set(this.nos().map((n) => n.id));
    return this.desenho().arestas.filter((e) => ids.has(e.a.id) && ids.has(e.b.id));
  });
  vizinhos = computed(() => {
    const id = this.destacar() ? this.sobre() : '';
    const ids = new Set([id]);
    for (const e of this.arestas())
      if (e.a.id === id || e.b.id === id) {
        ids.add(e.a.id);
        ids.add(e.b.id);
      }
    return ids;
  });
  pos(n: No) {
    return this.posicoes().get(n.id) || n;
  }
  teto = computed(() =>
    Math.max(
      1,
      ...this.lote()
        .filter((r) => r.tipo === 'CONTRATO')
        .map((r) => Number(r.valor) || 0),
    ),
  );
  curva(a: No, b: No) {
    const p = this.pos(a), q = this.pos(b);

    return `M ${p.x} ${p.y} L ${q.x} ${q.y}`;
  }
  larguraRotulo(n: No) { return Math.min(260, this.abreviar(n.nome).length * 8 + 24); }
  peso(valor?: string) {
    return Math.sqrt(Math.min(1, Math.max(0, Number(valor) || 0) / this.teto()));
  }
  valores = computed(() => new Map(this.lote().map((r) => [r.id, r.valor])));
  resultados = computed(() => {
    const q = this.busca().trim().toLocaleLowerCase('pt-BR');
    if (!q) return [];
    const chave = q.replace(/[.\s\/-]/g, '');
    return this.completo()
      .nos.filter(
        (n) =>
          n.nome.toLocaleLowerCase('pt-BR').includes(q) ||
          n.id.toLowerCase().includes(q) ||
          (chave && n.id.toLowerCase().includes(chave)),
      )
      .slice(0, 12);
  });
  orgaoCaso = computed(() => {
    const orgaos = new Set(
      this.relatorio()
        .registros.map((r) => r.orgao)
        .filter(Boolean),
    );
    return orgaos.size === 1 ? [...orgaos][0] : undefined;
  });
  escolhido = computed<No | undefined>(
    () =>
      this.nos().find((n) => n.id === this.selecao()) ||
      this.nos().find((n) => n === this.desenho().foco) ||
      this.nos().at(0),
  );
  conexoes = computed(() => {
    const id = this.escolhido()?.id;
    return this.arestas()
      .filter((e) => e.a.id === id || e.b.id === id)
      .map((e) => ({ no: e.a.id === id ? e.b : e.a, tipo: e.tipo, origem: e.a, destino: e.b }));
  });
  relacionados = computed(() => {
    const ids = new Set(this.escolhido()?.registros.map((r) => r.id));
    return this.relatorio().alertas.filter((a) => a.documentos.some((id) => ids.has(id)));
  });
  qtdEntidades = computed(() => {
    const r = this.relatorio(),
      ids = new Set<string>(),
      conectados = new Set<string>();
    for (const e of r.grafo) {
      ids.add(e.de);
      ids.add(e.para);
      conectados.add(e.registro);
    }
    return ids.size + r.registros.filter((item) => !conectados.has(item.id)).length;
  });
  fontes = computed(() => fontesDoCaso(this.relatorio()));
  titulo = computed(() => {
    const orgaos = new Set(
      this.relatorio()
        .registros.map((r) => r.nomeOrgao)
        .filter(Boolean),
    );
    return orgaos.size === 1 ? [...orgaos][0] : this.relatorio().objeto;
  });
  quadro = computed(() => {
    const ns = this.desenho().nos;
    let x = 320,
      y = 180;
    for (const n of ns) {
      x = Math.max(x, Math.abs(n.x) + 140);
      y = Math.max(y, Math.abs(n.y) + 90);
    }
    return { w: x * 2, h: y * 2 };
  });
  box = computed(() => {
    const { w, h } = this.quadro(),
      z = this.escala(),
      c = this.centro();
    return [c.x - w / (2 * z), c.y - h / (2 * z), w / z, h / z].join(' ');
  });
  miniBox = computed(() => {
    const { w, h } = this.quadro();
    return [-w / 2, -h / 2, w, h].join(' ');
  });
  viewport = computed(() => this.box().split(' ').map(Number));
  recolhido = signal(false);
  abrirAba(aba: Aba) {
    this.recolhido.set(false);
    this.aba.set(aba);
    this.painel()?.nativeElement.scrollTo(0, 0);
  }
  escolher(n: No) {
    if (this.moveu) return;
    this.selecao.set(n.id);
    this.abrirAba('detalhe');
  }
  abrirTempo() {
    this.vista.set('grafo');
    this.abrirAba('tempo');
  }
  alternarNivel(n: number) {
    const s = new Set(this.ocultos());
    if (!s.delete(n)) s.add(n);
    this.ocultos.set(s);
  }
  alternarTipo(tipo: string) {
    const s = new Set(this.tiposOcultos());
    if (!s.delete(tipo)) s.add(tipo);
    this.tiposOcultos.set(s);
  }
  carregar() {
    const carregados = new Set(this.lote().map((r) => r.id));
    const proximos = this.ordenados()
      .filter((r) => !carregados.has(r.id))
      .slice(0, 8);
    this.extras.update((anteriores) => new Set([...anteriores, ...proximos.map((r) => r.id)]));
  }
  revelar(ids: string[]) {
    const s = new Set(this.extras());
    for (const id of ids) s.add(id);
    this.extras.set(s);
    this.ocultos.set(new Set());
    this.tiposOcultos.set(new Set());
    this.soAlertas.set(false);
  }
  expandir(n: No) {
    const total = this.completo().nos.find((item) => item.id === n.id);
    if (total) this.revelar(total.registros.map((r) => r.id));
    this.selecao.set(n.id);
  }
  localizar(n: No) {
    this.revelar(n.registros.slice(0, 1).map((r) => r.id));
    this.selecao.set(n.id);
    this.busca.set('');
    this.abrirAba('detalhe');
    this.focar(n.id);
  }
  focar(id: string) {
    const n = this.nos().find((n) => n.id === id);
    if (n) {
      const { x, y } = this.pos(n);
      this.centro.set({ x, y });
    }
  }
  evento(id: string, detalhe = false) {
    const r = this.ordenados().find((r) => r.id === id);
    if (!r) return;
    this.revelar([id]);
    this.vista.set('grafo');
    const n =
      this.nos().find((n) => n.id === r.contrato) ||
      this.nos().find((n) => n.registros.some((item) => item.id === id));
    if (n) {
      this.selecao.set(n.id);
      this.focar(n.id);
      if (detalhe) this.abrirAba('detalhe');
    }
  }
  sinal(ids: string[]) {
    if (ids.length) this.evento(ids[0], true);
  }
  focoTemporal = computed(() => (this.selecao() ? this.escolhido()?.registros[0]?.id || '' : ''));
  fornecedor = computed(() => {
    const n = this.escolhido();
    if (n?.tipo !== 'Fornecedor') return null;
    const rs = this.relatorio().registros.filter((r) => r.fornecedor === n.id),
      contratos = rs.filter((r) => r.tipo === 'CONTRATO');
    const valores = contratos.filter(
      (r) => r.valor != null && r.valor !== '' && Number.isFinite(+r.valor),
    );
    return {
      cadastro: rs.find((r) => r.tipo === 'ESTABELECIMENTO'),
      quantidade: contratos.length,
      soma: valores.length
        ? this.moeda.format(valores.reduce((v, r) => v + Number(r.valor), 0))
        : null,
    };
  });
  ajustar() {
    const ns = this.nos();
    if (!ns.length || !this.posicoes().size) {
      this.escala.set(1);
      this.centro.set({ x: 0, y: 0 });
      return;
    }
    let xmin = Infinity,
      xmax = -Infinity,
      ymin = Infinity,
      ymax = -Infinity;
    for (const n of ns) {
      const { x, y } = this.pos(n);
      xmin = Math.min(xmin, x);
      xmax = Math.max(xmax, x);
      ymin = Math.min(ymin, y);
      ymax = Math.max(ymax, y);
    }
    const { w, h } = this.quadro();
    this.centro.set({ x: (xmin + xmax) / 2, y: (ymin + ymax) / 2 });
    this.escala.set(Math.min(1, w / (xmax - xmin + 160), h / (ymax - ymin + 96)));
  }
  zoom(f: number) {
    this.escala.update((v) => Math.max(0.4, Math.min(6, v * f)));
  }
  rolar(e: WheelEvent) {
    e.preventDefault();
    this.zoom(e.deltaY < 0 ? 1.15 : 1 / 1.15);
  }
  iniciar(e: PointerEvent, n?: No) {
    if (e.button !== 0) return;
    e.stopPropagation();
    const el = e.currentTarget as SVGGraphicsElement;
    const c = n ? this.pos(n) : this.centro();
    this.moveu = false;
    el.setPointerCapture(e.pointerId);
    this.arraste = {
      id: e.pointerId,
      x: e.clientX,
      y: e.clientY,
      cx: c.x,
      cy: c.y,
      fator: 1 / (el.getScreenCTM()?.a || 1),
      no: n?.id,
    };
  }
  mover(e: PointerEvent) {
    const a = this.arraste;
    if (a?.id !== e.pointerId) return;
    const dx = e.clientX - a.x,
      dy = e.clientY - a.y;
    if (Math.abs(dx) + Math.abs(dy) < 4 && !this.moveu) return;
    this.moveu = true;
    if (a.no) {
      const p = new Map(this.posicoes());
      p.set(a.no, { x: a.cx + dx * a.fator, y: a.cy + dy * a.fator });
      this.posicoes.set(p);
    } else this.centro.set({ x: a.cx - dx * a.fator, y: a.cy - dy * a.fator });
  }
  terminar() {
    this.arraste = null;
    setTimeout(() => (this.moveu = false), 0);
  }
  private svg = viewChild<ElementRef<SVGSVGElement>>('rede');
  exportarGrafo() {
    const origem = this.svg()?.nativeElement;
    if (!origem) return;
    const copia = origem.cloneNode(true) as SVGSVGElement;
    copia.setAttribute('xmlns', 'http://www.w3.org/2000/svg');
    copia.setAttribute('width', '1200');
    copia.setAttribute('height', '760');
    copia.style.background = '#0b0f14';
    const elementos = origem.querySelectorAll<SVGElement>('*'),
      clones = copia.querySelectorAll<SVGElement>('*');
    elementos.forEach((el, i) => {
      const estilo = getComputedStyle(el);
      for (const prop of [
        'color',
        'fill',
        'stroke',
        'stroke-width',
        'opacity',
        'font',
        'paint-order',
      ])
        clones[i].style.setProperty(prop, estilo.getPropertyValue(prop));
    });
    const url = URL.createObjectURL(
      new Blob([new XMLSerializer().serializeToString(copia)], {
        type: 'image/svg+xml;charset=utf-8',
      }),
    );
    const link = document.createElement('a');
    link.href = url;
    link.download = 'grafo-' + this.relatorio().id + '.svg';
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
  ampliado = signal(false);
  restaurarFiltros() {
    this.ocultos.set(new Set());
    this.tiposOcultos.set(new Set());
    this.soAlertas.set(false);
  }
  abreviar(v: string) {
    return v.length > 30 ? v.slice(0, 29).trimEnd() + '…' : v;
  }
  idPublico(id: string) {
    return /^\d{14}$/.test(id)
      ? id.replace(/^(\d{2})(\d{3})(\d{3})(\d{4})(\d{2})$/, '$1.$2.$3/$4-$5')
      : id;
  }
  origem(id: string) {
    return this.relatorio().evidencias.find((e) => e.id === id)?.origem;
  }
  moeda = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
}





