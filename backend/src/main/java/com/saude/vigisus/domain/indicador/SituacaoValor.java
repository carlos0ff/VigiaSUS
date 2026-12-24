package com.saude.vigisus.domain.indicador;

/**
 * Maturidade de um valor de indicador na fonte oficial.
 *
 * <p>Distinguir dado preliminar de consolidado é exigência de qualquer leitura
 * epidemiológica honesta: séries recentes do SIM e do SINAN sobem incompletas e
 * são revisadas por meses. Exibir os dois com o mesmo peso induziria à leitura
 * de uma queda onde há apenas atraso de notificação.</p>
 */
public enum SituacaoValor {

    /** Dado sujeito a complementação; não deve ser lido como série fechada. */
    PRELIMINAR("Preliminar"),

    /** Dado fechado pela fonte para o período. */
    CONSOLIDADO("Consolidado"),

    /** Dado consolidado que a fonte revisou posteriormente. */
    REVISADO("Revisado");

    private final String rotulo;

    SituacaoValor(String rotulo) {
        this.rotulo = rotulo;
    }

    /**
     * @return nome legível da situação
     */
    public String getRotulo() {
        return rotulo;
    }
}
