# Pesquisa: PNCP — Portal Nacional de Contratações Públicas (pncp.gov.br)

## Visão Geral da Arquitetura de API

O PNCP expõe **duas superfícies de API distintas**:

1. **API de Consulta (pública, leitura)** — base `https://pncp.gov.br/api/consulta` — sem autenticação, é esta que interessa ao VigiaSUS.
2. **API de Envio/Integração (escrita)** — base `https://pncp.gov.br/api/pncp` (homologação: `https://treina.pncp.gov.br/api/pncp`) — usada por sistemas de órgãos/plataformas credenciadas para publicar dados; exige Bearer/JWT via `POST /v1/usuarios/login` e credenciamento prévio. Não relevante para coleta.

Documentação oficial: `https://pncp.gov.br/manual/pt-br/latest/index.html` (manual de integração v2.6).

Swagger UI:
- Produção (consulta): `https://pncp.gov.br/api/consulta/swagger-ui/index.html`
- Produção (envio): `https://pncp.gov.br/api/pncp/swagger-ui/index.html`
- Homologação: `https://treina.pncp.gov.br/api/pncp/swagger-ui/index.html?configUrl=/pncp-api/v3/api-docs/swagger-config`

Nota: Swagger não abriu via fetch automatizado nesta pesquisa (timeouts — consistente com instabilidade documentada abaixo); endpoints confirmados cruzando o manual de integração, gists de desenvolvedores, exemplos de curl publicados e o monitor `statuslicitacoes.com.br/api-pncp`.

## Endpoints Confirmados (API de Consulta — leitura, sem auth)

| Endpoint | Finalidade | Parâmetros principais |
|---|---|---|
| `GET /v1/contratacoes/publicacao` | Licitações/contratações por **data de publicação** (endpoint principal p/ ingestão incremental) | `dataInicial`, `dataFinal` (yyyyMMdd), `codigoModalidadeContratacao` (obrigatório), `pagina`, opcionais: `uf`, `codigoMunicipioIbge`, `cnpj` (órgão), `codigoUnidadeAdministrativa`, `codigoModoDisputa`, `idUsuario` |
| `GET /v1/contratacoes/atualizacao` | Contratações por **data de atualização** (detecta retificações) | mesmos filtros acima |
| `GET /v1/contratacoes/proposta` | Contratações com período de propostas em aberto | `dataFinal`, `pagina` |
| `GET /v1/orgaos/{cnpj}/compras/{ano}/{sequencial}` | Detalhe de uma contratação específica | path params |
| `GET /v1/orgaos/{cnpj}/compras/{ano}/{sequencial}/itens` | Itens da contratação | path params |
| `GET .../itens/{numeroItem}/resultados` | Fornecedor vencedor/resultado do item | path params |
| `GET /v1/atas` | Atas de registro de preços por período de vigência | `dataInicial`, `dataFinal`, `pagina` |
| `GET /v1/atas/atualizacao` | Atas por data de atualização | idem |
| `GET /v1/contratos` | Contratos por data de publicação | `dataInicial`, `dataFinal`, `pagina` |
| `GET /v1/contratos/atualizacao` | Contratos por data de atualização (aditivos aparecem aqui) | idem |
| `GET /v1/instrumentoscobranca/inclusao` | Instrumentos de cobrança por data de inclusão | `dataInicial`, `dataFinal`, `pagina` |
| `GET /v1/pca/` | Itens do Plano de Contratações Anual | `anoPca`, `codigoClassificacaoSuperior`, `pagina` |
| `GET /v1/pca/usuario` | Itens do PCA por ano/usuário | `anoPca`, `idUsuario`, `pagina` |
| `GET /v1/pca/atualizacao` | PCA por data de atualização | `dataInicio`, `dataFim`, `pagina` |
| `GET /v1/orgaos/{cnpj}` | Consulta de órgão/entidade por CNPJ | path param |

**Exemplo real verificado (curl):**
```
curl -X 'GET' 'https://pncp.gov.br/api/consulta/v1/contratacoes/publicacao?dataInicial=20230801&dataFinal=20230802&codigoModalidadeContratacao=8&uf=DF&codigoMunicipioIbge=5300108&cnpj=00059311000126&codigoUnidadeAdministrativa=194035&idUsuario=3&pagina=1' -H 'accept: */*'
```
Confirma filtro por CNPJ do órgão, UF, município (IBGE), modalidade e data de publicação — todos críticos para sync incremental segmentado (ex.: Secretarias de Saúde, Fundo Nacional de Saúde).

## Autenticação
Público, gratuito, sem cadastro/login/token para consulta (confirmado em múltiplas fontes). Só a API de envio exige JWT.

## Paginação
- `pagina` (obrigatório, inicia em 1) + `tamanhoPagina` (opcional).
- Limites de `tamanhoPagina` variam: contratações 10–50; instrumentos de cobrança 10–100; atas/contratos/PCA 10–500.
- Resposta traz `data`, `totalRegistros`, `totalPaginas`, `numeroPagina`, `paginasRestantes`, `empty`.
- Sem resultados → **204 No Content** (não 200 com lista vazia) — tratar explicitamente.
- Page-based clássica, não cursor-based.

## Rate Limits
Sem limite "duro" documentado oficialmente. Manual recomenda intervalo mínimo entre requisições (fontes divergem entre 5s e 5min — não totalmente esclarecido). Relatos (GestGov, jul/2026) de rate-limiting por IP no gov.br e recomendação de backoff exponencial. Prática recomendada: coleta a cada ~30 min comparando contra o último `dataPublicacao`/atualização processado.

## Atualização / Frescor
Sem SLA formal. Publicações aparecem em tempo próximo ao real conforme os órgãos publicam, mas há **relatos recorrentes de instabilidade/timeouts** (fórum GestGov, jul/2026), especialmente em horário comercial. Monitor de terceiros `statuslicitacoes.com.br/api-pncp` (sondava 6 componentes a cada 5 min) reportava, na data desta pesquisa (02/09/2026), **todos os 6 componentes fora do ar** — sinal concreto de que a API tem períodos de indisponibilidade a tratar no pipeline (retries, filas, idempotência).

## Identificador Único
`numeroControlePNCP` — padrão `{CNPJ do órgão}-{tipo}-{sequencial}/{ano}`:
- PCA: `99999999999999-0-999999/9999`
- Contratação/licitação: `99999999999999-1-999999/9999`
- Ata: `99999999999999-1-999999/9999-999999` (referencia controle da contratação + sequencial próprio)
- Contrato: `99999999999999-2-999999/9999`

Sequencial de 6 dígitos, reinicia anualmente por CNPJ/tipo. Chave primária natural para deduplicação idempotente no n8n.

## Dados Históricos / Bulk
Canal separado, "PNCP em Dados Abertos" (`gov.br/pncp/pt-br/acesso-a-informacao/dados-abertos`), com **CSVs por tema** (itens do PCA, contratos, atas etc.), periodicidade própria por tema. Não é um dump único e completo. Relatório da Transparência Brasil (jun/2024) aponta que **não há download em massa unificado**, dados de uma mesma contratação pulverizados entre múltiplos arquivos/endpoints, e recomenda adoção do padrão internacional **OCDS** (não plenamente implementado até a data da pesquisa).

**Limitação da pesquisa**: PDF "Recomendações e desafios técnicos PNCP" (transparencia.org.br) não renderizou neste ambiente (falta poppler-utils); conteúdo reconstituído via resultados de busca, não lido na íntegra.

## Quirks / Gotchas Conhecidos

1. Datas em `yyyyMMdd` sem hífen — erro comum é enviar `yyyy-MM-dd`.
2. `pagina` obrigatório, começa em 1 (não 0).
3. Exceder `tamanhoPagina` máximo do endpoint gera erro.
4. Resposta vazia é `204`, não `200` com array vazio.
5. Nomenclatura de parâmetros inconsistente entre grupos (`dataInicial`/`dataFinal` vs `dataInicio`/`dataFim` no PCA).
6. Dados de uma contratação exigem múltiplas chamadas (contratação → itens → resultados/fornecedor) — sem endpoint agregado único.
7. API pública e portal web têm infra/SLA independentes.
8. Instabilidade/timeouts recorrentes relatados em 2026 — retry com backoff exponencial e cache do último estado válido.

---

## Fichas

```
Fonte: PNCP — Consulta de Contratações/Licitações por Data de Publicação
Órgão: Ministério da Gestão e da Inovação em Serviços Públicos (MGI) / PNCP
URL: https://pncp.gov.br/api/consulta/v1/contratacoes/publicacao
API: REST/JSON, GET, sem autenticação
Documentação: https://pncp.gov.br/manual/pt-br/latest/singlehtml/ ; Swagger: https://pncp.gov.br/api/consulta/swagger-ui/index.html
Formato: JSON
Autenticação: Nenhuma (consulta pública)
Rate limit: Não documentado formalmente; recomenda-se backoff exponencial e espaçamento entre polls
Paginação: page-based via pagina + tamanhoPagina (limite 10–50 neste endpoint); resposta traz totalRegistros/totalPaginas/paginasRestantes; sem resultado = HTTP 204
Atualização: Tempo próximo ao real conforme órgãos publicam; instabilidades intermitentes reportadas em 2026
Dados disponíveis: numeroControlePNCP, numeroCompra/anoCompra, modalidadeId/Nome, situacaoCompraId, valorTotalEstimado/Homologado, datas de abertura/encerramento de proposta, órgão/unidade
Identificador: numeroControlePNCP (formato CNPJ-1-sequencial/ano)
Data da última atualização: 2026-09-02
Método de coleta: Polling incremental por dataInicial/dataFinal (janela deslizante) filtrando por cnpj/uf/codigoMunicipioIbge de órgãos de saúde
```

```
Fonte: PNCP — Consulta de Contratos
Órgão: MGI / PNCP
URL: https://pncp.gov.br/api/consulta/v1/contratos
API: REST/JSON, GET, sem autenticação
Formato: JSON | Autenticação: Nenhuma
Paginação: page-based, pagina/tamanhoPagina (limite 10–500); variante /v1/contratos/atualizacao captura aditivos/retificações
Atualização: Conforme publicação; sujeita a indisponibilidades da API
Dados disponíveis: numeroControlePNCP, numeroContratoEmpenho, tipoContrato, niFornecedor (CNPJ/CPF), dataAssinatura, dataVigenciaInicio/Fim, valorGlobal, valorAcumulado
Identificador: numeroControlePNCP (formato CNPJ-2-sequencial/ano)
Método de coleta: Polling incremental por data + endpoint /atualizacao para aditivos
```

```
Fonte: PNCP — Consulta de Atas de Registro de Preços
URL: https://pncp.gov.br/api/consulta/v1/atas (+ /atualizacao)
Formato: JSON | Autenticação: Nenhuma | Paginação: pagina/tamanhoPagina (10–500)
Dados disponíveis: numeroControlePNCP da ata (referencia contratação-mãe), período de vigência, itens vinculados
Identificador: numeroControlePNCP (formato CNPJ-1-sequencial/ano-sequencialAta)
Método de coleta: Polling incremental por dataInicial/dataFinal de vigência
```

```
Fonte: PNCP — Itens e Resultados (fornecedor vencedor) de Contratação
URL: https://pncp.gov.br/api/consulta/v1/orgaos/{cnpj}/compras/{ano}/{sequencial}/itens e .../itens/{numeroItem}/resultados
Formato: JSON | Autenticação: Nenhuma
Dados disponíveis: item, niFornecedor (CNPJ/CPF vencedor), nomeRazaoSocialFornecedor, quantidadeHomologada, valorUnitarioHomologado, valorTotalHomologado, percentualDesconto — essencial para concentração de fornecedores
Identificador: numeroControlePNCP da contratação-mãe + numeroItem + sequencialResultado
Método de coleta: Chamada dependente (fan-out) após identificar novas contratações via /contratacoes/publicacao — sem polling incremental direto, requer join
```

```
Fonte: PNCP — Órgãos/Entidades
URL: https://pncp.gov.br/api/consulta/v1/orgaos/{cnpj}
Formato: JSON | Autenticação: Nenhuma
Dados disponíveis: dados cadastrais do órgão/entidade por CNPJ
Identificador: CNPJ do órgão
Atualização: não encontrado/indisponível (sem confirmação de data de atualização cadastral)
Método de coleta: Lookup sob demanda (cache local de metadados de órgãos de saúde relevantes)
```

```
Fonte: PNCP em Dados Abertos (arquivos CSV, canal alternativo à API)
URL: https://www.gov.br/pncp/pt-br/acesso-a-informacao/dados-abertos
API: Não é API — download direto de CSV por tema (WebFetch retornou 401 nesta pesquisa; conteúdo via busca)
Formato: CSV | Autenticação: Nenhuma
Atualização: Variável por tema, sem SLA único
Dados disponíveis: Itens do PCA, contratos, atas — dados pulverizados, sem chave de junção fácil entre arquivos (crítica da Transparência Brasil, jun/2024)
Método de coleta: Não recomendado como fonte primária do pipeline incremental; útil só para backfill pontual se a API de consulta não cobrir período retroativo necessário
```

## Tabela-resumo

| Fonte | API | Dados | Atualização | Autenticação | Limite | Prioridade |
|---|---|---|---|---|---|---|
| PNCP — Contratações/Licitações (publicação) | GET /v1/contratacoes/publicacao | Licitações por órgão, modalidade, valor, datas, UF/município | Tempo próximo ao real; instabilidades intermitentes reportadas (2026) | Nenhuma | Não documentado formalmente; backoff recomendado, ~50/página | Alta |
| PNCP — Contratos | GET /v1/contratos (+/atualizacao) | Contratos, fornecedor (CNPJ/CPF), valores, vigência, aditivos | Conforme publicação | Nenhuma | Paginação 10–500/página | Alta |
| PNCP — Atas de Registro de Preços | GET /v1/atas (+/atualizacao) | Atas vinculadas a contratações, vigência | Conforme publicação | Nenhuma | Paginação 10–500/página | Alta |
| PNCP — Itens/Resultados | GET /v1/orgaos/{cnpj}/compras/{ano}/{sequencial}/itens[/resultados] | Item, fornecedor vencedor, valores homologados, desconto | Conforme homologação | Nenhuma | Chamada por contratação, sem paginação própria | Alta |
| PNCP em Dados Abertos (CSV) | Download de arquivos | Itens PCA, contratos, atas por tema | Variável, sem SLA único | Nenhuma | N/A | Alta |

## Fontes consultadas
- Manual de Integração PNCP v2.6: https://pncp.gov.br/manual/pt-br/latest/singlehtml/
- Manual — página oficial: https://www.gov.br/pncp/pt-br/central-de-conteudo/manuais/manual-de-integracao-pncp
- Gist Micael106: https://gist.github.com/Micael106/04a3e5515057ab11ea8797603682f0bd
- Manual v1.0.0 (PDF, espelho UFSC): https://repositorio.ufsc.br/bitstream/item/51718abf-525e-4867-a7dd-035657231915/
- Swagger consulta: https://pncp.gov.br/api/consulta/swagger-ui/index.html
- Swagger envio/homologação: https://treina.pncp.gov.br/api/pncp/swagger-ui/index.html
- GitHub SHJordan/api-pncp-php: https://github.com/SHJordan/api-pncp-php
- Blog Lisix: https://blog.lisix.com.br/como-usar-a-api-de-dados-abertos-do-pncp-para-montar-seu-proprio-radar-de
- statuslicitacoes.com.br/api-pncp
- GestGov (timeouts/instabilidade): https://gestgov.discourse.group/t/api-do-pncp-alguem-mais-enfrentando-timeouts-e-instabilidade/35229
- PNCP Dados Abertos: https://www.gov.br/pncp/pt-br/acesso-a-informacao/dados-abertos
- Transparência Brasil — recomendações técnicas (PDF, jun/2024)
- Transparência Brasil — nota de imprensa sobre acessibilidade dos dados abertos
- Transparência Brasil — qualidade de dados (PDF, dez/2024, não lido em detalhe)
- Tabelas de domínio PNCP: https://pncp.gov.br/app/entidades-dominio

## Ressalvas
Dois pontos não totalmente verificados: valor exato do rate limit (fontes divergem entre 5s e 5min) e conteúdo integral do relatório "Qualidade de dados" da Transparência Brasil (PDF não renderizável no ambiente de pesquisa).
