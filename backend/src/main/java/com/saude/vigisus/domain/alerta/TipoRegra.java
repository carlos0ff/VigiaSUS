package com.saude.vigisus.domain.alerta;

public enum TipoRegra {
    VARIACAO_PERCENTUAL("Varia\u00e7\u00e3o percentual entre per\u00edodos"),
    LIMIAR_ABSOLUTO("Valor fora do limiar configurado"),
    RAZAO_ENTRE_INDICADORES("Raz\u00e3o entre dois indicadores"),
    DESVIO_DOS_PARES("Desvio em rela\u00e7\u00e3o aos munic\u00edpios do mesmo estado"),
    FALHA_INGESTAO("Falha na atualiza\u00e7\u00e3o da fonte"),
    DADOS_DESATUALIZADOS("Atraso na disponibiliza\u00e7\u00e3o dos dados");

    private final String rotulo;

    private TipoRegra(String rotulo) {
        this.rotulo = rotulo;
    }

    public String getRotulo() {
        return this.rotulo;
    }

    public boolean avaliaIndicador() {
        return this == VARIACAO_PERCENTUAL || this == LIMIAR_ABSOLUTO || this == RAZAO_ENTRE_INDICADORES || this == DESVIO_DOS_PARES;
    }
}

