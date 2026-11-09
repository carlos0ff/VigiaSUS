import { COR_SEM_DADO, COR_ZERO, caixaDe, classificar, corDe, formatar, normalizar } from './escala';

/**
 * Testa a escala de cores e a formatação do mapa.
 *
 * A escolha das classes decide o que o mapa mostra. Um erro aqui não quebra
 * nada visível — o mapa continua colorido —, mas pinta o país de forma
 * enganosa. Por isso cada regra tem um caso.
 */
describe('escala do mapa', () => {
  it('separa o zero em classe própria', () => {
    const classes = classificar([0, 0, 0, 1, 2, 3, 4, 5, 6, 7, 8]);

    expect(classes[0]).toEqual({ minimo: 0, maximo: 0, cor: COR_ZERO });
    expect(corDe(0, classes)).toBe(COR_ZERO);
    expect(corDe(1, classes)).not.toBe(COR_ZERO);
  });

  it('usa quantis, para valores assimétricos não caírem todos na mesma cor', () => {
    // Uma capital com valor enorme e o resto do país baixo: com intervalos
    // iguais, todos os municípios pequenos teriam a mesma cor.
    const valores = [...Array.from({ length: 99 }, (_, i) => i + 1), 100_000];
    const classes = classificar(valores);
    const cores = new Set(valores.slice(0, 99).map(v => corDe(v, classes)));

    expect(cores.size).toBeGreaterThan(2);
  });

  it('não gera faixa vazia quando muitos valores se repetem', () => {
    const classes = classificar([5, 5, 5, 5, 5, 5, 5, 5, 9]);

    for (const classe of classes) {
      expect(classe.maximo).toBeGreaterThanOrEqual(classe.minimo);
    }
    const limites = classes.map(c => c.maximo);
    expect(new Set(limites).size).toBe(limites.length);
  });

  it('pinta a ausência de dado com cor distinta de qualquer classe', () => {
    const classes = classificar([1, 2, 3, 4, 5]);

    expect(corDe(null, classes)).toBe(COR_SEM_DADO);
    expect(corDe(undefined, classes)).toBe(COR_SEM_DADO);
    expect(classes.map(c => c.cor)).not.toContain(COR_SEM_DADO);
  });

  it('sem valores, não inventa classes', () => {
    expect(classificar([])).toEqual([]);
  });

  it('formata mil reais na ordem de grandeza certa', () => {
    expect(formatar(22_291_877, 'Mil Reais')).toBe('R$ 22,3 bi');
    expect(formatar(35.762676, 'Mil Reais por habitante')).toBe('R$ 35.763');
    expect(formatar(0.481288, 'Hospitais por 100 mil habitantes')).toBe('0,48');
    expect(formatar(null, 'Hospitais')).toBe('—');
    expect(formatar(637_830_645.39, 'Reais')).toBe('R$ 637,8 mi');
    expect(formatar(948.3, 'Reais por habitante')).toBe('R$ 948');
  });

  it('busca ignora acento e caixa', () => {
    expect(normalizar('São Paulo')).toBe(normalizar('sao paulo'));
    expect(normalizar('Itabaiana')).toBe('itabaiana');
  });

  it('calcula a caixa de um multipolígono', () => {
    const caixa = caixaDe({
      type: 'MultiPolygon',
      coordinates: [[[[-37, -11], [-36, -11], [-36, -10], [-37, -10]]], [[[-38, -12], [-37.5, -12], [-37.5, -11.5]]]],
    });
    expect(caixa).toEqual([-38, -12, -36, -10]);
  });
});
