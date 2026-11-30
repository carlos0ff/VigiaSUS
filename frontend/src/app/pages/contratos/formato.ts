/** Formatação pt-BR usada pela tela de contratos e seus gráficos. */
const moedaCompactaFmt = new Intl.NumberFormat('pt-BR', {
  style: 'currency', currency: 'BRL', notation: 'compact', maximumFractionDigits: 1,
});
const moedaFmt = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
const numeroFmt = new Intl.NumberFormat('pt-BR');
const numeroCompactoFmt = new Intl.NumberFormat('pt-BR', { notation: 'compact', maximumFractionDigits: 1 });
const dataHoraFmt = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' });
const MESES = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'];

export type Formato = 'moeda' | 'numero';

export function moedaCompacta(v: number | null | undefined) {
  return v == null || !Number.isFinite(v) ? '—' : moedaCompactaFmt.format(v);
}
export function moedaCompleta(v: number | null | undefined) {
  return v == null || !Number.isFinite(v) ? '—' : moedaFmt.format(v);
}
export function numero(v: number | null | undefined) {
  return v == null || !Number.isFinite(v) ? '—' : numeroFmt.format(v);
}
export function numeroCompacto(v: number | null | undefined) {
  return v == null || !Number.isFinite(v) ? '—' : numeroCompactoFmt.format(v);
}
export function formatar(v: number | null | undefined, formato: Formato, compacto = true) {
  return formato === 'moeda'
    ? (compacto ? moedaCompacta(v) : moedaCompleta(v))
    : (compacto ? numeroCompacto(v) : numero(v));
}
export function porcentagem(parte: number, todo: number, casas = 1) {
  if (!todo) return '0%';
  return (100 * parte / todo).toLocaleString('pt-BR', { maximumFractionDigits: casas }) + '%';
}
/** "2026-11" → "nov/26". */
export function mesCurto(mes: string) {
  const m = /^(\d{4})-(\d{2})$/.exec(mes);
  return m ? MESES[Number(m[2]) - 1] + '/' + m[1].slice(2) : mes;
}
/** "2026-11" → "novembro de 2026". */
export function mesLongo(mes: string) {
  const m = /^(\d{4})-(\d{2})$/.exec(mes);
  return m ? new Date(Number(m[1]), Number(m[2]) - 1, 1).toLocaleDateString('pt-BR', { month: 'long', year: 'numeric' }) : mes;
}
export function dataHoraUnix(t?: number | null) {
  return t ? dataHoraFmt.format(new Date(t * 1000)) : '—';
}
/** "há 5 min", "há 2 h", "há 3 dias". */
export function tempoRelativo(t?: number | null, agora = Date.now()) {
  if (!t) return '';
  const s = Math.max(0, Math.round(agora / 1000 - t));
  if (s < 60) return 'agora';
  if (s < 3600) return 'há ' + Math.round(s / 60) + ' min';
  if (s < 86400) return 'há ' + Math.round(s / 3600) + ' h';
  const d = Math.round(s / 86400);
  return 'há ' + d + (d === 1 ? ' dia' : ' dias');
}
