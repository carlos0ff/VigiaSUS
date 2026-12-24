package com.saude.vigisus.domain.fonte;

/**
 * Desfecho de uma execução de sincronização registrada em {@code data_source_runs}.
 */
public enum StatusSincronizacao {

    /** Execução enfileirada, ainda não iniciada. */
    AGENDADA,

    /** Execução em andamento. */
    EM_EXECUCAO,

    /** Execução concluída sem erros. */
    CONCLUIDA,

    /** Execução interrompida por erro. */
    FALHA,

    /** Execução descartada porque já havia uma em andamento para a mesma fonte. */
    IGNORADA
}
