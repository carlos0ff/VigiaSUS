# Auditoria técnica do VigiaSUS — 24/11/2026

Escopo: código no branch `estado-vps` (commit `a5f199e`) mais o arquivo não versionado `intelligence/dossie.py`.
Material examinado: `intelligence/*.py`, controllers, serviços e entidades de `backend/src/main/java/com/saude/vigisus`,
`frontend/build-vps/nginx.conf`, `deploy/vps/docker-compose.yml` e `docker-compose.estado-vps.yml`.
Não houve execução contra dados reais. Nenhuma resposta de API em produção, log ou dump de banco foi analisado.

Convenções: **[FATO]** = observado no código; **[RISCO]** = consequência possível do fato; **[INCONSISTÊNCIA]** =
camadas que discordam; **[HIPÓTESE]** = depende de verificação; `[DADO AUSENTE / LACUNA DOCUMENTAL]` = falta material.

---

## 1. Sumário executivo

O VigiaSUS tem dois serviços com posturas de segurança opostas:

- **`intelligence/` (Python)** tem autenticação por perfil (leitor/analista/revisor), cookie assinado `HttpOnly;
  SameSite=Strict`, verificação de origem em POST, criptografia AES-GCM em repouso, versionamento otimista e cálculos
  monetários em `Decimal`. Os problemas encontrados são pontuais: limite de login compartilhado por todos os usuários,
  expurgo por data de criação que apaga investigações ativas e síntese por IA síncrona que estoura o timeout do gunicorn.
- **`backend/` (Spring Boot)** não tem autenticação nenhuma (não há `spring-boot-starter-security` no `pom.xml`).
  Endpoints que disparam ingestões, avaliam regras, mudam a situação de alertas e apagam relatórios ficam acessíveis a
  qualquer pessoa pelo proxy `/api/` do nginx, com CORS `*`. **É o achado mais grave.**

| # | Achado | Eixo | Criticidade |
|---|--------|------|-------------|
| S1 | Backend sem autenticação, com rotas de escrita expostas publicamente | Segurança | **Crítico** |
| S2 | CORS `allowedOriginPatterns("*")` em `/api/**` | Segurança | Alto |
| S3 | Cada POST recusado grava uma linha em `sincronizacoes_fonte`: crescimento ilimitado do banco | Abuso | Alto |
| S4 | Limite de login do intelligence conta por IP do proxy: 20 tentativas/min bloqueiam todos os usuários | Segurança | Alto |
| D1 | Expurgo apaga investigações pela data de **criação**, mesmo ativas | Dados | Alto |
| A1 | Síntese por IA síncrona (vários ciclos de 120 s) contra o timeout de 240 s do gunicorn | API | Médio |
| A2 | Síntese por IA é descartada em silêncio na próxima coleta | Regra de negócio | Médio |
| V1 | `Double` e `String.format` dependente de locale na trilha legada de alertas | Valores | Médio |
| S5 | Painel do intelligence aceita filtro por CPF para o perfil leitor: revela se um CPF consta nos casos | Privacidade | Médio |
| V2 | Corpo JSON lido como `float`: perda de precisão acima de ~15 dígitos significativos | Valores | Baixo |
| X1 | `dossie.py` (novo, não versionado) diverge de `analysis.py` em ADITIVO e no formato das datas | Inconsistência | Médio (antes do merge) |

---

## 2. Linha do tempo / fluxo crítico identificado

### 2.1 Fluxo do backend (sem autenticação)

1. Internet → nginx do frontend (`frontend/build-vps/nginx.conf`, `location /api/` → `backend:8080`).
2. `POST /api/fontes/{codigo}/sincronizar` → `FonteDadosController.sincronizar` → `SincronizacaoService.disparar`.
3. `disparar` (linhas 42–53) confere `existsByFonteAndStatus(EM_EXECUCAO|AGENDADA)`. Se já existe execução, chama
   `registrarRecusa`, que faz `save` de uma nova linha `IGNORADA` (linhas 77–80). Se não existe, salva `AGENDADA` e
   dispara o adaptador depois do commit.
4. O adaptador grava em `fonte_respostas` / `fonte_registros` via `RegistroFonteStore.salvar`.
5. Após o commit, `AvaliacaoAposIngestao` reavalia as regras, criando ou atualizando `alertas_monitoramento`.
6. Qualquer pessoa pode então fazer `PATCH /api/monitoramento/alertas/{id}` e mudar a situação para `DESCARTADO` ou
   `CONFIRMADO` (`AlertaMonitoramentoController.atualizarSituacao`).

### 2.2 Fluxo do intelligence (autenticado)

1. `POST /api/intelligence/login`: PBKDF2 com 600 mil iterações e cookie HMAC de 1 h (`app.py:101-122`).
2. `POST /analyze` (analista/revisor) → `investigations.collect`: busca nas fontes **fora** da transação, depois
   `analysis.analyze` e `store.save(case, state, expected)` com checagem de versão dentro de `BEGIN IMMEDIATE`.
3. `POST /cases/{id}/review` (revisor): grava a decisão por alerta; a situação passa a `revisada` quando todos os
   alertas foram decididos sem "diligenciar".
4. `POST /cases/{id}/synthesis`: chama `ia.sintetizar` **dentro da requisição** e salva uma nova versão.
5. Em toda requisição, `Store.purge(days)` apaga casos com `created < agora − retenção`.

---

## 3. Achados por eixo de análise

### 3.1 Dados, valores e cálculos (Agente 1)

**Mapa de valores**

| Camada | Tipo | Arredondamento | Onde |
|--------|------|----------------|------|
| Indicadores, alertas de monitoramento, orçamento (Java) | `BigDecimal` | `HALF_UP`, escala 2 nos percentuais, 6 no per capita | `MotorAuditoriaOrcamentaria.percentual` (l. 406–411), `TaxaPerCapita.calcular` |
| Alertas legados por estabelecimento (Java) | `double` / `Double` | nenhum; texto via `String.format("%,.2f")` | `AlertaDetector.java:117-133`, `TransparenciaItem.valorPago`, `AnaliseResponse.DespesaDto.valorPago` |
| Investigações (Python) | `Decimal` como string; `money()` arredonda para centavos com `ROUND_HALF_UP` | `analysis.py: amount`, `money` |
| Coletores Python | `json.loads(..., parse_float=Decimal)` | sem perda | `connectors.py` (Siconfi, Transparência) |
| Corpo de `/analyze` (documentos enviados) | `json.loads` sem `parse_float` → `float` → `str(float)` → `Decimal` | perda acima de ~15 dígitos | `app.py:37`, `analysis.normalize` |

**Achados**

- **V1 [FATO]** `AlertaDetector.detectarGastosPublicosElevados` soma `valorPago` em `double` e grava `valorEstimado`
  como **String** formatada com o locale padrão da JVM (`String.format("R$ %,.2f")`, l. 129–133).
  **[RISCO]** Na imagem `eclipse-temurin` sem locale definido, o texto sai como `R$ 1,234,567.89` (padrão americano) e
  fica persistido assim. O valor também não pode ser reagregado nem ordenado numericamente. Média criticidade, porque
  é trilha legada (`/api/estabelecimentos`).
- **V2 [FATO]** `app.body` (`app.py:37`) usa `json.loads` sem `parse_float=Decimal`. `normalize` aceita `float` e
  converte via `str()`. **[RISCO]** Um valor como `12345678901234567.89` vira `1.2345678901234568e+16`, ou seja,
  `12345678901234568`. O limite `abs(v) > 1e17` em `amount` deixa essa faixa entrar. Baixa criticidade: os coletores
  oficiais usam `Decimal`; o problema afeta só documentos enviados manualmente.
- **V3 [FATO]** `analysis.py`, regra `PAGO_ACIMA_CONTRATO`: a base é só o registro `CONTRATO` (exige exatamente um).
  **ADITIVO não entra na base.** **[RISCO]** Um contrato com aditivo de valor gera falso positivo. A diligência sugerida
  ("Verificar cobertura, aditivos…") reconhece isso, mas o valor do alerta superestima a diferença.
- **V4 [FATO]** Nomes de percentual divergem entre camadas. Em `AuditoriaOrcamentaria.Despesa`, `percentualPago` =
  pago/liquidado e `execucaoFinanceira` = pago/dotação atualizada (`MotorAuditoriaOrcamentaria.java:61`). Em
  `analysis.py`, `EXECUCAO_FINANCEIRA_PERCENTUAL` = pago/dotação. **[INCONSISTÊNCIA]** Os cálculos estão corretos, mas
  um "percentual pago" exibido sem rótulo explícito pode ser lido com o denominador errado.
  `[DADO AUSENTE]`: o código-fonte do frontend publicado, para conferir os rótulos.
- **V5 [FATO]** `RegistroFonteStore.salvar` faz um `insert` em `fonte_respostas` e N upserts em `fonte_registros` sem
  `@Transactional` no método. **[HIPÓTESE]** Uma falha no meio deixa a resposta gravada com só parte dos registros.
  Depende de o chamador (`JsonPublicoAdapter`, `ConsultasPublicasAdapter`, `FiorilliPncpAdapter`) rodar dentro de
  transação. `[DADO AUSENTE]`: `ExecutorIngestao.java` não foi lido por inteiro.

### 3.2 Rotas, contratos de API e regras de negócio (Agente 2)

**Matriz de rotas de escrita**

| Rota | Serviço | Autenticação | Validação | Concorrência | Risco |
|------|---------|--------------|-----------|--------------|-------|
| `POST /api/agente/pausar`, `/retomar`, `/executar` | backend | **nenhuma** | tipo de ciclo validado | `synchronized iniciar` | Crítico |
| `POST /api/fontes/{codigo}/sincronizar` | backend | **nenhuma** | fonte existe | check-then-insert sem trava | Crítico |
| `POST /api/fontes/{codigo}/testar-conexao` | backend | **nenhuma** | — | — | Alto (dispara chamada externa e devolve a mensagem da exceção) |
| `POST /api/fontes/fiorilli/sincronizar` | backend | **nenhuma** | `[DADO AUSENTE]` | — | Crítico |
| `POST /api/monitoramento/avaliar` e `/regras/{c}/avaliar` | backend | **nenhuma** | — | — | Alto (reavaliação completa, custosa) |
| `PATCH /api/monitoramento/alertas/{id}` | backend | **nenhuma** | enum de situação | sem `@Version` | Crítico (qualquer pessoa descarta alertas) |
| `POST /api/relatorios`, `DELETE /api/relatorios/{codigo}` | backend | **nenhuma** | campos obrigatórios | `existsByCodigo` + `unique` | Alto |
| `POST /api/intelligence/analyze` | intelligence | analista/revisor | filtros por fonte, limites | versão otimista | Baixo |
| `POST /cases/{id}/review` | intelligence | revisor | decisão em lista fechada | versão otimista | Baixo |
| `POST /cases/{id}/synthesis` | intelligence | analista/revisor | — | versão otimista | Médio (A1) |
| `POST /public/analyze` | intelligence | **nenhuma (por desenho)** | filtros validados | cache de 15 min | Médio (S6) |

**Achados**

- **A1 [FATO]** `ia.sintetizar` faz 1 + N chamadas a `_chamar` com `timeout=(5,120)` dentro da requisição
  (`app.py` → `investigations.synthesis`). O gunicorn roda com `--timeout 240` (`intelligence/Dockerfile`).
  **[RISCO]** Com mais de um lote, o worker é encerrado no meio, o cliente recebe erro do proxy e o trabalho se perde.
- **A2 [FATO]** `collect` monta o novo estado com `dict(id=…, objeto=…, registros=…, …, **result)` sem `sinteseIA`
  (`investigations.py`). **[INCONSISTÊNCIA]** A síntese salva numa versão desaparece na versão seguinte, sem aviso.
  Diferente das revisões, que são migradas explicitamente.
- **A3 [FATO]** `KeyError` (por exemplo `Store.version` → "Versão inexistente") cai em
  `except (ValueError,TypeError,KeyError,IndexError)` e vira **400** (`app.py`, `application`). **[INCONSISTÊNCIA]**
  Recurso inexistente deveria ser 404, como já é nas rotas `/public/`, que convertem `KeyError` em 404.
- **A4 [FATO]** `Store.wait_turn` levanta `RuntimeError("Fonte temporariamente ocupada")` (`storage.py`). Esse tipo não
  é tratado e vira **500** "Falha interna". Deveria ser 429 ou 503 com `Retry-After`.
- **A5 [FATO]** `disparar` faz check-then-insert (`existsByFonteAndStatus` → `save`) sem trava nem restrição única.
  **[RISCO]** Duas requisições simultâneas podem criar duas execuções `AGENDADA` da mesma fonte.
- **A6 [FATO]** `PATCH /alertas/{id}` aceita qualquer transição entre `ABERTO`, `EM_ANALISE`, `CONFIRMADO` e
  `DESCARTADO`, sem máquina de estados nem autoria (o `AlertaEvento` grava `origem="REVISAO"` sem usuário).
  **[RISCO]** O histórico de revisão não tem valor probatório: não diz quem decidiu.

### 3.3 Modelagem, entidades e relacionamentos (Agente 3)

**Mapa de entidades**

```
Backend (PostgreSQL via JPA + JdbcTemplate)
  FonteDados 1─N SincronizacaoFonte 1─1 fonte_respostas 1─N fonte_registros (fonte, chave)
  Indicador N─1 FonteDados ; Indicador 1─N ValorIndicador [uk: indicador, localidade, periodo]
  RegraAlerta N─1 Indicador (alvo e comparação), N─1 FonteDados
  AlertaMonitoramento N─1 RegraAlerta [uk: chave_deduplicacao] ; AlertaEvento(alerta_id) sem FK declarada
  Relatorio N─1 Indicador [uk: codigo]
  Estabelecimento 1─N Alerta (legado), 1─N ItemEstoque
  DemonstrativoFiscal [uk: ibge, exercicio, periodo, anexo, sha256]
  CicloAgente, EstadoAgente (linha única id=1)
Backend (Neo4j): EstabelecimentoNode  [DADO AUSENTE: schema.cypher lido só em parte]

Intelligence (SQLite cifrado)
  cases 1─N versions (payload AES-GCM, AAD = "case/n")
  cases 1─N evidence (AAD = case+ref)
  audit, cache, throttle, response_history (sem vínculo com case)
  Banco separado ".public" para consultas abertas; ".registros" para sanções/PEP
```

- **M1 [FATO]** `AlertaEvento.alertaId` é um `Long` simples, sem `@ManyToOne` nem FK (`AlertaEvento.java`). Os índices
  existem (`idx_evento_alerta`). **[RISCO]** Órfãos se alertas forem apagados; hoje não há rota de exclusão de alertas,
  então o risco é baixo.
- **M2 [FATO]** `spring.jpa.hibernate.ddl-auto=update` em `application.properties`, mais tabelas criadas por
  `RegistroFonteStore.run` com `create table if not exists`. **[RISCO]** O esquema evolui sem migrations versionadas; a
  remoção ou renomeação de colunas não é aplicada e o estado do banco não é reprodutível.
  `[DADO AUSENTE]`: não há Flyway nem Liquibase.
- **M3 [FATO]** `GET /api/fontes/{codigo}/registros` devolve `dados::jsonb` integral de `fonte_registros`
  (`RegistroFonteStore.listar`), sem autenticação. **[HIPÓTESE]** Se alguma fonte importada contiver dados pessoais
  (por exemplo, folha de servidores ou sócios), eles ficam públicos. `[DADO AUSENTE]`: amostra de `fonte_registros`
  por fonte.
- **M4 [FATO]** No intelligence, a visibilidade de cada perfil é aplicada só em `/cases/{id}` e nas versões
  (`visible_report`). `/dashboard` e `/cases` devolvem dados a qualquer perfil autenticado, e **não há controle de
  acesso por caso**: todo usuário vê todas as investigações. É uma escolha de desenho, mas não está documentada.
- **M5 [FATO]** Sócios da RFB são gravados com `nome` e CPF descaracterizado (`receita.py`). O caminho público
  `/public/analyze` com a fonte `receita-cnpj` devolve o estado completo, incluindo esses nomes, enquanto `/public/sancoes`
  recusa pessoas físicas ("Pessoas físicas exigem login"). **[INCONSISTÊNCIA]** A política de PII da área pública não é
  uniforme. O dado é público na origem, mas a regra declarada no código diz outra coisa.

### 3.4 Segurança, abuso e padrões suspeitos (Agente 4)

| ID | Red flag | Evidência | Criticidade |
|----|----------|-----------|-------------|
| S1 | Backend sem autenticação nem autorização; rotas de escrita, pausa do agente e exclusão de relatórios abertas | `pom.xml` sem `spring-boot-starter-security`; controllers da §3.2; nginx `location /api/` → `backend:8080` | **Crítico** |
| S2 | CORS `*` com POST: qualquer site pode chamar a API a partir do navegador da vítima | `AppConfig.addCorsMappings` (l. 59–60) | Alto |
| S3 | POST repetido em `/sincronizar` grava uma linha `IGNORADA` por chamada, sem rate limit: crescimento ilimitado de `sincronizacoes_fonte` e poluição do histórico do agente | `SincronizacaoService.registrarRecusa` (l. 77–80) | Alto |
| S4 | Limite de login usa `REMOTE_ADDR`; atrás do nginx (que não repassa `X-Real-IP` em `/api/intelligence/`) todos compartilham o mesmo IP. 20 tentativas por minuto de qualquer origem bloqueiam o login de todos. Tentativas válidas também contam. | `app.py:105-109`; `nginx.conf` bloco `^~ /api/intelligence/` | Alto |
| S5 | Perfil `leitor` pode filtrar `/dashboard?cpf=` e deduzir se um CPF aparece nas investigações; a rota não chama `require` | `app.py`, ramo `/cases` e `/dashboard` | Médio |
| S6 | `/public/analyze` sem autenticação dispara coletas externas de até 5.000 registros / 32 MB. Há fila por fonte (`wait_turn`) e cache de 15 min, mas não há limite por cliente: um atacante pode ocupar as fontes oficiais e o disco | `public_queries.query`, `investigations.fetch_source` | Médio |
| S7 | `testar-conexao` devolve `classe: mensagem` da exceção ao cliente; `server.error.include-message=always` | `FonteDadosController.testarConexao`; `application.properties` | Baixo |
| S8 | Senhas padrão (`vigisus123`) como fallback em `application.properties` e no README | `spring.neo4j.authentication.password`, `spring.datasource.password` | Médio (só se o ambiente não definir as variáveis) |
| S9 | Logout só apaga o cookie; o token segue válido até expirar (1 h), sem revogação no servidor | `app.py` `/logout`, `authenticate` | Baixo |
| S10 | Mudança de situação de alerta sem autoria nem trilha de usuário (A6): um descarte malicioso não é atribuível | `AlertaMonitoramentoController.atualizarSituacao` | Alto (combinado com S1) |

Controles presentes e adequados: cookie `HttpOnly; SameSite=Strict` com `Secure` fora do modo local; exigência de
`X-Requested-With: VigiaSUS` em todo POST do intelligence; `compare_digest` nas verificações de HMAC e senha; CPF
guardado como hash no log de consultas a sanções/PEP; AES-GCM com AAD por caso e versão; `allow_redirects=False` e
limite de tamanho nas respostas das fontes; bloqueio de imputação de crime nos textos da IA (`ia.IMPUTACOES`).

---

## 4. Inconsistências e lacunas documentais (Agente 5)

### 4.1 Achados confirmados (evidência direta no código)

S1, S2, S3, S4, S5, D1, A1, A2, A3, A4, A5, A6, V1, V2, V3, M2, M4, M5.

**D1 — expurgo de casos ativos** [FATO]: `Store.purge` executa `DELETE FROM cases WHERE created<?` (`storage.py`), e a
cascata remove versões e evidências. `created` é gravado só na primeira inserção (`INSERT OR IGNORE INTO cases`).
**[RISCO]** Uma investigação atualizada ontem, mas criada há mais de `INTELLIGENCE_RETENTION_DAYS` (padrão 365), é
apagada na próxima requisição, sem aviso. O `purge` também roda em **toda** requisição, inclusive nas de leitura.

### 4.2 Contradições entre camadas

| ID | Camada A diz | Camada B faz | Evidência |
|----|--------------|--------------|-----------|
| X1a | `analysis.py`: valor contratado = só `CONTRATO` | `dossie._financeiro`: contratado = `CONTRATO` + `ADITIVO` | O relatório da IA e o alerta `PAGO_ACIMA_CONTRATO` mostrariam diferenças distintas para o mesmo contrato |
| X1b | `receita.py` grava `dataAbertura` como `AAAAMMDD`; `analysis.py` aceita (o `date.fromisoformat` do Python 3.11+ lê esse formato) | `dossie._linha_do_tempo` filtra por `\d{4}-\d{2}-\d{2}` e descarta esses eventos | Aberturas de empresas sumiriam da linha do tempo |
| X2 | `/public/sancoes`: "Pessoas físicas exigem login" | `/public/analyze` com `receita-cnpj` devolve nomes de sócios PF | M5 |
| X3 | Rotas `/public/*`: `KeyError` → 404 | Rotas autenticadas: `KeyError` → 400 | A3 |
| X4 | `collect` preserva revisões entre versões | `collect` descarta `sinteseIA` | A2 |
| X5 | Comentário em `docker-compose.estado-vps.yml`: o código em `backend/src` "ainda não compila 100%" | A VPS roda `dados-vps/app.jar`, não o código auditado | Os achados do backend descrevem o código reconstruído; o jar publicado pode divergir |

X1a e X1b estão no arquivo novo e não versionado `intelligence/dossie.py` e podem ser corrigidos antes do commit.

### 4.3 Hipóteses sem evidência suficiente

- V5 (transação parcial em `RegistroFonteStore.salvar`): depende do chamador.
- M3 (PII em `fonte_registros`): depende das fontes efetivamente importadas.
- O jar da VPS ter os mesmos controllers e configurações de CORS e segurança que o código reconstruído (X5).

### 4.4 Artefatos faltantes para fechar as lacunas

1. `ExecutorIngestao.java` completo e a ordem das transações dos adaptadores (fecha V5).
2. Amostra anonimizada de `fonte_registros` por fonte, ou a lista de campos de cada fonte (fecha M3).
3. Saída de `unzip -l dados-vps/app.jar` e a configuração `WebMvcConfigurer` do jar publicado, ou a confirmação de que
   `mvn package` do código reconstruído é o que roda (fecha X5).
4. Configuração do proxy reverso do host que expõe `127.0.0.1:3360` (Caddy/nginx), para confirmar o IP real visto pelo
   container e se há autenticação ou restrição de IP na frente de `/api/` (afeta S1, S4, S6).
5. Código-fonte TypeScript do frontend publicado (só existe o build em `frontend/build-vps/`), para conferir os rótulos
   de percentuais (V4) e se a interface chama as rotas de escrita.
6. Valor de `INTELLIGENCE_RETENTION_DAYS` em produção e a data de criação dos casos mais antigos (dimensiona D1).
7. `schema.cypher` completo e as consultas Neo4j (o eixo grafo do backend não foi auditado).
8. Testes do backend: só existe `ApplicationTests.java` (teste de contexto). Não há testes de controller nem de
   regras de alerta em Java.

---

## 5. Conclusões qualificadas e recomendações

**Conclusão.** O núcleo investigativo (`intelligence/`) foi construído com cuidado de evidência e privacidade, e seus
problemas são operacionais e localizados. O backend Java, por outro lado, publica uma API de escrita sem nenhum
controle de acesso. Enquanto S1 não for resolvido, qualquer resultado do monitoramento (alertas confirmados ou
descartados, relatórios, histórico de sincronização) pode ter sido alterado por terceiros e não deve ser tratado como
registro confiável. Nada nesta auditoria indica que isso já tenha ocorrido: não foram examinados logs.

**Prioridade 1 — imediato**

1. **S1/S2/S10:** bloquear no nginx todo método diferente de GET em `location /api/` (exceto `/api/intelligence/`), como
   contenção. Depois, adicionar Spring Security com autenticação, perfis e o usuário gravado em `AlertaEvento`.
   Restringir o CORS à origem do frontend.
2. **D1:** expurgar pela última atualização (`MAX(versions)` ou uma coluna `updated`), não por `created`, e mover o
   `purge` para uma tarefa periódica.
3. **S4:** repassar `X-Real-IP` no bloco `/api/intelligence/` do nginx e usar esse cabeçalho (só vindo do proxy
   confiável). Limitar por par (IP, usuário) e não contar logins bem-sucedidos.

**Prioridade 2 — curto prazo**

4. **S3/A5:** não persistir recusas, ou deduplicá-las; criar um índice único parcial em `sincronizacoes_fonte(fonte_id)`
   `WHERE status IN ('AGENDADA','EM_EXECUCAO')`; aplicar rate limit no nginx (`limit_req`) para `/api/` e
   `/api/intelligence/public/`.
5. **A1/A2:** rodar a síntese por IA em fila assíncrona com status (é o que o motor investigativo em desenvolvimento
   já prevê) e levar `sinteseIA` para a nova versão, ou marcá-la como "referente à versão N".
6. **S5:** exigir `analista`/`revisor` para filtros `cpf`/`cnpj` em `/dashboard`.
7. **X1a/X1b:** antes de versionar `dossie.py`, alinhar a base contratada com `analysis.py` (ou passar a considerar
   ADITIVO nos dois lugares, de forma explícita) e aceitar datas `AAAAMMDD`.

**Prioridade 3 — melhoria contínua**

8. **V1/V2:** trocar `Double` por `BigDecimal` em `TransparenciaItem`/`DespesaDto`/`AlertaDetector`, guardar o valor
   numérico do alerta (não a string) e formatar com `Locale.forLanguageTag("pt-BR")`. Ler o corpo do intelligence com
   `parse_float=Decimal`.
9. **A3/A4/S7:** mapear `KeyError` para 404 e a fila ocupada para 503 com `Retry-After`; desligar
   `include-message=always` em produção e parar de devolver mensagens de exceção em `testar-conexao`.
10. **M2/S8:** adotar Flyway, remover os valores padrão de senha de `application.properties` e falhar na partida se as
    variáveis não estiverem definidas.
11. Cobrir com testes de controller as regras de autorização (Java) e os casos D1, S4 e A2 (Python).

---

## Anexo — correções aplicadas em 24/11/2026

| Achado | Correção | Onde | Verificação |
|--------|----------|------|-------------|
| S1 (contenção) | `limit_except GET { deny all; }` no `location /api/`: o nginx devolve 403 para POST, PATCH e DELETE no backend Java. O intelligence (`/api/intelligence/`) e o SSE do agente (GET) não mudam. | `frontend/nginx.conf`, `frontend/build-vps/nginx.conf` | `nginx -t` e teste com upstreams simulados: GET 200; POST, PATCH e DELETE 403 |
| S4 | O nginx resolve o IP real (`set_real_ip_from` redes locais + `X-Forwarded-For`) e o repassa em `X-Real-IP` ao intelligence, sobrescrevendo o valor do cliente. `/login` limita por esse IP e conta só as falhas. | nginx (idem), `intelligence/app.py` | `test_correcoes_auditoria.LimiteLoginTest` |
| D1 | Nova coluna `cases.updated`, atualizada a cada versão salva; o expurgo usa `COALESCE(updated, created)`. Bancos existentes são migrados com `updated = agora` (nenhum caso é apagado pela migração). O expurgo roda no máximo uma vez por hora por processo. | `intelligence/storage.py`, `investigations.py`, `app.py` | `test_correcoes_auditoria.ExpurgoTest` |

Efeito colateral de S1: na interface publicada, os botões que escrevem no backend passam a falhar com 403
(sincronizar fonte, testar conexão, pausar/retomar/executar o agente, reavaliar regras, mudar a situação de alertas,
criar e apagar relatórios). Continua pendente a correção definitiva: Spring Security, autoria em `AlertaEvento` e CORS
restrito.

O IP real só chega se o nginx do host enviar `X-Forwarded-For` (configuração do host fora do repositório; item 4 de
§4.4). Sem esse cabeçalho, o comportamento é o anterior: todos os usuários compartilham o limite.
