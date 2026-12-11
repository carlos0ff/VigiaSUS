/** Formato de exportação disponível. */
export type FormatoExportacao = 'CSV' | 'XLSX' | 'PDF';

/** Definição salva de um relatório. */
export interface Relatorio {
  codigo: string;
  titulo: string;
  descricao: string | null;
  indicadorCodigo: string;
  indicadorNome: string;
  fonteNome: string;
  siglaUf: string | null;
  codigoMunicipio: number | null;
  periodoInicio: string | null;
  periodoFim: string | null;
  usarPerCapita: boolean;
  observacoes: string | null;
  criadoEm: string;
  atualizadoEm: string;
}

/** Origem dos números, reproduzida em todo arquivo exportado. */
export interface ProcedenciaRelatorio {
  indicadorCodigo: string;
  indicadorNome: string;
  metodologia: string | null;
  fonteNome: string;
  fonteOrgao: string;
  fonteUrl: string | null;
  periodicidade: string;
  ultimaAtualizacao: string | null;
  periodosCobertos: string;
}

/** Filtros aplicados, já resolvidos para exibição. */
export interface RecorteRelatorio {
  territorio: string;
  periodo: string;
  baseDeCalculo: string;
}

/** Resumo numérico das linhas do relatório. */
export interface EstatisticasRelatorio {
  linhas: number;
  localidades: number;
  periodos: number;
  menorValor: number | null;
  maiorValor: number | null;
  mediaSimples: number | null;
  rotuloDaMedia: string;
}

/** Uma linha de dado do relatório. */
export interface LinhaRelatorio {
  codigoLocalidade: number;
  nomeLocalidade: string;
  siglaUf: string | null;
  periodo: string;
  valor: number;
  denominador: number | null;
  valorPorHabitante: number | null;
  situacao: string;
  situacaoRotulo: string;
}

/** Relatório montado sobre os valores correntes. */
export interface RelatorioGerado {
  codigo: string;
  titulo: string;
  descricao: string | null;
  procedencia: ProcedenciaRelatorio;
  recorte: RecorteRelatorio;
  estatisticas: EstatisticasRelatorio;
  limitacoes: string[];
  observacoes: string | null;
  unidade: string;
  perCapita: boolean;
  geradoEm: string;
  linhas: LinhaRelatorio[];
  truncado: boolean;
  totalDisponivel: number;
}

/** Dados para criar uma definição de relatório. */
export interface PedidoRelatorio {
  codigo: string;
  titulo: string;
  descricao?: string;
  indicadorCodigo: string;
  siglaUf?: string;
  codigoMunicipio?: number | null;
  periodoInicio?: string;
  periodoFim?: string;
  usarPerCapita: boolean;
  observacoes?: string;
}
