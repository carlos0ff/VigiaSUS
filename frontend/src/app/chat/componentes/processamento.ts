import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, signal } from '@angular/core';
import { Etapa, Pendente } from '../chat.store';
import { agente } from '../agentes';
import { AgenteAvatar } from './agente-avatar';

/**
 * Indicador do agente em processamento: só as etapas que o servidor informou (contexto lido,
 * geração no modelo com a contagem de tokens, verificação), nunca etapas inventadas.
 */
@Component({
  selector: 'app-processamento',
  imports: [AgenteAvatar],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (pendente(); as p) {
      <div class="caixa" role="status" aria-live="polite">
        <app-agente-avatar [participante]="p.agente" [tamanho]="28" status="ocupado" />
        <div class="corpo">
          <p class="quem"><strong [style.color]="cor()">{{ nome() }}</strong> está processando · {{ segundos() }} s
            @if (p.fila.length) { <span class="fila">· depois: {{ fila() }}</span> }</p>
          <ol class="etapas">
            @for (e of p.etapas; track e.etapa; let ultima = $last) {
              <li [class.atual]="ultima"><span class="marca" aria-hidden="true">{{ ultima ? '' : '✓' }}</span>{{ e.texto }}
                @if (e.etapa === 'modelo' && p.tokens) { <span class="tokens">{{ p.tokens }} tokens</span> }</li>
            }
          </ol>
        </div>
      </div>
    }
  `,
  styles: `
    .caixa { display: flex; gap: 10px; align-items: flex-start; margin: 6px 0; padding: 10px 12px; max-width: min(520px, 92%);
      border: 1px solid var(--cc-borda); border-radius: 10px; background: var(--cc-recebida); }
    .corpo { min-width: 0; }
    .quem { margin: 0 0 4px; font-size: 12.5px; color: var(--cc-texto-2); }
    .fila { color: var(--cc-texto-3); }
    .etapas { list-style: none; margin: 0; padding: 0; display: grid; gap: 2px; font-size: 12px; color: var(--cc-texto-2); }
    .etapas li { display: flex; gap: 6px; align-items: baseline; }
    .marca { width: 12px; flex: none; color: var(--cc-sucesso); }
    .atual { color: var(--cc-texto); }
    .atual .marca::before { content: ''; display: inline-block; width: 8px; height: 8px; border-radius: 50%; background: var(--cc-primaria);
      animation: pulsar 1.1s ease-in-out infinite; }
    .tokens { margin-left: 4px; padding: 0 6px; border-radius: 8px; background: var(--cc-primaria-fundo); color: var(--cc-primaria-texto);
      font: 11px var(--cc-mono); }
    @keyframes pulsar { 50% { opacity: .3; } }
    @media (prefers-reduced-motion: reduce) { .atual .marca::before { animation: none; } }
  `,
})
export class Processamento {
  pendente = input<Pendente | null>(null);
  private agora = signal(Date.now());
  nome = computed(() => agente(this.pendente()?.agente)?.codinome ?? '');
  cor = computed(() => agente(this.pendente()?.agente)?.cor ?? 'inherit');
  fila = computed(() => (this.pendente()?.fila ?? []).map((a) => agente(a)?.codinome).join(', '));
  segundos = computed(() => Math.max(0, Math.round((this.agora() - (this.pendente()?.inicio ?? this.agora())) / 1000)));

  constructor() {
    const relogio = setInterval(() => this.agora.set(Date.now()), 1000);
    inject(DestroyRef).onDestroy(() => clearInterval(relogio));
  }
}

export type { Etapa };
