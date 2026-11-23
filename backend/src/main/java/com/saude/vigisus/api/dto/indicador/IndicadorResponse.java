package com.saude.vigisus.api.dto.indicador;

import com.saude.vigisus.domain.indicador.Indicador;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record IndicadorResponse(String codigo, String nome, String descricao, String unidade, String nivelTerritorial, String nivelRotulo, String periodicidade, String metodologia, boolean admitePerCapita, int fatorPerCapita, String unidadePerCapita, String fonteCodigo, String fonteNome, String fonteOrgao, Instant ultimaAtualizacao, long totalValores, long totalLocalidades, List<String> periodos, String ultimoPeriodo, BigDecimal totalUltimoPeriodo, boolean ultimoPeriodoPreliminar) {
    public static IndicadorResponse de(Indicador indicador, long totalValores, long totalLocalidades, List<String> periodos, BigDecimal totalUltimo, boolean preliminar) {
        return new IndicadorResponse(indicador.getCodigo(), indicador.getNome(), indicador.getDescricao(), indicador.getUnidade(), indicador.getNivelTerritorial().name(), indicador.getNivelTerritorial().getRotulo(), indicador.getPeriodicidade(), indicador.getMetodologia(), indicador.isAdmitePerCapita(), indicador.getFatorEfetivo(), indicador.getUnidadePerCapita(), indicador.getFonte().getCodigo(), indicador.getFonte().getNome(), indicador.getFonte().getOrgao(), indicador.getFonte().getUltimaSincronizacao(), totalValores, totalLocalidades, periodos, periodos.isEmpty() ? null : periodos.get(periodos.size() - 1), totalUltimo, preliminar);
    }
}

