/**
 * Markdown das respostas dos agentes convertido em uma árvore simples, que o
 * template do Angular desenha elemento por elemento (texto sempre por
 * interpolação, nunca innerHTML). Links e HTML do modelo viram texto comum.
 *
 * Suporta: parágrafos, títulos (#, ##, ###), listas (-, *, 1.), citações (>),
 * blocos de código (```), tabelas com barras, linha horizontal, **negrito**,
 * *itálico*, `código`, referências a achados [FIN-abc123] e rótulos PESSOA_001.
 */
export type Inline =
  | { t: 'txt'; v: string }
  | { t: 'b'; v: string }
  | { t: 'i'; v: string }
  | { t: 'code'; v: string }
  | { t: 'ref'; v: string }
  | { t: 'rotulo'; v: string };

export type Bloco =
  | { t: 'p'; inl: Inline[] }
  | { t: 'h'; n: number; inl: Inline[] }
  | { t: 'ul' | 'ol'; itens: Inline[][] }
  | { t: 'quote'; linhas: Inline[][] }
  | { t: 'code'; lang: string; v: string }
  | { t: 'table'; cab: Inline[][]; linhas: Inline[][][] }
  | { t: 'hr' };

const INLINE = /(\*\*[^*\n]+\*\*)|(`[^`\n]+`)|(\[([A-Z]{3}-[a-f0-9]{6,24})\])|\b((?:PESSOA|EMPRESA|ENDERECO)_\d{3}(?:\.E\d+)?)\b|((?<![\w*])\*[^*\s][^*\n]*\*(?![\w*]))|((?<!\w)_[^_\s][^_\n]*_(?!\w))/g;

export function inline(texto: string): Inline[] {
  const saida: Inline[] = [];
  let fim = 0;
  for (const m of texto.matchAll(INLINE)) {
    if (m.index! > fim) saida.push({ t: 'txt', v: texto.slice(fim, m.index) });
    if (m[1]) saida.push({ t: 'b', v: m[1].slice(2, -2) });
    else if (m[2]) saida.push({ t: 'code', v: m[2].slice(1, -1) });
    else if (m[3]) saida.push({ t: 'ref', v: m[4] });
    else if (m[5]) saida.push({ t: 'rotulo', v: m[5] });
    else if (m[6]) saida.push({ t: 'i', v: m[6].slice(1, -1) });
    else if (m[7]) saida.push({ t: 'i', v: m[7].slice(1, -1) });
    fim = m.index! + m[0].length;
  }
  if (fim < texto.length) saida.push({ t: 'txt', v: texto.slice(fim) });
  return saida;
}

function celulas(linha: string) {
  return linha.trim().replace(/^\||\|$/g, '').split('|').map((c) => inline(c.trim()));
}

export function markdown(texto: string): Bloco[] {
  const linhas = texto.replace(/\r\n?/g, '\n').split('\n');
  const blocos: Bloco[] = [];
  let paragrafo: string[] = [];
  const fecharParagrafo = () => {
    if (paragrafo.length) blocos.push({ t: 'p', inl: inline(paragrafo.join(' ')) });
    paragrafo = [];
  };
  for (let i = 0; i < linhas.length; i++) {
    const l = linhas[i];
    const s = l.trim();
    if (!s) { fecharParagrafo(); continue; }
    const cerca = /^```\s*([\w-]*)/.exec(s);
    if (cerca) {
      fecharParagrafo();
      const corpo: string[] = [];
      i++;
      while (i < linhas.length && !linhas[i].trim().startsWith('```')) corpo.push(linhas[i++]);
      blocos.push({ t: 'code', lang: cerca[1], v: corpo.join('\n') });
      continue;
    }
    const titulo = /^(#{1,6})\s+(.*)$/.exec(s);
    if (titulo) {
      fecharParagrafo();
      blocos.push({ t: 'h', n: Math.min(3, titulo[1].length), inl: inline(titulo[2].replace(/#+$/, '').trim()) });
      continue;
    }
    if (/^(-{3,}|\*{3,}|_{3,})$/.test(s)) { fecharParagrafo(); blocos.push({ t: 'hr' }); continue; }
    if (s.startsWith('|') && i + 1 < linhas.length && /^\|?\s*:?-{2,}/.test(linhas[i + 1].trim())) {
      fecharParagrafo();
      const cab = celulas(s);
      const corpo: Inline[][][] = [];
      i += 2;
      while (i < linhas.length && linhas[i].trim().startsWith('|')) corpo.push(celulas(linhas[i++]));
      i--;
      blocos.push({ t: 'table', cab, linhas: corpo });
      continue;
    }
    if (s.startsWith('>')) {
      fecharParagrafo();
      const q: Inline[][] = [];
      while (i < linhas.length && linhas[i].trim().startsWith('>')) q.push(inline(linhas[i++].trim().replace(/^>\s?/, '')));
      i--;
      blocos.push({ t: 'quote', linhas: q });
      continue;
    }
    const lista = /^([-*+]|\d+[.)])\s+(.*)$/.exec(s);
    if (lista) {
      fecharParagrafo();
      const ordenada = /\d/.test(lista[1]);
      const itens: Inline[][] = [];
      while (i < linhas.length) {
        const m = /^\s*([-*+]|\d+[.)])\s+(.*)$/.exec(linhas[i]);
        if (m && /\d/.test(m[1]) === ordenada) itens.push(inline(m[2]));
        else if (linhas[i].trim() && /^\s{2,}/.test(linhas[i]) && itens.length) itens[itens.length - 1].push({ t: 'txt', v: ' ' + linhas[i].trim() });
        else break;
        i++;
      }
      i--;
      blocos.push({ t: ordenada ? 'ol' : 'ul', itens });
      continue;
    }
    paragrafo.push(s);
  }
  fecharParagrafo();
  return blocos;
}

/** Texto puro, sem marcação (cópia, busca e exportação). */
export function textoPuro(texto: string) {
  return texto.replace(/\*\*([^*]+)\*\*/g, '$1').replace(/`([^`]+)`/g, '$1').replace(/^#{1,6}\s+/gm, '');
}
