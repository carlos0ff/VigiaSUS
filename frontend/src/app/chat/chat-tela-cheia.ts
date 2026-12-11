import { ChangeDetectionStrategy, Component, DestroyRef, inject } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { Location } from '@angular/common';
import { ChatStore } from './chat.store';
import { ChatShell } from './chat-shell';

/**
 * Chat em tela cheia (/app/intelligence/chat): conversas, conversa e contexto investigativo.
 * Usa o mesmo ChatStore do mini chat: a conversa, o rascunho e a resposta em andamento seguem
 * de um modo para o outro. Aceita ?analise= e ?agente= para abrir direto num contexto.
 */
@Component({
  selector: 'app-chat-tela-cheia',
  imports: [ChatShell],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<app-chat-shell modo="cheio" (encolher)="encolher()" />`,
  styles: `:host { display: block; height: 100%; }`,
})
export class ChatTelaCheia {
  private store = inject(ChatStore);
  private router = inject(Router);
  private location = inject(Location);

  constructor() {
    this.store.iniciar();
    this.store.visivel.set(true);
    const q = inject(ActivatedRoute).snapshot.queryParamMap;
    const analise = q.get('analise');
    const agenteId = q.get('agente');
    if (analise) this.store.analiseAtual.set(analise);
    if (analise || agenteId) this.store.abrir((agenteId as never) || 'central', analise ?? this.store.analiseAtual());
    inject(DestroyRef).onDestroy(() => this.store.visivel.set(false));
  }

  /** Volta à tela anterior e reabre o mesmo chat no mini chat. */
  encolher() {
    if (history.length > 1) this.location.back();
    else void this.router.navigateByUrl('/app');
    setTimeout(() => window.dispatchEvent(new CustomEvent('vigiasus:abrir-mini')), 50);
  }
}
