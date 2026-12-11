package com.saude.vigisus.service.alerta;

public record ResultadoAvaliacao(int regrasAvaliadas, int alertasNovos, int alertasRepetidos, int localidadesAvaliadas) {
    ResultadoAvaliacao mais(ResultadoAvaliacao outro) {
        return new ResultadoAvaliacao(this.regrasAvaliadas + outro.regrasAvaliadas, this.alertasNovos + outro.alertasNovos, this.alertasRepetidos + outro.alertasRepetidos, this.localidadesAvaliadas + outro.localidadesAvaliadas);
    }

    static ResultadoAvaliacao vazio() {
        return new ResultadoAvaliacao(0, 0, 0, 0);
    }
}

