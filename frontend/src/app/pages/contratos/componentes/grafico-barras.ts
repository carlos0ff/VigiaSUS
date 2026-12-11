import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { Formato, formatar } from '../formato';

export interface Barra {
  chave: string;
  rotulo: string;
  valor: number;
  /** Texto secundário mostrado no tooltip e lido por leitores de tela. */
  detalhe?: string;
  /** Cor da marca (variável CSS); padrão: cor primária. */
  cor?: string;
}

/**
 * Barras horizontais de uma série só: rótulo, barra proporcional e valor.
 * Cada linha é um botão quando `acao` é informada (filtrar pelo item, por exemplo).
 */
@Component({
  selector: 'app-grafico-barras',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (linhas().length) {
      <ul class="barras" [attr.aria-label]="titulo()">
        @for (b of linhas(); track b.chave) {
          <li>
            @if (acao()) {
              <button type="button" class="linha" [class.ativa]="b.chave === selecionada()"
                [attr.aria-pressed]="b.chave === selecionada()"
                [attr.aria-label]="acao() + ' ' + b.rotulo + ': ' + b.texto + (b.detalhe ? ', ' + b.detalhe : '')"
                [attr.title]="b.rotulo + ' · ' + b.textoCompleto + (b.detalhe ? ' · ' + b.detalhe : '')"
                (click)="escolher.emit(b.chave)">
                <ng-container *ngTemplateOutlet="conteudo; context: { $implicit: b }" />
              </button>
            } @else {
              <div class="linha" [attr.title]="b.rotulo + ' · ' + b.textoCompleto + (b.detalhe ? ' · ' + b.detalhe : '')">
                <ng-container *ngTemplateOutlet="conteudo; context: { $implicit: b }" />
              </div>
            }
          </li>
        }
      </ul>
      <ng-template #conteudo let-b>
        <span class="rotulo">{{ b.rotulo }}</span>
        <span class="trilho" aria-hidden="true"><span class="barra" [style.width.%]="b.largura" [style.background]="b.cor"></span></span>
        <span class="valor">{{ b.texto }}</span>
      </ng-template>
    } @else {
      <p class="vazio">{{ vazio() }}</p>
    }
  `,
  imports: [NgTemplateOutlet],
  styles: `
    :host { display: block; }
    .barras { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 2px; }
    .linha { display: grid; grid-template-columns: minmax(0, 38%) minmax(0, 1fr) auto; align-items: center; gap: 10px;
      width: 100%; padding: 5px 6px; border: 0; border-radius: 6px; background: none; color: inherit; text-align: left; font: inherit; }
    button.linha { cursor: pointer; }
    button.linha:hover, button.linha.ativa { background: var(--ci-superficie-2); }
    button.linha:focus-visible { outline: 2px solid var(--ci-foco); outline-offset: 0; }
    .rotulo { font-size: 12px; color: var(--ci-texto); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .trilho { height: 8px; border-radius: 4px; background: var(--ci-trilho); overflow: hidden; }
    .barra { display: block; height: 100%; min-width: 2px; border-radius: 0 4px 4px 0; background: var(--ci-serie-1); }
    .valor { font-size: 12px; color: var(--ci-texto-2); font-variant-numeric: tabular-nums; text-align: right; min-width: 56px; }
    .vazio { margin: 0; padding: 16px 0; font-size: 12px; color: var(--ci-texto-2); }
  `,
})
export class GraficoBarras {
  itens = input.required<Barra[]>();
  formato = input<Formato>('numero');
  titulo = input('');
  /** Verbo do botão de cada linha ("Filtrar por"); sem ele as linhas não são clicáveis. */
  acao = input('');
  selecionada = input<string | null>(null);
  limite = input(8);
  vazio = input('Nenhum dado no recorte.');
  escolher = output<string>();

  linhas = computed(() => {
    const itens = this.itens().slice(0, this.limite());
    const maximo = Math.max(1, ...itens.map((b) => b.valor));
    return itens.map((b) => ({
      ...b,
      largura: (100 * Math.max(0, b.valor)) / maximo,
      texto: formatar(b.valor, this.formato()),
      textoCompleto: formatar(b.valor, this.formato(), false),
      cor: b.cor || null,
    }));
  });
}

