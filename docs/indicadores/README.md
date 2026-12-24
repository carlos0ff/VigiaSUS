# Indicadores e Explorador de Dados

Modelo de indicadores, ingestão de séries e consulta com filtros territoriais e temporais.

## Por que existe

A [Central de Fontes](../fontes/README.md) resolveu de onde os dados vêm. Esta
camada resolve o que eles medem: separa a **definição** de uma medida dos
**valores** que ela assume ao longo do tempo e do território, para que a mesma
consulta sirva a qualquer base — do PIB municipal a uma série epidemiológica —
sem código novo por indicador.

## Modelo de dados

| Tabela | Entidade | Papel |
|--------|----------|-------|
| `indicadores` | `Indicador` | O que é medido, em que unidade, com que periodicidade e a partir de qual fonte |
| `valores_indicador` | `ValorIndicador` | Um valor por indicador, localidade e período |

### Decisões que sustentam a leitura honesta dos números

**Procedência obrigatória.** Todo indicador aponta para uma `FonteDados`, e todo
valor aponta para a `SincronizacaoFonte` que o gravou. Qualquer número exibido
pode ser rastreado até a base oficial, a execução de ingestão e o instante dela.

**Denominador capturado na ingestão.** `denominador_populacional` guarda a
população usada na taxa, em vez de o cliente dividir pela população atual.
A estimativa muda a cada ano; recalcular séries antigas com o denominador de
hoje alteraria, retroativamente, números já publicados.

**Taxa só quando faz sentido.** `admite_per_capita` decide se o Explorador
oferece o valor por habitante. Comparar contagens absolutas entre municípios de
portes muito diferentes distorce a leitura, e nem toda medida admite a divisão.

**Maturidade explícita.** `SituacaoValor` distingue `PRELIMINAR`, `CONSOLIDADO`
e `REVISADO`. Séries recentes do SIM e do SINAN sobem incompletas e são
revisadas por meses — exibir preliminar e consolidado com o mesmo peso faria
atraso de notificação parecer queda real.

**Metodologia junto do número.** O campo `metodologia` declara como a fonte
produz o valor e o que ele não cobre, e acompanha toda consulta.

**Idempotência por restrição única.** A chave (indicador, localidade, período)
garante que reimportar a mesma série atualize as linhas existentes.

## Indicadores implementados

| Código | Fonte | Unidade | Cobertura |
|--------|-------|---------|-----------|
| `pib-municipal` | IBGE / PIB Municipal | Mil Reais | 5.570 municípios, 2018–2023 |
| `vab-administracao-saude-educacao` | IBGE / PIB Municipal | Mil Reais | 5.570 municípios, 2018–2021 |

O segundo cobre menos anos porque o IBGE publica o VAB da administração pública
com defasagem maior. A diferença aparece na interface em vez de ser escondida.

## Catálogo

`backend/src/main/resources/catalogo/indicadores.csv`:

```
codigo;nome;fonte_codigo;unidade;nivel;periodicidade;admite_per_capita;parametro_origem;descricao;metodologia
```

`parametro_origem` é interpretado pelo adaptador dono da fonte; nas séries do
IBGE tem a forma `agregado=5938,variavel=37`. **Nenhum campo pode conter ponto e
vírgula** — o separador é posicional.

`CatalogoIndicadoresSeeder` roda após o seeder de fontes (`@Order`) e recusa,
com aviso, toda linha cuja fonte não exista: um indicador sem procedência não
entra no catálogo.

`CatalogoIndicadoresTest` falha o build em caso de coluna deslocada, código
duplicado, fonte inexistente, nível territorial inválido, unidade ou metodologia
em branco, ou parâmetro de origem incompleto.

## Ingestão

`IndicadoresIbgeAdapter` atende a fonte `ibge-pib-municipal` e importa todos os
indicadores do catálogo que apontam para ela.

Duas lições da API do IBGE ficaram no código:

- **Uma requisição por variável.** A API aceita várias variáveis na mesma
  chamada, mas duas séries municipais de seis anos ultrapassam o limite de
  volume do servidor e devolvem `500`, falhando a execução inteira.
- **Célula vazia não é zero.** Períodos sem apuração vêm como `"-"` ou `"..."`.
  São descartados, não gravados como zero: ausência de medida não é medida igual
  a zero, e tratá-las assim deformaria qualquer série e qualquer média.

A decisão entre inserir e atualizar é tomada com os valores existentes
carregados de uma vez. Uma consulta por célula geraria dezenas de milhares de
idas ao banco por execução.

## API REST

| Método | Rota | Descrição |
|--------|------|-----------|
| `GET` | `/api/indicadores` | Indicadores com a cobertura efetivamente importada |
| `GET` | `/api/indicadores/{codigo}` | Detalha um indicador |
| `GET` | `/api/indicadores/{codigo}/valores` | Consulta paginada; filtros `uf`, `municipio`, `periodoInicio`, `periodoFim`, `pagina`, `tamanho` |
| `GET` | `/api/indicadores/{codigo}/serie?localidade={ibge}` | Série temporal de uma localidade |

A cobertura (`totalValores`, `totalLocalidades`, `periodos`) é **medida sobre os
valores gravados**, não declarada no catálogo: um indicador cadastrado mas nunca
sincronizado aparece com zero valores, em vez de parecer disponível.

Toda resposta de consulta carrega fonte, órgão, período coberto, última
atualização, metodologia e o instante da consulta. Uma tabela exportada sem isso
deixa de ser verificável no momento em que sai da tela.

O filtro por UF é resolvido no banco por subconsulta sobre `localidades`. Uma
sigla inexistente devolve zero resultados — e não "sem filtro", que seria a
resposta errada. A página é limitada a 500 itens.

## Interface

`/app/explorador` — seletores de indicador, estado, município e recorte de
período; alternância entre valor bruto e por habitante (só quando o indicador
admite); tabela paginada com chip de maturidade; série histórica em SVG por
localidade; e o bloco de procedência ao pé da tabela.

O eixo vertical do gráfico começa no menor valor da série, não em zero, e a tela
diz isso em texto: para valores nominais de PIB, um eixo ancorado em zero
achataria toda a variação do período.

## Verificação feita

Ingestão real contra a API do IBGE, com PostgreSQL local:

```
POST /api/fontes/ibge-pib-municipal/sincronizar
  → CONCLUIDA · 66.840 células lidas · 55.700 gravadas · período 2018 a 2023

2ª execução
  → CONCLUIDA · 66.840 lidas · 0 gravadas · 55.700 ignoradas   (idempotente)

GET /api/indicadores/pib-municipal/valores?uf=SE&periodoInicio=2021&periodoFim=2023
  → 225 resultados; Aracaju/2023: 22.291.877 mil reais, 623.328 hab., 35,76 por hab.

GET /api/indicadores/pib-municipal/serie?localidade=2800308
  → Aracaju, seis pontos de 2018 a 2023

GET /api/indicadores/pib-municipal/valores?uf=ZZ      → 0 resultados
GET /api/indicadores/nao-existe/valores               → 404
```

A tela do Explorador é verificada por testes de componente que montam o template
real em jsdom com um dublê do serviço (`explorador.spec.ts`, 11 casos): linhas da
tabela, formatação pt-BR, alternância para valor por habitante, bloco de
procedência, pontos do gráfico e estados vazio e sem indicador. Os testes foram
checados por mutação — alterar o cálculo per capita ou remover o reinício da
paginação faz dois deles falharem.

**Não houve verificação visual no navegador.** O Chrome disponível roda no
Windows e não alcança o servidor de desenvolvimento do WSL com a configuração
padrão; [o guia de desenvolvimento](../development/README.md) descreve como
resolver isso.

## Fora do escopo desta fase

Monitoramento epidemiológico com regras de alerta, análise territorial em mapas,
relatórios exportáveis, agendamento automático das ingestões e autenticação
continuam pendentes. Nenhuma fonte do DATASUS tem ingestão de série implementada
— os indicadores disponíveis hoje são socioeconômicos.
