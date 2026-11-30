import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { DatePipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Constatacao, Natureza, OrcamentoService, ResultadoOrcamento } from '../../services/orcamento.service';

const PRIMEIRO_EXERCICIO = 2015;

/** R$ 1,23 bi / R$ 456,7 mi / R$ 12,3 mil — o valor completo fica na dica do cartão. */
function reais(valor: number | null | undefined): string {
  if (valor == null) return '—';
  const abs = Math.abs(valor);
  const fmt = (v: number, casas: number) => v.toLocaleString('pt-BR', { minimumFractionDigits: casas, maximumFractionDigits: casas });
  if (abs >= 1e9) return `R$ ${fmt(valor / 1e9, 2)} bi`;
  if (abs >= 1e6) return `R$ ${fmt(valor / 1e6, 1)} mi`;
  if (abs >= 1e3) return `R$ ${fmt(valor / 1e3, 1)} mil`;
  return `R$ ${fmt(valor, 2)}`;
}

/**
 * Auditoria orçamentária de um município ou estado.
 *
 * Todos os números vêm de `/api/orcamento`, que os calcula sobre o RREO
 * entregue pelo próprio ente ao Tesouro. A tela não calcula nada além de
 * formatar; quando o backend ou o SICONFI não respondem, ela diz isso.
 */
@Component({
  selector: 'app-orcamento',
  imports: [RouterLink, DatePipe],
  templateUrl: './orcamento.html',
  styleUrl: './orcamento.css',
})
export class OrcamentoComponent implements OnInit {
  private servico = inject(OrcamentoService);
  private rota = inject(ActivatedRoute);
  private router = inject(Router);
  private destroy = inject(DestroyRef);

  readonly reais = reais;
  readonly anos: number[] = [];
  codigo = signal<number | null>(null);
  exercicio = signal(new Date().getFullYear() - 1);
  dados = signal<ResultadoOrcamento | null>(null);
  carregando = signal(false);
  erro = signal('');
  aberta = signal<string | null>(null);

  readonly municipal = computed(() => (this.codigo() ?? 0) > 99);
  readonly constatacoes = computed(() => this.dados()?.auditoria?.constatacoes ?? []);
  readonly contagem = computed(() => {
    const c = { INCONSISTENCIA: 0, PONTO_DE_ATENCAO: 0, INFORMATIVA: 0 } as Record<Natureza, number>;
    for (const x of this.constatacoes()) c[x.natureza]++;
    return c;
  });

  constructor() {
    for (let a = new Date().getFullYear(); a >= PRIMEIRO_EXERCICIO; a--) this.anos.push(a);
  }

  ngOnInit(): void {
    this.rota.paramMap.pipe(takeUntilDestroyed(this.destroy)).subscribe(p => {
      const codigo = Number(p.get('codigo'));
      const ano = Number(this.rota.snapshot.queryParamMap.get('exercicio'));
      if (ano >= PRIMEIRO_EXERCICIO) this.exercicio.set(ano);
      this.codigo.set(Number.isInteger(codigo) && codigo > 0 ? codigo : null);
      if (this.codigo() == null) {
        this.erro.set('Código IBGE inválido no endereço.');
        return;
      }
      this.carregar(false);
    });
  }

  escolherAno(ano: number): void {
    this.exercicio.set(ano);
    void this.router.navigate([], { relativeTo: this.rota, queryParams: { exercicio: ano }, replaceUrl: true });
    this.carregar(false);
  }

  carregar(atualizar: boolean): void {
    const codigo = this.codigo();
    if (codigo == null) return;
    this.carregando.set(true);
    this.erro.set('');
    this.servico.auditar(codigo, this.exercicio(), atualizar).subscribe({
      next: r => { this.dados.set(r); this.carregando.set(false); },
      error: (e: HttpErrorResponse) => {
        this.dados.set(null);
        this.carregando.set(false);
        this.erro.set(e.status === 0 ? 'O backend não respondeu.'
          : (e.error?.message || e.error?.erro || `Falha ao consultar (HTTP ${e.status}).`));
      },
    });
  }

  alternar(c: Constatacao): void {
    this.aberta.set(this.aberta() === c.codigo ? null : c.codigo);
  }

  pct(v: number | null | undefined): string {
    return v == null ? '—' : v.toLocaleString('pt-BR', { minimumFractionDigits: 1, maximumFractionDigits: 1 }) + '%';
  }

  /** Valor completo, para a tabela e as dicas — o resumido arredonda demais para conferência. */
  completo(v: number | null | undefined): string {
    return v == null ? 'Sem dado no demonstrativo'
      : v.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' });
  }

  /** Largura da barra, limitada a 100%, para comparar planejado e executado. */
  largura(v: number | null | undefined): number {
    return v == null ? 0 : Math.max(0, Math.min(100, v));
  }

  rotuloNatureza(n: Natureza): string {
    return { INCONSISTENCIA: 'Inconsistência nos valores', PONTO_DE_ATENCAO: 'Ponto de atenção', INFORMATIVA: 'Informação' }[n];
  }

  urlOriginal(id: number): string {
    return this.servico.urlOriginal(id);
  }

  rotaTerritorio(): string[] {
    return [this.municipal() ? '/app/mapa/municipios' : '/app/mapa/estados', String(this.codigo())];
  }
}
