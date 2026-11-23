package com.saude.vigisus.api.dto.fonte;

import com.saude.vigisus.domain.fonte.FonteDados;
import java.time.Instant;

public record FonteResumoResponse(String codigo, String nome, String orgao, String categoria, String categoriaRotulo, String descricao, String metodoIntegracao, String metodoRotulo, String status, String statusRotulo, String frequenciaAtualizacao, boolean requerCredencial, String urlOrigem, Instant ultimaSincronizacao, Long registrosProcessados, String ultimaMensagemErro) {
    public static FonteResumoResponse de(FonteDados fonte) {
        return new FonteResumoResponse(fonte.getCodigo(), fonte.getNome(), fonte.getOrgao(), fonte.getCategoria().name(), fonte.getCategoria().getRotulo(), fonte.getDescricao(), fonte.getMetodoIntegracao().name(), fonte.getMetodoIntegracao().getRotulo(), fonte.getStatus().name(), fonte.getStatus().getRotulo(), fonte.getFrequenciaAtualizacao(), fonte.isRequerCredencial(), fonte.getUrlOrigem(), fonte.getUltimaSincronizacao(), fonte.getRegistrosProcessados(), fonte.getUltimaMensagemErro());
    }
}

