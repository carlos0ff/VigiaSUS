# Monitoramento e Alertas

Regras configuráveis sobre indicadores e ingestões, análise de variação e
histórico de sincronizações.

## O que um alerta é, e o que não é

Um alerta da plataforma indica que **um número merece ser olhado**. Ele não
afirma que houve surto, fraude ou irregularidade.

A razão é metodológica, não jurídica: o VigiaSUS compara valores publicados por
fontes oficiais e não tem como distinguir uma mudança real do fenômeno de uma
mudança no critério de registro, de uma revisão retroativa da fonte ou de atraso
de notificação. Uma queda de 40% em notificações do SINAN pode ser melhora
epidemiológica, mudança de protocolo ou simplesmente um município que parou de
digitar. Só a investigação separa os três.

Isso aparece no produto, não só na documentação: o texto de todo alerta de
variação carrega a ressalva, a tela de monitoramento a exibe no topo, e o
desfecho `DESCARTADO` tem o mesmo destaque de `CONFIRMADO` — registrar que um
sinal foi verificado e não tinha substância evita que alguém o investigue de
novo.

## Modelo de dados

| Tabela | Entidade | Papel |
|--------|----------|-------|
| `regras_alerta` | `RegraAlerta` | O que vigiar, com que comparação e a partir de qual limiar |
| `alertas_monitoramento` | `AlertaMonitoramento` | Sinais gerados, com os valores que os motivaram |

### Tipos de regra

| Tipo | Vigia | Limiar em |
|------|-------|-----------|
| `VARIACAO_PERCENTUAL` | Variação entre um período e o anterior da mesma localidade | pontos percentuais |
| `LIMIAR_ABSOLUTO` | Valor do período mais recente | unidade do indicador |
| `FALHA_INGESTAO` | Última execução da fonte terminou em erro | — |
| `DADOS_DESATUALIZADOS` | Dias desde a última sincronização bem-sucedida | dias |

Os dois primeiros avaliam o **conteúdo** dos indicadores; os dois últimos, a
**saúde da ingestão**. São perguntas diferentes: "este número mudou de forma
relevante?" e "este número ainda é atual?".

### Decisões que sustentam a confiabilidade dos sinais

**Valores copiados, não referenciados.** O alerta guarda os números que o
dispararam. Quando a fonte revisa a série — rotina no SIM e no SINAN — o alerta
precisa continuar mostrando o valor que motivou a decisão, ou o histórico deixa
de explicar a si mesmo.

**Corte de população.** Em municípios pequenos, poucos casos a mais produzem
variações percentuais enormes que são ruído, não sinal. Sem `populacao_minima`,
a lista de alertas é dominada por eles e perde utilidade.

**Comparação per capita.** Uma regra de limiar absoluto sobre municípios
selecionaria sempre as mesmas capitais — o valor acompanha o tamanho da
população, não a condição vigiada. Com `usar_per_capita`, o motor divide pelo
denominador **gravado na ingestão**, não pela população de hoje.

**Preliminares fora por padrão.** Séries recentes sobem incompletas. Quando a
regra os inclui deliberadamente, o alerta é marcado com `baseadoEmPreliminar` e
a tela mostra o selo "dado preliminar".

**Dois últimos períodos por localidade, não da série.** Fontes territoriais
publicam com defasagens diferentes por município; fixar o período globalmente
compararia o dado novo de um lugar com a ausência de dado de outro.

**Base zero não vira variação infinita.** Quando o período anterior é zero, a
divisão não tem significado e o achado é descartado.

**Deduplicação por chave.** `regra | alvo | período` para regras de indicador;
`regra | fonte | última sincronização` para regras de ingestão — enquanto a
fonte segue quebrada a chave não muda, e o alerta não se repete a cada rodada.
A restrição única no banco garante isso mesmo com avaliações concorrentes.

**Teto por regra.** Um limiar mal calibrado selecionaria os 5.570 municípios de
uma vez. O teto de 500 alertas por rodada transforma esse erro de configuração
em um aviso no log, em vez de milhares de linhas para limpar à mão.

**Uma regra quebrada não derruba a rodada.** Exceções são registradas e a
avaliação segue para as demais regras.

## Catálogo de regras

`backend/src/main/resources/catalogo/regras-alerta.csv`:

```
codigo;nome;tipo;alvo;comparador;limiar;severidade;sigla_uf;usar_per_capita;populacao_minima;incluir_preliminares;ativa;descricao
```

`alvo` é o código de um indicador ou de uma fonte, conforme o tipo. Nenhum campo
pode conter ponto e vírgula.

`CatalogoRegrasSeeder` roda após os seeders de fontes e de indicadores
(`@Order(30)`) e recusa, com aviso, toda regra cujo alvo não exista.

`CatalogoRegrasTest` falha o build em caso de coluna deslocada, código
duplicado, enum inválido, alvo inexistente, descrição em branco, regra per
capita sobre indicador que não a admite, e — o mais sutil — **limiar com sinal
incoerente**: uma regra de queda com limiar positivo dispararia em toda alta.

As sete regras padrão cobrem queda e alta abrupta do PIB municipal, variação do
VAB da administração pública, falha de ingestão nas duas fontes integradas e
atraso de publicação.

## API REST

| Método | Rota | Descrição |
|--------|------|-----------|
| `GET` | `/api/monitoramento/regras` | Regras configuradas |
| `GET` | `/api/monitoramento/painel` | Totais por situação e severidade |
| `GET` | `/api/monitoramento/alertas` | Consulta paginada; filtros `situacao`, `severidade`, `uf`, `regra` |
| `POST` | `/api/monitoramento/avaliar` | Avalia todas as regras habilitadas |
| `POST` | `/api/monitoramento/regras/{codigo}/avaliar` | Avalia uma regra |
| `PATCH` | `/api/monitoramento/alertas/{id}` | Registra o desfecho da investigação |

A avaliação é síncrona de propósito: percorre valores já no banco e termina em
segundos, diferente das ingestões, que vão à rede.

## Interface

**`/app/alertas`** — cards por severidade e situação, filtros combináveis,
detalhe com os valores comparados e a origem, e o registro do desfecho com
anotação da equipe. A ressalva de interpretação fica no topo, sempre visível.

**`/app/sincronizacoes`** — histórico consolidado de todas as ingestões, em
ordem cronológica. Responde ao que a Central de Fontes não responde bem: o que a
plataforma andou importando, independentemente da base. A coluna "sem mudança"
mostra os registros devolvidos idênticos aos já gravados — o sinal visível de
que a ingestão é idempotente.

## Verificação feita

Avaliação real sobre os 33.420 valores de PIB municipal importados:

```
POST /api/monitoramento/avaliar
  → 7 regras · 1.712 localidades avaliadas · 16 sinais novos

2ª rodada
  → 0 novos · 16 repetidos                      (deduplicação)

GET  /api/monitoramento/alertas?uf=AM           → Coari, -19,91% (2022→2023)
PATCH /api/monitoramento/alertas/{id}           → "Descartado após análise"
PATCH com situação inválida                     → 400
PATCH em alerta inexistente                     → 404
POST /api/monitoramento/regras/nao-existe/avaliar → 404
```

Os achados são plausíveis: Coari (AM) e Candeias (BA) têm economia dependente de
petróleo, e o PIB per capita acompanha o preço da commodity — exatamente o tipo
de sinal que precisa de investigação humana para ser interpretado.

### Testes

| Suíte | Casos | Cobre |
|-------|-------|-------|
| `AvaliadorRegrasTest` | 20 | Matemática da variação, direção do comparador, base zero, corte de população, preliminares, per capita sem denominador, deduplicação, os quatro tipos de regra, regra quebrada |
| `CatalogoRegrasTest` | 7 | Integridade do CSV, alvos existentes, coerência de sinal do limiar |
| `alertas.spec.ts` | 12 | Ressalva de interpretação, selo de preliminar, sinal da variação, filtros, avaliação, registro de desfecho |
| `sincronizacoes.spec.ts` | 8 | Totais, filtro por desfecho, falha versus recusa, reexecução idempotente, formatação de duração |

Todas as suítes foram checadas por mutação. Inverter o sinal do cálculo de
variação, desativar o corte de população e fazer a regra per capita cair para o
valor bruto derrubam 8 dos 20 testes do motor; remover o sinal da variação ou o
reinício da paginação derrubam os testes correspondentes do frontend.

**Não houve verificação visual no navegador** — ver o
[guia de desenvolvimento](../development/README.md).

## Fora do escopo desta fase

Notificação por e-mail ou webhook, destinatários e canais configuráveis,
agendamento automático da avaliação, análise de sazonalidade e de períodos
equivalentes, mapas territoriais, relatórios exportáveis e autenticação.
Nenhuma fonte do DATASUS tem ingestão de série implementada, então as regras
atuais vigiam indicadores socioeconômicos, não epidemiológicos.
