package com.saude.vigisus.domain.alerta;

public enum SituacaoAlerta {
    ABERTO("Aberto"),
    EM_ANALISE("Em an\u00e1lise"),
    CONFIRMADO("Confirmado para acompanhamento"),
    DESCARTADO("Descartado ap\u00f3s an\u00e1lise");

    private final String rotulo;

    private SituacaoAlerta(String rotulo) {
        this.rotulo = rotulo;
    }

    public String getRotulo() {
        return this.rotulo;
    }
}

