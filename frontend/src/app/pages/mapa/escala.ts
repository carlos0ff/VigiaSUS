/**
 * Escala de cores do mapa: classes, cores e rótulos da legenda.
 *
 * Fica fora do componente para poder ser testada sem WebGL — o MapLibre não
 * roda no jsdom, mas a escolha das classes é exatamente o que pode distorcer a
 * leitura do mapa e por isso precisa de teste.
 */

/** Índigo sequencial (identidade da demo publicada), do escuro (menor) para o claro (maior). */
export const PALETA = ['#1e1b6b', '#2a32a8', '#3f4fe0', '#5b6bff', '#a5adff'];

/** Cor dos municípios sem valor no período: distinta de qualquer classe. */
export const COR_SEM_DADO = '#1c1c1c';

/** Cor reservada ao zero, quando ele ocorre: "nenhuma unidade" não é "pouca". */
export const COR_ZERO = '#0b0b0b';

/** Uma faixa da legenda. */
export interface Classe {
  minimo: number;
  maximo: number;
  cor: string;
}

/**
 * Divide os valores em até cinco classes por quantis.
 *
 * Quantis, e não intervalos iguais: valores de saúde e de renda por município
 * são muito assimétricos. Com intervalos iguais, um punhado de capitais ocupa
 * a classe de cima e quase todo o país cai na mesma cor.
 *
 * O zero, quando existe, vira classe própria. Num indicador de hospitais,
 * metade dos municípios pode não ter nenhum; misturá-los com quem tem pouco
 * esconderia justamente a ausência que o mapa deveria mostrar.
 */
export function classificar(valores: number[]): Classe[] {
  const validos = valores.filter(v => Number.isFinite(v)).sort((a, b) => a - b);
  if (!validos.length) return [];

  const classes: Classe[] = [];
  const temZero = validos[0] === 0;
  if (temZero) classes.push({ minimo: 0, maximo: 0, cor: COR_ZERO });

  const positivos = validos.filter(v => v > 0);
  if (!positivos.length) return classes;

  // Cortes nos quantis, sem repetir: com muitos valores iguais, dois quantis
  // caem no mesmo número e produziriam uma faixa vazia na legenda.
  const cortes: number[] = [];
  for (let i = 1; i < PALETA.length; i++) {
    const corte = positivos[Math.floor((i * positivos.length) / PALETA.length)];
    if (corte !== undefined && (cortes.length === 0 || corte > cortes[cortes.length - 1])) {
      cortes.push(corte);
    }
  }

  const limites = [positivos[0], ...cortes, positivos[positivos.length - 1]];
  const unicos = limites.filter((v, i) => i === 0 || v > limites[i - 1]);
  const faixas = Math.max(1, unicos.length - 1);
  // Com poucas faixas, usa as cores claras do fim da paleta para manter contraste.
  const cores = PALETA.slice(PALETA.length - faixas);

  for (let i = 0; i < faixas; i++) {
    classes.push({
      minimo: unicos[i] ?? positivos[0],
      maximo: unicos[i + 1] ?? positivos[positivos.length - 1],
      cor: cores[i],
    });
  }
  return classes;
}

/** Cor de um valor, conforme as classes calculadas. */
export function corDe(valor: number | null | undefined, classes: Classe[]): string {
  if (valor === null || valor === undefined || !Number.isFinite(valor)) return COR_SEM_DADO;
  if (valor === 0 && classes[0]?.maximo === 0) return COR_ZERO;
  for (const classe of classes) {
    if (valor <= classe.maximo) return classe.cor;
  }
  return classes.length ? classes[classes.length - 1].cor : COR_SEM_DADO;
}

/**
 * Formata para a legenda e os rótulos, abreviando grandezas grandes.
 *
 * Em mil reais, 22.291.877 vira "R$ 22,3 bi": a série do IBGE é publicada em
 * milhares, e mostrar o número cru faria o leitor errar a ordem de grandeza.
 */
export function formatar(valor: number | null | undefined, unidade: string | null): string {
  if (valor === null || valor === undefined || !Number.isFinite(valor)) return '—';

  if (unidade === 'Mil Reais') {
    const reais = valor * 1_000;
    if (Math.abs(reais) >= 1e9) return `R$ ${(reais / 1e9).toLocaleString('pt-BR', { maximumFractionDigits: 1 })} bi`;
    if (Math.abs(reais) >= 1e6) return `R$ ${(reais / 1e6).toLocaleString('pt-BR', { maximumFractionDigits: 1 })} mi`;
    return `R$ ${reais.toLocaleString('pt-BR', { maximumFractionDigits: 0 })}`;
  }
  if (unidade?.startsWith('Mil Reais por')) {
    return `R$ ${(valor * 1_000).toLocaleString('pt-BR', { maximumFractionDigits: 0 })}`;
  }
  if (unidade === 'Reais') {
    if (Math.abs(valor) >= 1e9) return `R$ ${(valor / 1e9).toLocaleString('pt-BR', { maximumFractionDigits: 1 })} bi`;
    if (Math.abs(valor) >= 1e6) return `R$ ${(valor / 1e6).toLocaleString('pt-BR', { maximumFractionDigits: 1 })} mi`;
    return `R$ ${valor.toLocaleString('pt-BR', { maximumFractionDigits: 0 })}`;
  }
  if (unidade?.startsWith('Reais por')) {
    return `R$ ${valor.toLocaleString('pt-BR', { maximumFractionDigits: 0 })}`;
  }
  if (Math.abs(valor) >= 1e6) return `${(valor / 1e6).toLocaleString('pt-BR', { maximumFractionDigits: 1 })} mi`;
  const casas = Math.abs(valor) < 10 && valor % 1 !== 0 ? 2 : Math.abs(valor) < 100 && valor % 1 !== 0 ? 1 : 0;
  return valor.toLocaleString('pt-BR', { maximumFractionDigits: casas, minimumFractionDigits: casas });
}

/** Retira acento e caixa, para "sao paulo" encontrar "São Paulo". */
export function normalizar(texto: string): string {
  return texto.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().trim();
}

/** Caixa delimitadora [oeste, sul, leste, norte] de uma geometria GeoJSON. */
export function caixaDe(geometria: { type: string; coordinates: unknown }): [number, number, number, number] {
  let oeste = Infinity, sul = Infinity, leste = -Infinity, norte = -Infinity;
  const percorrer = (c: unknown): void => {
    if (Array.isArray(c) && typeof c[0] === 'number') {
      const [x, y] = c as number[];
      if (x < oeste) oeste = x;
      if (x > leste) leste = x;
      if (y < sul) sul = y;
      if (y > norte) norte = y;
    } else if (Array.isArray(c)) {
      c.forEach(percorrer);
    }
  };
  percorrer(geometria.coordinates);
  return [oeste, sul, leste, norte];
}

/** Une caixas delimitadoras. */
export function unirCaixas(caixas: [number, number, number, number][]): [number, number, number, number] {
  return caixas.reduce(
    (a, b) => [Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[2], b[2]), Math.max(a[3], b[3])],
    [Infinity, Infinity, -Infinity, -Infinity],
  );
}
