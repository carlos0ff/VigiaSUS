package com.saude.vigisus.domain.alerta;

/**
 * Sentido da comparação entre o valor observado e o limiar da regra.
 *
 * <p>Para regras de variação, a direção importa tanto quanto a magnitude: uma
 * queda abrupta de notificações costuma significar atraso de registro, não
 * melhora epidemiológica, e merece investigação própria.</p>
 */
public enum ComparadorRegra {

    /** Dispara quando o valor observado supera o limiar. */
    ACIMA_DE("acima de"),

    /** Dispara quando o valor observado fica abaixo do limiar. */
    ABAIXO_DE("abaixo de"),

    /** Dispara quando o módulo da variação supera o limiar, em qualquer direção. */
    VARIACAO_EM_QUALQUER_DIRECAO("variação, em qualquer direção, acima de");

    private final String rotulo;

    ComparadorRegra(String rotulo) {
        this.rotulo = rotulo;
    }

    /**
     * @return trecho legível usado na descrição do alerta
     */
    public String getRotulo() {
        return rotulo;
    }
}
