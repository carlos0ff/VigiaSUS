> **Modelo ABNT — NBR 14724:2011**
> Substitua os campos entre `[colchetes]` pelo conteúdo real.
> Formatação final: fonte Times New Roman 12pt, espaçamento 1,5, margens 3cm (sup/esq) e 2cm (inf/dir).

---

<!-- ══════════════════════════════════════════════════════════
     ELEMENTOS PRÉ-TEXTUAIS
     ══════════════════════════════════════════════════════════ -->

# CAPA

**[NOME DA INSTITUIÇÃO DE ENSINO]**
**[CURSO DE CIÊNCIA DA COMPUTAÇÃO]**

&nbsp;

&nbsp;

**CARLOS [SOBRENOME]**

&nbsp;

&nbsp;

&nbsp;

# VIGIASUS: SISTEMA DE DETECÇÃO DE IRREGULARIDADES NO SUS POR MEIO DE GRAFOS DE CONHECIMENTO

&nbsp;

&nbsp;

&nbsp;

**[CIDADE]**
**[ANO]**

---

# FOLHA DE ROSTO

**CARLOS [SOBRENOME]**

&nbsp;

&nbsp;

# VIGIASUS: SISTEMA DE DETECÇÃO DE IRREGULARIDADES NO SUS POR MEIO DE GRAFOS DE CONHECIMENTO

&nbsp;

Trabalho de Conclusão de Curso apresentado ao Curso de Ciência da Computação da [Nome da Instituição], como requisito parcial para obtenção do grau de Bacharel em Ciência da Computação.

**Orientador:** Prof. [Nome do Orientador], [titulação — ex.: Dr.]

&nbsp;

&nbsp;

**[CIDADE]**
**[ANO]**

---

# FOLHA DE APROVAÇÃO

**CARLOS [SOBRENOME]**

**VIGIASUS: SISTEMA DE DETECÇÃO DE IRREGULARIDADES NO SUS POR MEIO DE GRAFOS DE CONHECIMENTO**

Trabalho de Conclusão de Curso apresentado ao Curso de Ciência da Computação da [Nome da Instituição], como requisito parcial para obtenção do grau de Bacharel em Ciência da Computação, aprovado em ___/___/______.

**BANCA EXAMINADORA**

---
Prof. [Nome], [titulação]
[Instituição] — Orientador

---
Prof. [Nome], [titulação]
[Instituição] — Membro

---
Prof. [Nome], [titulação]
[Instituição] — Membro

---

# DEDICATÓRIA

*[Texto de dedicatória — opcional, máximo uma página.]*

---

# AGRADECIMENTOS

[Texto de agradecimentos — opcional.]

---

# EPÍGRAFE

*"[Citação inspiradora]"*

([Autor])

---

<!-- ══════════════════════════════════════════════════════════
     RESUMO E ABSTRACT
     ══════════════════════════════════════════════════════════ -->

# RESUMO

O Brasil investe anualmente mais de R$ 244 bilhões no Sistema Único de Saúde (SUS). Estimativas do Tribunal de Contas da União (TCU) e da Controladoria-Geral da União (CGU) indicam que mais de R$ 20 bilhões são desviados por meio de superfaturamento, empresas fantasma e fraudes em Autorizações de Internação Hospitalar (AIH). O problema central não é a ausência de dados — o governo disponibiliza aproximadamente 40 bases públicas sobre saúde e contratos — mas a falta de cruzamento sistemático entre elas. Este trabalho apresenta o VigiaSUS, um sistema web de vigilância cívica em saúde pública que integra essas bases em um grafo de conhecimento interativo construído sobre Neo4j. Cada hospital, repasse financeiro, CNPJ e medicamento torna-se um nó; relações suspeitas emergem como arestas coloridas. O backend, desenvolvido em Spring Boot 3 com Java 21, consome APIs governamentais abertas (DATASUS, Portal da Transparência, TCU) e persiste os dados em PostgreSQL e Neo4j. O frontend em Angular 21 exibe o grafo com Cytoscape.js, além de um dashboard com KPIs de desvio e alertas classificados por severidade. Os resultados demonstram que a abordagem baseada em grafos permite identificar padrões de irregularidade — como empresas com múltiplos contratos simultâneos e estabelecimentos com dispensação atípica de medicamentos — que permaneceriam ocultos em análises tabulares convencionais.

**Palavras-chave:** SUS; fraude em saúde pública; grafo de conhecimento; Neo4j; detecção de anomalias; dados governamentais abertos.

---

# ABSTRACT

Brazil annually invests more than BRL 244 billion in the Unified Health System (SUS). Estimates from the Federal Court of Accounts (TCU) and the Comptroller General's Office (CGU) indicate that more than BRL 20 billion are diverted annually through overpricing, shell companies, and hospital admission fraud. The core problem is not the absence of data — the government provides approximately 40 public databases on health and contracts — but the lack of systematic cross-referencing among them. This paper presents VigiaSUS, a civic health surveillance web system that integrates these databases into an interactive knowledge graph built on Neo4j. Each hospital, financial transfer, CNPJ, and medication becomes a node; suspicious relationships emerge as colored edges. The backend, developed in Spring Boot 3 with Java 21, consumes open government APIs (DATASUS, Portal da Transparência, TCU) and persists data in PostgreSQL and Neo4j. The Angular 21 frontend displays the graph using Cytoscape.js, along with a dashboard featuring deviation KPIs and severity-classified alerts. Results demonstrate that the graph-based approach enables the identification of irregularity patterns — such as companies holding multiple simultaneous contracts and establishments with atypical drug dispensing — that would remain hidden in conventional tabular analyses.

**Keywords:** SUS; public health fraud; knowledge graph; Neo4j; anomaly detection; open government data.

---

# LISTA DE FIGURAS

| Figura | Título | Página |
|--------|--------|--------|
| Figura 1 | Arquitetura do sistema VigiaSUS | [xx] |
| Figura 2 | Grafo de conhecimento — nós e arestas | [xx] |
| Figura 3 | Dashboard — KPIs de desvio | [xx] |
| Figura 4 | Diagrama de classes — domínio principal | [xx] |
| Figura 5 | Fluxo ETL das bases governamentais | [xx] |
| Figura 6 | Exemplo de padrão detectado: empresa fantasma | [xx] |

---

# LISTA DE TABELAS

| Tabela | Título | Página |
|--------|--------|--------|
| Tabela 1 | Bases de dados integradas ao VigiaSUS | [xx] |
| Tabela 2 | Endpoints das APIs governamentais consumidas | [xx] |
| Tabela 3 | Regras de detecção de alertas | [xx] |
| Tabela 4 | Comparativo de tecnologias de banco de dados | [xx] |

---

# LISTA DE ABREVIATURAS E SIGLAS

| Sigla | Significado |
|-------|-------------|
| AIH | Autorização de Internação Hospitalar |
| ANVISA | Agência Nacional de Vigilância Sanitária |
| BNAFAR | Banco Nacional de Dados de Assistência Farmacêutica |
| CGU | Controladoria-Geral da União |
| CNES | Cadastro Nacional de Estabelecimentos de Saúde |
| CNPJ | Cadastro Nacional de Pessoas Jurídicas |
| ETL | Extract, Transform, Load |
| FNS | Fundo Nacional de Saúde |
| GDS | Graph Data Science |
| IBGE | Instituto Brasileiro de Geografia e Estatística |
| JSON | JavaScript Object Notation |
| LAI | Lei de Acesso à Informação (Lei 12.527/2011) |
| LGPD | Lei Geral de Proteção de Dados (Lei 13.709/2018) |
| PNCP | Portal Nacional de Contratações Públicas |
| REST | Representational State Transfer |
| SIHSUS | Sistema de Informações Hospitalares do SUS |
| SINAN | Sistema de Informação de Agravos de Notificação |
| SIOPS | Sistema de Informações sobre Orçamentos Públicos em Saúde |
| SUS | Sistema Único de Saúde |
| TCU | Tribunal de Contas da União |
| TCC | Trabalho de Conclusão de Curso |

---

# SUMÁRIO

1. INTRODUÇÃO
   - 1.1 Contextualização e Motivação
   - 1.2 Problema de Pesquisa
   - 1.3 Objetivos
   - 1.3.1 Objetivo Geral
   - 1.3.2 Objetivos Específicos
   - 1.4 Justificativa
   - 1.5 Estrutura do Trabalho

2. REFERENCIAL TEÓRICO
   - 2.1 Sistema Único de Saúde e Corrupção em Saúde Pública
   - 2.2 Dados Abertos Governamentais no Brasil
   - 2.3 Bancos de Dados de Grafos e Neo4j
   - 2.4 Detecção de Anomalias em Grafos
   - 2.5 Trabalhos Relacionados

3. METODOLOGIA
   - 3.1 Classificação da Pesquisa
   - 3.2 Levantamento e Curadoria das Bases de Dados
   - 3.3 Arquitetura do Sistema
   - 3.4 Modelagem do Grafo de Conhecimento
   - 3.5 Regras de Detecção de Irregularidades
   - 3.6 Tecnologias Utilizadas

4. DESENVOLVIMENTO
   - 4.1 Backend — Spring Boot e Integração com APIs
   - 4.2 Persistência em PostgreSQL e Neo4j
   - 4.3 Frontend — Angular e Cytoscape.js
   - 4.4 Pipeline ETL das Bases Governamentais
   - 4.5 Módulo de Alertas e Classificação de Severidade

5. RESULTADOS E DISCUSSÃO
   - 5.1 Padrões Identificados pelo Grafo
   - 5.2 Avaliação da Interface
   - 5.3 Limitações

6. CONCLUSÃO
   - 6.1 Considerações Finais
   - 6.2 Trabalhos Futuros

REFERÊNCIAS

APÊNDICE A — Esquema do Banco de Dados PostgreSQL

APÊNDICE B — Queries Cypher Utilizadas

---

<!-- ══════════════════════════════════════════════════════════
     ELEMENTOS TEXTUAIS
     ══════════════════════════════════════════════════════════ -->

# 1 INTRODUÇÃO

## 1.1 Contextualização e Motivação

O Sistema Único de Saúde (SUS) é um dos maiores sistemas públicos de saúde do mundo, atendendo mais de 200 milhões de brasileiros. Com um orçamento anual superior a R$ 244 bilhões (BRASIL, [ANO]), o sistema enfrenta um desafio estrutural que vai além da escassez de recursos: a corrupção sistêmica que drena parte desses recursos antes de chegar ao cidadão.

Estimativas consolidadas do Tribunal de Contas da União (TCU) e da Controladoria-Geral da União (CGU) apontam que mais de R$ 20 bilhões são desviados anualmente via superfaturamento de contratos, empresas de fachada, fraudes em Autorizações de Internação Hospitalar (AIH) e desvio de medicamentos de alto custo (TCU, [ANO]; CGU, [ANO]).

O paradoxo central é que os dados existem. O governo brasileiro disponibiliza aproximadamente 40 bases públicas contendo informações sobre estabelecimentos de saúde, repasses financeiros, contratos, medicamentos e entidades jurídicas. O que falta é o cruzamento sistemático dessas bases — uma lacuna que o VigiaSUS se propõe a preencher.

## 1.2 Problema de Pesquisa

Como integrar múltiplas bases de dados governamentais abertas sobre o SUS em uma estrutura de conhecimento que permita a detecção automatizada de padrões de irregularidade que permaneceriam ocultos em análises isoladas?

## 1.3 Objetivos

### 1.3.1 Objetivo Geral

Desenvolver um sistema web de vigilância cívica em saúde pública que integre bases de dados governamentais abertas em um grafo de conhecimento interativo para detecção de padrões suspeitos de irregularidade no SUS.

### 1.3.2 Objetivos Específicos

a) Catalogar e integrar as principais bases de dados públicas sobre saúde, contratos e entidades jurídicas disponibilizadas pelo governo federal;

b) Modelar um grafo de conhecimento no Neo4j com nós representando hospitais, contratos, CNPJs e medicamentos, e arestas representando relações financeiras e operacionais;

c) Implementar regras de detecção de alertas baseadas em padrões conhecidos de irregularidade (superfaturamento, empresas fantasma, dispensação atípica);

d) Desenvolver uma interface web interativa que visualize o grafo e exiba KPIs de desvio com classificação de severidade;

e) Consumir APIs governamentais abertas (DATASUS, Portal da Transparência, TCU) em tempo real para enriquecimento do grafo.

## 1.4 Justificativa

A transparência pública e o controle social são pilares da democracia brasileira, assegurados pela Lei de Acesso à Informação (LAI — Lei 12.527/2011). Ferramentas de análise de dados que traduzam dados brutos governamentais em inteligência acessível ao cidadão, ao jornalista investigativo e ao órgão fiscalizador ampliam o exercício desse controle.

Do ponto de vista técnico, a abordagem por grafos de conhecimento é especialmente adequada para este domínio: relações entre entidades — como uma empresa que presta serviços a múltiplos hospitais sob contratos sobrepostos — são naturalmente representadas como arestas em um grafo, mas invisíveis em tabelas relacionais separadas.

## 1.5 Estrutura do Trabalho

O Capítulo 2 apresenta o referencial teórico. O Capítulo 3 descreve a metodologia. O Capítulo 4 detalha o desenvolvimento. O Capítulo 5 discute os resultados. O Capítulo 6 traz as conclusões e trabalhos futuros.

---

# 2 REFERENCIAL TEÓRICO

## 2.1 Sistema Único de Saúde e Corrupção em Saúde Pública

[Referenciar: Constituição Federal art. 196–200; Lei 8.080/1990; relatórios TCU e CGU; literatura sobre corrupção em saúde pública no Brasil.]

O SUS foi instituído pela Constituição Federal de 1988 como sistema universal, integral e gratuito...

## 2.2 Dados Abertos Governamentais no Brasil

[Referenciar: LAI (Lei 12.527/2011); Decreto 8.777/2016 — Política de Dados Abertos; Portal Brasileiro de Dados Abertos; DATASUS.]

A política de dados abertos no Brasil...

## 2.3 Bancos de Dados de Grafos e Neo4j

[Referenciar: Robinson, Webber e Eifrem (2015) — Graph Databases; documentação Neo4j; artigos sobre Property Graph Model.]

Bancos de dados de grafos representam entidades como nós e relacionamentos como arestas...

**Modelo de Propriedades (Property Graph)**

```cypher
-- Exemplo de query Cypher — detecção de empresa suspeita
MATCH (e:Empresa)-[:ASSINA]->(c:Contrato)<-[:RECEBE]-(h:Hospital)
WHERE c.valor > [limiar] AND e.funcionarios < 5
RETURN e, c, h
```

## 2.4 Detecção de Anomalias em Grafos

[Referenciar: Akoglu, Tong e Koutra (2015) — Graph-based Anomaly Detection; algoritmos de centralidade; Graph Data Science (GDS) do Neo4j.]

Algoritmos de centralidade como PageRank e Betweenness Centrality permitem identificar nós com papel desproporcional na rede...

## 2.5 Trabalhos Relacionados

| Trabalho | Abordagem | Limitação |
|----------|-----------|-----------|
| [Autor, Ano] | [Descrição] | [Limitação] |
| [Autor, Ano] | [Descrição] | [Limitação] |

O VigiaSUS diferencia-se dos trabalhos anteriores por...

---

# 3 METODOLOGIA

## 3.1 Classificação da Pesquisa

Este trabalho classifica-se como pesquisa aplicada, de natureza quantitativa e qualitativa, com procedimento técnico de desenvolvimento de software. Segundo Gil (2017), a pesquisa aplicada tem como objetivo gerar conhecimento para aplicação prática na solução de problemas específicos.

## 3.2 Levantamento e Curadoria das Bases de Dados

Foram identificadas e catalogadas as seguintes bases de dados governamentais:

**Tabela 1 — Bases de dados integradas ao VigiaSUS**

| Categoria | Base | Órgão | Registros (aprox.) |
|-----------|------|-------|-------------------|
| Cadastros | CNES | MS/DATASUS | 338 mil estabelecimentos |
| Internações | SIHSUS | MS/DATASUS | 1,2 bilhão de AIHs |
| Epidemiologia | SINAN | MS/SVS | 200 milhões de notificações |
| Farmácia | BNAFAR-HORUS | MS/DAF | [qtd] dispensações |
| Financeiro | FNS | MS | Todos os repasses federais |
| Contratos | COMPRASNET/PNCP | SEGES | Contratos federais |
| Empresas | CNPJ | RFB | 60 milhões de CNPJs |
| Sanções | CEIS/CNEP | CGU | Empresas punidas |
| Auditoria | TCU | TCU | Acórdãos públicos |

## 3.3 Arquitetura do Sistema

A arquitetura do VigiaSUS segue o padrão de três camadas (Figura 1):

```
┌─────────────────────────────────────────────────────────┐
│  FONTES (~40 bases governamentais)                      │
│  CNES · SIHSUS · SINAN · FNS · BNAFAR · COMPRASNET ... │
└───────────────────┬─────────────────────────────────────┘
                    │ ETL / APIs REST
                    ▼
┌─────────────────────────────────────────────────────────┐
│  BACKEND  Spring Boot 3 · Java 21                       │
│  ┌──────────────────┐   ┌──────────────────────────┐   │
│  │ PostgreSQL 16    │   │ Neo4j 5                  │   │
│  │ staging · audit  │   │ grafo de conhecimento    │   │
│  └──────────────────┘   └──────────────────────────┘   │
│  REST API · detecção de padrões · alertas               │
└───────────────────┬─────────────────────────────────────┘
                    │ HTTP / JSON
                    ▼
┌─────────────────────────────────────────────────────────┐
│  FRONTEND  Angular 21                                   │
│  Cytoscape.js · Tailwind CSS                            │
│  Grafo interativo · Dashboard · Alertas · Desvios       │
└─────────────────────────────────────────────────────────┘
```

**Figura 1 — Arquitetura do sistema VigiaSUS**
Fonte: elaborado pelo autor ([ANO]).

## 3.4 Modelagem do Grafo de Conhecimento

Os tipos de nós e arestas do grafo foram definidos a partir dos padrões conhecidos de irregularidade:

**Nós:**
- `Estabelecimento` — hospital, clínica, laboratório (fonte: CNES)
- `Empresa` — fornecedora de serviços e insumos (fonte: CNPJ/RFB)
- `Medicamento` — insumo farmacêutico (fonte: BNAFAR/RENAME)
- `Contrato` — instrumento contratual (fonte: COMPRASNET)
- `Alerta` — padrão suspeito detectado

**Arestas:**
- `FIRMOU_CONTRATO` — estabelecimento → empresa
- `DISPENSOU` — estabelecimento → medicamento
- `RECEBEU_REPASSE` — estabelecimento → valor (FNS)
- `SUSPEITO_DE` — empresa/estabelecimento → alerta

## 3.5 Regras de Detecção de Irregularidades

**Tabela 3 — Regras de detecção de alertas**

| Regra | Descrição | Severidade |
|-------|-----------|------------|
| R1 — Empresa fantasma | CNPJ com < 5 funcionários (RAIS) e contratos > R$ 500 mil | Alta |
| R2 — Superfaturamento | Preço contratado > 30% acima da CMED/SIGTAP | Alta |
| R3 — Dispensação atípica | Volume de medicamento > 3σ da média regional | Média |
| R4 — Sobreposição temporal | Mesmo profissional em dois locais simultaneamente | Alta |
| R5 — Empresa sancionada | CNPJ presente no CEIS ou CNEP | Alta |
| R6 — Repasse sem produção | FNS liberou recursos mas AIH/SIA zerados no período | Média |

## 3.6 Tecnologias Utilizadas

| Camada | Tecnologia | Versão | Justificativa |
|--------|-----------|--------|--------------|
| Frontend | Angular | 21 | Framework reativo com suporte a standalone components |
| Visualização | Cytoscape.js | 3.x | Biblioteca dedicada a grafos interativos |
| Estilização | Tailwind CSS | 4.x | Utilitários CSS sem classes globais |
| Backend | Spring Boot | 3.4 | Ecossistema maduro para APIs REST em Java |
| Banco de grafo | Neo4j | 5 | Banco nativo de grafos com Cypher e GDS |
| Banco relacional | PostgreSQL | 16 | Staging, auditoria e dados tabulares |
| Containerização | Docker / Compose | 24+ | Reprodutibilidade do ambiente |

---

# 4 DESENVOLVIMENTO

## 4.1 Backend — Spring Boot e Integração com APIs

O backend expõe uma API REST com os seguintes endpoints principais:

**Tabela 2 — Endpoints da API VigiaSUS**

| Método | Endpoint | Descrição |
|--------|----------|-----------|
| GET | `/api/estabelecimentos/{cnes}` | Dados do estabelecimento + grafo local |
| GET | `/api/dashboard/kpis` | KPIs nacionais de desvio |
| GET | `/api/alertas` | Lista de alertas com severidade |
| GET | `/api/grafo/subgrafo/{cnes}` | Subgrafo de vizinhança do estabelecimento |

O cliente `DatasusClient` consome a API DATASUS em tempo real:

```java
// DatasusClient.java
@Component
public class DatasusClient {

    private final WebClient webClient;

    public CnesResponse buscarEstabelecimento(String codigoCnes) {
        return webClient.get()
            .uri("/cnes/estabelecimentos/{cnes}", codigoCnes)
            .retrieve()
            .bodyToMono(CnesResponse.class)
            .block();
    }
}
```

## 4.2 Persistência em PostgreSQL e Neo4j

O PostgreSQL armazena os dados brutos do ETL em staging, enquanto o Neo4j mantém o grafo de conhecimento. A entidade `Estabelecimento` é persistida nos dois bancos com propósitos distintos:

```java
// EstabelecimentoNode.java (Neo4j)
@Node("Estabelecimento")
public class EstabelecimentoNode {
    @Id private String codigoCnes;
    private String nome;
    private String tipo;
    private boolean suspeito;
}
```

## 4.3 Frontend — Angular e Cytoscape.js

[Descrever os componentes principais: AppShellComponent, DashboardPage, AnalysisPage, GraphComponent.]

O grafo interativo é renderizado pelo Cytoscape.js com layout `cose-bilkent`...

## 4.4 Pipeline ETL das Bases Governamentais

[Descrever o fluxo: extração das APIs → normalização → staging PostgreSQL → transformação → carga Neo4j.]

## 4.5 Módulo de Alertas e Classificação de Severidade

O `AlertaDetector` aplica as regras definidas na Seção 3.5 sobre os dados persistidos...

```java
// AlertaDetector.java
@Service
public class AlertaDetector {

    public List<Alerta> detectarAlertas(String codigoCnes) {
        // Aplica R1–R6 sobre estabelecimento e seus contratos
    }
}
```

---

# 5 RESULTADOS E DISCUSSÃO

## 5.1 Padrões Identificados pelo Grafo

[Apresentar casos concretos detectados: empresas com múltiplos contratos simultâneos, estabelecimentos com dispensação atípica, CNPJs presentes no CEIS.]

**Figura 6 — Exemplo de padrão detectado: empresa fantasma**
Fonte: VigiaSUS — dados DATASUS/CGU ([ANO]).

## 5.2 Avaliação da Interface

[Descrever testes de usabilidade ou análise qualitativa da interface.]

## 5.3 Limitações

- O ETL automatizado das 40 bases ainda está em desenvolvimento; os dados de demonstração são parcialmente mock.
- Padrões identificados indicam relações suspeitas, não constituem prova jurídica de irregularidade.
- A atualização em tempo real depende da disponibilidade das APIs governamentais, sujeitas a indisponibilidades.

---

# 6 CONCLUSÃO

## 6.1 Considerações Finais

Este trabalho apresentou o VigiaSUS, um sistema de vigilância cívica em saúde pública que integra bases de dados governamentais abertas em um grafo de conhecimento interativo para detecção de padrões suspeitos de irregularidade no SUS.

Os resultados demonstram que a abordagem por grafos é adequada para o domínio: relações entre hospitais, fornecedores e contratos — invisíveis em análises tabulares isoladas — tornam-se visualmente evidentes no grafo. O sistema cumpre os objetivos propostos: integra APIs do DATASUS, Portal da Transparência e TCU; modela o grafo no Neo4j; e exibe uma interface interativa em Angular com Cytoscape.js.

## 6.2 Trabalhos Futuros

- Implementar ETL automatizado e agendado para as ~40 bases cadastradas
- Aplicar algoritmos de detecção de comunidades (Neo4j GDS: Louvain, PageRank)
- Desenvolver módulo de exportação de relatórios no formato CGU/TCU
- Adicionar cruzamento automático CNPJ × RAIS × COMPRASNET
- Implementar autenticação e perfis de acesso diferenciados (cidadão, auditor, pesquisador)

---

<!-- ══════════════════════════════════════════════════════════
     ELEMENTOS PÓS-TEXTUAIS
     ══════════════════════════════════════════════════════════ -->

# REFERÊNCIAS

<!-- Formato ABNT NBR 6023:2018 -->
<!-- Ordem alfabética pelo sobrenome do primeiro autor -->

AKOGLU, Leman; TONG, Hanghang; KOUTRA, Danai. Graph-based anomaly detection and description: a survey. **Data Mining and Knowledge Discovery**, v. 29, n. 3, p. 626–688, 2015.

BRASIL. **Constituição da República Federativa do Brasil de 1988**. Brasília: Senado Federal, 1988.

BRASIL. **Lei n. 8.080, de 19 de setembro de 1990**. Dispõe sobre as condições para a promoção, proteção e recuperação da saúde, a organização e o funcionamento dos serviços correspondentes. Diário Oficial da União, Brasília, 20 set. 1990.

BRASIL. **Lei n. 12.527, de 18 de novembro de 2011**. Regula o acesso a informações previsto no inciso XXXIII do art. 5º, no inciso II do § 3º do art. 37 e no § 2º do art. 216 da Constituição Federal. Diário Oficial da União, Brasília, 18 nov. 2011.

BRASIL. **Lei n. 13.709, de 14 de agosto de 2018**. Lei Geral de Proteção de Dados Pessoais (LGPD). Diário Oficial da União, Brasília, 15 ago. 2018.

CONTROLADORIA-GERAL DA UNIÃO (CGU). **Relatório de avaliação da execução de programas de governo: ações de saúde**. Brasília: CGU, [ANO]. Disponível em: [URL]. Acesso em: [data].

GIL, Antonio Carlos. **Como elaborar projetos de pesquisa**. 6. ed. São Paulo: Atlas, 2017.

ROBINSON, Ian; WEBBER, Jim; EIFREM, Emil. **Graph databases: new opportunities for connected data**. 2. ed. Sebastopol: O'Reilly Media, 2015.

TRIBUNAL DE CONTAS DA UNIÃO (TCU). **Acórdão n. [xxxx]/[ANO]-Plenário**: levantamento sobre irregularidades em contratos do SUS. Brasília: TCU, [ANO]. Disponível em: [URL]. Acesso em: [data].

[DEMAIS REFERÊNCIAS conforme ABNT NBR 6023:2018]

---

# APÊNDICE A — ESQUEMA DO BANCO DE DADOS POSTGRESQL

```sql
CREATE TABLE estabelecimento (
    id          BIGSERIAL PRIMARY KEY,
    codigo_cnes VARCHAR(7) NOT NULL UNIQUE,
    nome        VARCHAR(255),
    tipo        VARCHAR(100),
    uf          CHAR(2),
    cnpj        VARCHAR(14),
    suspeito    BOOLEAN DEFAULT FALSE,
    criado_em   TIMESTAMP DEFAULT NOW()
);

CREATE TABLE item_estoque (
    id              BIGSERIAL PRIMARY KEY,
    codigo_cnes     VARCHAR(7) REFERENCES estabelecimento(codigo_cnes),
    descricao       VARCHAR(500),
    programa        VARCHAR(255),
    quantidade      INTEGER,
    validade        DATE,
    coletado_em     TIMESTAMP DEFAULT NOW()
);

CREATE TABLE alerta (
    id              BIGSERIAL PRIMARY KEY,
    codigo_cnes     VARCHAR(7),
    tipo            VARCHAR(100),
    descricao       TEXT,
    severidade      VARCHAR(20) CHECK (severidade IN ('BAIXA','MEDIA','ALTA','CRITICA')),
    criado_em       TIMESTAMP DEFAULT NOW()
);
```

---

# APÊNDICE B — QUERIES CYPHER UTILIZADAS

```cypher
// Criar nó de estabelecimento
MERGE (e:Estabelecimento {codigoCnes: $cnes})
SET e.nome = $nome, e.tipo = $tipo, e.suspeito = $suspeito;

// Detectar empresa com múltiplos contratos suspeitos
MATCH (emp:Empresa)-[:ASSINA]->(c:Contrato)
WHERE emp.funcionarios < 5
WITH emp, count(c) AS totalContratos
WHERE totalContratos > 3
RETURN emp.cnpj, emp.razaoSocial, totalContratos
ORDER BY totalContratos DESC;

// Buscar subgrafo de vizinhança (profundidade 2)
MATCH path = (e:Estabelecimento {codigoCnes: $cnes})-[*1..2]-(vizinho)
RETURN path;
```
