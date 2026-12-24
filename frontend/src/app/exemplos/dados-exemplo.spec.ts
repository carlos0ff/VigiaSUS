import { describe, expect, it } from 'vitest';
import {
  CONEXOES_EXEMPLO, ENTIDADES_EXEMPLO, EVENTOS_EXEMPLO, INSIGHTS_EXEMPLO,
} from './dados-exemplo';
import { DISTANCIA_MINIMA, TAMANHO_MAXIMO, caixaDosPontos, posicionar } from './investigacao/layout-grafo';

describe('dados de exemplo', () => {
  const ids = new Set(ENTIDADES_EXEMPLO.map(e => e.id));

  it('não repete ids', () => {
    expect(ids.size).toBe(ENTIDADES_EXEMPLO.length);
  });

  it('só liga entidades que existem', () => {
    for (const c of CONEXOES_EXEMPLO) {
      expect(ids.has(c.origem), c.origem).toBe(true);
      expect(ids.has(c.destino), c.destino).toBe(true);
    }
    for (const i of INSIGHTS_EXEMPLO) for (const e of i.entidades) expect(ids.has(e), `${i.id}:${e}`).toBe(true);
    for (const ev of EVENTOS_EXEMPLO) if (ev.entidade) expect(ids.has(ev.entidade), ev.entidade).toBe(true);
  });

  it('usa só documentos zerados ou mascarados', () => {
    for (const e of ENTIDADES_EXEMPLO) {
      if (!e.documento) continue;
      const digitos = e.documento.replace(/\D/g, '');
      expect(/^[01]*\d{0,2}$/.test(digitos), e.documento).toBe(true);
    }
  });

  it('posiciona todas as entidades, com o alvo no centro', () => {
    const p = posicionar(ENTIDADES_EXEMPLO);
    expect(p.size).toBe(ENTIDADES_EXEMPLO.length);
    expect(p.get(ENTIDADES_EXEMPLO[0].id)).toEqual({ x: 0, y: 0 });
  });
  it('mantém o grafo compacto para os rótulos ficarem legíveis', () => {
    const c = caixaDosPontos([...posicionar(ENTIDADES_EXEMPLO, CONEXOES_EXEMPLO).values()], 0);
    expect(Math.max(c.w, c.h)).toBeLessThanOrEqual(TAMANHO_MAXIMO * 1.5 + 160);
  });
  it('não deixa nós sobrepostos', () => {
    const p = [...posicionar(ENTIDADES_EXEMPLO, CONEXOES_EXEMPLO).values()];
    for (let i = 0; i < p.length; i++) {
      for (let j = i + 1; j < p.length; j++) {
        expect(Math.hypot(p[i].x - p[j].x, p[i].y - p[j].y)).toBeGreaterThan(DISTANCIA_MINIMA - 3);
      }
    }
  });
});
