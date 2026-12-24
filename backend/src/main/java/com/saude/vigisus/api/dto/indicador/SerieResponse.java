package com.saude.vigisus.api.dto.indicador;

import java.math.BigDecimal;
import java.util.List;

/**
 * Série temporal de uma localidade, no formato consumido pelos gráficos.
 *
 * @param indicador        definição e cobertura do indicador
 * @param codigoLocalidade código IBGE da localidade
 * @param nomeLocalidade   nome da localidade
 * @param siglaUf          sigla da unidade federativa
 * @param pontos           valores em ordem cronológica
 */
public record SerieResponse(
        IndicadorResponse indicador,
        Integer codigoLocalidade,
        String nomeLocalidade,
        String siglaUf,
        List<Ponto> pontos) {

    /**
     * Um ponto da série.
     *
     * @param periodo           período de referência
     * @param valor             valor bruto
     * @param valorPorHabitante valor por habitante, quando aplicável
     * @param situacao          maturidade do dado neste período
     */
    public record Ponto(
            String periodo,
            BigDecimal valor,
            BigDecimal valorPorHabitante,
            String situacao) {
    }
}
