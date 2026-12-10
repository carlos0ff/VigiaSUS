# Guia de Desenvolvimento

---

## Pré-requisitos

| Ferramenta | Versão mínima | Verificar |
|-----------|--------------|-----------|
| Java | 17 | `java -version` |
| Maven | 3.9 | `./mvnw -version` (wrapper incluído) |
| Node.js | 22 | `node -v` |
| npm | 10+ | `npm -v` |
| Docker | 24 | `docker -v` |
| Docker Compose | V2 | `docker compose version` |

---

## Configuração Inicial

### 1. Clone e variáveis de ambiente

```bash
git clone <repositório>
cd VigiaSUS

# Crie o arquivo .env na raiz
cp .env.example .env   # se existir, ou crie manualmente
```

Conteúdo mínimo do `.env`:
```env
PG_DB=vigisus
PG_USER=vigisus
PG_PASSWORD=vigisus123
NEO4J_USER=neo4j
NEO4J_PASSWORD=vigisus123
TRANSPARENCIA_API_KEY=sua_chave_aqui
```

### 2. Chave do Portal da Transparência

Acesse https://portaldatransparencia.gov.br/api-de-dados/cadastrar-email  
Cadastre o email e copie a chave para `TRANSPARENCIA_API_KEY`.

---

---

## Testes

```bash
make test            # backend (Maven) + frontend (vitest)
make test-backend    # só os testes de catálogo do backend
make test-frontend   # só os testes de componente do Angular
```

As telas de **Fontes de dados**, **Explorador de dados**, **Monitoramento** e
**Sincronizações** são verificadas por testes de componente que montam o
template real em jsdom com um dublê do serviço, e conferem o DOM resultante:
linhas da tabela, formatação pt-BR dos números, cálculo por habitante, bloco de
procedência, pontos do gráfico, selo de dado preliminar e as mensagens de erro
e de recusa.

No backend, `AvaliadorRegrasTest` cobre a lógica mais delicada da plataforma —
o cálculo de variação, o corte de população e a deduplicação de alertas — com
repositórios dublês, sem precisar de banco.

Os dados dos dublês são cópias de respostas reais da API — o PIB de Aracaju em
2023 com a população efetivamente gravada na ingestão. Números verdadeiros
fazem os testes pegarem erros de formatação e de cálculo que um valor inventado
e redondo esconderia.

---

## Abrir a aplicação no navegador a partir do WSL

Se o Chrome roda no Windows e o projeto no WSL2, `http://localhost:4200` **não
abre** com a configuração padrão. O WSL2 vive em outra pilha de rede, e o
encaminhamento de `localhost` do Windows só alcança portas abertas em
`0.0.0.0` — o `ng serve` escuta em `127.0.0.1`.

Três saídas, da mais segura para a mais exposta.

### A — Rede espelhada (recomendada)

Com o modo espelhado, `127.0.0.1` dentro do WSL é o mesmo `127.0.0.1` do
Windows, e nada precisa ser aberto para a rede local. Exige Windows 11 22H2 ou
superior.

Crie `C:\Users\<seu-usuário>\.wslconfig`:

```ini
[wsl2]
networkingMode=mirrored
```

Depois, no PowerShell:

```powershell
wsl --shutdown
```

Na volta, `make frontend` e `http://localhost:4200` funcionam direto.

### B — Expor só durante a sessão de trabalho

```bash
cd frontend && npx ng serve --host 0.0.0.0
```

O servidor passa a aceitar conexões de **qualquer máquina da rede local**, não
só do Windows. Use apenas em rede confiável e encerre ao terminar. Nunca deixe
assim num café ou numa rede aberta.

### C — IP do WSL, sem depender do encaminhamento

```bash
ip addr show eth0 | grep -oP 'inet \K[\d.]+'
```

Abra `http://<ip>:4200` no Chrome. Ainda exige o `--host 0.0.0.0` da opção B, e
o IP muda a cada reinício do WSL.

> O backend não precisa de nenhum desses ajustes: quem fala com ele é o proxy do
> `ng serve`, que roda dentro do WSL.

---

## Formas de Rodar o Projeto

### Opção A — Somente Frontend (mais rápido)

Ideal para trabalhar na UI sem precisar do backend.  
O Angular usa dados mock e fallback direto para o DATASUS.

```bash
cd frontend
npm install
npm start
# Acesse: http://localhost:4200
```

### Opção B — Frontend + Bancos de Dados + Backend (recomendado para dev)

```bash
# Terminal 1: sobe PostgreSQL e Neo4j
make db
# ou: docker compose up postgres neo4j -d

# Terminal 2: sobe o backend Spring Boot com hot reload
cd backend
./mvnw spring-boot:run

# Terminal 3: sobe o frontend Angular
cd frontend
npm start
```

### Opção C — Stack Completo via Docker Compose

```bash
make full
# ou: docker compose up --build

# Acesse:
# Frontend: http://localhost:4200
# Backend:  http://localhost:8080
# Neo4j UI: http://localhost:7474
```

### Opção D — Build de Produção

```bash
make build
# ou: cd frontend && npm run build
# Saída em: frontend/dist/frontend/browser/
```

---

## Comandos Makefile

```bash
make frontend    # Inicia apenas o frontend (npm start)
make backend     # Inicia backend + bancos via Docker
make dev         # Dica: rode frontend + backend separadamente
make full        # docker compose up --build (stack completo)
make build       # Build de produção do frontend
make db          # Sobe somente PostgreSQL e Neo4j
make db-stop     # Para os bancos de dados
make clean       # Remove volumes Docker (APAGA DADOS)
```

---

## Desenvolvimento Backend

### Hot Reload

`spring-boot-devtools` está configurado. Com `./mvnw spring-boot:run`, mudanças em `.java` são recarregadas automaticamente.

### Testar endpoints manualmente

```bash
# Health check
curl http://localhost:8080/api/dashboard/stats

# Analisar estabelecimento (busca no DATASUS + persiste localmente)
curl http://localhost:8080/api/estabelecimentos/2078015

# Com formatação JSON (requer jq)
curl -s http://localhost:8080/api/estabelecimentos/2078015 | jq .
```

### Conectar ao PostgreSQL

```bash
# Via psql (local)
psql -h localhost -U vigisus -d vigisus

# Via Docker
docker exec -it $(docker ps -qf name=postgres) psql -U vigisus -d vigisus
```

### Conectar ao Neo4j

Browser: http://localhost:7474  
Credenciais: `neo4j` / `vigisus123`

```cypher
// Ver todos os nós
MATCH (n) RETURN n LIMIT 25;

// Limpar o banco (cuidado)
MATCH (n) DETACH DELETE n;
```

### Rodar testes

```bash
cd backend
./mvnw test
```

---

## Desenvolvimento Frontend

### Estrutura de um novo componente

```bash
cd frontend

# Criar componente standalone manualmente:
# frontend/src/app/components/meu-componente/meu-componente.ts
```

Template de componente standalone:
```typescript
import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';

@Component({
  selector: 'app-meu-componente',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="p-4">
      <h2 class="text-[var(--accent)]">Meu Componente</h2>
    </div>
  `
})
export class MeuComponente {}
```

### Adicionar nova rota

Em `app.routes.ts`:
```typescript
{
  path: 'minha-rota',
  loadComponent: () =>
    import('./components/meu-componente/meu-componente')
      .then(m => m.MeuComponente)
}
```

### Adicionar nova rota ao sidebar

Em `app-shell.ts`, adicione ao array de `navItems`:
```typescript
{ icon: '...svg...', label: 'Minha Funcionalidade', route: '/app/minha-rota' }
```

### Rodar testes frontend

```bash
cd frontend
npm test
```

---

## Adicionando Novas Integrações de API

### 1. Criar o client (backend)

```
backend/src/main/java/com/saude/vigisus/client/nova-api/
├── NovaApiClient.java
└── NovaApiResponse.java (record)
```

```java
@Component
public class NovaApiClient {

    private final RestClient restClient;

    public NovaApiClient(@Qualifier("novaApiRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public Optional<NovaApiResponse> buscar(String parametro) {
        try {
            return Optional.ofNullable(
                restClient.get()
                    .uri("/endpoint/{param}", parametro)
                    .retrieve()
                    .body(NovaApiResponse.class)
            );
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
```

### 2. Registrar o RestClient em `AppConfig.java`

```java
@Bean("novaApiRestClient")
public RestClient novaApiRestClient() {
    return RestClient.builder()
        .baseUrl("https://api.exemplo.gov.br")
        .build();
}
```

### 3. Injetar no `EstabelecimentoService`

```java
private final NovaApiClient novaApiClient;

// No método analisar():
var dadosNovos = novaApiClient.buscar(codigoCnes);
```

### 4. Adicionar regra no `AlertaDetector`

```java
private Optional<Alerta> detectarNovaRegra(Estabelecimento estab, NovaApiResponse dados) {
    if (/* condição */) {
        return Optional.of(new Alerta(estab, "medio", "nova-regra",
            "Título do alerta", "Detalhe explicando o problema", null));
    }
    return Optional.empty();
}
```

### 5. Expor no DTO (se necessário)

Adicionar campo em `AnaliseResponse.java` e no model TypeScript `api.models.ts`.

---

## Variáveis de Ambiente por Contexto

### Desenvolvimento local (`application.properties`)

```properties
spring.datasource.url=jdbc:postgresql://localhost:5432/vigisus
spring.datasource.username=vigisus
spring.datasource.password=vigisus123
spring.neo4j.uri=bolt://localhost:7687
spring.neo4j.authentication.username=neo4j
spring.neo4j.authentication.password=vigisus123
```

### Docker Compose (injetadas via `docker-compose.yml`)

```yaml
environment:
  NEO4J_URI: bolt://neo4j:7687
  PG_URL: jdbc:postgresql://postgres:5432/vigisus
  PG_USER: ${PG_USER}
  PG_PASSWORD: ${PG_PASSWORD}
  TRANSPARENCIA_API_KEY: ${TRANSPARENCIA_API_KEY}
```

---

## Troubleshooting

### Backend não conecta ao PostgreSQL

```bash
# Verificar se o container está rodando e saudável
docker compose ps

# Ver logs do PostgreSQL
docker compose logs postgres

# Testar conexão manual
docker exec -it <postgres_container> pg_isready -U vigisus
```

### Backend não conecta ao Neo4j

```bash
# Verificar health
docker compose logs neo4j

# Testar endpoint HTTP do Neo4j
curl http://localhost:7474
```

### DATASUS retorna 403 / timeout

A API pública do DATASUS pode ter instabilidades. O sistema foi projetado para ser resiliente:
- `DatasusClient` captura exceções e retorna `Optional.empty()`
- Frontend faz fallback para dados mock

### Chave da Transparência inválida

O `TransparenciaClient` registra o erro em log mas não quebra o fluxo. A análise continua sem dados de despesas.

### Frontend não carrega dados do backend

Verificar se o backend está respondendo:
```bash
curl http://localhost:8080/api/dashboard/stats
```

Se o backend estiver fora, o `AnalysisComponent` usa fallback automático para DATASUS direto.

---

## Convenções de Código

### Backend (Java)

- Entidades JPA em `domain/`
- DTOs como Java `record`
- Clientes externos em `client/{api-name}/`
- `@JsonIgnoreProperties(ignoreUnknown = true)` em todos os DTOs de API externa
- Retornar `Optional` em vez de `null` nos clients

### Frontend (Angular)

- Componentes standalone — sem `NgModule`
- Signals para estado local (Angular 17+)
- `Observable` para dados assíncronos — nunca `Promise` diretamente
- Erros de HTTP retornam `of(null)` via `catchError` — nunca propagam para a UI sem tratamento
- CSS: variáveis `var(--accent)`, `var(--bg)` etc. — nunca cores hardcoded
