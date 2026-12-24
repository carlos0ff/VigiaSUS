import {
  CONEXOES_EXEMPLO, CategoriaEvento, ENTIDADES_EXEMPLO, EVENTOS_EXEMPLO, Entidade, INSIGHTS_EXEMPLO,
  Nivel, Severidade, TipoEntidade,
} from './dados-exemplo';

/** Cores e rótulos das telas de exemplo, na paleta principal do VigiaSUS (destaque azul, sem verde nem laranja). */

export const COR_NIVEL: Record<Nivel, string> = {
  0: '#60a5fa',
  1: '#3b82f6',
  2: '#93c5fd',
  3: '#a78bfa',
  4: '#a8a29e',
};

/** Severidade sem vermelho: âmbar para o que pede atenção primeiro, violeta e cinza abaixo. */
export const SEVERIDADE: Record<Severidade, { rotulo: string; cor: string }> = {
  critico: { rotulo: 'Crítico', cor: '#facc15' },
  alto: { rotulo: 'Alto', cor: '#a78bfa' },
  medio: { rotulo: 'Médio', cor: '#a8a29e' },
};

export const TIPO: Record<TipoEntidade, { rotulo: string; cor: string }> = {
  unidade: { rotulo: 'Unidade de saúde', cor: '#60a5fa' },
  pessoa: { rotulo: 'Pessoa', cor: '#bfdbfe' },
  empresa: { rotulo: 'Empresa', cor: '#a78bfa' },
  orgao: { rotulo: 'Órgão', cor: '#93c5fd' },
  contrato: { rotulo: 'Contrato', cor: '#818cf8' },
  financeiro: { rotulo: 'Financeiro', cor: '#3b82f6' },
  processo: { rotulo: 'Processo', cor: '#d6d3d1' },
  patrimonio: { rotulo: 'Patrimônio', cor: '#a8a29e' },
};

export const CATEGORIA: Record<CategoriaEvento, { rotulo: string; cor: string }> = {
  juridico: { rotulo: 'Jurídico', cor: '#facc15' },
  empresa: { rotulo: 'Empresa', cor: '#a78bfa' },
  pessoa: { rotulo: 'Pessoa', cor: '#60a5fa' },
  financeiro: { rotulo: 'Financeiro', cor: '#3b82f6' },
  regulatorio: { rotulo: 'Regulatório', cor: '#93c5fd' },
  saude: { rotulo: 'Saúde', cor: '#bfdbfe' },
  contrato: { rotulo: 'Contrato', cor: '#818cf8' },
};

/** Fundo e borda translúcidos de um selo a partir da cor em hexadecimal. */
export function selo(cor: string): Record<string, string> {
  return { color: cor, background: cor + '1a', border: `1px solid ${cor}55` };
}

/** R$ 47M, R$ 2.4M, R$ 800K — o formato curto das telas de referência. */
export function valorCurto(valor: number): string {
  if (valor >= 1_000_000) {
    return 'R$ ' + (valor / 1_000_000).toLocaleString('pt-BR', { maximumFractionDigits: 1 }) + ' mi';
  }
  if (valor >= 1_000) {
    return 'R$ ' + (valor / 1_000).toLocaleString('pt-BR', { maximumFractionDigits: 0 }) + ' mil';
  }
  return 'R$ ' + valor.toLocaleString('pt-BR');
}

const porId = new Map(ENTIDADES_EXEMPLO.map(e => [e.id, e]));

export function entidade(id: string): Entidade | undefined {
  return porId.get(id);
}

/** Totais do cabeçalho, contados a partir dos dados de exemplo e não escritos à mão. */
export const RESUMO_EXEMPLO = {
  entidades: ENTIDADES_EXEMPLO.length,
  conexoes: CONEXOES_EXEMPLO.length,
  fontes: new Set([
    ...INSIGHTS_EXEMPLO.flatMap(i => i.fontes),
    ...EVENTOS_EXEMPLO.map(e => e.fonte),
  ]).size,
  alertas: INSIGHTS_EXEMPLO.filter(i => i.severidade === 'critico').length,
};
