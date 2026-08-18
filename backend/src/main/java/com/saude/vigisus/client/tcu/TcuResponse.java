package com.saude.vigisus.client.tcu;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * Resposta da API de Certidões de Fornecedores do TCU para um CNPJ consultado.
 *
 * @param cnpj         CNPJ consultado (somente dígitos, conforme retornado pela API)
 * @param inidoneidade {@code true} se o CNPJ possui registro de inidoneidade ativo no TCU
 * @param ocorrencias  lista detalhada de sanções registradas; pode ser {@code null}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TcuResponse(
        String cnpj,
        boolean inidoneidade,
        List<Ocorrencia> ocorrencias
) {
    /**
     * Registro individual de sanção ou ocorrência vinculada ao CNPJ.
     *
     * @param tipo       categoria da ocorrência (ex.: inidoneidade, suspensão)
     * @param descricao  descrição detalhada da sanção
     * @param dataInicio data de início da vigência da sanção
     * @param dataFim    data de término (pode ser {@code null} para sanções sem prazo definido)
     * @param processo   número do processo TCU que originou a sanção
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Ocorrencia(
            String tipo,
            String descricao,
            String dataInicio,
            String dataFim,
            String processo
    ) {}
}
