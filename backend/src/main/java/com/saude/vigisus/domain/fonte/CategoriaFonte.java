package com.saude.vigisus.domain.fonte;

public enum CategoriaFonte {
    PORTAIS_CENTRAIS("Portais centrais de dados abertos"),
    BANCO_CENTRAL("Banco Central do Brasil"),
    RECEITA_FEDERAL("Receita Federal"),
    TRANSPARENCIA_CGU("Portal da Transpar\u00eancia / CGU"),
    TESOURO_NACIONAL("Tesouro Nacional / Finan\u00e7as p\u00fablicas"),
    SAUDE_DATASUS("Sa\u00fade \u2014 DATASUS"),
    EDUCACAO("Educa\u00e7\u00e3o"),
    JUSTICA_ELEITORAL("Justi\u00e7a Eleitoral \u2014 TSE"),
    PODER_JUDICIARIO("Poder Judici\u00e1rio \u2014 CNJ"),
    MEIO_AMBIENTE("Meio ambiente"),
    TRABALHO_EMPREGO("Trabalho e emprego"),
    PREVIDENCIA("Previd\u00eancia e assist\u00eancia social"),
    MERCADO_FINANCEIRO("Mercado financeiro"),
    IBGE("IBGE \u2014 estat\u00edsticas nacionais"),
    IPEA("Ipea"),
    INFRAESTRUTURA("Infraestrutura e transportes"),
    AGENCIAS_REGULADORAS("Ag\u00eancias reguladoras"),
    GEOESPACIAL("Dados geoespaciais"),
    DIARIOS_OFICIAIS("Di\u00e1rios oficiais"),
    APIS_GOVERNAMENTAIS("APIs governamentais consolidadas"),
    SEGURANCA_PUBLICA("Seguran\u00e7a p\u00fablica"),
    OUTROS("Outros");

    private final String rotulo;

    private CategoriaFonte(String rotulo) {
        this.rotulo = rotulo;
    }

    public String getRotulo() {
        return this.rotulo;
    }
}

