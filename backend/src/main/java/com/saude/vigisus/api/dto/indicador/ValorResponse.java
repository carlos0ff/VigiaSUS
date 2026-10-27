package com.saude.vigisus.api.dto.indicador;

import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.ValorIndicador;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Uma linha de resultado do Explorador de Dados.
 *
 * <p>O valor per capita vem calculado do servidor e só existe quando o
 * indicador o admite e há denominador gravado. Um cliente que dividisse por
 * conta própria usaria a população de hoje sobre um número de anos atrás.</p>
 *
 * @param codigoLocalidade código IBGE da localidade
 * @param nomeLocalidade   nome da localidade, ou o código quando ela não está na base territorial
 * @param siglaUf          sigla da unidade federativa
 * @param periodo          período de referência normalizado
 * @param valor            valor bruto na unidade do indicador
 * @param denominador      população usada como denominador, quando aplicável
 * @param valorPorHabitante valor dividido pela população, quando aplicável
 * @param situacao         chave da maturidade do dado
 * @param situacaoRotulo   nome legível da maturidade
 */
public record ValorResponse(
        Integer codigoLocalidade,
        String nomeLocalidade,
        String siglaUf,
        String periodo,
        BigDecimal valor,
        Long denominador,
        BigDecimal valorPorHabitante,
        String situacao,
        String situacaoRotulo) {

    /**
     * Monta a projeção de um valor, resolvendo o nome da localidade.
     *
     * @param valor      valor persistido
     * @param localidade localidade correspondente, ou {@code null} se ausente da base territorial
     * @return projeção correspondente
     */
    public static ValorResponse de(ValorIndicador valor, Localidade localidade) {
        Long denominador = valor.getDenominadorPopulacional();
        BigDecimal perCapita = (denominador != null && denominador > 0)
                ? valor.getValor().divide(BigDecimal.valueOf(denominador), 6, RoundingMode.HALF_UP)
                : null;

        return new ValorResponse(
                valor.getCodigoLocalidade(),
                localidade != null ? localidade.getNome() : String.valueOf(valor.getCodigoLocalidade()),
                localidade != null ? localidade.getSiglaUf() : null,
                valor.getPeriodo(),
                valor.getValor(),
                denominador,
                perCapita,
                valor.getSituacao().name(),
                valor.getSituacao().getRotulo());
    }
}
