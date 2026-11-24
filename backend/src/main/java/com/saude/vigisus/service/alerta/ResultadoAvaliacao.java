package com.saude.vigisus.service.alerta;

/**
 * Totais de uma rodada de avaliação de regras.
 *
 * @param regrasAvaliadas regras habilitadas processadas
 * @param alertasNovos    alertas efetivamente gravados
 * @param alertasRepetidos achados que já existiam e foram descartados pela deduplicação
 * @param localidadesAvaliadas localidades examinadas nas regras de indicador
 */
public record ResultadoAvaliacao(
        int regrasAvaliadas,
        int alertasNovos,
        int alertasRepetidos,
        int localidadesAvaliadas) {

    /** Soma dois resultados parciais, usada ao avaliar várias regras na mesma rodada. */
    ResultadoAvaliacao mais(ResultadoAvaliacao outro) {
        return new ResultadoAvaliacao(
                regrasAvaliadas + outro.regrasAvaliadas,
                alertasNovos + outro.alertasNovos,
                alertasRepetidos + outro.alertasRepetidos,
                localidadesAvaliadas + outro.localidadesAvaliadas);
    }

    /** @return resultado zerado, ponto de partida da soma */
    static ResultadoAvaliacao vazio() {
        return new ResultadoAvaliacao(0, 0, 0, 0);
    }
}
