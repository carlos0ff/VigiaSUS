package com.saude.vigisus.domain.alerta;

/**
 * Prioridade sugerida para a investigação de um alerta.
 *
 * <p>É uma ordenação de trabalho, não um juízo sobre gravidade epidemiológica:
 * a plataforma sinaliza o que merece ser olhado primeiro, e não afirma que algo
 * de fato aconteceu.</p>
 */
public enum SeveridadeAlerta {

    /** Investigar primeiro. */
    ALTA("Alta"),

    /** Investigar na sequência. */
    MEDIA("Média"),

    /** Registrar e acompanhar. */
    BAIXA("Baixa");

    private final String rotulo;

    SeveridadeAlerta(String rotulo) {
        this.rotulo = rotulo;
    }

    /**
     * @return nome legível da severidade
     */
    public String getRotulo() {
        return rotulo;
    }
}
