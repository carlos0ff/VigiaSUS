<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="./.github/vigiasus-banner-dark.png">
    <img src="./.github/vigiasus-banner.png" alt="VigiaSUS: detecção de irregularidades no SUS com grafos, feito com Java 17, Spring Boot 3, Neo4j 5, Angular 21, TypeScript e Docker">
  </picture>
</p>

<!--p align="center">
  <img src="https://img.shields.io/static/v1?label=Linguagem&message=Java&style=for-the-badge&color=ED8B00&labelColor=1f2328&logo=openjdk" alt="Linguagem: Java">
  <a href="https://angular.io/"><img src="https://img.shields.io/static/v1?label=Angular&message=21&style=for-the-badge&color=DD0031&labelColor=1f2328&logo=angular" alt="Angular 21"></a>
  <a href="https://spring.io/"><img src="https://img.shields.io/static/v1?label=Spring%20Boot&message=3&style=for-the-badge&color=6DB33F&labelColor=1f2328&logo=springboot" alt="Spring Boot 3"></a>
  <a href="https://neo4j.com/"><img src="https://img.shields.io/static/v1?label=Neo4j&message=5&style=for-the-badge&color=018BFF&labelColor=1f2328&logo=neo4j" alt="Neo4j 5"></a>
</p -->

<p align="center">
   <img src="https://img.shields.io/static/v1?label=Linguagem&message=Java&style=for-the-badge&color=ED8B00&labelColor=1f2328&logo=openjdk" alt="Linguagem: Java" />
  <a href="https://angular.io/"><img src="https://img.shields.io/static/v1?label=Angular&message=21&style=for-the-badge&color=DD0031&labelColor=1f2328&logo=angular" alt="Angular 21"></a>
  <a href="https://github.com/carlos0ff/VigiaSUS/stargazers"><img src="https://img.shields.io/github/stars/carlos0ff/VigiaSUS?style=for-the-badge&color=e3b341&labelColor=1f2328&label=STARS&logo=github" alt="Stars"></a>
  <a href="https://github.com/carlos0ff/VigiaSUS/network/members"><img src="https://img.shields.io/github/forks/carlos0ff/VigiaSUS?style=for-the-badge&color=2f81f7&labelColor=1f2328&label=FORKS&logo=git" alt="Forks"></a>
  <a href="https://github.com/carlos0ff/VigiaSUS/issues"><img src="https://img.shields.io/github/issues/carlos0ff/VigiaSUS?style=for-the-badge&color=3fb950&labelColor=1f2328&label=ISSUES&logo=github" alt="Issues"></a>
  <a href="./LICENSE"><img src="https://img.shields.io/static/v1?label=LICENSE&message=AGPL-3.0&style=for-the-badge&color=f0883e&labelColor=1f2328&logo=opensourceinitiative" alt="Licença: AGPL-3.0"></a>
</p>

<p align="center">
  <b>Vigilância de irregularidades no SUS com grafos de conhecimento.</b><br>
  Cruza bases públicas de saúde e de transparência para revelar desvios, superfaturamento e empresas de fachada.
</p>

<p align="center">
  <a href="#-sobre">Sobre</a> •
  <a href="#-início-rápido">Início rápido</a> •
  <a href="#-arquitetura">Arquitetura</a> •
  <a href="#-api">API</a> •
  <a href="#-bases-de-dados">Bases de dados</a> •
  <a href="#-roadmap">Roadmap</a> •
  <a href="#-como-contribuir">Contribuir</a>
</p>

---

## 🔎 Sobre

O Brasil destina **R$ 244 bilhões por ano ao SUS**. Estimativas do TCU e da CGU indicam que mais de **R$ 20 bilhões são desviados anualmente**, por superfaturamento, empresas fantasma e fraudes em AIH.

O problema não é falta de dado: os dados estão espalhados em dezenas de bases do governo que não conversam entre si.

O VigiaSUS liga essas bases num **grafo de conhecimento**. Cada hospital, repasse, CNPJ e medicamento vira um nó; cada relação suspeita vira uma aresta vermelha. O que portais isolados escondem, o grafo mostra.

| Recurso | O que faz |
|---|---|
| 🕸️ **Grafo interativo** | Entidades e relações navegáveis com Cytoscape.js, com cores e formas por tipo e por risco |
| 🚨 **Alertas** | Regras que cruzam CNES, estoque de medicamentos, gastos federais e sanções do TCU |
| 📊 **Dashboard** | KPIs nacionais: orçado × executado × desviado, alertas ativos por severidade |
| 🌐 **Dados ao vivo** | Consulta direta às APIs abertas do DATASUS, Portal da Transparência, TCU e SIOPS |
| 📴 **Funciona offline** | Sem backend nem internet, o frontend usa dados de demonstração |

> 🎓 **TCC de Ciência da Computação**, em desenvolvimento.

---

## 🚀 Início rápido

Escolha o modo conforme o que você quer ver:

| Modo | Precisa de | Para quê |
|------|-----------|----------|
| [1. Só o frontend](#1-só-o-frontend) | Node.js | Conhecer a interface em 2 minutos |
| [2. Docker Compose](#2-docker-compose) | Docker | Stack completa com um comando |
| [3. Manual](#3-manual) | Java, Node.js, Neo4j, PostgreSQL | Desenvolver no backend |

### 1. Só o frontend

Não precisa de Java nem de banco. Se o backend não responder, a interface consulta o DATASUS direto e, sem internet, usa dados de demonstração.

```bash
git clone https://github.com/carlos0ff/VigiaSUS.git
cd VigiaSUS/frontend
npm install
npm start
```

Abra **http://localhost:4200**.

> 💡 Para ver dados reais, busque o CNES `2078015` (Hospital das Clínicas da FMUSP).

### 2. Docker Compose

```bash
git clone https://github.com/carlos0ff/VigiaSUS.git
cd VigiaSUS
cp .env.example .env      # troque as senhas se quiser
docker compose up --build -d
```

| Serviço | Endereço |
|---------|----------|
| Frontend | http://localhost:4200 |
| Backend (API) | http://localhost:8080 |
| Neo4j Browser | http://localhost:7474 |
| PostgreSQL | `localhost:5432` |

Para parar: `docker compose down`. As senhas padrão ficam no [`.env.example`](.env.example) e servem só para desenvolvimento.

### 3. Manual

<details>
<summary><b>Pré-requisitos</b></summary>

| Ferramenta | Versão | Usada em |
|------------|--------|----------|
| Node.js | 22+ | Frontend |
| npm | 10+ | Frontend |
| Java (JDK) | 17+ | Backend |
| Maven | 3.9+ | Backend (ou o `./mvnw` incluso) |
| Neo4j | 5+ | Grafo |
| PostgreSQL | 16+ | Staging e histórico |

</details>

**Bancos de dados** (com Docker):

```bash
docker run -d --name vigisus-neo4j -e NEO4J_AUTH=neo4j/vigisus123 \
  -p 7474:7474 -p 7687:7687 neo4j:5

docker run -d --name vigisus-pg -e POSTGRES_DB=vigisus \
  -e POSTGRES_USER=vigisus -e POSTGRES_PASSWORD=vigisus123 \
  -p 5432:5432 postgres:16
```

**Backend** (http://localhost:8080):

```bash
cd backend
./mvnw spring-boot:run
```

A configuração vem de variáveis de ambiente, com padrões para desenvolvimento local em [`application.properties`](backend/src/main/resources/application.properties):

| Variável | Padrão | Uso |
|----------|--------|-----|
| `NEO4J_URI` | `bolt://localhost:7687` | Conexão com o Neo4j |
| `NEO4J_USER` / `NEO4J_PASSWORD` | `neo4j` / `vigisus123` | Credenciais do Neo4j |
| `PG_URL` | `jdbc:postgresql://localhost:5432/vigisus` | Conexão com o PostgreSQL |
| `PG_USER` / `PG_PASSWORD` | `vigisus` / `vigisus123` | Credenciais do PostgreSQL |
| `TRANSPARENCIA_API_KEY` | vazio | Chave do [Portal da Transparência](https://portaldatransparencia.gov.br/api-de-dados) (opcional) |

**Frontend** (http://localhost:4200):

```bash
cd frontend
npm install
npm start
```

O [`proxy.conf.json`](frontend/proxy.conf.json) encaminha `/api` para o backend e `/api-gov` para a API de dados abertos do Ministério da Saúde, sem problemas de CORS.

Build de produção: `npm run build` (saída em `frontend/dist/frontend/browser/`).

---

## 🧱 Arquitetura

```mermaid
flowchart TB
    subgraph fontes["Fontes públicas"]
        direction LR
        DS["DATASUS<br/>CNES · BNAFAR"]
        TR["Portal da<br/>Transparência"]
        TCU["TCU"]
        SI["SIOPS"]
    end

    subgraph backend["Backend · Spring Boot 3"]
        CL["Clientes HTTP"] --> SV["Serviços e<br/>detector de alertas"]
        SV --> PG[("PostgreSQL 16<br/>staging · histórico")]
        SV --> NEO[("Neo4j 5<br/>grafo de conhecimento")]
        SV --> API["API REST"]
    end

    subgraph frontend["Frontend · Angular 21"]
        UI["Dashboard · Busca · Análise<br/>Cytoscape.js · Tailwind CSS"]
    end

    fontes --> CL
    API -->|JSON| UI
    DS -.->|fallback direto| UI
```

```
VigiaSUS/
├── backend/            # Spring Boot: clientes das APIs, serviços, alertas, API REST
│   └── src/main/java/com/saude/vigisus/
│       ├── api/        # controllers e DTOs
│       ├── client/     # DATASUS, Dados Abertos (SIOPS), TCU, Portal da Transparência
│       ├── domain/     # entidades JPA
│       ├── neo4j/      # nós e repositórios do grafo
│       └── service/    # regras de negócio e detector de alertas
├── frontend/           # Angular: dashboard, busca, análise em grafo
└── docker-compose.yml  # Neo4j + PostgreSQL + backend + frontend
```

---

## 🔌 API

| Método | Rota | Retorna |
|--------|------|---------|
| `GET` | `/api/dashboard/stats` | Totais de estabelecimentos e de alertas por severidade |
| `GET` | `/api/estabelecimentos/{codigoCnes}` | Dados do CNES, estoque, gastos federais, situação no TCU e alertas |

```bash
curl http://localhost:8080/api/estabelecimentos/2078015
```

### Regras de alerta

| Severidade | Regra |
|:----------:|-------|
| 🔴 Alta | CNPJ declarado inidôneo pelo TCU |
| 🔴 Alta | Tipo de unidade sem farmácia, mas com estoque de medicamentos |
| 🔴 Alta | Unidade fora do SUS com estoque vinculado ao SUS |
| 🟠 Média | Repasse federal acima do esperado para o tipo de unidade |
| 🟠 Média | Estoque acima do esperado para o tipo de unidade |
| 🟠 Média | Cadastro no CNES sem atualização há mais de 1 ano |
| 🟡 Baixa | Itens de estoque sem programa de saúde declarado |

> Um alerta indica um padrão que merece investigação, **não uma prova de irregularidade**.

---

## 📚 Bases de dados

O projeto mapeia cerca de 40 bases públicas. As marcadas com ✅ já são consultadas pelo VigiaSUS; as demais estão no roadmap de ingestão.

<details>
<summary><b>Saúde — Cadastros e Infraestrutura</b></summary>

| Base | Descrição |
|------|-----------|
| CNES ✅ | Cadastro Nacional de Estabelecimentos de Saúde (338k unidades) |
| SIGTAP | Tabela de Procedimentos, Medicamentos e OPM do SUS |
| CADSUS | Cadastro de Usuários do SUS / Cartão Nacional de Saúde |
| ANS | Operadoras e planos de saúde suplementar |
| CFM / CRM | Registro de médicos ativos por estado |
| CRF | Registro de farmacêuticos |
| RIPSA | Rede Interagencial de Informações para a Saúde |

</details>

<details>
<summary><b>Saúde — Epidemiologia e Mortalidade</b></summary>

| Base | Descrição |
|------|-----------|
| SINAN | Agravos de Notificação (200M+ notificações) |
| SIM | Mortalidade — declarações de óbito desde 1979 |
| SINASC | Nascidos Vivos (100M+ DNs) |
| PNI | Programa Nacional de Imunizações |
| PNS | Pesquisa Nacional de Saúde (IBGE) |

</details>

<details>
<summary><b>Saúde — Internações e Procedimentos</b></summary>

| Base | Descrição |
|------|-----------|
| SIHSUS | Internações Hospitalares (1,2 bilhão de AIHs) |
| SIA/SUS | Sistema de Informações Ambulatoriais |
| SIPAC | Produção Ambulatorial e Cobrança |

</details>

<details>
<summary><b>Saúde — Medicamentos e Assistência Farmacêutica</b></summary>

| Base | Descrição |
|------|-----------|
| BNAFAR-HORUS ✅ | Estoque e dispensação — Farmácia Popular / CEAF |
| RENAME | Relação Nacional de Medicamentos Essenciais |
| CMED/ANVISA | Preços de referência de medicamentos |
| DAF/SCTIE | Compras centralizadas pelo Ministério da Saúde |
| SCTIE | Insumos estratégicos e hemoderivados |

</details>

<details>
<summary><b>Saúde — Financiamento</b></summary>

| Base | Descrição |
|------|-----------|
| FNS | Fundo Nacional de Saúde — transferências fundo a fundo |
| SIOPS ✅ | Orçamentos Públicos em Saúde por ente federativo |
| RREO | Relatórios de Execução Orçamentária (Tesouro Nacional) |
| API DATASUS ✅ | Dados abertos — Ministério da Saúde |

</details>

<details>
<summary><b>Transparência — Contratos e Licitações</b></summary>

| Base | Descrição |
|------|-----------|
| COMPRASNET / PNCP | Contratos públicos federais — preço, fornecedor, objeto |
| Portal da Transparência ✅ | Repasses, convênios e obras (CGU) |
| SIGA/AGU | Acordos e termos de ajustamento |
| SAGRES | Contratos estaduais e municipais |

</details>

<details>
<summary><b>Transparência — Empresas Suspeitas</b></summary>

| Base | Descrição |
|------|-----------|
| Receita Federal — CNPJ | Abertura, sócios, natureza jurídica, situação |
| RAIS (MTE) | Vínculos empregatícios declarados por empresa |
| CEIS | Cadastro de Empresas Inidôneas e Suspensas (CGU) |
| CNEP | Cadastro de Empresas Punidas (CGU) |
| BNDES | Financiamentos e beneficiários em saúde |
| Diário Oficial da União | Sanções, contratos e dispensas publicadas |

</details>

<details>
<summary><b>Transparência — Controle e Auditoria</b></summary>

| Base | Descrição |
|------|-----------|
| TCU | Acórdãos e representações em saúde |
| CGU | Relatórios de fiscalização e obras paradas |
| MP/PGR | Operações e denúncias abertas (dados públicos) |

</details>

<details>
<summary><b>Contexto Socioeconômico</b></summary>

| Base | Descrição |
|------|-----------|
| IBGE | Censo, IDH municipal, PIB per capita |
| IDHM / Atlas Brasil | Desenvolvimento humano por município |
| PNSB | Saneamento básico — correlação com indicadores de saúde |

</details>

---

## 🧭 Roadmap

- [x] Grafo interativo com Cytoscape.js: cores e formas por tipo, arestas direcionais
- [x] Destaque de empresas suspeitas (losango) e contas offshore (pentágono)
- [x] Dashboard com KPIs nacionais (orçado × executado × desviado)
- [x] Integração ao vivo com CNES e BNAFAR-HORUS (DATASUS)
- [x] Consulta ao Portal da Transparência, TCU e SIOPS no backend
- [x] Detector de alertas com 7 regras e três níveis de severidade
- [x] Modo offline com dados de demonstração
- [ ] ETL automatizado das ~40 bases
- [ ] Detecção de comunidades com Neo4j GDS
- [ ] Cruzamento CNPJ × RAIS × COMPRASNET
- [ ] Exportação de relatórios para CGU e TCU

---

## 🤝 Como contribuir

1. Faça um fork e crie um branch: `git checkout -b feat/minha-melhoria`
2. Faça commits pequenos, no padrão [Conventional Commits](https://www.conventionalcommits.org/pt-br/) (`feat:`, `fix:`, `docs:`...)
3. Abra um pull request para `main` explicando o que mudou e como testar

Encontrou um bug ou tem uma ideia? Abra uma [issue](https://github.com/carlos0ff/VigiaSUS/issues).

---

## ⚖️ Aviso legal

O VigiaSUS é uma ferramenta de transparência e vigilância cívica em saúde pública. Os dados exibidos vêm de fontes governamentais abertas.

Os padrões identificados indicam relações entre entidades e **não constituem prova de irregularidade**. O uso segue a Lei 12.527/2011 (LAI) e a Lei 13.709/2018 (LGPD), no tratamento de dados de interesse público.

---

## Autor 👨‍💻

| [<img src="https://avatars.githubusercontent.com/u/49466705?s=115" width="115" /><br /><sub>@carlos0ff</sub>](https://github.com/carlos0ff) |
|:-:|

## Contribuidores 🖖

| [<img src="https://avatars.githubusercontent.com/u/162178437?s=115" width="115" /><br /><sub>@Samuel-David-Oficial</sub>](https://github.com/Samuel-David-Oficial) | [<img src="https://avatars.githubusercontent.com/u/162184671?s=115" width="115" /><br /><sub>@alexandretoscano23</sub>](https://github.com/alexandretoscano23) | [<img src="https://avatars.githubusercontent.com/u/322829171?s=115" width="115" /><br /><sub>@NatanTheMan</sub>](https://github.com/NatanTheMan) |
|:-:|:-:|:-:|

## 📄 Licença

Distribuído sob a licença [AGPL-3.0](LICENSE). Código aberto, porque dado público é bem público.
