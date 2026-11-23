package com.saude.vigisus.domain.fonte;

public enum StatusFonte {
    ATIVA("Ativa"),
    COM_FALHA("Com falha"),
    PENDENTE("Pendente de integra\u00e7\u00e3o"),
    DESATIVADA("Desativada");

    private final String rotulo;

    private StatusFonte(String rotulo) {
        this.rotulo = rotulo;
    }

    public String getRotulo() {
        return this.rotulo;
    }
}

