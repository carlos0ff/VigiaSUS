# Infraestrutura

---

## Docker Compose

**Arquivo:** `docker-compose.yml`  
**Requisito:** Docker 24+ com Docker Compose V2

### Serviços

```
┌─────────────────────────────────────────────────────────┐
│                    docker-compose                       │
│                                                         │
│  frontend (Nginx:1.27) ←── :4200                        │
│       │ depende de backend (healthy)                    │
│                                                         │
│  backend (JRE:21-alpine) ←── :8080                      │
│       │ depende de neo4j e postgres (healthy)           │
│                                                         │
│  postgres:16-alpine ←── :5432                           │
│  neo4j:5           ←── :7474 (UI), :7687 (Bolt)        │
└─────────────────────────────────────────────────────────┘
```

#### `postgres`

| Propriedade | Valor |
|-------------|-------|
| Imagem | `postgres:16-alpine` |
| DB | `vigisus` |
| Usuário | `vigisus` |
| Senha | `vigisus123` |
| Porta | `5432` |
| Volume | `pg_data:/var/lib/postgresql/data` |
| Healthcheck | `pg_isready -U vigisus` |

#### `neo4j`

| Propriedade | Valor |
|-------------|-------|
| Imagem | `neo4j:5` |
| Usuário | `neo4j` |
| Senha | `vigisus123` |
| Porta HTTP (browser) | `7474` |
| Porta Bolt | `7687` |
| Volume | `neo4j_data:/data` |
| Plugin | APOC |
| Init scripts | `./backend/src/main/resources/cypher/*` |
| Healthcheck | `wget -q http://localhost:7474` |

#### `backend`

| Propriedade | Valor |
|-------------|-------|
| Build | `./backend/Dockerfile` |
| Porta | `8080` |
| Depende de | `postgres` (healthy), `neo4j` (healthy) |
| Env vars | `NEO4J_URI`, `PG_URL`, `PG_USER`, `PG_PASSWORD`, `TRANSPARENCIA_API_KEY` |

#### `frontend`

| Propriedade | Valor |
|-------------|-------|
| Build | `./frontend/Dockerfile` |
| Porta | `4200:80` |
| Depende de | `backend` (healthy) |

---

## Dockerfiles

### Backend (Multi-stage)

```dockerfile
# Stage 1: build
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline -q    # cache de deps
COPY src/ src/
RUN mvn package -DskipTests -q

# Stage 2: runtime
FROM eclipse-temurin:21-jre-alpine
RUN adduser -D vigisus
USER vigisus
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```

**Tamanho final estimado:** ~200MB (JRE alpine)

### Frontend (Multi-stage)

```dockerfile
# Stage 1: build Angular
FROM node:22-alpine AS build
WORKDIR /app
COPY package*.json .
RUN npm ci --prefer-offline
COPY . .
RUN npx ng build --configuration production

# Stage 2: serve com Nginx
FROM nginx:1.27-alpine
COPY --from=build /app/dist/frontend/browser /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
```

**Tamanho final estimado:** ~30MB (nginx alpine + assets estáticos)

---

## Nginx (`frontend/nginx.conf`)

```nginx
server {
  listen 80;
  root /usr/share/nginx/html;
  index index.html;

  # SPA: redireciona rotas Angular para index.html
  location / {
    try_files $uri $uri/ /index.html;
  }

  # index.html sem cache heurístico: o navegador confere a cada acesso e vê
  # o build novo logo após o deploy (304 quando não mudou)
  location = /index.html {
    add_header Cache-Control "no-cache";
  }

  # Proxy para DATASUS (elimina CORS no browser)
  location /api-gov/ {
    proxy_pass https://apidadosabertos.saude.gov.br/;
    proxy_set_header Host apidadosabertos.saude.gov.br;
    add_header Access-Control-Allow-Origin *;
  }

  # Proxy para backend Spring Boot
  location /api/ {
    proxy_pass http://backend:8080/;
    proxy_set_header Host $host;
    proxy_set_header X-Real-IP $remote_addr;
  }

  # Cache de assets estáticos (1 ano)
  location ~* \.(js|css|png|ico|woff|woff2)$ {
    expires 1y;
    add_header Cache-Control "public, immutable";
  }
}
```

---

## Bancos de Dados

### PostgreSQL — Schema

Gerenciado automaticamente pelo Hibernate (`spring.jpa.hibernate.ddl-auto=update`).

```sql
-- Estabelecimentos (cache de dados CNES)
CREATE TABLE estabelecimentos (
  id                   SERIAL PRIMARY KEY,
  codigo_cnes          VARCHAR(20)  UNIQUE NOT NULL,
  nome_fantasia        VARCHAR(255),
  nome_razao_social    VARCHAR(255),
  numero_cnpj          VARCHAR(20),
  tipo_gestao          VARCHAR(2),
  codigo_tipo_unidade  INTEGER,
  codigo_uf            INTEGER,
  codigo_municipio     INTEGER,
  endereco             VARCHAR(500),
  telefone             VARCHAR(50),
  atendimento_sus      VARCHAR(10),
  natureza_juridica    VARCHAR(255),
  data_atualizacao_cnes VARCHAR(20),
  sincronizado_em      TIMESTAMP NOT NULL
);

-- Alertas detectados pelo AlertaDetector
CREATE TABLE alertas (
  id                   SERIAL PRIMARY KEY,
  estabelecimento_id   INTEGER NOT NULL REFERENCES estabelecimentos(id),
  severidade           VARCHAR(10)  NOT NULL,  -- alto|medio|baixo
  tipo                 VARCHAR(50)  NOT NULL,
  titulo               VARCHAR(255) NOT NULL,
  detalhe              VARCHAR(1000),
  valor_estimado       VARCHAR(50),
  criado_em            TIMESTAMP NOT NULL
);

-- Medicamentos BNAFAR-HORUS por estabelecimento
CREATE TABLE itens_estoque (
  id                      SERIAL PRIMARY KEY,
  estabelecimento_id      INTEGER NOT NULL REFERENCES estabelecimentos(id),
  codigo_catmat           VARCHAR(50),
  descricao_produto       VARCHAR(500),
  quantidade_estoque      INTEGER,
  sigla_programa_saude    VARCHAR(100),
  descricao_programa_saude VARCHAR(500),
  sigla_sistema_origem    VARCHAR(100),
  data_posicao_estoque    VARCHAR(50),
  data_validade           VARCHAR(50)
);
```

#### Queries úteis

```sql
-- Estabelecimentos com mais alertas
SELECT e.nome_fantasia, COUNT(a.id) as total_alertas
FROM estabelecimentos e
JOIN alertas a ON a.estabelecimento_id = e.id
GROUP BY e.id ORDER BY total_alertas DESC LIMIT 10;

-- Alertas críticos recentes
SELECT e.codigo_cnes, e.nome_fantasia, a.titulo, a.valor_estimado
FROM alertas a
JOIN estabelecimentos e ON a.estabelecimento_id = e.id
WHERE a.severidade = 'alto'
ORDER BY a.criado_em DESC;

-- Cache expirado (> 6h)
SELECT codigo_cnes, sincronizado_em
FROM estabelecimentos
WHERE sincronizado_em < NOW() - INTERVAL '6 hours';
```

### Neo4j — Grafo

Interface web: http://localhost:7474  
Login: `neo4j` / `vigisus123`

**Modelo de grafo:**

```
(:Estabelecimento {
  codigoCnes, nome, tipoUnidade, uf, municipio, cnpj, atendimentoSus, totalAlertas
})
```

**Queries Cypher úteis:**

```cypher
// Todos os estabelecimentos com alertas críticos
MATCH (e:Estabelecimento)
WHERE e.totalAlertas > 0
RETURN e.codigoCnes, e.nome, e.totalAlertas
ORDER BY e.totalAlertas DESC
LIMIT 20;

// Estabelecimentos do mesmo estado
MATCH (e:Estabelecimento {uf: 'SP'})
RETURN e.codigoCnes, e.nome, e.municipio;

// Verificar CNPJs duplicados (possível fraude)
MATCH (a:Estabelecimento), (b:Estabelecimento)
WHERE a.cnpj = b.cnpj AND a.codigoCnes <> b.codigoCnes
RETURN a.codigoCnes, b.codigoCnes, a.cnpj;
```

---

## Volumes Docker

| Volume | Dados |
|--------|-------|
| `pg_data` | Banco PostgreSQL persistente |
| `neo4j_data` | Banco Neo4j persistente |

---

## Variáveis de Ambiente (`.env`)

```env
# PostgreSQL
PG_DB=vigisus
PG_USER=vigisus
PG_PASSWORD=vigisus123

# Neo4j
NEO4J_USER=neo4j
NEO4J_PASSWORD=vigisus123

# APIs externas
TRANSPARENCIA_API_KEY=sua_chave_aqui
```

Obtenha a chave do Portal da Transparência em:  
https://portaldatransparencia.gov.br/api-de-dados/cadastrar-email

---

## Portas Expostas

| Serviço | Porta | Acesso |
|---------|-------|--------|
| Frontend (Nginx) | `4200` | http://localhost:4200 |
| Backend (Spring Boot) | `8080` | http://localhost:8080 |
| PostgreSQL | `5432` | `psql -h localhost -U vigisus -d vigisus` |
| Neo4j Browser | `7474` | http://localhost:7474 |
| Neo4j Bolt | `7687` | `bolt://localhost:7687` |
