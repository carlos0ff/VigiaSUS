# VigiaSUS — Atalhos de desenvolvimento
# Uso: make <comando>

.PHONY: help dev frontend backend db db-stop full full-down build logs clean test test-backend test-frontend

help:
	@echo ""
	@echo "  VigiaSUS — Comandos disponíveis"
	@echo ""
	@echo "  Desenvolvimento"
	@echo "  ─────────────────────────────────────────────"
	@echo "  make frontend     Só o frontend (sem backend)"
	@echo "  make backend      Backend + bancos via Docker"
	@echo "  make dev          Frontend + backend (stack local)"
	@echo ""
	@echo "  Docker Compose (stack completa)"
	@echo "  ─────────────────────────────────────────────"
	@echo "  make full         Sobe tudo com Docker Compose"
	@echo "  make full-down    Para e remove os containers"
	@echo "  make logs         Acompanha os logs em tempo real"
	@echo ""
	@echo "  Testes"
	@echo "  ─────────────────────────────────────────────"
	@echo "  make test         Backend + frontend"
	@echo "  make test-backend Testes do backend (Maven)"
	@echo "  make test-frontend Testes de componente (vitest)"
	@echo ""
	@echo "  Utilitários"
	@echo "  ─────────────────────────────────────────────"
	@echo "  make build        Build de produção do frontend"
	@echo "  make db           Sobe só Neo4j + PostgreSQL"
	@echo "  make db-stop      Para os bancos"
	@echo "  make clean        Remove volumes Docker do projeto"
	@echo ""

# ── Frontend standalone (dados mock, sem backend) ───────────
frontend:
	cd frontend && npm install && npm start

# ── Só os bancos (para rodar backend local) ─────────────────
db:
	docker run -d --name vigisus-neo4j \
	  -e NEO4J_AUTH=neo4j/vigisus123 \
	  -e 'NEO4J_PLUGINS=["apoc"]' \
	  -p 7474:7474 -p 7687:7687 \
	  neo4j:5 2>/dev/null || docker start vigisus-neo4j
	docker run -d --name vigisus-pg \
	  -e POSTGRES_DB=vigisus \
	  -e POSTGRES_USER=vigisus \
	  -e POSTGRES_PASSWORD=vigisus123 \
	  -p 5432:5432 \
	  postgres:16 2>/dev/null || docker start vigisus-pg
	@echo "Bancos prontos — Neo4j: http://localhost:7474 | PG: localhost:5432"

db-stop:
	docker stop vigisus-neo4j vigisus-pg 2>/dev/null || true

# ── Backend local (requer bancos rodando) ───────────────────
backend: db
	cd backend && ./mvnw spring-boot:run

# ── Frontend + backend (stack local completa) ───────────────
dev:
	@echo "Inicie 'make backend' em um terminal e 'make frontend' em outro."
	@echo "Ou use 'make full' para Docker Compose."

# ── Docker Compose — stack completa ─────────────────────────
full:
	docker compose up --build

full-d:
	docker compose up --build -d
	@echo ""
	@echo "  Serviços:"
	@echo "  Frontend  → http://localhost:4200"
	@echo "  Backend   → http://localhost:8080"
	@echo "  Neo4j UI  → http://localhost:7474"
	@echo ""

full-down:
	docker compose down

logs:
	docker compose logs -f

# ── Testes ───────────────────────────────────────────────────
test: test-backend test-frontend

# ApplicationTests fica de fora: sobe o contexto inteiro e exige PostgreSQL e
# Neo4j no ar. Os demais rodam sem nenhuma dependência externa.
test-backend:
	cd backend && ./mvnw test -Dtest='!ApplicationTests' -DfailIfNoTests=false

test-frontend:
	cd frontend && npx ng test --watch=false

# ── Build de produção ────────────────────────────────────────
build:
	cd frontend && npm install && npm run build
	@echo "Output: frontend/dist/frontend/browser/"

# ── Limpeza total (volumes incluídos) ───────────────────────
clean:
	docker compose down -v
	docker rm -f vigisus-neo4j vigisus-pg 2>/dev/null || true
