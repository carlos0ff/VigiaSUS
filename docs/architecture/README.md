# Arquitetura do VigiaSUS

## Visão Geral

```
┌───────────────────────────────────────────────────────────────────────┐
│                          Usuário / Navegador                          │
└───────────────────────────────────┬───────────────────────────────────┘
                                    │ HTTP
                        ┌───────────▼──────────┐
                        │   Nginx 1.27-alpine   │
                        │   (porta 4200 / 80)   │
                        │  ┌─────────────────┐  │
                        │  │  Angular SPA    │  │
                        │  │  (dist estático)│  │
                        │  └─────────────────┘  │
                        │  Proxy /api/*      → backend:8080  │
                        │  Proxy /api-gov/*  → DATASUS       │
                        └───────────┬──────────┘
                                    │ REST
                        ┌───────────▼──────────┐
                        │  Spring Boot 3.4.1    │
                        │  (porta 8080)         │
                        └──┬──────────┬─────────┘
                           │          │
              ┌────────────▼─┐   ┌────▼───────────┐
              │ PostgreSQL 16 │   │    Neo4j 5      │
              │ (porta 5432)  │   │  (porta 7687)   │
              └──────────────┘   └─────────────────┘
```

## Fluxo de Dados Principal

```
1. Usuário digita código CNES na interface
2. Angular chama GET /api/estabelecimentos/{codigoCnes}
3. EstabelecimentoService verifica cache PostgreSQL (TTL 6h)
   ├── HIT  → retorna dados persistidos
   └── MISS → orquestra busca nas APIs externas:
              a. DATASUS → dados cadastrais (CNES)
              b. DATASUS → estoque medicamentos (BNAFAR-HORUS)
              c. Transparência → despesas por CNPJ
              d. TCU → situação de idoneidade
4. AlertaDetector analisa 7 tipos de irregularidade
5. Dados persistidos em PostgreSQL + Neo4j
6. AnaliseResponse retornada ao frontend
7. Angular renderiza: grafo Cytoscape, alertas, despesas, estoque
```

## Bancos de Dados

### PostgreSQL — Dados Relacionais

Armazena o estado operacional do sistema:
- **estabelecimentos** — dados CNES normalizados (cache)
- **alertas** — irregularidades detectadas por estabelecimento
- **itens_estoque** — medicamentos BNAFAR por estabelecimento

Hibernate gerencia o schema via `spring.jpa.hibernate.ddl-auto`.

### Neo4j — Grafo de Relacionamentos

Armazena nós `:Estabelecimento` e os relacionamentos entre entidades para análise de rede. Permite detectar padrões de corrupção via traversal de grafo (ex: dois estabelecimentos com mesmo CNPJ, intermediários suspeitos).

O frontend usa Cytoscape.js para visualizar este grafo diretamente no navegador.

## Decisões de Design

| Decisão | Justificativa |
|---------|---------------|
| Cache de 6h no PostgreSQL | APIs públicas têm rate limiting e latência alta; dados do CNES mudam raramente |
| Dual-DB (PostgreSQL + Neo4j) | PostgreSQL para queries relacionais rápidas; Neo4j para análise de rede e detecção de padrões de fraude |
| Standalone Angular components | Menor bundle size, tree-shaking mais eficiente no Angular 17+ |
| Tailwind CSS | Sem dependência de biblioteca de componentes; design system próprio para o tema escuro |
| Multi-stage Docker builds | Imagens finais mínimas: backend ≈ JRE alpine, frontend ≈ nginx alpine |
| Fallback DATASUS direto no frontend | Resiliência: se o backend estiver fora, o frontend ainda consulta o DATASUS via proxy Nginx |

## Módulos Externos Integrados

```
DATASUS API (apidadosabertos.saude.gov.br)
├── /cnes/estabelecimentos/{cnes}        → dados cadastrais
└── /daf/estoque-medicamentos-bnafar-horus → inventário de medicamentos

Portal da Transparência (portaldatransparencia.gov.br)
└── /despesas/por-favorecido             → gastos federais por CNPJ

TCU APF (certidoes.tcu.gov.br)
└── /api/v1/fornecedor/pesquisar         → empresas inidôneas

Dados Abertos Saúde (opendatasus.saude.gov.br)
├── SIOPS (financiamento da saúde)
├── SINAN (agravos de notificação)
├── SIM (mortalidade)
├── SINASC (nascidos vivos)
└── SIH-SUS (internações hospitalares)
```
