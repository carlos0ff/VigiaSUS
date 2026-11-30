import { Component, computed, input, linkedSignal } from '@angular/core';
import { ExercicioFinancas, Financas } from '../../services/mapa.service';

/** R$ 1,23 bi / R$ 456,7 mi / R$ 12,3 mil — curto o bastante para o painel lateral. */
export function reais(valor: number | null | undefined): string {
  if (valor == null) return '—';
  const abs = Math.abs(valor);
  const fmt = (v: number, casas: number) => v.toLocaleString('pt-BR', { minimumFractionDigits: casas, maximumFractionDigits: casas });
  if (abs >= 1e9) return `R$ ${fmt(valor / 1e9, 2)} bi`;
  if (abs >= 1e6) return `R$ ${fmt(valor / 1e6, 1)} mi`;
  if (abs >= 1e3) return `R$ ${fmt(valor / 1e3, 1)} mil`;
  return `R$ ${fmt(valor, 2)}`;
}

/** Variação percentual entre dois valores, ou nulo se não houver base. */
export function variacao(atual: number | null, anterior: number | null): number | null {
  if (atual == null || anterior == null || anterior === 0) return null;
  return ((atual - anterior) / anterior) * 100;
}

/**
 * Quanto foi gasto no total e quanto foi para a saúde, segundo a DCA.
 *
 * Usado no painel do município e no do estado. Os valores são exatamente os
 * que o backend devolveu; quando não há declaração, o bloco diz por quê.
 */
@Component({
  selector: 'app-bloco-financas',
  template: `
  @let f = financas();
  @if (!f.disponivel) {
    <p class="text-xs" style="color: var(--text-muted);">{{ f.motivo }}</p>
  } @else {
    @let e = atual()!;
    <div class="flex items-center gap-1 mb-3">
      @for (x of f.exercicios; track x.exercicio) {
        <button type="button" (click)="indice.set($index)"
                class="text-[11px] mono px-2 py-0.5 rounded"
                [style.background]="indice() === $index ? 'var(--accent-glow)' : 'var(--surface-2)'"
                [style.color]="indice() === $index ? 'var(--accent)' : 'var(--text-dim)'"
                style="border: 1px solid var(--border);">{{ x.exercicio }}</button>
      }
    </div>

    <div class="grid grid-cols-2 gap-2 mb-3">
      <div class="rounded-lg p-2.5" style="background: var(--surface-2); border: 1px solid var(--border);">
        <p class="text-[10px] uppercase tracking-wider" style="color: var(--text-muted);">Receita total</p>
        <p class="text-sm font-semibold mono mt-0.5" style="color: var(--text);">{{ reais(e.receitaTotal) }}</p>
      </div>
      <div class="rounded-lg p-2.5" style="background: var(--surface-2); border: 1px solid var(--border);">
        <p class="text-[10px] uppercase tracking-wider" style="color: var(--text-muted);">Transferências SUS recebidas</p>
        <p class="text-sm font-semibold mono mt-0.5" style="color: var(--text);">{{ reais(e.transferenciasSus) }}</p>
      </div>
      <div class="rounded-lg p-2.5" style="background: var(--surface-2); border: 1px solid var(--border);">
        <p class="text-[10px] uppercase tracking-wider" style="color: var(--text-muted);">Despesa total paga</p>
        <p class="text-sm font-semibold mono mt-0.5" style="color: var(--text);">{{ reais(e.despesaTotal) }}</p>
      </div>
      <div class="rounded-lg p-2.5" style="background: var(--accent-glow); border: 1px solid var(--accent-borda);">
        <p class="text-[10px] uppercase tracking-wider" style="color: var(--accent);">Pago em saúde</p>
        <p class="text-sm font-semibold mono mt-0.5" style="color: var(--text);">{{ reais(e.saudePaga) }}</p>
      </div>
    </div>

    @if (e.percentualSaude != null) {
      <div class="mb-1 flex justify-between text-xs">
        <span style="color: var(--text-dim);">Fatia da despesa destinada à saúde</span>
        <span class="mono font-semibold" style="color: var(--accent);">{{ pct(e.percentualSaude) }}</span>
      </div>
      <div class="h-2 rounded-full mb-3" style="background: var(--surface-3);">
        <div class="h-2 rounded-full" [style.width.%]="limitar(e.percentualSaude)" style="background: var(--accent);"></div>
      </div>
    }

    <div class="text-xs mb-3">
      @if (e.saudePorHabitante != null) {
        <div class="flex justify-between py-1" style="border-bottom: 1px solid var(--border);">
          <span style="color: var(--text-dim);">Saúde por habitante</span>
          <span class="mono" style="color: var(--text);">{{ reais(e.saudePorHabitante) }}</span>
        </div>
      }
      <div class="flex justify-between py-1" style="border-bottom: 1px solid var(--border);">
        <span style="color: var(--text-dim);">Saúde empenhada (reservada)</span>
        <span class="mono" style="color: var(--text);">{{ reais(e.saudeEmpenhada) }}</span>
      </div>
      <div class="flex justify-between py-1" style="border-bottom: 1px solid var(--border);">
        <span style="color: var(--text-dim);">Saúde liquidada (entregue)</span>
        <span class="mono" style="color: var(--text);">{{ reais(e.saudeLiquidada) }}</span>
      </div>
      <div class="flex justify-between py-1" style="border-bottom: 1px solid var(--border);">
        <span style="color: var(--text-dim);">Saúde paga</span>
        <span class="mono" style="color: var(--text);">{{ reais(e.saudePaga) }}</span>
      </div>
      @if (anterior(); as a) {
        @let v = variacao(e.saudePaga, a.saudePaga);
        @if (v != null) {
          <div class="flex justify-between py-1" style="border-bottom: 1px solid var(--border);">
            <span style="color: var(--text-dim);">Saúde paga vs. {{ a.exercicio }}</span>
            <span class="mono" [style.color]="v < 0 ? '#f87171' : 'var(--accent)'">{{ v > 0 ? '+' : '' }}{{ pct(v) }}</span>
          </div>
        }
      }
      @if (e.municipiosTotal > 1) {
        <div class="flex justify-between py-1" style="border-bottom: 1px solid var(--border);">
          <span style="color: var(--text-dim);">Municípios que declararam</span>
          <span class="mono" style="color: var(--text);">{{ e.municipiosComDado }} de {{ e.municipiosTotal }}</span>
        </div>
      }
    </div>

    <p class="text-xs font-semibold mb-1.5" style="color: var(--text);">De onde veio o dinheiro do SUS</p>
    @if (e.origem?.length) {
      @for (o of e.origem ?? []; track o.codigo) {
        <div class="text-xs mb-1.5">
          <div class="flex justify-between gap-2">
            <span style="color: var(--text-dim);">{{ o.nome }}</span>
            <span class="mono shrink-0" style="color: var(--text);">{{ reais(o.valor) }} <span style="color: var(--text-muted);">· {{ pct(o.percentual ?? 0) }}</span></span>
          </div>
          <div class="h-1 rounded-full mt-0.5" style="background: var(--surface-3);">
            <div class="h-1 rounded-full" [style.width.%]="limitar(o.percentual)" [style.background]="o.codigo === 'transf-sus-estado' ? '#a78bfa' : 'var(--accent)'"></div>
          </div>
        </div>
      }
      @if (e.coberturaSus != null) {
        <div class="flex justify-between text-xs py-1" style="border-bottom: 1px solid var(--border);">
          <span style="color: var(--text-dim);">Transferências SUS / saúde paga</span>
          <span class="mono" style="color: var(--text);">{{ pct(e.coberturaSus) }}</span>
        </div>
      }
      @if (e.saudePaga != null && e.transferenciasSus != null) {
        <div class="flex justify-between text-xs py-1" style="border-bottom: 1px solid var(--border);">
          <span style="color: var(--text-dim);">Saúde paga além das transferências</span>
          <span class="mono" style="color: var(--text);">{{ reais(e.saudePaga - e.transferenciasSus) }}</span>
        </div>
        <p class="text-[11px] mt-1 mb-3" style="color: var(--text-muted);">
          Diferença entre o que foi pago em saúde e as transferências do SUS recebidas no ano. Aproxima a parte
          bancada com receitas próprias; não é um valor declarado à parte.
        </p>
      }
      @if (e.blocosUniao?.length) {
        <p class="text-[11px] mb-1" style="color: var(--text-muted);">Repasse federal de custeio por bloco</p>
        @for (b of e.blocosUniao ?? []; track b.codigo) {
          <div class="flex justify-between text-xs py-0.5">
            <span style="color: var(--text-dim);">{{ b.nome }}</span>
            <span class="mono" style="color: var(--text);">{{ reais(b.valor) }}</span>
          </div>
        }
      }
    } @else {
      <p class="text-xs mb-1" style="color: var(--text-muted);">Transferências do SUS não declaradas ou ainda não importadas para este exercício.</p>
    }
    <p class="text-[11px] mt-2 mb-3" style="color: var(--text-muted);">
      Quantidade de repasses e valores por portaria: indisponível — exige os dados do Fundo Nacional de Saúde, ainda não integrados.
    </p>

    @if (e.subfuncoes.length) {
      <p class="text-xs font-semibold mb-1.5" style="color: var(--text);">Onde a saúde gastou</p>
      @for (s of e.subfuncoes; track s.codigo) {
        <div class="text-xs mb-1.5">
          <div class="flex justify-between gap-2">
            <span style="color: var(--text-dim);">{{ s.nome }}</span>
            <span class="mono shrink-0" style="color: var(--text);">{{ reais(s.valor) }}</span>
          </div>
          <div class="h-1 rounded-full mt-0.5" style="background: var(--surface-3);">
            <div class="h-1 rounded-full" [style.width.%]="limitar(s.percentual)" style="background: #5b6bff;"></div>
          </div>
        </div>
      }
    }

    <p class="text-[11px] mt-3" style="color: var(--text-muted);">
      {{ f.fonte }} · DCA, exercício {{ e.exercicio }} · atualizado {{ data(f.ultimaAtualizacao) }}. {{ f.observacao }}
    </p>
  }
  `,
})
export class BlocoFinancasComponent {
  financas = input.required<Financas>();

  readonly reais = reais;
  readonly variacao = variacao;
  /** Exercício escolhido; volta ao mais recente quando a localidade muda. */
  indice = linkedSignal(() => (this.financas(), 0));

  atual = computed<ExercicioFinancas | undefined>(() => this.financas().exercicios[this.indice()]);
  anterior = computed<ExercicioFinancas | undefined>(() => this.financas().exercicios[this.indice() + 1]);

  pct(v: number): string {
    return v.toLocaleString('pt-BR', { maximumFractionDigits: 1 }) + '%';
  }

  limitar(v: number | null): number {
    return v == null ? 0 : Math.max(0, Math.min(100, v));
  }

  data(iso: string | null): string {
    return iso ? new Date(iso).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' }) : '—';
  }
}

