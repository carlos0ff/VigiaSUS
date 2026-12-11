import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Participante, agente, iniciais } from '../agentes';

/** Avatar circular do agente (iniciais na cor do agente) ou da Central; ponto de status opcional. */
@Component({
  selector: 'app-agente-avatar',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span class="avatar" [class.central]="participante() === 'central'" [style.--cor]="cor()" [style.width.px]="tamanho()"
      [style.height.px]="tamanho()" [style.font-size.px]="tamanho() * 0.36" aria-hidden="true">
      @if (participante() === 'central') {
        <svg viewBox="0 0 24 24" [attr.width]="tamanho() * 0.5" [attr.height]="tamanho() * 0.5"><path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M22 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/></svg>
      } @else { {{ texto() }} }
      @if (status()) { <i class="status" [attr.data-status]="status()"></i> }
    </span>
  `,
  styles: `
    :host { display: inline-flex; flex-shrink: 0; }
    .avatar { position: relative; display: inline-grid; place-items: center; border-radius: 50%; font-weight: 700; letter-spacing: .02em;
      color: #fff; background: color-mix(in srgb, var(--cor) 82%, #000); box-shadow: inset 0 0 0 1px rgba(255, 255, 255, .12); }
    .central { background: linear-gradient(135deg, #6366f1, #0e7490); }
    svg { fill: none; stroke: currentColor; stroke-width: 2; stroke-linecap: round; stroke-linejoin: round; }
    .status { position: absolute; right: -1px; bottom: -1px; width: 28%; height: 28%; min-width: 8px; min-height: 8px; border-radius: 50%;
      border: 2px solid var(--cc-lateral, #111113); background: var(--cc-texto-3); }
    .status[data-status='disponivel'] { background: var(--cc-sucesso); }
    .status[data-status='ocupado'] { background: var(--cc-primaria); animation: pulsar 1.2s ease-in-out infinite; }
    .status[data-status='indisponivel'] { background: var(--cc-erro); }
    @keyframes pulsar { 50% { opacity: .35; } }
    @media (prefers-reduced-motion: reduce) { .status { animation: none !important; } }
  `,
})
export class AgenteAvatar {
  participante = input.required<Participante | string | undefined>();
  tamanho = input(36);
  status = input<'disponivel' | 'ocupado' | 'indisponivel' | null>(null);
  cor = computed(() => agente(this.participante() as string)?.cor ?? '#6366f1');
  texto = computed(() => {
    const a = agente(this.participante() as string);
    return a ? iniciais(a) : '?';
  });
}
