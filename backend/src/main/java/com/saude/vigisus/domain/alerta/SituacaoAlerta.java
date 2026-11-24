package com.saude.vigisus.domain.alerta;

/**
 * Estágio de tratamento de um alerta pela equipe.
 *
 * <p>Nenhum dos estágios afirma que houve surto, fraude ou irregularidade.
 * {@code DESCARTADO} registra que a investigação não encontrou nada — informação
 * tão útil quanto a confirmação, e que evita reabrir o mesmo caso.</p>
 */
public enum SituacaoAlerta {

    /** Gerado e ainda não analisado. */
    ABERTO("Aberto"),

    /** Alguém está investigando. */
    EM_ANALISE("Em análise"),

    /** Investigado e considerado relevante. */
    CONFIRMADO("Confirmado para acompanhamento"),

    /** Investigado e considerado sem relevância. */
    DESCARTADO("Descartado após análise");

    private final String rotulo;

    SituacaoAlerta(String rotulo) {
        this.rotulo = rotulo;
    }

    /**
     * @return nome legível da situação
     */
    public String getRotulo() {
        return rotulo;
    }
}
