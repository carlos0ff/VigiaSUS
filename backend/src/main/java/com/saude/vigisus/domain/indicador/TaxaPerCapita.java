package com.saude.vigisus.domain.indicador;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class TaxaPerCapita {
    private static final int ESCALA = 6;

    private TaxaPerCapita() {
    }

    public static BigDecimal calcular(BigDecimal valor, Long populacao, int fator) {
        if (valor == null || populacao == null || populacao <= 0L) {
            return null;
        }
        return valor.multiply(BigDecimal.valueOf(fator)).divide(BigDecimal.valueOf(populacao), 6, RoundingMode.HALF_UP);
    }

    public static String rotulo(String unidade, int fator) {
        if (fator <= 1) {
            return unidade + " por habitante";
        }
        if (fator == 1000) {
            return unidade + " por mil habitantes";
        }
        if (fator == 1000000) {
            return unidade + " por milh\u00e3o de habitantes";
        }
        if (fator % 1000 == 0) {
            return unidade + " por " + fator / 1000 + " mil habitantes";
        }
        return unidade + " por " + fator + " habitantes";
    }
}

