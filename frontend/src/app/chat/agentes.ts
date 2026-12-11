/**
 * Identidade dos agentes de IA no chat.
 *
 * Os nomes são os mesmos do serviço intelligence (agentes.EQUIPE: Cifra, Edital, Elo, Rastro,
 * Prova e Síntese), para o chat, os relatórios e os PDFs falarem da mesma equipe.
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
    id: 'relator', codinome: 'Síntese', titulo: 'Relator investigativo', nomeInterno: 'Relator investigativo', numero: 6,
    descricao: 'Responde pela equipe: consolida os achados de todos os agentes, os padrões, as lacunas e as recomendações da análise.',
    capacidades: ['Consolida os achados de todas as áreas', 'Resume a análise e a conclusão técnica', 'Aponta lacunas e diligências'],
    cor: '#6366f1',
    sugestoes: ['Quais são os achados mais graves?', 'Resuma a análise em 5 linhas.', 'O que falta investigar?'],
  },
  {
    id: 'contratos', codinome: 'Edital', titulo: 'Auditor de contratos', nomeInterno: 'Auditor de contratos', numero: 2,
    descricao: 'Analisa licitações, propostas, contratos, aditivos, preços e execução dos serviços (Lei 14.133/2021 e Lei 8.666/93).',
    capacidades: ['Prioriza os achados de contratos e licitações', 'Compara contratado, aditivos e pago', 'Aponta fracionamento e sobrepreço como indícios'],
    cor: '#f59e0b',
    sugestoes: ['Há sinais de fracionamento ou sobrepreço?', 'Quais contratos têm mais aditivos?', 'Há concentração em algum fornecedor?'],
  },
  {
    id: 'financeiro', codinome: 'Cifra', titulo: 'Auditor financeiro', nomeInterno: 'Auditor financeiro', numero: 1,
    descricao: 'Analisa orçamento, despesas, empenhos, liquidações, pagamentos e diferenças contábeis.',
    capacidades: ['Prioriza os achados financeiros', 'Explica totais e cálculos demonstráveis', 'Aponta pagamentos acima do contratado'],
    cor: '#10b981',
    sugestoes: ['Os pagamentos superam o contratado?', 'Explique os cálculos dos valores apontados.', 'Há pagamentos duplicados?'],
  },
  {
    id: 'societario', codinome: 'Elo', titulo: 'Analista societário', nomeInterno: 'Analista societário', numero: 3,
    descricao: 'Monta a rede de empresas, sócios, administradores e relacionamentos documentados na análise.',
    capacidades: ['Prioriza os achados societários', 'Explica vínculos entre empresas e agentes públicos', 'Lê a rede registrada no relatório da análise'],
    cor: '#a855f7',
    sugestoes: ['Quais empresas compartilham sócios ou endereço?', 'Há agentes públicos ligados a fornecedores?', 'Explique a rede de relacionamentos.'],
  },
  {
    id: 'lavagem', codinome: 'Rastro', titulo: 'Analista de lavagem', nomeInterno: 'Analista de lavagem', numero: 4,
    descricao: 'Procura padrões compatíveis com tipologias de lavagem, ocultação patrimonial e interposição de pessoas (COAF/GAFI).',
    capacidades: ['Prioriza padrões suspeitos e indicadores de risco', 'Relaciona tipologias aos achados', 'Indica que dados faltam para avaliar'],
    cor: '#ef4444',
    sugestoes: ['Há fluxos circulares de dinheiro?', 'Existe interposição de empresas?', 'Que dados faltam para avaliar lavagem?'],
  },
  {
    id: 'evidencias', codinome: 'Prova', titulo: 'Analista de evidências', nomeInterno: 'Analista de evidências', numero: 5,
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
  descricao: 'Grupo com os seis agentes. Sem menção, Síntese responde pela equipe; mencione @Cifra, @Edital, @Elo, @Rastro ou @Prova para perguntar a um agente.',
  sugestoes: ['@Síntese consolide os resultados da equipe.', '@Cifra analise os pagamentos.', '@Elo quais vínculos societários aparecem?', '@Prova quais evidências sustentam os achados?'],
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
  for (const m of texto.matchAll(/@([\p{L}]+)/gu)) {
    const a = AGENTES.find((x) => sem(x.codinome) === sem(m[1]));
    if (a && !vistos.includes(a.id)) vistos.push(a.id);
  }
  return vistos;
}

/** Comparação sem acento e sem caixa: "@sintese" menciona Síntese. */
export function sem(t: string) {
  return t.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
}

export function iniciais(a: Agente) {
  return a.codinome.slice(0, 2).toUpperCase();
}
