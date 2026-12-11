package com.saude.vigisus.domain.agente;

public enum TipoCiclo {
    CONTINUO("Monitoramento cont\u00ednuo"),
    SEMANAL("Varredura semanal completa");

    private final String rotulo;

    private TipoCiclo(String rotulo) {
        this.rotulo = rotulo;
    }

    public String getRotulo() {
        return this.rotulo;
    }
}

