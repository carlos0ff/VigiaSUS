import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { Icone, NomeIcone } from '../../../shared/icone';

export interface Variacao {
  texto: string;
  sentido: 'sobe' | 'desce' | 'estavel';
  descricao: string;
}

/** Cartão de indicador: valor principal, descrição curta e, quando houver, a variação no tempo. */
@Component({
  selector: 'app-indicador',
  imports: [Icone],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="topo">
      <span class="rotulo">{{ rotulo() }}</span>
      <app-icone [nome]="icone()" [tamanho]="15" class="icone" [class.icone-alerta]="destaque()" />
    </div>
    @if (carregando()) {
      <span class="osso osso-valor"></span>
      <span class="osso osso-texto"></span>
      <span class="sr-only">Calculando {{ rotulo() }}…</span>
    } @else {
      <strong class="valor" [attr.title]="titulo() || null">{{ valor() }}</strong>
      <span class="descricao">
        @if (variacao(); as v) {
          <span class="variacao" [attr.data-sentido]="v.sentido" [attr.title]="v.descricao">
            <app-icone [nome]="v.sentido === 'desce' ? 'trending-down' : 'trending-up'" [tamanho]="12" />
            {{ v.texto }}<span class="sr-only"> {{ v.descricao }}</span>
          </span>
        }
        {{ descricao() }}
      </span>
    }
  `,
  styles: `
    :host { display: flex; flex-direction: column; gap: 4px; min-width: 0; padding: 12px 14px;
      background: var(--ci-superficie); border: 1px solid var(--ci-borda); border-radius: 8px; }
    .topo { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
    .rotulo { font-size: 12px; font-weight: 500; color: var(--ci-texto-2); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .icone { color: var(--ci-texto-3); }
    .icone-alerta { color: var(--ci-risco-alto-texto); }
    .valor { font-size: 22px; line-height: 28px; font-weight: 600; letter-spacing: -0.01em; color: var(--ci-texto);
      font-variant-numeric: tabular-nums; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .descricao { font-size: 12px; line-height: 16px; color: var(--ci-texto-2); min-height: 16px; }
    .variacao { display: inline-flex; align-items: center; gap: 3px; margin-right: 4px; font-weight: 500;
      color: var(--ci-texto); font-variant-numeric: tabular-nums; }
    .variacao[data-sentido='desce'] app-icone { color: var(--ci-texto-2); }
    .variacao[data-sentido='sobe'] app-icone { color: var(--ci-primaria-texto); }
    .osso { display: block; border-radius: 4px; background: var(--ci-osso); animation: pulsar 1.4s ease-in-out infinite; }
    .osso-valor { width: 60%; height: 28px; }
    .osso-texto { width: 85%; height: 14px; }
    @keyframes pulsar { 50% { opacity: .45; } }
    @media (prefers-reduced-motion: reduce) { .osso { animation: none; } }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
  `,
})
export class Indicador {
  rotulo = input.required<string>();
  valor = input<string>('—');
  titulo = input<string>('');
  descricao = input<string>('');
  icone = input.required<NomeIcone>();
  variacao = input<Variacao | null>(null);
  carregando = input(false);
  destaque = input(false);
}
