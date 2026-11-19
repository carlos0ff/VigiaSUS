import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

type Situacao = 'aplicado' | 'planejado' | 'restrito';

interface Metodo {
  nome: string;
  orgao: string;
  oQueFaz: string;
  dados: string;
  situacao: Situacao;
  noVigiaSus: string;
  fonte: { rotulo: string; url: string };
}

const SITUACAO: Record<Situacao, { rotulo: string; cor: string }> = {
  aplicado: { rotulo: 'Técnica aplicada', cor: '#60a5fa' },
  planejado: { rotulo: 'Planejado', cor: '#a78bfa' },
  restrito: { rotulo: 'Fora do alcance', cor: '#a8a29e' },
};

/**
 * Como os órgãos de investigação e controle procuram fraude e lavagem de
 * dinheiro, e o que disso o VigiaSUS consegue ou não reproduzir.
 *
 * É conteúdo de referência, com a fonte de cada afirmação — não são dados
 * importados. A distinção importante é entre o que depende de dado sigiloso
 * (quebra de sigilo, ordem judicial) e o que é técnica aplicável a dado público.
 */
@Component({
  selector: 'app-metodos',
  imports: [RouterLink],
  templateUrl: './metodos.html',
})
export class MetodosComponent {
  readonly situacao = SITUACAO;

  readonly metodos: Metodo[] = [
    {
      nome: 'Cruzamento de bases e trilhas de auditoria',
      orgao: 'CGU, TCU e tribunais de contas',
      oQueFaz: 'Compara o que um ente recebeu com o que declarou ter aplicado, e cada ente com os seus pares, para apontar o que foge do padrão.',
      dados: 'Dados públicos: declarações contábeis, repasses, cadastros.',
      situacao: 'aplicado',
      noVigiaSus: 'Regras de razão entre indicadores (repasse do SUS recebido contra despesa em saúde paga; saúde liquidada contra empenhada) e de desvio em relação aos municípios do mesmo estado, por mediana e desvio absoluto mediano.',
      fonte: { rotulo: 'CGU — uso de análise de dados no controle', url: 'https://legismap.com.br/conteudos/artigos-e-noticias/ministro-da-cgu-defende-o-uso-de-tecnologia-para-enfrentamento-da-corrupcao' },
    },
    {
      nome: 'Análise de vínculos (grafo de relacionamentos)',
      orgao: 'Polícia Federal e laboratórios da REDE-LAB',
      oQueFaz: 'Liga pessoas, empresas, contas e contratos num grafo para revelar sócios em comum, parentes e intermediários.',
      dados: 'Na investigação criminal, usa dados sigilosos. A parte societária (CNPJ e sócios) é pública.',
      situacao: 'planejado',
      noVigiaSus: 'O banco de grafos (Neo4j) já está na plataforma e a tela de exemplo mostra o formato. Falta importar o cadastro de CNPJ e sócios da Receita Federal e os contratos públicos.',
      fonte: { rotulo: 'Ministério da Justiça — 10 anos da REDE-LAB', url: 'https://www.gov.br/mj/pt-br/assuntos/sua-protecao/lavagem-de-dinheiro/special-edition-10-years-rede-lab.pdf' },
    },
    {
      nome: 'Alice — análise de licitações e editais',
      orgao: 'CGU (2014) e TCU',
      oQueFaz: 'Lê editais e atas de pregão com mineração de texto e aponta indícios de direcionamento, sobrepreço e restrição de competição antes da contratação.',
      dados: 'Dados públicos: editais, atas e diário oficial.',
      situacao: 'planejado',
      noVigiaSus: 'Depende da importação de licitações e contratos (PNCP e Compras.gov), ainda não feita. As compras de saúde entrariam com comparação ao Banco de Preços em Saúde.',
      fonte: { rotulo: 'CGU — artigo sobre a ferramenta Alice', url: 'https://repositorio.cgu.gov.br/bitstream/1/68888/3/Artigo_%20Daniela_Leandro_Ferramenta_Alice.pdf' },
    },
    {
      nome: 'Monica e Sofia',
      orgao: 'TCU',
      oQueFaz: 'A Monica acompanha as compras públicas publicadas no Diário Oficial; a Sofia apoia o auditor apontando fatos e indícios durante a redação de relatórios.',
      dados: 'Dados públicos e processos internos do tribunal.',
      situacao: 'planejado',
      noVigiaSus: 'O equivalente aqui é o monitoramento contínuo: as regras são reavaliadas a cada importação e geram sinais com a evidência usada.',
      fonte: { rotulo: 'ConJur — os robôs do TCU', url: 'https://www.conjur.com.br/2019-jun-02/tres-robos-auxiliam-trabalho-tribunal-contas-uniao/' },
    },
    {
      nome: 'Sinais de alerta e tipologias de lavagem',
      orgao: 'COAF e ENCCLA',
      oQueFaz: 'Cataloga padrões recorrentes: contratação por dispensa com sobrepreço, empresas com características de fachada, sócios interpostos, repasse a servidores por empresas contratadas, saques em espécie logo após receber dinheiro público.',
      dados: 'As tipologias são públicas. A verificação bancária delas é sigilosa.',
      situacao: 'planejado',
      noVigiaSus: 'As tipologias que só dependem de dado público (dispensa, sobrepreço, fornecedor sancionado, sócio em comum) viram regras quando contratos e CNPJ forem importados.',
      fonte: { rotulo: 'COAF — Casos & Casos, coletânea de tipologias', url: 'https://www.gov.br/coaf/pt-br/centrais-de-conteudo/publicacoes/publicacoes-do-coaf-1/casosecasos_2edicao_agosto2014.pdf' },
    },
    {
      nome: 'RIF — Relatório de Inteligência Financeira',
      orgao: 'COAF',
      oQueFaz: 'Reúne comunicações de operações suspeitas feitas por bancos e outros setores obrigados e as encaminha às autoridades.',
      dados: 'Sigilosos. Só autoridades competentes recebem.',
      situacao: 'restrito',
      noVigiaSus: 'Não há como reproduzir: a plataforma não tem, nem deve ter, acesso a movimentação financeira de pessoas e empresas.',
      fonte: { rotulo: 'COAF — Relatório Integrado de Gestão 2023', url: 'https://www.gov.br/coaf/pt-br/centrais-de-conteudo/publicacoes/publicacoes-do-coaf-1/rig-coaf-2023.pdf' },
    },
    {
      nome: 'SIMBA — investigação de movimentações bancárias',
      orgao: 'Polícia Federal, Ministério Público e polícias civis',
      oQueFaz: 'Recebe e processa em formato padronizado os extratos obtidos por quebra de sigilo bancário, em grande volume.',
      dados: 'Sigilosos. Exigem ordem judicial.',
      situacao: 'restrito',
      noVigiaSus: 'Fora do alcance por definição. O papel de uma plataforma de dados públicos é indicar onde vale pedir essa quebra, não substituí-la.',
      fonte: { rotulo: 'Apresentação da PF sobre investigação financeira', url: 'https://www.tre-mt.jus.br/institucional/eje/arquivos/tre-mt-slides-pf' },
    },
    {
      nome: 'LAB-LD — laboratórios contra lavagem de dinheiro',
      orgao: 'REDE-LAB (Ministério da Justiça), com 64 órgãos, entre eles a PF',
      oQueFaz: 'Unidades especializadas no tratamento tecnológico de grandes volumes de dados de investigações: bancários, fiscais, telefônicos e societários.',
      dados: 'Em geral sigilosos, obtidos no curso de investigações.',
      situacao: 'restrito',
      noVigiaSus: 'A metodologia — padronizar, cruzar e visualizar vínculos — é a mesma adotada aqui, aplicada somente a dados abertos.',
      fonte: { rotulo: 'Ministério da Justiça — 10 anos da REDE-LAB', url: 'https://www.gov.br/mj/pt-br/assuntos/sua-protecao/lavagem-de-dinheiro/special-edition-10-years-rede-lab.pdf' },
    },
    {
      nome: 'IPED — processador de evidências digitais',
      orgao: 'Polícia Federal (código aberto desde 2019)',
      oQueFaz: 'Indexa e analisa o conteúdo de computadores e celulares apreendidos: arquivos, mensagens, imagens.',
      dados: 'Material apreendido em busca e apreensão.',
      situacao: 'restrito',
      noVigiaSus: 'Não se aplica: é perícia em equipamentos apreendidos, etapa posterior à que esta plataforma apoia.',
      fonte: { rotulo: 'Repositório oficial do IPED', url: 'https://github.com/sepinf-inc/IPED' },
    },
  ];

  readonly grupos: { situacao: Situacao; titulo: string; texto: string }[] = [
    { situacao: 'aplicado', titulo: 'Já aplicado na plataforma', texto: 'Técnicas de auditoria que funcionam com dado público e já geram sinais no Monitoramento.' },
    { situacao: 'planejado', titulo: 'Aplicável com dado público, ainda não importado', texto: 'Dependem de fontes abertas que estão no catálogo, mas ainda sem ingestão.' },
    { situacao: 'restrito', titulo: 'Fora do alcance de uma plataforma de dados públicos', texto: 'Ferramentas que trabalham com dado sigiloso ou material apreendido. Ficam aqui para deixar claro o limite.' },
  ];

  doGrupo(s: Situacao): Metodo[] {
    return this.metodos.filter(m => m.situacao === s);
  }
}
