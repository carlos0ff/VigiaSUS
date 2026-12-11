package com.saude.vigisus.api.dto.indicador;

import com.saude.vigisus.api.dto.indicador.IndicadorResponse;
import java.math.BigDecimal;
import java.util.List;

public record SerieResponse(IndicadorResponse indicador, Integer codigoLocalidade, String nomeLocalidade, String siglaUf, List<Ponto> pontos) {

    public record Ponto(String periodo, BigDecimal valor, BigDecimal valorPorHabitante, String situacao) {
    }
}

