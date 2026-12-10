package com.saude.vigisus.service.relatorio;

import com.saude.vigisus.api.dto.indicador.ValorResponse;
import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Monta relatórios de teste a partir de dados reais do PIB sergipano.
 *
 * <p>Usar números verdadeiros — Aracaju com 623.328 habitantes e 35,76 mil
 * reais por habitante em 2023 — faz os testes pegarem erros de formatação e de
 * escolha de base que um valor inventado e redondo esconderia.</p>
 */
final class FabricaRelatorio {

    static final Instant GERADO_EM = Instant.parse("2026-10-27T21:56:00Z");
    static final Instant SINCRONIZADO_EM = Instant.parse("2026-10-26T16:41:00Z");

    private FabricaRelatorio() {
    }

    /** Linha com nome contendo o separador e aspas, para exercitar o escape. */
    static ValorResponse linhaComSeparadorNoNome() {
        return new ValorResponse(2800100, "Amparo; do \"São\" Francisco", "SE", "2023",
                new BigDecimal("55000"), 2199L, new BigDecimal("25.011369"),
                "CONSOLIDADO", "Consolidado");
    }

    static ValorResponse aracaju() {
        return new ValorResponse(2800308, "Aracaju", "SE", "2023",
                new BigDecimal("22291877"), 623328L, new BigDecimal("35.762676"),
                "CONSOLIDADO", "Consolidado");
    }

    static ValorResponse itabaiana() {
        return new ValorResponse(2802908, "Itabaiana", "SE", "2023",
                new BigDecimal("2942686"), 110041L, new BigDecimal("26.741724"),
                "PRELIMINAR", "Preliminar");
    }

    /** Linha sem população, que não produz taxa. */
    static ValorResponse semDenominador() {
        return new ValorResponse(2800209, "Aquidabã", "SE", "2023",
                new BigDecimal("500000"), null, null,
                "CONSOLIDADO", "Consolidado");
    }

    static RelatorioGerado.Procedencia procedencia() {
        return new RelatorioGerado.Procedencia(
                "pib-municipal",
                "PIB municipal a preços correntes",
                "Sistema de Contas Regionais do IBGE, agregado 5938, variável 37. "
                        + "Valores nominais, não deflacionados.",
                "PIB Municipal",
                "IBGE",
                "https://servicodados.ibge.gov.br/api/docs",
                "Anual",
                SINCRONIZADO_EM,
                "2018 a 2023");
    }

    /** Relatório por habitante com três linhas, uma delas preliminar. */
    static RelatorioGerado perCapita() {
        return relatorio(true, "Mil Reais por habitante",
                List.of(aracaju(), itabaiana(), semDenominador()), false, 3);
    }

    /** Relatório em valores brutos. */
    static RelatorioGerado bruto() {
        return relatorio(false, "Mil Reais",
                List.of(aracaju(), itabaiana()), false, 2);
    }

    /** Relatório com mais linhas do que o PDF imprime. */
    static RelatorioGerado comMuitasLinhas(int quantidade) {
        List<ValorResponse> linhas = new ArrayList<>();
        for (int i = 0; i < quantidade; i++) {
            linhas.add(new ValorResponse(2800000 + i, "Município " + i, "SE", "2023",
                    new BigDecimal(1000 + i), 10_000L, new BigDecimal("0.1"),
                    "CONSOLIDADO", "Consolidado"));
        }
        return relatorio(false, "Mil Reais", linhas, false, quantidade);
    }

    static RelatorioGerado vazio() {
        return relatorio(false, "Mil Reais", List.of(), false, 0);
    }

    private static RelatorioGerado relatorio(boolean perCapita, String unidade,
                                             List<ValorResponse> linhas,
                                             boolean truncado, long total) {
        List<BigDecimal> valores = linhas.stream()
                .map(l -> MontadorRelatorio.valorApresentado(l, perCapita))
                .filter(java.util.Objects::nonNull)
                .toList();

        RelatorioGerado.Estatisticas estatisticas = new RelatorioGerado.Estatisticas(
                linhas.size(),
                linhas.stream().map(ValorResponse::codigoLocalidade).distinct().count(),
                linhas.stream().map(ValorResponse::periodo).distinct().count(),
                valores.stream().min(BigDecimal::compareTo).orElse(null),
                valores.stream().max(BigDecimal::compareTo).orElse(null),
                valores.isEmpty() ? null : new BigDecimal("30.4522"),
                "Média simples entre as linhas, sem ponderação por população");

        return new RelatorioGerado(
                "pib-sergipe-2021-2023",
                "PIB per capita dos municípios de Sergipe",
                "Série 2021-2023 do PIB municipal por habitante.",
                procedencia(),
                new RelatorioGerado.Recorte("Sergipe (SE)", "2021 a 2023",
                        perCapita ? "Por habitante" : "Valor bruto"),
                estatisticas,
                List.of("Uma das linhas é preliminar e pode ser revisada pela fonte.",
                        "Os dados refletem a última sincronização da fonte."),
                "Valores nominais. Comparações entre anos exigem ajuste pela inflação.",
                unidade,
                perCapita,
                GERADO_EM,
                linhas,
                truncado,
                total);
    }
}
