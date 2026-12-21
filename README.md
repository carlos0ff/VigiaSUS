<p align="center">
  <img src="./.github/vigiasus-banner.svg" width="100%" alt="VigiaSUS — Detecção de irregularidades no SUS com grafos">
</p>

<p align="center">
  <a href="https://github.com/carlos0ff/VigiaSUS/stargazers"><img src="https://img.shields.io/github/stars/carlos0ff/VigiaSUS?style=for-the-badge&labelColor=1f2328&label=Stars&logo=github&logoColor=white&color=e3b341" alt="Stars"></a>
  <a href="https://github.com/carlos0ff/VigiaSUS/network/members"><img src="https://img.shields.io/github/forks/carlos0ff/VigiaSUS?style=for-the-badge&labelColor=1f2328&label=Forks&logo=git&logoColor=F05032&color=2f81f7" alt="Forks"></a>
  <a href="https://github.com/carlos0ff/VigiaSUS/issues"><img src="https://img.shields.io/github/issues/carlos0ff/VigiaSUS?style=for-the-badge&labelColor=1f2328&label=Issues&logo=github&logoColor=white&color=3fb950" alt="Issues"></a>
  <a href="https://github.com/carlos0ff/VigiaSUS/blob/main/LICENSE"><img src="https://img.shields.io/badge/License-AGPL--3.0-f0883e?style=for-the-badge&labelColor=1f2328&label=License&logo=opensourceinitiative&logoColor=26843e&color=f0883e" alt="License AGPL-3.0"></a>
  <a href="https://github.com/carlos0ff/VigiaSUS/tree/main/backend"><img src="https://img.shields.io/badge/Linguagem-Java-ED8B00?style=for-the-badge&labelColor=1f2328&label=Linguagem&logo=openjdk&logoColor=ED8B00&color=ED8B00" alt="Linguagem Java"></a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Java-E87500?style=for-the-badge&logo=openjdk&logoColor=white" alt="Java">
  <img src="https://img.shields.io/badge/Neo4j-126DA3?style=for-the-badge&logo=neo4j&logoColor=white" alt="Neo4j">
  <img src="https://img.shields.io/badge/Angular-C51D48?style=for-the-badge&logo=angular&logoColor=white" alt="Angular">
  <img src="https://img.shields.io/badge/TypeScript-3178C6?style=for-the-badge&logo=typescript&logoColor=white" alt="TypeScript">
  <img src="https://img.shields.io/badge/Docker-156BC1?style=for-the-badge&logo=docker&logoColor=white" alt="Docker">
</p>

<p align="center">
  <a href="#primeira-consulta">Primeira consulta</a> ·
  <a href="#execução-local">Execução local</a> ·
  <a href="#arquitetura">Arquitetura</a> ·
  <a href="#api">API</a> ·
  <a href="#regras-de-alerta">Alertas</a> ·
  <a href="#bases-de-dados">Fontes</a> ·
  <a href="#como-contribuir">Contribuir</a>
</p>

O **VigiaSUS** reúne dados públicos sobre estabelecimentos de saúde, estoques de medicamentos e gastos federais. A partir do código CNES de uma unidade, você pode explorar suas conexões no grafo e identificar registros que merecem revisão.

Projeto de conclusão de curso em Ciência da Computação, em desenvolvimento.

> **Uso de IA** — Desenvolvo o código do projeto sem IA. Usei IA para criar as imagens e editar este README.

## Primeira consulta

1. [Inicie a interface](#só-a-interface) e abra [localhost:4200](http://localhost:4200).
2. Pesquise pelo código CNES `2078015`. Confira o nome da unidade e a origem dos dados exibidos.
3. Explore os nós do grafo e confira quais vínculos aparecem para a unidade. Se houver alertas, consulte as [regras de classificação](#regras-de-alerta).

> [!NOTE]
> Um alerta orienta a investigação. Por exemplo, um estoque registrado em uma unidade sem farmácia pode indicar um cadastro desatualizado. Confira as datas e a fonte antes de concluir que houve irregularidade.

## Execução local

| Objetivo | Opção | Requisitos |
| --- | --- | --- |
| Explorar a interface | [Só a interface](#só-a-interface) | Node.js e npm |
| Executar todos os serviços | [Docker Compose](#docker-compose) | Docker com Compose |
| Desenvolver a API | [Configuração manual](#configuração-manual) | Java, Maven, Neo4j e PostgreSQL |

Clone o repositório uma vez. Os comandos de cada opção partem da raiz do projeto.

```bash
git clone https://github.com/carlos0ff/VigiaSUS.git
cd VigiaSUS
```

### Só a interface

```bash
cd frontend
npm install
npm start
```

Acesse [localhost:4200](http://localhost:4200). Se a API local estiver indisponível, a interface tenta consultar o DATASUS diretamente. Sem acesso às fontes, ela pode exibir dados de demonstração.

### Docker Compose

```bash
cp .env.example .env
docker compose up --build -d
docker compose ps
```

| Serviço | Endereço |
|---------|----------|
| Frontend | http://localhost:4200 |
| Backend (API) | http://localhost:8080 |
| Neo4j Browser | http://localhost:7474 |
| PostgreSQL | `localhost:5432` |

Use `docker compose logs -f backend` para acompanhar a inicialização da API e `docker compose down` para parar os serviços. As credenciais de exemplo em [`.env.example`](.env.example) destinam-se ao desenvolvimento local.

### Configuração manual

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

Para gerar a versão de produção, execute `npm run build` em `frontend/`. A saída fica em `frontend/dist/frontend/browser/`.


## Arquitetura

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


## API

| Método | Rota | Retorna |
|--------|------|---------|
| `GET` | `/api/dashboard/stats` | Totais de estabelecimentos e de alertas por severidade |
| `GET` | `/api/estabelecimentos/{codigoCnes}` | Dados do CNES, estoque, gastos federais, situação no TCU e alertas |

```bash
curl http://localhost:8080/api/dashboard/stats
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


## Bases de dados

As fontes marcadas com ✅ já são consultadas pelo VigiaSUS. As demais estão mapeadas para possíveis integrações.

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


## Roadmap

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


## Como contribuir

1. Faça um fork e crie uma branch com `git switch -c feat/minha-melhoria`.
2. Faça commits pequenos, no padrão [Conventional Commits](https://www.conventionalcommits.org/pt-br/) (`feat:`, `fix:`, `docs:`...)
3. Abra um pull request para `main` explicando o que mudou e como testar

Encontrou um bug ou tem uma ideia? Abra uma [issue](https://github.com/carlos0ff/VigiaSUS/issues).


## Aviso legal

O VigiaSUS é uma ferramenta de transparência e vigilância cívica em saúde pública. Os dados exibidos vêm de fontes governamentais abertas.

Os padrões identificados indicam relações entre entidades e **não constituem prova de irregularidade**. O uso segue a Lei 12.527/2011 (LAI) e a Lei 13.709/2018 (LGPD), no tratamento de dados de interesse público.


## Autor

| [<img src="https://avatars.githubusercontent.com/u/49466705?s=115" width="115" /><br /><sub>@carlos0ff</sub>](https://github.com/carlos0ff) |
|:-:|

## Contribuidores

| [<img src="https://avatars.githubusercontent.com/u/162178437?s=115" width="115" /><br /><sub>@Samuel-David-Oficial</sub>](https://github.com/Samuel-David-Oficial) | [<img src="https://avatars.githubusercontent.com/u/162184671?s=115" width="115" /><br /><sub>@alexandretoscano23</sub>](https://github.com/alexandretoscano23) | [<img src="https://avatars.githubusercontent.com/u/322829171?s=115" width="115" /><br /><sub>@NatanTheMan</sub>](https://github.com/NatanTheMan) |
|:-:|:-:|:-:|

## Licença

Distribuído sob a licença [AGPL-3.0](LICENSE).
