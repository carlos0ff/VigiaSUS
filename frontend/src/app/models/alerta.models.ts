/** Prioridade sugerida para a investigação de um alerta. */
export type SeveridadeAlerta = 'ALTA' | 'MEDIA' | 'BAIXA';

/** Estágio de tratamento de um alerta pela equipe. */
export type SituacaoAlerta = 'ABERTO' | 'EM_ANALISE' | 'CONFIRMADO' | 'DESCARTADO';

/** Regra de monitoramento configurada. */
export interface RegraAlerta {
  codigo: string;
  nome: string;
  descricao: string | null;
  tipo: string;
  tipoRotulo: string;
  alvo: string | null;
  alvoNome: string | null;
  comparador: string;
  comparadorRotulo: string;
  limiar: number;
  severidade: SeveridadeAlerta;
  severidadeRotulo: string;
  siglaUf: string | null;
  usarPerCapita: boolean;
  populacaoMinima: number | null;
  incluirPreliminares: boolean;
  ativa: boolean;
}

/** Sinal gerado por uma regra. */
export interface Alerta {
  id: number;
  regraCodigo: string;
  regraNome: string;
  severidade: SeveridadeAlerta;
  severidadeRotulo: string;
  situacao: SituacaoAlerta;
  situacaoRotulo: string;
  titulo: string;
  detalhe: string | null;
  codigoIndicador: string | null;
  codigoFonte: string;
  codigoLocalidade: number | null;
  nomeLocalidade: string | null;
  siglaUf: string | null;
  periodo: string | null;
  periodoComparacao: string | null;
  valorObservado: number | null;
  valorComparacao: number | null;
  variacaoPercentual: number | null;
  baseadoEmPreliminar: boolean;
  observacao: string | null;
  criadoEm: string;
  atualizadoEm: string;
}

/** Página de alertas devolvida pela consulta. */
export interface PaginaAlertas {
  pagina: number;
  tamanhoPagina: number;
  totalElementos: number;
  totalPaginas: number;
  alertas: Alerta[];
}

/** Consolidado para os cards do painel de monitoramento. */
export interface PainelAlertas {
  abertos: number;
  emAnalise: number;
  confirmados: number;
  descartados: number;
  altaAberta: number;
  mediaAberta: number;
  baixaAberta: number;
  regrasAtivas: number;
}

/** Totais de uma rodada de avaliação de regras. */
export interface ResultadoAvaliacao {
  regrasAvaliadas: number;
  alertasNovos: number;
  alertasRepetidos: number;
  localidadesAvaliadas: number;
}
