package com.saude.vigisus.service.fonte;

/**
 * Estatísticas devolvidas por um {@link FonteAdapter} ao final da ingestão.
 *
 * @param registrosLidos       registros recebidos da origem antes da deduplicação
 * @param registrosPersistidos registros gravados ou atualizados na base local
 * @param registrosIgnorados   registros descartados por já existirem inalterados
 * @param periodoReferencia    período coberto pelos dados importados, quando a fonte o informa
 */
public record ResultadoSincronizacao(
        long registrosLidos,
        long registrosPersistidos,
        long registrosIgnorados,
        String periodoReferencia) {

    /**
     * Atalho para fontes que não distinguem registros novos de repetidos.
     *
     * @param total              registros lidos e persistidos
     * @param periodoReferencia  período coberto pelos dados
     * @return resultado sem registros ignorados
     */
    public static ResultadoSincronizacao de(long total, String periodoReferencia) {
        return new ResultadoSincronizacao(total, total, 0, periodoReferencia);
    }
}
