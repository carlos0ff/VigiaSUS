package com.saude.vigisus.api.dto.relatorio;

import com.saude.vigisus.domain.relatorio.Relatorio;
import java.time.Instant;

public record RelatorioResponse(String codigo, String titulo, String descricao, String indicadorCodigo, String indicadorNome, String fonteNome, String siglaUf, Integer codigoMunicipio, String periodoInicio, String periodoFim, boolean usarPerCapita, String observacoes, Instant criadoEm, Instant atualizadoEm) {
    public static RelatorioResponse de(Relatorio relatorio) {
        return new RelatorioResponse(relatorio.getCodigo(), relatorio.getTitulo(), relatorio.getDescricao(), relatorio.getIndicador().getCodigo(), relatorio.getIndicador().getNome(), relatorio.getIndicador().getFonte().getNome(), relatorio.getSiglaUf(), relatorio.getCodigoMunicipio(), relatorio.getPeriodoInicio(), relatorio.getPeriodoFim(), relatorio.isUsarPerCapita(), relatorio.getObservacoes(), relatorio.getCriadoEm(), relatorio.getAtualizadoEm());
    }
}

