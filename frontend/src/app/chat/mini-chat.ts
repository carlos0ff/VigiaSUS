import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal } from '@angular/core';
import { NavigationEnd, Router } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { filter, map } from 'rxjs';
import { ChatStore } from './chat.store';
import { ChatShell } from './chat-shell';
import { Icone } from '../shared/icone';

const ROTA_CHEIA = '/app/intelligence/chat';

/**
 * Mini chat flutuante no canto inferior direito, em todas as telas do /app (menos a tela cheia,
 * que mostra o mesmo chat). Tamanho fixo de 360 × 640 px (menor só se a tela não comportar);
 * em celulares ocupa a tela toda. O botão redondo abre e fecha a janela (Esc também fecha).
 */
@Component({
  selector: 'app-mini-chat',
  imports: [ChatShell, Icone],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (!naTelaCheia()) {
      @if (aberto()) {
        <div class="janela" role="dialog" aria-label="Chat com os agentes de IA" (keydown.escape)="fecharJanela()">
          <app-chat-shell modo="mini" (expandir)="expandir()" (minimizar)="fecharJanela()" (fechar)="fecharJanela()" />
        </div>
      }
      <button type="button" class="botao-redondo" [class.aberto]="aberto()" (click)="aberto() ? fecharJanela() : aberto.set(true)"
        [attr.aria-expanded]="aberto()" aria-haspopup="dialog"
        [attr.aria-label]="aberto() ? 'Fechar o chat' : 'Conversar com os agentes de IA' + (store.naoLidas() ? ', ' + store.naoLidas() + ' mensagens não lidas' : '')"
        [attr.title]="aberto() ? 'Fechar o chat' : 'Converse com os agentes'">
        <app-icone [nome]="aberto() ? 'chevron-down' : 'sparkles'" [tamanho]="20" [traco]="2" />
        @if (!aberto() && store.naoLidas()) { <b>{{ store.naoLidas() }}</b> }
        @if (!aberto() && processando()) { <i class="pulso" aria-hidden="true"></i> }
      </button>
    }
  `,
  styles: `
    :host { position: fixed; right: 24px; bottom: 24px; z-index: 55; display: flex; flex-direction: column; align-items: flex-end; gap: 12px; }
    .janela { position: relative; display: flex; width: 360px; height: 640px; max-width: calc(100vw - 48px); max-height: calc(100vh - 110px);
      border-radius: 20px; overflow: hidden; background: #09090b; box-shadow: 0 24px 64px rgba(0, 0, 0, .55), 0 4px 14px rgba(0, 0, 0, .35);
      transform-origin: bottom right; animation: abrir .2s ease-out; }
    .janela app-chat-shell { flex: 1; }
    .botao-redondo { position: relative; width: 46px; height: 46px; display: grid; place-items: center; border: 0; border-radius: 50%;
      color: #fff; cursor: pointer; background: linear-gradient(135deg, #6366f1, #4338ca); box-shadow: 0 6px 16px rgba(67, 56, 202, .4), 0 2px 5px rgba(0, 0, 0, .3);
      transition: transform .15s ease, filter .15s ease; }
    .botao-redondo:hover { filter: brightness(1.08); transform: scale(1.04); }
    .botao-redondo app-icone { transition: transform .2s ease; }
    .botao-redondo:focus-visible { outline: 3px solid #a5b4fc; outline-offset: 3px; }
    b { position: absolute; top: -4px; right: -4px; min-width: 18px; height: 18px; padding: 0 5px; border-radius: 9px; display: grid; place-items: center;
      background: #ef4444; color: #fff; font: 700 10px Inter, Arial, sans-serif; border: 2px solid #09090b; }
    .pulso { position: absolute; bottom: 2px; right: 2px; width: 10px; height: 10px; border-radius: 50%; background: #a5b4fc; border: 2px solid #4338ca;
      animation: pulsar 1.1s ease-in-out infinite; }
    @keyframes pulsar { 50% { opacity: .35; } }
    @keyframes abrir { from { opacity: 0; transform: translateY(14px) scale(.96); } }
    @media (prefers-reduced-motion: reduce) { .janela, .pulso, .botao-redondo, .botao-redondo app-icone { animation: none; transition: none; } }
    @media (max-width: 520px) {
      :host { right: 14px; bottom: 14px; }
      .janela { position: fixed; inset: 0; width: auto; height: auto; max-width: none; max-height: none; border-radius: 0; z-index: 1; }
      .botao-redondo.aberto { display: none; }
    }
  `,
})
export class MiniChat {
  protected store = inject(ChatStore);
  private router = inject(Router);
  aberto = signal(false);
  private url = toSignal(this.router.events.pipe(filter((e) => e instanceof NavigationEnd), map(() => this.router.url)),
    { initialValue: this.router.url });
  naTelaCheia = computed(() => this.url().split(/[?#]/)[0].startsWith(ROTA_CHEIA));
  processando = computed(() => this.store.pendentes().length > 0);

  constructor() {
    this.store.iniciar();
    // As mensagens que chegam na conversa aberta contam como lidas só com a janela à vista.
    effect(() => {
      if (!this.naTelaCheia()) this.store.visivel.set(this.aberto());
    });
    // Telas que abrem o chat numa análise (ex.: "Conversar" nas análises dos agentes).
    const abrirEvento = (ev: Event) => {
      const analise = (ev as CustomEvent<{ analise?: string }>).detail?.analise ?? '';
      if (analise) this.store.analiseAtual.set(analise);
      this.store.abrir('central', analise || this.store.analiseAtual());
      this.aberto.set(true);
    };
    const reabrir = () => this.aberto.set(true);
    window.addEventListener('vigiasus:abrir-chat', abrirEvento);
    window.addEventListener('vigiasus:abrir-mini', reabrir);
    inject(DestroyRef).onDestroy(() => {
      window.removeEventListener('vigiasus:abrir-chat', abrirEvento);
      window.removeEventListener('vigiasus:abrir-mini', reabrir);
    });
  }

  fecharJanela() {
    this.aberto.set(false);
    // Devolve o foco ao botão redondo, para o teclado não se perder.
    queueMicrotask(() => document.querySelector<HTMLElement>('app-mini-chat .botao-redondo')?.focus());
  }

  expandir() {
    this.aberto.set(false);
    void this.router.navigateByUrl(ROTA_CHEIA);
  }

  /** Abre a janela (usado ao voltar da tela cheia para o mini chat). */
  abrir() {
    this.aberto.set(true);
  }
}
