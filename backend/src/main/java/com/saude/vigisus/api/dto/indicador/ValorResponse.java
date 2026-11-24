package com.saude.vigisus.api.dto.indicador;

import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.TaxaPerCapita;
import com.saude.vigisus.domain.indicador.ValorIndicador;

import java.math.BigDecimal;

/**
 * Uma linha de resultado do Explorador de Dados.
 *
 * <p>O valor per capita vem calculado do servidor e só existe quando o
 * indicador o admite e há denominador gravado. Um cliente que dividisse por
 * conta própria usaria a população de hoje sobre um número de anos atrás.</p>
 *
 * <p>Apesar do nome do campo, a taxa é por {@code fator} habitantes — 1 para
 * PIB, 100 mil para hospitais. O rótulo correto vem em
 * {@code IndicadorResponse.unidadePerCapita}.</p>
 *
 * @param codigoLocalidade código IBGE da localidade
 * @param nomeLocalidade   nome da localidade, ou o código quando ela não está na base territorial
 * @param siglaUf          sigla da unidade federativa
 * @param periodo          período de referência normalizado
 * @param valor            valor bruto na unidade do indicador
 * @param denominador      população usada como denominador, quando aplicável
 * @param valorPorHabitante valor por {@code fator} habitantes, quando aplicável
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
     * @param fator      habitantes de referência da taxa, vindo do indicador
     * @return projeção correspondente
     */
    public static ValorResponse de(ValorIndicador valor, Localidade localidade, int fator) {
        Long denominador = valor.getDenominadorPopulacional();
        BigDecimal perCapita = TaxaPerCapita.calcular(valor.getValor(), denominador, fator);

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
