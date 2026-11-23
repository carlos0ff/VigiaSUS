package com.saude.vigisus.domain.indicador;

public enum SituacaoValor {
    PRELIMINAR("Preliminar"),
    CONSOLIDADO("Consolidado"),
    REVISADO("Revisado");

    private final String rotulo;

    private SituacaoValor(String rotulo) {
        this.rotulo = rotulo;
    }

    public String getRotulo() {
        return this.rotulo;
    }
}

