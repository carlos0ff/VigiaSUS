package com.saude.vigisus.service.orcamento;

import com.saude.vigisus.client.siconfi.LinhaRreo;
import com.saude.vigisus.service.orcamento.AuditoriaOrcamentaria.Constatacao;
import com.saude.vigisus.service.orcamento.AuditoriaOrcamentaria.Natureza;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MotorAuditoriaOrcamentariaTest {

    private static final String A1 = "RREO-Anexo 01";
    private static final String A2 = "RREO-Anexo 02";
    private static final String A7 = "RREO-Anexo 07";

    private static LinhaRreo l(String anexo, String cod, String conta, String coluna, String valor) {
        return new LinhaRreo(anexo, "Padrão", cod, conta, coluna, new BigDecimal(valor));
    }

    /** Balanço com os rótulos de coluna exatamente como o SICONFI os publica. */
    private static List<LinhaRreo> balanco(String prevIni, String prevAtu, String arrecadada, String dotIni,
                                           String dotAtu, String emp, String liq, String pago, String rpnp) {
        List<LinhaRreo> b = new ArrayList<>();
        b.add(l(A1, "TotalReceitas", "TOTAL DAS RECEITAS (V) = (III + IV)", "PREVISÃO INICIAL", prevIni));
        b.add(l(A1, "TotalReceitas", "TOTAL DAS RECEITAS (V) = (III + IV)", "PREVISÃO ATUALIZADA (a)", prevAtu));
        b.add(l(A1, "TotalReceitas", "TOTAL DAS RECEITAS (V) = (III + IV)", "No Bimestre (b)", "1"));
        b.add(l(A1, "TotalReceitas", "TOTAL DAS RECEITAS (V) = (III + IV)", "Até o Bimestre (c)", arrecadada));
        b.add(l(A1, "TotalReceitas", "TOTAL DAS RECEITAS (V) = (III + IV)", "% (c/a)", "99"));
        b.add(l(A1, "TotalDespesas", "TOTAL DAS DESPESAS (XII) = (X + XI)", "DOTAÇÃO INICIAL (d)", dotIni));
        b.add(l(A1, "TotalDespesas", "TOTAL DAS DESPESAS (XII) = (X + XI)", "DOTAÇÃO ATUALIZADA (e)", dotAtu));
        b.add(l(A1, "TotalDespesas", "TOTAL DAS DESPESAS (XII) = (X + XI)", "DESPESAS EMPENHADAS NO BIMESTRE", "5"));
        b.add(l(A1, "TotalDespesas", "TOTAL DAS DESPESAS (XII) = (X + XI)", "DESPESAS EMPENHADAS ATÉ O BIMESTRE (f)", emp));
        b.add(l(A1, "TotalDespesas", "TOTAL DAS DESPESAS (XII) = (X + XI)", "SALDO (g) = (e-f)", "0"));
        b.add(l(A1, "TotalDespesas", "TOTAL DAS DESPESAS (XII) = (X + XI)", "DESPESAS LIQUIDADAS ATÉ O BIMESTRE (h)", liq));
        b.add(l(A1, "TotalDespesas", "TOTAL DAS DESPESAS (XII) = (X + XI)", "DESPESAS PAGAS ATÉ O BIMESTRE (j)", pago));
        if (rpnp != null) {
            b.add(l(A1, "TotalDespesas", "TOTAL DAS DESPESAS (XII) = (X + XI)",
                    "INSCRITAS EM RESTOS A PAGAR NÃO PROCESSADOS (k)", rpnp));
        }
        return b;
    }

    /** Números reais de Aracaju, RREO do 6º bimestre de 2024 (total das despesas, Anexo 01). */
    private static List<LinhaRreo> aracaju2024() {
        return balanco("3910183700", "3910183700", "4159508184.87", "3804238700", "4066612013.79",
                "3709140661.38", "3690426678.59", "3620976640.71", "18713982.79");
    }

    private static Constatacao achar(AuditoriaOrcamentaria a, String codigo) {
        return a.constatacoes().stream().filter(c -> c.codigo().equals(codigo)).findFirst().orElse(null);
    }

    @Test
    @DisplayName("calcula saldo, percentuais e restos a pagar com os números reais de um município")
    void indicadoresReais() {
        AuditoriaOrcamentaria a = MotorAuditoriaOrcamentaria.auditar(2024, 6, aracaju2024(), List.of(), List.of());

        assertTrue(a.exercicioEncerrado());
        assertEquals(new BigDecimal("357471352.41"), a.despesa().saldoDotacao());
        assertEquals(new BigDecimal("91.21"), a.despesa().percentualEmpenhado());
        assertEquals(new BigDecimal("89.04"), a.despesa().execucaoFinanceira());
        assertEquals(new BigDecimal("106.38"), a.receita().percentualArrecadado());
        // Processados: liquidado e não pago; não processados: declarado na coluna (k).
        assertEquals(new BigDecimal("69450037.88"), a.restosAPagar().inscritosProcessados());
        assertEquals(new BigDecimal("18713982.79"), a.restosAPagar().inscritosNaoProcessados());
        assertEquals(new BigDecimal("450367523.49"), a.resultadoOrcamentario());
        assertEquals(5, a.planejadoExecutado().size());
    }

    @Test
    @DisplayName("colunas de saldo, percentual e do bimestre não contaminam os acumulados")
    void ignoraColunasAuxiliares() {
        AuditoriaOrcamentaria a = MotorAuditoriaOrcamentaria.auditar(2024, 6, aracaju2024(), List.of(), List.of());
        assertEquals(new BigDecimal("3709140661.38"), a.despesa().empenhada());
        assertEquals(new BigDecimal("4159508184.87"), a.receita().arrecadada());
    }

    @Test
    @DisplayName("dotação não utilizada é ponto de atenção e diz que não é desvio")
    void dotacaoNaoUtilizadaNaoEDesvio() {
        List<LinhaRreo> b = balanco("100", "100", "95", "100", "100", "60", "60", "60", null);
        AuditoriaOrcamentaria a = MotorAuditoriaOrcamentaria.auditar(2024, 6, b, List.of(), List.of());

        Constatacao c = achar(a, "DOTACAO_NAO_UTILIZADA");
        assertNotNull(c);
        assertEquals(Natureza.PONTO_DE_ATENCAO, c.natureza());
        assertEquals(new BigDecimal("40"), c.valor());
        assertTrue(c.naoSignifica().contains("Não é dinheiro desviado"));
        // Nenhuma constatação do motor afirma irregularidade.
        a.constatacoes().forEach(x -> assertFalse(x.titulo().toLowerCase().contains("desvio")));
    }

    @Test
    @DisplayName("execução baixa no meio do ano não gera constatação de fim de exercício")
    void exercicioEmAndamento() {
        List<LinhaRreo> b = balanco("100", "100", "40", "100", "100", "45", "30", "28", null);
        AuditoriaOrcamentaria a = MotorAuditoriaOrcamentaria.auditar(2026, 4, b, List.of(), List.of());

        assertFalse(a.exercicioEncerrado());
        assertNull(achar(a, "DOTACAO_NAO_UTILIZADA"));
        assertNull(achar(a, "FRUSTRACAO_DE_RECEITA"));
        assertNotNull(achar(a, "EXERCICIO_EM_ANDAMENTO"));
        // Antes do encerramento não há inscrição em restos a pagar.
        assertNull(a.restosAPagar());
    }

    @Test
    @DisplayName("pagamento acima da liquidação é inconsistência dos valores declarados")
    void pagamentoAcimaDaLiquidacao() {
        List<LinhaRreo> b = balanco("100", "100", "100", "100", "100", "90", "80", "85", null);
        AuditoriaOrcamentaria a = MotorAuditoriaOrcamentaria.auditar(2024, 6, b, List.of(), List.of());

        Constatacao c = achar(a, "PAGAMENTO_ACIMA_DA_LIQUIDACAO");
        assertNotNull(c);
        assertEquals(Natureza.INCONSISTENCIA, c.natureza());
        assertEquals(new BigDecimal("5"), c.valor());
        assertEquals(Natureza.INCONSISTENCIA, a.constatacoes().get(0).natureza(), "inconsistências vêm primeiro");
    }

    @Test
    @DisplayName("diferença de centavos não gera inconsistência")
    void toleraArredondamento() {
        List<LinhaRreo> b = balanco("100", "100", "100", "100", "100", "90", "80", "80.40", null);
        AuditoriaOrcamentaria a = MotorAuditoriaOrcamentaria.auditar(2024, 6, b, List.of(), List.of());
        assertNull(achar(a, "PAGAMENTO_ACIMA_DA_LIQUIDACAO"));
    }

    @Test
    @DisplayName("coluna ausente fica nula e vira limitação, nunca zero")
    void ausenteNaoEZero() {
        List<LinhaRreo> b = new ArrayList<>(balanco("100", "100", "100", "100", "100", "90", "80", "80", null));
        b.removeIf(x -> x.coluna().startsWith("DESPESAS PAGAS"));
        AuditoriaOrcamentaria a = MotorAuditoriaOrcamentaria.auditar(2024, 6, b, List.of(), List.of());

        assertNull(a.despesa().paga());
        assertNull(a.despesa().execucaoFinanceira());
        assertTrue(a.limitacoes().stream().anyMatch(t -> t.contains("despesa paga")));
    }

    @Test
    @DisplayName("frustração e excesso de arrecadação")
    void receita() {
        AuditoriaOrcamentaria baixa = MotorAuditoriaOrcamentaria.auditar(2024, 6,
                balanco("100", "100", "70", "100", "100", "70", "70", "70", null), List.of(), List.of());
        assertEquals(new BigDecimal("30"), achar(baixa, "FRUSTRACAO_DE_RECEITA").valor());

        AuditoriaOrcamentaria alta = MotorAuditoriaOrcamentaria.auditar(2024, 6,
                balanco("100", "100", "130", "100", "100", "95", "95", "95", null), List.of(), List.of());
        assertEquals(Natureza.INFORMATIVA, achar(alta, "EXCESSO_DE_ARRECADACAO").natureza());
    }

    @Test
    @DisplayName("orçamento alterado em mais de 20% pede conferência dos créditos adicionais")
    void alteracaoOrcamentaria() {
        AuditoriaOrcamentaria a = MotorAuditoriaOrcamentaria.auditar(2024, 6,
                balanco("100", "100", "100", "100", "130", "120", "120", "120", null), List.of(), List.of());
        Constatacao c = achar(a, "ORCAMENTO_MUITO_ALTERADO");
        assertEquals(new BigDecimal("30"), c.valor());
        assertTrue(c.fundamento().contains("art. 167"));
    }

    @Test
    @DisplayName("déficit de execução menciona o superávit de exercícios anteriores")
    void deficit() {
        List<LinhaRreo> b = new ArrayList<>(balanco("100", "100", "90", "100", "110", "100", "100", "100", null));
        b.add(l(A1, "SuperavitFinanceiro", "Superávit Financeiro Utilizado para Créditos Adicionais",
                "Até o Bimestre (c)", "15"));
        AuditoriaOrcamentaria a = MotorAuditoriaOrcamentaria.auditar(2024, 6, b, List.of(), List.of());

        Constatacao c = achar(a, "DEFICIT_DE_EXECUCAO");
        assertEquals(new BigDecimal("10"), c.valor());
        assertTrue(c.descricao().contains("superávit financeiro"));
    }

    @Test
    @DisplayName("restos a pagar do Anexo 07: estoque, pagos, cancelados e saldo")
    void anexoRestos() {
        List<LinhaRreo> r = List.of(
                l(A7, "RestosAPagarProcessadosENaoProcessadosLiquidadosInscritosEmExerciciosAnteriores",
                        "TOTAL (III) = (I + II)", "Em Exercícios Anteriores (a)", "55799.82"),
                l(A7, "RestosAPagarProcessadosENaoProcessadosLiquidadosInscritosEmExercicioAnterior",
                        "TOTAL (III) = (I + II)", "Em 31 de dezembro de 2023 (b)", "87493991.62"),
                l(A7, "RestosAPagarProcessadosENaoProcessadosLiquidadosPagos", "TOTAL (III) = (I + II)", "Pagos (c)", "73566882.55"),
                l(A7, "RestosAPagarProcessadosENaoProcessadosLiquidadosCancelados", "TOTAL (III) = (I + II)", "Cancelados (d)", "13542697.71"),
                l(A7, "RestosAPagarProcessadosENaoProcessadosLiquidadosCancelados", "PODER EXECUTIVO", "Cancelados (d)", "13542697.71"),
                l(A7, "RestosAPagarNaoProcessadosInscritosEmExercicioAnterior", "TOTAL (III) = (I + II)", "Em 31 de dezembro de 2023 (g)", "104582345.46"),
                l(A7, "RestosAPagarNaoProcessadosPagos", "TOTAL (III) = (I + II)", "Pagos (i)", "59966236.06"),
                l(A7, "RestosAPagarNaoProcessadosCancelados", "TOTAL (III) = (I + II)", "Cancelados (j)", "39370038.40"),
                l(A7, "SaldoTotal", "TOTAL (III) = (I + II)", "Saldo Total L = (e + k)", "5686282.18"));
        AuditoriaOrcamentaria a = MotorAuditoriaOrcamentaria.auditar(2024, 6, aracaju2024(), List.of(), r);

        var rp = a.restosAPagar();
        assertEquals(new BigDecimal("192132136.90"), rp.estoqueInicial(), "só a linha de total entra na soma");
        assertEquals(new BigDecimal("133533118.61"), rp.pagos());
        assertEquals(new BigDecimal("52912736.11"), rp.cancelados());
        assertEquals(new BigDecimal("5686282.18"), rp.saldoAPagar());
        Constatacao c = achar(a, "CANCELAMENTO_DE_RESTOS_PROCESSADOS");
        assertNotNull(c);
        assertEquals(new BigDecimal("13542697.71"), c.valor());
    }

    @Test
    @DisplayName("função saúde e subfunções do Anexo 02, somando o bloco intraorçamentário")
    void saude() {
        String emp = "DESPESAS EMPENHADAS ATÉ O BIMESTRE (b)";
        String dot = "DOTAÇÃO ATUALIZADA (a)";
        List<LinhaRreo> f = new ArrayList<>();
        // A API devolve coluna por coluna; a ordem das contas dentro de cada coluna é a do demonstrativo.
        for (String[] c : new String[][]{{dot, "1000", "600", "300", "300", "500", "50", "50"},
                {emp, "900", "500", "250", "250", "480", "40", "40"}}) {
            f.add(l(A2, "RREO2TotalDespesas", "DESPESAS (EXCETO INTRA-ORÇAMENTÁRIAS) (I)", c[0], c[1]));
            f.add(l(A2, "RREO2TotalDespesas", "Saúde", c[0], c[2]));
            f.add(l(A2, "RREO2TotalDespesas", "Atenção Básica", c[0], c[3]));
            f.add(l(A2, "RREO2TotalDespesas", "FU10 - Administração Geral", c[0], c[4]));
            f.add(l(A2, "RREO2TotalDespesas", "Educação", c[0], c[5]));
            f.add(l(A2, "RREO2TotalDespesasIntra", "Saúde", c[0], c[6]));
            f.add(l(A2, "RREO2TotalDespesasIntra", "Atenção Básica", c[0], c[7]));
        }
        List<LinhaRreo> b = balanco("1000", "1000", "1000", "1000", "1050", "940", "940", "940", null);
        AuditoriaOrcamentaria a = MotorAuditoriaOrcamentaria.auditar(2024, 6, b, f, List.of());

        var s = a.saude();
        assertEquals(new BigDecimal("540"), s.empenhada());
        assertEquals(new BigDecimal("650"), s.dotacaoAtualizada());
        assertEquals(new BigDecimal("83.08"), s.percentualEmpenhado());
        assertEquals(2, s.subfuncoes().size());
        assertEquals("Administração Geral", s.subfuncoes().get(1).nome());
        assertEquals(new BigDecimal("290"), s.subfuncoes().get(0).executado());
    }

    @Test
    @DisplayName("subfunções que não fecham com a função não são exibidas")
    void subfuncoesInconsistentes() {
        String emp = "DESPESAS EMPENHADAS ATÉ O BIMESTRE (b)";
        List<LinhaRreo> f = List.of(
                l(A2, "RREO2TotalDespesas", "Saúde", emp, "500"),
                l(A2, "RREO2TotalDespesas", "Atenção Básica", emp, "100"));
        AuditoriaOrcamentaria a = MotorAuditoriaOrcamentaria.auditar(2024, 6, aracaju2024(), f, List.of());
        assertTrue(a.saude().subfuncoes().isEmpty());
        assertTrue(a.limitacoes().stream().anyMatch(t -> t.contains("subfunções da saúde não foram exibidas")));
    }

    @Test
    @DisplayName("total do anexo por função diferente do balanço é inconsistência")
    void divergenciaEntreAnexos() {
        List<LinhaRreo> f = List.of(l(A2, "RREO2TotalDespesas", "TOTAL (III) = (I + II)",
                "DESPESAS EMPENHADAS ATÉ O BIMESTRE (b)", "3709000000.00"));
        AuditoriaOrcamentaria a = MotorAuditoriaOrcamentaria.auditar(2024, 6, aracaju2024(), f, List.of());
        assertEquals(new BigDecimal("140661.38"), achar(a, "DIVERGENCIA_ENTRE_ANEXOS").valor());
    }

    @Test
    @DisplayName("sem balanço não há auditoria")
    void semBalanco() {
        assertThrows(IllegalArgumentException.class,
                () -> MotorAuditoriaOrcamentaria.auditar(2024, 6, List.of(), List.of(), List.of()));
    }

    @Test
    @DisplayName("formatação em reais no padrão brasileiro")
    void formatacao() {
        assertEquals("R$ 1.234.567,89", MotorAuditoriaOrcamentaria.brl(new BigDecimal("1234567.891")));
        assertEquals("DOTACAO ATUALIZADA", MotorAuditoriaOrcamentaria.normalizar("DOTAÇÃO ATUALIZADA (e)"));
    }
}
