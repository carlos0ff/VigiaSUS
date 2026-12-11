import { Component, OnDestroy, OnInit, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Subject, Subscription, debounceTime, distinctUntilChanged, switchMap } from 'rxjs';
import { IndicadorService, ResultadoBusca } from '../../services/indicador.service';

/**
 * Busca sobre o que a plataforma realmente tem: municípios, fontes e indicadores.
 *
 * Substitui uma tela que listava doze resultados fixos no código — hospitais,
 * médicos com CRM e medicamentos que não vinham de base nenhuma. Aqui cada
 * resultado vem de `/api/busca`, e um código CNES digitado leva à análise real
 * do estabelecimento.
 */
@Component({
  selector: 'app-search',
  imports: [RouterLink],
  templateUrl: './search.html',
})
export class SearchComponent implements OnInit, OnDestroy {
  private service = inject(IndicadorService);

  /** Termo vindo da URL, via binding de rota. */
  q = input<string>('');

  query = signal('');
  resultado = signal<ResultadoBusca | null>(null);
  buscando = signal(false);
  backendOffline = signal(false);

  private termos = new Subject<string>();
  private inscricao?: Subscription;

  /** Código CNES tem 7 dígitos; o atalho leva direto à análise do estabelecimento. */
  codigoCnes = computed(() => {
    const termo = this.query().trim();
    return /^\d{6,7}$/.test(termo) ? termo : null;
  });

  vazio = computed(() => {
    const r = this.resultado();
    return !!r && !r.municipios.length && !r.fontes.length && !r.indicadores.length;
  });

  ngOnInit(): void {
    this.inscricao = this.termos
      .pipe(
        debounceTime(250),
        distinctUntilChanged(),
        switchMap(termo => {
          this.buscando.set(true);
          return this.service.buscar(termo);
        }),
      )
      .subscribe(resultado => {
        this.buscando.set(false);
        this.backendOffline.set(resultado === null);
        this.resultado.set(resultado);
      });

    if (this.q()) this.aoDigitar(this.q());
  }

  ngOnDestroy(): void {
    this.inscricao?.unsubscribe();
  }

  aoDigitar(valor: string): void {
    this.query.set(valor);
    const termo = valor.trim();
    if (termo.length < 2) {
      this.resultado.set(null);
      return;
    }
    this.termos.next(termo);
  }

  limpar(): void {
    this.query.set('');
    this.resultado.set(null);
  }

  formatarNumero(valor: number | null): string {
    return valor === null || valor === undefined ? '—' : valor.toLocaleString('pt-BR');
  }

  corStatus(status: string): string {
    switch (status) {
      case 'ATIVA':
        return 'var(--accent)';
      case 'COM_FALHA':
        return '#f87171';
      default:
        return 'var(--text-muted)';
    }
  }
}
