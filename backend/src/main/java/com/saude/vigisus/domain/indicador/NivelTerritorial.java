package com.saude.vigisus.domain.indicador;

public enum NivelTerritorial {
    BRASIL("Brasil"),
    UF("Unidade federativa"),
    MUNICIPIO("Munic\u00edpio");

    private final String rotulo;

    private NivelTerritorial(String rotulo) {
        this.rotulo = rotulo;
    }

    public String getRotulo() {
        return this.rotulo;
    }
}

