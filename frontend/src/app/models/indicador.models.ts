/** Maturidade de um valor na fonte oficial. */
export type SituacaoValor = 'PRELIMINAR' | 'CONSOLIDADO' | 'REVISADO';

/** Definição de um indicador somada à cobertura já importada. */
export interface Indicador {
  codigo: string;
  nome: string;
  descricao: string | null;
  unidade: string;
  nivelTerritorial: string;
  nivelRotulo: string;
  periodicidade: string;
  metodologia: string | null;
  admitePerCapita: boolean;
  /** Habitantes de referência da taxa: 1 para PIB, 100 mil para hospitais. */
  fatorPerCapita: number;
  /** Rótulo da taxa, ex.: "Hospitais por 100 mil habitantes". */
  unidadePerCapita: string;
  fonteCodigo: string;
  fonteNome: string;
  fonteOrgao: string;
  ultimaAtualizacao: string | null;
  totalValores: number;
  totalLocalidades: number;
  periodos: string[];
  /** Período mais recente com valores, ou null antes da primeira sincronização. */
  ultimoPeriodo: string | null;
  /** Soma nacional do período mais recente: hospitais do país, PIB do país. */
  totalUltimoPeriodo: number | null;
  /** O período mais recente ainda pode mudar na fonte. */
  ultimoPeriodoPreliminar: boolean;
}

/** Uma linha de resultado do Explorador. */
export interface ValorIndicador {
  codigoLocalidade: number;
  nomeLocalidade: string;
  siglaUf: string | null;
  periodo: string;
  valor: number;
  denominador: number | null;
  valorPorHabitante: number | null;
  situacao: SituacaoValor;
  situacaoRotulo: string;
}

/** Filtros efetivamente aplicados pelo servidor. */
export interface FiltrosAplicados {
  uf: string | null;
  codigoMunicipio: number | null;
  periodoInicio: string | null;
  periodoFim: string | null;
  geradoEm: string;
}

/** Página de resultados com a procedência junto. */
export interface Consulta {
  indicador: Indicador;
  filtros: FiltrosAplicados;
  pagina: number;
  tamanhoPagina: number;
  totalElementos: number;
  totalPaginas: number;
  valores: ValorIndicador[];
}

/** Ponto de uma série temporal. */
export interface PontoSerie {
  periodo: string;
  valor: number;
  valorPorHabitante: number | null;
  situacao: SituacaoValor;
}

/** Série temporal de uma localidade. */
export interface Serie {
  indicador: Indicador;
  codigoLocalidade: number;
  nomeLocalidade: string;
  siglaUf: string | null;
  pontos: PontoSerie[];
}

/** Localidade territorial do IBGE. */
export interface Localidade {
  codigoIbge: number;
  nome: string;
  tipo: string;
  siglaUf: string | null;
  codigoUf: number | null;
  regiao: string | null;
  populacao: number | null;
  anoPopulacao: number | null;
}
