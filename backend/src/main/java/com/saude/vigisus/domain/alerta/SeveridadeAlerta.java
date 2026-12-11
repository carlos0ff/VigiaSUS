package com.saude.vigisus.domain.alerta;

public enum SeveridadeAlerta {
    ALTA("Alta"),
    MEDIA("M\u00e9dia"),
    BAIXA("Baixa");

    private final String rotulo;

    private SeveridadeAlerta(String rotulo) {
        this.rotulo = rotulo;
    }

    public String getRotulo() {
        return this.rotulo;
    }
}

