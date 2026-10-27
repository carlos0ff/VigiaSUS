import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FonteService, Sincronizacao, StatusSincronizacao } from '../../services/fonte.service';

/** Opção de filtro por desfecho da execução. */
interface FiltroStatus {
  value: StatusSincronizacao | 'TODOS';
  label: string;
}

/**
 * Histórico consolidado das ingestões de todas as fontes.
 *
 * Responde a uma pergunta que a Central de Fontes não responde bem: o que a
 * plataforma andou importando, em ordem cronológica, independentemente da base.
 * É onde se percebe que uma fonte passou a falhar ou que uma execução trouxe
 * muito menos registros que a anterior.
 */
@Component({
  selector: 'app-sincronizacoes',
  templateUrl: './sincronizacoes.html',
})
export class SincronizacoesComponent implements OnInit {
  private service = inject(FonteService);

  execucoes = signal<Sincronizacao[]>([]);
  carregando = signal(true);
  backendOffline = signal(false);
  statusAtivo = signal<StatusSincronizacao | 'TODOS'>('TODOS');

  filtros: FiltroStatus[] = [
    { value: 'TODOS', label: 'Todas' },
    { value: 'CONCLUIDA', label: 'Concluídas' },
    { value: 'FALHA', label: 'Com falha' },
    { value: 'IGNORADA', label: 'Recusadas' },
    { value: 'EM_EXECUCAO', label: 'Em execução' },
  ];

  execucoesFiltradas = computed(() => {
    const status = this.statusAtivo();
    if (status === 'TODOS') return this.execucoes();
    return this.execucoes().filter(e => e.status === status);
  });

  /** Totais por desfecho, para o resumo acima da tabela. */
  totais = computed(() => {
    const execucoes = this.execucoes();
    return {
      total: execucoes.length,
      concluidas: execucoes.filter(e => e.status === 'CONCLUIDA').length,
      falhas: execucoes.filter(e => e.status === 'FALHA').length,
      registros: execucoes.reduce((soma, e) => soma + (e.registrosPersistidos ?? 0), 0),
    };
  });

  ngOnInit(): void {
    this.carregar();
  }

  carregar(): void {
    this.carregando.set(true);

    this.service.sincronizacoesRecentes().subscribe(execucoes => {
      this.execucoes.set(execucoes);
      this.backendOffline.set(execucoes.length === 0);
      this.carregando.set(false);
    });
  }

  /** Cor de cada desfecho; falha e recusa precisam se distinguir à vista. */
  corStatus(status: StatusSincronizacao): string {
    switch (status) {
      case 'CONCLUIDA':
        return '#4ade80';
      case 'FALHA':
        return '#f87171';
      case 'IGNORADA':
        return '#8a9e91';
      default:
        return '#facc15';
    }
  }

  /** Duração legível; execuções de minutos não devem aparecer como "600s". */
  formatarDuracao(segundos: number | null): string {
    if (segundos === null || segundos === undefined) return '—';
    if (segundos < 60) return `${segundos}s`;

    const minutos = Math.floor(segundos / 60);
    const resto = segundos % 60;
    return resto === 0 ? `${minutos}min` : `${minutos}min ${resto}s`;
  }

  formatarNumero(valor: number | null): string {
    if (valor === null || valor === undefined) return '—';
    return valor.toLocaleString('pt-BR');
  }

  formatarData(iso: string | null): string {
    if (!iso) return '—';
    return new Date(iso).toLocaleString('pt-BR', {
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
    });
  }
}
