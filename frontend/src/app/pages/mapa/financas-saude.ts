import { Component, computed, input, linkedSignal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { ExercicioFinancas, Financas, ParcelaSaude } from '../../services/mapa.service';
import { reais, variacao } from './bloco-financas';
import { fracao, numero, pct, porHabitante, reaisExato } from './formato';

/** Linha da comparação entre dois exercícios. */
interface LinhaComparacao {
  rotulo: string;
  antigo: number | null;
  recente: number | null;
  formato: 'reais' | 'pct';
  dica?: string;
}

/**
 * Finanças da saúde na ficha territorial: um exercício por vez, ou dois lado a lado.
 *
 * Todos os números vêm da Declaração de Contas Anuais devolvida pelo backend.
 * As razões (repasse por habitante, fatia do SUS na receita, variações) são
 * calculadas aqui, a partir desses mesmos valores, e dizem sobre qual base.
 */
@Component({
  selector: 'app-financas-saude',
  template: `
  @let f = financas();
  @if (!f.disponivel) {
    <p class="aviso">{{ f.motivo }}</p>
  } @else {
    <div class="barra-modos" role="tablist" aria-label="Exercício exibido">
      @for (x of f.exercicios; track x.exercicio) {
        <button type="button" role="tab" [attr.aria-selected]="modo() === $index" [class.ativo]="modo() === $index"
                (click)="modo.set($index)">{{ x.exercicio }}</button>
      }
      @if (f.exercicios.length > 1) {
        <button type="button" role="tab" [attr.aria-selected]="modo() === 'comparar'" [class.ativo]="modo() === 'comparar'"
                (click)="modo.set('comparar')">
          <svg viewBox="0 0 16 16" fill="none" aria-hidden="true"><path d="M5 3v10M11 3v10M2 6h6M8 10h6" stroke="currentColor" stroke-width="1.3" stroke-linecap="round"/></svg>
          Comparar anos
        </button>
      }
    </div>

    @if (modo() === 'comparar') {
      @let c = comparacao()!;
      <div class="cartao comparar">
        <div class="comp-cab">
          <span></span>
          <span class="leg"><i class="ponto antigo"></i>{{ c.antigo.exercicio }}</span>
          <span class="leg"><i class="ponto recente"></i>{{ c.recente.exercicio }}</span>
          <span class="leg dir">Variação</span>
        </div>
        @for (l of c.linhas; track l.rotulo) {
          @let maximo = maior(l);
          @let v = l.formato === 'pct' ? diferencaPp(l) : variacao(l.recente, l.antigo);
          <div class="comp-linha">
            <span class="rot" [attr.title]="l.dica ?? null">{{ l.rotulo }}</span>
            <div class="celula">
              <span class="valor mono" [attr.title]="l.formato === 'reais' ? exato(l.antigo) : null">{{ formatar(l.antigo, l.formato) }}</span>
              <div class="trilho"><div class="enchimento antigo" [style.width.%]="largura(l.antigo, maximo)"></div></div>
            </div>
            <div class="celula">
              <span class="valor mono" [attr.title]="l.formato === 'reais' ? exato(l.recente) : null">{{ formatar(l.recente, l.formato) }}</span>
              <div class="trilho"><div class="enchimento recente" [style.width.%]="largura(l.recente, maximo)"></div></div>
            </div>
            <span class="dir">
              @if (v != null) {
                <span class="selo-var" [class.queda]="v < 0">{{ v < 0 ? '▼' : '▲' }} {{ sinal(v) }}{{ l.formato === 'pct' ? numeroPp(v) + ' p.p.' : pct(abs(v)) }}</span>
              } @else { <span class="mudo">—</span> }
            </span>
          </div>
        }

        @if (c.subfuncoes.length) {
          <p class="titulo-sec">Onde a saúde gastou · {{ c.antigo.exercicio }} vs {{ c.recente.exercicio }}</p>
          @for (s of c.subfuncoes; track s.codigo) {
            @let maximo = c.maxSub;
            <div class="sub-linha">
              <span class="rot">{{ s.nome }}</span>
              <div class="pares">
                <div class="trilho fino"><div class="enchimento antigo" [style.width.%]="largura(s.antigo, maximo)"></div></div>
                <div class="trilho fino"><div class="enchimento recente" [style.width.%]="largura(s.recente, maximo)"></div></div>
              </div>
              <span class="valor mono dir" [attr.title]="exato(s.antigo) + ' → ' + exato(s.recente)">{{ reais(s.antigo) }} → {{ reais(s.recente) }}</span>
            </div>
          }
        }
        <p class="nota">Valores nominais, sem correção pela inflação. Variação de percentuais em pontos percentuais (p.p.).
          Repasse por habitante dos dois anos calculado sobre a mesma população estimada{{ anoPopulacao() ? ' de ' + anoPopulacao() : '' }}.</p>
      </div>
    } @else {
      @let e = atual()!;
      @let a = anterior();
      @let pop = populacaoDe(e);
      @let fatiaSus = fracao(e.transferenciasSus, e.receitaTotal);
      @let susHab = porHabitante(e.transferenciasSus, pop);

      <div class="grade-2">
        <article class="cartao destaque">
          <div class="cab">
            <span class="rotulo">Receita total</span>
            @if (a) { <ng-container *ngTemplateOutlet="selo; context: { v: variacao(e.receitaTotal, a.receitaTotal), ano: a.exercicio }" /> }
          </div>
          <p class="grande mono" tabindex="0" [attr.aria-label]="exato(e.receitaTotal)">{{ reais(e.receitaTotal) }}
            <span class="dica" role="tooltip">{{ exato(e.receitaTotal) }}</span></p>
          @let receitaHab = porHabitante(e.receitaTotal, pop);
          @let fatiaSaude = fracao(e.saudePaga, e.receitaTotal);
          @if (fatiaSaude != null) {
            <div class="proporcao">
              <div class="prop-cab"><span>Pago em saúde sobre a receita</span><span class="mono forte">{{ pct(fatiaSaude) }}</span></div>
              <div class="trilho"><div class="enchimento recente" [style.width.%]="limitar(fatiaSaude)"></div></div>
            </div>
          }
          <div class="per-capita">
            <span>Receita per capita</span>
            @if (receitaHab != null) {
              <span class="mono forte" [attr.title]="exato(receitaHab)">{{ reaisHab(receitaHab) }}<small> / hab.</small></span>
            } @else { <span class="mudo">sem população</span> }
          </div>
          <p class="rodape-card">Toda a receita arrecadada no exercício, segundo a DCA.</p>
        </article>

        <article class="cartao destaque">
          <div class="cab">
            <span class="rotulo">Transferências SUS recebidas</span>
            @if (a) { <ng-container *ngTemplateOutlet="selo; context: { v: variacao(e.transferenciasSus, a.transferenciasSus), ano: a.exercicio }" /> }
          </div>
          <p class="grande mono" tabindex="0" [attr.aria-label]="exato(e.transferenciasSus)">{{ reais(e.transferenciasSus) }}
            <span class="dica" role="tooltip">{{ exato(e.transferenciasSus) }}</span></p>
          @if (fatiaSus != null) {
            <div class="proporcao">
              <div class="prop-cab"><span>Representatividade na receita total</span><span class="mono forte">{{ pct(fatiaSus) }}</span></div>
              <div class="trilho"><div class="enchimento recente" [style.width.%]="limitar(fatiaSus)"></div></div>
            </div>
          }
          <div class="per-capita">
            <span>Repasse SUS per capita</span>
            @if (susHab != null) {
              <span class="mono forte" [attr.title]="exato(susHab)">{{ reaisHab(susHab) }}<small> / hab.</small></span>
            } @else { <span class="mudo">sem população</span> }
          </div>
          @if (susHab != null) {
            <p class="rodape-card">Sobre {{ numero(pop) }} habitantes{{ anoPopulacao() ? ' (estimativa IBGE ' + anoPopulacao() + ')' : '' }}.</p>
          }
        </article>
      </div>

      <div class="grade-4">
        <div class="mini"><span>Despesa total paga</span><strong class="mono" [attr.title]="exato(e.despesaTotal)">{{ reais(e.despesaTotal) }}</strong></div>
        <div class="mini acento"><span>Pago em saúde</span><strong class="mono" [attr.title]="exato(e.saudePaga)">{{ reais(e.saudePaga) }}</strong>
          @if (e.percentualSaude != null) { <small>{{ pct(e.percentualSaude) }} da despesa</small> }</div>
        <div class="mini"><span>Saúde por habitante</span><strong class="mono" [attr.title]="exato(e.saudePorHabitante)">{{ reaisHab(e.saudePorHabitante) }}</strong></div>
        <div class="mini"><span>Transferências SUS / saúde paga</span><strong class="mono">{{ pct(e.coberturaSus) }}</strong></div>
      </div>

      <div class="grade-2 detalhe">
        <div class="cartao">
          <p class="titulo-sec">Onde a saúde gastou</p>
          @for (s of e.subfuncoes; track s.codigo) {
            <div class="barra-item">
              <div class="prop-cab"><span>{{ s.nome }}</span><span class="mono" [attr.title]="exato(s.valor)">{{ reais(s.valor) }} <span class="mudo">· {{ pct(s.percentual) }}</span></span></div>
              <div class="trilho fino"><div class="enchimento recente" [style.width.%]="limitar(s.percentual)"></div></div>
            </div>
          } @empty { <p class="mudo pequeno">Subfunções não declaradas neste exercício.</p> }
        </div>
        <div class="cartao">
          <p class="titulo-sec">De onde veio o dinheiro do SUS</p>
          @for (o of e.origem ?? []; track o.codigo) {
            <div class="barra-item">
              <div class="prop-cab"><span>{{ o.nome }}</span><span class="mono" [attr.title]="exato(o.valor)">{{ reais(o.valor) }} <span class="mudo">· {{ pct(o.percentual) }}</span></span></div>
              <div class="trilho fino"><div class="enchimento" [class.recente]="o.codigo !== 'transf-sus-estado'" [class.estado]="o.codigo === 'transf-sus-estado'" [style.width.%]="limitar(o.percentual)"></div></div>
            </div>
          } @empty { <p class="mudo pequeno">Transferências do SUS não declaradas ou ainda não importadas para este exercício.</p> }
          @if (e.blocosUniao?.length) {
            <p class="sub-sec">Repasse federal de custeio por bloco</p>
            @for (b of e.blocosUniao ?? []; track b.codigo) {
              <div class="linha-chave"><span>{{ b.nome }}</span><span class="mono" [attr.title]="exato(b.valor)">{{ reais(b.valor) }}</span></div>
            }
          }
          <div class="linha-chave topo-borda"><span>Saúde empenhada · liquidada · paga</span>
            <span class="mono">{{ reais(e.saudeEmpenhada) }} · {{ reais(e.saudeLiquidada) }} · {{ reais(e.saudePaga) }}</span></div>
          @if (e.municipiosTotal > 1) {
            <div class="linha-chave"><span>Municípios que declararam</span><span class="mono">{{ e.municipiosComDado }} de {{ e.municipiosTotal }}</span></div>
          }
        </div>
      </div>
    }

    <p class="fonte">{{ f.fonte }} · Declaração de Contas Anuais · atualizado {{ data(f.ultimaAtualizacao) }}. {{ f.observacao }}
      Quantidade de repasses e valores por portaria: indisponível — exige os dados do Fundo Nacional de Saúde, ainda não integrados.</p>
  }

  <ng-template #selo let-v="v" let-ano="ano">
    @if (v != null) {
      <span class="selo-var" [class.queda]="v < 0" [attr.title]="'Variação nominal em relação a ' + ano">{{ v < 0 ? '▼' : '▲' }} {{ sinal(v) }}{{ pct(abs(v)) }} vs {{ ano }}</span>
    }
  </ng-template>
  `,
  imports: [NgTemplateOutlet],
  styles: [`
    :host { display: block; }
    .aviso { font-size: 13px; color: var(--text-muted); }
    .barra-modos { display: inline-flex; gap: 2px; padding: 3px; border-radius: 8px; background: var(--surface); border: 1px solid var(--border); margin-bottom: 14px; }
    .barra-modos button { display: inline-flex; align-items: center; gap: 6px; font-size: 12px; padding: 5px 12px; border-radius: 6px; border: none; background: transparent; color: var(--text-muted); transition: background .15s, color .15s; }
    .barra-modos button:hover { color: var(--text); }
    .barra-modos button.ativo { background: var(--surface-3); color: var(--text); box-shadow: 0 1px 2px rgba(0,0,0,.4), inset 0 0 0 1px var(--border-2); }
    .barra-modos svg { width: 13px; height: 13px; }
    .cartao { background: var(--surface); border: 1px solid var(--border); border-radius: 10px; padding: 16px; }
    .grade-2 { display: grid; grid-template-columns: 1fr; gap: 12px; }
    .grade-4 { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 1px; margin: 12px 0; background: var(--border); border: 1px solid var(--border); border-radius: 10px; overflow: hidden; }
    @media (min-width: 768px) { .grade-2 { grid-template-columns: 1fr 1fr; } .grade-4 { grid-template-columns: repeat(4, minmax(0, 1fr)); } }
    .cab { display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap; }
    .rotulo { font-size: 12px; color: var(--text-dim); }
    .grande { position: relative; display: inline-block; font-size: 30px; font-weight: 650; letter-spacing: -0.02em; color: var(--text); margin: 10px 0 6px; cursor: help; outline: none; }
    .dica { position: absolute; left: 0; bottom: calc(100% + 6px); white-space: nowrap; font-size: 12px; font-weight: 500; letter-spacing: 0; padding: 5px 8px; border-radius: 6px; background: var(--surface-3); border: 1px solid var(--border-2); color: var(--text); box-shadow: 0 8px 20px rgba(0,0,0,.45); opacity: 0; transform: translateY(3px); pointer-events: none; transition: opacity .12s, transform .12s; z-index: 5; }
    .grande:hover .dica, .grande:focus-visible .dica { opacity: 1; transform: none; }
    .rodape-card { font-size: 11px; color: var(--text-muted); margin-top: 6px; }
    .selo-var { font-size: 11px; font-weight: 550; padding: 2px 7px; border-radius: 999px; color: var(--accent); background: var(--accent-glow); border: 1px solid var(--accent-borda); white-space: nowrap; font-variant-numeric: tabular-nums; }
    .selo-var.queda { color: #fca5a5; background: rgba(248,113,113,.1); border-color: rgba(248,113,113,.3); }
    .proporcao { margin-top: 10px; }
    .prop-cab { display: flex; justify-content: space-between; gap: 8px; font-size: 12px; color: var(--text-dim); margin-bottom: 5px; }
    .forte { color: var(--text); font-weight: 600; }
    .trilho { height: 6px; border-radius: 999px; background: var(--surface-3); overflow: hidden; }
    .trilho.fino { height: 4px; }
    .enchimento { height: 100%; border-radius: 999px; transition: width .35s cubic-bezier(.2,.8,.2,1); }
    .enchimento.recente { background: var(--accent); }
    .enchimento.antigo { background: #78716c; }
    .enchimento.estado { background: #a78bfa; }
    .per-capita { display: flex; justify-content: space-between; align-items: baseline; gap: 8px; margin-top: 12px; padding-top: 10px; border-top: 1px dashed var(--border-2); font-size: 12px; color: var(--text-dim); }
    .per-capita .forte { font-size: 16px; }
    .per-capita small { font-size: 11px; color: var(--text-muted); font-weight: 400; }
    .mini { background: var(--surface); padding: 12px 14px; display: flex; flex-direction: column; gap: 3px; min-width: 0; }
    .mini span { font-size: 11px; color: var(--text-muted); }
    .mini strong { font-size: 16px; font-weight: 600; color: var(--text); }
    .mini small { font-size: 11px; color: var(--text-dim); }
    .mini.acento strong { color: var(--accent); }
    .titulo-sec { font-size: 12px; font-weight: 600; color: var(--text); margin-bottom: 10px; }
    .sub-sec { font-size: 11px; color: var(--text-muted); margin: 12px 0 4px; }
    .barra-item { margin-bottom: 9px; }
    .barra-item .prop-cab span:first-child::first-letter { text-transform: uppercase; }
    .linha-chave { display: flex; justify-content: space-between; gap: 8px; font-size: 12px; color: var(--text-dim); padding: 3px 0; }
    .linha-chave .mono { color: var(--text); }
    .linha-chave span:first-child::first-letter { text-transform: uppercase; }
    .topo-borda { border-top: 1px solid var(--border); margin-top: 10px; padding-top: 8px; }
    .mudo { color: var(--text-muted); }
    .pequeno { font-size: 12px; }
    .fonte { font-size: 11px; color: var(--text-muted); margin-top: 12px; line-height: 1.5; }
    .comparar { overflow-x: auto; }
    .comp-cab, .comp-linha { display: grid; grid-template-columns: minmax(150px, 1.3fr) minmax(110px, 1fr) minmax(110px, 1fr) 110px; gap: 14px; align-items: center; min-width: 560px; }
    .comp-cab { font-size: 11px; color: var(--text-muted); padding-bottom: 8px; border-bottom: 1px solid var(--border); }
    .comp-linha { padding: 9px 0; border-bottom: 1px solid var(--border); }
    .comp-linha .rot { font-size: 12px; color: var(--text-dim); }
    .celula { display: flex; flex-direction: column; gap: 5px; }
    .celula .valor { font-size: 13px; color: var(--text); }
    .leg { display: inline-flex; align-items: center; gap: 6px; }
    .ponto { width: 8px; height: 8px; border-radius: 2px; display: inline-block; }
    .ponto.antigo { background: #78716c; } .ponto.recente { background: var(--accent); }
    .dir { justify-self: end; text-align: right; }
    .sub-linha { display: grid; grid-template-columns: minmax(150px, 1.3fr) minmax(0, 2fr) 170px; gap: 14px; align-items: center; padding: 5px 0; min-width: 560px; }
    .sub-linha .rot { font-size: 12px; color: var(--text-dim); }
    .sub-linha .rot::first-letter { text-transform: uppercase; }
    .sub-linha .valor { font-size: 11px; color: var(--text-dim); }
    .pares { display: grid; gap: 3px; }
    .comparar .titulo-sec { margin-top: 18px; }
    .nota { font-size: 11px; color: var(--text-muted); margin-top: 12px; }
    .mono { font-variant-numeric: tabular-nums; }
  `],
})
export class FinancasSaudeComponent {
  financas = input.required<Financas>();
  /** População da localidade, usada quando o exercício não traz a sua. */
  populacao = input<number | null>(null);
  anoPopulacao = input<number | null>(null);

  readonly reais = reais;
  readonly variacao = variacao;
  readonly pct = pct;
  readonly numero = numero;
  readonly fracao = fracao;
  readonly porHabitante = porHabitante;

  /** Índice do exercício exibido, ou "comparar"; volta ao mais recente quando a localidade muda. */
  modo = linkedSignal<Financas, number | 'comparar'>({ source: this.financas, computation: () => 0 });

  atual = computed<ExercicioFinancas | undefined>(() => {
    const m = this.modo();
    return m === 'comparar' ? undefined : this.financas().exercicios[m];
  });
  anterior = computed<ExercicioFinancas | undefined>(() => {
    const m = this.modo();
    return m === 'comparar' ? undefined : this.financas().exercicios[m + 1];
  });

  /** Os dois exercícios mais recentes, do mais antigo para o mais novo. */
  comparacao = computed(() => {
    const ex = this.financas().exercicios;
    if (ex.length < 2) return null;
    const recente = ex[0], antigo = ex[1];
    const linhas: LinhaComparacao[] = [
      { rotulo: 'Receita total', antigo: antigo.receitaTotal, recente: recente.receitaTotal, formato: 'reais' },
      { rotulo: 'Transferências SUS recebidas', antigo: antigo.transferenciasSus, recente: recente.transferenciasSus, formato: 'reais' },
      { rotulo: 'Repasse SUS per capita', formato: 'reais',
        antigo: porHabitante(antigo.transferenciasSus, this.populacaoDe(antigo)),
        recente: porHabitante(recente.transferenciasSus, this.populacaoDe(recente)) },
      { rotulo: 'SUS na receita total', formato: 'pct',
        antigo: fracao(antigo.transferenciasSus, antigo.receitaTotal),
        recente: fracao(recente.transferenciasSus, recente.receitaTotal) },
      { rotulo: 'Despesa total paga', antigo: antigo.despesaTotal, recente: recente.despesaTotal, formato: 'reais' },
      { rotulo: 'Pago em saúde', antigo: antigo.saudePaga, recente: recente.saudePaga, formato: 'reais' },
      { rotulo: 'Fatia da despesa em saúde', antigo: antigo.percentualSaude, recente: recente.percentualSaude, formato: 'pct' },
      { rotulo: 'Saúde por habitante', antigo: antigo.saudePorHabitante, recente: recente.saudePorHabitante, formato: 'reais' },
    ];
    const porCodigo = new Map<string, { codigo: string; nome: string; antigo: number | null; recente: number | null }>();
    const juntar = (lista: ParcelaSaude[], lado: 'antigo' | 'recente') => {
      for (const s of lista) {
        const atual = porCodigo.get(s.codigo) ?? { codigo: s.codigo, nome: s.nome, antigo: null, recente: null };
        atual[lado] = s.valor;
        porCodigo.set(s.codigo, atual);
      }
    };
    juntar(antigo.subfuncoes, 'antigo');
    juntar(recente.subfuncoes, 'recente');
    const subfuncoes = [...porCodigo.values()].sort((a, b) => (b.recente ?? 0) - (a.recente ?? 0));
    const maxSub = Math.max(0, ...subfuncoes.flatMap(s => [s.antigo ?? 0, s.recente ?? 0]));
    return { antigo, recente, linhas, subfuncoes, maxSub };
  });

  populacaoDe(e: ExercicioFinancas): number | null {
    return e.populacao ?? this.populacao();
  }

  formatar(v: number | null, formato: 'reais' | 'pct'): string {
    if (formato === 'pct') return pct(v);
    return v != null && Math.abs(v) < 1e4 ? this.reaisHab(v) : reais(v);
  }

  /** Valores por habitante com centavos: R$ 453,57. */
  reaisHab(v: number | null): string {
    return v == null ? '—' : 'R$ ' + numero(v, 2);
  }

  exato(v: number | null | undefined): string {
    return reaisExato(v);
  }

  maior(l: LinhaComparacao): number {
    return Math.max(l.antigo ?? 0, l.recente ?? 0);
  }

  largura(v: number | null, maximo: number): number {
    return v == null || maximo <= 0 ? 0 : Math.max(2, (v / maximo) * 100);
  }

  diferencaPp(l: LinhaComparacao): number | null {
    return l.antigo == null || l.recente == null ? null : l.recente - l.antigo;
  }

  numeroPp(v: number): string {
    return numero(Math.abs(v), 1);
  }

  abs(v: number): number {
    return Math.abs(v);
  }

  sinal(v: number): string {
    return v > 0 ? '+' : v < 0 ? '−' : '';
  }

  limitar(v: number | null): number {
    return v == null ? 0 : Math.max(0, Math.min(100, v));
  }

  data(iso: string | null): string {
    return iso ? new Date(iso).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' }) : '—';
  }
}
