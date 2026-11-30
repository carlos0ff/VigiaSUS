/**
 * Identidade dos agentes de IA no chat.
 *
 * Os nomes são só apresentação: cada um corresponde a um agente real do serviço
 * intelligence (agentes.py e chat_ia.py), cujo papel, missão e prompt não mudam.
 * As descrições abaixo reproduzem o que cada agente de fato faz.
 */
export type AgenteId = 'relator' | 'contratos' | 'financeiro' | 'societario' | 'lavagem' | 'evidencias';
export type Participante = AgenteId | 'central';

export interface Agente {
  id: AgenteId;
  /** Nome no chat. */
  codinome: string;
  /** Especialidade exibida. */
  titulo: string;
  /** Nome interno do agente no serviço (agentes.py / chat_ia.py). */
  nomeInterno: string;
  numero: number;
  descricao: string;
  /** O que o agente faz na conversa, verificável no código do serviço. */
  capacidades: string[];
  /** Cor de identificação (avatar e nome nas conversas em grupo). */
  cor: string;
  sugestoes: string[];
}

export const AGENTES: Agente[] = [
  {
    id: 'relator', codinome: 'ATLAS', titulo: 'Coordenador de Inteligência', nomeInterno: 'Relator investigativo', numero: 6,
    descricao: 'Responde pela equipe: consolida os achados de todos os agentes, os padrões, as lacunas e as recomendações da análise.',
    capacidades: ['Consolida os achados de todas as áreas', 'Resume a análise e a conclusão técnica', 'Aponta lacunas e diligências'],
    cor: '#6366f1',
    sugestoes: ['Quais são os achados mais graves?', 'Resuma a análise em 5 linhas.', 'O que falta investigar?'],
  },
  {
    id: 'contratos', codinome: 'ARGOS', titulo: 'Investigador de Contratos', nomeInterno: 'Auditor de contratos', numero: 2,
    descricao: 'Analisa licitações, propostas, contratos, aditivos, preços e execução dos serviços (Lei 14.133/2021 e Lei 8.666/93).',
    capacidades: ['Prioriza os achados de contratos e licitações', 'Compara contratado, aditivos e pago', 'Aponta fracionamento e sobrepreço como indícios'],
    cor: '#f59e0b',
    sugestoes: ['Há sinais de fracionamento ou sobrepreço?', 'Quais contratos têm mais aditivos?', 'Há concentração em algum fornecedor?'],
  },
  {
    id: 'financeiro', codinome: 'MIDAS', titulo: 'Analista Financeiro', nomeInterno: 'Auditor financeiro', numero: 1,
    descricao: 'Analisa orçamento, despesas, empenhos, liquidações, pagamentos e diferenças contábeis.',
    capacidades: ['Prioriza os achados financeiros', 'Explica totais e cálculos demonstráveis', 'Aponta pagamentos acima do contratado'],
    cor: '#10b981',
    sugestoes: ['Os pagamentos superam o contratado?', 'Explique os cálculos dos valores apontados.', 'Há pagamentos duplicados?'],
  },
  {
    id: 'societario', codinome: 'NEXUS', titulo: 'Analista de Vínculos', nomeInterno: 'Analista societário', numero: 3,
    descricao: 'Monta a rede de empresas, sócios, administradores e relacionamentos documentados na análise.',
    capacidades: ['Prioriza os achados societários', 'Explica vínculos entre empresas e agentes públicos', 'Lê a rede registrada no relatório da análise'],
    cor: '#a855f7',
    sugestoes: ['Quais empresas compartilham sócios ou endereço?', 'Há agentes públicos ligados a fornecedores?', 'Explique a rede de relacionamentos.'],
  },
  {
    id: 'lavagem', codinome: 'SENTINEL', titulo: 'Auditor de Irregularidades', nomeInterno: 'Analista de lavagem', numero: 4,
    descricao: 'Procura padrões compatíveis com tipologias de lavagem, ocultação patrimonial e interposição de pessoas (COAF/GAFI).',
    capacidades: ['Prioriza padrões suspeitos e indicadores de risco', 'Relaciona tipologias aos achados', 'Indica que dados faltam para avaliar'],
    cor: '#ef4444',
    sugestoes: ['Há fluxos circulares de dinheiro?', 'Existe interposição de empresas?', 'Que dados faltam para avaliar lavagem?'],
  },
  {
    id: 'evidencias', codinome: 'ORACLE', titulo: 'Analista de Evidências', nomeInterno: 'Analista de evidências', numero: 5,
    descricao: 'Confere a consistência dos achados, as contradições entre agentes, o lastro documental e as lacunas.',
    capacidades: ['Avalia o lastro de cada achado', 'Aponta contradições e lacunas', 'Recomenda diligências'],
    cor: '#06b6d4',
    sugestoes: ['Quais achados têm lastro mais fraco?', 'Há contradições entre os agentes?', 'Quais diligências você recomenda?'],
  },
];

export const CENTRAL = {
  id: 'central' as const,
  nome: 'VigiaSUS Intelligence — Central de Investigação',
  curto: 'Central de Investigação',
  descricao: 'Grupo com os seis agentes. Sem menção, ATLAS responde pela equipe; mencione @ARGOS, @MIDAS, @NEXUS, @SENTINEL ou @ORACLE para perguntar a um agente.',
  sugestoes: ['@ATLAS consolide os resultados da equipe.', '@MIDAS analise os pagamentos.', '@NEXUS quais vínculos societários aparecem?', '@ORACLE quais evidências sustentam os achados?'],
};

export const SUGESTOES_SEM_ANALISE = [
  'Como a equipe de agentes trabalha?', 'O que é um indício e o que é um fato?', 'Por que os nomes aparecem como PESSOA_001?',
];

export const RESSALVA =
  'Respostas geradas por IA a partir do relatório da análise, com pessoas e empresas pseudonimizadas. ' +
  'Indícios não constituem comprovação de crimes; nenhuma pessoa ou empresa é acusada. Confira sempre as evidências.';

export function agente(id?: string | null): Agente | undefined {
  return AGENTES.find((a) => a.id === id);
}

/** Agentes mencionados com @CODINOME no texto, na ordem em que aparecem, sem repetir. */
export function mencoes(texto: string): AgenteId[] {
  const vistos: AgenteId[] = [];
  for (const m of texto.matchAll(/@([A-Za-z]+)/g)) {
    const a = AGENTES.find((x) => x.codinome === m[1].toUpperCase());
    if (a && !vistos.includes(a.id)) vistos.push(a.id);
  }
  return vistos;
}

export function iniciais(a: Agente) {
  return a.codinome.slice(0, 2);
}
