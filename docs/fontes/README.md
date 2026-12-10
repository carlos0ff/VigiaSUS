# Central de Fontes de Dados

Catálogo das bases públicas brasileiras e framework de ingestão do VigiaSUS.

## Por que existe

Antes desta camada, cada integração era um cliente HTTP isolado chamado dentro da
requisição do usuário, sem registro de quando rodou, quantos registros trouxe ou
por que falhou. A Central de Fontes dá a toda base integrada o mesmo tratamento:
cadastro com órgão responsável, método de integração, frequência declarada,
histórico de execuções e mensagens de erro persistidas.

A consequência prática é que **nenhum número exibido na interface fica sem
procedência**. Uma fonte só aparece como integrada quando existe código capaz de
importá-la e uma execução concluída; as demais ficam explicitamente
`Pendente de integração`.

## Modelo de dados

| Tabela | Entidade | Papel |
|--------|----------|-------|
| `fontes_dados` | `FonteDados` | Cadastro das bases, integradas ou apenas catalogadas |
| `sincronizacoes_fonte` | `SincronizacaoFonte` | Histórico de cada tentativa de ingestão |
| `localidades` | `Localidade` | UFs e municípios do IBGE, com população |

### Status de uma fonte

| Status | Significado |
|--------|-------------|
| `ATIVA` | Tem adaptador e a última execução concluiu |
| `COM_FALHA` | Tem adaptador, mas a última execução falhou |
| `PENDENTE` | Catalogada, sem adaptador implementado |
| `DESATIVADA` | Integração desligada pelo operador |

O status nunca é escrito pelo catálogo: ele é consequência da execução real.

## O catálogo

`backend/src/main/resources/catalogo/fontes.csv` lista 98 bases públicas
agrupadas em 22 categorias — DATASUS, Portal da Transparência, Receita Federal,
IBGE, TSE, CNJ, Banco Central, agências reguladoras, diários oficiais e outras.

O `CatalogoFontesSeeder` lê o arquivo a cada inicialização e é idempotente:
insere fontes novas e atualiza apenas os campos descritivos das existentes.
Datas de sincronização e contagens de registros nunca são sobrescritas por ele.

Formato:

```
codigo;nome;orgao;categoria;metodo;frequencia;requer_credencial;url_origem;descricao
```

`CatalogoFontesTest` falha o build se uma linha tiver número de colunas errado,
código duplicado, categoria ou método inexistente, ou se uma fonte com API que
exige chave não estiver marcada como `requer_credencial`.

## Framework de ingestão

```
POST /api/fontes/{codigo}/sincronizar
        │
        ▼
SincronizacaoService.disparar()
        │  valida: existe adaptador? já há execução em andamento?
        │  grava SincronizacaoFonte(status=AGENDADA)
        ▼
ExecutorIngestao.executar()   ← @Async("ingestaoExecutor"), fora da thread HTTP
        │
        ▼
FonteAdapter.sincronizar()    ← consulta a origem, normaliza, persiste
        │
        ▼
consolida status, contagens e período de referência na execução e na fonte
```

Três decisões estruturais:

- **A ingestão não roda na requisição.** O endpoint retorna assim que a execução
  é registrada. Importações de minutos não prendem threads de navegação.
- **`ExecutorIngestao` é um bean separado.** `@Async` só atua quando a chamada
  atravessa o proxy do Spring; invocá-lo de dentro do próprio serviço o
  executaria de forma síncrona, silenciosamente.
- **Nenhuma exceção escapa do executor.** Toda falha vira mensagem persistida na
  execução e na fonte, visível na interface sem acesso aos logs do servidor.

### Adaptadores implementados

| Código | Adaptador | O que importa |
|--------|-----------|---------------|
| `ibge-localidades` | `LocalidadesIbgeAdapter` | 27 UFs e 5.571 municípios, com população residente estimada |

As demais 97 fontes do catálogo estão em `PENDENTE`.

### Como adicionar uma fonte

1. Acrescente a linha em `catalogo/fontes.csv`.
2. Implemente `FonteAdapter` em `service/fonte/`, com `codigo()` igual ao do CSV.
3. Publique-o como `@Component`.

Nenhum componente central precisa ser alterado: o `SincronizacaoService` recebe
todos os adaptadores por injeção de lista e os indexa pelo código.

O adaptador precisa ser **idempotente** — reexecutar não pode duplicar registros.
`LocalidadesIbgeAdapter` consegue isso usando o código IBGE como chave primária,
de modo que `saveAll` sobrescreve em vez de inserir.

## API REST

| Método | Rota | Descrição |
|--------|------|-----------|
| `GET` | `/api/fontes` | Lista o catálogo; filtros `categoria`, `status`, `busca` |
| `GET` | `/api/fontes/resumo` | Totais por status, soma de registros e contagem por categoria |
| `GET` | `/api/fontes/{codigo}` | Detalha uma fonte |
| `GET` | `/api/fontes/{codigo}/sincronizacoes` | Histórico de execuções da fonte |
| `POST` | `/api/fontes/{codigo}/sincronizar` | Dispara ingestão (assíncrona) |
| `POST` | `/api/fontes/{codigo}/testar-conexao` | Testa a origem sem gravar nada |
| `GET` | `/api/fontes/sincronizacoes/recentes` | Histórico consolidado |
| `GET` | `/api/localidades/ufs` | Unidades federativas |
| `GET` | `/api/localidades/municipios?uf=SE` | Municípios, opcionalmente por UF |
| `GET` | `/api/localidades/resumo` | Totais da base territorial |

As consultas de histórico usam `@EntityGraph` para trazer a fonte no mesmo
`select`: com `spring.jpa.open-in-view=false`, a sessão já está fechada quando o
DTO lê o código da fonte.

## Interface

`/app/fontes` — tabela do catálogo com busca, filtro por status e por categoria,
e detalhe expansível por fonte contendo método de integração, frequência,
origem oficial, última mensagem de erro, ações de sincronizar e testar conexão,
e o histórico completo de execuções.

## Verificação feita

Execução real contra a API do IBGE, com PostgreSQL local:

```
POST /api/fontes/ibge-localidades/sincronizar  → AGENDADA
                                                 CONCLUIDA em 14s
                                                 5.598 registros persistidos
GET  /api/localidades/resumo                   → {"ufs":27,"municipios":5571}
```

Segunda execução manteve 5.571 municípios — ingestão idempotente confirmada.

A tela é verificada por testes de componente em jsdom (`fontes.spec.ts`, 12
casos), que cobrem a listagem, os três filtros, o detalhe com histórico, a
mensagem de falha e — o caso que mais importa — a recusa de sincronizar uma
fonte apenas catalogada.

## Fora do escopo desta fase

Autenticação, perfis de acesso e trilha de auditoria (`users`, `roles`,
`permissions`, `audit_logs`) ainda não existem: todos os endpoints estão
abertos. O mesmo vale para indicadores (`indicators`, `indicator_values`),
regras de alerta, relatórios exportáveis e agendamento automático das ingestões.
