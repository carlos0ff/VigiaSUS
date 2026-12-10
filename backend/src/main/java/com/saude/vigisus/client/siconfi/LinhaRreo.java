package com.saude.vigisus.client.siconfi;

import java.math.BigDecimal;

/**
 * Uma célula do Relatório Resumido da Execução Orçamentária (RREO).
 *
 * <p>O SICONFI devolve o demonstrativo "desmontado": cada linha da API é o
 * cruzamento de uma conta com uma coluna. O balanço orçamentário de um
 * município tem perto de 500 dessas células.</p>
 *
 * @param anexo    anexo do RREO, como {@code RREO-Anexo 01}
 * @param rotulo   quadro dentro do anexo (no Anexo 02 separa despesas intraorçamentárias)
 * @param codConta identificador estável da conta, como {@code TotalDespesas}
 * @param conta    rótulo da conta, como aparece no demonstrativo
 * @param coluna   rótulo da coluna, como {@code DOTAÇÃO ATUALIZADA (e)}
 * @param valor    valor declarado, em reais
 */
public record LinhaRreo(String anexo, String rotulo, String codConta, String conta, String coluna, BigDecimal valor) {
}
