package com.saude.vigisus.service.mapa;

import com.saude.vigisus.service.mapa.FinancasLocalidade.Exercicio;
import com.saude.vigisus.service.mapa.FinancasLocalidade.Linha;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static com.saude.vigisus.service.mapa.FinancasLocalidade.*;
import static org.junit.jupiter.api.Assertions.*;

class FinancasLocalidadeTest {

    private static Linha l(String indicador, int municipio, String periodo, long valor, Long pop) {
        return new Linha(indicador, municipio, periodo, BigDecimal.valueOf(valor), pop);
    }

    @Test
    @DisplayName("soma os municípios e ordena do exercício mais recente para o mais antigo")
    void somaEOrdena() {
        List<Exercicio> r = agregar(List.of(
                l(SAUDE_PAGA, 1, "2023", 100, 10L), l(TOTAL_PAGO, 1, "2023", 400, null),
                l(SAUDE_PAGA, 1, "2024", 200, 10L), l(TOTAL_PAGO, 1, "2024", 800, null),
                l(SAUDE_PAGA, 2, "2024", 300, 20L), l(TOTAL_PAGO, 2, "2024", 1200, null)), 3, Map.of());

        assertEquals(List.of("2024", "2023"), r.stream().map(Exercicio::exercicio).toList());
        Exercicio e = r.get(0);
        assertEquals(0, e.saudePaga().compareTo(BigDecimal.valueOf(500)));
        assertEquals(0, e.despesaTotal().compareTo(BigDecimal.valueOf(2000)));
        assertEquals(0, e.percentualSaude().compareTo(new BigDecimal("25.00")));
        assertEquals(30L, e.populacao());
        assertEquals(2, e.municipiosComDado());
        assertEquals(3, e.municipiosTotal());
    }

    @Test
    @DisplayName("o percentual ignora município sem despesa total declarada")
    void percentualSoComOsDois() {
        Exercicio e = agregar(List.of(
                l(SAUDE_PAGA, 1, "2024", 100, null), l(TOTAL_PAGO, 1, "2024", 400, null),
                l(SAUDE_PAGA, 2, "2024", 900, null)), 2, Map.of()).get(0);

        assertEquals(0, e.saudePaga().compareTo(BigDecimal.valueOf(1000)));
        assertEquals(0, e.percentualSaude().compareTo(new BigDecimal("25.00")));
    }

    @Test
    @DisplayName("sem declaração não há exercício, nunca zero")
    void semDeclaracao() {
        assertTrue(agregar(List.of(), 1, Map.of()).isEmpty());
    }

    @Test
    @DisplayName("subfunções trazem a fatia da saúde paga")
    void subfuncoes() {
        Exercicio e = agregar(List.of(
                l(SAUDE_PAGA, 1, "2024", 200, null),
                l("saude-atencao-basica-paga", 1, "2024", 50, null)), 1,
                Map.of("saude-atencao-basica-paga", "Atenção básica")).get(0);

        assertEquals(1, e.subfuncoes().size());
        assertEquals("Atenção básica", e.subfuncoes().get(0).nome());
        assertEquals(0, e.subfuncoes().get(0).percentual().compareTo(new BigDecimal("25.00")));
        assertNull(e.percentualSaude());
    }

    @Test
    @DisplayName("separa a origem das transferências do SUS e calcula a cobertura")
    void origemDasTransferencias() {
        Exercicio e = agregar(List.of(
                l(SAUDE_PAGA, 1, "2024", 1000, null),
                l(SUS_UNIAO, 1, "2024", 300, null), l(SUS_UNIAO_CAPITAL, 1, "2024", 100, null),
                l(SUS_ESTADO, 1, "2024", 100, null),
                l(RECEITA_CORRENTE, 1, "2024", 5000, null), l(RECEITA_CAPITAL, 1, "2024", 500, null),
                l("transf-sus-bloco-atencao-primaria", 1, "2024", 150, null)), 1,
                Map.of("transf-sus-bloco-atencao-primaria", "atenção primária")).get(0);

        assertEquals(0, e.receitaTotal().compareTo(BigDecimal.valueOf(5500)));
        assertEquals(0, e.transferenciasSus().compareTo(BigDecimal.valueOf(500)));
        assertEquals(0, e.coberturaSus().compareTo(new BigDecimal("50.00")));
        assertEquals(2, e.origem().size());
        assertEquals(0, e.origem().get(0).valor().compareTo(BigDecimal.valueOf(400)));
        assertEquals(0, e.blocosUniao().get(0).percentual().compareTo(new BigDecimal("50.00")));
    }

    @Test
    @DisplayName("o total do estado é a soma exata dos municípios")
    void estadoIgualSomaDosMunicipios() {
        List<Linha> linhas = List.of(
                l(SAUDE_PAGA, 1, "2024", 120, 5L), l(TOTAL_PAGO, 1, "2024", 600, null), l(SUS_UNIAO, 1, "2024", 40, null),
                l(SAUDE_PAGA, 2, "2024", 80, 3L), l(TOTAL_PAGO, 2, "2024", 300, null), l(SUS_UNIAO, 2, "2024", 30, null));
        Exercicio uf = agregar(linhas, 2, Map.of()).get(0);
        Exercicio m1 = agregar(linhas.subList(0, 3), 1, Map.of()).get(0);
        Exercicio m2 = agregar(linhas.subList(3, 6), 1, Map.of()).get(0);

        assertEquals(0, uf.saudePaga().compareTo(m1.saudePaga().add(m2.saudePaga())));
        assertEquals(0, uf.despesaTotal().compareTo(m1.despesaTotal().add(m2.despesaTotal())));
        assertEquals(0, uf.transferenciasSus().compareTo(m1.transferenciasSus().add(m2.transferenciasSus())));
    }
}
