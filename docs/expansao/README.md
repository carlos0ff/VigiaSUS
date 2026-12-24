# Fase 6 — Expansão e processamento

Primeiras séries de saúde e financeiras com ingestão própria, taxas por 100 mil
habitantes, gravação em lote, ingestão agendada e correções de robustez no
executor.

## Estabelecimentos do CNES

`EstabelecimentosCnesAdapter` atende a fonte `cnes` e produz seis indicadores
municipais a partir da API de dados abertos do CNES:

| Indicador | Tipo de unidade | Ativos (nov/2026) | Municípios com ao menos uma |
|-----------|-----------------|-------------------|-----------------------------|
| `unidades-basicas` | 2 | 43.846 | 5.467 |
| `policlinicas` | 4 | 12.868 | 1.900 |
| `hospitais` | 5 e 7 | 6.643 | 3.159 |
| `unidades-moveis-urgencia` | 42 | 6.080 | 2.723 |
| `caps` | 70 | 3.673 | 2.369 |
| `pronto-atendimento` | 73 | 1.774 | 1.134 |

Os códigos de tipo foram conferidos contra nomes reais de estabelecimentos
antes de entrar no catálogo. O tipo 42 inclui empresas privadas de remoção, não
só bases do SAMU — o nome do indicador e a metodologia dizem isso.

### O que a API faz, e o que o adaptador faz a respeito

| Comportamento observado | Salvaguarda |
|-------------------------|-------------|
| Máximo de 20 registros por página | Paginação por tipo e UF, com paralelismo limitado |
| Parâmetro com nome errado é ignorado em silêncio e devolve o cadastro inteiro | Cada registro é conferido contra o filtro; divergência aborta sem gravar |
| Estabelecimentos desabilitados no cadastro — 1.801 dos hospitais (21%) | Descartados; contá-los inflaria o indicador |
| Código de município com 6 dígitos | Convertido para os 7 do IBGE; sem correspondência é descartado |
| Cadastro muda durante a leitura | Deduplicação por código CNES |
| Só o cadastro corrente, sem histórico | Série começa na primeira execução; mês corrente preliminar |

O cadastro é exaustivo, então município ausente tem zero unidades ativas — e o
zero é gravado. Por isso qualquer página que falhe aborta a execução **antes**
de gravar: varredura parcial escreveria zeros falsos. Queda do total nacional
para menos da metade do mês anterior também é recusada.

## Despesa municipal em saúde: SICONFI

`DespesaSaudeSiconfiAdapter` lê a função 10 (Saúde) do Anexo I-E da Declaração
de Contas Anuais que cada município entrega ao Tesouro, nos dois últimos
exercícios publicados: empenhado, liquidado e pago.

Foi escolhido no lugar do Fundo Nacional de Saúde por ter API JSON aberta e
documentada, com a despesa já separada por etapa. O FNS segue fora do catálogo.

Três diferenças em relação ao CNES, todas pela natureza da fonte:

- **Ausência não é zero.** Município que não entregou a DCA fica sem valor.
  Gravar zero afirmaria que ele não gastou com saúde, quando o fato é que não
  declarou.
- **Falha parcial é tolerada** até 5% das consultas, justamente porque nada é
  preenchido por omissão. Acima disso, a API está fora do ar e a execução aborta.
- **É valor declarado, não auditado.** O mapa e o painel dizem isso ao lado do
  número.

A API só filtra por ente, então cada execução faz cerca de 11 mil consultas de
~100 KB. Para Aracaju em 2023: R$ 637,8 mi empenhados, R$ 613,7 mi liquidados.

## Taxa por N habitantes

O indicador declara `fator_per_capita` no catálogo: 1 para valores monetários,
100.000 para contagens de saúde. Sem isso, hospitais por habitante dariam
`0,0000048`. `TaxaPerCapita` concentra a conta, que vivia em três lugares, e
multiplica antes de dividir: dividir primeiro com seis casas dava 0,5 hospital
por 100 mil em Aracaju em vez do correto 0,481.

## Gravação em lote

`GravadorValores` grava com `INSERT ... ON CONFLICT` em lotes de mil, no lugar
de um `INSERT` por linha via JPA — com chave `IDENTITY` o Hibernate não agrupa.
Antes de enviar, lê só três colunas dos valores existentes e descarta em
memória o que voltou igual. A primeira versão não fazia isso, e a reexecução
sem mudanças ficou mais lenta que a original.

Medição da primeira carga do PIB municipal (55.700 valores), no PostgreSQL do
container:

| | Código anterior | Código novo |
|---|---|---|
| Ingestão completa, rede + banco | 125 s | 72 s |

As duas medições foram feitas em momentos diferentes, com carga variável na
máquina — inclusive uma renderização de vídeo concorrente —, então o número é
indicativo, não um benchmark controlado. Com os tempos separados no log, a
gravação do código anterior levou 127 s + 87 s para as duas variáveis sob carga;
a medição equivalente do código novo não chegou a ser feita em condições
comparáveis.

## Agendamento e reavaliação

`AgendadorIngestao` roda às 3h e dispara as fontes cuja última sincronização
bem-sucedida passou da frequência declarada no catálogo. Frequências sem prazo
("Variável", "Eventual") ficam fora. `AvaliacaoAposIngestao` reavalia as regras
de alerta depois de cada ingestão que trouxe dado novo — na primeira execução
real, gerou 16 sinais após a ingestão do PIB sem intervenção manual.

## Correções de robustez no executor

Encontradas ao rodar a stack Docker de verdade:

1. **Execução órfã travava a fonte para sempre.** Se o servidor cai durante a
   ingestão, a marca "agendada" fica e toda nova sincronização é recusada.
   `RecuperacaoExecucoes` encerra essas execuções como falha na inicialização.
2. **Execução disparada sumia às vezes.** O executor assíncrono era chamado
   antes do commit do disparo, procurava a execução no banco, não a achava e
   saía sem registrar nada. Agora só é chamado depois do commit.
3. **"Em execução" nunca aparecia.** A marca ficava presa na transação da
   ingestão inteira. Agora são três transações: início confirmado na hora,
   ingestão, e desfecho — este numa transação própria, para a mensagem de erro
   não ser desfeita junto com a ingestão que falhou.

## Propriedades

| Propriedade | Padrão | Efeito |
|-------------|--------|--------|
| `vigisus.agendamento.habilitado` | `true` | Liga o agendamento diário |
| `vigisus.agendamento.cron` | `0 0 3 * * *` | Horário, fuso de Brasília |
| `cnes.ingestao.paralelismo` | `4` | UFs varridas ao mesmo tempo |
| `siconfi.ingestao.paralelismo` | `4` | Consultas simultâneas ao Tesouro |
| `vigisus.cache.dir` | `${java.io.tmpdir}/vigisus-cache` | Cache da malha do IBGE |

## Achado registrado, não corrigido

O PIB municipal e a despesa do SICONFI usam a população **atual** como
denominador de todos os anos da série. Para comparar anos vizinhos a distorção
quase se cancela; para comparar per capita entre anos distantes, não. A correção
exige a estimativa populacional de cada ano (agregado 6579 do IBGE).
