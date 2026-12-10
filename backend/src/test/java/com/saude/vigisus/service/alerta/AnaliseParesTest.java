package com.saude.vigisus.service.alerta;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AnaliseParesTest {

    private static List<BigDecimal> de(double... valores) {
        List<BigDecimal> lista = new ArrayList<>();
        for (double v : valores) lista.add(BigDecimal.valueOf(v));
        return lista;
    }

    @Test
    @DisplayName("grupo pequeno não serve de referência")
    void grupoPequeno() {
        assertNull(AnalisePares.referencia(de(1, 2, 3)));
    }

    @Test
    @DisplayName("grupo sem dispersão não serve de referência")
    void semDispersao() {
        assertNull(AnalisePares.referencia(de(5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5)));
    }

    @Test
    @DisplayName("o valor extremo não distorce a própria referência")
    void extremoNaoSeEsconde() {
        List<BigDecimal> grupo = de(90, 95, 98, 100, 100, 101, 102, 105, 108, 110, 5000);
        AnalisePares.Referencia r = AnalisePares.referencia(grupo);

        assertEquals(0, r.mediana().compareTo(new BigDecimal("101.0000")));
        assertTrue(AnalisePares.desvio(BigDecimal.valueOf(5000), r).doubleValue() > 100);
        assertTrue(Math.abs(AnalisePares.desvio(BigDecimal.valueOf(105), r).doubleValue()) < 2);
    }

    @Test
    @DisplayName("valor abaixo da mediana tem desvio negativo")
    void sinalDoDesvio() {
        AnalisePares.Referencia r = AnalisePares.referencia(de(10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 110));
        assertTrue(AnalisePares.desvio(BigDecimal.valueOf(10), r).signum() < 0);
        assertTrue(AnalisePares.desvio(BigDecimal.valueOf(110), r).signum() > 0);
    }
}
