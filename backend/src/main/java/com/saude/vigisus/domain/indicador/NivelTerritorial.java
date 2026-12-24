package com.saude.vigisus.domain.indicador;

/**
 * Granularidade territorial em que um indicador é publicado.
 *
 * <p>Determina contra qual tipo de {@link com.saude.vigisus.domain.fonte.Localidade}
 * os valores podem ser cruzados e quais filtros fazem sentido no Explorador.</p>
 */
public enum NivelTerritorial {

    /** Valor único para o país. */
    BRASIL("Brasil"),

    /** Um valor por unidade federativa. */
    UF("Unidade federativa"),

    /** Um valor por município. */
    MUNICIPIO("Município");

    private final String rotulo;

    NivelTerritorial(String rotulo) {
        this.rotulo = rotulo;
    }

    /**
     * @return nome legível do nível territorial
     */
    public String getRotulo() {
        return rotulo;
    }
}
