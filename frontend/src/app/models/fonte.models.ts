/** Situação operacional de uma fonte no catálogo. */
export type StatusFonte = 'ATIVA' | 'COM_FALHA' | 'PENDENTE' | 'DESATIVADA';

/** Desfecho de uma execução de ingestão. */
export type StatusSincronizacao =
  | 'AGENDADA'
  | 'EM_EXECUCAO'
  | 'CONCLUIDA'
  | 'FALHA'
  | 'IGNORADA';

/** Fonte pública catalogada, integrada ou apenas registrada. */
export interface Fonte {
  codigo: string;
  nome: string;
  orgao: string;
  categoria: string;
  categoriaRotulo: string;
  descricao: string | null;
  metodoIntegracao: string;
  metodoRotulo: string;
  status: StatusFonte;
  statusRotulo: string;
  frequenciaAtualizacao: string | null;
  requerCredencial: boolean;
  urlOrigem: string | null;
  ultimaSincronizacao: string | null;
  registrosProcessados: number | null;
  ultimaMensagemErro: string | null;
}

/** Execução registrada de ingestão de uma fonte. */
export interface Sincronizacao {
  id: number;
  fonteCodigo: string;
  fonteNome: string;
  status: StatusSincronizacao;
  disparo: string;
  iniciadoEm: string;
  finalizadoEm: string | null;
  duracaoSegundos: number | null;
  registrosLidos: number | null;
  registrosPersistidos: number | null;
  registrosIgnorados: number | null;
  periodoReferencia: string | null;
  mensagemErro: string | null;
}

/** Contagem de fontes em uma categoria temática. */
export interface CategoriaContagem {
  categoria: string;
  rotulo: string;
  total: number;
}

/** Consolidado do catálogo exibido no cabeçalho da Central de Fontes. */
export interface CatalogoResumo {
  totalFontes: number;
  fontesAtivas: number;
  fontesComFalha: number;
  fontesPendentes: number;
  fontesDesativadas: number;
  registrosTotais: number;
  categorias: CategoriaContagem[];
}

/** Resultado de um teste de conexão com a origem oficial. */
export interface TesteConexao {
  conectado: boolean;
  mensagem: string;
}

/** Totais da base territorial importada do IBGE. */
export interface ResumoTerritorial {
  ufs: number;
  municipios: number;
}
