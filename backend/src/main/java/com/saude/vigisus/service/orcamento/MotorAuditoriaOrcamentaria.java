package com.saude.vigisus.service.orcamento;

import com.saude.vigisus.client.siconfi.LinhaRreo;
import com.saude.vigisus.service.orcamento.AuditoriaOrcamentaria.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.Normalizer;
import java.util.*;

/**
 * Cálculo da auditoria orçamentária a partir do RREO de um ente.
 *
 * <p>Não acessa rede nem banco: recebe as linhas dos demonstrativos e devolve
 * os indicadores. Toda a aritmética é feita aqui, em {@link BigDecimal}; nada
 * é delegado a modelo de linguagem.</p>
 *
 * <h2>O que o motor não confunde</h2>
 *
 * <p>Orçamento é <em>autorização</em> de gasto, não dinheiro. Quando um ente
 * empenha menos do que a dotação, o que sobra é autorização não utilizada —
 * que caduca no fim do exercício — e não recurso desaparecido. Do mesmo modo,
 * empenhar e não pagar no ano gera restos a pagar, mecanismo previsto em lei.
 * Por isso nenhuma constatação daqui é rotulada como indício de desvio: elas
 * são indicadores de gestão ou inconsistências dos valores declarados, e cada
 * uma informa o que <em>não</em> se pode concluir dela.</p>
 *
 * <p>Desvio só se demonstra seguindo o dinheiro que saiu do caixa: contrato,
 * nota fiscal, ordem bancária, entrega. O RREO é agregado e não identifica
 * nada disso — o que ele mostra é onde vale a pena olhar.</p>
 */
public final class MotorAuditoriaOrcamentaria {

    private static final BigDecimal CEM = BigDecimal.valueOf(100);

    private static final String FONTE_BALANCO = "RREO, Anexo 01 (Balanço Orçamentário)";
    private static final String FONTE_FUNCAO = "RREO, Anexo 02 (Despesas por Função e Subfunção)";
    private static final String FONTE_RESTOS = "RREO, Anexo 07 (Restos a Pagar por Poder e Órgão)";

    /** Blocos do Anexo 02: despesas com terceiros e despesas entre órgãos do próprio ente. */
    private static final String BLOCO_EXCETO_INTRA = "RREO2TotalDespesas";
    private static final String BLOCO_INTRA = "RREO2TotalDespesasIntra";

    /** Funções de governo (Portaria MOG 42/1999), usadas para saber onde termina a lista de subfunções da saúde. */
    private static final Set<String> FUNCOES = Set.of(
            "LEGISLATIVA", "JUDICIARIA", "ESSENCIAL A JUSTICA", "ADMINISTRACAO", "DEFESA NACIONAL",
            "SEGURANCA PUBLICA", "RELACOES EXTERIORES", "ASSISTENCIA SOCIAL", "PREVIDENCIA SOCIAL", "SAUDE",
            "TRABALHO", "EDUCACAO", "CULTURA", "DIREITOS DA CIDADANIA", "URBANISMO", "HABITACAO", "SANEAMENTO",
            "GESTAO AMBIENTAL", "CIENCIA E TECNOLOGIA", "AGRICULTURA", "ORGANIZACAO AGRARIA", "INDUSTRIA",
            "COMERCIO E SERVICOS", "COMUNICACOES", "ENERGIA", "TRANSPORTE", "DESPORTO E LAZER",
            "ENCARGOS ESPECIAIS", "RESERVA DE CONTINGENCIA", "RESERVA DO RPPS");

    /** Grupos de natureza de despesa do balanço, na ordem de exibição. */
    private static final Map<String, String> GRUPOS_DESPESA = ordenado(
            "PessoalEEncargosSociais", "Pessoal e encargos sociais",
            "JurosEEncargosDaDivida", "Juros e encargos da dívida",
            "OutrasDespesasCorrentes", "Outras despesas correntes",
            "Investimentos", "Investimentos",
            "InversoesFinanceiras", "Inversões financeiras",
            "AmortizacaoDaDivida", "Amortização da dívida");

    /** Origens de receita do balanço, na ordem de exibição. */
    private static final Map<String, String> ORIGENS_RECEITA = ordenado(
            "ReceitaTributaria", "Impostos, taxas e contribuições de melhoria",
            "ReceitaDeContribuicoes", "Contribuições",
            "ReceitaPatrimonial", "Receita patrimonial",
            "ReceitaAgropecuaria", "Receita agropecuária",
            "ReceitaIndustrial", "Receita industrial",
            "ReceitaDeServicos", "Receita de serviços",
            "TransferenciasCorrentes", "Transferências correntes",
            "OutrasReceitasCorrentes", "Outras receitas correntes",
            "ReceitasDeOperacoesDeCredito", "Operações de crédito",
            "AlienacaoDeBens", "Alienação de bens",
            "AmortizacoesDeEmprestimos", "Amortização de empréstimos",
            "TransferenciasDeCapital", "Transferências de capital",
            "OutrasReceitasDeCapital", "Outras receitas de capital",
            "ReceitasIntraOrcamentariasTotal", "Receitas intraorçamentárias");

    private MotorAuditoriaOrcamentaria() {
    }

    /**
     * Limiares das constatações. São convenções de triagem, não limites legais:
     * dizem a partir de que ponto um indicador merece explicação.
     *
     * @param execucaoMinima        empenhado / dotação atualizada, em %, abaixo do qual a dotação
     *                              não utilizada vira ponto de atenção
     * @param arrecadacaoMinima     arrecadado / previsto, em %, abaixo do qual há frustração de receita
     * @param arrecadacaoMaxima     arrecadado / previsto, em %, acima do qual a previsão foi subestimada
     * @param alteracaoMaxima       variação entre dotação inicial e atualizada, em %, que pede
     *                              conferência dos créditos adicionais
     * @param restosAPagarMaximo    restos a pagar inscritos / empenhado, em %
     * @param cancelamentoRelevante restos a pagar processados cancelados / estoque inicial, em %
     * @param tolerancia            diferença em reais ignorada nas comparações (arredondamento)
     */
    public record Parametros(BigDecimal execucaoMinima, BigDecimal arrecadacaoMinima, BigDecimal arrecadacaoMaxima,
                             BigDecimal alteracaoMaxima, BigDecimal restosAPagarMaximo,
                             BigDecimal cancelamentoRelevante, BigDecimal tolerancia) {

        /** Limiares usados quando o chamador não informa outros. */
        public static Parametros padrao() {
            return new Parametros(BigDecimal.valueOf(80), BigDecimal.valueOf(90), BigDecimal.valueOf(110),
                    BigDecimal.valueOf(20), BigDecimal.valueOf(10), BigDecimal.ONE, BigDecimal.ONE);
        }
    }

    /** Colunas do RREO que entram no cálculo. */
    enum Grandeza {
        PREVISAO_INICIAL, PREVISAO_ATUALIZADA, RECEITA_REALIZADA,
        DOTACAO_INICIAL, DOTACAO_ATUALIZADA, EMPENHADA, LIQUIDADA, PAGA, RP_NAO_PROCESSADOS;

        /**
         * Reconhece a coluna pelo rótulo, ignorando acentos, caixa e as letras
         * entre parênteses — "(a)", "(e)" — que mudam de um anexo para outro.
         *
         * @return a grandeza, ou {@code null} para colunas que não são usadas
         *         (percentuais, saldos e valores só do bimestre)
         */
        static Grandeza de(String coluna) {
            String c = normalizar(coluna);
            if (c.startsWith("PREVISAO INICIAL")) return PREVISAO_INICIAL;
            if (c.startsWith("PREVISAO ATUALIZADA")) return PREVISAO_ATUALIZADA;
            if (c.startsWith("DOTACAO INICIAL")) return DOTACAO_INICIAL;
            if (c.startsWith("DOTACAO ATUALIZADA")) return DOTACAO_ATUALIZADA;
            if (c.startsWith("DESPESAS EMPENHADAS ATE O BIMESTRE")) return EMPENHADA;
            if (c.startsWith("DESPESAS LIQUIDADAS ATE O BIMESTRE")) return LIQUIDADA;
            if (c.startsWith("DESPESAS PAGAS ATE O BIMESTRE")) return PAGA;
            if (c.startsWith("INSCRITAS EM RESTOS A PAGAR NAO PROCESSADOS")) return RP_NAO_PROCESSADOS;
            if (c.equals("ATE O BIMESTRE")
                    || (c.startsWith("RECEITAS REALIZADAS") && c.endsWith("ATE O BIMESTRE"))) return RECEITA_REALIZADA;
            return null;
        }
    }

    /** Auditoria com os limiares padrão. */
    public static AuditoriaOrcamentaria auditar(int exercicio, int periodo, List<LinhaRreo> balanco,
                                                List<LinhaRreo> funcoes, List<LinhaRreo> restos) {
        return auditar(exercicio, periodo, balanco, funcoes, restos, Parametros.padrao());
    }

    /**
     * Calcula os indicadores e as constatações de um exercício.
     *
     * @param exercicio ano do relatório
     * @param periodo   bimestre do relatório, de 1 a 6
     * @param balanco   linhas do Anexo 01; obrigatório
     * @param funcoes   linhas do Anexo 02, ou vazio/nulo se indisponível
     * @param restos    linhas do Anexo 07, ou vazio/nulo se indisponível
     * @param p         limiares das constatações
     * @return a auditoria; campos sem origem no demonstrativo vêm nulos
     * @throws IllegalArgumentException se o balanço estiver vazio
     */
    public static AuditoriaOrcamentaria auditar(int exercicio, int periodo, List<LinhaRreo> balanco,
                                                List<LinhaRreo> funcoes, List<LinhaRreo> restos, Parametros p) {
        if (balanco == null || balanco.isEmpty()) {
            throw new IllegalArgumentException("Sem o balanço orçamentário não há o que auditar.");
        }
        boolean encerrado = periodo == 6;
        List<String> limitacoes = new ArrayList<>();
        List<Constatacao> constatacoes = new ArrayList<>();

        Map<String, Map<Grandeza, BigDecimal>> b = indexarPorConta(balanco);
        String contaReceita = primeiraPresente(b, "TotalReceitas", "SubtotalDasReceitas", "ReceitasExcetoIntraOrcamentarias");
        String contaDespesa = primeiraPresente(b, "TotalDespesas", "SubtotalDasDespesas", "DespesasExcetoIntraOrcamentarias");

        // ── Receita ──────────────────────────────────────────────────────────
        BigDecimal previsaoInicial = valor(b, contaReceita, Grandeza.PREVISAO_INICIAL);
        BigDecimal previsaoAtualizada = valor(b, contaReceita, Grandeza.PREVISAO_ATUALIZADA);
        BigDecimal arrecadada = valor(b, contaReceita, Grandeza.RECEITA_REALIZADA);
        BigDecimal transfUniao = somar(
                valor(b, "TransferenciasCorrentesDaUniaoEDeSuasEntidades", Grandeza.RECEITA_REALIZADA),
                valor(b, "TransferenciasDeCapitalDaUniaoEDeSuasEntidades", Grandeza.RECEITA_REALIZADA));
        BigDecimal transfEstados = somar(
                valor(b, "TransferenciasCorrentesDosEstadosEDoDistritoFederalEDeSuasEntidades", Grandeza.RECEITA_REALIZADA),
                valor(b, "TransferenciasDeCapitalDosEstadosEDoDistritoFederalEDeSuasEntidades", Grandeza.RECEITA_REALIZADA));
        BigDecimal transferencias = somar(
                valor(b, "TransferenciasCorrentes", Grandeza.RECEITA_REALIZADA),
                valor(b, "TransferenciasDeCapital", Grandeza.RECEITA_REALIZADA));
        BigDecimal superavitAnterior = primeiroNaoNulo(
                valor(b, "SuperavitFinanceiro", Grandeza.RECEITA_REALIZADA),
                valor(b, "SuperavitFinanceiro", Grandeza.PREVISAO_ATUALIZADA));
        Receita receita = new Receita(previsaoInicial, previsaoAtualizada, arrecadada, transferencias,
                transfUniao, transfEstados, superavitAnterior, percentual(arrecadada, previsaoAtualizada));

        // ── Despesa ──────────────────────────────────────────────────────────
        BigDecimal dotacaoInicial = valor(b, contaDespesa, Grandeza.DOTACAO_INICIAL);
        BigDecimal dotacaoAtualizada = valor(b, contaDespesa, Grandeza.DOTACAO_ATUALIZADA);
        BigDecimal empenhada = valor(b, contaDespesa, Grandeza.EMPENHADA);
        BigDecimal liquidada = valor(b, contaDespesa, Grandeza.LIQUIDADA);
        BigDecimal paga = valor(b, contaDespesa, Grandeza.PAGA);
        Despesa despesa = new Despesa(dotacaoInicial, dotacaoAtualizada, empenhada, liquidada, paga,
                subtrair(dotacaoAtualizada, empenhada), percentual(empenhada, dotacaoAtualizada),
                percentual(liquidada, empenhada), percentual(paga, liquidada), percentual(paga, dotacaoAtualizada));

        for (Map.Entry<String, BigDecimal> e : MotorAuditoriaOrcamentaria.<BigDecimal>ordenado("previsão atualizada da receita", previsaoAtualizada,
                "receita arrecadada", arrecadada, "dotação atualizada", dotacaoAtualizada,
                "despesa empenhada", empenhada, "despesa liquidada", liquidada, "despesa paga", paga).entrySet()) {
            if (e.getValue() == null) {
                limitacoes.add("O balanço orçamentário deste exercício não traz a coluna de " + e.getKey()
                        + "; os indicadores que dependem dela ficaram sem valor.");
            }
        }

        // ── Restos a pagar ───────────────────────────────────────────────────
        RestosAPagar restosAPagar = restosAPagar(encerrado, b, contaDespesa, empenhada, liquidada, paga, restos);
        if (restos == null || restos.isEmpty()) {
            limitacoes.add("Anexo 07 do RREO indisponível: sem o estoque, os pagamentos e os cancelamentos de "
                    + "restos a pagar de exercícios anteriores.");
        }

        BigDecimal resultado = subtrair(arrecadada, empenhada);

        // ── Planejado × executado ────────────────────────────────────────────
        List<Comparacao> comparacoes = comparacoes(receita, despesa, encerrado);

        // ── Detalhamentos ────────────────────────────────────────────────────
        List<Grupo> gruposDespesa = gruposDespesa(b);
        List<Grupo> origensReceita = origensReceita(b);
        Saude saude = saude(funcoes, empenhada, p, limitacoes);
        if (funcoes == null || funcoes.isEmpty()) {
            limitacoes.add("Anexo 02 do RREO indisponível: sem o detalhamento da despesa por função, inclusive a saúde.");
        }

        // ── Constatações ─────────────────────────────────────────────────────
        if (!encerrado) {
            constatacoes.add(new Constatacao("EXERCICIO_EM_ANDAMENTO", Natureza.INFORMATIVA,
                    "Exercício em andamento",
                    "Os valores são acumulados até o " + periodo + "º bimestre de " + exercicio
                            + ". Saldos e percentuais ainda vão mudar até o encerramento do exercício.",
                    null, "LRF (LC 101/2000), art. 52: o RREO é publicado a cada bimestre.",
                    "Execução baixa no meio do ano não indica problema: a despesa não se distribui "
                            + "igualmente pelos meses.",
                    List.of("Repetir a análise com o relatório do 6º bimestre."),
                    List.of(FONTE_BALANCO)));
        }
        constatarInconsistencias(constatacoes, despesa, p);
        constatarReceita(constatacoes, receita, encerrado, p);
        constatarAlteracaoOrcamentaria(constatacoes, despesa, p);
        if (encerrado) {
            constatarDotacaoNaoUtilizada(constatacoes, despesa, p);
            constatarRestosAPagar(constatacoes, restosAPagar, despesa, p);
            constatarDeficit(constatacoes, receita, despesa, resultado, p);
            constatarSaude(constatacoes, saude, p);
        }
        constatarCancelamentoDeRestos(constatacoes, restosAPagar, p);
        constatarDivergenciaEntreAnexos(constatacoes, funcoes, empenhada, p);
        constatacoes.sort(Comparator.comparing(Constatacao::natureza));

        limitacoes.add("Os valores são os declarados pelo próprio ente ao Tesouro Nacional no RREO "
                + "(LRF, art. 52). Não foram auditados nem conferidos com extratos bancários.");
        limitacoes.add("O RREO é agregado: não identifica fornecedores, contratos nem beneficiários. "
                + "Seguir o dinheiro exige cruzar com contratos, notas fiscais e ordens de pagamento.");
        limitacoes.add("O mínimo constitucional da saúde (LC 141/2012) não é calculado aqui: depende do "
                + "demonstrativo próprio da saúde, declarado no SIOPS, e não dos anexos usados nesta análise.");
        limitacoes.add("Valores nominais, sem correção pela inflação.");
        if (!encerrado) {
            limitacoes.add("Exercício em andamento: as verificações de fim de exercício (dotação não utilizada, "
                    + "restos a pagar inscritos, resultado orçamentário) não foram aplicadas.");
        }

        return new AuditoriaOrcamentaria(exercicio, periodo, encerrado, receita, despesa, restosAPagar, resultado,
                comparacoes, gruposDespesa, origensReceita, saude, List.copyOf(constatacoes), List.copyOf(limitacoes));
    }

    // ── Restos a pagar ───────────────────────────────────────────────────────

    private static RestosAPagar restosAPagar(boolean encerrado, Map<String, Map<Grandeza, BigDecimal>> b,
                                            String contaDespesa, BigDecimal empenhada, BigDecimal liquidada,
                                            BigDecimal paga, List<LinhaRreo> restos) {
        // Só existe inscrição no encerramento: até lá, o que está empenhado e
        // não pago ainda pode ser liquidado, pago ou anulado dentro do ano.
        BigDecimal processados = encerrado ? naoNegativo(subtrair(liquidada, paga)) : null;
        BigDecimal naoProcessados = null;
        if (encerrado) {
            naoProcessados = primeiroNaoNulo(valor(b, contaDespesa, Grandeza.RP_NAO_PROCESSADOS),
                    naoNegativo(subtrair(empenhada, liquidada)));
        }
        BigDecimal inscritos = encerrado ? somar(processados, naoProcessados) : null;

        BigDecimal estoque = null, pagos = null, cancelados = null, canceladosProcessados = null, saldo = null;
        if (restos != null && !restos.isEmpty()) {
            Map<String, BigDecimal> t = totaisDeRestos(restos);
            estoque = somar(
                    t.get("RestosAPagarProcessadosENaoProcessadosLiquidadosInscritosEmExerciciosAnteriores"),
                    t.get("RestosAPagarProcessadosENaoProcessadosLiquidadosInscritosEmExercicioAnterior"),
                    t.get("RestosAPagarNaoProcessadosInscritosEmExerciciosAnteriores"),
                    t.get("RestosAPagarNaoProcessadosInscritosEmExercicioAnterior"));
            pagos = somar(t.get("RestosAPagarProcessadosENaoProcessadosLiquidadosPagos"),
                    t.get("RestosAPagarNaoProcessadosPagos"));
            canceladosProcessados = t.get("RestosAPagarProcessadosENaoProcessadosLiquidadosCancelados");
            cancelados = somar(canceladosProcessados, t.get("RestosAPagarNaoProcessadosCancelados"));
            saldo = primeiroNaoNulo(t.get("SaldoTotal"),
                    somar(t.get("RestosAPagarProcessadosENaoProcessadosLiquidadosAPagar"),
                            t.get("RestosAPagarNaoProcessadosAPagar")));
        }
        if (inscritos == null && estoque == null && pagos == null && cancelados == null && saldo == null) return null;
        return new RestosAPagar(processados, naoProcessados, inscritos, percentual(inscritos, empenhada),
                estoque, pagos, cancelados, canceladosProcessados, saldo);
    }

    /** Linha de total do Anexo 07: cada medida é uma conta própria, identificada pelo código. */
    private static Map<String, BigDecimal> totaisDeRestos(List<LinhaRreo> restos) {
        Map<String, BigDecimal> totais = new HashMap<>();
        for (LinhaRreo l : restos) {
            if (!normalizar(l.conta()).startsWith("TOTAL")) continue;
            totais.merge(l.codConta(), l.valor(), BigDecimal::add);
        }
        return totais;
    }

    // ── Planejado × executado ────────────────────────────────────────────────

    private static List<Comparacao> comparacoes(Receita r, Despesa d, boolean encerrado) {
        List<Comparacao> lista = new ArrayList<>();
        String ate = encerrado ? "" : " até o bimestre";

        if (r.previsaoAtualizada() != null && r.arrecadada() != null) {
            BigDecimal dif = r.arrecadada().subtract(r.previsaoAtualizada());
            String leitura = dif.signum() >= 0
                    ? "Entrou " + brl(dif) + " a mais do que o previsto" + ate + "."
                    : "Entrou " + brl(dif.negate()) + " a menos do que o previsto" + ate
                            + ". Receita prevista e não arrecadada é dinheiro que não chegou a existir.";
            lista.add(new Comparacao("RECEITA", "Receita", "Previsão atualizada", r.previsaoAtualizada(),
                    "Arrecadada", r.arrecadada(), dif, r.percentualArrecadado(), leitura));
        }
        if (d.dotacaoInicial() != null && d.dotacaoAtualizada() != null) {
            BigDecimal dif = d.dotacaoAtualizada().subtract(d.dotacaoInicial());
            String leitura = dif.signum() == 0
                    ? "O orçamento aprovado não foi alterado."
                    : "O orçamento foi " + (dif.signum() > 0 ? "ampliado" : "reduzido") + " em " + brl(dif.abs())
                            + " por créditos adicionais e anulações. Alterar o orçamento durante o ano é previsto em lei.";
            lista.add(new Comparacao("ORCAMENTO", "Orçamento", "Dotação inicial (LOA)", d.dotacaoInicial(),
                    "Dotação atualizada", d.dotacaoAtualizada(), dif,
                    percentual(d.dotacaoAtualizada(), d.dotacaoInicial()), leitura));
        }
        if (d.dotacaoAtualizada() != null && d.empenhada() != null) {
            BigDecimal dif = d.empenhada().subtract(d.dotacaoAtualizada());
            String leitura = dif.signum() <= 0
                    ? brl(dif.negate()) + " de dotação não foram empenhados" + ate
                            + ". Isso é autorização de gasto não utilizada: não é dinheiro em caixa nem dinheiro desviado."
                    : "O empenhado supera a dotação em " + brl(dif) + ", o que os valores declarados não deveriam permitir.";
            lista.add(new Comparacao("EMPENHO", "Empenho", "Dotação atualizada", d.dotacaoAtualizada(),
                    "Empenhada", d.empenhada(), dif, d.percentualEmpenhado(), leitura));
        }
        if (d.empenhada() != null && d.liquidada() != null) {
            BigDecimal dif = d.liquidada().subtract(d.empenhada());
            String leitura = dif.signum() <= 0
                    ? brl(dif.negate()) + " empenhados ainda sem entrega atestada" + ate
                            + (encerrado ? ": são inscritos em restos a pagar não processados." : ".")
                    : "O liquidado supera o empenhado em " + brl(dif) + ", o que os valores declarados não deveriam permitir.";
            lista.add(new Comparacao("LIQUIDACAO", "Liquidação", "Empenhada", d.empenhada(),
                    "Liquidada", d.liquidada(), dif, d.percentualLiquidado(), leitura));
        }
        if (d.liquidada() != null && d.paga() != null) {
            BigDecimal dif = d.paga().subtract(d.liquidada());
            String leitura = dif.signum() <= 0
                    ? brl(dif.negate()) + " com entrega atestada e ainda não pagos" + ate
                            + (encerrado ? ": são inscritos em restos a pagar processados." : ".")
                    : "O pago supera o liquidado em " + brl(dif) + ", o que os valores declarados não deveriam permitir.";
            lista.add(new Comparacao("PAGAMENTO", "Pagamento", "Liquidada", d.liquidada(),
                    "Paga", d.paga(), dif, d.percentualPago(), leitura));
        }
        return List.copyOf(lista);
    }

    // ── Detalhamentos ────────────────────────────────────────────────────────

    private static List<Grupo> gruposDespesa(Map<String, Map<Grandeza, BigDecimal>> b) {
        List<Grupo> grupos = new ArrayList<>();
        for (Map.Entry<String, String> g : GRUPOS_DESPESA.entrySet()) {
            // O total do balanço inclui as operações entre órgãos do próprio ente;
            // os grupos somam as duas linhas para fechar com ele.
            String intra = g.getKey() + "Intra";
            BigDecimal dotacao = somar(valor(b, g.getKey(), Grandeza.DOTACAO_ATUALIZADA), valor(b, intra, Grandeza.DOTACAO_ATUALIZADA));
            BigDecimal empenhada = somar(valor(b, g.getKey(), Grandeza.EMPENHADA), valor(b, intra, Grandeza.EMPENHADA));
            BigDecimal liquidada = somar(valor(b, g.getKey(), Grandeza.LIQUIDADA), valor(b, intra, Grandeza.LIQUIDADA));
            BigDecimal paga = somar(valor(b, g.getKey(), Grandeza.PAGA), valor(b, intra, Grandeza.PAGA));
            if (dotacao == null && empenhada == null) continue;
            grupos.add(new Grupo(g.getKey(), g.getValue(), dotacao, empenhada, liquidada, paga,
                    percentual(empenhada, dotacao)));
        }
        return List.copyOf(grupos);
    }

    private static List<Grupo> origensReceita(Map<String, Map<Grandeza, BigDecimal>> b) {
        List<Grupo> origens = new ArrayList<>();
        for (Map.Entry<String, String> o : ORIGENS_RECEITA.entrySet()) {
            String conta = o.getKey();
            if (conta.equals("ReceitasIntraOrcamentariasTotal") && !b.containsKey(conta)) {
                conta = "ReceitasIntraOrcamentarias";
            }
            BigDecimal previsao = valor(b, conta, Grandeza.PREVISAO_ATUALIZADA);
            BigDecimal arrecadada = valor(b, conta, Grandeza.RECEITA_REALIZADA);
            if (previsao == null && arrecadada == null) continue;
            origens.add(new Grupo(conta, o.getValue(), previsao, arrecadada, null, null,
                    percentual(arrecadada, previsao)));
        }
        return List.copyOf(origens);
    }

    private static Saude saude(List<LinhaRreo> funcoes, BigDecimal empenhadaTotal, Parametros p, List<String> limitacoes) {
        if (funcoes == null || funcoes.isEmpty()) return null;

        // bloco -> conta -> grandeza, na ordem em que as contas aparecem no demonstrativo
        Map<String, LinkedHashMap<String, Map<Grandeza, BigDecimal>>> blocos = new LinkedHashMap<>();
        for (LinhaRreo l : funcoes) {
            Grandeza g = Grandeza.de(l.coluna());
            if (g == null) continue;
            blocos.computeIfAbsent(l.codConta(), k -> new LinkedHashMap<>())
                    .computeIfAbsent(l.conta(), k -> new EnumMap<>(Grandeza.class))
                    .putIfAbsent(g, l.valor());
        }

        Map<Grandeza, BigDecimal> total = new EnumMap<>(Grandeza.class);
        LinkedHashMap<String, Map<Grandeza, BigDecimal>> subfuncoes = new LinkedHashMap<>();
        boolean encontrou = false;
        for (String bloco : List.of(BLOCO_EXCETO_INTRA, BLOCO_INTRA)) {
            LinkedHashMap<String, Map<Grandeza, BigDecimal>> contas = blocos.get(bloco);
            if (contas == null) continue;
            boolean dentroDaSaude = false;
            for (Map.Entry<String, Map<Grandeza, BigDecimal>> conta : contas.entrySet()) {
                String nome = normalizar(conta.getKey());
                if (nome.equals("SAUDE")) {
                    dentroDaSaude = true;
                    encontrou = true;
                    acumular(total, conta.getValue());
                    continue;
                }
                if (!dentroDaSaude) continue;
                if (FUNCOES.contains(nome) || nome.startsWith("DESPESAS") || nome.startsWith("TOTAL")) break;
                acumular(subfuncoes.computeIfAbsent(nomeDaSubfuncao(conta.getKey()),
                        k -> new EnumMap<>(Grandeza.class)), conta.getValue());
            }
        }
        if (!encontrou) {
            limitacoes.add("O anexo de despesa por função não traz a linha da função saúde neste exercício.");
            return null;
        }

        List<Grupo> detalhe = new ArrayList<>();
        BigDecimal somaSubfuncoes = BigDecimal.ZERO;
        for (Map.Entry<String, Map<Grandeza, BigDecimal>> s : subfuncoes.entrySet()) {
            BigDecimal emp = s.getValue().get(Grandeza.EMPENHADA);
            if (emp != null) somaSubfuncoes = somaSubfuncoes.add(emp);
            detalhe.add(new Grupo(s.getKey(), s.getKey(), s.getValue().get(Grandeza.DOTACAO_ATUALIZADA), emp,
                    s.getValue().get(Grandeza.LIQUIDADA), null,
                    percentual(emp, s.getValue().get(Grandeza.DOTACAO_ATUALIZADA))));
        }
        BigDecimal empenhadaSaude = total.get(Grandeza.EMPENHADA);
        // As subfunções só são exibidas se fecharem com a linha da função. A
        // atribuição depende da ordem das linhas; se a soma não bate, alguma
        // subfunção foi atribuída à função errada e é melhor não mostrar nenhuma.
        if (!detalhe.isEmpty() && empenhadaSaude != null
                && somaSubfuncoes.subtract(empenhadaSaude).abs().compareTo(p.tolerancia().multiply(BigDecimal.TEN)) > 0) {
            limitacoes.add("As subfunções da saúde não foram exibidas: a soma delas não fecha com o total da função "
                    + "no demonstrativo (" + brl(somaSubfuncoes) + " contra " + brl(empenhadaSaude) + ").");
            detalhe = List.of();
        }

        BigDecimal dotacao = total.get(Grandeza.DOTACAO_ATUALIZADA);
        return new Saude(total.get(Grandeza.DOTACAO_INICIAL), dotacao, empenhadaSaude, total.get(Grandeza.LIQUIDADA),
                total.get(Grandeza.RP_NAO_PROCESSADOS), subtrair(dotacao, empenhadaSaude),
                percentual(empenhadaSaude, dotacao), percentual(empenhadaSaude, empenhadaTotal), List.copyOf(detalhe));
    }

    private static String nomeDaSubfuncao(String conta) {
        // "FU10 - Administração Geral" é como o demonstrativo distingue a
        // administração geral da saúde da de outras funções.
        return conta.replaceFirst("^FU\\d+\\s*-\\s*", "").trim();
    }

    // ── Constatações ─────────────────────────────────────────────────────────

    private static void constatarInconsistencias(List<Constatacao> lista, Despesa d, Parametros p) {
        String ressalva = "Pode ser erro de preenchimento da declaração enviada ao Tesouro. Antes de qualquer "
                + "conclusão, os valores precisam ser conferidos no balanço publicado pelo próprio ente.";
        if (excede(d.empenhada(), d.dotacaoAtualizada(), p)) {
            BigDecimal dif = d.empenhada().subtract(d.dotacaoAtualizada());
            lista.add(new Constatacao("EMPENHO_ACIMA_DA_DOTACAO", Natureza.INCONSISTENCIA,
                    "Despesa empenhada acima da dotação",
                    "A despesa empenhada (" + brl(d.empenhada()) + ") supera a dotação atualizada ("
                            + brl(d.dotacaoAtualizada()) + ") em " + brl(dif) + ".",
                    dif, "Constituição, art. 167, II; Lei 4.320/1964, art. 59: o empenho não pode exceder o "
                    + "limite dos créditos concedidos.",
                    ressalva,
                    List.of("Conferir o balanço orçamentário publicado pelo ente.",
                            "Verificar se houve crédito adicional aberto e não registrado na declaração."),
                    List.of(FONTE_BALANCO + ": dotação atualizada e despesas empenhadas até o bimestre")));
        }
        if (excede(d.liquidada(), d.empenhada(), p)) {
            BigDecimal dif = d.liquidada().subtract(d.empenhada());
            lista.add(new Constatacao("LIQUIDACAO_ACIMA_DO_EMPENHO", Natureza.INCONSISTENCIA,
                    "Despesa liquidada acima da empenhada",
                    "A despesa liquidada (" + brl(d.liquidada()) + ") supera a empenhada (" + brl(d.empenhada())
                            + ") em " + brl(dif) + ".",
                    dif, "Lei 4.320/1964, art. 60: é vedada a realização de despesa sem prévio empenho.",
                    ressalva,
                    List.of("Conferir o balanço orçamentário publicado pelo ente.",
                            "Identificar as despesas liquidadas sem empenho correspondente."),
                    List.of(FONTE_BALANCO + ": despesas empenhadas e liquidadas até o bimestre")));
        }
        if (excede(d.paga(), d.liquidada(), p)) {
            BigDecimal dif = d.paga().subtract(d.liquidada());
            lista.add(new Constatacao("PAGAMENTO_ACIMA_DA_LIQUIDACAO", Natureza.INCONSISTENCIA,
                    "Despesa paga acima da liquidada",
                    "A despesa paga (" + brl(d.paga()) + ") supera a liquidada (" + brl(d.liquidada())
                            + ") em " + brl(dif) + ".",
                    dif, "Lei 4.320/1964, art. 62: o pagamento só é efetuado após a regular liquidação.",
                    ressalva,
                    List.of("Conferir o balanço orçamentário publicado pelo ente.",
                            "Identificar pagamentos feitos antes do atesto da entrega."),
                    List.of(FONTE_BALANCO + ": despesas liquidadas e pagas até o bimestre")));
        }
    }

    private static void constatarReceita(List<Constatacao> lista, Receita r, boolean encerrado, Parametros p) {
        if (!encerrado || r.percentualArrecadado() == null) return;
        BigDecimal dif = r.arrecadada().subtract(r.previsaoAtualizada());
        if (r.percentualArrecadado().compareTo(p.arrecadacaoMinima()) < 0) {
            lista.add(new Constatacao("FRUSTRACAO_DE_RECEITA", Natureza.PONTO_DE_ATENCAO,
                    "Arrecadação abaixo da previsão",
                    "Foram arrecadados " + pct(r.percentualArrecadado()) + " da receita prevista: "
                            + brl(dif.negate()) + " a menos do que o orçamento contava.",
                    dif.negate(), "LRF, art. 12 (previsão de receita) e art. 9º (limitação de empenho quando a "
                    + "receita não comporta as metas).",
                    "Não é dinheiro desviado: receita prevista e não arrecadada nunca entrou no caixa.",
                    List.of("Ver, na arrecadação por origem, quais receitas ficaram abaixo do previsto.",
                            "Verificar se houve limitação de empenho no exercício.",
                            "Comparar com a previsão dos exercícios anteriores: frustração repetida indica "
                                    + "orçamento superestimado."),
                    List.of(FONTE_BALANCO + ": previsão atualizada e receitas realizadas até o bimestre")));
        } else if (r.percentualArrecadado().compareTo(p.arrecadacaoMaxima()) > 0) {
            lista.add(new Constatacao("EXCESSO_DE_ARRECADACAO", Natureza.INFORMATIVA,
                    "Arrecadação acima da previsão",
                    "Foram arrecadados " + pct(r.percentualArrecadado()) + " da receita prevista: " + brl(dif)
                            + " a mais do que o orçamento contava.",
                    dif, "Lei 4.320/1964, art. 43, §1º, II: o excesso de arrecadação é fonte para créditos adicionais.",
                    "Não indica irregularidade. Mostra que a previsão foi conservadora e explica parte dos "
                            + "créditos adicionais abertos no ano.",
                    List.of("Conferir se os créditos adicionais abertos com essa fonte têm autorização legislativa."),
                    List.of(FONTE_BALANCO + ": previsão atualizada e receitas realizadas até o bimestre")));
        }
    }

    private static void constatarAlteracaoOrcamentaria(List<Constatacao> lista, Despesa d, Parametros p) {
        if (d.dotacaoInicial() == null || d.dotacaoAtualizada() == null || d.dotacaoInicial().signum() == 0) return;
        BigDecimal dif = d.dotacaoAtualizada().subtract(d.dotacaoInicial());
        BigDecimal variacao = dif.multiply(CEM).divide(d.dotacaoInicial(), 2, RoundingMode.HALF_UP);
        if (variacao.abs().compareTo(p.alteracaoMaxima()) <= 0) return;
        lista.add(new Constatacao("ORCAMENTO_MUITO_ALTERADO", Natureza.PONTO_DE_ATENCAO,
                "Orçamento muito alterado durante o exercício",
                "A dotação atualizada (" + brl(d.dotacaoAtualizada()) + ") é " + pct(variacao.abs())
                        + (dif.signum() > 0 ? " maior" : " menor") + " do que a aprovada na lei orçamentária ("
                        + brl(d.dotacaoInicial()) + ").",
                dif.abs(), "Constituição, art. 167, V; Lei 4.320/1964, arts. 40 a 43: crédito suplementar ou "
                + "especial exige autorização legislativa e indicação dos recursos.",
                "Alterar o orçamento durante o ano é legal e comum. O que se verifica é se cada crédito "
                        + "teve autorização e fonte de recursos.",
                List.of("Obter os decretos de abertura de créditos adicionais do exercício.",
                        "Conferir o limite de suplementação autorizado na lei orçamentária.",
                        "Verificar a fonte de cada crédito: superávit financeiro, excesso de arrecadação, "
                                + "anulação de dotação ou operação de crédito."),
                List.of(FONTE_BALANCO + ": dotação inicial e dotação atualizada")));
    }

    private static void constatarDotacaoNaoUtilizada(List<Constatacao> lista, Despesa d, Parametros p) {
        if (d.percentualEmpenhado() == null || d.percentualEmpenhado().compareTo(p.execucaoMinima()) >= 0) return;
        lista.add(new Constatacao("DOTACAO_NAO_UTILIZADA", Natureza.PONTO_DE_ATENCAO,
                "Parte relevante do orçamento não foi utilizada",
                "Foram empenhados " + pct(d.percentualEmpenhado()) + " da dotação atualizada. Ficaram sem uso "
                        + brl(d.saldoDotacao()) + " de autorização de gasto.",
                d.saldoDotacao(), "Lei 4.320/1964, art. 35 (regime da despesa) e princípio da anualidade: o "
                + "crédito não empenhado perde a validade em 31 de dezembro.",
                "Não é dinheiro desviado nem dinheiro parado em caixa. Dotação é autorização para gastar; a "
                        + "que não é usada simplesmente caduca. O que pode haver é planejamento superestimado, "
                        + "receita que não entrou ou serviço que deixou de ser prestado.",
                List.of("Verificar se a receita arrecadada comportava a dotação.",
                        "Ver, na despesa por grupo e por função, onde a execução foi menor.",
                        "Apurar se serviços previstos deixaram de ser entregues à população."),
                List.of(FONTE_BALANCO + ": dotação atualizada e despesas empenhadas até o bimestre")));
    }

    private static void constatarRestosAPagar(List<Constatacao> lista, RestosAPagar rp, Despesa d, Parametros p) {
        if (rp == null || rp.percentualDoEmpenhado() == null
                || rp.percentualDoEmpenhado().compareTo(p.restosAPagarMaximo()) <= 0) return;
        lista.add(new Constatacao("RESTOS_A_PAGAR_ELEVADOS", Natureza.PONTO_DE_ATENCAO,
                "Volume elevado de despesas empenhadas e não pagas",
                pct(rp.percentualDoEmpenhado()) + " do que foi empenhado no exercício ficou para pagar depois: "
                        + brl(rp.inscritosNoExercicio()) + " (" + brl(rp.inscritosProcessados())
                        + " com entrega já atestada e " + brl(rp.inscritosNaoProcessados()) + " ainda sem atesto).",
                rp.inscritosNoExercicio(), "Lei 4.320/1964, art. 36; LRF, art. 42 (vedação de assumir, nos dois "
                + "últimos quadrimestres do mandato, obrigação sem disponibilidade de caixa).",
                "Empenhar num ano e pagar no seguinte é permitido. O que se verifica é se havia caixa para "
                        + "honrar o compromisso e se a despesa de fato existiu.",
                List.of("Comparar com a disponibilidade de caixa do fim do exercício (RGF, Anexo 5).",
                        "Acompanhar, no exercício seguinte, quanto desses restos foi pago e quanto foi cancelado.",
                        "Se for último ano de mandato, examinar o cumprimento do art. 42 da LRF."),
                List.of(FONTE_BALANCO + ": despesas empenhadas, liquidadas e pagas; inscritas em restos a pagar "
                        + "não processados")));
    }

    private static void constatarDeficit(List<Constatacao> lista, Receita r, Despesa d, BigDecimal resultado,
                                         Parametros p) {
        if (resultado == null || resultado.negate().compareTo(p.tolerancia()) <= 0) return;
        String superavit = r.superavitAnteriorUsado() != null && r.superavitAnteriorUsado().signum() > 0
                ? " O demonstrativo registra " + brl(r.superavitAnteriorUsado())
                        + " de superávit financeiro de exercícios anteriores usado como fonte de créditos."
                : "";
        lista.add(new Constatacao("DEFICIT_DE_EXECUCAO", Natureza.PONTO_DE_ATENCAO,
                "Despesa empenhada maior que a receita arrecadada",
                "A despesa empenhada (" + brl(d.empenhada()) + ") superou a receita arrecadada ("
                        + brl(r.arrecadada()) + ") em " + brl(resultado.negate()) + "." + superavit,
                resultado.negate(), "LRF, art. 1º, §1º (equilíbrio das contas) e art. 9º; Lei 4.320/1964, "
                + "art. 43, §1º, I (superávit financeiro como fonte de crédito).",
                "Déficit de execução não é irregular por si: pode ter sido coberto por sobra de caixa de anos "
                        + "anteriores ou por operação de crédito autorizada.",
                List.of("Verificar o superávit financeiro apurado no balanço patrimonial do exercício anterior.",
                        "Conferir se o déficit se repete em exercícios seguidos."),
                List.of(FONTE_BALANCO + ": receitas realizadas e despesas empenhadas até o bimestre")));
    }

    private static void constatarSaude(List<Constatacao> lista, Saude s, Parametros p) {
        if (s == null || s.percentualEmpenhado() == null
                || s.percentualEmpenhado().compareTo(p.execucaoMinima()) >= 0) return;
        lista.add(new Constatacao("SAUDE_DOTACAO_NAO_UTILIZADA", Natureza.PONTO_DE_ATENCAO,
                "Parte relevante do orçamento da saúde não foi utilizada",
                "Na função saúde foram empenhados " + pct(s.percentualEmpenhado()) + " da dotação atualizada. "
                        + "Ficaram sem uso " + brl(s.saldoDotacao()) + ".",
                s.saldoDotacao(), "LC 141/2012 (aplicação mínima em saúde) e Lei 4.320/1964, art. 35.",
                "Não é dinheiro da saúde desviado. É autorização de gasto que não virou despesa; pode refletir "
                        + "repasse que não chegou, compra que não foi concluída ou serviço não prestado.",
                List.of("Verificar, no SIOPS, se o mínimo constitucional em saúde foi cumprido.",
                        "Comparar com as transferências do SUS recebidas no exercício.",
                        "Ver nas subfunções onde a execução foi menor."),
                List.of(FONTE_FUNCAO + ": linha da função Saúde")));
    }

    private static void constatarCancelamentoDeRestos(List<Constatacao> lista, RestosAPagar rp, Parametros p) {
        if (rp == null || rp.canceladosProcessados() == null || rp.canceladosProcessados().signum() <= 0) return;
        BigDecimal proporcao = percentual(rp.canceladosProcessados(), rp.estoqueInicial());
        if (proporcao == null || proporcao.compareTo(p.cancelamentoRelevante()) <= 0) return;
        lista.add(new Constatacao("CANCELAMENTO_DE_RESTOS_PROCESSADOS", Natureza.PONTO_DE_ATENCAO,
                "Cancelamento de despesas que já tinham entrega atestada",
                "Foram cancelados " + brl(rp.canceladosProcessados()) + " de restos a pagar processados — "
                        + "despesas de exercícios anteriores cuja entrega já havia sido reconhecida — o equivalente a "
                        + pct(proporcao) + " do estoque de restos a pagar do início do exercício.",
                rp.canceladosProcessados(), "Lei 4.320/1964, art. 63: a liquidação reconhece o direito do credor.",
                "O cancelamento pode decorrer de prescrição, duplicidade de registro ou erro. Sozinho não "
                        + "indica irregularidade.",
                List.of("Obter os atos de cancelamento e a justificativa de cada um.",
                        "Verificar se o credor foi pago por outra via ou se a dívida continua reconhecida no "
                                + "balanço patrimonial.",
                        "Conferir se as despesas canceladas tinham nota fiscal e atesto de recebimento."),
                List.of(FONTE_RESTOS + ": restos a pagar processados cancelados, linha de total")));
    }

    private static void constatarDivergenciaEntreAnexos(List<Constatacao> lista, List<LinhaRreo> funcoes,
                                                       BigDecimal empenhadaBalanco, Parametros p) {
        if (funcoes == null || funcoes.isEmpty() || empenhadaBalanco == null) return;
        BigDecimal empenhadaFuncao = null;
        for (LinhaRreo l : funcoes) {
            if (BLOCO_EXCETO_INTRA.equals(l.codConta()) && normalizar(l.conta()).startsWith("TOTAL")
                    && Grandeza.de(l.coluna()) == Grandeza.EMPENHADA) {
                empenhadaFuncao = l.valor();
                break;
            }
        }
        if (empenhadaFuncao == null) return;
        BigDecimal dif = empenhadaBalanco.subtract(empenhadaFuncao).abs();
        if (dif.compareTo(p.tolerancia()) <= 0) return;
        lista.add(new Constatacao("DIVERGENCIA_ENTRE_ANEXOS", Natureza.INCONSISTENCIA,
                "Total empenhado diferente entre os anexos",
                "O balanço orçamentário registra " + brl(empenhadaBalanco) + " de despesa empenhada; o anexo por "
                        + "função registra " + brl(empenhadaFuncao) + ". A diferença é de " + brl(dif) + ".",
                dif, "Os dois anexos descrevem a mesma despesa sob classificações diferentes e devem ter o mesmo total.",
                "É um problema de consistência da declaração, não uma evidência sobre o gasto.",
                List.of("Conferir os dois demonstrativos na publicação oficial do ente.",
                        "Verificar se há retificação do RREO entregue ao Tesouro."),
                List.of(FONTE_BALANCO + ": total das despesas", FONTE_FUNCAO + ": linha de total")));
    }

    // ── Utilidades ───────────────────────────────────────────────────────────

    /** Balanço indexado por código da conta. A primeira ocorrência de cada célula prevalece. */
    private static Map<String, Map<Grandeza, BigDecimal>> indexarPorConta(List<LinhaRreo> linhas) {
        Map<String, Map<Grandeza, BigDecimal>> indice = new HashMap<>();
        for (LinhaRreo l : linhas) {
            Grandeza g = Grandeza.de(l.coluna());
            if (g == null || l.codConta().isBlank()) continue;
            indice.computeIfAbsent(l.codConta(), k -> new EnumMap<>(Grandeza.class)).putIfAbsent(g, l.valor());
        }
        return indice;
    }

    private static String primeiraPresente(Map<String, Map<Grandeza, BigDecimal>> indice, String... contas) {
        for (String c : contas) {
            if (indice.containsKey(c)) return c;
        }
        return contas[0];
    }

    private static BigDecimal valor(Map<String, Map<Grandeza, BigDecimal>> indice, String conta, Grandeza g) {
        Map<Grandeza, BigDecimal> linha = indice.get(conta);
        return linha == null ? null : linha.get(g);
    }

    private static void acumular(Map<Grandeza, BigDecimal> destino, Map<Grandeza, BigDecimal> origem) {
        origem.forEach((g, v) -> destino.merge(g, v, BigDecimal::add));
    }

    /** Soma ignorando nulos; nulo se todos forem nulos. */
    static BigDecimal somar(BigDecimal... valores) {
        BigDecimal total = null;
        for (BigDecimal v : valores) {
            if (v != null) total = total == null ? v : total.add(v);
        }
        return total;
    }

    /** Diferença; nula se qualquer termo for nulo. */
    static BigDecimal subtrair(BigDecimal a, BigDecimal b) {
        return a == null || b == null ? null : a.subtract(b);
    }

    private static BigDecimal naoNegativo(BigDecimal v) {
        return v == null ? null : v.max(BigDecimal.ZERO);
    }

    private static BigDecimal primeiroNaoNulo(BigDecimal a, BigDecimal b) {
        return a != null ? a : b;
    }

    /** Percentual com duas casas; nulo se faltar termo ou a base for zero. */
    static BigDecimal percentual(BigDecimal parte, BigDecimal todo) {
        if (parte == null || todo == null || todo.signum() == 0) return null;
        return parte.multiply(CEM).divide(todo, 2, RoundingMode.HALF_UP);
    }

    private static boolean excede(BigDecimal maior, BigDecimal menor, Parametros p) {
        return maior != null && menor != null && maior.subtract(menor).compareTo(p.tolerancia()) > 0;
    }

    /** Texto sem acentos, em maiúsculas e sem os trechos entre parênteses. */
    static String normalizar(String texto) {
        if (texto == null) return "";
        String semAcento = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return semAcento.toUpperCase(Locale.ROOT)
                .replaceAll("\\([^)]*\\)", " ")
                .replaceAll("[^A-Z0-9% ]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    /** Valor em reais no formato brasileiro, com espaço comum depois do símbolo. */
    static String brl(BigDecimal valor) {
        if (valor == null) return "valor não informado";
        DecimalFormat formato = new DecimalFormat("#,##0.00", new DecimalFormatSymbols(new Locale("pt", "BR")));
        formato.setRoundingMode(RoundingMode.HALF_UP);
        return "R$ " + formato.format(valor);
    }

    private static String pct(BigDecimal valor) {
        DecimalFormat formato = new DecimalFormat("#,##0.0", new DecimalFormatSymbols(new Locale("pt", "BR")));
        formato.setRoundingMode(RoundingMode.HALF_UP);
        return formato.format(valor) + "%";
    }

    /** Mapa que preserva a ordem dos pares informados. */
    @SuppressWarnings("unchecked")
    private static <V> Map<String, V> ordenado(Object... pares) {
        Map<String, V> mapa = new LinkedHashMap<>();
        for (int i = 0; i < pares.length; i += 2) {
            mapa.put((String) pares[i], (V) pares[i + 1]);
        }
        return mapa;
    }
}
