import { inline, markdown } from './markdown';
import { mencoes } from './agentes';

describe('markdown do chat', () => {
  it('reconhece blocos', () => {
    const b = markdown('# Título\n\nTexto **forte** e `código`.\n\n- um\n- dois\n\n1. a\n2. b\n\n> citação\n\n```py\nx = 1\n```\n\n---');
    expect(b.map((x) => x.t)).toEqual(['h', 'p', 'ul', 'ol', 'quote', 'code', 'hr']);
    expect(b[1]).toEqual({ t: 'p', inl: [{ t: 'txt', v: 'Texto ' }, { t: 'b', v: 'forte' }, { t: 'txt', v: ' e ' }, { t: 'code', v: 'código' }, { t: 'txt', v: '.' }] });
    expect(b[5]).toEqual({ t: 'code', lang: 'py', v: 'x = 1' });
  });

  it('monta tabelas', () => {
    const [t] = markdown('| Fornecedor | Valor |\n|---|---:|\n| EMPRESA_001 | 10 |\n| EMPRESA_002 | 20 |');
    expect(t.t).toBe('table');
    if (t.t !== 'table') return;
    expect(t.cab.length).toBe(2);
    expect(t.linhas.length).toBe(2);
    expect(t.linhas[0][0]).toEqual([{ t: 'rotulo', v: 'EMPRESA_001' }]);
  });

  it('destaca referências a achados e rótulos, e trata HTML como texto', () => {
    expect(inline('Ver [FIN-abc123] e PESSOA_001.E2.')).toEqual([
      { t: 'txt', v: 'Ver ' }, { t: 'ref', v: 'FIN-abc123' }, { t: 'txt', v: ' e ' }, { t: 'rotulo', v: 'PESSOA_001.E2' }, { t: 'txt', v: '.' },
    ]);
    expect(inline('<img src=x onerror=alert(1)>')).toEqual([{ t: 'txt', v: '<img src=x onerror=alert(1)>' }]);
  });

  it('não confunde asteriscos soltos com itálico', () => {
    expect(inline('2 * 3 * 4')).toEqual([{ t: 'txt', v: '2 * 3 * 4' }]);
    expect(inline('um *destaque* aqui')[1]).toEqual({ t: 'i', v: 'destaque' });
  });

  it('identifica menções aos agentes', () => {
    expect(mencoes('@cifra e @ELO, depois @Cifra de novo, @sintese e @fulano')).toEqual(['financeiro', 'societario', 'relator']);
    expect(mencoes('sem menções')).toEqual([]);
  });
});
