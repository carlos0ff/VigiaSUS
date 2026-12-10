# Relatório de Pesquisa — Fontes de Dados para Monitoramento Contínuo (n8n)

**Data da pesquisa:** 2026-09-02
**Método:** OpenAPI spec oficial extraída diretamente de `https://api.portaldatransparencia.gov.br/v3/api-docs` (fonte primária, 106 endpoints mapeados), complementada por WebSearch/WebFetch em documentação oficial e comunitária.

---

## 1. Portal da Transparência — `api-de-dados`

### 1.1 Visão geral da API (válida para todos os endpoints abaixo)

- **Base URL:** `https://api.portaldatransparencia.gov.br`
- **Autenticação:** header `chave-api-dados` (apiKey), obtida em `http://www.portaldatransparencia.gov.br/api-de-dados/cadastrar-email` via conta gov.br (nível Prata/Ouro ou CPF+senha com 2FA); chave enviada por e-mail.
- **Rate limit** (reportado por múltiplas fontes comunitárias, não localizei página oficial única que consolide isso, mas os números são consistentes entre fontes independentes): 700 req/min entre 00:00–06:00, 400 req/min no restante do dia, 180 req/min para "APIs restritas"; excesso gera suspensão do token por 8h. **Marco como confiável mas não 100% oficial-primário.**
- **Paginação:** parâmetro `pagina` (integer, obrigatório na maioria dos endpoints, default 1). Tamanho fixo de página **não confirmado oficialmente na spec** (a OpenAPI não expõe `tamanhoPagina`); fontes comunitárias citam 15 registros/página, mas isso não pôde ser verificado na especificação oficial — **não encontrado/indisponível de forma autoritativa**.
- **Formato:** JSON (todas as respostas testadas). Existe também exportação CSV em massa via `/download-de-dados/*` (fora da API REST), limitada a 20.000 registros por arquivo.
- **Filtros de data:** formato `DD/MM/AAAA`, presentes na maioria (não todos) dos endpoints como `dataInicial`/`dataFinal` — suporta consulta incremental por período em boa parte dos recursos.
- **Versão da API no momento da pesquisa:** 1.30.0 (segundo página do Conecta gov.br) / OpenAPI info version "1.0" no spec.

### Ficha: Contratos
```
Fonte: Portal da Transparência — Contratos
Órgão: CGU (Controladoria-Geral da União)
URL: https://portaldatransparencia.gov.br/api-de-dados/contratos
API: REST/JSON, GET /api-de-dados/contratos
Documentação: https://api.portaldatransparencia.gov.br/swagger-ui/index.html ; https://api.portaldatransparencia.gov.br/v3/api-docs (OpenAPI)
Formato: JSON
Autenticação: header chave-api-dados
Rate limit: ~400-700 req/min (não 100% oficial confirmado)
Paginação: parâmetro "pagina" (int, obrigatório)
Atualização: não documentada explicitamente; execução orçamentária divulgada com defasagem D-1/D+1
Dados disponíveis: contratos do Poder Executivo Federal — filtros dataInicial, dataFinal (vigência), codigoOrgao (SIAFI, obrigatório)
Identificador: codigoOrgao (SIAFI); sub-recurso /contratos/cpf-cnpj localiza contratos por CNPJ/CPF do contratado
Método de coleta: polling agendado por órgão (varrer /api-de-dados/orgaos-siafi), filtro incremental por dataInicial/dataFinal
```
Sub-recursos: `/contratos/{id}`, `/contratos/numero`, `/contratos/cpf-cnpj`, `/contratos/processo`, `/contratos/apostilamento`, `/contratos/termo-aditivo`, `/contratos/itens-contratados`, `/contratos/documentos-relacionados`.

### Ficha: Convênios
```
Fonte: Portal da Transparência — Convênios
Órgão: CGU
URL: https://portaldatransparencia.gov.br/api-de-dados/convenios
API: REST/JSON, GET /api-de-dados/convenios
Documentação: https://api.portaldatransparencia.gov.br/swagger-ui/index.html
Formato: JSON
Autenticação: header chave-api-dados
Paginação: parâmetro "pagina" (obrigatório)
Dados disponíveis: convênios/instrumentos de repasse. Filtros ricos: dataInicial/Final, dataUltimaLiberacaoInicial/Final, dataVigenciaInicial/Final, convenente (nome ou CNPJ), tipoConvenente, numero, codigoOrgao, uf, codigoIBGE, situacao, tipoInstrumento, funcao, subfuncao, valorLiberadoDe/Ate, valorTotalDe/Ate
Identificador: convenente (aceita CNPJ), codigoIBGE — muito relevante para cruzar com estabelecimentos municipais
Método de coleta: polling incremental por dataUltimaLiberacaoInicial/Final ou dataVigenciaInicial/Final; filtra direto por UF/município
```
Sub-recursos: `/convenios/id`, `/numero`, `/numero-original`, `/numero-processo`, `/tipo-instrumento`.

### Ficha: Licitações
```
Fonte: Portal da Transparência — Licitações
Órgão: CGU
URL: https://portaldatransparencia.gov.br/api-de-dados/licitacoes
API: REST/JSON, GET /api-de-dados/licitacoes
Formato: JSON
Autenticação: header chave-api-dados
Paginação: parâmetro "pagina" (obrigatório)
Dados disponíveis: filtros dataInicial, dataFinal, codigoOrgao (SIAFI, obrigatório)
Identificador: codigoOrgao — sem busca direta por CNPJ neste endpoint-raiz; /licitacoes/participantes mostra CNPJs por licitação (id)
Método de coleta: polling por órgão + intervalo de data; achar licitações de um CNPJ exige indexar via /participantes após coleta por órgão
```
Sub-recursos: `/licitacoes/{id}`, `/participantes`, `/itens-licitados`, `/empenhos`, `/contratos-relacionados-licitacao`, `/modalidades`, `/ugs`, `/por-processo`, `/por-ug-modalidade-numero`.

### Ficha: Servidores Públicos
```
Fonte: Portal da Transparência — Servidores
Órgão: CGU
URL: https://portaldatransparencia.gov.br/api-de-dados/servidores ; /servidores/remuneracao
Formato: JSON
Autenticação: header chave-api-dados
Paginação: parâmetro "pagina" (obrigatório)
Atualização: folha de pagamento tipicamente mensal (estimado)
Dados disponíveis: cadastro (tipoServidor, situacaoServidor, cpf, nome, cargo, orgaoExercicio/Lotacao) e remuneração por CPF/id + mesAno (obrigatório)
Identificador: cpf; id (idServidorAposentadoPensionista)
Método de coleta: polling mensal por mesAno; cruzar dirigentes de estabelecimentos CNES com cargos públicos concomitantes (conflito de interesse)
```

### Ficha: Viagens a Serviço
```
Fonte: Portal da Transparência — Viagens
URL: /api-de-dados/viagens ; /viagens-por-cpf
Formato: JSON | Autenticação: chave-api-dados | Paginação: "pagina" obrigatório
Dados disponíveis: dataIdaDe/Ate, dataRetornoDe/Ate (obrigatórios), codigoOrgao (obrigatório)
Identificador: cpf, codigoOrgao
Prioridade: baixa para este projeto (tangencial ao escopo saúde/CNES)
```

### Ficha: Cartão de Pagamento do Governo Federal (CPGF)
```
Fonte: Portal da Transparência — Cartões de Pagamento
URL: /api-de-dados/cartoes
Formato: JSON | Autenticação: chave-api-dados | Paginação: "pagina" obrigatório
Dados disponíveis: mesExtratoInicio/Fim, dataTransacaoInicio/Fim, tipoCartao, codigoOrgao, cpfPortador, cpfCnpjFavorecido, valorDe/Ate
Identificador: cpfCnpjFavorecido — busca direta por CNPJ do favorecido
Método de coleta: polling incremental por dataTransacaoInicio/Fim + filtro cpfCnpjFavorecido para CNPJs de interesse
```

### Ficha: Emendas Parlamentares
```
Fonte: Portal da Transparência — Emendas Parlamentares
URL: /api-de-dados/emendas ; /emendas/documentos/{codigo}
Formato: JSON | Autenticação: chave-api-dados | Paginação: "pagina" obrigatório
Dados disponíveis: codigoEmenda, numeroEmenda, nomeAutor, tipoEmenda, ano, codigoFuncao, codigoSubfuncao
Identificador: codigoEmenda/numeroEmenda — não filtra por CNPJ do executor diretamente, requer cruzar com /documentos/{codigo}
Observação: alta relevância temática (emendas da bancada da saúde são vetor clássico de direcionamento de recursos ao SUS), mas exige junção com despesas para achar CNPJ executor
```

### Ficha: Pessoa Jurídica / Pessoa Física (espelho do Portal)
```
URL: /api-de-dados/pessoa-juridica?cnpj= ; /pessoa-fisica?cpf=
Formato: JSON | Autenticação: chave-api-dados | Paginação: não paginado (consulta pontual)
Observação: espelho, não é fonte primária de CNPJ (usar RFB para dados cadastrais completos)
Método de coleta: lookup on-demand (não é para sync contínuo)
```

---

## 2. Sanções CGU: CEIS, CNEP, CEPIM (+ CEAF, Acordos de Leniência)

**Achado principal:** CEIS, CNEP e CEPIM são expostos como endpoints REST dentro da própria API do Portal da Transparência (mesma auth `chave-api-dados`), não em um sistema CGU separado. Desde 01/06/2023 a fonte é o "Banco de Sanções" unificado (CEIS, CNEP, CEAF). Existe também exportação CSV bulk via `/download-de-dados/{ceis|cnep|cepim}` (máx. 20.000 registros/arquivo).

### Ficha: CEIS
```
Fonte: CEIS - Cadastro Nacional de Empresas Inidôneas e Suspensas
Órgão: CGU
URL: https://portaldatransparencia.gov.br/api-de-dados/ceis ; bulk: /download-de-dados/ceis
Documentação: dicionário: https://www.portaldatransparencia.gov.br/pagina-interna/603412-dicionario-de-dados-sancoes-ceis
Formato: JSON (API) / CSV (bulk)
Autenticação: chave-api-dados (API)
Paginação: "pagina" obrigatório
Dados disponíveis: codigoSancionado (CNPJ/CPF), nomeSancionado, orgaoSancionador, dataInicialSancao, dataFinalSancao
Identificador: codigoSancionado — busca direta por CNPJ/CPF
Método de coleta: polling incremental por dataInicialSancao/Final, ou lookup pontual por CNPJ monitorado
```

### Ficha: CNEP
```
Fonte: CNEP - Cadastro Nacional de Empresas Punidas (Lei Anticorrupção 12.846/2013)
URL: /api-de-dados/cnep ; bulk: /download-de-dados/cnep
Formato: JSON/CSV | Autenticação: chave-api-dados | Paginação: "pagina" obrigatório
Dados disponíveis: mesma estrutura do CEIS (codigoSancionado, nomeSancionado, orgaoSancionador, datas)
Método de coleta: idêntico ao CEIS
```

### Ficha: CEPIM
```
Fonte: CEPIM - Entidades Privadas Sem Fins Lucrativos Impedidas
URL: /api-de-dados/cepim ; bulk: /download-de-dados/cepim
Formato: JSON/CSV | Autenticação: chave-api-dados | Paginação: "pagina" obrigatório
Dados disponíveis: cnpjSancionado, nomeSancionado, ufSancionado, orgaoEntidade
Identificador: cnpjSancionado
Atualização: sem filtro de data neste endpoint — sync incremental exige diff de snapshot
Observação: MUITO relevante — muitos estabelecimentos SUS filantrópicos/OSs são entidades sem fins lucrativos; CEPIM é indício direto de impedimento para convênios
```

### Ficha: Acordos de Leniência
```
URL: /api-de-dados/acordos-leniencia ; /{id}
Formato: JSON | Autenticação: chave-api-dados | Paginação: "pagina" obrigatório
Dados disponíveis: cnpjSancionado, nomeSancionado, situacao, dataInicialSancao, dataFinalSancao
Método de coleta: polling por período/CNPJ, mesmo padrão de CEIS/CNEP
```

**CEAF** (`/api-de-dados/ceaf`, `/ceaf/{id}`) — expulsões de servidores federais (não empresas); relevante para cruzar dirigentes/gestores de saúde expulsos do serviço público.

---

## 3. Receita Federal / Dados Públicos de CNPJ

### 3.1 Fonte oficial (bulk, sem API de consulta unitária)
```
Fonte: Dados Públicos de CNPJ - Receita Federal do Brasil
Órgão: RFB / Ministério da Fazenda
URL: https://www.gov.br/receitafederal/dados (URL antiga dadosabertos.rfb.gov.br/CNPJ/ descontinuada/migrada ~jan/2026, segundo relatos de terceiros)
API: NÃO possui API REST de consulta unitária oficial — disponibilização em lote, mensal
Documentação: https://www.gov.br/receitafederal/dados/cnpj-metadados.pdf ; https://dados.gov.br/dados/conjuntos-dados/cadastro-nacional-da-pessoa-juridica---cnpj
Formato: CSV (.zip, fragmentado em ~10 partes por tabela)
Autenticação: nenhuma (download público)
Rate limit: não aplicável
Paginação: não aplicável (arquivo completo por tabela/mês)
Atualização: mensal (republicação completa da base, não incremental)
Dados disponíveis: empresas, estabelecimentos, socios, simples (Simples Nacional/MEI), cnaes, natureza jurídica, municípios, países, motivos de situação, qualificações de sócios
Identificador: CNPJ básico (8 primeiros dígitos) como chave de junção entre tabelas
Método de coleta: download mensal do snapshot completo + carga em staging; NÃO serve para polling incremental por evento — é fonte de verdade para enriquecimento cadastral em lote (job mensal n8n)
```

### 3.2 Proxies públicos não-oficiais (consulta unitária em tempo real)
```
Fonte: BrasilAPI - CNPJ
Órgão: Projeto comunitário (não-governamental)
URL: https://brasilapi.com.br/api/cnpj/v1/{cnpj}
Documentação: https://brasilapi.com.br/docs
Formato: JSON | Autenticação: nenhuma
Rate limit: sem número documentado; bloqueia abuso/scraping heuristicamente — pedem para não fazer full-scan automatizado
Testado nesta pesquisa: 200 OK com CNPJ 00000000000191 (Banco do Brasil), dados completos (razão social, QSA, CNAE, situação cadastral, endereço, capital social, regime tributário)
Atualização: depende da defasagem do snapshot mensal RFB; não é tempo real
Método de coleta: lookup on-demand (complemento leve ao bulk RFB) — RESSALVA: serviço não-oficial, não deve ser fonte única para decisões de fraude, risco de indisponibilidade sem aviso
```
```
Fonte: Minha Receita - CNPJ
Órgão: Projeto comunitário open-source, auto-hospedável
URL: https://minhareceita.org/{cnpj}
Documentação: https://docs.minhareceita.org/
Formato: JSON | Autenticação: nenhuma
Rate limit: "no service level guarantees"
Método de coleta: auto-hospedável (código aberto, Codeberg) alimentado pelo bulk RFB — opção interessante para rodar instância própria; senão, usar só como fallback
```

**Recomendação de arquitetura:** ingestão mensal do bulk oficial RFB como fonte de verdade batch + BrasilAPI como fallback de enriquecimento pontual para CNPJs novos entre janelas mensais. Nunca inverter essa prioridade (BrasilAPI/Minha Receita são terceiros sem SLA).

---

## 4. Tabela-resumo

| Fonte | API | Dados | Atualização | Autenticação | Limite | Prioridade |
|---|---|---|---|---|---|---|
| Contratos (Transparência) | REST/JSON `/contratos` | Contratos Executivo Federal por órgão+data; sub-recurso por CNPJ | Não documentada (D-1/D+1 estimado) | chave-api-dados | ~400-700 req/min (não oficial) | Alta |
| Convênios (Transparência) | REST/JSON `/convenios` | Repasses, filtro rico por CNPJ/UF/IBGE/valor | Não documentada | chave-api-dados | idem | Alta |
| Licitações (Transparência) | REST/JSON `/licitacoes` | Licitações por órgão+data; participantes por CNPJ (sub-recurso) | Não documentada | chave-api-dados | idem | Média |
| Servidores (Transparência) | REST/JSON `/servidores` | Cadastro + remuneração por CPF/mês | Mensal (estimado) | chave-api-dados | idem | Média |
| Viagens (Transparência) | REST/JSON `/viagens` | Viagens por órgão + janela de datas | Não documentada | chave-api-dados | idem | Baixa |
| Cartão Pagamento CPGF (Transparência) | REST/JSON `/cartoes` | Transações por CNPJ/CPF favorecido | Não documentada | chave-api-dados | idem | Média |
| Emendas Parlamentares (Transparência) | REST/JSON `/emendas` | Emendas por ano/autor/função | Não documentada | chave-api-dados | idem | Alta |
| CEIS (Transparência) | REST/JSON `/ceis` + CSV bulk | Empresas/pessoas inidôneas, busca por CNPJ/CPF | Não documentada (Banco de Sanções unificado 06/2023) | chave-api-dados | idem | Alta |
| CNEP (Transparência) | REST/JSON `/cnep` + CSV bulk | Empresas punidas (Lei 12.846/2013), busca por CNPJ/CPF | Não documentada | chave-api-dados | idem | Alta |
| CEPIM (Transparência) | REST/JSON `/cepim` + CSV bulk | Entidades sem fins lucrativos impedidas, por CNPJ | Sem filtro de data (diff de snapshot) | chave-api-dados | idem | Alta |
| Acordos de Leniência (Transparência) | REST/JSON `/acordos-leniencia` | Empresas em leniência, por CNPJ/período | Não documentada | chave-api-dados | idem | Média |
| Pessoa Jurídica/Física (Transparência) | REST/JSON `/pessoa-juridica`, `/pessoa-fisica` | Espelho cadastral básico | Não documentada | chave-api-dados | idem | Baixa |
| Dados Públicos CNPJ (RFB, bulk) | Sem API — CSV em lote | Cadastro completo: empresas, estabelecimentos, sócios, Simples/MEI, CNAE | Mensal (republicação completa) | Nenhuma | N/A (arquivo estático) | Alta |
| BrasilAPI CNPJ | REST/JSON `/api/cnpj/v1/{cnpj}` | Espelho RFB, consulta unitária tempo real | Depende do snapshot RFB | Nenhuma | Sem limite publicado, anti-abuso heurístico | Média (fallback) |
| Minha Receita | REST/JSON `/{cnpj}` | Espelho RFB, auto-hospedável | Depende do snapshot RFB | Nenhuma | Sem SLA | Baixa/Média (fallback, self-host) |

---

## Observações metodológicas e limitações

1. Fonte mais confiável: OpenAPI spec oficial do Portal da Transparência (`v3/api-docs`), obtida via requisição HTTP direta nesta sessão (200 OK, 106 paths mapeados).
2. Rate limit exato do Portal da Transparência não confirmado em página oficial única (WebFetch falhou em SPAs gov.br); números (400/700/180 req-min, bloqueio 8h) consistentes entre múltiplas fontes secundárias — recomenda-se validação empírica antes de dimensionar o scheduler do n8n.
3. Frequência de atualização da maioria dos endpoints (sanções, contratos, convênios, licitações, cartões, emendas) não é documentada explicitamente pela CGU — recomenda-se polling diário conservador com deduplicação por diff, em vez de assumir cadência oficial.
4. CEIS/CNEP/CEPIM confirmados como parte do mesmo `api-de-dados` do Portal da Transparência (não um domínio CGU separado), via inspeção da spec OpenAPI.
5. Mudança de layout/URL da RFB (~jan/2026) é informação de fonte secundária (issue de terceiros); recomenda-se checagem manual de `https://www.gov.br/receitafederal/dados` antes de implementar o job de ingestão (WebFetch não confirmou estrutura exata por ser SPA).
