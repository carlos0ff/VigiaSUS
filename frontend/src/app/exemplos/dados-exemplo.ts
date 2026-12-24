/**
 * DADOS FICTÍCIOS — usados só nas telas de /app/exemplos.
 *
 * Nenhuma pessoa, empresa, município, partido, CPF ou CNPJ daqui existe. Os
 * nomes são marcados como exemplo, os documentos são zerados e os valores
 * foram inventados para mostrar como as telas de investigação vão funcionar
 * quando as fontes reais do SUS (CNES, SIH, SIA, FNS, SIOPS, Banco de Preços em
 * Saúde) e de controle (Compras.gov, Receita, CEIS) forem integradas.
 *
 * Este arquivo não pode ser importado fora de src/app/exemplos: as demais
 * telas mostram apenas o que vem do backend.
 */

export type TipoEntidade =
  | 'unidade' | 'pessoa' | 'empresa' | 'orgao' | 'contrato' | 'financeiro' | 'processo' | 'patrimonio';

/** Nível de distância a partir do alvo da investigação (L0 = o próprio alvo). */
export type Nivel = 0 | 1 | 2 | 3 | 4;

export interface Entidade {
  id: string;
  tipo: TipoEntidade;
  nome: string;
  nivel: Nivel;
  documento?: string;
  complemento?: string;
}

/** Como o vínculo aparece no grafo: fluxo comum, contrato suspeito ou desvio. */
export type Natureza = 'legitimo' | 'suspeito' | 'desvio';

export interface Conexao {
  origem: string;
  destino: string;
  relacao: string;
  natureza?: Natureza;
}

export type Severidade = 'critico' | 'alto' | 'medio';

export interface Insight {
  id: string;
  severidade: Severidade;
  titulo: string;
  /** Valor envolvido, em reais. */
  valor: number;
  /** Texto do valor quando ele não é um total simples (ex.: "por ano"). */
  sufixoValor?: string;
  /** Grau de coincidência entre as fontes, de 0 a 100. */
  confianca: number;
  descricao: string;
  padrao: string[];
  fontes: string[];
  entidades: string[];
}

export type CategoriaEvento =
  | 'juridico' | 'empresa' | 'pessoa' | 'financeiro'
  | 'regulatorio' | 'saude' | 'contrato';

export interface Evento {
  data: string; // AAAA-MM
  categoria: CategoriaEvento;
  titulo: string;
  fonte: string;
  entidade?: string;
}

export const ALVO_EXEMPLO = {
  id: 'h0',
  cargo: '',
  nome: 'Hospital Regional Exemplo',
  detalhe: 'CNES 0000000 · Vila Exemplo/XX · gestão municipal',
};

export const ENTIDADES_EXEMPLO: Entidade[] = [
  { id: 'h0', tipo: 'unidade', nivel: 0, nome: 'Hospital Regional Exemplo',
    documento: 'CNES 0000000', complemento: 'Hospital geral · 120 leitos SUS · gestão municipal' },

  { id: 'o1', tipo: 'orgao', nivel: 1, nome: 'Secretaria Municipal de Saúde Exemplo', complemento: 'gestora' },
  { id: 'o2', tipo: 'orgao', nivel: 1, nome: 'Fundo Municipal de Saúde Exemplo', documento: 'CNPJ 00.000.000/0001-10' },
  { id: 'e1', tipo: 'empresa', nivel: 1, nome: 'Instituto Alfa de Gestão Exemplo (OS)',
    documento: 'CNPJ 00.000.000/0001-01', complemento: 'organização social que administra o hospital' },
  { id: 'f1', tipo: 'financeiro', nivel: 1, nome: 'Produção SUS R$ 38 mi/ano (AIH + ambulatorial)' },
  { id: 'u1', tipo: 'unidade', nivel: 1, nome: 'UPA 24h Exemplo', documento: 'CNES 0000001' },
  { id: 'p1', tipo: 'pessoa', nivel: 1, nome: 'Diretor do hospital (exemplo)', documento: 'CPF ***.000.000-**' },

  { id: 'o3', tipo: 'orgao', nivel: 2, nome: 'Fundo Nacional de Saúde', complemento: 'repasse fundo a fundo' },
  { id: 'c1', tipo: 'contrato', nivel: 2, nome: 'Contrato de gestão R$ 52 mi' },
  { id: 'e2', tipo: 'empresa', nivel: 2, nome: 'Beta Distribuidora de Medicamentos Exemplo',
    documento: 'CNPJ 00.000.000/0001-02' },
  { id: 'e3', tipo: 'empresa', nivel: 2, nome: 'Gama Serviços Médicos Exemplo Ltda',
    documento: 'CNPJ 00.000.000/0001-03' },
  { id: 'p2', tipo: 'pessoa', nivel: 2, nome: 'Sócio da Gama (cônjuge do diretor)', documento: 'CPF ***.000.000-**' },
  { id: 'f2', tipo: 'financeiro', nivel: 2, nome: 'Bloco de Manutenção R$ 21 mi' },
  { id: 'c2', tipo: 'contrato', nivel: 2, nome: 'Pregão de medicamentos R$ 6,4 mi' },

  { id: 'x1', tipo: 'pessoa', nivel: 3, nome: '9 médicos com mais de 80 h semanais no CNES' },
  { id: 'f3', tipo: 'financeiro', nivel: 3, nome: '1.240 AIH acima da capacidade de leitos' },
  { id: 'e4', tipo: 'empresa', nivel: 3, nome: 'Delta Ambulâncias Exemplo', documento: 'CNPJ 00.000.000/0001-04' },
  { id: 'j1', tipo: 'processo', nivel: 3, nome: 'Sanção vigente no cadastro de impedidas' },
  { id: 'c3', tipo: 'contrato', nivel: 3, nome: 'Locação de ambulâncias R$ 3,1 mi' },
  { id: 'f4', tipo: 'financeiro', nivel: 3, nome: 'Preço da insulina 3,2× a referência' },

  { id: 'u2', tipo: 'unidade', nivel: 4, nome: 'UBS Jardim Exemplo (sem equipe ativa)', documento: 'CNES 0000002' },
  { id: 'j2', tipo: 'processo', nivel: 4, nome: '2 auditorias do tribunal de contas' },
  { id: 'x2', tipo: 'patrimonio', nivel: 4, nome: '5 ambulâncias sem registro de atendimento' },
];

export const CONEXOES_EXEMPLO: Conexao[] = [
  { origem: 'o1', destino: 'h0', relacao: 'gere' },
  { origem: 'o2', destino: 'h0', relacao: 'paga' },
  { origem: 'e1', destino: 'h0', relacao: 'administra' },
  { origem: 'h0', destino: 'f1', relacao: 'fatura' },
  { origem: 'h0', destino: 'u1', relacao: 'referência' },
  { origem: 'p1', destino: 'h0', relacao: 'dirige' },

  { origem: 'o3', destino: 'o2', relacao: 'repassa' },
  { origem: 'o3', destino: 'f2', relacao: 'bloco' },
  { origem: 'f2', destino: 'o2', relacao: 'recebido' },
  { origem: 'o1', destino: 'c1', relacao: 'firmou' },
  { origem: 'c1', destino: 'e1', relacao: 'sem chamamento', natureza: 'suspeito' },
  { origem: 'e1', destino: 'e3', relacao: 'subcontrata', natureza: 'suspeito' },
  { origem: 'p2', destino: 'e3', relacao: 'sócio' },
  { origem: 'p1', destino: 'p2', relacao: 'cônjuge', natureza: 'suspeito' },
  { origem: 'o1', destino: 'c2', relacao: 'licitou' },
  { origem: 'c2', destino: 'e2', relacao: 'venceu' },

  { origem: 'e3', destino: 'x1', relacao: 'escala' },
  { origem: 'f1', destino: 'f3', relacao: 'inclui', natureza: 'suspeito' },
  { origem: 'e2', destino: 'f4', relacao: 'cobrou', natureza: 'desvio' },
  { origem: 'o1', destino: 'c3', relacao: 'contratou' },
  { origem: 'c3', destino: 'e4', relacao: 'executado por', natureza: 'suspeito' },
  { origem: 'e4', destino: 'j1', relacao: 'sancionada' },
  { origem: 'e3', destino: 'u1', relacao: 'plantões' },

  { origem: 'o2', destino: 'u2', relacao: 'custeia', natureza: 'desvio' },
  { origem: 'o1', destino: 'j2', relacao: 'auditada' },
  { origem: 'e4', destino: 'x2', relacao: 'frota', natureza: 'desvio' },
];

export const INSIGHTS_EXEMPLO: Insight[] = [
  {
    id: 'i1', severidade: 'critico', titulo: 'Produção SUS acima da capacidade instalada',
    valor: 4_900_000, confianca: 95,
    descricao: 'O hospital apresentou 1.240 internações (AIH) a mais do que os 120 leitos SUS cadastrados permitiriam '
      + 'no período, considerando a média de permanência informada.',
    padrao: ['AIH faturada', 'Leitos no CNES', 'Taxa de ocupação acima de 100%'],
    fontes: ['SIH/SUS', 'CNES'],
    entidades: ['h0', 'f1', 'f3'],
  },
  {
    id: 'i2', severidade: 'critico', titulo: 'Médicos com carga horária impossível',
    valor: 1_700_000, sufixoValor: '/ano', confianca: 93,
    descricao: '9 médicos da escala terceirizada somam mais de 80 horas semanais em unidades diferentes do CNES, '
      + 'incluindo plantões simultâneos no hospital e na UPA.',
    padrao: ['Vínculos no CNES', 'Carga horária', 'Plantões sobrepostos'],
    fontes: ['CNES', 'SIA/SUS'],
    entidades: ['e3', 'x1', 'h0', 'u1'],
  },
  {
    id: 'i3', severidade: 'critico', titulo: 'Medicamento comprado acima do preço de referência',
    valor: 2_300_000, confianca: 92,
    descricao: 'O pregão pagou pela insulina 3,2 vezes a mediana do Banco de Preços em Saúde para a mesma '
      + 'apresentação e período.',
    padrao: ['Pregão', 'Preço unitário', 'Banco de Preços em Saúde'],
    fontes: ['Compras.gov', 'BPS'],
    entidades: ['c2', 'e2', 'f4'],
  },
  {
    id: 'i4', severidade: 'critico', titulo: 'Ambulâncias pagas sem atendimento registrado',
    valor: 3_100_000, confianca: 90,
    descricao: 'O contrato de locação paga 5 ambulâncias que não aparecem em nenhum atendimento do SAMU '
      + 'nem da produção ambulatorial.',
    padrao: ['Contrato de locação', 'Frota', 'Sem produção SIA/SAMU'],
    fontes: ['Compras.gov', 'SIA/SUS'],
    entidades: ['c3', 'e4', 'x2'],
  },
  {
    id: 'i5', severidade: 'alto', titulo: 'Subcontratada de sócio parente do diretor',
    valor: 8_400_000, confianca: 87,
    descricao: 'A OS subcontratou a Gama Serviços Médicos, cujo sócio tem o mesmo nome e os dígitos visíveis '
      + 'do CPF do cônjuge declarado do diretor do hospital.',
    padrao: ['OS', 'Subcontratação', 'Sócio parente'],
    fontes: ['Receita Federal', 'Transparência municipal'],
    entidades: ['e1', 'e3', 'p2', 'p1', 'h0'],
  },
  {
    id: 'i6', severidade: 'alto', titulo: 'Fornecedora sancionada contratada',
    valor: 3_100_000, confianca: 85,
    descricao: 'A Delta Ambulâncias assinou o contrato quando já constava no cadastro de empresas impedidas de contratar.',
    padrao: ['Sanção vigente', 'Data do contrato'],
    fontes: ['CEIS', 'Compras.gov'],
    entidades: ['e4', 'j1', 'c3'],
  },
  {
    id: 'i7', severidade: 'alto', titulo: 'Contrato de gestão sem chamamento público',
    valor: 52_000_000, confianca: 82,
    descricao: 'O contrato com a organização social foi firmado sem registro de chamamento público no período.',
    padrao: ['Contrato de gestão', 'OS', 'Sem chamamento'],
    fontes: ['Compras.gov', 'Diário oficial'],
    entidades: ['o1', 'c1', 'e1'],
  },
  {
    id: 'i8', severidade: 'medio', titulo: 'Unidade custeada sem equipe ativa',
    valor: 640_000, confianca: 74,
    descricao: 'A UBS Jardim Exemplo segue recebendo custeio, mas não tem profissionais ativos no CNES há 8 competências.',
    padrao: ['Custeio', 'CNES sem equipe'],
    fontes: ['FNS', 'CNES'],
    entidades: ['o2', 'u2'],
  },
  {
    id: 'i9', severidade: 'medio', titulo: 'Repasse federal sem execução correspondente',
    valor: 21_000_000, confianca: 66,
    descricao: 'O Bloco de Manutenção recebido do FNS é maior do que a despesa liquidada em saúde declarada no SIOPS para o mesmo ano.',
    padrao: ['Repasse FNS', 'Despesa SIOPS'],
    fontes: ['FNS', 'SIOPS'],
    entidades: ['o3', 'f2', 'o2'],
  },
];

export const EVENTOS_EXEMPLO: Evento[] = [
  { data: '2019-04', categoria: 'empresa', titulo: 'Instituto Alfa de Gestão Exemplo qualificado como OS', fonte: 'Diário oficial', entidade: 'e1' },
  { data: '2020-02', categoria: 'contrato', titulo: 'Contrato de gestão de R$ 52 mi assinado sem chamamento', fonte: 'Compras.gov', entidade: 'c1' },
  { data: '2020-06', categoria: 'empresa', titulo: 'Gama Serviços Médicos Exemplo aberta', fonte: 'Receita Federal', entidade: 'e3' },
  { data: '2020-08', categoria: 'contrato', titulo: 'OS subcontrata a Gama para escalas médicas', fonte: 'Transparência municipal', entidade: 'e3' },
  { data: '2021-03', categoria: 'regulatorio', titulo: 'Delta Ambulâncias Exemplo incluída no cadastro de impedidas', fonte: 'CEIS', entidade: 'j1' },
  { data: '2021-07', categoria: 'contrato', titulo: 'Locação de 5 ambulâncias contratada com a Delta', fonte: 'Compras.gov', entidade: 'c3' },
  { data: '2022-01', categoria: 'saude', titulo: '9 médicos passam a somar mais de 80 h semanais no CNES', fonte: 'CNES', entidade: 'x1' },
  { data: '2022-05', categoria: 'financeiro', titulo: 'Pregão de insulina a 3,2× o preço de referência', fonte: 'BPS', entidade: 'f4' },
  { data: '2022-10', categoria: 'saude', titulo: 'UBS Jardim Exemplo fica sem equipe ativa', fonte: 'CNES', entidade: 'u2' },
  { data: '2023-03', categoria: 'saude', titulo: 'Internações faturadas superam a capacidade de leitos', fonte: 'SIH/SUS', entidade: 'f3' },
  { data: '2023-12', categoria: 'financeiro', titulo: 'Repasse do Bloco de Manutenção de R$ 21 mi', fonte: 'FNS', entidade: 'f2' },
  { data: '2024-04', categoria: 'juridico', titulo: 'Tribunal de contas abre duas auditorias na Secretaria', fonte: 'TCE', entidade: 'j2' },
];
