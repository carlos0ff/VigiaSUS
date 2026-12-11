import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { Inline, markdown } from '../markdown';

/**
 * Desenha a árvore do Markdown (markdown.ts) com o template do Angular: o texto entra sempre
 * por interpolação. Referências a achados viram botões de citação (CitationComponent).
 */
@Component({
  selector: 'app-markdown',
  imports: [NgTemplateOutlet],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (b of blocos(); track $index) {
      @switch (b.t) {
        @case ('p') { <p><ng-container *ngTemplateOutlet="linha; context: { $implicit: b.inl }" /></p> }
        @case ('h') { <p class="titulo" role="heading" [attr.aria-level]="b.n + 2"><ng-container *ngTemplateOutlet="linha; context: { $implicit: b.inl }" /></p> }
        @case ('ul') { <ul>@for (it of b.itens; track $index) { <li><ng-container *ngTemplateOutlet="linha; context: { $implicit: it }" /></li> }</ul> }
        @case ('ol') { <ol>@for (it of b.itens; track $index) { <li><ng-container *ngTemplateOutlet="linha; context: { $implicit: it }" /></li> }</ol> }
        @case ('quote') { <blockquote>@for (l of b.linhas; track $index) { <p><ng-container *ngTemplateOutlet="linha; context: { $implicit: l }" /></p> }</blockquote> }
        @case ('code') { <pre [attr.data-lang]="b.lang || null"><code>{{ b.v }}</code></pre> }
        @case ('hr') { <hr /> }
        @case ('table') {
          <div class="tabela"><table>
            <thead><tr>@for (c of b.cab; track $index) { <th scope="col"><ng-container *ngTemplateOutlet="linha; context: { $implicit: c }" /></th> }</tr></thead>
            <tbody>@for (l of b.linhas; track $index) { <tr>@for (c of l; track $index) { <td><ng-container *ngTemplateOutlet="linha; context: { $implicit: c }" /></td> }</tr> }</tbody>
          </table></div>
        }
      }
    }
    <ng-template #linha let-inl>
      @for (x of $any(inl); track $index) {
        @switch (x.t) {
          @case ('b') { <strong>{{ x.v }}</strong> }
          @case ('i') { <em>{{ x.v }}</em> }
          @case ('code') { <code class="inline">{{ x.v }}</code> }
          @case ('ref') {
            @if (citavel()) {
              <button type="button" class="ref" [attr.aria-label]="'Ver o achado ' + x.v + ' no relatório'" [title]="'Ver o achado ' + x.v"
                (click)="citar.emit(x.v)">{{ x.v }}</button>
            } @else { <span class="ref">{{ x.v }}</span> }
          }
          @case ('rotulo') { <span class="rotulo" title="Pessoa ou empresa pseudonimizada">{{ x.v }}</span> }
          @default { {{ x.v }} }
        }
      }
    </ng-template>
  `,
  styles: `
    :host { display: block; overflow-wrap: anywhere; }
    p { margin: 0 0 6px; }
    p:last-child, ul:last-child, ol:last-child { margin-bottom: 0; }
    .titulo { font-weight: 700; margin-top: 4px; }
    ul, ol { margin: 2px 0 6px; padding-left: 20px; }
    li { margin: 2px 0; }
    blockquote { margin: 4px 0 6px; padding: 2px 10px; border-left: 3px solid var(--cc-borda-forte); color: var(--cc-texto-2); }
    pre { margin: 4px 0 6px; padding: 8px 10px; border-radius: 6px; background: rgba(0, 0, 0, .28); overflow-x: auto; font: 12px/1.5 var(--cc-mono); }
    code.inline { padding: 1px 4px; border-radius: 4px; background: rgba(127, 127, 127, .18); font: .9em var(--cc-mono); }
    hr { border: 0; border-top: 1px solid var(--cc-borda); margin: 8px 0; }
    .tabela { overflow-x: auto; margin: 4px 0 6px; }
    table { border-collapse: collapse; font-size: 12.5px; }
    th, td { padding: 4px 8px; border: 1px solid var(--cc-borda); text-align: left; vertical-align: top; }
    th { background: rgba(127, 127, 127, .1); font-weight: 600; }
    .ref { display: inline; padding: 0 4px; border: 0; border-radius: 4px; background: var(--cc-ref-fundo); color: var(--cc-primaria-texto);
      font: 600 .86em var(--cc-mono); cursor: pointer; }
    span.ref { cursor: default; }
    button.ref:hover { text-decoration: underline; }
    button.ref:focus-visible { outline: 2px solid var(--cc-foco); outline-offset: 1px; }
    .rotulo { padding: 0 4px; border-radius: 4px; background: var(--cc-rotulo-fundo); font: .86em var(--cc-mono); }
  `,
})
export class MarkdownView {
  texto = input.required<string>();
  citavel = input(true);
  citar = output<string>();
  blocos = computed(() => markdown(this.texto()));
  protected tipo(x: Inline) {
    return x.t;
  }
}
