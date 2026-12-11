import { calcularRisco, nivelCritico, nivelRisco, nomeTipoAlerta, pontuacaoRisco } from './risco';

// Mesmos casos de intelligence/test_nacional.py (test_pontuacao_e_nivel_de_risco): as fórmulas precisam bater.
describe('risco', () => {
  it('sem alertas é zero e "sem"', () => {
    expect(pontuacaoRisco([])).toBe(0);
    expect(pontuacaoRisco(undefined)).toBe(0);
    expect(nivelRisco(0)).toBe('sem');
  });

  it('pesa a confiança e soma categorias distintas', () => {
    expect(pontuacaoRisco([{ confianca: 'baixo', categoria: 'financeiro' }])).toBe(15);
    expect(pontuacaoRisco([{ confianca: 'moderado', categoria: 'financeiro' }, { confianca: 'baixo', categoria: 'societário' }])).toBe(55);
    expect(pontuacaoRisco(Array(5).fill({ confianca: 'moderado' }))).toBe(100);
  });

  it('classifica nos cinco níveis', () => {
    expect([15, 30, 55, 75, 100].map(nivelRisco)).toEqual(['baixo', 'moderado', 'elevado', 'alto', 'critico']);
    expect(calcularRisco([{ confianca: 'moderado', categoria: 'transparencia' }])).toEqual({ pontuacao: 30, nivel: 'moderado' });
  });

  it('destaca só os níveis elevado, alto e crítico', () => {
    expect(['sem', 'baixo', 'moderado', 'elevado', 'alto', 'critico'].map(nivelCritico))
      .toEqual([false, false, false, true, true, true]);
  });

  it('dá nome legível aos tipos de alerta', () => {
    expect(nomeTipoAlerta('VALOR_IMPLAUSIVEL_NA_FONTE')).toBe('Valor implausível publicado na fonte');
    expect(nomeTipoAlerta('PAGO_ACIMA_EMPENHO')).toBe('Pagamento acima do valor comparável');
    expect(nomeTipoAlerta('REGRA_NOVA')).toBe('Regra nova');
  });
});
