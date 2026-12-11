package com.saude.vigisus.service.alerta;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public final class AnalisePares {
    private static final double CONSISTENCIA = 1.4826;
    public static final int MINIMO_DE_PARES = 10;

    private AnalisePares() {
    }

    public static Referencia referencia(Collection<BigDecimal> valores) {
        if (valores.size() < 10) {
            return null;
        }
        ArrayList<Double> ordenados = new ArrayList<Double>(valores.stream().map(BigDecimal::doubleValue).sorted().toList());
        double mediana = AnalisePares.mediana(ordenados);
        List<Double> desvios = ordenados.stream().map(v -> Math.abs(v - mediana)).sorted().toList();
        double mad = AnalisePares.mediana(desvios) * 1.4826;
        if (mad == 0.0) {
            return null;
        }
        return new Referencia(BigDecimal.valueOf(mediana).setScale(4, RoundingMode.HALF_UP), BigDecimal.valueOf(mad).setScale(4, RoundingMode.HALF_UP), valores.size());
    }

    public static BigDecimal desvio(BigDecimal valor, Referencia referencia) {
        return valor.subtract(referencia.mediana()).divide(referencia.mad(), 2, RoundingMode.HALF_UP);
    }

    private static double mediana(List<Double> ordenados) {
        int n = ordenados.size();
        return n % 2 == 1 ? ordenados.get(n / 2) : (ordenados.get(n / 2 - 1) + ordenados.get(n / 2)) / 2.0;
    }

    public record Referencia(BigDecimal mediana, BigDecimal mad, int tamanho) {
    }
}

