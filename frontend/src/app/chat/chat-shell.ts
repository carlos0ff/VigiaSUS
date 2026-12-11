import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { AGENTES, CENTRAL, Participante, agente } from './agentes';
import { ChatStore } from './chat.store';
import { AgenteAvatar } from './componentes/agente-avatar';
import { ListaConversas } from './componentes/lista-conversas';
import { ListaMensagens } from './componentes/lista-mensagens';
import { Compositor } from './componentes/compositor';
import { ContextoInvestigacao } from './componentes/contexto-investigacao';
import { Icone } from '../shared/icone';

/**
 * Estrutura comum do chat (lista de conversas, conversa e contexto) usada pelo mini chat e pela
 * tela cheia. O estado é o do ChatStore: trocar de modo não recria conversas nem requisições.
 * A disposição segue a largura do próprio componente (container queries): três colunas em
 * telas largas, duas com o contexto sobreposto, e uma de cada vez em telas estreitas.
 */
@Component({
  selector: 'app-chat-shell',
  imports: [AgenteAvatar, ListaConversas, ListaMensagens, Compositor, ContextoInvestigacao, Icone],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './chat-shell.html',
  styleUrls: ['./chat-tema.css', './chat-shell.css'],
  host: {
    '[attr.data-modo]': 'modo()',
    '[class.com-conversa]': '!!store.atual()',
    '[class.com-contexto]': 'contexto()',
    '(keydown.escape)': 'aoEsc()',
    '(document:click)': 'menu.set(null)',
  },
})
export class ChatShell {
  protected store = inject(ChatStore);
  modo = input<'mini' | 'cheio'>('cheio');
  expandir = output<void>();
  minimizar = output<void>();
  fechar = output<void>();
  encolher = output<void>();

  menu = signal<'agentes' | 'nova' | 'mais' | null>(null);
  buscando = signal(false);
  termo = signal('');
  contexto = signal(false);
  readonly agentes = AGENTES;
  readonly central = CENTRAL;

  atual = computed(() => this.store.atual());
  ag = computed(() => agente(this.atual()?.participante));
  subtitulo = computed(() => {
    const c = this.atual();
    if (!c) return '';
    const p = this.store.processando(c.id);
    if (p) return `${agente(p.agente)?.codinome} processando…`;
    if (c.participante === 'central') return 'Síntese, Cifra, Edital, Elo, Rastro, Prova';
    const e = this.store.estadoModelo();
    const situacao = !e ? '' : e.disponivel ? ' · disponível' : ' · serviço de IA indisponível';
    return (this.ag()?.titulo ?? '') + situacao;
  });

  /** Linha de status do cabeçalho: situação real do modelo de IA. */
  statusEquipe = computed(() => {
    const e = this.store.estadoModelo();
    if (this.store.pendentes().length) return 'Equipe de agentes · processando…';
    if (!e) return 'Equipe de agentes de IA';
    return e.disponivel ? 'Equipe de agentes · disponível' : 'Equipe de agentes · serviço de IA indisponível';
  });

  constructor() {
    this.store.iniciar();
    // Na tela cheia larga, o painel de contexto começa aberto.
    effect(() => {
      if (this.modo() === 'cheio' && window.innerWidth >= 1280) this.contexto.set(true);
    });
    // Citação clicada: abre o painel de contexto para mostrar o achado.
    effect(() => {
      if (this.store.citacao()) this.contexto.set(true);
    });
  }

  alternarMenu(m: 'agentes' | 'nova' | 'mais', ev: Event) {
    ev.stopPropagation();
    this.menu.set(this.menu() === m ? null : m);
  }

  abrir(p: Participante) {
    this.menu.set(null);
    this.store.abrir(p);
  }

  nova(p: Participante) {
    this.menu.set(null);
    this.store.nova(p);
  }

  voltar() {
    this.buscando.set(false);
    this.termo.set('');
    this.store.selecionar(null);
  }

  aoEsc() {
    if (this.menu()) this.menu.set(null);
    else if (this.buscando()) {
      this.buscando.set(false);
      this.termo.set('');
    }
  }

  alternarBusca() {
    this.buscando.set(!this.buscando());
    if (!this.buscando()) this.termo.set('');
    else queueMicrotask(() => document.querySelector<HTMLInputElement>('app-chat-shell[data-modo="' + this.modo() + '"] .busca-conversa input')?.focus());
  }

  exportar(relatorio: boolean) {
    this.menu.set(null);
    const c = this.atual();
    if (!c) return;
    const blob = new Blob([this.store.exportar(c, relatorio)], { type: 'text/markdown;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${relatorio ? 'relatorio' : 'conversa'}-${this.store.titulo(c).toLowerCase().replace(/[^a-z0-9]+/g, '-')}-${new Date().toISOString().slice(0, 10)}.md`;
    a.click();
    setTimeout(() => URL.revokeObjectURL(url));
  }

  arquivar() {
    this.menu.set(null);
    const c = this.atual();
    if (c) {
      this.store.alternar(c.id, 'arquivada');
      this.store.selecionar(null);
    }
  }

  statusPonto(p: Participante) {
    if (p === 'central') return this.store.pendentes().length ? 'ocupado' as const : null;
    if (this.store.agenteOcupado(p)) return 'ocupado' as const;
    const e = this.store.estadoModelo();
    return e ? (e.disponivel ? 'disponivel' as const : 'indisponivel' as const) : null;
  }
}
