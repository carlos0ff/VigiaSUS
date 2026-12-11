import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { NIVEIS, NivelRisco } from '../risco';
import { porcentagem } from '../formato';

/**
 * Contratos por nível de risco: barra empilhada (proporção) e lista com rótulo, quantidade e participação.
 * Cada nível é um botão que filtra o recorte por ele.
 */
@Component({
  selector: 'app-distribuicao-risco',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="pilha" aria-hidden="true">
      @for (n of linhas(); track n.id) {
        @if (n.contratos) { <span [attr.data-nivel]="n.id" [style.flex-grow]="n.peso"></span> }
      }
    </div>
    <ul aria-label="Contratos por nível de risco">
      @for (n of linhas(); track n.id) {
        <li>
          <button type="button" [class.ativa]="selecionado() === n.id" [attr.aria-pressed]="selecionado() === n.id"
            [attr.aria-label]="'Filtrar risco ' + n.nome + ': ' + n.texto + ' contratos, ' + n.parte"
            [attr.title]="n.descricao" (click)="escolher.emit(n.id)">
            <i [attr.data-nivel]="n.id" aria-hidden="true"></i>
            <span class="nome">{{ n.nome }}</span>
            <span class="qtd">{{ n.texto }}</span>
            <span class="parte">{{ n.parte }}</span>
          </button>
        </li>
      }
    </ul>
  `,
  styles: `
    :host { display: block; }
    .pilha { display: flex; gap: 2px; height: 10px; margin-bottom: 10px; border-radius: 5px; overflow: hidden; background: var(--ci-trilho); }
    .pilha span { min-width: 4px; flex-basis: 0; }
    ul { list-style: none; margin: 0; padding: 0; display: grid; gap: 1px; }
    button { display: grid; grid-template-columns: 10px minmax(0, 1fr) auto 52px; align-items: center; gap: 8px; width: 100%;
      padding: 5px 6px; border: 0; border-radius: 6px; background: none; color: var(--ci-texto); font: inherit; font-size: 12px;
      text-align: left; cursor: pointer; }
    button:hover, button.ativa { background: var(--ci-superficie-2); }
    button:focus-visible { outline: 2px solid var(--ci-foco); outline-offset: 0; }
    i { width: 10px; height: 10px; border-radius: 3px; }
    .qtd { font-variant-numeric: tabular-nums; font-weight: 500; }
    .parte { font-variant-numeric: tabular-nums; color: var(--ci-texto-2); text-align: right; }
    [data-nivel='sem'] { background: var(--ci-risco-sem); }
    i[data-nivel='sem'] { background: transparent; border: 1px solid var(--ci-texto-3); }
    [data-nivel='baixo'] { background: var(--ci-risco-baixo); }
    [data-nivel='moderado'] { background: var(--ci-risco-moderado); }
    [data-nivel='elevado'] { background: var(--ci-risco-elevado); }
    [data-nivel='alto'] { background: var(--ci-risco-alto); }
    [data-nivel='critico'] { background: var(--ci-risco-critico); }
  `,
})
export class DistribuicaoRisco {
  risco = input.required<{ nivel: NivelRisco; contratos: number }[]>();
  selecionado = input<string | null>(null);
  escolher = output<NivelRisco>();

  linhas = computed(() => {
    const por = new Map(this.risco().map((r) => [r.nivel, r.contratos]));
    const total = this.risco().reduce((t, r) => t + r.contratos, 0);
    // Na barra, os níveis com indícios ganham peso mínimo visível: "sem indícios" costuma ser quase tudo.
    return NIVEIS.map((n) => {
      const contratos = por.get(n.id) ?? 0;
      return {
        ...n, contratos, texto: contratos.toLocaleString('pt-BR'), parte: porcentagem(contratos, total, 2),
        peso: n.id === 'sem' ? contratos : Math.max(contratos, contratos ? total * 0.02 : 0),
      };
    });
  });
}
