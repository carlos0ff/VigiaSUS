package com.saude.vigisus.api.dto.alerta;

import com.saude.vigisus.api.dto.alerta.Procedencia;
import com.saude.vigisus.domain.alerta.AlertaMonitoramento;
import com.saude.vigisus.domain.fonte.FonteDados;
import java.math.BigDecimal;
import java.time.Instant;

public record AlertaResponse(Long id, String regraCodigo, String regraNome, String severidade, String severidadeRotulo, String situacao, String situacaoRotulo, String titulo, String detalhe, String codigoIndicador, String codigoFonte, Integer codigoLocalidade, String nomeLocalidade, String siglaUf, String periodo, String periodoComparacao, BigDecimal valorObservado, BigDecimal valorComparacao, BigDecimal variacaoPercentual, boolean baseadoEmPreliminar, String observacao, Instant criadoEm, Instant atualizadoEm, String regraTipo, String regraTipoRotulo, Procedencia procedencia) {
    public static AlertaResponse de(AlertaMonitoramento alerta, FonteDados fonte) {
        return new AlertaResponse(alerta.getId(), alerta.getRegra().getCodigo(), alerta.getRegra().getNome(), alerta.getSeveridade().name(), alerta.getSeveridade().getRotulo(), alerta.getSituacao().name(), alerta.getSituacao().getRotulo(), alerta.getTitulo(), alerta.getDetalhe(), alerta.getCodigoIndicador(), alerta.getCodigoFonte(), alerta.getCodigoLocalidade(), alerta.getNomeLocalidade(), alerta.getSiglaUf(), alerta.getPeriodo(), alerta.getPeriodoComparacao(), alerta.getValorObservado(), alerta.getValorComparacao(), alerta.getVariacaoPercentual(), alerta.isBaseadoEmPreliminar(), alerta.getObservacao(), alerta.getCriadoEm(), alerta.getAtualizadoEm(), alerta.getRegra().getTipo().name(), alerta.getRegra().getTipo().getRotulo(), Procedencia.de(alerta, fonte));
    }
}

