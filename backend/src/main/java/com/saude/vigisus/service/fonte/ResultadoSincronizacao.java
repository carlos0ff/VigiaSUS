package com.saude.vigisus.service.fonte;

public record ResultadoSincronizacao(long registrosLidos, long registrosPersistidos, long registrosIgnorados, String periodoReferencia) {
    public static ResultadoSincronizacao de(long total, String periodoReferencia) {
        return new ResultadoSincronizacao(total, total, 0L, periodoReferencia);
    }
}

