package com.saude.vigisus.api.dto.alerta;

import com.saude.vigisus.domain.alerta.RegraAlerta;
import java.math.BigDecimal;

public record RegraResponse(String codigo, String nome, String descricao, String tipo, String tipoRotulo, String alvo, String alvoNome, String comparador, String comparadorRotulo, BigDecimal limiar, String severidade, String severidadeRotulo, String siglaUf, boolean usarPerCapita, Long populacaoMinima, boolean incluirPreliminares, boolean ativa) {
    public static RegraResponse de(RegraAlerta regra) {
        boolean sobreIndicador = regra.getIndicador() != null;
        return new RegraResponse(regra.getCodigo(), regra.getNome(), regra.getDescricao(), regra.getTipo().name(), regra.getTipo().getRotulo(), sobreIndicador ? regra.getIndicador().getCodigo() : (regra.getFonte() != null ? regra.getFonte().getCodigo() : null), sobreIndicador ? regra.getIndicador().getNome() : (regra.getFonte() != null ? regra.getFonte().getNome() : null), regra.getComparador().name(), regra.getComparador().getRotulo(), regra.getLimiar(), regra.getSeveridade().name(), regra.getSeveridade().getRotulo(), regra.getSiglaUf(), regra.isUsarPerCapita(), regra.getPopulacaoMinima(), regra.isIncluirPreliminares(), regra.isAtiva());
    }
}

