package com.saude.vigisus.domain.indicador;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Testa o cálculo único da taxa por habitante.
 */
class TaxaPerCapitaTest {

    @Test
    @DisplayName("multiplica antes de dividir, preservando a precisão")
    void multiplicaAntesDeDividir() {
        // 3 hospitais em Aracaju. Dividir primeiro com seis casas daria
        // 0,000005 × 100.000 = 0,5 — erro de 4% sobre o correto 0,481.
        BigDecimal taxa = TaxaPerCapita.calcular(new BigDecimal("3"), 623_328L, 100_000);

        assertEquals(0, new BigDecimal("0.481288").compareTo(taxa), "taxa calculada: " + taxa);
    }

    @Test
    @DisplayName("fator 1 reproduz a taxa por habitante do PIB")
    void fatorUmReproduzPibPerCapita() {
        BigDecimal taxa = TaxaPerCapita.calcular(new BigDecimal("22291877"), 623_328L, 1);

        assertEquals(0, new BigDecimal("35.762676").compareTo(taxa));
    }

    @Test
    @DisplayName("sem população válida não há taxa")
    void semDenominadorDevolveNulo() {
        assertNull(TaxaPerCapita.calcular(BigDecimal.TEN, null, 100_000));
        assertNull(TaxaPerCapita.calcular(BigDecimal.TEN, 0L, 100_000));
        assertNull(TaxaPerCapita.calcular(null, 1000L, 100_000));
    }

    @Test
    @DisplayName("rotula a taxa conforme o fator")
    void rotulaConformeOFator() {
        assertEquals("Mil Reais por habitante", TaxaPerCapita.rotulo("Mil Reais", 1));
        assertEquals("Hospitais por 100 mil habitantes", TaxaPerCapita.rotulo("Hospitais", 100_000));
        assertEquals("Óbitos por mil habitantes", TaxaPerCapita.rotulo("Óbitos", 1_000));
        assertEquals("Casos por milhão de habitantes", TaxaPerCapita.rotulo("Casos", 1_000_000));
    }

    @Test
    @DisplayName("indicador sem fator declarado usa 1")
    void indicadorSemFatorUsaUm() {
        Indicador indicador = Indicador.builder().unidade("Mil Reais").build();

        assertEquals(1, indicador.getFatorEfetivo());
        assertEquals("Mil Reais por habitante", indicador.getUnidadePerCapita());
    }
}
