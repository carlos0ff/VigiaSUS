# Auditoria orçamentária

Tela `/app/orcamento/{código IBGE}?exercicio=AAAA` e rota `GET /api/orcamento/entes/{código}/exercicios/{ano}`.
Município usa os 7 dígitos do IBGE; estado, os 2 (`28` = Sergipe).

## De onde vêm os números

Do **Relatório Resumido da Execução Orçamentária (RREO)** que o próprio ente entrega ao Tesouro a cada
bimestre (LRF, art. 52), lido na API do SICONFI:

| Anexo | O que fornece |
|---|---|
| 01 — Balanço Orçamentário | receita prevista (inicial e atualizada) e arrecadada; dotação inicial e atualizada; empenho, liquidação e pagamento; restos a pagar não processados inscritos |
| 02 — Despesa por Função | função saúde e subfunções (atenção básica, hospitalar etc.) |
| 07 — Restos a Pagar | estoque de anos anteriores, pagos, cancelados e saldo |

Exercício encerrado usa o 6º bimestre. Exercício em andamento usa o bimestre mais recente entregue, e a tela
avisa que os valores ainda vão mudar. Se o ente não entregou o 6º bimestre, a análise usa o último entregue e diz isso.

## O que é calculado (no backend, em `MotorAuditoriaOrcamentaria`)

- saldo de dotação = dotação atualizada − empenhado;
- % empenhado, % liquidado (do empenhado), % pago (do liquidado) e execução financeira (pago ÷ dotação atualizada);
- restos a pagar inscritos: processados = liquidado − pago; não processados = coluna (k) do Anexo 01;
- resultado orçamentário = receita arrecadada − despesa empenhada;
- confronto planejado × executado em cinco etapas: receita, orçamento, empenho, liquidação e pagamento;
- despesa por grupo de natureza e receita por origem;
- saúde: dotação, empenho, liquidação, participação na despesa e subfunções. As subfunções só aparecem quando
  a soma delas fecha com a linha da função.

Valor ausente no demonstrativo fica **nulo**, nunca zero, e vira uma limitação da análise.

## Constatações

Três naturezas, nenhuma afirma irregularidade:

- **Inconsistência nos valores**: empenho acima da dotação, liquidação acima do empenho, pagamento acima da
  liquidação, total diferente entre os anexos. Pode ser erro de preenchimento.
- **Ponto de atenção**: dotação pouco utilizada (< 80%), arrecadação < 90% da previsão, orçamento alterado em
  mais de 20%, restos a pagar > 10% do empenhado, déficit de execução, saúde com dotação pouco utilizada,
  cancelamento de restos a pagar processados.
- **Informação**: exercício em andamento, excesso de arrecadação.

Cada constatação traz o fundamento legal, as diligências sugeridas, as linhas do demonstrativo usadas e o campo
**"O que isto não significa"**. Orçamento não executado é autorização de gasto que caducou: não é dinheiro em caixa
nem dinheiro desviado. As verificações de fim de exercício não rodam em exercício aberto.

Os limiares ficam em `MotorAuditoriaOrcamentaria.Parametros.padrao()`. São critérios de triagem, não limites legais.

## Rastreabilidade

Cada anexo é guardado como veio do SICONFI na tabela `demonstrativos_fiscais`, com a URL da consulta, a data da
primeira coleta e da última confirmação e o SHA-256. Uma retificação do ente gera registro novo, sem apagar o anterior.
O cálculo é sempre refeito sobre o original.

- `GET /api/orcamento/demonstrativos/{id}` — metadados e verificação de integridade;
- `GET /api/orcamento/demonstrativos/{id}/original` — conteúdo exato (cabeçalhos `X-Sha256` e `X-Integro`).

Validade do original guardado: 30 dias para exercício encerrado, 12 horas para exercício em andamento ou sem entrega.
O botão "Consultar o SICONFI de novo" (`?atualizar=true`) ignora a validade. Se o SICONFI falhar e houver original
guardado, a análise usa o guardado e avisa. As consultas usam o mesmo controle de ritmo da ingestão da DCA.

## Limitações

- Valores declarados pelo ente, não auditados nem conferidos com extratos.
- O RREO é agregado: não identifica fornecedor, contrato ou beneficiário. Seguir o dinheiro exige cruzar com contratos
  (PNCP, Portal da Transparência) e pagamentos.
- O mínimo constitucional da saúde (LC 141/2012) é apurado no SIOPS e não é calculado aqui.
- Valores nominais, sem correção pela inflação.

## Testes

`MotorAuditoriaOrcamentariaTest` (16 casos), incluindo os números reais de Aracaju no 6º bimestre de 2024.
Conferido ao vivo: Aracaju 2024 e 2026 (4º bimestre) e o estado de Sergipe 2024.
