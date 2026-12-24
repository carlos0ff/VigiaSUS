package com.saude.vigisus.domain.alerta;

/**
 * Natureza da condição que uma {@link RegraAlerta} vigia.
 *
 * <p>Separa dois mundos: regras sobre o <em>conteúdo</em> dos indicadores
 * (variação e limiar) e regras sobre a <em>saúde da ingestão</em> (falha e
 * atraso). As duas produzem alertas, mas respondem a perguntas diferentes —
 * "este número mudou de forma relevante?" e "este número ainda é atual?".</p>
 */
public enum TipoRegra {

    /** Variação percentual entre um período e o anterior da mesma localidade. */
    VARIACAO_PERCENTUAL("Variação percentual entre períodos"),

    /** Valor absoluto acima ou abaixo de um limiar configurado. */
    LIMIAR_ABSOLUTO("Valor fora do limiar configurado"),

    /**
     * Razão percentual entre dois indicadores da mesma localidade e período,
     * como transferências do SUS recebidas sobre despesa em saúde paga. É o
     * cruzamento básico de auditoria: o que entrou contra o que foi aplicado.
     */
    RAZAO_ENTRE_INDICADORES("Razão entre dois indicadores"),

    /**
     * Distância do valor de um município em relação aos municípios do mesmo
     * estado, em desvios robustos (mediana e MAD). Compara com os pares em vez
     * de um limiar fixo, que não serve para realidades tão diferentes.
     */
    DESVIO_DOS_PARES("Desvio em relação aos municípios do mesmo estado"),

    /** Última sincronização da fonte terminou em erro. */
    FALHA_INGESTAO("Falha na atualização da fonte"),

    /** Fonte sem sincronização bem-sucedida há mais dias que o configurado. */
    DADOS_DESATUALIZADOS("Atraso na disponibilização dos dados");

    private final String rotulo;

    TipoRegra(String rotulo) {
        this.rotulo = rotulo;
    }

    /**
     * @return nome legível do tipo de regra
     */
    public String getRotulo() {
        return rotulo;
    }

    /**
     * @return {@code true} quando a regra avalia valores de indicador,
     *         {@code false} quando avalia o estado da ingestão
     */
    public boolean avaliaIndicador() {
        return this == VARIACAO_PERCENTUAL || this == LIMIAR_ABSOLUTO
                || this == RAZAO_ENTRE_INDICADORES || this == DESVIO_DOS_PARES;
    }
}
