import {
  ChangeDetectionStrategy, Component, ElementRef, afterRenderEffect, computed, effect, inject, input, output, signal,
  untracked, viewChild,
} from '@angular/core';
import { AGENTES, CENTRAL, Participante, agente } from '../agentes';
import { ChatStore, Conversa, Mensagem, normalizar } from '../chat.store';
import { textoPuro } from '../markdown';
import { AgenteAvatar } from './agente-avatar';
import { MarkdownView } from './markdown-view';
import { Processamento } from './processamento';
import { Icone } from '../../shared/icone';

interface Item {
  tipo: 'data' | 'novas' | 'msg';
  chave: string;
  texto?: string;
  m?: Mensagem;
  agrupada?: boolean;
}

/**
 * Mensagens da conversa em balões: as do usuário à direita, as dos agentes à esquerda (com
 * avatar e nome na Central). Rolagem automática só quando o leitor está no fim; senão aparece o
 * botão para voltar às últimas mensagens. A posição de leitura fica guardada por conversa.
 */
@Component({
  selector: 'app-lista-mensagens',
  imports: [AgenteAvatar, MarkdownView, Processamento, Icone],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './lista-mensagens.html',
  styleUrl: './lista-mensagens.css',
  host: { '(document:click)': 'menu.set(null)' },
})
export class ListaMensagens {
  protected store = inject(ChatStore);
  conversa = input.required<Conversa>();
  busca = input('');
  citar = output<string>();
  private rolagem = viewChild.required<ElementRef<HTMLElement>>('rolagem');

  menu = signal<string | null>(null);
  submenu = signal<string | null>(null);
  editando = signal<string | null>(null);
  traco = signal<string | null>(null);
  noFim = signal(true);
  novasAbaixo = signal(0);
  readonly agentes = AGENTES;
  readonly central = CENTRAL;

  pendente = computed(() => this.store.processando(this.conversa().id));
  grupo = computed(() => this.conversa().participante === 'central');

  itens = computed<Item[]>(() => {
    const c = this.conversa();
    const saida: Item[] = [];
    let dia = '';
    let anterior: Mensagem | null = null;
    for (const m of c.mensagens) {
      const d = new Date(m.em).toDateString();
      if (d !== dia) {
        saida.push({ tipo: 'data', chave: 'd' + d, texto: this.rotuloDia(m.em) });
        dia = d;
        anterior = null;
      }
      if (m.id === c.primeiraNaoLida) saida.push({ tipo: 'novas', chave: 'n' + m.id });
      const agrupada = !!anterior && anterior.papel === m.papel && anterior.agente === m.agente && m.em - anterior.em < 5 * 60_000;
      saida.push({ tipo: 'msg', chave: m.id, m, agrupada });
      anterior = m;
    }
    return saida;
  });

  /** Mensagens que contêm o termo da pesquisa na conversa. */
  achados = computed(() => {
    const q = normalizar(this.busca());
    return q ? this.conversa().mensagens.filter((m) => normalizar(m.texto).includes(q)).map((m) => m.id) : [];
  });

  constructor() {
    // Ao abrir a conversa: volta à posição de leitura guardada (ou ao fim) e marca como lida.
    let aberta = '';
    let total = 0;
    afterRenderEffect(() => {
      const c = this.conversa();
      const n = c.mensagens.length + (this.pendente() ? 1 : 0);
      const el = this.rolagem().nativeElement;
      if (c.id !== aberta) {
        aberta = c.id;
        total = n;
        el.scrollTop = c.rolagem ?? el.scrollHeight;
        if (c.rolagem == null) this.noFim.set(true);
        untracked(() => this.store.marcarLida(c.id));
        return;
      }
      if (n !== total) {
        const novas = n - total;
        total = n;
        if (this.noFim()) el.scrollTo({ top: el.scrollHeight, behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' });
        else untracked(() => this.novasAbaixo.update((x) => x + Math.max(0, novas)));
      }
    });
    // Rola até a primeira mensagem que bate com a pesquisa.
    effect(() => {
      const id = this.achados()[0];
      if (id) queueMicrotask(() => document.getElementById('msg-' + id)?.scrollIntoView({ block: 'center' }));
    });
  }

  aoRolar() {
    const el = this.rolagem().nativeElement;
    const fim = el.scrollHeight - el.scrollTop - el.clientHeight < 80;
    this.noFim.set(fim);
    if (fim) {
      this.novasAbaixo.set(0);
      this.store.marcarLida(this.conversa().id);
    }
    this.store.rolagem(this.conversa().id, fim ? Number.NaN : el.scrollTop);
  }

  irAoFim() {
    const el = this.rolagem().nativeElement;
    el.scrollTo({ top: el.scrollHeight, behavior: 'smooth' });
    this.novasAbaixo.set(0);
    this.store.limparSeparador(this.conversa().id);
  }

  // ---- Ações das mensagens ----
  alternarMenu(id: string, ev: Event) {
    ev.stopPropagation();
    this.submenu.set(null);
    this.menu.set(this.menu() === id ? null : id);
  }

  responder(m: Mensagem) {
    this.menu.set(null);
    this.store.responderA(this.conversa().id, m);
    document.querySelector<HTMLTextAreaElement>('textarea[data-compositor="' + this.conversa().id + '"]')?.focus();
  }

  async copiar(m: Mensagem) {
    this.menu.set(null);
    try {
      await navigator.clipboard.writeText(textoPuro(m.texto));
    } catch {
      /* área de transferência bloqueada: nada a fazer além de não quebrar */
    }
  }

  encaminhar(m: Mensagem, destino: Participante) {
    this.menu.set(null);
    this.store.encaminhar(m, destino, this.conversa().analise);
  }

  fixar(m: Mensagem) {
    this.menu.set(null);
    const refs = [...m.texto.matchAll(/\[([A-Z]{3}-[a-f0-9]{6,24})\]/g)].map((x) => x[1]);
    if (refs.length) refs.forEach((r) => this.store.fixar(this.conversa().id, m, r));
    else this.store.fixar(this.conversa().id, m);
  }

  regenerar(m: Mensagem) {
    this.menu.set(null);
    void this.store.regenerar(this.conversa().id, m.id);
  }

  salvarEdicao(m: Mensagem, texto: string) {
    this.editando.set(null);
    if (texto.trim() && texto.trim() !== m.texto) void this.store.editar(this.conversa().id, m.id, texto);
  }

  teclaEdicao(ev: KeyboardEvent, m: Mensagem, campo: HTMLTextAreaElement) {
    if (ev.key === 'Enter' && !ev.shiftKey) {
      ev.preventDefault();
      this.salvarEdicao(m, campo.value);
    } else if (ev.key === 'Escape') {
      ev.stopPropagation();
      this.editando.set(null);
    }
  }

  /** Só a última resposta de cada agente pode ser regenerada, e só sem resposta em andamento. */
  podeRegenerar(m: Mensagem) {
    if (m.papel !== 'agente' || this.pendente()) return false;
    const msgs = this.conversa().mensagens;
    return msgs.slice(msgs.indexOf(m) + 1).every((x) => x.papel !== 'usuario');
  }

  destinosTexto(m: Mensagem) {
    return (m.destinos ?? []).map((d) => agente(d)?.codinome).join(', ');
  }

  autor(m: Mensagem) {
    return this.store.autor(m);
  }

  ag(id?: string) {
    return agente(id);
  }

  hora(em: number) {
    return new Date(em).toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
  }

  duracao(ms?: number) {
    return ms == null ? '' : ms < 1000 ? ms + ' ms' : (ms / 1000).toLocaleString('pt-BR', { maximumFractionDigits: 1 }) + ' s';
  }

  destaque(m: Mensagem) {
    return this.achados().includes(m.id);
  }

  private rotuloDia(em: number) {
    const d = new Date(em), hoje = new Date();
    if (d.toDateString() === hoje.toDateString()) return 'Hoje';
    if (d.toDateString() === new Date(hoje.getTime() - 86_400_000).toDateString()) return 'Ontem';
    return d.toLocaleDateString('pt-BR', { day: '2-digit', month: 'long', year: 'numeric' });
  }
}
