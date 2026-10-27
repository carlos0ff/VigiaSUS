# VigiaSUS — Documentação Técnica

Sistema de vigilância para detecção de irregularidades, fraudes e desvios no Sistema Único de Saúde (SUS).

## Índice

| Documento | Descrição |
|-----------|-----------|
| [Arquitetura](architecture/README.md) | Visão geral do sistema, fluxo de dados e decisões de design |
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

## Fontes de Dados Integradas

| Fonte | Dados |
|-------|-------|
| DATASUS / CNES | Cadastro Nacional de Estabelecimentos de Saúde |
| DATASUS / BNAFAR-HORUS | Estoque de medicamentos por estabelecimento |
| Portal da Transparência | Despesas federais por CNPJ |
| TCU Certidões (APF) | Empresas inidôneas e sancionadas |
| Dados Abertos Saúde | SIOPS, SINAN, SIM, SINASC, SIH-SUS |
