/**
 * Converte uma investigação do serviço de inteligência (/api/intelligence/public)
 * no formato da tela de painel: entidades com nível, vínculos, indícios e eventos.
 *
 * Nada aqui é inventado. Os nomes, valores e datas vêm dos registros da fonte
 * oficial; os vínculos vêm do grafo montado pelo servidor; os indícios são os
 * alertas que as regras do servidor geraram. Quando a fonte não traz um campo,
 * o campo fica vazio.
 */

export type TipoEntidade = 'orgao' | 'contrato' | 'empresa' | 'pessoa' | 'registro';
export type Nivel = 0 | 1 | 2 | 3 | 4;

/** Registro normalizado devolvido pelo servidor. */
export interface RegistroCaso {
  id: string;
  tipo: string;
  registro?: string;
  orgao?: string;
  nomeOrgao?: string;
  fornecedor?: string;
  nome?: string;
  contrato?: string;
  licitacao?: string;
  descricao?: string;
  data?: string;
  valor?: string;
  fonte?: string;
  evidencia?: string;
  municipio?: string;
  uf?: string;
}

export interface ArestaCaso {
  de: string;
  para: string;
  tipo: string;
  data?: string;
  fonte?: string;
  evidencia?: string;
  registro?: string;
}

export interface AlertaCaso {
  id: string;
  tipo: string;
  categoria?: string;
  classificacao?: string;
  descricao?: string;
  diligencia?: string;
  confianca?: string;
  valor?: string | null;
  documentos?: string[];
  evidencias?: string[];
  fontes?: string[];
  entidades?: string[];
}

export interface EvidenciaCaso {
  id: string;
  origem: string;
  sha256: string;
  coletadoEm: number;
}

/** Investigação completa, como o servidor a devolve. */
export interface RelatorioCaso {
  id: string;
  objeto: string;
  versao: number;
  situacao: string;
  atualizadoEm: number;
  registros: RegistroCaso[];
  grafo: ArestaCaso[];
  alertas: AlertaCaso[];
  evidencias: EvidenciaCaso[];
}

/** Item da lista de investigações. */
export interface ResumoCaso {
  id: string;
  objeto: string;
  versao: number;
  situacao: string;
  atualizadoEm: number;
}

export interface Entidade {
  id: string;
  tipo: TipoEntidade;
  nome: string;
  nivel: Nivel;
  documento?: string;
  /** Registros da fonte que descrevem a entidade. */
  registros: RegistroCaso[];
}

export interface Conexao {
  origem: string;
  destino: string;
  relacao: string;
  /** Se a ligação envolve entidades de algum indício. */
  emIndicio: boolean;
  data?: string;
  fonte?: string;
  evidencia?: string;
}

export interface Indicio {
  id: string;
  titulo: string;
  categoria: string;
  confianca: string;
  valor: number | null;
  descricao: string;
  diligencia: string;
  fontes: string[];
  entidades: string[];
  evidencias: string[];
}

export interface Evento {
  data: string;
  tipo: string;
  titulo: string;
  detalhe?: string;
  valor: number | null;
  fonte: string;
  entidade: string;
  evidencia?: string;
}

export interface CasoMontado {
  alvo: { nome: string; detalhe: string };
  entidades: Entidade[];
  conexoes: Conexao[];
  indicios: Indicio[];
  eventos: Evento[];
  fontes: string[];
  valorTotal: number;
  evidencias: Map<string, EvidenciaCaso>;
}

/** Nome legível das fontes do servidor. */
export const NOME_FONTE: Record<string, string> = {
  pncp: 'PNCP', 'pncp-territorio': 'PNCP', siconfi: 'SICONFI', transparencia: 'Portal da Transparência',
  datajud: 'DataJud', tcu: 'TCU', 'cgu-auditorias': 'CGU', obrasgov: 'Obrasgov', transferegov: 'Transferegov',
  'receita-cnpj': 'Receita Federal', 'ibge-distritos': 'IBGE',
};

export function nomeFonte(f?: string): string {
  return f ? NOME_FONTE[f] ?? f : '—';
}

/** "POSSIVEL_FRACIONAMENTO" → "Possível fracionamento". */
export function rotuloRegra(tipo: string): string {
  const texto = tipo.toLowerCase().replace(/_/g, ' ')
    .replace(/\bpossivel\b/g, 'possível').replace(/\bconcentracao\b/g, 'concentração')
    .replace(/\bcompeticao\b/g, 'competição').replace(/\bconstituicao\b/g, 'constituição')
    .replace(/\bdivergencia\b/g, 'divergência').replace(/\bdestinacao\b/g, 'destinação')
    .replace(/\bbeneficiario\b/g, 'beneficiário').replace(/\bmedicao\b/g, 'medição')
    .replace(/\bpreco\b/g, 'preço').replace(/\breferencia\b/g, 'referência')
    .replace(/\bconciliacao\b/g, 'conciliação').replace(/\bdocumentacao\b/g, 'documentação')
    .replace(/\bvinculo\b/g, 'vínculo').replace(/\bvariacao\b/g, 'variação');
  return texto.charAt(0).toUpperCase() + texto.slice(1);
}

function numero(v?: string | null): number | null {
  if (v === undefined || v === null || v === '') return null;
  const n = Number(v);
  return Number.isFinite(n) ? n : null;
}

/** "10565000000192-2-000240/2026" → "Contrato 240/2026". */
function rotuloContrato(id: string): string {
  const m = id.match(/-(\d+)\/(\d{4})$/);
  return m ? `Contrato ${Number(m[1])}/${m[2]}` : `Contrato ${id}`;
}

export function formatarDocumento(d?: string): string | undefined {
  if (!d) return undefined;
  if (/^\d{14}$/.test(d)) return `${d.slice(0, 2)}.${d.slice(2, 5)}.${d.slice(5, 8)}/${d.slice(8, 12)}-${d.slice(12)}`;
  return d;
}

export function montarCaso(rel: RelatorioCaso): CasoMontado {
  const registros = rel.registros ?? [];
  const grafo = rel.grafo ?? [];
  const alertas = rel.alertas ?? [];

  // ─── Papel de cada identificador, a partir dos registros ───
  const orgaos = new Map<string, string | undefined>();
  const contratos = new Map<string, RegistroCaso[]>();
  const fornecedores = new Map<string, string | undefined>();
  for (const r of registros) {
    if (r.orgao) orgaos.set(r.orgao, r.nomeOrgao ?? orgaos.get(r.orgao));
    const chaveContrato = r.contrato ?? (r.tipo === 'CONTRATO' ? r.registro : undefined);
    if (chaveContrato) contratos.set(chaveContrato, [...(contratos.get(chaveContrato) ?? []), r]);
    if (r.fornecedor) fornecedores.set(r.fornecedor, r.nome ?? fornecedores.get(r.fornecedor));
  }

  const entidades = new Map<string, Omit<Entidade, 'nivel'>>();
  const garantir = (id: string) => {
    if (entidades.has(id)) return;
    if (contratos.has(id)) {
      entidades.set(id, { id, tipo: 'contrato', nome: rotuloContrato(id), registros: contratos.get(id)! });
    } else if (orgaos.has(id)) {
      entidades.set(id, { id, tipo: 'orgao', nome: orgaos.get(id) ?? formatarDocumento(id)!,
        documento: formatarDocumento(id), registros: registros.filter(r => r.orgao === id) });
    } else if (fornecedores.has(id)) {
      entidades.set(id, { id, tipo: /^\d{11}$/.test(id) ? 'pessoa' : 'empresa',
        nome: fornecedores.get(id) ?? formatarDocumento(id)!, documento: formatarDocumento(id),
        registros: registros.filter(r => r.fornecedor === id) });
    } else {
      entidades.set(id, { id, tipo: 'registro', nome: id, registros: [] });
    }
  };

  const conexoes: Omit<Conexao, 'emIndicio'>[] = [];
  const vistas = new Set<string>();
  for (const a of grafo) {
    garantir(a.de);
    garantir(a.para);
    const chave = a.de + '|' + a.para + '|' + a.tipo;
    if (vistas.has(chave)) continue;
    vistas.add(chave);
    conexoes.push({ origem: a.de, destino: a.para, relacao: a.tipo, data: a.data, fonte: a.fonte, evidencia: a.evidencia });
  }

  // Investigação sem grafo (ex.: distritos do IBGE): cada registro liga-se ao objeto.
  let raizes = [...entidades.values()].filter(e => e.tipo === 'orgao').map(e => e.id);
  if (!grafo.length && registros.length) {
    const raiz = 'objeto:' + rel.id;
    entidades.set(raiz, { id: raiz, tipo: 'registro', nome: rel.objeto, registros: [] });
    for (const r of registros) {
      entidades.set(r.id, { id: r.id, tipo: 'registro',
        nome: r.nome ?? r.descricao ?? r.registro ?? r.id, documento: r.registro, registros: [r] });
      conexoes.push({ origem: raiz, destino: r.id, relacao: r.tipo.toLowerCase(), fonte: r.fonte, evidencia: r.evidencia });
    }
    raizes = [raiz];
  }
  if (!raizes.length && entidades.size) raizes = [entidades.keys().next().value!];

  // ─── Níveis: distância a partir dos órgãos (L0), em largura ───
  const vizinhos = new Map<string, string[]>();
  for (const c of conexoes) {
    vizinhos.set(c.origem, [...(vizinhos.get(c.origem) ?? []), c.destino]);
    vizinhos.set(c.destino, [...(vizinhos.get(c.destino) ?? []), c.origem]);
  }
  const nivel = new Map<string, number>(raizes.map(r => [r, 0]));
  const fila = [...raizes];
  while (fila.length) {
    const atual = fila.shift()!;
    for (const v of vizinhos.get(atual) ?? []) {
      if (!nivel.has(v)) {
        nivel.set(v, nivel.get(atual)! + 1);
        fila.push(v);
      }
    }
  }

  // ─── Indícios ───
  const contratoDoRegistro = new Map<string, string>();
  for (const r of registros) {
    const c = r.contrato ?? (r.tipo === 'CONTRATO' ? r.registro : undefined);
    if (c) contratoDoRegistro.set(r.id, c);
  }
  const indicios: Indicio[] = alertas.map(a => {
    const ids = new Set<string>(a.entidades ?? []);
    for (const d of a.documentos ?? []) ids.add(contratoDoRegistro.get(d) ?? d);
    return {
      id: a.id, titulo: rotuloRegra(a.tipo), categoria: a.categoria ?? 'indício',
      confianca: a.confianca ?? 'não informada', valor: numero(a.valor ?? null),
      descricao: a.descricao ?? '', diligencia: a.diligencia ?? '',
      fontes: (a.fontes ?? []).map(nomeFonte), entidades: [...ids].filter(i => entidades.has(i)),
      evidencias: a.evidencias ?? [],
    };
  });
  const emIndicio = new Set(indicios.flatMap(i => i.entidades));

  // ─── Linha do tempo: um evento por registro com data ───
  const eventos: Evento[] = registros
    .filter(r => r.data)
    .map(r => {
      const contrato = r.contrato ?? (r.tipo === 'CONTRATO' ? r.registro : undefined);
      return {
        data: r.data!, tipo: r.tipo,
        titulo: contrato ? `${rotuloContrato(contrato)} · ${r.nome ?? formatarDocumento(r.fornecedor) ?? ''}`
          : (r.nome ?? r.descricao ?? r.registro ?? r.id),
        detalhe: r.descricao, valor: numero(r.valor), fonte: nomeFonte(r.fonte),
        entidade: contrato ?? r.id, evidencia: r.evidencia,
      };
    })
    .sort((a, b) => a.data.localeCompare(b.data));

  const nomeOrgao = [...orgaos.values()].find(Boolean);
  const fontes = [...new Set(registros.map(r => nomeFonte(r.fonte)))];

  return {
    alvo: { nome: nomeOrgao ?? rel.objeto, detalhe: rel.objeto },
    entidades: [...entidades.values()].map(e => ({
      ...e, nivel: Math.min(4, nivel.get(e.id) ?? 4) as Nivel,
    })),
    conexoes: conexoes.map(c => ({ ...c, emIndicio: emIndicio.has(c.origem) && emIndicio.has(c.destino) })),
    indicios,
    eventos,
    fontes,
    valorTotal: [...contratos.values()].reduce((s, rs) => s + (numero(rs[0].valor) ?? 0), 0),
    evidencias: new Map((rel.evidencias ?? []).map(e => [e.id, e])),
  };
}
