package com.saude.vigisus.domain.indicador;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Cálculo único da taxa por habitante, compartilhado por consulta, alertas e relatórios.
 *
 * <p>Existe para que a operação tenha um só lugar. Ela aparecia em três
 * pontos — a projeção do Explorador, o motor de alertas e a montagem de
 * relatórios —, e três cópias de uma conta são três oportunidades de uma
 * divergir das outras.</p>
 *
 * <p>A ordem das operações importa. Multiplicar pelo fator <em>antes</em> de
 * dividir preserva a precisão: 3 hospitais sobre 623.328 habitantes, dividido
 * primeiro com seis casas, dá {@code 0,000005}; multiplicado por 100 mil, vira
 * {@code 0,5} em vez do correto {@code 0,481}. Erro de 4% numa taxa que vai
 * ser comparada entre municípios.</p>
 */
public final class TaxaPerCapita {

    /** Casas decimais da taxa calculada. */
    private static final int ESCALA = 6;

    private TaxaPerCapita() {
    }

    /**
     * Calcula {@code valor × fator ÷ população}.
     *
     * @param valor       valor bruto do indicador
     * @param populacao   denominador populacional gravado na ingestão
     * @param fator       habitantes de referência da taxa (1, 1.000, 100.000)
     * @return a taxa, ou {@code null} quando falta denominador válido
     */
    public static BigDecimal calcular(BigDecimal valor, Long populacao, int fator) {
        if (valor == null || populacao == null || populacao <= 0) return null;

        return valor.multiply(BigDecimal.valueOf(fator))
                .divide(BigDecimal.valueOf(populacao), ESCALA, RoundingMode.HALF_UP);
    }

    /**
     * Rótulo da unidade da taxa.
     *
     * @param unidade unidade do valor bruto (ex.: {@code Mil Reais}, {@code Hospitais})
     * @param fator   habitantes de referência
     * @return {@code "Mil Reais por habitante"} ou {@code "Hospitais por 100 mil habitantes"}
     */
    public static String rotulo(String unidade, int fator) {
        if (fator <= 1) return unidade + " por habitante";
        if (fator == 1_000) return unidade + " por mil habitantes";
        if (fator == 1_000_000) return unidade + " por milhão de habitantes";
        if (fator % 1_000 == 0) return unidade + " por " + (fator / 1_000) + " mil habitantes";
        return unidade + " por " + fator + " habitantes";
    }
}
