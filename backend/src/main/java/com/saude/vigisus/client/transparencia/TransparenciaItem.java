package com.saude.vigisus.client.transparencia;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Item de despesa federal retornado pela API do Portal da Transparência.
 *
 * <p>Representa um pagamento realizado pelo governo federal a um favorecido (CNPJ).
 * Os campos classificatórios seguem a estrutura orçamentária do SIAFI.</p>
 *
 * @param ano              ano do empenho
 * @param mes              mês do empenho
 * @param tipoDocumento    tipo de documento contábil (NE = nota de empenho, OB = ordem bancária, etc.)
 * @param documentoResumido número resumido do documento no SIAFI
 * @param valorDocumento   valor total empenhado
 * @param valorPago        valor efetivamente pago (usado nas análises de risco)
 * @param funcao           função orçamentária (ex.: Saúde, Educação)
 * @param subfuncao        subfunção orçamentária
 * @param programa         programa de governo vinculado à despesa
 * @param acao             ação orçamentária específica
 * @param elementoDespesa  elemento de despesa (ex.: material de consumo, serviços)
 * @param orgaoSuperior    órgão superior responsável pelo gasto
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TransparenciaItem(
        String ano,
        String mes,
        String tipoDocumento,
        String documentoResumido,
        Double valorDocumento,
        Double valorPago,
        Codificado funcao,
        Codificado subfuncao,
        Codificado programa,
        Codificado acao,
        Codificado elementoDespesa,
        Codificado orgaoSuperior
) {
    /**
     * Par código-descrição usado para campos classificatórios da estrutura orçamentária.
     *
     * @param codigo   código numérico da classificação orçamentária
     * @param descricao nome legível da classificação
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Codificado(String codigo, String descricao) {}
}
