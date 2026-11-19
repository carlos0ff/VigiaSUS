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
  regraTipo: string;
  regraTipoRotulo: string;
  procedencia: Procedencia;
}

/** Classificação de confiabilidade do dado em que o sinal se apoia. */
export type Classificacao = 'OFICIAL' | 'INTEGRADO' | 'EM_VALIDACAO' | 'DEMONSTRATIVO';

/** De onde vem a informação de um sinal e em que estágio de validação ela está. */
export interface Procedencia {
  classificacao: Classificacao;
  classificacaoRotulo: string;
  classificacaoMotivo: string;
  fonteCodigo: string | null;
  fonteNome: string | null;
  orgao: string | null;
  urlOrigem: string | null;
  coletadoEm: string | null;
  periodoReferencia: string | null;
  identificadorOriginal: string | null;
  situacaoValidacao: string;
}

/** Um grupo do resumo: quantos sinais há por UF, município, regra, período ou fonte. */
export interface Contagem {
  codigo: string;
  nome: string;
  complemento: string | null;
  quantidade: number;
}

/** Números do painel para o recorte filtrado. */
export interface ResumoAlertas {
  total: number;
  abrangencia: string;
  porSituacao: Contagem[];
  porSeveridade: Contagem[];
  porUf: Contagem[];
  porMunicipio: Contagem[];
  porRegra: Contagem[];
  porPeriodo: Contagem[];
  porFonte: Contagem[];
  porConfiabilidade: Contagem[];
}

/** Valor importado da fonte em que o sinal se apoia. */
export interface Evidencia {
  indicadorCodigo: string;
  indicadorNome: string;
  unidade: string;
  periodo: string;
  valor: number;
  populacao: number | null;
  situacao: string;
  coletadoEm: string | null;
  sincronizacaoId: number | null;
}

/** Um sinal com as evidências que o geraram. */
export interface DetalheAlerta {
  alerta: Alerta;
  evidencias: Evidencia[];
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
