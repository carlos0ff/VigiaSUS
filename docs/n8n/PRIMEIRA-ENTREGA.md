# VigiaSUS + n8n — Primeira Entrega

> Auditoria da arquitetura atual, inventário de fontes públicas, arquitetura proposta, modelo de dados, workflows, estratégias de sincronização/indicadores, redesign do frontend e roadmap — antes de qualquer alteração de código, conforme solicitado.
>
> Pesquisa de fontes realizada em 2026-09-02 (WebSearch/WebFetch, com testes reais de endpoint quando possível — marcados **[TESTADO]**; o restante é **[DOC]**, confirmado só por documentação/busca). Todas as incertezas foram marcadas explicitamente como tal em vez de assumidas.

---

## 1. Mapa completo da arquitetura atual

### Stack

| Camada | Tecnologia | Versão |
|---|---|---|
| Frontend | Angular (standalone components, Tailwind CSS v4, Cytoscape.js) | ^21.2 |
| Backend | Spring Boot (Java 17, RestClient, Spring Data JPA, Spring Data Neo4j) | 3.4.1 |
| Banco relacional | PostgreSQL | 16 |
| Banco de grafo | Neo4j (plugin APOC) | 5 |
| Orquestração | Docker Compose (4 serviços) + Nginx | nginx 1.27-alpine |

### Topologia atual

```
Usuário → Nginx (4200/80)
            ├── SPA Angular estática (dist)
            ├── proxy /api/*      → backend:8080
            └── proxy /api-gov/*  → DATASUS (fallback direto do frontend)
                    ↓
          Spring Boot (8080)
            ├── PostgreSQL 16  (cache relacional, TTL 6h)
            └── Neo4j 5        (grafo de estabelecimentos, best-effort)
```

### Modelo de execução: consulta sob demanda (pull síncrono), não monitoramento contínuo

Hoje o VigiaSUS **não coleta nada em background**. Todo o pipeline roda dentro de uma única requisição HTTP:

```
GET /api/estabelecimentos/{cnes}
  → EstabelecimentoService.analisar(cnes)
      1. SELECT em Postgres — cache válido (<6h)? retorna direto.
      2. Cache expirado/ausente:
         a. DatasusClient.buscarEstabelecimento(cnes)   [CNES]
         b. DatasusClient.buscarEstoque(cnes)            [BNAFAR-HORUS]
         c. TransparenciaClient.buscarDespesas(cnpj)      [despesas/por-favorecido]
         d. TcuClient.verificarCnpj(cnpj)                 [certidões APF]
      3. AlertaDetector.detectar(...) — 7 regras determinísticas em memória
      4. Persiste Estabelecimento + ItemEstoque + Alerta em Postgres
      5. Upsert best-effort de EstabelecimentoNode em Neo4j (try/catch)
      6. Retorna AnaliseResponse ao Angular
```

Não existem jobs agendados, filas, workers, tabela de fontes, checkpoint de sincronização, armazenamento de payload bruto, nem qualquer noção de "o que mudou desde a última vez".

### Estrutura de pacotes do backend

```
com.saude.vigisus/
├── api/controller/     EstabelecimentoController, DashboardController
├── api/dto/            AnaliseResponse
├── config/              AppConfig (4 beans RestClient com URLs base)
├── domain/              Estabelecimento, Alerta, ItemEstoque  (JPA/Postgres)
├── repository/          *Repository (Spring Data JPA)
├── neo4j/               EstabelecimentoNode + Repository (Spring Data Neo4j)
├── service/             EstabelecimentoService (orquestrador), AlertaDetector (regras)
└── client/              datasus/cnes, transparencia, tcu, dadosabertos (SIOPS)
```

### Entidades hoje (Postgres)

- **Estabelecimento** — cache normalizado do CNES.
- **Alerta** — FK para Estabelecimento; severidade (alto/medio/baixo), tipo, título, detalhe, valorEstimado.
- **ItemEstoque** — medicamentos BNAFAR por estabelecimento.

Não há tabela de empresas, órgãos, contratos, licitações, pessoas ou sanções como entidades de primeira classe.

### Grafo hoje (Neo4j)

Só `:Estabelecimento`. Relacionamentos (`MESMO_CNPJ`, `LOCALIZADO_EM`, `RECEBE_MEDICAMENTO`) estão **documentados como planejados mas não implementados**.

### Fontes externas já integradas (todas em modo "lookup pontual", nenhuma com sync incremental)

| Fonte | Endpoint usado hoje | Uso atual | Autenticação |
|---|---|---|---|
| DATASUS CNES | `GET apidadosabertos.saude.gov.br/cnes/estabelecimentos/{cnes}` | Dados cadastrais | Nenhuma |
| DATASUS BNAFAR-HORUS | `GET .../daf/estoque-medicamentos-bnafar-horus?codigoCnes=` | Estoque de medicamentos | Nenhuma |
| Portal da Transparência | `GET .../api-de-dados/despesas/por-favorecido?cnpjCpf=` | Despesas federais por CNPJ | `chave-api` header |
| TCU Certidões APF | `GET certidoes.tcu.gov.br/api/v1/fornecedor/pesquisar?cnpj=` | Inidoneidade de fornecedor | Nenhuma |
| opendatasus (SIOPS) | Cliente existe (`SiopsClient`) | Não usado no fluxo principal ainda | A confirmar |

Nenhuma dessas integrações grava o payload bruto, nenhuma pagina além da primeira página, nenhuma roda fora do ciclo request/response do usuário.

### O que falta para monitoramento contínuo via n8n

1. Nenhum agendamento — tudo é reativo a busca manual por CNES.
2. Nenhuma tabela `sources` / `sync_checkpoints` / `raw_source_data`.
3. Nenhuma normalização centralizada.
4. Nenhuma deduplicação por chave de negócio (`source + source_id`).
5. Nenhum conceito de Empresa/Órgão/Contrato/Licitação como entidades.
6. Nenhum score de indicadores explicável, nenhum nível de alerta.
7. Nenhum painel de fontes/monitoramento.
8. Nenhuma atualização quase-em-tempo-real no frontend.

O núcleo atual (clients HTTP, cache, detector de alertas, grafo básico) é sólido, mas foi desenhado para **consulta ponto-a-ponto**. O n8n entra exatamente nessa lacuna — adiciona a camada de ingestão contínua *antes* do banco; o backend passa a ler dados já coletados/normalizados em vez de buscar tudo na hora da requisição.

---

## 2. Mapa das APIs públicas

Metodologia: pesquisa dividida em 3 frentes (Portal da Transparência/CGU/Receita; PNCP; TCU/Câmara/Senado/dados.gov.br), com fichas completas por fonte. Os relatórios brutos completos (com todas as fichas, exemplos de `curl` testados e fontes citadas) ficam em `docs/n8n/pesquisa/` (ver seção "Anexos" no fim deste documento) — aqui vai o essencial para decisão.

### 2.1 Portal da Transparência (`api.portaldatransparencia.gov.br`) — além de `despesas/por-favorecido`

Confirmado via OpenAPI spec oficial (`/v3/api-docs`, 106 endpoints mapeados). Autenticação: header `chave-api-dados` em todos. Paginação: parâmetro `pagina` (obrigatório). Rate limit reportado por múltiplas fontes comunitárias (não 100% oficial-primário): **700 req/min 00h-06h, 400 req/min no resto do dia, 180 req/min em APIs restritas; excesso suspende o token por 8h**.

| Endpoint | O que traz | Identificador de busca | Prioridade |
|---|---|---|---|
| `/contratos` (+ `/cpf-cnpj`, `/termo-aditivo`, `/itens-contratados`) | Contratos do Executivo Federal | `codigoOrgao` (SIAFI); busca direta por CNPJ via `/contratos/cpf-cnpj` | Alta |
| `/convenios` | Convênios/repasses — filtros ricos: CNPJ, UF, `codigoIBGE`, valor, situação, vigência | `convenente` (CNPJ), `codigoIBGE` | Alta |
| `/licitacoes` (+ `/participantes`) | Licitações por órgão+data; participantes (CNPJ) por licitação | `codigoOrgao`; sem busca reversa por CNPJ | Média |
| `/cartoes` (CPGF) | Transações do cartão de pagamento por favorecido | `cpfCnpjFavorecido` — busca direta | Média |
| `/emendas` | Emendas parlamentares (ano/autor/função) | `codigoEmenda` — sem CNPJ do executor direto | Alta (temática de saúde) |
| `/servidores` (+ `/remuneracao`) | Cadastro e remuneração de servidores | `cpf` | Média |
| `/viagens` | Viagens a serviço por órgão+período | `cpf`, `codigoOrgao` | Baixa |
| `/pessoa-juridica`, `/pessoa-fisica` | Espelho cadastral básico (não é fonte primária de CNPJ) | `cnpj`/`cpf` | Baixa |

### 2.2 Sanções CGU — expostas no mesmo `api-de-dados` do Portal da Transparência

Desde 06/2023 a fonte é o "Banco de Sanções" unificado (CEIS+CNEP+CEAF). Todos com CSV bulk em `/download-de-dados/{ceis|cnep|cepim}` (máx. 20.000 registros/arquivo).

| Fonte | Busca por | Observação | Prioridade |
|---|---|---|---|
| **CEIS** (empresas inidôneas/suspensas) | `codigoSancionado` (CNPJ/CPF) | Filtro por data (`dataInicialSancao`/`Final`) | Alta |
| **CNEP** (empresas punidas, Lei 12.846/2013) | `codigoSancionado` | Mesmo padrão de parâmetros do CEIS | Alta |
| **CEPIM** (entidades sem fins lucrativos impedidas) | `cnpjSancionado` | **Sem filtro de data** — sync exige diff de snapshot. Muito relevante: muitos estabelecimentos SUS filantrópicos/OSs são entidades sem fins lucrativos | Alta |
| **Acordos de Leniência** | `cnpjSancionado` | Mesmo padrão | Média |
| **CEAF** (expulsão de servidores) | — | Sanções a pessoas, não empresas — cruzar com dirigentes de saúde | Baixa |

### 2.3 Receita Federal / CNPJ

```
Fonte oficial: dados públicos de CNPJ (RFB) — SEM API de consulta unitária.
URL: https://www.gov.br/receitafederal/dados (URL antiga dadosabertos.rfb.gov.br/CNPJ/ migrada ~jan/2026, segundo fonte secundária — validar manualmente antes de codificar)
Formato: CSV em lote (.zip fragmentado), atualização MENSAL (republicação completa, não incremental)
Autenticação: nenhuma
Dados: empresas, estabelecimentos, sócios, Simples/MEI, CNAE, natureza jurídica
Uso recomendado: job mensal de enriquecimento em lote — não serve para polling incremental por evento
```

Proxies não-oficiais para consulta unitária em tempo real (fallback apenas — sem SLA):

| Serviço | URL | Observação |
|---|---|---|
| **BrasilAPI** | `GET brasilapi.com.br/api/cnpj/v1/{cnpj}` | **[TESTADO]** — 200 OK real com CNPJ do Banco do Brasil, dados completos (QSA, CNAE, situação). Sem limite publicado, mas pede para não fazer scraping em massa |
| **Minha Receita** | `GET minhareceita.org/{cnpj}` | Open-source, auto-hospedável (Codeberg) — opção para instância própria alimentada pelo bulk RFB |

**Recomendação:** bulk RFB mensal como fonte de verdade + BrasilAPI só como fallback pontual para CNPJs novos entre janelas mensais.

### 2.4 PNCP — Portal Nacional de Contratações Públicas (`pncp.gov.br`)

**Fonte central para contratos/licitações em todo o país (federal+estadual+municipal), desde a Lei 14.133/2021.**

```
API de Consulta (leitura, é esta que interessa): base https://pncp.gov.br/api/consulta
Autenticação: NENHUMA (pública, sem cadastro) — [TESTADO com curl real, confirmado no manual oficial]
Documentação: https://pncp.gov.br/manual/pt-br/latest/singlehtml/
Paginação: "pagina" + "tamanhoPagina" (limites variam 10-500 por endpoint); SEM resultado = HTTP 204 (não 200 vazio)
Datas: formato yyyyMMdd SEM hífen
Identificador: numeroControlePNCP — formato {CNPJ do órgão}-{tipo}-{sequencial}/{ano} — chave de deduplicação idempotente
```

| Endpoint | Finalidade | Filtros-chave |
|---|---|---|
| `GET /v1/contratacoes/publicacao` | Licitações por data de publicação (**principal para sync incremental**) | `dataInicial`, `dataFinal`, `codigoModalidadeContratacao` (obrigatório), `cnpj` do órgão, `uf`, `codigoMunicipioIbge` |
| `GET /v1/contratacoes/atualizacao` | Retificações (por data de atualização) | idem |
| `GET /v1/contratos` (+ `/atualizacao`) | Contratos firmados, fornecedor, valores, vigência, aditivos | `dataInicial`/`Final` |
| `GET /v1/atas` (+ `/atualizacao`) | Atas de registro de preços | `dataInicial`/`Final` (vigência) |
| `GET /v1/orgaos/{cnpj}/compras/{ano}/{sequencial}/itens[/resultados]` | Item + fornecedor vencedor (CNPJ, valor homologado) | fan-out após achar contratação nova — **sem endpoint agregado único** |
| `GET /v1/orgaos/{cnpj}` | Metadados do órgão | lookup pontual |

**Riscos documentados e confirmados nesta pesquisa:** instabilidade/timeouts recorrentes da API pública em 2026 (fórum de desenvolvedores GestGov; monitor de terceiros `statuslicitacoes.com.br/api-pncp` reportou os 6 componentes monitorados **fora do ar** na data desta pesquisa) — o pipeline precisa de retry com backoff exponencial e tolerância a indisponibilidade, não é opcional. Rate limit exato não documentado oficialmente (fontes divergem entre 5s e 5min de intervalo recomendado); prática segura: polling a cada ~30 min. Existe canal alternativo de CSV ("PNCP em Dados Abertos") mas é fragmentado por tema, sem chave de junção fácil — não substitui a API para sync incremental, só serve para backfill pontual.

### 2.5 TCU — além da certidão de fornecedor já integrada

```
Já integrado: GET certidoes.tcu.gov.br/api/v1/fornecedor/pesquisar?cnpj= (verificação pontual de um CNPJ conhecido)
```

| Fonte nova | O que muda | Prioridade |
|---|---|---|
| **Acórdãos** — `GET dados-abertos.apps.tcu.gov.br/api/acordao/recupera-acordaos` (offset-based, sem auth) | **[TESTADO]** — retornou acórdão real da sessão do dia da pesquisa. Sem filtro estruturado por assunto (busca textual na ementa) | Alta |
| **Responsáveis inidôneos/inabilitados/contas irregulares/fins eleitorais** — `POST certidoes.apps.tcu.gov.br/api/publico/responsaveis-*` | **Achado-chave:** são endpoints de BUSCA (filtro por nome/UF/município), não só verificação de CNPJ conhecido — permitem **descobrir** novos sancionados proativamente, mudando o modelo de "verificar quem já suspeito" para "monitorar quem ficou suspeito" | Alta |
| Jurisprudência/Súmulas (CSV bulk) | Sem API, download completo — fallback de reconciliação | Média |
| **LicitaCon** | **Correção importante: não é sistema do TCU** — é descentralizado por Tribunal de Contas Estadual (TCE-RS, TCE-PE, TCE-RJ etc.), cada um com API própria, sem padronização nacional. Para licitações centralizadas nacionais, usar PNCP (seção 2.4), não LicitaCon | Fora do escopo v1 |

### 2.6 Câmara dos Deputados e Senado Federal

```
Câmara: GET dadosabertos.camara.leg.br/api/v2/ — [TESTADO] 200 OK real, paginação por Link header confirmada
  Sem autenticação, sem rate limit numérico documentado, cache 30min
  /deputados/{id}/despesas?ano= → CEAP (fornecedor + CNPJ + valor) — cruza com CNPJs de fornecedores de saúde
  Bulk anual para backfill: camara.leg.br/cotas/Ano-{ano}.{json|csv|xml}.zip

Senado: legis.senado.leg.br/dadosabertos — [DOC apenas — bloqueio de rede impediu teste direto nesta pesquisa, validar antes de codificar]
  /senador/lista/atual(.json), /materia/..., votações, comissões — XML por padrão, JSON via header
  CEAPS (despesas de senadores): www12.senado.leg.br — CSV bulk anual, URL exata não confirmada
```

Relevância: cruzar CNPJ de fornecedor de deputado/senador com CNPJ já sinalizado por sanção TCU/CGU ou por contrato de saúde identifica potenciais conflitos de interesse político — não é fonte primária de fraude em saúde, é enriquecimento.

### 2.7 dados.gov.br — catálogo nacional (CKAN)

```
URL: https://dados.gov.br — [TESTADO parcialmente] raiz responde 200 (SPA), mas /dataset e /api/3/action/package_search
retornaram 401 Unauthorized de forma consistente nesta sessão — não determinado se é exigência real de auth recente
ou bloqueio do ambiente de pesquisa. RECOMENDA-SE TESTE MANUAL NO NAVEGADOR antes de assumir que a API exige token.
Uso pretendido: fonte de DESCOBERTA de novos datasets relevantes (ex. filtrar por organização "ministerio-da-saude-ms"
ou "controladoria-geral-da-uniao-cgu"), não fonte de dados fim.
```

### 2.8 Resumo de confiabilidade da pesquisa

- Fonte mais confiável: OpenAPI spec oficial do Portal da Transparência, obtida por requisição HTTP direta nesta sessão.
- PNCP: endpoints confirmados por curl real de exemplo do manual oficial + documentação; instabilidade da API confirmada por monitor de terceiros ao vivo.
- TCU Acórdãos e Câmara: testados ao vivo nesta sessão com sucesso.
- Senado e dados.gov.br: não puderam ser testados diretamente (bloqueio de rede / 401 inexplicado) — tratar como pendência de validação manual antes de implementar, não como bloqueio do roadmap.
- Frequência de atualização exata não é documentada oficialmente para a maioria dos endpoints do Portal da Transparência/CGU — adotar polling diário conservador com diff, não assumir cadência oficial.

---

## 3. Tabela consolidada — Fonte | API | Dados | Atualização | Autenticação | Limite | Prioridade

| Fonte | API | Dados | Atualização | Autenticação | Limite | Prioridade |
|---|---|---|---|---|---|---|
| DATASUS CNES *(já integrado)* | REST/JSON | Cadastro de estabelecimentos de saúde | Não documentada | Nenhuma | Não documentado | Alta |
| DATASUS BNAFAR-HORUS *(já integrado)* | REST/JSON | Estoque de medicamentos | Não documentada | Nenhuma | Não documentado | Alta |
| Transparência — Despesas *(já integrado)* | REST/JSON | Despesas federais por CNPJ | D-1/D+1 (estimado) | chave-api-dados | ~400-700 req/min (não oficial) | Alta |
| Transparência — Contratos | REST/JSON | Contratos por órgão+data; busca por CNPJ | Não documentada | chave-api-dados | idem | Alta |
| Transparência — Convênios | REST/JSON | Repasses, filtro rico por CNPJ/UF/IBGE | Não documentada | chave-api-dados | idem | Alta |
| Transparência — Licitações | REST/JSON | Licitações por órgão+data | Não documentada | chave-api-dados | idem | Média |
| Transparência — Cartões (CPGF) | REST/JSON | Transações por CNPJ/CPF favorecido | Não documentada | chave-api-dados | idem | Média |
| Transparência — Emendas Parlamentares | REST/JSON | Emendas por ano/autor/função | Não documentada | chave-api-dados | idem | Alta |
| Transparência — CEIS | REST/JSON + CSV bulk | Empresas inidôneas/suspensas, por CNPJ | Não documentada | chave-api-dados | idem | Alta |
| Transparência — CNEP | REST/JSON + CSV bulk | Empresas punidas (Lei 12.846), por CNPJ | Não documentada | chave-api-dados | idem | Alta |
| Transparência — CEPIM | REST/JSON + CSV bulk | Entidades sem fins lucrativos impedidas | Sem filtro de data | chave-api-dados | idem | Alta |
| Receita Federal — CNPJ (bulk) | CSV em lote (sem API) | Cadastro completo (empresas, sócios, CNAE) | Mensal (snapshot completo) | Nenhuma | N/A | Alta |
| BrasilAPI CNPJ (fallback) | REST/JSON | Espelho RFB, consulta unitária | Depende do snapshot RFB | Nenhuma | Sem limite publicado (heurístico) | Média |
| PNCP — Contratações/Licitações | REST/JSON, sem auth | Licitações por órgão/modalidade/UF/data | Quase real, com instabilidades | Nenhuma | Não documentado; instável | Alta |
| PNCP — Contratos | REST/JSON, sem auth | Contratos+fornecedor+valores+aditivos | Conforme publicação | Nenhuma | idem | Alta |
| PNCP — Atas de Registro de Preços | REST/JSON, sem auth | Atas vinculadas a contratações | Conforme publicação | Nenhuma | idem | Alta |
| PNCP — Itens/Resultados | REST/JSON, sem auth | Fornecedor vencedor, valores homologados | Conforme homologação | Nenhuma | idem | Alta |
| TCU — Certidões *(já integrado)* | REST/JSON | Inidoneidade por CNPJ (verificação pontual) | Não documentada | Nenhuma | Não documentado | Alta |
| TCU — Acórdãos | REST/JSON, offset-based | Jurisprudência/ementas | Diária/contínua (testado) | Nenhuma | Não documentado | Alta |
| TCU — Responsáveis (busca) | REST/JSON, POST | Sanções PF/PJ — descoberta proativa | Não documentada | Nenhuma | Não documentado | Alta |
| Câmara dos Deputados | REST/JSON, Link header | Deputados, despesas CEAP (CNPJ), proposições | Diária (CEAP)/tempo real | Nenhuma | Sem limite numérico; cache 30min | Média |
| Senado Federal | REST/JSON ou XML | Senadores, matérias, votações, CEAPS | Não confirmada | Nenhuma | Não documentado | Média |
| dados.gov.br (CKAN) | REST/JSON | Catálogo/descoberta de datasets | Contínua por dataset | Incerto (401 não explicado) | Não documentado | Média |
| CGU — Banco de Sanções (via Transparência) | REST/JSON | Sanções por qualquer órgão (mais abrangente que só TCU) | Contínua | chave-api-dados (token gov.br) | 20.000 registros/consulta (CSV) | Alta |

---

## 4. Arquitetura n8n + VigiaSUS

### Princípio

n8n é **orquestrador de ingestão**, não backend de negócio. Nunca fala diretamente com o Angular, nunca calcula score, nunca decide o que é "suspeito" — isso é lógica de domínio e fica no Spring Boot. O n8n entrega dados normalizados e dispara eventos; o VigiaSUS processa, calcula e serve.

### Topologia proposta

```
                         FONTES PÚBLICAS
     Portal Transp. │ PNCP │ TCU │ CGU │ Receita │ Câmara │ Senado │ dados.gov.br
                         │
                         ▼
                    ┌─────────┐
                    │   n8n   │  containers: n8n (+ Redis/queue mode, opcional na v1)
                    └────┬────┘
        coleta → normalização → dedup → validação → enriquecimento
                         │
                         ▼  (grava direto no Postgres do VigiaSUS, schema `ingest`)
              ┌──────────────────────┐
              │ PostgreSQL VigiaSUS  │  raw_source_data, sources, sync_checkpoints,
              │                      │  entidades normalizadas (empresas, contratos…)
              └──────────┬───────────┘
                         │ webhook / evento "novo registro processável"
                         ▼
              ┌──────────────────────┐
              │  Spring Boot         │  motor de análise: regras de indicador,
              │  (VigiaSUS backend)  │  score explicável, alertas, grafo
              └──────┬────────┬──────┘
                     │        │
                Postgres    Neo4j (grafo de entidades/relacionamentos)
                     │
                     ▼
              REST API VigiaSUS  →  Angular (dashboard, busca, grafo, alertas, fontes)
```

### Por que o n8n escreve direto no Postgres em vez de chamar a API do backend

Ingestão é alto volume / baixo valor por chamada (milhares de contratos por sincronização). Forçar cada registro por rota HTTP do Spring Boot criaria acoplamento síncrono desnecessário e um gargalo. O n8n grava direto nas tabelas de staging via node Postgres; o backend lê essas tabelas como fonte de verdade e roda o motor de análise separadamente (webhook leve — "rodou a sincronização X, Y registros novos" — sem carregar payload completo).

Responsabilidades: **n8n** = chega → normaliza → deduplica → valida → grava cru + normalizado. **Backend** = lê o normalizado → cruza fontes → gera indicador/score/alerta → grafo → API.

### Containers adicionados ao docker-compose

Recomendação v1: **um único Postgres, dois schemas** (`public`/domínio do VigiaSUS e `n8n` para o estado interno do n8n) — menos operação, menos containers. Migrar para Postgres separado (e Redis/queue mode) só se o volume de execuções competir por recursos com o banco de domínio.

### Regra dura: quando a lógica sai do n8n

Sinais de que algo deveria estar no Spring Boot: mais de ~5-6 nodes de transformação/condição em sequência para uma regra; precisa de teste automatizado determinístico; precisa de reuso entre múltiplos workflows. Concretamente: **normalização leve de formato** fica em node `Code`/`Set` do n8n. **Regras de indicador de risco, cálculo de score, detecção de anomalia** ficam no backend (seção 8).

---

## 5. Modelo de banco

Decisão de base: **não expandir o Neo4j por padrão só porque "grafo = Neo4j"**. Manter o dual-DB existente, mas redefinir o papel:

- **PostgreSQL** = fonte de verdade para tudo (fontes, staging, entidades normalizadas, indicadores, alertas, checkpoints).
- **Neo4j** = índice derivado e reconstruível, especializado em travessia (grafo de relacionamentos para visualização Cytoscape e regras multi-hop). Nada é gravado primeiro no Neo4j — ele é alimentado a partir do Postgres, então pode ser dropado e reconstruído sem perda de dado.

Isso formaliza o que já é, na prática, o padrão atual (Neo4j já é "best-effort").

### Camada de controle de ingestão (nova)

```sql
CREATE TABLE sources (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  name TEXT NOT NULL, organization TEXT NOT NULL, base_url TEXT NOT NULL,
  documentation_url TEXT, source_type TEXT NOT NULL, format TEXT NOT NULL,
  authentication_type TEXT NOT NULL, rate_limit TEXT, update_frequency TEXT,
  last_sync TIMESTAMPTZ, last_success TIMESTAMPTZ, last_error TEXT,
  status TEXT NOT NULL DEFAULT 'unknown',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE sync_checkpoints (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  source_id UUID NOT NULL REFERENCES sources(id), endpoint TEXT NOT NULL,
  last_cursor TEXT, last_date DATE, last_id TEXT,
  last_success TIMESTAMPTZ, records_processed BIGINT NOT NULL DEFAULT 0,
  UNIQUE (source_id, endpoint)
);

CREATE TABLE raw_source_data (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  source_id UUID NOT NULL REFERENCES sources(id), endpoint TEXT NOT NULL,
  source_id_ext TEXT NOT NULL, payload JSONB NOT NULL,
  retrieved_at TIMESTAMPTZ NOT NULL DEFAULT now(), hash TEXT NOT NULL,
  UNIQUE (source_id, endpoint, source_id_ext, hash)
);
CREATE INDEX ON raw_source_data (source_id, source_id_ext);

CREATE TABLE execution_log (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  workflow TEXT NOT NULL, source_id UUID REFERENCES sources(id), execution_id TEXT NOT NULL,
  started_at TIMESTAMPTZ NOT NULL, finished_at TIMESTAMPTZ, status TEXT NOT NULL,
  records_read INT DEFAULT 0, records_created INT DEFAULT 0, records_updated INT DEFAULT 0,
  records_skipped INT DEFAULT 0, records_failed INT DEFAULT 0, error TEXT
);

CREATE TABLE data_quality_issues (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  source_id UUID REFERENCES sources(id), entity_type TEXT, entity_ref TEXT,
  issue_type TEXT NOT NULL, detail TEXT,
  detected_at TIMESTAMPTZ NOT NULL DEFAULT now(), resolved BOOLEAN NOT NULL DEFAULT false
);
```

A unicidade em `(source_id, endpoint, source_id_ext, hash)` garante idempotência sem lógica extra no n8n: reprocessar o mesmo payload é upsert sem efeito; mudança real de conteúdo gera nova linha (histórico auditável, não sobrescrita).

### Entidades normalizadas (evolução do domínio atual)

```sql
CREATE TABLE empresas (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(), cnpj TEXT NOT NULL UNIQUE,
  razao_social TEXT, nome_fantasia TEXT, situacao_cadastral TEXT, data_abertura DATE,
  source_id UUID REFERENCES sources(id), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE orgaos (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(), codigo TEXT, nome TEXT NOT NULL,
  esfera TEXT, uf CHAR(2), municipio TEXT
);

CREATE TABLE contratos (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(), source_id UUID NOT NULL REFERENCES sources(id),
  source_id_ext TEXT NOT NULL, empresa_id UUID REFERENCES empresas(id), orgao_id UUID REFERENCES orgaos(id),
  licitacao_id UUID, objeto TEXT, valor NUMERIC(18,2), data_assinatura DATE,
  data_inicio DATE, data_fim DATE, modalidade TEXT,
  UNIQUE (source_id, source_id_ext)
);

CREATE TABLE licitacoes (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(), source_id UUID NOT NULL REFERENCES sources(id),
  source_id_ext TEXT NOT NULL, orgao_id UUID REFERENCES orgaos(id), objeto TEXT, modalidade TEXT,
  valor_estimado NUMERIC(18,2), data_publicacao DATE,
  UNIQUE (source_id, source_id_ext)
);

CREATE TABLE sancoes (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(), source_id UUID NOT NULL REFERENCES sources(id),
  empresa_id UUID REFERENCES empresas(id), pessoa_cpf TEXT, tipo TEXT NOT NULL,
  descricao TEXT, data_inicio DATE, data_fim DATE, processo TEXT,
  UNIQUE (source_id, empresa_id, tipo, processo)
);
```

`Estabelecimento` ganha `empresa_id UUID REFERENCES empresas(id)` (nullable) — junção entre o domínio atual (saúde) e o novo (contratos/licitações/sanções).

### Indicadores e score

```sql
CREATE TABLE indicadores (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(), codigo TEXT NOT NULL UNIQUE,
  nome TEXT NOT NULL, descricao TEXT NOT NULL, peso_padrao INT NOT NULL, limitacoes TEXT
);

CREATE TABLE indicador_ocorrencias (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(), indicador_id UUID NOT NULL REFERENCES indicadores(id),
  empresa_id UUID REFERENCES empresas(id), estabelecimento_id BIGINT REFERENCES estabelecimentos(id),
  periodo_inicio DATE, periodo_fim DATE, pontuacao INT NOT NULL,
  evidencias JSONB NOT NULL, fonte_ids UUID[] NOT NULL, gerado_em TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE scores (
  entidade_tipo TEXT NOT NULL, entidade_id UUID NOT NULL, score_total INT NOT NULL,
  calculado_em TIMESTAMPTZ NOT NULL DEFAULT now(), PRIMARY KEY (entidade_tipo, entidade_id)
);
```

`indicador_ocorrencias.evidencias` sustenta "por que este indicador apareceu?" (seção 8/17 do briefing). `Alerta` (tabela existente) ganha `nivel` (INFO/ATENÇÃO/ALERTA/ALTO/CRÍTICO), `indicador_ocorrencia_id` e `canal_notificado`.

### Onde fica o quê

| Dado | Onde vive primeiro | Neo4j? |
|---|---|---|
| Payload bruto da fonte | `raw_source_data` (Postgres) | Não |
| Entidades normalizadas | Postgres | Espelhado como nó |
| Checkpoints de sincronização | Postgres | Não |
| Indicadores/score/evidências | Postgres | Não |
| Relacionamentos multi-hop para investigação | Neo4j (derivado, reconstruível) | Sim |

---

## 6. Lista de workflows n8n

Convenção de nomenclatura (o n8n não tem pastas reais no editor — usar prefixo + tags):

```
n8n/
├── sources/transparencia/  → Sync - Transparência - Despesas | Sanções (CEIS/CNEP/CEPIM)
├── sources/pncp/           → Sync - PNCP - Contratações | Atas
├── sources/tcu/            → Sync - TCU - Certidões | Acórdãos
├── sources/receita/        → Sync - Receita - CNPJ (enriquecimento mensal em lote)
├── sources/datasus/        → Sync - DATASUS - CNES | BNAFAR
├── normalization/          → Normalize - <fonte> (chamado via Execute Workflow)
├── enrichment/             → Enrich - Empresa (liga CNPJ a outros contratos/sanções/órgãos)
├── analysis/                → Trigger - Análise de Indicadores (dispara o backend após sync)
├── alerts/                  → Alert - Dispatcher (painel/e-mail/webhook por nível)
└── monitoring/               → Monitor - Health das Fontes | Monitor - Data Quality
```

Regra de desenho: **1 workflow = 1 fonte = 1 responsabilidade**. Nenhum workflow gigante "sincroniza tudo" — cada sync falha isoladamente sem derrubar as outras.

### Esqueleto padrão de sincronização (reaplicado por fonte)

```
1. Schedule Trigger
2. Ler sync_checkpoints (Postgres) → last_date/cursor/id
3. Determinar janela (Function)
4. Consultar API (HTTP Request, retry configurado)
5. Paginação (Loop Over Items, respeita rate limit)
6. Validar resposta (IF status/schema) → erro vai para log + retry
7. Gravar raw_source_data (upsert, hash sha256)
8. Normalizar (Execute Workflow → normalization/<fonte>)
9. Deduplicar (upsert por source_id + source_id_ext)
10. Salvar normalizado (Postgres upsert nas tabelas de domínio)
11. Atualizar sync_checkpoints
12. Disparar análise (webhook → backend)
13. Registrar execution_log (sempre, sucesso ou falha)
```

### Workflows da v1 (Etapas 5-9 do roadmap)

| Workflow | Fonte | Frequência inicial | Prioridade |
|---|---|---|---|
| `Sync - DATASUS - CNES` | DATASUS | diária | Alta (primeiro connector — já validado) |
| `Sync - DATASUS - BNAFAR` | DATASUS | diária | Alta |
| `Sync - Transparência - Despesas` | Portal Transparência | diária | Alta |
| `Sync - Transparência - Sanções (CEIS/CNEP/CEPIM)` | CGU | diária | Alta |
| `Sync - PNCP - Contratações` | PNCP | a cada ~30min (dado instável, mas muda rápido) | Alta |
| `Sync - TCU - Certidões/Acórdãos/Responsáveis` | TCU | diária | Alta |
| `Enrich - Empresa` | interno | disparado por evento | Média |
| `Trigger - Análise de Indicadores` | interno | disparado por webhook de cada sync | Alta |
| `Alert - Dispatcher` | interno | disparado por evento | Média |
| `Monitor - Health das Fontes` | todas | a cada 15 min | Média |
| `Monitor - Data Quality` | todas | após cada sync | Média |

Fontes de Etapa 9+ (Receita/CNPJ em lote, Câmara, Senado, dados.gov.br) entram como novos workflows `sources/*` seguindo o mesmo esqueleto — aditivo, sem alterar os já existentes.

---

## 7. Estratégia de sincronização incremental

| Capacidade da fonte | Estratégia de checkpoint |
|---|---|
| Filtro por data (PNCP, Transparência) | `last_date` — busca `data >= last_date - margem_de_segurança` (1-2 dias de sobreposição é mais barato que perder registro por clock skew) |
| Cursor/paginação nativa com token | `last_cursor` |
| Só ID incremental sequencial | `last_id` |
| Sem nenhuma das anteriores (ex. CEPIM sem filtro de data, TCU certidão por CNPJ pontual) | Não faz sync de "catálogo completo" — usa diff de snapshot completo (CEPIM) ou lookup sob demanda por CNPJ já conhecido (certidão TCU) |

### Fluxo

```
1. Ler sync_checkpoints(source, endpoint)
2. Sem checkpoint → primeira carga: janela inicial limitada (ex. últimos 12 meses),
   NUNCA "baixar tudo desde sempre" sem decisão consciente — backfill é job separado, não sync de rotina
3. Buscar só o que mudou desde o checkpoint
4. Processar (normalizar → deduplicar → salvar)
5. Atualizar checkpoint SOMENTE após sucesso confirmado do lote inteiro
```

### Idempotência (mecanismo concreto)

Chave `(source_id, source_id_ext)` nas tabelas normalizadas e `(source_id, endpoint, source_id_ext, hash)` no raw: reprocessar sem mudança → no-op; conteúdo alterado → nova linha no raw (auditável) + update na entidade normalizada; nunca duplica por reexecução do schedule.

### Retry e rate limit

3 tentativas com backoff exponencial (HTTP Request node com Retry on Fail, ou Wait entre tentativas); na 3ª falha registra em `execution_log`/`sources.last_error` sem travar o restante. Delay entre páginas quando a fonte não documenta limite (conservador por padrão — necessário para PNCP e Portal da Transparência, cujos limites reais não são 100% documentados oficialmente).

---

## 8. Estratégia de indicadores

Lógica no backend (Spring Boot), não no n8n — precisa ser testável, versionável e reutilizável. O n8n só dispara a análise via webhook depois de gravar dados novos.

### Extensão do `AlertaDetector` atual

As 7 regras atuais (domínio saúde/CNES/BNAFAR) continuam. Somam-se:

| Indicador | Regra (resumo) | Dados usados |
|---|---|---|
| `CONCENTRACAO_CONTRATOS` | Empresa concentra % anormal dos contratos de um órgão/período | `contratos` |
| `CRESCIMENTO_ABRUPTO` | Valor contratado por empresa cresce N× vs. período anterior | `contratos` (série temporal) |
| `MULTIPLOS_ORGAOS_CURTO_PERIODO` | Mesma empresa contratada por muitos órgãos em janela curta | `contratos`, `orgaos` |
| `VALORES_PROXIMOS_LIMITE_DISPENSA` | Contratos concentrados logo abaixo do teto de dispensa de licitação | `contratos` |
| `EMPRESA_SANCIONADA_ATIVA` | Empresa com sanção vigente (CEIS/CNEP/TCU) segue recebendo contratos | `empresas`, `sancoes`, `contratos` |
| `VINCULO_EMPRESARIAL_SUSPEITO` | Empresas do mesmo órgão compartilham sócio/endereço | grafo (Neo4j) + `empresas` |
| *(existentes)* `TIPO_SEM_FARMACIA`, `SUS_INATIVO_COM_ESTOQUE`, `DADOS_DESATUALIZADOS`, `ESTOQUE_SEM_PROGRAMA`, `ESTOQUE_EXCESSIVO`, `GASTOS_PUBLICOS_ELEVADOS`, `SANCOES_TCU` | mantidas | `Estabelecimento`, `ItemEstoque` |

Cada indicador tem `descricao` e `limitacoes` obrigatórios em `indicadores` — impede que "nunca declarar lavagem/corrupção" vire boa intenção vazia: a limitação é dado de banco.

### Cálculo do score

```
score_total(empresa) = Σ indicador_ocorrencias.pontuacao
```

Sempre soma auditável, nunca saída de modelo opaco. `evidencias` carrega os ids exatos de contrato/despesa/sanção que dispararam a regra; `fonte_ids` dá rastreabilidade até a fonte oficial. `GET /api/indicadores/{id}/evidencias` devolve exatamente os registros, sem reprocessamento.

### Contrato de API (regra de produto, não só copy)

```json
{
  "indicador": "CONCENTRACAO_CONTRATOS",
  "descricao": "Empresa concentra 68% dos contratos do órgão X no período Y",
  "pontuacao": 20,
  "limitacoes": "Concentração pode ter causas legítimas (fornecedor único habilitado, especialização técnica). Este indicador não prova irregularidade.",
  "evidencias": ["contrato:uuid1", "contrato:uuid2"],
  "fonte": "PNCP"
}
```
Nunca um campo tipo `"conclusao": "empresa lavando dinheiro"`.

### Níveis de alerta

| Score total | Nível |
|---|---|
| 0 | — |
| 1–19 | INFO |
| 20–39 | ATENÇÃO |
| 40–59 | ALERTA |
| 60–79 | ALTO |
| ≥ 80 | CRÍTICO |

Faixas configuráveis, ajustadas depois de calibrar com dados reais.

---

## 9. Redesign do frontend

### Estado atual

Páginas: `landing`, `search`, `dashboard`, `analysis` (+ `app-shell`). Fluxo hoje: busca pontual por CNES → vê `AnaliseResponse` de um único estabelecimento. Sem busca global, perfil de empresa/órgão, grafo além de um único estabelecimento, linha do tempo, alertas agregados ou página de fontes.

### Páginas novas/expandidas

| Página | Rota | Conteúdo | Depende de |
|---|---|---|---|
| Dashboard (expandir) | `/dashboard` | KPIs atuais + contratos monitorados, empresas, órgãos, indicadores no período, status de fontes | `contratos`, `indicadores`, `sources` |
| Busca global (nova) | `/busca` | Campo único → resultados tipados, com facetas | índice sobre entidades normalizadas |
| Perfil de empresa (nova) | `/empresas/:cnpj` | Cadastro, contratos, sanções, indicadores, score, timeline | `empresas`, `contratos`, `sancoes`, `indicador_ocorrencias` |
| Perfil de órgão (nova) | `/orgaos/:id` | Contratos por órgão, empresas contratadas, indicadores agregados | `orgaos`, `contratos` |
| Detalhe de contrato (nova) | `/contratos/:id` | Objeto, valor, partes, aditivos, fonte original com link | `contratos` |
| Grafo (expandir) | `/grafo` ou embutido | Cytoscape com Empresa/Órgão/Contrato/Pessoa/Sanção | Neo4j |
| Linha do tempo (nova) | embutida em perfil | Eventos ordenados (contrato assinado, sanção, indicador disparado) | tabelas normalizadas |
| Alertas (nova) | `/alertas` | Filtrável por nível/fonte/período, link para evidências | `indicador_ocorrencias`, `Alerta` |
| Fontes (nova) | `/fontes` | Status por fonte, última atualização, atraso estimado | `sources` |
| Monitoramento n8n (nova, técnico) | `/n8n-monitoring` | Execuções, sucesso/erro, tempo médio, registros processados | `execution_log` |

`search` e `analysis` não são descartadas — `analysis` vira o caso "perfil de estabelecimento" dentro do padrão de perfil de entidade; `search` evolui para busca global.

### Atualização sem refresh manual

| Opção | Avaliação |
|---|---|
| Polling simples (60-120s) | **Recomendado v1.** Sem infra nova, fácil de testar; as fontes em si não são tempo real, então atualização em minutos é aceitável |
| Server-Sent Events | v2, se a página de Alertas justificar notificação mais imediata |
| WebSocket | Não recomendado — não há necessidade bidirecional |
| Invalidação de cache/eventos internos | Necessário de qualquer forma no backend, independente do transporte |

### Diferenciação tempo real vs. frequência da fonte

Componente Angular compartilhado (`<fonte-atualizacao>`) usado em toda página com dado sincronizado, sempre com três campos, nunca "tempo real":
```
Última atualização da fonte:      (quando a fonte informa)
Última sincronização do VigiaSUS: (sync_checkpoints.last_success)
Atraso estimado:                   (diferença, ou "desconhecido")
```

---

## 10. Roadmap

| Etapa | Entrega | Critério de saída |
|---|---|---|
| 1 — Auditoria | Mapa da arquitetura atual (seção 1) | Confirmado com o usuário |
| 2 — Arquitetura de dados | Decisão Postgres-primeiro / Neo4j-derivado (seção 5) | Decisão registrada |
| 3 — Banco | Migrations das tabelas novas (seção 5) | Migrations aplicadas em dev, backend sobe sem erro |
| 4 — n8n | Container n8n no docker-compose, autenticado, conectado ao Postgres | n8n acessível localmente, workflow "hello world" grava em `execution_log` |
| 5 — Primeiro connector | `Sync - DATASUS - CNES` (fonte já validada — menor risco) | Workflow completo rodando sem intervenção manual |
| 6 — Sincronização incremental | Checkpoint funcionando de fato | 2ª execução reprocessa ≈0 registros se nada mudou |
| 7 — Dashboard | `/fontes` + `/n8n-monitoring` básicas | Mostra status real do workflow da Etapa 5 |
| 8 — PNCP | `Sync - PNCP - Contratações`, tabelas `contratos`/`licitacoes` populadas | Contratos reais de órgãos de saúde no perfil de empresa |
| 9 — TCU | Sync de sanções além do lookup pontual (Acórdãos + Responsáveis) | `sancoes` populada, `EMPRESA_SANCIONADA_ATIVA` funcionando |
| 10 — Grafo | Empresa/Órgão/Contrato/Sanção como nós Neo4j | Grafo navegável para uma empresa real |
| 11 — Indicadores | Motor de indicadores novo (seção 8) sobre dados reais | Score explicável com evidências |
| 12 — Alertas | Níveis INFO→CRÍTICO, dispatcher (painel mínimo) | Alerta real gerado a partir de sincronização real |
| 13 — Monitoramento | Observabilidade completa, retry/backoff testado | Simular falha de API e confirmar recuperação sem intervenção |

### Sequenciamento

```
1 → 2 → 3 → 4 → 5 → 6 → 7
                    └─→ 8 → 10 ┐
                    └─→ 9 ──────┼→ 11 → 12 → 13
                                 ┘
```
PNCP (8) e TCU (9) em paralelo depois que 6 estiver provado com fonte simples. Grafo (10) depende de ter ≥2 fontes de entidade normalizada.

### Fora do escopo desta primeira entrega

- CGU/Receita/Câmara/Senado/dados.gov.br em detalhe além do inventário (seção 2) — viram workflows de Etapa 9+, não bloqueiam a prova de conceito do pipeline.
- Notificação por e-mail/webhook externo — dispatcher nasce só com canal "painel".
- Backups formais — entram quando houver ambiente de produção real.

---

## Anexos — relatórios de pesquisa completos

Os relatórios brutos com todas as fichas por fonte (formato completo pedido no briefing: Fonte/Órgão/URL/API/Documentação/Formato/Autenticação/Rate limit/Paginação/Atualização/Dados disponíveis/Identificador/Método de coleta), exemplos de `curl` testados e lista de URLs consultadas, ficam em `docs/n8n/pesquisa/`:

- [`pesquisa/research-transparencia-cgu-receita.md`](pesquisa/research-transparencia-cgu-receita.md) — Portal da Transparência (contratos, convênios, licitações, servidores, cartões, emendas), CEIS/CNEP/CEPIM/leniência, Receita Federal/CNPJ.
- [`pesquisa/research-pncp.md`](pesquisa/research-pncp.md) — PNCP (contratações, contratos, atas, itens/resultados), com exemplo de `curl` real testado.
- [`pesquisa/research-tcu-camara-senado-dadosgovbr.md`](pesquisa/research-tcu-camara-senado-dadosgovbr.md) — TCU (Acórdãos, Responsáveis), Câmara dos Deputados, Senado Federal, dados.gov.br.
