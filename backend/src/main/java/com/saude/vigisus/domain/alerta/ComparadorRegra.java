package com.saude.vigisus.domain.alerta;

public enum ComparadorRegra {
    ACIMA_DE("acima de"),
    ABAIXO_DE("abaixo de"),
    VARIACAO_EM_QUALQUER_DIRECAO("varia\u00e7\u00e3o, em qualquer dire\u00e7\u00e3o, acima de");

    private final String rotulo;

    private ComparadorRegra(String rotulo) {
        this.rotulo = rotulo;
    }

    public String getRotulo() {
        return this.rotulo;
    }
}

