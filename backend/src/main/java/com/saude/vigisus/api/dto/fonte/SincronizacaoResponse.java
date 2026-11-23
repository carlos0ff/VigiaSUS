package com.saude.vigisus.api.dto.fonte;

import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import java.time.Instant;

public record SincronizacaoResponse(Long id, String fonteCodigo, String fonteNome, String status, String disparo, Instant iniciadoEm, Instant finalizadoEm, Long duracaoSegundos, Long registrosLidos, Long registrosPersistidos, Long registrosIgnorados, String periodoReferencia, String mensagemErro) {
    public static SincronizacaoResponse de(SincronizacaoFonte execucao) {
        return new SincronizacaoResponse(execucao.getId(), execucao.getFonte().getCodigo(), execucao.getFonte().getNome(), execucao.getStatus().name(), execucao.getDisparo(), execucao.getIniciadoEm(), execucao.getFinalizadoEm(), execucao.getDuracao() != null ? Long.valueOf(execucao.getDuracao().toSeconds()) : null, execucao.getRegistrosLidos(), execucao.getRegistrosPersistidos(), execucao.getRegistrosIgnorados(), execucao.getPeriodoReferencia(), execucao.getMensagemErro());
    }
}

