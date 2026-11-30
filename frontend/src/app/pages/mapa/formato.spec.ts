import { describe, expect, it } from 'vitest';
import { emReais, fonteCurta, fracao, periodoCurto, porHabitante, reaisAbreviado, reaisExato } from './formato';

describe('formatação da ficha territorial', () => {
  it('abrevia com duas casas e mostra o exato com centavos', () => {
    expect(reaisAbreviado(13_893_623_000)).toBe('R$ 13,89 bi');
    expect(reaisAbreviado(998_273_766.12)).toBe('R$ 998,27 mi');
    expect(reaisAbreviado(492_782_000)).toBe('R$ 492,78 mi');
    expect(reaisAbreviado(null)).toBe('—');
    expect(reaisExato(998_273_766.12)).toBe('R$ 998.273.766,12');
  });

  it('converte mil reais e recusa unidades não monetárias', () => {
    expect(emReais(13_893_623, 'Mil Reais')).toBe(13_893_623_000);
    expect(emReais(10, 'Reais')).toBe(10);
    expect(emReais(10, 'Hospitais')).toBeNull();
  });

  it('encurta período e fonte', () => {
    expect(periodoCurto('2026-11')).toBe('Nov/2026');
    expect(periodoCurto('2025')).toBe('2025');
    expect(fonteCurta('CNES (Estabelecimentos de Saúde) (DATASUS / MS)')).toBe('CNES');
    expect(fonteCurta('SICONFI (Tesouro Nacional)')).toBe('SICONFI');
    expect(fonteCurta('PIB Municipal (IBGE)')).toBe('IBGE');
  });

  it('calcula razões só com base válida', () => {
    expect(fracao(38_919_225.41, 896_056_698.9)).toBeCloseTo(4.343, 2);
    expect(fracao(1, 0)).toBeNull();
    expect(porHabitante(38_919_225.41, 85_806)).toBeCloseTo(453.57, 2);
    expect(porHabitante(1, null)).toBeNull();
  });
});
