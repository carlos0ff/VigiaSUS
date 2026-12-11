package com.saude.vigisus.domain.agente;

public enum StatusCiclo {
    EM_COLETA("Coletando"),
    EM_ANALISE("Analisando"),
    CONCLUIDO("Conclu\u00eddo"),
    CONCLUIDO_COM_FALHAS("Conclu\u00eddo com falhas"),
    FALHOU("Falhou");

    private final String rotulo;

    private StatusCiclo(String rotulo) {
        this.rotulo = rotulo;
    }

    public String getRotulo() {
        return this.rotulo;
    }

    public boolean aberto() {
        return this == EM_COLETA || this == EM_ANALISE;
    }
}

