package com.saude.vigisus.api.dto.fonte;

import com.saude.vigisus.domain.fonte.SincronizacaoFonte;

import java.time.Instant;

/**
 * Projeção de uma execução de ingestão para o histórico exibido na interface.
 *
 * @param id                   identificador da execução
 * @param fonteCodigo          código da fonte sincronizada
 * @param fonteNome            nome da fonte sincronizada
 * @param status               desfecho da execução
 * @param disparo              origem do disparo (MANUAL, AGENDADO, INICIALIZACAO)
 * @param iniciadoEm           instante de início
 * @param finalizadoEm         instante de término, nulo enquanto executa
 * @param duracaoSegundos      duração em segundos, nula enquanto executa
 * @param registrosLidos       registros recebidos da origem
 * @param registrosPersistidos registros gravados na base local
 * @param registrosIgnorados   registros descartados por duplicidade
 * @param periodoReferencia    período coberto pelos dados importados
 * @param mensagemErro         motivo da falha ou da recusa, quando houver
 */
public record SincronizacaoResponse(
        Long id,
        String fonteCodigo,
        String fonteNome,
        String status,
        String disparo,
        Instant iniciadoEm,
        Instant finalizadoEm,
        Long duracaoSegundos,
        Long registrosLidos,
        Long registrosPersistidos,
        Long registrosIgnorados,
        String periodoReferencia,
        String mensagemErro) {

    /**
     * Converte a entidade persistida na projeção exposta pela API.
     *
     * @param execucao execução registrada
     * @return projeção correspondente
     */
    public static SincronizacaoResponse de(SincronizacaoFonte execucao) {
        return new SincronizacaoResponse(
                execucao.getId(),
                execucao.getFonte().getCodigo(),
                execucao.getFonte().getNome(),
                execucao.getStatus().name(),
                execucao.getDisparo(),
                execucao.getIniciadoEm(),
                execucao.getFinalizadoEm(),
                execucao.getDuracao() != null ? execucao.getDuracao().toSeconds() : null,
                execucao.getRegistrosLidos(),
                execucao.getRegistrosPersistidos(),
                execucao.getRegistrosIgnorados(),
                execucao.getPeriodoReferencia(),
                execucao.getMensagemErro());
    }
}
