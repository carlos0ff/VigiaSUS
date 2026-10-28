package com.saude.vigisus.domain.relatorio;

/**
 * Formato em que um relatório pode ser exportado.
 *
 * <p>Cada formato serve a um uso diferente, e isso determina onde a
 * procedência do dado aparece: o CSV é consumido por outra ferramenta, o XLSX
 * é aberto por uma pessoa, e o PDF circula como documento.</p>
 */
public enum FormatoExportacao {

    /** Tabela delimitada por ponto e vírgula, para reimportação em outra ferramenta. */
    CSV("csv", "text/csv; charset=UTF-8"),

    /** Planilha com abas separadas de dados e de procedência. */
    XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),

    /** Documento paginado, com metodologia e limitações no corpo. */
    PDF("pdf", "application/pdf");

    private final String extensao;
    private final String tipoConteudo;

    FormatoExportacao(String extensao, String tipoConteudo) {
        this.extensao = extensao;
        this.tipoConteudo = tipoConteudo;
    }

    /**
     * @return extensão usada no nome do arquivo gerado
     */
    public String getExtensao() {
        return extensao;
    }

    /**
     * @return tipo de conteúdo HTTP da resposta
     */
    public String getTipoConteudo() {
        return tipoConteudo;
    }
}
