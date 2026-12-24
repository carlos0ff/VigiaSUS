package com.saude.vigisus.domain.fonte;

/**
 * Situação operacional de uma fonte dentro da plataforma.
 *
 * <p>Distingue o que já está integrado do que está apenas catalogado,
 * para que a interface nunca apresente dado inexistente como real.</p>
 */
public enum StatusFonte {

    /** Integração implementada e respondendo na última verificação. */
    ATIVA("Ativa"),

    /** Integração implementada, mas a última execução falhou. */
    COM_FALHA("Com falha"),

    /** Fonte catalogada, sem adaptador implementado. */
    PENDENTE("Pendente de integração"),

    /** Integração existente, desligada pelo operador. */
    DESATIVADA("Desativada");

    private final String rotulo;

    StatusFonte(String rotulo) {
        this.rotulo = rotulo;
    }

    /**
     * @return nome legível do status
     */
    public String getRotulo() {
        return rotulo;
    }
}
