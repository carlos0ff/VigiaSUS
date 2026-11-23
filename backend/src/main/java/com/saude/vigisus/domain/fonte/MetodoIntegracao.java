package com.saude.vigisus.domain.fonte;

public enum MetodoIntegracao {
    API_REST("API REST"),
    API_REST_COM_CHAVE("API REST com chave"),
    ARQUIVO_PUBLICO("Arquivo p\u00fablico (CSV/ZIP/DBC)"),
    TABULADOR_WEB("Tabulador web"),
    IMPORTACAO_MANUAL("Importa\u00e7\u00e3o manual"),
    NAO_DEFINIDO("N\u00e3o definido");

    private final String rotulo;

    private MetodoIntegracao(String rotulo) {
        this.rotulo = rotulo;
    }

    public String getRotulo() {
        return this.rotulo;
    }
}

