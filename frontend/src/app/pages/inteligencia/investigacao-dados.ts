export interface Registro {
  id: string;
  registro: string;
  tipo: string;
  fonte: string;
  evidencia: string;
  contrato?: string;
  fornecedor?: string;
  nome?: string;
  nomeOrgao?: string;
  orgao?: string;
  descricao?: string;
  data?: string;
  valor?: string;
  municipio?: string;
  uf?: string;
  raiz?: string;
  modalidade?: string;
  situacao?: string;
  dataAbertura?: string;
  inicioVigencia?: string;
  fimVigencia?: string;
  licitacao?: string;
}
export interface Evidencia {
  id: string;
  origem: string;
  sha256: string;
  coletadoEm: number;
}
interface Vinculo {
  de: string;
  para: string;
  tipo: string;
  registro: string;
  evidencia: string;
}
export interface Alerta {
  id: string;
  descricao: string;
  confianca: string;
  diligencia: string;
  documentos: string[];
  valor: string | null;
  tipo: string;
  categoria: string;
  fontes: string[];
  severidade?: string;
}
export interface Relatorio {
  id: string;
  objeto: string;
  versao: number;
  atualizadoEm: number;
  registros: Registro[];
  evidencias: Evidencia[];
  grafo: Vinculo[];
  alertas: Alerta[];
  sincronizacoes: { fonte: string; quantidade: number; total?: number; consultaEfetiva: Record<string, string> }[];
}
export interface No {
  id: string;
  nome: string;
  tipo: string;
  registros: Registro[];
  x: number;
  y: number;
  cor: string;
  nivel: number;
}
export function nomeContrato(id: string) {
  const item = /-2-0*(\d+)\/(\d{4})$/.exec(id);
  return 'Contrato ' + (item ? item[1] + '/' + item[2] : id);
}
export function dataPublica(data?: string) {
  const partes = /^(\d{4})-(\d{2})-(\d{2})/.exec(data || '');
  return partes ? partes[3] + '/' + partes[2] + '/' + partes[1] : data || 'Sem data';
}
export function fontesDoCaso(r: Relatorio) {
  return [
    ...new Set(
      [...r.sincronizacoes.map((s) => s.fonte), ...r.registros.map((s) => s.fonte)].filter(Boolean),
    ),
  ];
}
export function desenhar(registros: Registro[], vinculos: Vinculo[], posicionar = true) {
  const nos = new Map<string, No>();
  const porId = new Map(registros.map((r) => [r.id, r]));
  const comVinculo = new Set<string>();
  const vizinhos = new Map<string, Set<string>>();
  function adicionar(id: string, r: Registro, isolado = false) {
    let no = nos.get(id);
    if (!no) {
      let tipo = 'Entidade',
        nome = id,
        cor = '#60a5fa';
      if (isolado) {
        tipo = r.tipo;
        nome = r.descricao || r.registro;
      } else if (id === r.orgao) {
        tipo = 'Órgão';
        nome = r.nomeOrgao || id;
        cor = '#f59e0b';
      } else if (id === r.contrato) {
        tipo = 'Contrato';
        nome = nomeContrato(id);
        cor = '#34d399';
      } else if (id === r.fornecedor) {
        tipo = 'Fornecedor';
        nome = r.nome || id;
        cor = '#60a5fa';
      }
      no = { id, nome, tipo, cor, registros: [], x: 0, y: 0, nivel: -1 };
      nos.set(id, no);
      vizinhos.set(id, new Set());
    }
    if (!no.registros.some((item) => item.id === r.id)) no.registros.push(r);
    return no;
  }
  const arestas = [];
  for (const v of vinculos) {
    const r = porId.get(v.registro);
    if (!r) continue;
    const a = adicionar(v.de, r),
      b = adicionar(v.para, r);
    vizinhos.get(a.id)!.add(b.id);
    vizinhos.get(b.id)!.add(a.id);
    arestas.push({ a, b, tipo: v.tipo, registro: v.registro });
    comVinculo.add(r.id);
  }
  for (const r of registros) if (!comVinculo.has(r.id)) adicionar('reg-' + r.id, r, true);
  const todos = [...nos.values()];
  const foco = todos.find((n) => n.tipo === 'Órgão') || todos[0];
  if (foco) {
    for (const raiz of [foco, ...todos]) {
      if (raiz.nivel >= 0) continue;
      raiz.nivel = 0;
      const fila = [raiz];
      for (const n of fila) {
        for (const id of vizinhos.get(n.id)!) {
          const vizinho = nos.get(id)!;
          if (vizinho.nivel !== -1) continue;
          vizinho.nivel = Math.min(4, n.nivel + 1);
          fila.push(vizinho);
        }
      }
    }
    if (!posicionar) return { nos: todos, arestas, foco };
    // Ordene ramos pelo fornecedor: contratos compartilhados permanecem próximos.
    // Faixas reservadas evitam cruzamentos do layout radial e colisões de rótulos.
    const contratos = todos.filter(n => n.tipo === 'Contrato');
    const fornecedores = todos.filter(n => n.tipo === 'Fornecedor');
    const fornecedorDe = (n: No) => fornecedores.find(f => vizinhos.get(n.id)?.has(f.id));
    contratos.sort((a, b) => (fornecedorDe(a)?.nome || '').localeCompare(fornecedorDe(b)?.nome || '') || a.nome.localeCompare(b.nome));
    const passo = 100;
    foco.x = -60;
    foco.y = 35;
    const grupos = [...new Set(contratos.map(n => fornecedorDe(n)?.id || n.id))];
    const anguloDe = (n: No) => -1.48 + grupos.indexOf(fornecedorDe(n)?.id || n.id) * Math.PI * 2 / Math.max(1, grupos.length);
    contratos.forEach((n, i) => {
      const grupo = contratos.filter(c => (fornecedorDe(c)?.id || c.id) === (fornecedorDe(n)?.id || n.id));
      const angulo = anguloDe(n) + (grupo.indexOf(n) - (grupo.length - 1) / 2) * .30;
      const raio = 125 + ((i * 53) % 120);
      n.x = foco.x + Math.cos(angulo) * raio * 1.18;
      n.y = foco.y + Math.sin(angulo) * raio;
    });
    let livre = 400;
    fornecedores.forEach((n, i) => {
      const ligados = contratos.filter(c => vizinhos.get(n.id)?.has(c.id));
      const angulo = (ligados.length ? anguloDe(ligados[0]) : i * 2.4) + Math.sin(i * 2.3) * .14;
      const raio = 380 + ((i * 71) % 100);
      n.x = foco.x + Math.cos(angulo) * raio * 1.2;
      n.y = foco.y + Math.sin(angulo) * raio;
    });    const restantes = todos.filter(n => n !== foco && n.tipo !== 'Contrato' && n.tipo !== 'Fornecedor');
    restantes.forEach((n, i) => {
      n.x = n.tipo === 'Órgão' ? -410 : 650;
      n.y = livre + i * passo;
    });
  }
  return { nos: todos, arestas, foco };
}






