import { JsonPipe } from '@angular/common';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  CatalogoResumo,
  Fonte,
  FonteService,
  PaginaRegistrosFonte,
  CoberturaFiorilli,
  Sincronizacao,
  StatusFonte,
} from '../../services/fonte.service';

/** Opção de filtro por status exibida acima da tabela. */
interface FiltroStatus {
  value: StatusFonte | 'TODOS';
  label: string;
}

/**
 * Central de Fontes: catálogo das bases públicas e controle das ingestões.
 *
 * O catálogo vem inteiro do backend e é filtrado no cliente, porque são
 * dezenas de registros — não milhares — e isso mantém os filtros instantâneos
 * sem uma requisição por tecla digitada.
 */
@Component({
  selector: 'app-fontes',
  imports: [FormsModule, JsonPipe],
  templateUrl: './fontes.html',
})
export class FontesComponent implements OnInit {
  private fonteService = inject(FonteService);

  redeFiorilli = signal<CoberturaFiorilli | null>(null);
  sincronizandoRede = signal(false);
  mensagemRede = signal('');
  ufRede = signal('');
  ufsRede = computed(() => [...new Set(this.redeFiorilli()?.portais.map(p => p.uf).filter(Boolean) || [])].sort());
  portaisRede = computed(() => (this.redeFiorilli()?.portais || []).filter(p => !this.ufRede() || p.uf === this.ufRede()));
  atualizarRede(): void {
    this.fonteService.coberturaFiorilli().subscribe(rede => this.redeFiorilli.set(rede));
    this.carregar();
  }
  sincronizarRede(): void {
    this.sincronizandoRede.set(true);
    this.mensagemRede.set('');
    this.fonteService.sincronizarFiorilli().subscribe({
      next: resposta => {
        this.sincronizandoRede.set(false);
        this.mensagemRede.set(`${resposta.fontesEnfileiradas} fontes enfileiradas. A coleta continua em segundo plano. Atualize a cobertura para acompanhar.`);
        this.atualizarRede();
      },
      error: () => {
        this.sincronizandoRede.set(false);
        this.mensagemRede.set('Não foi possível iniciar a coleta da rede. Tente novamente.');
      },
    });
  }

  registros = signal<PaginaRegistrosFonte | null>(null);
  carregandoRegistros = signal(false);
  erroRegistros = signal('');
  origemRegistro(registro: PaginaRegistrosFonte['registros'][number]): string {
    const id = String(registro.dados['numeroControlePNCP'] || '');
    const pncp = /^(\d{14})-2-(\d+)\/(\d{4})$/.exec(id);
    return pncp ? `https://pncp.gov.br/app/contratos/${pncp[1]}/${pncp[3]}/${Number(pncp[2])}` : registro.origem;
  }
  localidadeRegistro(dados: Record<string, unknown>): string {
    const unidade = dados['unidadeOrgao'] as { municipioNome?: string; ufSigla?: string } | undefined;
    return [unidade?.municipioNome, unidade?.ufSigla].filter(Boolean).join(' / ');
  }
  temAcervo(codigo: string): boolean {
    return /^(?:cegep|fiorilli)-.*(?:contratos|licitacoes)$/.test(codigo) || ['fiorilli-pncp-brasil', 'bcb-cambio', 'bcb-juros', 'bcb-indices'].includes(codigo);
  }
  carregarRegistros(codigo: string, pagina = 1): void {
    this.carregandoRegistros.set(true);
    this.erroRegistros.set('');
    this.fonteService.registros(codigo, pagina).subscribe({
      next: dados => {
        if (this.fonteAberta() !== codigo) return;
        this.registros.set(dados);
        this.carregandoRegistros.set(false);
      },
      error: () => {
        if (this.fonteAberta() !== codigo) return;
        this.carregandoRegistros.set(false);
        this.erroRegistros.set('Não foi possível carregar os registros. Tente novamente.');
      },
    });
  }

  fontes = signal<Fonte[]>([]);
  resumo = signal<CatalogoResumo | null>(null);
  carregando = signal(true);
  backendOffline = signal(false);

  busca = signal('');
  categoriaAtiva = signal<string>('TODOS');
  statusAtivo = signal<StatusFonte | 'TODOS'>('TODOS');

  /** Fonte expandida na tabela; nula quando nenhuma linha está aberta. */
  fonteAberta = signal<string | null>(null);
  historico = signal<Sincronizacao[]>([]);
  carregandoHistorico = signal(false);

  /** Código da fonte cuja ação está em andamento, para desabilitar o botão. */
  acaoEmCurso = signal<string | null>(null);
  mensagemAcao = signal<{ codigo: string; texto: string; ok: boolean } | null>(null);

  filtrosStatus: FiltroStatus[] = [
    { value: 'TODOS', label: 'Todas' },
    { value: 'ATIVA', label: 'Ativas' },
    { value: 'COM_FALHA', label: 'Com falha' },
    { value: 'PENDENTE', label: 'Pendentes' },
    { value: 'DESATIVADA', label: 'Desativadas' },
  ];

  categorias = computed(() => this.resumo()?.categorias ?? []);

  fontesFiltradas = computed(() => {
    const termo = this.busca().trim().toLowerCase();
    const categoria = this.categoriaAtiva();
    const status = this.statusAtivo();

    return this.fontes().filter(f => {
      const casaCategoria = categoria === 'TODOS' || f.categoria === categoria;
      const casaStatus = status === 'TODOS' || f.status === status;
      const casaTermo =
        !termo ||
        f.nome.toLowerCase().includes(termo) ||
        f.orgao.toLowerCase().includes(termo) ||
        (f.descricao?.toLowerCase().includes(termo) ?? false);
      return casaCategoria && casaStatus && casaTermo;
    });
  });

  ngOnInit(): void {
    this.fonteService.coberturaFiorilli().subscribe(rede => this.redeFiorilli.set(rede));
    this.carregar();
  }

  /** Recarrega catálogo e consolidado. */
  carregar(): void {
    this.carregando.set(true);

    this.fonteService.resumo().subscribe(resumo => {
      this.resumo.set(resumo);
      this.backendOffline.set(resumo === null);
    });

    this.fonteService.listar().subscribe(fontes => {
      this.fontes.set(fontes);
      this.carregando.set(false);
    });
  }

  /** Abre ou fecha o detalhe de uma fonte, carregando o histórico sob demanda. */
  alternarDetalhe(fonte: Fonte): void {
    if (this.fonteAberta() === fonte.codigo) {
      this.fonteAberta.set(null);
      this.historico.set([]);
      return;
    }

    this.registros.set(null);
    this.erroRegistros.set('');
    this.carregandoRegistros.set(false);
    this.fonteAberta.set(fonte.codigo);
    this.recarregarHistorico(fonte.codigo);
  }

  /** Busca o histórico da fonte aberta. */
  recarregarHistorico(codigo: string): void {
    this.historico.set([]);
    this.carregandoHistorico.set(true);

    this.fonteService.sincronizacoes(codigo).subscribe(execucoes => {
      this.historico.set(execucoes);
      this.carregandoHistorico.set(false);
    });
  }

  /** Dispara a ingestão e recarrega o catálogo após o retorno do agendamento. */
  sincronizar(fonte: Fonte, evento: Event): void {
    evento.stopPropagation();
    this.acaoEmCurso.set(fonte.codigo);
    this.mensagemAcao.set(null);

    this.fonteService.sincronizar(fonte.codigo).subscribe({
      next: execucao => {
        this.acaoEmCurso.set(null);
        const agendada = execucao.status === 'AGENDADA';
        this.mensagemAcao.set({
          codigo: fonte.codigo,
          ok: agendada,
          texto: agendada
            ? 'Sincronização agendada. O histórico é atualizado ao recarregar.'
            : execucao.mensagemErro ?? 'Sincronização não pôde ser iniciada.',
        });
        if (agendada && this.fonteAberta() === fonte.codigo) {
          this.recarregarHistorico(fonte.codigo);
        }
      },
      error: () => {
        this.acaoEmCurso.set(null);
        this.mensagemAcao.set({
          codigo: fonte.codigo,
          ok: false,
          texto: 'Não foi possível falar com o backend.',
        });
      },
    });
  }

  /** Testa a conexão com a origem oficial, sem gravar nada. */
  testarConexao(fonte: Fonte, evento: Event): void {
    evento.stopPropagation();
    this.acaoEmCurso.set(fonte.codigo);
    this.mensagemAcao.set(null);

    this.fonteService.testarConexao(fonte.codigo).subscribe({
      next: resultado => {
        this.acaoEmCurso.set(null);
        this.mensagemAcao.set({
          codigo: fonte.codigo,
          ok: resultado.conectado,
          texto: resultado.mensagem,
        });
      },
      error: () => {
        this.acaoEmCurso.set(null);
        this.mensagemAcao.set({
          codigo: fonte.codigo,
          ok: false,
          texto: 'Não foi possível falar com o backend.',
        });
      },
    });
  }

  limparFiltros(): void {
    this.busca.set('');
    this.categoriaAtiva.set('TODOS');
    this.statusAtivo.set('TODOS');
  }

  aoDigitar(evento: Event): void {
    this.busca.set((evento.target as HTMLInputElement).value);
  }

  /** Cor de destaque de cada status, usada nos chips da tabela. */
  corStatus(status: StatusFonte): string {
    switch (status) {
      case 'ATIVA':
        return '#5b6bff';
      case 'COM_FALHA':
        return '#f87171';
      case 'DESATIVADA':
        return '#8a9e91';
      default:
        return '#facc15';
    }
  }

  /** Formata um instante ISO para data e hora locais, ou traço quando ausente. */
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

  /** Formata contagens com separador de milhar, ou traço quando ausente. */
  formatarNumero(valor: number | null): string {
    if (valor === null || valor === undefined) return '—';
    return valor.toLocaleString('pt-BR');
  }
}
