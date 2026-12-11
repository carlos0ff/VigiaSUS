import { Nivel } from './caso-dados';

interface Entidade { id: string; nivel: Nivel; }
interface Conexao { origem: string; destino: string; }

export interface Ponto {
  x: number;
  y: number;
}

export const RAIO_ANEL = 130;

/** Ponto de partida: o alvo (L0) no centro e cada nível num anel mais distante. */
export function posicionarEmAneis(entidades: Entidade[]): Map<string, Ponto> {
  const porNivel = new Map<Nivel, Entidade[]>();
  for (const e of entidades) porNivel.set(e.nivel, [...(porNivel.get(e.nivel) ?? []), e]);

  const posicoes = new Map<string, Ponto>();
  for (const [nivel, lista] of porNivel) {
    if (nivel === 0 && lista.length === 1) {
      posicoes.set(lista[0].id, { x: 0, y: 0 });
      continue;
    }
    const raio = Math.max(nivel, 0.5) * RAIO_ANEL;
    const giro = nivel * 0.45;
    lista.forEach((e, i) => {
      const angulo = giro + (2 * Math.PI * i) / lista.length;
      posicoes.set(e.id, { x: Math.cos(angulo) * raio, y: Math.sin(angulo) * raio });
    });
  }
  return posicoes;
}

/**
 * Layout de forças, determinístico: parte dos anéis e deixa nós ligados se
 * aproximarem e os demais se afastarem, como no grafo original. O alvo fica
 * preso no centro.
 */
export function posicionar(entidades: Entidade[], conexoes: Conexao[] = [], iteracoes = 300): Map<string, Ponto> {
  const pos = posicionarEmAneis(entidades);
  if (!conexoes.length) return arredondar(pos);

  const ids = entidades.map(e => e.id);
  const centro = entidades.find(e => e.nivel === 0)?.id;
  const ideal = 120;

  for (let it = 0; it < iteracoes; it++) {
    const passo = 0.08 * (1 - it / iteracoes) + 0.01;
    const forca = new Map<string, Ponto>(ids.map(id => [id, { x: 0, y: 0 }]));

    for (let i = 0; i < ids.length; i++) {
      for (let j = i + 1; j < ids.length; j++) {
        const a = pos.get(ids[i])!, b = pos.get(ids[j])!;
        let dx = a.x - b.x, dy = a.y - b.y;
        const d2 = Math.max(dx * dx + dy * dy, 100);
        const f = (ideal * ideal) / d2;
        const d = Math.sqrt(d2);
        dx /= d; dy /= d;
        forca.get(ids[i])!.x += dx * f * 30; forca.get(ids[i])!.y += dy * f * 30;
        forca.get(ids[j])!.x -= dx * f * 30; forca.get(ids[j])!.y -= dy * f * 30;
      }
    }
    for (const c of conexoes) {
      const a = pos.get(c.origem), b = pos.get(c.destino);
      if (!a || !b) continue;
      const dx = b.x - a.x, dy = b.y - a.y;
      const d = Math.max(Math.sqrt(dx * dx + dy * dy), 1);
      const f = (d - ideal) * 0.5;
      forca.get(c.origem)!.x += (dx / d) * f; forca.get(c.origem)!.y += (dy / d) * f;
      forca.get(c.destino)!.x -= (dx / d) * f; forca.get(c.destino)!.y -= (dy / d) * f;
    }
    for (const id of ids) {
      if (id === centro) continue;
      const p = pos.get(id)!, f = forca.get(id)!;
      f.x -= p.x * 0.02; f.y -= p.y * 0.02; // gravidade leve para o centro
      p.x += Math.max(-40, Math.min(40, f.x * passo));
      p.y += Math.max(-40, Math.min(40, f.y * passo));
    }
  }
  // A área do grafo é mais larga que alta: esticar na horizontal aproveita o
  // espaço e abre o centro, onde os rótulos se acumulam.
  const compacto = compactar(pos, TAMANHO_MAXIMO);
  for (const p of compacto.values()) p.x *= ESTICAMENTO_HORIZONTAL;
  return arredondar(separar(compacto, DISTANCIA_MINIMA, centro));
}

/** Distância mínima entre dois nós, para os rótulos não se sobreporem. */
export const DISTANCIA_MINIMA = 70;

/** Quanto o desenho é alargado depois do layout. */
export const ESTICAMENTO_HORIZONTAL = 1.5;

/**
 * Afasta pares de nós mais próximos que {@code minimo}, alguns passes, sem
 * mexer no alvo. Corrige as sobreposições que a compactação cria.
 */
function separar(pos: Map<string, Ponto>, minimo: number, fixo?: string): Map<string, Ponto> {
  const ids = [...pos.keys()];
  for (let passe = 0; passe < 60; passe++) {
    let moveu = false;
    for (let i = 0; i < ids.length; i++) {
      for (let j = i + 1; j < ids.length; j++) {
        const a = pos.get(ids[i])!, b = pos.get(ids[j])!;
        let dx = b.x - a.x, dy = b.y - a.y;
        let d = Math.hypot(dx, dy);
        if (d >= minimo) continue;
        if (d < 0.01) { dx = 1; dy = 0; d = 1; }
        const falta = (minimo - d) / 2;
        const ux = dx / d, uy = dy / d;
        if (ids[i] === fixo) { b.x += ux * falta * 2; b.y += uy * falta * 2; }
        else if (ids[j] === fixo) { a.x -= ux * falta * 2; a.y -= uy * falta * 2; }
        else { a.x -= ux * falta; a.y -= uy * falta; b.x += ux * falta; b.y += uy * falta; }
        moveu = true;
      }
    }
    if (!moveu) break;
  }
  return pos;
}

/** Maior dimensão do grafo depois do layout, em unidades do SVG. */
export const TAMANHO_MAXIMO = 560;

/**
 * Reduz o desenho, mantendo a forma, até caber em {@code limite}. Sem isso o
 * layout de forças se espalha e, ao enquadrar tudo, rótulos e nós ficam
 * pequenos demais para ler.
 */
function compactar(pos: Map<string, Ponto>, limite: number): Map<string, Ponto> {
  const c = caixaDosPontos([...pos.values()], 0);
  const fator = limite / Math.max(c.w, c.h);
  if (fator >= 1) return pos;
  for (const p of pos.values()) { p.x *= fator; p.y *= fator; }
  return pos;
}

/** Caixa que contém todos os pontos, com margem. */
export function caixaDosPontos(pontos: Ponto[], margem = 80): { x: number; y: number; w: number; h: number } {
  if (!pontos.length) return { x: -300, y: -300, w: 600, h: 600 };
  const xs = pontos.map(p => p.x), ys = pontos.map(p => p.y);
  const x = Math.min(...xs) - margem, y = Math.min(...ys) - margem;
  return { x, y, w: Math.max(...xs) + margem - x, h: Math.max(...ys) + margem - y };
}

function arredondar(pos: Map<string, Ponto>): Map<string, Ponto> {
  for (const p of pos.values()) { p.x = Math.round(p.x); p.y = Math.round(p.y); }
  return pos;
}
