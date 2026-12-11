package com.saude.vigisus.service.orcamento;

import java.math.BigDecimal;
import java.util.List;

public record AuditoriaOrcamentaria(int exercicio, int periodo, boolean exercicioEncerrado, Receita receita, Despesa despesa, RestosAPagar restosAPagar, BigDecimal resultadoOrcamentario, List<Comparacao> planejadoExecutado, List<Grupo> gruposDespesa, List<Grupo> origensReceita, Saude saude, List<Constatacao> constatacoes, List<String> limitacoes) {

    public record Receita(BigDecimal previsaoInicial, BigDecimal previsaoAtualizada, BigDecimal arrecadada, BigDecimal transferenciasRecebidas, BigDecimal transferenciasUniao, BigDecimal transferenciasEstados, BigDecimal superavitAnteriorUsado, BigDecimal percentualArrecadado) {
    }

    public record Despesa(BigDecimal dotacaoInicial, BigDecimal dotacaoAtualizada, BigDecimal empenhada, BigDecimal liquidada, BigDecimal paga, BigDecimal saldoDotacao, BigDecimal percentualEmpenhado, BigDecimal percentualLiquidado, BigDecimal percentualPago, BigDecimal execucaoFinanceira) {
    }

    public record RestosAPagar(BigDecimal inscritosProcessados, BigDecimal inscritosNaoProcessados, BigDecimal inscritosNoExercicio, BigDecimal percentualDoEmpenhado, BigDecimal estoqueInicial, BigDecimal pagos, BigDecimal cancelados, BigDecimal canceladosProcessados, BigDecimal saldoAPagar) {
    }

    public record Saude(BigDecimal dotacaoInicial, BigDecimal dotacaoAtualizada, BigDecimal empenhada, BigDecimal liquidada, BigDecimal restosNaoProcessados, BigDecimal saldoDotacao, BigDecimal percentualEmpenhado, BigDecimal participacaoNaDespesa, List<Grupo> subfuncoes) {
    }

    public record Constatacao(String codigo, Natureza natureza, String titulo, String descricao, BigDecimal valor, String fundamento, String naoSignifica, List<String> diligencias, List<String> referencias) {
    }

    public static enum Natureza {
        INCONSISTENCIA("Inconsist\u00eancia nos valores declarados"),
        PONTO_DE_ATENCAO("Ponto de aten\u00e7\u00e3o"),
        INFORMATIVA("Informa\u00e7\u00e3o");

        private final String rotulo;

        private Natureza(String rotulo) {
            this.rotulo = rotulo;
        }

        public String getRotulo() {
            return this.rotulo;
        }
    }

    public record Grupo(String codigo, String nome, BigDecimal planejado, BigDecimal executado, BigDecimal liquidado, BigDecimal pago, BigDecimal percentual) {
    }

    public record Comparacao(String codigo, String titulo, String rotuloPlanejado, BigDecimal planejado, String rotuloExecutado, BigDecimal executado, BigDecimal diferenca, BigDecimal percentual, String leitura) {
    }
}

