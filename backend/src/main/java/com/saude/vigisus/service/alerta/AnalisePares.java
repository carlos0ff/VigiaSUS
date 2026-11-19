package com.saude.vigisus.service.alerta;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Comparação de um valor com os dos seus pares, por estatística robusta.
 *
 * <p>É a técnica de "análise de pares" usada em trilhas de auditoria: em vez de
 * um limiar fixo, mede-se quanto um município se afasta dos municípios
 * comparáveis. Usa mediana e MAD (desvio absoluto mediano) e não média e
 * desvio-padrão, porque os valores extremos que se quer encontrar distorcem
 * justamente a média e o desvio-padrão, escondendo a si mesmos.</p>
 */
public final class AnalisePares {

    /** Fator que torna o MAD comparável ao desvio-padrão numa distribuição normal. */
    private static final double CONSISTENCIA = 1.4826;

    /** Abaixo disto não há pares suficientes para dizer o que é típico. */
    public static final int MINIMO_DE_PARES = 10;

    private AnalisePares() {
    }

    /**
     * @param mediana valor típico do grupo
     * @param mad     dispersão típica do grupo (MAD já escalado)
     * @param tamanho quantos valores o grupo tem
     */
    public record Referencia(BigDecimal mediana, BigDecimal mad, int tamanho) {
    }

    /**
     * @param valores valores do grupo
     * @return a referência do grupo, ou {@code null} se ele for pequeno demais
     *         ou não tiver dispersão (todos iguais)
     */
    public static Referencia referencia(Collection<BigDecimal> valores) {
        if (valores.size() < MINIMO_DE_PARES) return null;
        List<Double> ordenados = new ArrayList<>(valores.stream().map(BigDecimal::doubleValue).sorted().toList());
        double mediana = mediana(ordenados);
        List<Double> desvios = ordenados.stream().map(v -> Math.abs(v - mediana)).sorted().toList();
        double mad = mediana(desvios) * CONSISTENCIA;
        if (mad == 0) return null;
        return new Referencia(BigDecimal.valueOf(mediana).setScale(4, RoundingMode.HALF_UP),
                BigDecimal.valueOf(mad).setScale(4, RoundingMode.HALF_UP), valores.size());
    }

    /**
     * @return quantos desvios robustos o valor está acima (positivo) ou abaixo
     *         (negativo) da mediana do grupo
     */
    public static BigDecimal desvio(BigDecimal valor, Referencia referencia) {
        return valor.subtract(referencia.mediana()).divide(referencia.mad(), 2, RoundingMode.HALF_UP);
    }

    private static double mediana(List<Double> ordenados) {
        int n = ordenados.size();
        return n % 2 == 1 ? ordenados.get(n / 2) : (ordenados.get(n / 2 - 1) + ordenados.get(n / 2)) / 2;
    }
}
