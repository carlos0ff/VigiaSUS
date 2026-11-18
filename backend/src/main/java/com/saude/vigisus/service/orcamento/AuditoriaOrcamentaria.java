package com.saude.vigisus.service.orcamento;

import java.math.BigDecimal;
import java.util.List;

/**
 * Resultado da auditoria orçamentária de um ente num exercício.
 *
 * <p>Todo campo monetário pode ser nulo. Nulo significa "o demonstrativo não
 * traz esse valor" e nunca é trocado por zero: zero afirmaria que nada foi
 * previsto, empenhado ou pago, quando o fato é que a informação não existe.</p>
 *
 * @param exercicio             ano analisado
 * @param periodo               bimestre do relatório usado, de 1 a 6
 * @param exercicioEncerrado    {@code true} quando o relatório é o do 6º bimestre
 * @param receita               previsão e arrecadação
 * @param despesa               dotação e os três estágios da execução
 * @param restosAPagar          despesas empenhadas e não pagas; nulo se não calculável
 * @param resultadoOrcamentario receita arrecadada menos despesa empenhada
 * @param planejadoExecutado    confronto entre o planejado e o executado, etapa por etapa
 * @param gruposDespesa         execução por grupo de natureza de despesa
 * @param origensReceita        arrecadação por origem
 * @param saude                 função saúde; nulo se o anexo por função não está disponível
 * @param constatacoes          o que os números mostram e pede verificação
 * @param limitacoes            o que esta análise não cobre
 */
public record AuditoriaOrcamentaria(int exercicio, int periodo, boolean exercicioEncerrado, Receita receita,
                                    Despesa despesa, RestosAPagar restosAPagar, BigDecimal resultadoOrcamentario,
                                    List<Comparacao> planejadoExecutado, List<Grupo> gruposDespesa,
                                    List<Grupo> origensReceita, Saude saude, List<Constatacao> constatacoes,
                                    List<String> limitacoes) {

    /**
     * @param previsaoInicial          receita prevista na lei orçamentária
     * @param previsaoAtualizada       previsão depois das reestimativas
     * @param arrecadada               receita realizada, acumulada no ano
     * @param transferenciasRecebidas  transferências correntes e de capital recebidas de outros entes
     * @param transferenciasUniao      parcela vinda da União
     * @param transferenciasEstados    parcela vinda dos estados
     * @param superavitAnteriorUsado   superávit financeiro de exercícios anteriores usado como fonte de créditos
     * @param percentualArrecadado     arrecadada / previsão atualizada, em %
     */
    public record Receita(BigDecimal previsaoInicial, BigDecimal previsaoAtualizada, BigDecimal arrecadada,
                          BigDecimal transferenciasRecebidas, BigDecimal transferenciasUniao,
                          BigDecimal transferenciasEstados, BigDecimal superavitAnteriorUsado,
                          BigDecimal percentualArrecadado) {
    }

    /**
     * @param dotacaoInicial      orçamento aprovado na lei orçamentária
     * @param dotacaoAtualizada   orçamento depois dos créditos adicionais e anulações
     * @param empenhada           despesa comprometida
     * @param liquidada           despesa com entrega atestada
     * @param paga                despesa paga
     * @param saldoDotacao        dotação atualizada menos empenhada: autorização de gasto não utilizada
     * @param percentualEmpenhado empenhada / dotação atualizada, em %
     * @param percentualLiquidado liquidada / empenhada, em %
     * @param percentualPago      paga / liquidada, em %
     * @param execucaoFinanceira  paga / dotação atualizada, em %
     */
    public record Despesa(BigDecimal dotacaoInicial, BigDecimal dotacaoAtualizada, BigDecimal empenhada,
                          BigDecimal liquidada, BigDecimal paga, BigDecimal saldoDotacao,
                          BigDecimal percentualEmpenhado, BigDecimal percentualLiquidado,
                          BigDecimal percentualPago, BigDecimal execucaoFinanceira) {
    }

    /**
     * @param inscritosProcessados    liquidado e não pago no exercício (só no 6º bimestre)
     * @param inscritosNaoProcessados empenhado e não liquidado, inscrito no fim do exercício
     * @param inscritosNoExercicio    soma dos dois anteriores
     * @param percentualDoEmpenhado   inscritos no exercício / empenhado, em %
     * @param estoqueInicial          restos a pagar vindos de exercícios anteriores
     * @param pagos                   parcela do estoque paga neste exercício
     * @param cancelados              parcela do estoque cancelada neste exercício
     * @param canceladosProcessados   cancelamentos de despesa cuja entrega já havia sido atestada
     * @param saldoAPagar             estoque de exercícios anteriores ainda a pagar
     */
    public record RestosAPagar(BigDecimal inscritosProcessados, BigDecimal inscritosNaoProcessados,
                               BigDecimal inscritosNoExercicio, BigDecimal percentualDoEmpenhado,
                               BigDecimal estoqueInicial, BigDecimal pagos, BigDecimal cancelados,
                               BigDecimal canceladosProcessados, BigDecimal saldoAPagar) {
    }

    /**
     * Uma etapa do confronto entre planejado e executado.
     *
     * @param codigo          identificador estável da etapa
     * @param titulo          nome da etapa
     * @param rotuloPlanejado o que é a base de comparação
     * @param planejado       valor da base
     * @param rotuloExecutado o que é comparado com a base
     * @param executado       valor comparado
     * @param diferenca       executado menos planejado
     * @param percentual      executado / planejado, em %
     * @param leitura         como interpretar a diferença, em linguagem direta
     */
    public record Comparacao(String codigo, String titulo, String rotuloPlanejado, BigDecimal planejado,
                             String rotuloExecutado, BigDecimal executado, BigDecimal diferenca,
                             BigDecimal percentual, String leitura) {
    }

    /**
     * Uma fatia da receita ou da despesa.
     *
     * @param codigo     conta de origem no demonstrativo
     * @param nome       nome de exibição
     * @param planejado  previsão atualizada (receita) ou dotação atualizada (despesa)
     * @param executado  arrecadado (receita) ou empenhado (despesa)
     * @param liquidado  despesa liquidada; nulo para receita
     * @param pago       despesa paga; nulo para receita e para o anexo por função, que não traz pagamento
     * @param percentual executado / planejado, em %
     */
    public record Grupo(String codigo, String nome, BigDecimal planejado, BigDecimal executado,
                        BigDecimal liquidado, BigDecimal pago, BigDecimal percentual) {
    }

    /**
     * Função saúde, conforme o anexo de despesa por função.
     *
     * @param dotacaoInicial        dotação da saúde na lei orçamentária
     * @param dotacaoAtualizada     dotação da saúde depois das alterações
     * @param empenhada             despesa empenhada na saúde
     * @param liquidada             despesa liquidada na saúde
     * @param restosNaoProcessados  empenhado e não liquidado, inscrito em restos a pagar
     * @param saldoDotacao          dotação atualizada menos empenhada
     * @param percentualEmpenhado   empenhada / dotação atualizada, em %
     * @param participacaoNaDespesa empenhada na saúde / empenhada total, em %
     * @param subfuncoes            subfunções da saúde; vazio quando não foi possível atribuí-las com segurança
     */
    public record Saude(BigDecimal dotacaoInicial, BigDecimal dotacaoAtualizada, BigDecimal empenhada,
                        BigDecimal liquidada, BigDecimal restosNaoProcessados, BigDecimal saldoDotacao,
                        BigDecimal percentualEmpenhado, BigDecimal participacaoNaDespesa, List<Grupo> subfuncoes) {
    }

    /** Peso de uma constatação. Nenhum dos três níveis afirma irregularidade. */
    public enum Natureza {
        /** Os valores declarados contrariam uma regra contábil ou legal; pode ser erro de preenchimento. */
        INCONSISTENCIA("Inconsistência nos valores declarados"),
        /** Indicador de gestão fora do usual, que merece explicação. */
        PONTO_DE_ATENCAO("Ponto de atenção"),
        /** Contexto necessário para ler os demais números. */
        INFORMATIVA("Informação");

        private final String rotulo;

        Natureza(String rotulo) {
            this.rotulo = rotulo;
        }

        public String getRotulo() {
            return rotulo;
        }
    }

    /**
     * Algo que os números mostram e que pede verificação.
     *
     * <p>O campo {@code naoSignifica} é obrigatório de propósito. Um saldo de
     * dotação ou uma inscrição em restos a pagar são lidos, por quem não é da
     * área, como "dinheiro que sumiu". A constatação carrega junto a leitura
     * que ela <em>não</em> autoriza, para que a ressalva não se perca quando o
     * texto for copiado para um relatório.</p>
     *
     * @param codigo       identificador estável da regra
     * @param natureza     peso da constatação
     * @param titulo       resumo em uma linha
     * @param descricao    o que foi observado, com os valores
     * @param valor        valor envolvido, quando demonstrável pelos próprios números
     * @param fundamento   norma que dá sentido à verificação
     * @param naoSignifica o que a constatação não permite concluir
     * @param diligencias  o que verificar em seguida
     * @param referencias  linhas e colunas do demonstrativo de onde saíram os valores
     */
    public record Constatacao(String codigo, Natureza natureza, String titulo, String descricao, BigDecimal valor,
                              String fundamento, String naoSignifica, List<String> diligencias,
                              List<String> referencias) {
    }
}
