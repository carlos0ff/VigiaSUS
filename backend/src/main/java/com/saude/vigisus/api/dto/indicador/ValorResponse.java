package com.saude.vigisus.api.dto.indicador;

import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.TaxaPerCapita;
import com.saude.vigisus.domain.indicador.ValorIndicador;
import java.math.BigDecimal;

public record ValorResponse(Integer codigoLocalidade, String nomeLocalidade, String siglaUf, String periodo, BigDecimal valor, Long denominador, BigDecimal valorPorHabitante, String situacao, String situacaoRotulo) {
    public static ValorResponse de(ValorIndicador valor, Localidade localidade, int fator) {
        Long denominador = valor.getDenominadorPopulacional();
        BigDecimal perCapita = TaxaPerCapita.calcular(valor.getValor(), denominador, fator);
        return new ValorResponse(valor.getCodigoLocalidade(), localidade != null ? localidade.getNome() : String.valueOf(valor.getCodigoLocalidade()), localidade != null ? localidade.getSiglaUf() : null, valor.getPeriodo(), valor.getValor(), denominador, perCapita, valor.getSituacao().name(), valor.getSituacao().getRotulo());
    }
}

