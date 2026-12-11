package com.saude.vigisus.domain.relatorio;

public enum FormatoExportacao {
    CSV("csv", "text/csv; charset=UTF-8"),
    XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    PDF("pdf", "application/pdf");

    private final String extensao;
    private final String tipoConteudo;

    private FormatoExportacao(String extensao, String tipoConteudo) {
        this.extensao = extensao;
        this.tipoConteudo = tipoConteudo;
    }

    public String getExtensao() {
        return this.extensao;
    }

    public String getTipoConteudo() {
        return this.tipoConteudo;
    }
}

