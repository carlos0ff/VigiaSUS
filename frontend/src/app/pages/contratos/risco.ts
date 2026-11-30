/**
 * Pontuação de risco de um contrato a partir dos alertas (indícios) vinculados a ele.
 *
 * Não é juízo de irregularidade: resume quantos indícios existem e com que confiança,
 * para ordenar a fila de análise. A mesma fórmula está no serviço de inteligência
 * (intelligence/nacional.py, `pontuacao_risco` e `nivel_risco`); as duas precisam continuar iguais.
 */
export type NivelRisco = 'sem' | 'baixo' | 'moderado' | 'elevado' | 'alto' | 'critico';

export interface Risco {
  pontuacao: number;
  nivel: NivelRisco;
}

export interface AlertaPontuavel {
  confianca?: string | null;
  categoria?: string | null;
}

const PESO_CONFIANCA: Record<string, number> = {
  alto: 45, alta: 45, moderado: 30, moderada: 30, baixo: 15, baixa: 15,
};

/** Limite inferior de cada nível, do menor para o maior. */
const LIMITES: [NivelRisco, number][] = [
  ['baixo', 1], ['moderado', 25], ['elevado', 50], ['alto', 70], ['critico', 90],
];

export const NIVEIS: { id: NivelRisco; nome: string; descricao: string }[] = [
  { id: 'sem', nome: 'Sem indícios', descricao: 'Nenhum alerta vinculado ao contrato' },
  { id: 'baixo', nome: 'Baixo', descricao: 'Pontuação de 1 a 24' },
  { id: 'moderado', nome: 'Moderado', descricao: 'Pontuação de 25 a 49' },
  { id: 'elevado', nome: 'Elevado', descricao: 'Pontuação de 50 a 69' },
  { id: 'alto', nome: 'Alto', descricao: 'Pontuação de 70 a 89' },
  { id: 'critico', nome: 'Crítico', descricao: 'Pontuação de 90 a 100' },
];

export const FORMULA_RISCO =
  'Soma dos alertas vinculados ao contrato, pela confiança de cada um (alta 45, moderada 30, baixa 15), ' +
  'mais 10 por categoria distinta além da primeira, limitada a 100. Indica prioridade de análise, não irregularidade.';

export function pontuacaoRisco(alertas: AlertaPontuavel[] | null | undefined): number {
  if (!alertas?.length) return 0;
  const soma = alertas.reduce((t, a) => t + (PESO_CONFIANCA[String(a.confianca ?? '').toLowerCase()] ?? 30), 0);
  const categorias = new Set(alertas.map((a) => a.categoria || 'outros'));
  return Math.min(100, soma + 10 * (categorias.size - 1));
}

export function nivelRisco(pontos: number): NivelRisco {
  let nivel: NivelRisco = 'sem';
  for (const [nome, minimo] of LIMITES) if (pontos >= minimo) nivel = nome;
  return nivel;
}

export function calcularRisco(alertas: AlertaPontuavel[] | null | undefined): Risco {
  const pontuacao = pontuacaoRisco(alertas);
  return { pontuacao, nivel: nivelRisco(pontuacao) };
}

export function nomeNivel(nivel: NivelRisco | string): string {
  return NIVEIS.find((n) => n.id === nivel)?.nome ?? nivel;
}

/** Riscos elevado, alto e crítico: destacados na tabela e somados no indicador principal. */
export function nivelCritico(nivel: NivelRisco | string): boolean {
  return nivel === 'elevado' || nivel === 'alto' || nivel === 'critico';
}

/** Nomes legíveis dos tipos de alerta das regras de intelligence/analysis.py e nacional.py. */
const TIPOS: Record<string, string> = {
  VALOR_IMPLAUSIVEL_NA_FONTE: 'Valor implausível publicado na fonte',
  CONCILIACAO_DIVERGENTE: 'Fontes divergentes para o mesmo fato',
  TOTAIS_CONCORRENTES: 'Totais concorrentes no mesmo recorte',
  POSSIVEL_DUPLICIDADE: 'Possível pagamento em duplicidade',
  DOCUMENTACAO_INCOMPLETA: 'Documentação incompleta',
  ADITIVOS_RECORRENTES: 'Aditivos recorrentes',
  CONCENTRACAO: 'Concentração de pagamentos',
  PRECO_ATIPICO: 'Preço unitário atípico',
  PAGAMENTO_ACIMA_MEDICAO: 'Pagamento acima da medição',
  PRECO_ACIMA_REFERENCIA: 'Preço acima da referência',
  POSSIVEL_FRACIONAMENTO: 'Possível fracionamento',
  CONSTITUICAO_RECENTE: 'Estabelecimento recém-constituído',
  POSSIVEL_CONFLITO: 'Possível conflito de interesses',
  EMPRESA_RECENTE: 'Empresa aberta pouco antes do contrato',
  DIVERGENCIA_DESTINACAO: 'Destinação divergente',
  DIVERGENCIA_BENEFICIARIO: 'Beneficiário divergente',
  VARIACAO_PATRIMONIAL_A_CONCILIAR: 'Variação patrimonial a conciliar',
  COMPETICAO_RESTRITA_RECORRENTE: 'Competição restrita recorrente',
  FLUXO_FINANCEIRO_CIRCULAR: 'Fluxo financeiro circular',
};

export function nomeTipoAlerta(tipo?: string | null): string {
  if (!tipo) return 'Alerta';
  if (TIPOS[tipo]) return TIPOS[tipo];
  if (tipo.startsWith('PAGO_ACIMA_')) return 'Pagamento acima do valor comparável';
  if (tipo.startsWith('VINCULO_')) return 'Vínculo societário: ' + tipo.slice(8).toLowerCase().replace(/_/g, ' ');
  const t = tipo.toLowerCase().replace(/_/g, ' ');
  return t.charAt(0).toUpperCase() + t.slice(1);
}
