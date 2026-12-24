# VigiaSUS — Documentação Técnica

Sistema de vigilância para detecção de irregularidades, fraudes e desvios no Sistema Único de Saúde (SUS).

## Índice

| Documento | Descrição |
|-----------|-----------|
| [Arquitetura](architecture/README.md) | Visão geral do sistema, fluxo de dados e decisões de design |
| [Fontes de dados](fontes/README.md) | Catálogo das bases públicas e framework de ingestão |
| [Indicadores](indicadores/README.md) | Modelo de indicadores e Explorador de Dados |
| [Monitoramento](monitoramento/README.md) | Regras de alerta, análise de variação e histórico de ingestões |
| [Relatórios](relatorios/README.md) | Recortes salvos e exportação em CSV, XLSX e PDF |
| [Expansão](expansao/README.md) | CNES, SICONFI, taxa por N habitantes, agendamento e robustez da ingestão |
| [Mapa nacional](mapa/README.md) | Mapa interativo com a malha do IBGE e camadas por município |
| [Backend](backend/README.md) | Spring Boot: controllers, serviços, entidades, clientes externos |
| [Frontend](frontend/README.md) | Angular 21: componentes, serviços, modelos e roteamento |
| [API](api/README.md) | Referência completa de endpoints REST |
| [Infraestrutura](infrastructure/README.md) | Docker, PostgreSQL, Neo4j, Nginx |
| [Desenvolvimento](development/README.md) | Como rodar localmente, variáveis de ambiente, scripts |

## Stack Resumida

```
Angular 21 + Tailwind CSS + Cytoscape.js
        ↕ REST (JSON)
Spring Boot 3.4 (Java 17)
        ↕
PostgreSQL 16   +   Neo4j 5
```

## Fontes de Dados

O catálogo reúne **98 bases públicas** em 22 categorias, administradas pela
[Central de Fontes](fontes/README.md). Cada uma declara o órgão responsável, o
método de integração e o histórico de sincronizações — e só aparece como
integrada quando existe código capaz de importá-la.

### Com ingestão implementada

| Fonte | Dados |
|-------|-------|
| IBGE / Localidades | 27 UFs e 5.571 municípios, com população residente estimada |
| IBGE / PIB Municipal | PIB e VAB da administração pública por município, séries anuais |
| CNES | Seis categorias de estabelecimentos ativos por município |
| SICONFI | Despesa municipal em saúde empenhada, liquidada e paga |

### Consultadas sob demanda na análise de estabelecimento

| Fonte | Dados |
|-------|-------|
| DATASUS / CNES | Cadastro Nacional de Estabelecimentos de Saúde |
| DATASUS / BNAFAR-HORUS | Estoque de medicamentos por estabelecimento |
| Portal da Transparência | Despesas federais por CNPJ |
| TCU Certidões (APF) | Empresas inidôneas e sancionadas |
| Dados Abertos Saúde | SIOPS |

As demais 97 fontes do catálogo estão cadastradas como *pendentes de
integração*, com órgão, método e descrição já documentados.














O que foi orçado 

























