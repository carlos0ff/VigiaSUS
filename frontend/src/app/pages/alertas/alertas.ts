import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  Alerta,
  AlertaService,
  PaginaAlertas,
  PainelAlertas,
  RegraAlerta,
  SeveridadeAlerta,
  SituacaoAlerta,
} from '../../services/alerta.service';

/** Opção de filtro exibida como chip. */
interface Opcao<T> {
  value: T | '';
  label: string;
}

/**
 * Monitoramento: sinais gerados pelas regras e o registro do que a equipe
 * concluiu sobre cada um.
 *
 * A tela trata os alertas como indicações para investigação, nunca como
 * confirmações. Por isso o desfecho inclui "descartado após análise" com a
 * mesma proeminência de "confirmado": registrar que um sinal foi verificado e
 * não tinha substância evita que alguém o investigue de novo.
 */
@Component({
  selector: 'app-alertas',
  imports: [FormsModule],
  templateUrl: './alertas.html',
})
export class AlertasComponent implements OnInit {
  private service = inject(AlertaService);

  painel = signal<PainelAlertas | null>(null);
  pagina = signal<PaginaAlertas | null>(null);
  regras = signal<RegraAlerta[]>([]);

  carregando = signal(true);
  backendOffline = signal(false);
  avaliando = signal(false);
  mensagemAvaliacao = signal<string | null>(null);

  situacaoAtiva = signal<SituacaoAlerta | ''>('ABERTO');
  severidadeAtiva = signal<SeveridadeAlerta | ''>('');
  regraAtiva = signal('');
  paginaAtual = signal(0);

  /** Alerta expandido na lista; nulo quando nenhum está aberto. */
  alertaAberto = signal<number | null>(null);

  /** Rascunho da anotação, por alerta, enquanto a equipe escreve. */
  observacao = signal('');
  salvando = signal<number | null>(null);

  situacoes: Opcao<SituacaoAlerta>[] = [
    { value: 'ABERTO', label: 'Abertos' },
    { value: 'EM_ANALISE', label: 'Em análise' },
    { value: 'CONFIRMADO', label: 'Confirmados' },
    { value: 'DESCARTADO', label: 'Descartados' },
    { value: '', label: 'Todos' },
  ];

  severidades: Opcao<SeveridadeAlerta>[] = [
    { value: '', label: 'Todas' },
    { value: 'ALTA', label: 'Alta' },
    { value: 'MEDIA', label: 'Média' },
    { value: 'BAIXA', label: 'Baixa' },
  ];

  /** Desfechos possíveis ao fechar a investigação de um alerta. */
  desfechos: { situacao: SituacaoAlerta; label: string }[] = [
    { situacao: 'EM_ANALISE', label: 'Em análise' },
    { situacao: 'CONFIRMADO', label: 'Confirmar' },
    { situacao: 'DESCARTADO', label: 'Descartar' },
  ];

  alertas = computed(() => this.pagina()?.alertas ?? []);
  totalPaginas = computed(() => this.pagina()?.totalPaginas ?? 0);

  ngOnInit(): void {
    this.service.regras().subscribe(regras => this.regras.set(regras));
    this.carregar();
  }

  /** Recarrega painel e lista com os filtros atuais. */
  carregar(): void {
    this.carregando.set(true);

    this.service.painel().subscribe(painel => {
      this.painel.set(painel);
      this.backendOffline.set(painel === null);
    });

    this.service
      .alertas({
        situacao: this.situacaoAtiva() || undefined,
        severidade: this.severidadeAtiva() || undefined,
        regra: this.regraAtiva() || undefined,
        pagina: this.paginaAtual(),
        tamanho: 20,
      })
      .subscribe(pagina => {
        this.pagina.set(pagina);
        this.carregando.set(false);
      });
  }

  /** Reinicia a paginação e recarrega; usado por toda mudança de filtro. */
  aplicarFiltros(): void {
    this.paginaAtual.set(0);
    this.alertaAberto.set(null);
    this.carregar();
  }

  irPara(pagina: number): void {
    if (pagina < 0 || pagina >= this.totalPaginas()) return;
    this.paginaAtual.set(pagina);
    this.alertaAberto.set(null);
    this.carregar();
  }

  /** Roda as regras e recarrega a lista com o que surgiu. */
  avaliar(): void {
    this.avaliando.set(true);
    this.mensagemAvaliacao.set(null);

    this.service.avaliar().subscribe({
      next: resultado => {
        this.avaliando.set(false);
        this.mensagemAvaliacao.set(
          `${resultado.regrasAvaliadas} regras avaliadas sobre ${resultado.localidadesAvaliadas} localidades: ` +
            `${resultado.alertasNovos} sinais novos, ${resultado.alertasRepetidos} já registrados.`,
        );
        this.carregar();
      },
      error: () => {
        this.avaliando.set(false);
        this.mensagemAvaliacao.set('Não foi possível falar com o backend.');
      },
    });
  }

  /** Abre ou fecha o detalhe de um alerta. */
  alternarDetalhe(alerta: Alerta): void {
    if (this.alertaAberto() === alerta.id) {
      this.alertaAberto.set(null);
      return;
    }
    this.alertaAberto.set(alerta.id);
    this.observacao.set(alerta.observacao ?? '');
  }

  /** Registra o desfecho da investigação. */
  registrarDesfecho(alerta: Alerta, situacao: SituacaoAlerta): void {
    this.salvando.set(alerta.id);

    this.service.atualizarSituacao(alerta.id, situacao, this.observacao()).subscribe({
      next: () => {
        this.salvando.set(null);
        this.alertaAberto.set(null);
        this.carregar();
      },
      error: () => {
        this.salvando.set(null);
        this.mensagemAvaliacao.set('Não foi possível registrar o desfecho.');
      },
    });
  }

  limparFiltros(): void {
    this.situacaoAtiva.set('ABERTO');
    this.severidadeAtiva.set('');
    this.regraAtiva.set('');
    this.aplicarFiltros();
  }

  /** Cor de cada severidade; alta precisa se distinguir à vista. */
  corSeveridade(severidade: SeveridadeAlerta): string {
    switch (severidade) {
      case 'ALTA':
        return '#f87171';
      case 'MEDIA':
        return '#facc15';
      default:
        return '#60a5fa';
    }
  }

  /** Cor da situação; confirmado e descartado são desfechos, não gravidade. */
  corSituacao(situacao: SituacaoAlerta): string {
    switch (situacao) {
      case 'CONFIRMADO':
        return '#4ade80';
      case 'DESCARTADO':
        return '#8a9e91';
      case 'EM_ANALISE':
        return '#60a5fa';
      default:
        return '#facc15';
    }
  }

  /** Variação formatada com sinal explícito, para a direção ficar evidente. */
  formatarVariacao(variacao: number | null): string {
    if (variacao === null || variacao === undefined) return '—';
    const sinal = variacao > 0 ? '+' : '';
    return `${sinal}${variacao.toLocaleString('pt-BR', {
      minimumFractionDigits: 2,
      maximumFractionDigits: 2,
    })}%`;
  }

  formatarValor(valor: number | null): string {
    if (valor === null || valor === undefined) return '—';
    const casas = Math.abs(valor) < 100 ? 2 : 0;
    return valor.toLocaleString('pt-BR', {
      minimumFractionDigits: casas,
      maximumFractionDigits: casas,
    });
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
