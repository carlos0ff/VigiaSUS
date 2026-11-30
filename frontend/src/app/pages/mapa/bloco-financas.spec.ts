import { describe, expect, it } from 'vitest';
import { reais, variacao } from './bloco-financas';

describe('bloco de finanças', () => {
  it('abrevia valores em reais', () => {
    expect(reais(3_221_705_809.53)).toBe('R$ 3,22 bi');
    expect(reais(632_194_641)).toBe('R$ 632,2 mi');
    expect(reais(12_300)).toBe('R$ 12,3 mil');
    expect(reais(null)).toBe('—');
  });

  it('calcula variação só quando há base', () => {
    expect(variacao(110, 100)).toBeCloseTo(10);
    expect(variacao(100, 0)).toBeNull();
    expect(variacao(null, 100)).toBeNull();
  });
});
