package com.saude.vigisus.domain.fonte;

/**
 * Forma técnica pela qual os dados de uma fonte chegam à plataforma.
 *
 * <p>Registrar o método evita presumir a existência de API onde a fonte
 * só publica arquivos, conforme exigido pelo catálogo de integrações.</p>
 */
public enum MetodoIntegracao {

    /** API REST pública e documentada, consumida diretamente. */
    API_REST("API REST"),

    /** Endpoint que exige chave de acesso cadastrada pelo operador. */
    API_REST_COM_CHAVE("API REST com chave"),

    /** Download de arquivos CSV, ZIP ou DBC publicados periodicamente. */
    ARQUIVO_PUBLICO("Arquivo público (CSV/ZIP/DBC)"),

    /** Raspagem de tabulador web (TabNet e similares). */
    TABULADOR_WEB("Tabulador web"),

    /** Importação manual de arquivo enviado pelo operador. */
    IMPORTACAO_MANUAL("Importação manual"),

    /** Método ainda não definido — fonte apenas catalogada. */
    NAO_DEFINIDO("Não definido");

    private final String rotulo;

    MetodoIntegracao(String rotulo) {
        this.rotulo = rotulo;
    }

    /**
     * @return nome legível do método de integração
     */
    public String getRotulo() {
        return rotulo;
    }
}
