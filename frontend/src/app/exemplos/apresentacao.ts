import {
  CONEXOES_EXEMPLO, CategoriaEvento, ENTIDADES_EXEMPLO, EVENTOS_EXEMPLO, Entidade, INSIGHTS_EXEMPLO,
  Nivel, Severidade, TipoEntidade,
} from './dados-exemplo';

/** Cores e rótulos das telas de exemplo, na paleta principal do VigiaSUS (destaque azul, sem verde nem laranja). */

export const COR_NIVEL: Record<Nivel, string> = {
  0: '#5b6bff',
  1: '#5b6bff',
  2: '#8b97ff',
  3: '#a78bfa',
  4: '#a3a3a3',
};

/** Severidade sem vermelho: âmbar para o que pede atenção primeiro, violeta e cinza abaixo. */
export const SEVERIDADE: Record<Severidade, { rotulo: string; cor: string }> = {
  critico: { rotulo: 'Crítico', cor: '#facc15' },
  alto: { rotulo: 'Alto', cor: '#a78bfa' },
  medio: { rotulo: 'Médio', cor: '#a3a3a3' },
};

export const TIPO: Record<TipoEntidade, { rotulo: string; cor: string }> = {
  unidade: { rotulo: 'Unidade de saúde', cor: '#5b6bff' },
  pessoa: { rotulo: 'Pessoa', cor: '#bfdbfe' },
  empresa: { rotulo: 'Empresa', cor: '#a78bfa' },
  orgao: { rotulo: 'Órgão', cor: '#8b97ff' },
  contrato: { rotulo: 'Contrato', cor: '#818cf8' },
  financeiro: { rotulo: 'Financeiro', cor: '#5b6bff' },
  processo: { rotulo: 'Processo', cor: '#d4d4d4' },
  patrimonio: { rotulo: 'Patrimônio', cor: '#a3a3a3' },
};

export const CATEGORIA: Record<CategoriaEvento, { rotulo: string; cor: string }> = {
  juridico: { rotulo: 'Jurídico', cor: '#facc15' },
  empresa: { rotulo: 'Empresa', cor: '#a78bfa' },
  pessoa: { rotulo: 'Pessoa', cor: '#5b6bff' },
  financeiro: { rotulo: 'Financeiro', cor: '#5b6bff' },
  regulatorio: { rotulo: 'Regulatório', cor: '#8b97ff' },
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
