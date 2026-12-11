/**
 * Formatação dos números da ficha territorial.
 *
 * Os valores chegam do backend como estão na fonte; aqui só muda a forma de
 * escrever. O valor exato sempre acompanha a forma abreviada (dica ao passar o
 * mouse), para que ninguém precise confiar no arredondamento.
 */

const MESES = ['Jan', 'Fev', 'Mar', 'Abr', 'Mai', 'Jun', 'Jul', 'Ago', 'Set', 'Out', 'Nov', 'Dez'];

function decimal(v: number, casas: number): string {
  return v.toLocaleString('pt-BR', { minimumFractionDigits: casas, maximumFractionDigits: casas });
}

/** Converte para reais quando a unidade da fonte é "Mil Reais". */
export function emReais(valor: number, unidade: string | null | undefined): number | null {
  const u = (unidade ?? '').toLowerCase();
  if (u === 'reais') return valor;
  if (u === 'mil reais') return valor * 1000;
  return null;
}

/** R$ 13,89 bi / R$ 998,27 mi / R$ 12,30 mil — leitura rápida, com duas casas. */
export function reaisAbreviado(valor: number | null | undefined): string {
  if (valor == null) return '—';
  const abs = Math.abs(valor);
  if (abs >= 1e9) return `R$ ${decimal(valor / 1e9, 2)} bi`;
  if (abs >= 1e6) return `R$ ${decimal(valor / 1e6, 2)} mi`;
  if (abs >= 1e3) return `R$ ${decimal(valor / 1e3, 2)} mil`;
  return `R$ ${decimal(valor, 2)}`;
}

/** R$ 998.273.766,12 — o valor completo, com centavos. */
export function reaisExato(valor: number | null | undefined): string {
  if (valor == null) return '—';
  return 'R$ ' + decimal(valor, 2);
}

/** "2026-11" → "Nov/2026"; outros formatos passam inalterados. */
export function periodoCurto(periodo: string | null | undefined): string {
  if (!periodo) return '—';
  const m = /^(\d{4})-(\d{2})$/.exec(periodo);
  return m ? `${MESES[+m[2] - 1]}/${m[1]}` : periodo;
}

/** "CNES (Estabelecimentos de Saúde) (DATASUS / MS)" → "CNES"; "PIB Municipal (IBGE)" → "IBGE". */
export function fonteCurta(fonte: string | null | undefined): string {
  if (!fonte) return '—';
  if (/\bCNES\b/.test(fonte)) return 'CNES';
  if (/SICONFI/i.test(fonte)) return 'SICONFI';
  if (/\(IBGE\)|^IBGE\b/.test(fonte)) return 'IBGE';
  return fonte.split(' (')[0];
}

/** 85806 → "85.806"; casas opcionais. */
export function numero(v: number | null | undefined, casas = 0): string {
  return v == null ? '—' : decimal(v, casas);
}

/** 4,3% (uma casa). */
export function pct(v: number | null | undefined): string {
  return v == null ? '—' : v.toLocaleString('pt-BR', { maximumFractionDigits: 1 }) + '%';
}

/** Razão em %, ou nulo sem base. */
export function fracao(parte: number | null | undefined, todo: number | null | undefined): number | null {
  if (parte == null || todo == null || todo === 0) return null;
  return (parte / todo) * 100;
}

/** Valor por habitante, ou nulo sem população. */
export function porHabitante(valor: number | null | undefined, populacao: number | null | undefined): number | null {
  if (valor == null || !populacao) return null;
  return valor / populacao;
}
