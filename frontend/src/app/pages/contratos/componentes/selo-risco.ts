import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { FORMULA_RISCO, NivelRisco, nomeNivel } from '../risco';

/**
 * Nível de risco em texto, com a cor como reforço (nunca só a cor) e a pontuação de 0 a 100.
 * A explicação da fórmula fica no title e no texto para leitores de tela.
 */
@Component({
  selector: 'app-selo-risco',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span class="selo" [attr.data-nivel]="nivel()" [attr.title]="'Risco ' + nome() + ' · ' + pontuacao() + '/100. ' + formula">
      <i aria-hidden="true"></i>
      @if (nivel() === 'sem') {
        <span class="nome">Sem indícios</span>
      } @else {
        <span class="nome">{{ nome() }}</span><span class="pontos">{{ pontuacao() }}</span>
        <span class="sr-only">de 100 pontos</span>
      }
    </span>
  `,
  styles: `
    :host { display: inline-flex; }
    .selo { display: inline-flex; align-items: center; gap: 6px; height: 22px; padding: 0 8px; border-radius: 11px;
      font-size: 12px; font-weight: 500; white-space: nowrap; color: var(--ci-texto); background: var(--ci-superficie-2);
      border: 1px solid var(--ci-borda); }
    i { width: 8px; height: 8px; border-radius: 50%; background: var(--cor); }
    .pontos { font-variant-numeric: tabular-nums; color: var(--ci-texto-2); }
    .selo[data-nivel='sem'] { color: var(--ci-texto-2); background: transparent; }
    .selo[data-nivel='sem'] i { background: transparent; border: 1px solid var(--ci-texto-3); }
    .selo[data-nivel='baixo'] { --cor: var(--ci-risco-baixo); }
    .selo[data-nivel='moderado'] { --cor: var(--ci-risco-moderado); }
    .selo[data-nivel='elevado'] { --cor: var(--ci-risco-elevado); background: var(--ci-risco-elevado-fundo); border-color: var(--ci-risco-elevado-borda); }
    .selo[data-nivel='alto'] { --cor: var(--ci-risco-alto); background: var(--ci-risco-alto-fundo); border-color: var(--ci-risco-alto-borda); }
    .selo[data-nivel='critico'] { --cor: var(--ci-risco-critico); background: var(--ci-risco-alto-fundo); border-color: var(--ci-risco-critico);
      color: var(--ci-risco-alto-texto); }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
  `,
})
export class SeloRisco {
  nivel = input.required<NivelRisco>();
  pontuacao = input(0);
  nome = computed(() => nomeNivel(this.nivel()));
  readonly formula = FORMULA_RISCO;
}
