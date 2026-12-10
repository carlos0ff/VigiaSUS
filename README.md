<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="./.github/vigiasus-banner-dark.png">
    <img src="./.github/vigiasus-banner.png" alt="VigiaSUS: detecção de irregularidades no SUS com grafos, feito com Java 17, Spring Boot 3, Neo4j 5, Angular 21, TypeScript e Docker">
  </picture>
</p>

<p align="center">
  <img src="https://img.shields.io/static/v1?label=Linguagem&message=Java&style=for-the-badge&color=000000&labelColor=1f2328&logo=openjdk" alt="Linguagem: Java">
  <a href="https://angular.io/"><img src="https://img.shields.io/static/v1?label=Angular&message=21&style=for-the-badge&color=000000&labelColor=1f2328&logo=angular" alt="Angular 21"></a>
  <a href="https://spring.io/"><img src="https://img.shields.io/static/v1?label=Spring%20Boot&message=3&style=for-the-badge&color=000000&labelColor=1f2328&logo=springboot" alt="Spring Boot 3"></a>
  <a href="https://neo4j.com/"><img src="https://img.shields.io/static/v1?label=Neo4j&message=5&style=for-the-badge&color=000000&labelColor=1f2328&logo=neo4j" alt="Neo4j 5"></a>
</p>

<p align="center">
  <a href="https://github.com/carlos0ff/VigiaSUS/stargazers"><img src="https://img.shields.io/github/stars/carlos0ff/VigiaSUS?style=for-the-badge&color=000000&labelColor=1f2328&label=STARS&logo=github" alt="Stars"></a>
  <a href="https://github.com/carlos0ff/VigiaSUS/network/members"><img src="https://img.shields.io/github/forks/carlos0ff/VigiaSUS?style=for-the-badge&color=000000&labelColor=1f2328&label=FORKS&logo=git" alt="Forks"></a>
  <a href="https://github.com/carlos0ff/VigiaSUS/issues"><img src="https://img.shields.io/github/issues/carlos0ff/VigiaSUS?style=for-the-badge&color=000000&labelColor=1f2328&label=ISSUES&logo=github" alt="Issues"></a>
  <a href="./LICENSE"><img src="https://img.shields.io/static/v1?label=LICENSE&message=AGPL-3.0&style=for-the-badge&color=000000&labelColor=1f2328&logo=opensourceinitiative" alt="Licença: AGPL-3.0"></a>
</p>

# VigiaSUS — Vigilância de Irregularidades no SUS

> Sistema de cruzamento de ~40 bases públicas do SUS para detecção de desvios, superfaturamento e lavagem de dinheiro em saúde pública brasileira.

---

## O que é

O Brasil destina **R$ 244 bilhões/ano ao SUS**. Estimativas do TCU e da CGU indicam que mais de **R$ 20 bilhões são desviados anualmente** via superfaturamento, empresas fantasma e fraudes em AIH.

O problema não é falta de dado — é que os dados estão dispersos em ~40 bases governamentais sem cruzamento entre si.

O VigiaSUS conecta essas bases em um **grafo de conhecimento** interativo: cada hospital, repasse, CNPJ e medicamento vira um nó; cada relação suspeita vira uma aresta vermelha. O que portais isolados ocultam, o grafo revela.

**TCC — Ciência da Computação** (em desenvolvimento 🙏)

---

## Demo rápida

O frontend funciona **sem backend** usando dados mock realistas:

```bash
git clone https://github.com/carlos0ff/vigiasus.git
cd vigiasus/frontend
npm install
npm start
# Acesse http://localhost:4200
```

---

## Pré-requisitos

| Ferramenta   | Versão mínima | Necessário para          |
|--------------|---------------|--------------------------|
| Node.js      | 22+           | Frontend                 |
| npm          | 10+           | Frontend                 |
| Java         | 21            | Backend                  |
| Maven        | 3.9+          | Backend (ou use `mvnw`)  |
| Neo4j        | 5+            | Backend — grafo          |
| PostgreSQL   | 16+           | Backend — staging / ETL  |
| Docker       | 24+           | Stack completa (opcional)|

---

## Rodando o projeto

### Modo 1 — Frontend standalone (recomendado para começar)

Não precisa de Java, Neo4j nem PostgreSQL. O frontend já vem com dados mock que simulam irregularidades reais.

```bash
cd frontend
npm install
npm start
```

Acesse **http://localhost:4200**

O que você vai ver:
- **Dashboard** — KPIs nacionais de desvio, alertas ativos, gráfico orçamento × desviado
- **Grafo interativo** — nós verdes (entidades legítimas) e nós vermelhos (empresas suspeitas/offshore)
- **Aba Investimentos** — orçado × executado × desviado por ano (2020–2024)
- **Aba Desvios** — alertas com severidade, fluxo de lavagem reconstruído
- **APIs ao vivo** — se tiver internet, o grafo busca dados reais do DATASUS automaticamente

#### APIs do governo integradas (sem autenticação)

Base: `https://apidadosabertos.saude.gov.br`
O proxy do Angular dev-server elimina restrições de CORS em desenvolvimento.

| API | Endpoint | Uso |
|-----|----------|-----|
| CNES — Estabelecimentos | `GET /cnes/estabelecimentos/{codigo_cnes}` | Nome, tipo, gestão, UF, CNPJ do estabelecimento |
| DAF — Estoque BNAFAR-HORUS | `GET /daf/estoque-medicamentos-bnafar-horus?codigo_cnes={id}` | Medicamentos por programa, quantidade e validade |

> Para testar com dados reais, busque pelo CNES `2078015` (Hospital das Clínicas da FMUSP).

---

### Modo 2 — Backend + Bancos (stack completa)

#### 2.1 Subindo os bancos com Docker

```bash
# Neo4j — banco de grafo (porta 7687 + UI na 7474)
docker run -d --name vigisus-neo4j \
  -e NEO4J_AUTH=neo4j/vigisus123 \
  -e NEO4J_PLUGINS='["apoc"]' \
  -p 7474:7474 -p 7687:7687 \
  neo4j:5

# PostgreSQL — staging e histórico (porta 5432)
docker run -d --name vigisus-pg \
  -e POSTGRES_DB=vigisus \
  -e POSTGRES_USER=vigisus \
  -e POSTGRES_PASSWORD=vigisus123 \
  -p 5432:5432 \
  postgres:16
```

#### 2.2 Configurando o backend

Edite `backend/src/main/resources/application.properties`:

```properties
# Neo4j
spring.neo4j.uri=bolt://localhost:7687
spring.neo4j.authentication.username=neo4j
spring.neo4j.authentication.password=vigisus123

# PostgreSQL
spring.datasource.url=jdbc:postgresql://localhost:5432/vigisus
spring.datasource.username=vigisus
spring.datasource.password=vigisus123

# Servidor
server.port=8080
```

#### 2.3 Rodando o backend

```bash
cd backend

# Com Maven instalado:
mvn spring-boot:run

# Ou com o wrapper incluso (não precisa de Maven):
./mvnw spring-boot:run
```

API disponível em **http://localhost:8080**

#### 2.4 Rodando o frontend apontando para o backend

```bash
cd frontend
npm start
# O proxy.conf.json já redireciona /api/* para http://localhost:8080
```

---

### Modo 3 — Docker Compose (stack completa de uma vez)

```bash
# Na raiz do projeto:
docker compose up --build

# Para rodar em background:
docker compose up --build -d

# Para parar:
docker compose down
```

| Serviço     | URL                        |
|-------------|----------------------------|
| Frontend    | http://localhost:4200       |
| Backend API | http://localhost:8080       |
| Neo4j UI    | http://localhost:7474       |
| PostgreSQL  | localhost:5432              |

> **Credenciais padrão Neo4j:** `neo4j` / `vigisus123`
> **Credenciais padrão PostgreSQL:** `vigisus` / `vigisus123`

---

### Build de produção (frontend)

```bash
cd frontend
npm run build
# Output em: frontend/dist/frontend/browser/
```

---

## Deploy em VPS (demo pública)

A demo em **https://carlos0ff.dev/demo/vigiasus/** roda num VPS Ubuntu 24.04 com Docker, a partir dos arquivos em [`deploy/vps/`](deploy/vps/):

| Arquivo | Função |
|---------|--------|
| [`docker-compose.yml`](deploy/vps/docker-compose.yml) | Stack da demo: `postgres`, `neo4j`, `backend`, `intelligence`, `frontend` |
| [`.env.example`](deploy/vps/.env.example) | Variáveis obrigatórias (senhas e chave do serviço `intelligence`) |

Como funciona:

- **As imagens são montadas na máquina de desenvolvimento**, não no VPS (o servidor tem 1 vCPU; o build lá seria lento demais). O compose usa as tags `vigiasus-demo-backend:latest`, `vigiasus-demo-intelligence:latest` e `vigiasus-demo-frontend:latest`.
- **Só o frontend expõe porta**, e apenas em `127.0.0.1:3360`. O nginx do host encaminha `/demo/vigiasus/` para ele; o nginx interno do frontend repassa `/api/` ao backend.
- **Ingestões agendadas e o agente ficam desligados** (`VIGISUS_AGENDAMENTO_CRON: "-"`, `VIGISUS_AGENTE_HABILITADO: "false"`). Os dados são uma cópia do ambiente local.
- Há limites de memória por container (`mem_limit`) para caber num VPS pequeno.

> O serviço `intelligence` e as rotas `/api/intelligence/` do nginx do frontend usados na demo ainda não estão neste repositório.

### 1. Montar as imagens (máquina de desenvolvimento)

O frontend precisa ser gerado com `base href` igual ao caminho público:

```bash
# Backend
docker build -t vigiasus-demo-backend:latest ./backend

# Frontend com base href da demo
# (o Dockerfile do frontend deve rodar: ng build --base-href /demo/vigiasus/)
docker build -t vigiasus-demo-frontend:latest ./frontend

# Intelligence (fora deste repositório)
# docker build -t vigiasus-demo-intelligence:latest <caminho-do-intelligence>
```

### 2. Enviar as imagens e o compose para o VPS

```bash
VPS=root@<ip-do-vps>

docker save vigiasus-demo-backend:latest vigiasus-demo-intelligence:latest vigiasus-demo-frontend:latest \
  | gzip | ssh $VPS 'gunzip | docker load'

ssh $VPS 'mkdir -p /opt/vigiasus-demo && chmod 700 /opt/vigiasus-demo'
scp deploy/vps/docker-compose.yml deploy/vps/.env.example $VPS:/opt/vigiasus-demo/
```

### 3. Configurar o `.env` no VPS

```bash
ssh $VPS
cd /opt/vigiasus-demo
cp .env.example .env
nano .env        # preencha PG_PASSWORD, NEO4J_PASSWORD, INTELLIGENCE_KEY...
chmod 600 .env
```

O `.env` real **nunca** vai para o git.

### 4. Subir a stack e carregar os dados

```bash
cd /opt/vigiasus-demo
docker compose up -d
docker compose ps

# Restaurar o Postgres a partir de um dump gerado localmente (pg_dump -Fc)
docker compose exec -T postgres pg_restore -U vigisus -d vigisus --clean --if-exists < vigisus.dump
```

Teste local no servidor: `curl -I http://127.0.0.1:3360/`.

### 5. nginx do host

Dentro do `server { ... }` do domínio (ex.: `/etc/nginx/sites-available/carlos0ff.dev`):

```nginx
# VigiaSUS — demonstração pública (frontend em 127.0.0.1:3360)
location = /demo/vigiasus {
    return 301 /demo/vigiasus/;
}

# API só para leitura: visitantes não alteram dados nem disparam consultas às fontes.
location ^~ /demo/vigiasus/api/ {
    limit_except GET HEAD { deny all; }
    proxy_pass http://127.0.0.1:3360/api/;
    proxy_http_version 1.1;
    proxy_set_header Host $host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $scheme;
    proxy_read_timeout 120s;
}

location ^~ /demo/vigiasus/ {
    proxy_pass http://127.0.0.1:3360/;
    proxy_http_version 1.1;
    proxy_set_header Host $host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $scheme;
}
```

```bash
nginx -t && systemctl reload nginx
```

### Atualizar a demo

Repita os passos 1 e 2 (novas imagens) e, no VPS:

```bash
cd /opt/vigiasus-demo
docker compose up -d        # recria só os containers cuja imagem mudou
docker image prune -f       # remove imagens antigas
```

---

## Bases de dados integradas (~40)

### Saúde — Cadastros e Infraestrutura
| Base | Descrição |
|------|-----------|
| CNES | Cadastro Nacional de Estabelecimentos de Saúde (338k unidades) |
| SIGTAP | Tabela de Procedimentos, Medicamentos e OPM do SUS |
| CADSUS | Cadastro de Usuários do SUS / Cartão Nacional de Saúde |
| ANS | Operadoras e planos de saúde suplementar |
| CFM / CRM | Registro de médicos ativos por estado |
| CRF | Registro de farmacêuticos |
| RIPSA | Rede Interagencial de Informações para a Saúde |

### Saúde — Epidemiologia e Mortalidade
| Base | Descrição |
|------|-----------|
| SINAN | Agravos de Notificação (200M+ notificações) |
| SIM | Mortalidade — declarações de óbito desde 1979 |
| SINASC | Nascidos Vivos (100M+ DNs) |
| PNI | Programa Nacional de Imunizações |
| PNS | Pesquisa Nacional de Saúde (IBGE) |

### Saúde — Internações e Procedimentos
| Base | Descrição |
|------|-----------|
| SIHSUS | Internações Hospitalares (1,2 bilhão de AIHs) |
| SIA/SUS | Sistema de Informações Ambulatoriais |
| SIPAC | Produção Ambulatorial e Cobrança |

### Saúde — Medicamentos e Assistência Farmacêutica
| Base | Descrição |
|------|-----------|
| BNAFAR-HORUS | Estoque e dispensação — Farmácia Popular / CEAF |
| RENAME | Relação Nacional de Medicamentos Essenciais |
| CMED/ANVISA | Preços de referência de medicamentos |
| DAF/SCTIE | Compras centralizadas pelo Ministério da Saúde |
| SCTIE | Insumos estratégicos e hemoderivados |

### Saúde — Financiamento
| Base | Descrição |
|------|-----------|
| FNS | Fundo Nacional de Saúde — transferências fundo a fundo |
| SIOPS | Orçamentos Públicos em Saúde por ente federativo |
| RREO | Relatórios de Execução Orçamentária (Tesouro Nacional) |
| API DATASUS | Dados abertos — Ministério da Saúde |

### Transparência — Contratos e Licitações
| Base | Descrição |
|------|-----------|
| COMPRASNET / PNCP | Contratos públicos federais — preço, fornecedor, objeto |
| Portal da Transparência | Repasses, convênios e obras (CGU) |
| SIGA/AGU | Acordos e termos de ajustamento |
| SAGRES | Contratos estaduais e municipais |

### Transparência — Empresas Suspeitas
| Base | Descrição |
|------|-----------|
| Receita Federal — CNPJ | Abertura, sócios, natureza jurídica, situação |
| RAIS (MTE) | Vínculos empregatícios declarados por empresa |
| CEIS | Cadastro de Empresas Inidôneas e Suspensas (CGU) |
| CNEP | Cadastro de Empresas Punidas (CGU) |
| BNDES | Financiamentos e beneficiários em saúde |
| Diário Oficial da União | Sanções, contratos e dispensas publicadas |

### Transparência — Controle e Auditoria
| Base | Descrição |
|------|-----------|
| TCU | Acórdãos e representações em saúde |
| CGU | Relatórios de fiscalização e obras paradas |
| MP/PGR | Operações e denúncias abertas (dados públicos) |

### Contexto Socioeconômico
| Base | Descrição |
|------|-----------|
| IBGE | Censo, IDH municipal, PIB per capita |
| IDHM / Atlas Brasil | Desenvolvimento humano por município |
| PNSB | Saneamento básico — correlação com indicadores de saúde |

---

## Arquitetura

```
┌─────────────────────────────────────────────────────────┐
│  FONTES (~40 bases)                                     │
│  CNES · SIHSUS · SINAN · FNS · BNAFAR · COMPRASNET ... │
└───────────────────┬─────────────────────────────────────┘
                    │ ETL / pipelines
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

---

## Funcionalidades implementadas

- [x] Grafo interativo com Cytoscape.js — nós coloridos por tipo, arestas direcionais
- [x] Nós vermelhos para empresas suspeitas (diamond) e contas offshore (pentagon)
- [x] Arestas laranja/vermelho para contratos suspeitos e fluxos de lavagem
- [x] Dashboard com KPIs nacionais de desvio (orçado × desviado)
- [x] Aba **Investimentos** — barras anuais orçado × executado × desviado
- [x] Aba **Desvios** — alertas por severidade + fluxo de lavagem visual
- [x] Integração ao vivo com CNES + BNAFAR-HORUS (DATASUS)
- [x] Modo mock completo (funciona offline)
- [ ] ETL automatizado das 40 bases
- [ ] Algoritmos de detecção de comunidades (Neo4j GDS)
- [ ] Cruzamento CNPJ × RAIS × COMPRASNET
- [ ] Exportação de relatórios para CGU / TCU

---

## Aviso legal

VigiaSUS é uma ferramenta de transparência e vigilância cívica em saúde pública.
Os dados exibidos são provenientes de fontes governamentais abertas.
Padrões identificados indicam relações entre entidades — **não constituem prova de irregularidade**.
Uso em conformidade com a Lei 12.527/2011 (LAI) e Lei 13.709/2018 (LGPD — processamento de interesse público).

---

## Autor 👨‍💻

| [<img src="https://avatars.githubusercontent.com/u/49466705?s=115" width="115" /><br /><sub>@carlos0ff</sub>](https://github.com/carlos0ff) |
|:-:|

## Contribuidores 🖖

| [<img src="https://avatars.githubusercontent.com/u/162178437?s=115" width="115" /><br /><sub>@Samuel-David-Oficial</sub>](https://github.com/Samuel-David-Oficial) | [<img src="https://avatars.githubusercontent.com/u/162184671?s=115" width="115" /><br /><sub>@alexandretoscano23</sub>](https://github.com/alexandretoscano23) | [<img src="https://avatars.githubusercontent.com/u/322829171?s=115" width="115" /><br /><sub>@NatanTheMan</sub>](https://github.com/NatanTheMan) |
|:-:|:-:|:-:|

## Licença

[AGPL-3.0](LICENSE) — código aberto, dado público é bem público.


