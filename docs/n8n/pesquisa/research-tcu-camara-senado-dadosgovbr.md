# Pesquisa: TCU, Câmara, Senado, dados.gov.br

Pesquisa em 2026-09-02. Endpoints **[TESTADO]** foram chamados de fato nesta sessão; **[DOC]** confirmados só por documentação/busca.

## 1. TCU — além da certidão já integrada

### Acórdãos [TESTADO]
```
Fonte: TCU — Acórdãos
URL: https://dados-abertos.apps.tcu.gov.br/api/acordao/recupera-acordaos
API: REST/GET, parâmetros inicio (offset) e quantidade
Documentação: https://sites.tcu.gov.br/dados-abertos/webservices-tcu/
Formato: JSON | Autenticação: Nenhuma
Rate limit: Não documentado; janela de manutenção 20h-21h para "alguns serviços"
Paginação: offset-based via inicio/quantidade
Atualização: Contínua — testado: Acórdão 2401/2026, sessão de 02/09/2026, mesmo dia da consulta
Dados disponíveis: tipo, ano, número, colegiado, data da sessão, relator, situação, ementa, URLs RTF/PDF
Identificador: key (ex. "ACORDAO-COMPLETO-2777438"), numeroAcordao+anoAcordao
Método de coleta: Polling incremental via inicio/quantidade; sem filtro estruturado por assunto — busca textual pós-fetch na ementa (ex. "fraude", "desvio", "superfaturamento")
```
Teste real retornou acórdão sobre "FRAUDE NA CONCESSÃO DE BENEFÍCIOS PREVIDENCIÁRIOS... CONTAS IRREGULARES, COM DÉBITO E MULTA".

### Responsáveis inidôneos/inabilitados/contas irregulares/fins eleitorais [DOC]
```
Fonte: TCU — Registros de sanções a responsáveis (pessoa física e jurídica)
URL: https://certidoes.apps.tcu.gov.br/api/publico/responsaveis-inidoneos
     .../responsaveis-inabilitados
     .../responsaveis-contas-irregulares
     .../responsaveis-fins-eleitorais
API: REST/POST, corpo JSON (parteNome, cpf, cnpj, uf, municipio — todos opcionais)
Autenticação: Nenhuma (não confirmada em teste direto)
Dados disponíveis: nome, CPF/CNPJ, UF, município, processo, datas de início/fim da sanção, acórdão de referência
Identificador: CPF/CNPJ + número do processo
ACHADO CHAVE: são endpoints de BUSCA, não só verificação pontual — permitem varredura periódica para DESCOBRIR novos sancionados (diff de snapshot), diferente do endpoint de certidão já integrado que só confirma um CNPJ conhecido
```

### Jurisprudência selecionada/Súmulas (bulk) [DOC]
```
URL: https://sites.tcu.gov.br/dados-abertos/jurisprudencia/
API: Não há REST — download direto de CSV
Formato: CSV | Autenticação: Nenhuma
Método de coleta: Download periódico completo (full refresh), fallback/reconciliação do endpoint de Acórdãos
```

### LicitaCon — correção importante [DOC]
```
NÃO é um sistema do TCU. É um sistema originado no TCE-RS, adotado por Tribunais de Contas ESTADUAIS/municipais (TCE-RS, TCE-PE, TCE-RJ, TCM-SP etc.), cada um com portal próprio, sem padronização nacional única.
Método de coleta: se necessário, integrar TCE por TCE — tratar como trabalho futuro fora do escopo desta entrega; para licitações nacionais centralizadas, usar PNCP (já coberto em pesquisa separada).
```

## 2. Câmara dos Deputados — API Dados Abertos [TESTADO]

```
Fonte: Câmara dos Deputados — API Dados Abertos
URL: https://dadosabertos.camara.leg.br/api/v2/
API: REST — /deputados, /deputados/{id}/despesas, /proposicoes, /proposicoes/{id}/autores, /votacoes, /partidos, /blocos, /frentes, /orgaos, /eventos, /legislaturas, /referencias/*
Documentação: https://dadosabertos.camara.leg.br/swagger/api.html ; https://github.com/CamaraDosDeputados/dados-abertos
Formato: JSON (padrão) ou XML — NÃO há OData
Autenticação: Nenhuma (100% aberta)
Rate limit: Nenhum limite numérico documentado; header retry-after:30 presente em toda resposta 200 (parece sugestão estática de polling, não throttling — nenhum 429 observado)
Paginação: HTTP Link header (rel=self/next/first/last) + X-Total-Count; testado: 513 deputados na legislatura atual; cache-control: public, max-age=1800
Atualização: Despesas CEAP diárias (documentado); deputados/proposições quase tempo real
Dados disponíveis: deputados (nome, partido, UF, email, foto), despesas CEAP (fornecedor, CNPJ, valor, tipo, documento), proposições+autores, votações, frentes, órgãos/comissões
Identificador: id numérico do deputado; cnpjCpfFornecedor em despesas — chave de cruzamento com fornecedores de saúde
Método de coleta: Polling incremental via paginação Link header; despesas iteradas por ano via /deputados/{id}/despesas?ano=. Bulk alternativo para backfill: http://www.camara.leg.br/cotas/Ano-{ano}.{json|csv|xml}.zip (dump anual completo de despesas de todos os deputados)
```
Testado: `/api/v2/deputados?pagina=1&itens=2` → 200 OK, paginação confirmada; `/api/v2/deputados/{id}/despesas?ano=2025` → schema `{"dados":[...],"links":[...]}` confirmado.

**Relevância:** CNPJ do fornecedor em despesas CEAP cruza com CNPJ verificado no TCU e com fornecedores de contratos/licitações em saúde — identifica deputados ligados a empresas sancionadas.

## 3. Senado Federal — Dados Abertos

**Limitação de verificação:** tentativas de conexão a `legis.senado.leg.br` e `www12.senado.leg.br` deram timeout de conexão TCP nesta sessão (possível bloqueio de rede do ambiente, não necessariamente indisponibilidade real). Recomenda-se validar em rede sem essa restrição antes de codificar.

```
Fonte: Senado Federal — API Dados Abertos (Legis)
URL: https://legis.senado.leg.br/dadosabertos
API: /senador/lista/atual(.json), /senador/lista/legislatura/{legislatura}(.json), /senador/{codigo}(.json), /senador/{codigo}/votacoes|mandatos|cargos|comissoes(.json), /materia/..., /materia/emendas/{id}
Documentação: https://legis.senado.leg.br/dadosabertos/docs/index.html
Formato: XML por padrão; JSON via header Accept ou sufixo .json
Autenticação: Nenhuma (documentada como pública)
Rate limit: não encontrado/indisponível
Paginação: sem padrão único — respostas costumam ser listas completas por recurso
Atualização: Plano de Dados Abertos do Senado 2026-2028 existe, periodicidade por endpoint não confirmada
Dados disponíveis: senadores, mandatos, cargos, comissões, votações nominais, matérias legislativas
Identificador: código do senador
Método de coleta: Polling por endpoint sem paginação padronizada — baixar listas completas periodicamente e diff local
```

### CEAPS (despesas de senadores) [DOC]
```
URL: https://www12.senado.leg.br/transparencia/dados-abertos-transparencia/dados-abertos-ceaps
API: Não encontrado endpoint REST dedicado — aponta para download de CSV/planilha via portal de transparência
Formato: CSV (bulk, por ano) | Autenticação: Nenhuma
Dados disponíveis: despesas de senadores com CNPJ/CPF de fornecedor, valor, tipo, data
Método de coleta: Download anual em massa (full refresh), análogo ao CEAP da Câmara
```

## 4. dados.gov.br — Catálogo Nacional (CKAN)

```
Fonte: dados.gov.br
Órgão: MGI — plataforma CKAN
URL: https://dados.gov.br
API: Historicamente CKAN Action API (/api/3/action/package_search, /package_show, /package_list); também há Swagger em /swagger-ui/index.html para API mais nova (não explorado em detalhe)
Formato: JSON
Autenticação: INCERTO — ver observação abaixo
Paginação: padrão CKAN start/rows (não confirmado nesta instância)
Atualização: contínua, por dataset
Dados disponíveis: catálogo de metadados de milhares de datasets (federal/estadual/municipal), incluindo saúde e anticorrupção
Método de coleta: consulta periódica a package_search para DESCOBRIR novos datasets relevantes — fonte meta/descoberta, não fonte de dados fim
```

**Observação crítica:** `https://dados.gov.br/` (raiz) respondeu 200 (SPA Vue.js via CloudFront), mas `/dataset` e `/api/3/action/package_search?q=saude` retornaram **401 Unauthorized** de forma consistente nesta sessão, mesmo variando User-Agent/Accept/Referer. Não determinado se é (a) exigência real de auth recente ou (b) bloqueio do ambiente de rede da pesquisa. **Recomenda-se teste manual no navegador antes de assumir que a API exige token.**

### CEIS/CNEP/Banco de Sanções (via Portal da Transparência) — nota de confirmação cruzada
```
Fonte: CEIS/CNEP/Banco de Sanções
Órgão: CGU
URL: https://bancodesancoes.cgu.gov.br/ (sistema atual) ; espelhado em https://portaldatransparencia.gov.br/sancoes/consulta e na API /api-de-dados/{ceis,cnep}
Autenticação: SIM — token via conta gov.br (Prata/Ouro ou CPF+senha+2FA)
Dados disponíveis: empresas/pessoas inidôneas e suspensas (CEIS), sanções por atos lesivos (CNEP/Lei 12.846/2013) — mais abrangente que TCU sozinho, cobre sanções de QUALQUER órgão
Método de coleta: complemento natural ao TCU (que só cobre inidoneidade por decisão própria); requer cadastro de token — fricção operacional a mais
```
(Consistente com o achado já detalhado na pesquisa de Portal da Transparência/CGU.)

## Tabela-resumo

| Fonte | API | Dados | Atualização | Autenticação | Limite | Prioridade |
|---|---|---|---|---|---|---|
| TCU — Acórdãos | REST/JSON, offset-based | Jurisprudência, ementas, relator, situação | Diária/contínua (testado mesmo dia) | Nenhuma | Não documentado; janela manutenção 20h-21h | Alta |
| TCU — Responsáveis inidôneos/inabilitados/contas irregulares | REST/JSON, POST com filtros | Sanções a PF/PJ, busca proativa (não só verificação pontual) | Não documentada (D+1 provável) | Nenhuma | Não documentado | Alta |
| TCU — Jurisprudência/Súmulas | CSV bulk | Base consolidada de decisões | Não especificada | Nenhuma | N/A | Média |
| LicitaCon (não é do TCU) | Fragmentado por TCE estadual | Licitações/contratos estaduais/municipais | Varia | Varia | Varia | Média (fora de escopo v1) |
| Câmara dos Deputados API v2 | REST/JSON, Link header pagination | Deputados, despesas CEAP (fornecedor+CNPJ+valor), proposições, votações | Diária (CEAP)/tempo real | Nenhuma | Sem limite numérico; cache 30min | Média |
| Senado — Legis API | REST/JSON ou XML | Senadores, mandatos, comissões, matérias, votações | Não confirmada | Nenhuma | Não documentado | Média |
| Senado — CEAPS | CSV bulk | Despesas de senadores por fornecedor | Não confirmada | Nenhuma | N/A | Média |
| dados.gov.br — Catálogo CKAN | REST/JSON, package_search | Metadados/descoberta de datasets de todos os órgãos | Contínua por dataset | Incerto (401 observado, não confirmado como definitivo) | Não documentado | Média |
| CGU — CEIS/CNEP/Banco de Sanções | REST/JSON (Portal Transparência) | Sanções por qualquer órgão (mais abrangente que TCU sozinho) | Contínua | SIM — token gov.br | 20.000 registros/consulta (CSV) | Alta |

## Observações finais

1. **Maior achado acionável:** endpoints de busca de responsáveis do TCU (inidôneos/inabilitados/contas irregulares) permitem migrar de "verificação pontual de CNPJ conhecido" para "descoberta contínua de novos sancionados" — mudança arquitetural relevante para o n8n.
2. CGU/CEIS-CNEP é o dado de sanções mais abrangente, mas o único que exige autenticação via conta gov.br.
3. Câmara é a fonte mais robusta tecnicamente (testada e funcional em tempo real nesta sessão).
4. Senado não pôde ser testado diretamente (bloqueio de rede do ambiente) — validar antes de codificar.
5. dados.gov.br teve 401 inesperado em rotas de API — pendência de verificação manual antes de depender dele no pipeline.
6. LicitaCon não é do TCU — é descentralizado por TCE, muda o escopo de qualquer integração de licitações subnacionais.
