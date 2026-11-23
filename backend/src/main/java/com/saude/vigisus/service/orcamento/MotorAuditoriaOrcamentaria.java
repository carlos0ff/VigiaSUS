package com.saude.vigisus.service.orcamento;

import com.saude.vigisus.client.siconfi.LinhaRreo;
import com.saude.vigisus.service.orcamento.AuditoriaOrcamentaria;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class MotorAuditoriaOrcamentaria {
    private static final BigDecimal CEM = BigDecimal.valueOf(100L);
    private static final String FONTE_BALANCO = "RREO, Anexo 01 (Balan\u00e7o Or\u00e7ament\u00e1rio)";
    private static final String FONTE_FUNCAO = "RREO, Anexo 02 (Despesas por Fun\u00e7\u00e3o e Subfun\u00e7\u00e3o)";
    private static final String FONTE_RESTOS = "RREO, Anexo 07 (Restos a Pagar por Poder e \u00d3rg\u00e3o)";
    private static final String BLOCO_EXCETO_INTRA = "RREO2TotalDespesas";
    private static final String BLOCO_INTRA = "RREO2TotalDespesasIntra";
    private static final Set<String> FUNCOES = Set.of("LEGISLATIVA", "JUDICIARIA", "ESSENCIAL A JUSTICA", "ADMINISTRACAO", "DEFESA NACIONAL", "SEGURANCA PUBLICA", "RELACOES EXTERIORES", "ASSISTENCIA SOCIAL", "PREVIDENCIA SOCIAL", "SAUDE", "TRABALHO", "EDUCACAO", "CULTURA", "DIREITOS DA CIDADANIA", "URBANISMO", "HABITACAO", "SANEAMENTO", "GESTAO AMBIENTAL", "CIENCIA E TECNOLOGIA", "AGRICULTURA", "ORGANIZACAO AGRARIA", "INDUSTRIA", "COMERCIO E SERVICOS", "COMUNICACOES", "ENERGIA", "TRANSPORTE", "DESPORTO E LAZER", "ENCARGOS ESPECIAIS", "RESERVA DE CONTINGENCIA", "RESERVA DO RPPS");
    private static final Map<String, String> GRUPOS_DESPESA = MotorAuditoriaOrcamentaria.ordenado("PessoalEEncargosSociais", "Pessoal e encargos sociais", "JurosEEncargosDaDivida", "Juros e encargos da d\u00edvida", "OutrasDespesasCorrentes", "Outras despesas correntes", "Investimentos", "Investimentos", "InversoesFinanceiras", "Invers\u00f5es financeiras", "AmortizacaoDaDivida", "Amortiza\u00e7\u00e3o da d\u00edvida");
    private static final Map<String, String> ORIGENS_RECEITA = MotorAuditoriaOrcamentaria.ordenado("ReceitaTributaria", "Impostos, taxas e contribui\u00e7\u00f5es de melhoria", "ReceitaDeContribuicoes", "Contribui\u00e7\u00f5es", "ReceitaPatrimonial", "Receita patrimonial", "ReceitaAgropecuaria", "Receita agropecu\u00e1ria", "ReceitaIndustrial", "Receita industrial", "ReceitaDeServicos", "Receita de servi\u00e7os", "TransferenciasCorrentes", "Transfer\u00eancias correntes", "OutrasReceitasCorrentes", "Outras receitas correntes", "ReceitasDeOperacoesDeCredito", "Opera\u00e7\u00f5es de cr\u00e9dito", "AlienacaoDeBens", "Aliena\u00e7\u00e3o de bens", "AmortizacoesDeEmprestimos", "Amortiza\u00e7\u00e3o de empr\u00e9stimos", "TransferenciasDeCapital", "Transfer\u00eancias de capital", "OutrasReceitasDeCapital", "Outras receitas de capital", "ReceitasIntraOrcamentariasTotal", "Receitas intraor\u00e7ament\u00e1rias");

    private MotorAuditoriaOrcamentaria() {
    }

    public static AuditoriaOrcamentaria auditar(int exercicio, int periodo, List<LinhaRreo> balanco, List<LinhaRreo> funcoes, List<LinhaRreo> restos) {
        return MotorAuditoriaOrcamentaria.auditar(exercicio, periodo, balanco, funcoes, restos, Parametros.padrao());
    }

    public static AuditoriaOrcamentaria auditar(int exercicio, int periodo, List<LinhaRreo> balanco, List<LinhaRreo> funcoes, List<LinhaRreo> restos, Parametros p) {
        if (balanco == null || balanco.isEmpty()) {
            throw new IllegalArgumentException("Sem o balan\u00e7o or\u00e7ament\u00e1rio n\u00e3o h\u00e1 o que auditar.");
        }
        boolean encerrado = periodo == 6;
        ArrayList<String> limitacoes = new ArrayList<String>();
        ArrayList<AuditoriaOrcamentaria.Constatacao> constatacoes = new ArrayList<AuditoriaOrcamentaria.Constatacao>();
        Map<String, Map<Grandeza, BigDecimal>> b = MotorAuditoriaOrcamentaria.indexarPorConta(balanco);
        String contaReceita = MotorAuditoriaOrcamentaria.primeiraPresente(b, "TotalReceitas", "SubtotalDasReceitas", "ReceitasExcetoIntraOrcamentarias");
        String contaDespesa = MotorAuditoriaOrcamentaria.primeiraPresente(b, "TotalDespesas", "SubtotalDasDespesas", "DespesasExcetoIntraOrcamentarias");
        BigDecimal previsaoInicial = MotorAuditoriaOrcamentaria.valor(b, contaReceita, Grandeza.PREVISAO_INICIAL);
        BigDecimal previsaoAtualizada = MotorAuditoriaOrcamentaria.valor(b, contaReceita, Grandeza.PREVISAO_ATUALIZADA);
        BigDecimal arrecadada = MotorAuditoriaOrcamentaria.valor(b, contaReceita, Grandeza.RECEITA_REALIZADA);
        BigDecimal transfUniao = MotorAuditoriaOrcamentaria.somar(MotorAuditoriaOrcamentaria.valor(b, "TransferenciasCorrentesDaUniaoEDeSuasEntidades", Grandeza.RECEITA_REALIZADA), MotorAuditoriaOrcamentaria.valor(b, "TransferenciasDeCapitalDaUniaoEDeSuasEntidades", Grandeza.RECEITA_REALIZADA));
        BigDecimal transfEstados = MotorAuditoriaOrcamentaria.somar(MotorAuditoriaOrcamentaria.valor(b, "TransferenciasCorrentesDosEstadosEDoDistritoFederalEDeSuasEntidades", Grandeza.RECEITA_REALIZADA), MotorAuditoriaOrcamentaria.valor(b, "TransferenciasDeCapitalDosEstadosEDoDistritoFederalEDeSuasEntidades", Grandeza.RECEITA_REALIZADA));
        BigDecimal transferencias = MotorAuditoriaOrcamentaria.somar(MotorAuditoriaOrcamentaria.valor(b, "TransferenciasCorrentes", Grandeza.RECEITA_REALIZADA), MotorAuditoriaOrcamentaria.valor(b, "TransferenciasDeCapital", Grandeza.RECEITA_REALIZADA));
        BigDecimal superavitAnterior = MotorAuditoriaOrcamentaria.primeiroNaoNulo(MotorAuditoriaOrcamentaria.valor(b, "SuperavitFinanceiro", Grandeza.RECEITA_REALIZADA), MotorAuditoriaOrcamentaria.valor(b, "SuperavitFinanceiro", Grandeza.PREVISAO_ATUALIZADA));
        AuditoriaOrcamentaria.Receita receita = new AuditoriaOrcamentaria.Receita(previsaoInicial, previsaoAtualizada, arrecadada, transferencias, transfUniao, transfEstados, superavitAnterior, MotorAuditoriaOrcamentaria.percentual(arrecadada, previsaoAtualizada));
        BigDecimal dotacaoInicial = MotorAuditoriaOrcamentaria.valor(b, contaDespesa, Grandeza.DOTACAO_INICIAL);
        BigDecimal dotacaoAtualizada = MotorAuditoriaOrcamentaria.valor(b, contaDespesa, Grandeza.DOTACAO_ATUALIZADA);
        BigDecimal empenhada = MotorAuditoriaOrcamentaria.valor(b, contaDespesa, Grandeza.EMPENHADA);
        BigDecimal liquidada = MotorAuditoriaOrcamentaria.valor(b, contaDespesa, Grandeza.LIQUIDADA);
        BigDecimal paga = MotorAuditoriaOrcamentaria.valor(b, contaDespesa, Grandeza.PAGA);
        AuditoriaOrcamentaria.Despesa despesa = new AuditoriaOrcamentaria.Despesa(dotacaoInicial, dotacaoAtualizada, empenhada, liquidada, paga, MotorAuditoriaOrcamentaria.subtrair(dotacaoAtualizada, empenhada), MotorAuditoriaOrcamentaria.percentual(empenhada, dotacaoAtualizada), MotorAuditoriaOrcamentaria.percentual(liquidada, empenhada), MotorAuditoriaOrcamentaria.percentual(paga, liquidada), MotorAuditoriaOrcamentaria.percentual(paga, dotacaoAtualizada));
        for (Map.Entry e : MotorAuditoriaOrcamentaria.ordenado("previs\u00e3o atualizada da receita", previsaoAtualizada, "receita arrecadada", arrecadada, "dota\u00e7\u00e3o atualizada", dotacaoAtualizada, "despesa empenhada", empenhada, "despesa liquidada", liquidada, "despesa paga", paga).entrySet()) {
            if (e.getValue() != null) continue;
            limitacoes.add("O balan\u00e7o or\u00e7ament\u00e1rio deste exerc\u00edcio n\u00e3o traz a coluna de " + e.getKey() + "; os indicadores que dependem dela ficaram sem valor.");
        }
        AuditoriaOrcamentaria.RestosAPagar restosAPagar = MotorAuditoriaOrcamentaria.restosAPagar(encerrado, b, contaDespesa, empenhada, liquidada, paga, restos);
        if (restos == null || restos.isEmpty()) {
            limitacoes.add("Anexo 07 do RREO indispon\u00edvel: sem o estoque, os pagamentos e os cancelamentos de restos a pagar de exerc\u00edcios anteriores.");
        }
        BigDecimal resultado = MotorAuditoriaOrcamentaria.subtrair(arrecadada, empenhada);
        List<AuditoriaOrcamentaria.Comparacao> comparacoes = MotorAuditoriaOrcamentaria.comparacoes(receita, despesa, encerrado);
        List<AuditoriaOrcamentaria.Grupo> gruposDespesa = MotorAuditoriaOrcamentaria.gruposDespesa(b);
        List<AuditoriaOrcamentaria.Grupo> origensReceita = MotorAuditoriaOrcamentaria.origensReceita(b);
        AuditoriaOrcamentaria.Saude saude = MotorAuditoriaOrcamentaria.saude(funcoes, empenhada, p, limitacoes);
        if (funcoes == null || funcoes.isEmpty()) {
            limitacoes.add("Anexo 02 do RREO indispon\u00edvel: sem o detalhamento da despesa por fun\u00e7\u00e3o, inclusive a sa\u00fade.");
        }
        if (!encerrado) {
            constatacoes.add(new AuditoriaOrcamentaria.Constatacao("EXERCICIO_EM_ANDAMENTO", AuditoriaOrcamentaria.Natureza.INFORMATIVA, "Exerc\u00edcio em andamento", "Os valores s\u00e3o acumulados at\u00e9 o " + periodo + "\u00ba bimestre de " + exercicio + ". Saldos e percentuais ainda v\u00e3o mudar at\u00e9 o encerramento do exerc\u00edcio.", null, "LRF (LC 101/2000), art. 52: o RREO \u00e9 publicado a cada bimestre.", "Execu\u00e7\u00e3o baixa no meio do ano n\u00e3o indica problema: a despesa n\u00e3o se distribui igualmente pelos meses.", List.of("Repetir a an\u00e1lise com o relat\u00f3rio do 6\u00ba bimestre."), List.of(FONTE_BALANCO)));
        }
        MotorAuditoriaOrcamentaria.constatarInconsistencias(constatacoes, despesa, p);
        MotorAuditoriaOrcamentaria.constatarReceita(constatacoes, receita, encerrado, p);
        MotorAuditoriaOrcamentaria.constatarAlteracaoOrcamentaria(constatacoes, despesa, p);
        if (encerrado) {
            MotorAuditoriaOrcamentaria.constatarDotacaoNaoUtilizada(constatacoes, despesa, p);
            MotorAuditoriaOrcamentaria.constatarRestosAPagar(constatacoes, restosAPagar, despesa, p);
            MotorAuditoriaOrcamentaria.constatarDeficit(constatacoes, receita, despesa, resultado, p);
            MotorAuditoriaOrcamentaria.constatarSaude(constatacoes, saude, p);
        }
        MotorAuditoriaOrcamentaria.constatarCancelamentoDeRestos(constatacoes, restosAPagar, p);
        MotorAuditoriaOrcamentaria.constatarDivergenciaEntreAnexos(constatacoes, funcoes, empenhada, p);
        constatacoes.sort(Comparator.comparing(AuditoriaOrcamentaria.Constatacao::natureza));
        limitacoes.add("Os valores s\u00e3o os declarados pelo pr\u00f3prio ente ao Tesouro Nacional no RREO (LRF, art. 52). N\u00e3o foram auditados nem conferidos com extratos banc\u00e1rios.");
        limitacoes.add("O RREO \u00e9 agregado: n\u00e3o identifica fornecedores, contratos nem benefici\u00e1rios. Seguir o dinheiro exige cruzar com contratos, notas fiscais e ordens de pagamento.");
        limitacoes.add("O m\u00ednimo constitucional da sa\u00fade (LC 141/2012) n\u00e3o \u00e9 calculado aqui: depende do demonstrativo pr\u00f3prio da sa\u00fade, declarado no SIOPS, e n\u00e3o dos anexos usados nesta an\u00e1lise.");
        limitacoes.add("Valores nominais, sem corre\u00e7\u00e3o pela infla\u00e7\u00e3o.");
        if (!encerrado) {
            limitacoes.add("Exerc\u00edcio em andamento: as verifica\u00e7\u00f5es de fim de exerc\u00edcio (dota\u00e7\u00e3o n\u00e3o utilizada, restos a pagar inscritos, resultado or\u00e7ament\u00e1rio) n\u00e3o foram aplicadas.");
        }
        return new AuditoriaOrcamentaria(exercicio, periodo, encerrado, receita, despesa, restosAPagar, resultado, comparacoes, gruposDespesa, origensReceita, saude, List.copyOf(constatacoes), List.copyOf(limitacoes));
    }

    private static AuditoriaOrcamentaria.RestosAPagar restosAPagar(boolean encerrado, Map<String, Map<Grandeza, BigDecimal>> b, String contaDespesa, BigDecimal empenhada, BigDecimal liquidada, BigDecimal paga, List<LinhaRreo> restos) {
        BigDecimal processados = encerrado ? MotorAuditoriaOrcamentaria.naoNegativo(MotorAuditoriaOrcamentaria.subtrair(liquidada, paga)) : null;
        BigDecimal naoProcessados = null;
        if (encerrado) {
            naoProcessados = MotorAuditoriaOrcamentaria.primeiroNaoNulo(MotorAuditoriaOrcamentaria.valor(b, contaDespesa, Grandeza.RP_NAO_PROCESSADOS), MotorAuditoriaOrcamentaria.naoNegativo(MotorAuditoriaOrcamentaria.subtrair(empenhada, liquidada)));
        }
        BigDecimal inscritos = encerrado ? MotorAuditoriaOrcamentaria.somar(processados, naoProcessados) : null;
        BigDecimal estoque = null;
        BigDecimal pagos = null;
        BigDecimal cancelados = null;
        BigDecimal canceladosProcessados = null;
        BigDecimal saldo = null;
        if (restos != null && !restos.isEmpty()) {
            Map<String, BigDecimal> t = MotorAuditoriaOrcamentaria.totaisDeRestos(restos);
            estoque = MotorAuditoriaOrcamentaria.somar(t.get("RestosAPagarProcessadosENaoProcessadosLiquidadosInscritosEmExerciciosAnteriores"), t.get("RestosAPagarProcessadosENaoProcessadosLiquidadosInscritosEmExercicioAnterior"), t.get("RestosAPagarNaoProcessadosInscritosEmExerciciosAnteriores"), t.get("RestosAPagarNaoProcessadosInscritosEmExercicioAnterior"));
            pagos = MotorAuditoriaOrcamentaria.somar(t.get("RestosAPagarProcessadosENaoProcessadosLiquidadosPagos"), t.get("RestosAPagarNaoProcessadosPagos"));
            canceladosProcessados = t.get("RestosAPagarProcessadosENaoProcessadosLiquidadosCancelados");
            cancelados = MotorAuditoriaOrcamentaria.somar(canceladosProcessados, t.get("RestosAPagarNaoProcessadosCancelados"));
            saldo = MotorAuditoriaOrcamentaria.primeiroNaoNulo(t.get("SaldoTotal"), MotorAuditoriaOrcamentaria.somar(t.get("RestosAPagarProcessadosENaoProcessadosLiquidadosAPagar"), t.get("RestosAPagarNaoProcessadosAPagar")));
        }
        if (inscritos == null && estoque == null && pagos == null && cancelados == null && saldo == null) {
            return null;
        }
        return new AuditoriaOrcamentaria.RestosAPagar(processados, naoProcessados, inscritos, MotorAuditoriaOrcamentaria.percentual(inscritos, empenhada), estoque, pagos, cancelados, canceladosProcessados, saldo);
    }

    private static Map<String, BigDecimal> totaisDeRestos(List<LinhaRreo> restos) {
        HashMap<String, BigDecimal> totais = new HashMap<String, BigDecimal>();
        for (LinhaRreo l : restos) {
            if (!MotorAuditoriaOrcamentaria.normalizar(l.conta()).startsWith("TOTAL")) continue;
            totais.merge(l.codConta(), l.valor(), BigDecimal::add);
        }
        return totais;
    }

    private static List<AuditoriaOrcamentaria.Comparacao> comparacoes(AuditoriaOrcamentaria.Receita r, AuditoriaOrcamentaria.Despesa d, boolean encerrado) {
        Object leitura;
        BigDecimal dif;
        String ate;
        ArrayList<AuditoriaOrcamentaria.Comparacao> lista = new ArrayList<AuditoriaOrcamentaria.Comparacao>();
        String string = ate = encerrado ? "" : " at\u00e9 o bimestre";
        if (r.previsaoAtualizada() != null && r.arrecadada() != null) {
            dif = r.arrecadada().subtract(r.previsaoAtualizada());
            leitura = dif.signum() >= 0 ? "Entrou " + MotorAuditoriaOrcamentaria.brl(dif) + " a mais do que o previsto" + ate + "." : "Entrou " + MotorAuditoriaOrcamentaria.brl(dif.negate()) + " a menos do que o previsto" + ate + ". Receita prevista e n\u00e3o arrecadada \u00e9 dinheiro que n\u00e3o chegou a existir.";
            lista.add(new AuditoriaOrcamentaria.Comparacao("RECEITA", "Receita", "Previs\u00e3o atualizada", r.previsaoAtualizada(), "Arrecadada", r.arrecadada(), dif, r.percentualArrecadado(), (String)leitura));
        }
        if (d.dotacaoInicial() != null && d.dotacaoAtualizada() != null) {
            dif = d.dotacaoAtualizada().subtract(d.dotacaoInicial());
            leitura = dif.signum() == 0 ? "O or\u00e7amento aprovado n\u00e3o foi alterado." : "O or\u00e7amento foi " + (dif.signum() > 0 ? "ampliado" : "reduzido") + " em " + MotorAuditoriaOrcamentaria.brl(dif.abs()) + " por cr\u00e9ditos adicionais e anula\u00e7\u00f5es. Alterar o or\u00e7amento durante o ano \u00e9 previsto em lei.";
            lista.add(new AuditoriaOrcamentaria.Comparacao("ORCAMENTO", "Or\u00e7amento", "Dota\u00e7\u00e3o inicial (LOA)", d.dotacaoInicial(), "Dota\u00e7\u00e3o atualizada", d.dotacaoAtualizada(), dif, MotorAuditoriaOrcamentaria.percentual(d.dotacaoAtualizada(), d.dotacaoInicial()), (String)leitura));
        }
        if (d.dotacaoAtualizada() != null && d.empenhada() != null) {
            dif = d.empenhada().subtract(d.dotacaoAtualizada());
            leitura = dif.signum() <= 0 ? MotorAuditoriaOrcamentaria.brl(dif.negate()) + " de dota\u00e7\u00e3o n\u00e3o foram empenhados" + ate + ". Isso \u00e9 autoriza\u00e7\u00e3o de gasto n\u00e3o utilizada: n\u00e3o \u00e9 dinheiro em caixa nem dinheiro desviado." : "O empenhado supera a dota\u00e7\u00e3o em " + MotorAuditoriaOrcamentaria.brl(dif) + ", o que os valores declarados n\u00e3o deveriam permitir.";
            lista.add(new AuditoriaOrcamentaria.Comparacao("EMPENHO", "Empenho", "Dota\u00e7\u00e3o atualizada", d.dotacaoAtualizada(), "Empenhada", d.empenhada(), dif, d.percentualEmpenhado(), (String)leitura));
        }
        if (d.empenhada() != null && d.liquidada() != null) {
            dif = d.liquidada().subtract(d.empenhada());
            leitura = dif.signum() <= 0 ? MotorAuditoriaOrcamentaria.brl(dif.negate()) + " empenhados ainda sem entrega atestada" + ate + (encerrado ? ": s\u00e3o inscritos em restos a pagar n\u00e3o processados." : ".") : "O liquidado supera o empenhado em " + MotorAuditoriaOrcamentaria.brl(dif) + ", o que os valores declarados n\u00e3o deveriam permitir.";
            lista.add(new AuditoriaOrcamentaria.Comparacao("LIQUIDACAO", "Liquida\u00e7\u00e3o", "Empenhada", d.empenhada(), "Liquidada", d.liquidada(), dif, d.percentualLiquidado(), (String)leitura));
        }
        if (d.liquidada() != null && d.paga() != null) {
            dif = d.paga().subtract(d.liquidada());
            leitura = dif.signum() <= 0 ? MotorAuditoriaOrcamentaria.brl(dif.negate()) + " com entrega atestada e ainda n\u00e3o pagos" + ate + (encerrado ? ": s\u00e3o inscritos em restos a pagar processados." : ".") : "O pago supera o liquidado em " + MotorAuditoriaOrcamentaria.brl(dif) + ", o que os valores declarados n\u00e3o deveriam permitir.";
            lista.add(new AuditoriaOrcamentaria.Comparacao("PAGAMENTO", "Pagamento", "Liquidada", d.liquidada(), "Paga", d.paga(), dif, d.percentualPago(), (String)leitura));
        }
        return List.copyOf(lista);
    }

    private static List<AuditoriaOrcamentaria.Grupo> gruposDespesa(Map<String, Map<Grandeza, BigDecimal>> b) {
        ArrayList<AuditoriaOrcamentaria.Grupo> grupos = new ArrayList<AuditoriaOrcamentaria.Grupo>();
        for (Map.Entry<String, String> g : GRUPOS_DESPESA.entrySet()) {
            String intra = g.getKey() + "Intra";
            BigDecimal dotacao = MotorAuditoriaOrcamentaria.somar(MotorAuditoriaOrcamentaria.valor(b, g.getKey(), Grandeza.DOTACAO_ATUALIZADA), MotorAuditoriaOrcamentaria.valor(b, intra, Grandeza.DOTACAO_ATUALIZADA));
            BigDecimal empenhada = MotorAuditoriaOrcamentaria.somar(MotorAuditoriaOrcamentaria.valor(b, g.getKey(), Grandeza.EMPENHADA), MotorAuditoriaOrcamentaria.valor(b, intra, Grandeza.EMPENHADA));
            BigDecimal liquidada = MotorAuditoriaOrcamentaria.somar(MotorAuditoriaOrcamentaria.valor(b, g.getKey(), Grandeza.LIQUIDADA), MotorAuditoriaOrcamentaria.valor(b, intra, Grandeza.LIQUIDADA));
            BigDecimal paga = MotorAuditoriaOrcamentaria.somar(MotorAuditoriaOrcamentaria.valor(b, g.getKey(), Grandeza.PAGA), MotorAuditoriaOrcamentaria.valor(b, intra, Grandeza.PAGA));
            if (dotacao == null && empenhada == null) continue;
            grupos.add(new AuditoriaOrcamentaria.Grupo(g.getKey(), g.getValue(), dotacao, empenhada, liquidada, paga, MotorAuditoriaOrcamentaria.percentual(empenhada, dotacao)));
        }
        return List.copyOf(grupos);
    }

    private static List<AuditoriaOrcamentaria.Grupo> origensReceita(Map<String, Map<Grandeza, BigDecimal>> b) {
        ArrayList<AuditoriaOrcamentaria.Grupo> origens = new ArrayList<AuditoriaOrcamentaria.Grupo>();
        for (Map.Entry<String, String> o : ORIGENS_RECEITA.entrySet()) {
            String conta = o.getKey();
            if (conta.equals("ReceitasIntraOrcamentariasTotal") && !b.containsKey(conta)) {
                conta = "ReceitasIntraOrcamentarias";
            }
            BigDecimal previsao = MotorAuditoriaOrcamentaria.valor(b, conta, Grandeza.PREVISAO_ATUALIZADA);
            BigDecimal arrecadada = MotorAuditoriaOrcamentaria.valor(b, conta, Grandeza.RECEITA_REALIZADA);
            if (previsao == null && arrecadada == null) continue;
            origens.add(new AuditoriaOrcamentaria.Grupo(conta, o.getValue(), previsao, arrecadada, null, null, MotorAuditoriaOrcamentaria.percentual(arrecadada, previsao)));
        }
        return List.copyOf(origens);
    }

    private static AuditoriaOrcamentaria.Saude saude(List<LinhaRreo> funcoes, BigDecimal empenhadaTotal, Parametros p, List<String> limitacoes) {
        if (funcoes == null || funcoes.isEmpty()) {
            return null;
        }
        LinkedHashMap<String, LinkedHashMap<String, EnumMap<Grandeza, BigDecimal>>> blocos = new LinkedHashMap<>();
        for (LinhaRreo l : funcoes) {
            Grandeza g = Grandeza.de(l.coluna());
            if (g == null) continue;
            blocos.computeIfAbsent(l.codConta(), k -> new LinkedHashMap<>()).computeIfAbsent(l.conta(), k -> new EnumMap<>(Grandeza.class)).putIfAbsent(g, l.valor());
        }
        EnumMap<Grandeza, BigDecimal> total = new EnumMap<Grandeza, BigDecimal>(Grandeza.class);
        LinkedHashMap<String, Map<Grandeza, BigDecimal>> subfuncoes = new LinkedHashMap<>();
        boolean encontrou = false;
        block1: for (String bloco : List.of(BLOCO_EXCETO_INTRA, BLOCO_INTRA)) {
            LinkedHashMap<String, EnumMap<Grandeza, BigDecimal>> contas = blocos.get(bloco);
            if (contas == null) continue;
            boolean bl = false;
            for (Map.Entry<String, EnumMap<Grandeza, BigDecimal>> conta : contas.entrySet()) {
                String nome = MotorAuditoriaOrcamentaria.normalizar(conta.getKey());
                if (nome.equals("SAUDE")) {
                    bl = true;
                    encontrou = true;
                    MotorAuditoriaOrcamentaria.acumular(total, conta.getValue());
                    continue;
                }
                if (!bl) continue;
                if (FUNCOES.contains(nome) || nome.startsWith("DESPESAS") || nome.startsWith("TOTAL")) continue block1;
                MotorAuditoriaOrcamentaria.acumular(subfuncoes.computeIfAbsent(MotorAuditoriaOrcamentaria.nomeDaSubfuncao(conta.getKey()), k -> new EnumMap<>(Grandeza.class)), conta.getValue());
            }
        }
        if (!encontrou) {
            limitacoes.add("O anexo de despesa por fun\u00e7\u00e3o n\u00e3o traz a linha da fun\u00e7\u00e3o sa\u00fade neste exerc\u00edcio.");
            return null;
        }
        List<AuditoriaOrcamentaria.Grupo> detalhe = new ArrayList<AuditoriaOrcamentaria.Grupo>();
        BigDecimal somaSubfuncoes = BigDecimal.ZERO;
        for (Map.Entry<String, Map<Grandeza, BigDecimal>> entry : subfuncoes.entrySet()) {
            BigDecimal emp = (BigDecimal)((Map)entry.getValue()).get((Object)Grandeza.EMPENHADA);
            if (emp != null) {
                somaSubfuncoes = somaSubfuncoes.add(emp);
            }
            detalhe.add(new AuditoriaOrcamentaria.Grupo((String)entry.getKey(), (String)entry.getKey(), (BigDecimal)((Map)entry.getValue()).get((Object)Grandeza.DOTACAO_ATUALIZADA), emp, (BigDecimal)((Map)entry.getValue()).get((Object)Grandeza.LIQUIDADA), null, MotorAuditoriaOrcamentaria.percentual(emp, (BigDecimal)((Map)entry.getValue()).get((Object)Grandeza.DOTACAO_ATUALIZADA))));
        }
        BigDecimal empenhadaSaude = (BigDecimal)total.get((Object)Grandeza.EMPENHADA);
        if (!detalhe.isEmpty() && empenhadaSaude != null && somaSubfuncoes.subtract(empenhadaSaude).abs().compareTo(p.tolerancia().multiply(BigDecimal.TEN)) > 0) {
            limitacoes.add("As subfun\u00e7\u00f5es da sa\u00fade n\u00e3o foram exibidas: a soma delas n\u00e3o fecha com o total da fun\u00e7\u00e3o no demonstrativo (" + MotorAuditoriaOrcamentaria.brl(somaSubfuncoes) + " contra " + MotorAuditoriaOrcamentaria.brl(empenhadaSaude) + ").");
            detalhe = List.of();
        }
        BigDecimal bigDecimal = (BigDecimal)total.get((Object)Grandeza.DOTACAO_ATUALIZADA);
        return new AuditoriaOrcamentaria.Saude((BigDecimal)total.get((Object)Grandeza.DOTACAO_INICIAL), bigDecimal, empenhadaSaude, (BigDecimal)total.get((Object)Grandeza.LIQUIDADA), (BigDecimal)total.get((Object)Grandeza.RP_NAO_PROCESSADOS), MotorAuditoriaOrcamentaria.subtrair(bigDecimal, empenhadaSaude), MotorAuditoriaOrcamentaria.percentual(empenhadaSaude, bigDecimal), MotorAuditoriaOrcamentaria.percentual(empenhadaSaude, empenhadaTotal), List.copyOf(detalhe));
    }

    private static String nomeDaSubfuncao(String conta) {
        return conta.replaceFirst("^FU\\d+\\s*-\\s*", "").trim();
    }

    private static void constatarInconsistencias(List<AuditoriaOrcamentaria.Constatacao> lista, AuditoriaOrcamentaria.Despesa d, Parametros p) {
        BigDecimal dif;
        String ressalva = "Pode ser erro de preenchimento da declara\u00e7\u00e3o enviada ao Tesouro. Antes de qualquer conclus\u00e3o, os valores precisam ser conferidos no balan\u00e7o publicado pelo pr\u00f3prio ente.";
        if (MotorAuditoriaOrcamentaria.excede(d.empenhada(), d.dotacaoAtualizada(), p)) {
            dif = d.empenhada().subtract(d.dotacaoAtualizada());
            lista.add(new AuditoriaOrcamentaria.Constatacao("EMPENHO_ACIMA_DA_DOTACAO", AuditoriaOrcamentaria.Natureza.INCONSISTENCIA, "Despesa empenhada acima da dota\u00e7\u00e3o", "A despesa empenhada (" + MotorAuditoriaOrcamentaria.brl(d.empenhada()) + ") supera a dota\u00e7\u00e3o atualizada (" + MotorAuditoriaOrcamentaria.brl(d.dotacaoAtualizada()) + ") em " + MotorAuditoriaOrcamentaria.brl(dif) + ".", dif, "Constitui\u00e7\u00e3o, art. 167, II; Lei 4.320/1964, art. 59: o empenho n\u00e3o pode exceder o limite dos cr\u00e9ditos concedidos.", ressalva, List.of("Conferir o balan\u00e7o or\u00e7ament\u00e1rio publicado pelo ente.", "Verificar se houve cr\u00e9dito adicional aberto e n\u00e3o registrado na declara\u00e7\u00e3o."), List.of("RREO, Anexo 01 (Balan\u00e7o Or\u00e7ament\u00e1rio): dota\u00e7\u00e3o atualizada e despesas empenhadas at\u00e9 o bimestre")));
        }
        if (MotorAuditoriaOrcamentaria.excede(d.liquidada(), d.empenhada(), p)) {
            dif = d.liquidada().subtract(d.empenhada());
            lista.add(new AuditoriaOrcamentaria.Constatacao("LIQUIDACAO_ACIMA_DO_EMPENHO", AuditoriaOrcamentaria.Natureza.INCONSISTENCIA, "Despesa liquidada acima da empenhada", "A despesa liquidada (" + MotorAuditoriaOrcamentaria.brl(d.liquidada()) + ") supera a empenhada (" + MotorAuditoriaOrcamentaria.brl(d.empenhada()) + ") em " + MotorAuditoriaOrcamentaria.brl(dif) + ".", dif, "Lei 4.320/1964, art. 60: \u00e9 vedada a realiza\u00e7\u00e3o de despesa sem pr\u00e9vio empenho.", ressalva, List.of("Conferir o balan\u00e7o or\u00e7ament\u00e1rio publicado pelo ente.", "Identificar as despesas liquidadas sem empenho correspondente."), List.of("RREO, Anexo 01 (Balan\u00e7o Or\u00e7ament\u00e1rio): despesas empenhadas e liquidadas at\u00e9 o bimestre")));
        }
        if (MotorAuditoriaOrcamentaria.excede(d.paga(), d.liquidada(), p)) {
            dif = d.paga().subtract(d.liquidada());
            lista.add(new AuditoriaOrcamentaria.Constatacao("PAGAMENTO_ACIMA_DA_LIQUIDACAO", AuditoriaOrcamentaria.Natureza.INCONSISTENCIA, "Despesa paga acima da liquidada", "A despesa paga (" + MotorAuditoriaOrcamentaria.brl(d.paga()) + ") supera a liquidada (" + MotorAuditoriaOrcamentaria.brl(d.liquidada()) + ") em " + MotorAuditoriaOrcamentaria.brl(dif) + ".", dif, "Lei 4.320/1964, art. 62: o pagamento s\u00f3 \u00e9 efetuado ap\u00f3s a regular liquida\u00e7\u00e3o.", ressalva, List.of("Conferir o balan\u00e7o or\u00e7ament\u00e1rio publicado pelo ente.", "Identificar pagamentos feitos antes do atesto da entrega."), List.of("RREO, Anexo 01 (Balan\u00e7o Or\u00e7ament\u00e1rio): despesas liquidadas e pagas at\u00e9 o bimestre")));
        }
    }

    private static void constatarReceita(List<AuditoriaOrcamentaria.Constatacao> lista, AuditoriaOrcamentaria.Receita r, boolean encerrado, Parametros p) {
        if (!encerrado || r.percentualArrecadado() == null) {
            return;
        }
        BigDecimal dif = r.arrecadada().subtract(r.previsaoAtualizada());
        if (r.percentualArrecadado().compareTo(p.arrecadacaoMinima()) < 0) {
            lista.add(new AuditoriaOrcamentaria.Constatacao("FRUSTRACAO_DE_RECEITA", AuditoriaOrcamentaria.Natureza.PONTO_DE_ATENCAO, "Arrecada\u00e7\u00e3o abaixo da previs\u00e3o", "Foram arrecadados " + MotorAuditoriaOrcamentaria.pct(r.percentualArrecadado()) + " da receita prevista: " + MotorAuditoriaOrcamentaria.brl(dif.negate()) + " a menos do que o or\u00e7amento contava.", dif.negate(), "LRF, art. 12 (previs\u00e3o de receita) e art. 9\u00ba (limita\u00e7\u00e3o de empenho quando a receita n\u00e3o comporta as metas).", "N\u00e3o \u00e9 dinheiro desviado: receita prevista e n\u00e3o arrecadada nunca entrou no caixa.", List.of("Ver, na arrecada\u00e7\u00e3o por origem, quais receitas ficaram abaixo do previsto.", "Verificar se houve limita\u00e7\u00e3o de empenho no exerc\u00edcio.", "Comparar com a previs\u00e3o dos exerc\u00edcios anteriores: frustra\u00e7\u00e3o repetida indica or\u00e7amento superestimado."), List.of("RREO, Anexo 01 (Balan\u00e7o Or\u00e7ament\u00e1rio): previs\u00e3o atualizada e receitas realizadas at\u00e9 o bimestre")));
        } else if (r.percentualArrecadado().compareTo(p.arrecadacaoMaxima()) > 0) {
            lista.add(new AuditoriaOrcamentaria.Constatacao("EXCESSO_DE_ARRECADACAO", AuditoriaOrcamentaria.Natureza.INFORMATIVA, "Arrecada\u00e7\u00e3o acima da previs\u00e3o", "Foram arrecadados " + MotorAuditoriaOrcamentaria.pct(r.percentualArrecadado()) + " da receita prevista: " + MotorAuditoriaOrcamentaria.brl(dif) + " a mais do que o or\u00e7amento contava.", dif, "Lei 4.320/1964, art. 43, \u00a71\u00ba, II: o excesso de arrecada\u00e7\u00e3o \u00e9 fonte para cr\u00e9ditos adicionais.", "N\u00e3o indica irregularidade. Mostra que a previs\u00e3o foi conservadora e explica parte dos cr\u00e9ditos adicionais abertos no ano.", List.of("Conferir se os cr\u00e9ditos adicionais abertos com essa fonte t\u00eam autoriza\u00e7\u00e3o legislativa."), List.of("RREO, Anexo 01 (Balan\u00e7o Or\u00e7ament\u00e1rio): previs\u00e3o atualizada e receitas realizadas at\u00e9 o bimestre")));
        }
    }

    private static void constatarAlteracaoOrcamentaria(List<AuditoriaOrcamentaria.Constatacao> lista, AuditoriaOrcamentaria.Despesa d, Parametros p) {
        if (d.dotacaoInicial() == null || d.dotacaoAtualizada() == null || d.dotacaoInicial().signum() == 0) {
            return;
        }
        BigDecimal dif = d.dotacaoAtualizada().subtract(d.dotacaoInicial());
        BigDecimal variacao = dif.multiply(CEM).divide(d.dotacaoInicial(), 2, RoundingMode.HALF_UP);
        if (variacao.abs().compareTo(p.alteracaoMaxima()) <= 0) {
            return;
        }
        lista.add(new AuditoriaOrcamentaria.Constatacao("ORCAMENTO_MUITO_ALTERADO", AuditoriaOrcamentaria.Natureza.PONTO_DE_ATENCAO, "Or\u00e7amento muito alterado durante o exerc\u00edcio", "A dota\u00e7\u00e3o atualizada (" + MotorAuditoriaOrcamentaria.brl(d.dotacaoAtualizada()) + ") \u00e9 " + MotorAuditoriaOrcamentaria.pct(variacao.abs()) + (dif.signum() > 0 ? " maior" : " menor") + " do que a aprovada na lei or\u00e7ament\u00e1ria (" + MotorAuditoriaOrcamentaria.brl(d.dotacaoInicial()) + ").", dif.abs(), "Constitui\u00e7\u00e3o, art. 167, V; Lei 4.320/1964, arts. 40 a 43: cr\u00e9dito suplementar ou especial exige autoriza\u00e7\u00e3o legislativa e indica\u00e7\u00e3o dos recursos.", "Alterar o or\u00e7amento durante o ano \u00e9 legal e comum. O que se verifica \u00e9 se cada cr\u00e9dito teve autoriza\u00e7\u00e3o e fonte de recursos.", List.of("Obter os decretos de abertura de cr\u00e9ditos adicionais do exerc\u00edcio.", "Conferir o limite de suplementa\u00e7\u00e3o autorizado na lei or\u00e7ament\u00e1ria.", "Verificar a fonte de cada cr\u00e9dito: super\u00e1vit financeiro, excesso de arrecada\u00e7\u00e3o, anula\u00e7\u00e3o de dota\u00e7\u00e3o ou opera\u00e7\u00e3o de cr\u00e9dito."), List.of("RREO, Anexo 01 (Balan\u00e7o Or\u00e7ament\u00e1rio): dota\u00e7\u00e3o inicial e dota\u00e7\u00e3o atualizada")));
    }

    private static void constatarDotacaoNaoUtilizada(List<AuditoriaOrcamentaria.Constatacao> lista, AuditoriaOrcamentaria.Despesa d, Parametros p) {
        if (d.percentualEmpenhado() == null || d.percentualEmpenhado().compareTo(p.execucaoMinima()) >= 0) {
            return;
        }
        lista.add(new AuditoriaOrcamentaria.Constatacao("DOTACAO_NAO_UTILIZADA", AuditoriaOrcamentaria.Natureza.PONTO_DE_ATENCAO, "Parte relevante do or\u00e7amento n\u00e3o foi utilizada", "Foram empenhados " + MotorAuditoriaOrcamentaria.pct(d.percentualEmpenhado()) + " da dota\u00e7\u00e3o atualizada. Ficaram sem uso " + MotorAuditoriaOrcamentaria.brl(d.saldoDotacao()) + " de autoriza\u00e7\u00e3o de gasto.", d.saldoDotacao(), "Lei 4.320/1964, art. 35 (regime da despesa) e princ\u00edpio da anualidade: o cr\u00e9dito n\u00e3o empenhado perde a validade em 31 de dezembro.", "N\u00e3o \u00e9 dinheiro desviado nem dinheiro parado em caixa. Dota\u00e7\u00e3o \u00e9 autoriza\u00e7\u00e3o para gastar; a que n\u00e3o \u00e9 usada simplesmente caduca. O que pode haver \u00e9 planejamento superestimado, receita que n\u00e3o entrou ou servi\u00e7o que deixou de ser prestado.", List.of("Verificar se a receita arrecadada comportava a dota\u00e7\u00e3o.", "Ver, na despesa por grupo e por fun\u00e7\u00e3o, onde a execu\u00e7\u00e3o foi menor.", "Apurar se servi\u00e7os previstos deixaram de ser entregues \u00e0 popula\u00e7\u00e3o."), List.of("RREO, Anexo 01 (Balan\u00e7o Or\u00e7ament\u00e1rio): dota\u00e7\u00e3o atualizada e despesas empenhadas at\u00e9 o bimestre")));
    }

    private static void constatarRestosAPagar(List<AuditoriaOrcamentaria.Constatacao> lista, AuditoriaOrcamentaria.RestosAPagar rp, AuditoriaOrcamentaria.Despesa d, Parametros p) {
        if (rp == null || rp.percentualDoEmpenhado() == null || rp.percentualDoEmpenhado().compareTo(p.restosAPagarMaximo()) <= 0) {
            return;
        }
        lista.add(new AuditoriaOrcamentaria.Constatacao("RESTOS_A_PAGAR_ELEVADOS", AuditoriaOrcamentaria.Natureza.PONTO_DE_ATENCAO, "Volume elevado de despesas empenhadas e n\u00e3o pagas", MotorAuditoriaOrcamentaria.pct(rp.percentualDoEmpenhado()) + " do que foi empenhado no exerc\u00edcio ficou para pagar depois: " + MotorAuditoriaOrcamentaria.brl(rp.inscritosNoExercicio()) + " (" + MotorAuditoriaOrcamentaria.brl(rp.inscritosProcessados()) + " com entrega j\u00e1 atestada e " + MotorAuditoriaOrcamentaria.brl(rp.inscritosNaoProcessados()) + " ainda sem atesto).", rp.inscritosNoExercicio(), "Lei 4.320/1964, art. 36; LRF, art. 42 (veda\u00e7\u00e3o de assumir, nos dois \u00faltimos quadrimestres do mandato, obriga\u00e7\u00e3o sem disponibilidade de caixa).", "Empenhar num ano e pagar no seguinte \u00e9 permitido. O que se verifica \u00e9 se havia caixa para honrar o compromisso e se a despesa de fato existiu.", List.of("Comparar com a disponibilidade de caixa do fim do exerc\u00edcio (RGF, Anexo 5).", "Acompanhar, no exerc\u00edcio seguinte, quanto desses restos foi pago e quanto foi cancelado.", "Se for \u00faltimo ano de mandato, examinar o cumprimento do art. 42 da LRF."), List.of("RREO, Anexo 01 (Balan\u00e7o Or\u00e7ament\u00e1rio): despesas empenhadas, liquidadas e pagas; inscritas em restos a pagar n\u00e3o processados")));
    }

    private static void constatarDeficit(List<AuditoriaOrcamentaria.Constatacao> lista, AuditoriaOrcamentaria.Receita r, AuditoriaOrcamentaria.Despesa d, BigDecimal resultado, Parametros p) {
        if (resultado == null || resultado.negate().compareTo(p.tolerancia()) <= 0) {
            return;
        }
        String superavit = r.superavitAnteriorUsado() != null && r.superavitAnteriorUsado().signum() > 0 ? " O demonstrativo registra " + MotorAuditoriaOrcamentaria.brl(r.superavitAnteriorUsado()) + " de super\u00e1vit financeiro de exerc\u00edcios anteriores usado como fonte de cr\u00e9ditos." : "";
        lista.add(new AuditoriaOrcamentaria.Constatacao("DEFICIT_DE_EXECUCAO", AuditoriaOrcamentaria.Natureza.PONTO_DE_ATENCAO, "Despesa empenhada maior que a receita arrecadada", "A despesa empenhada (" + MotorAuditoriaOrcamentaria.brl(d.empenhada()) + ") superou a receita arrecadada (" + MotorAuditoriaOrcamentaria.brl(r.arrecadada()) + ") em " + MotorAuditoriaOrcamentaria.brl(resultado.negate()) + "." + superavit, resultado.negate(), "LRF, art. 1\u00ba, \u00a71\u00ba (equil\u00edbrio das contas) e art. 9\u00ba; Lei 4.320/1964, art. 43, \u00a71\u00ba, I (super\u00e1vit financeiro como fonte de cr\u00e9dito).", "D\u00e9ficit de execu\u00e7\u00e3o n\u00e3o \u00e9 irregular por si: pode ter sido coberto por sobra de caixa de anos anteriores ou por opera\u00e7\u00e3o de cr\u00e9dito autorizada.", List.of("Verificar o super\u00e1vit financeiro apurado no balan\u00e7o patrimonial do exerc\u00edcio anterior.", "Conferir se o d\u00e9ficit se repete em exerc\u00edcios seguidos."), List.of("RREO, Anexo 01 (Balan\u00e7o Or\u00e7ament\u00e1rio): receitas realizadas e despesas empenhadas at\u00e9 o bimestre")));
    }

    private static void constatarSaude(List<AuditoriaOrcamentaria.Constatacao> lista, AuditoriaOrcamentaria.Saude s, Parametros p) {
        if (s == null || s.percentualEmpenhado() == null || s.percentualEmpenhado().compareTo(p.execucaoMinima()) >= 0) {
            return;
        }
        lista.add(new AuditoriaOrcamentaria.Constatacao("SAUDE_DOTACAO_NAO_UTILIZADA", AuditoriaOrcamentaria.Natureza.PONTO_DE_ATENCAO, "Parte relevante do or\u00e7amento da sa\u00fade n\u00e3o foi utilizada", "Na fun\u00e7\u00e3o sa\u00fade foram empenhados " + MotorAuditoriaOrcamentaria.pct(s.percentualEmpenhado()) + " da dota\u00e7\u00e3o atualizada. Ficaram sem uso " + MotorAuditoriaOrcamentaria.brl(s.saldoDotacao()) + ".", s.saldoDotacao(), "LC 141/2012 (aplica\u00e7\u00e3o m\u00ednima em sa\u00fade) e Lei 4.320/1964, art. 35.", "N\u00e3o \u00e9 dinheiro da sa\u00fade desviado. \u00c9 autoriza\u00e7\u00e3o de gasto que n\u00e3o virou despesa; pode refletir repasse que n\u00e3o chegou, compra que n\u00e3o foi conclu\u00edda ou servi\u00e7o n\u00e3o prestado.", List.of("Verificar, no SIOPS, se o m\u00ednimo constitucional em sa\u00fade foi cumprido.", "Comparar com as transfer\u00eancias do SUS recebidas no exerc\u00edcio.", "Ver nas subfun\u00e7\u00f5es onde a execu\u00e7\u00e3o foi menor."), List.of("RREO, Anexo 02 (Despesas por Fun\u00e7\u00e3o e Subfun\u00e7\u00e3o): linha da fun\u00e7\u00e3o Sa\u00fade")));
    }

    private static void constatarCancelamentoDeRestos(List<AuditoriaOrcamentaria.Constatacao> lista, AuditoriaOrcamentaria.RestosAPagar rp, Parametros p) {
        if (rp == null || rp.canceladosProcessados() == null || rp.canceladosProcessados().signum() <= 0) {
            return;
        }
        BigDecimal proporcao = MotorAuditoriaOrcamentaria.percentual(rp.canceladosProcessados(), rp.estoqueInicial());
        if (proporcao == null || proporcao.compareTo(p.cancelamentoRelevante()) <= 0) {
            return;
        }
        lista.add(new AuditoriaOrcamentaria.Constatacao("CANCELAMENTO_DE_RESTOS_PROCESSADOS", AuditoriaOrcamentaria.Natureza.PONTO_DE_ATENCAO, "Cancelamento de despesas que j\u00e1 tinham entrega atestada", "Foram cancelados " + MotorAuditoriaOrcamentaria.brl(rp.canceladosProcessados()) + " de restos a pagar processados \u2014 despesas de exerc\u00edcios anteriores cuja entrega j\u00e1 havia sido reconhecida \u2014 o equivalente a " + MotorAuditoriaOrcamentaria.pct(proporcao) + " do estoque de restos a pagar do in\u00edcio do exerc\u00edcio.", rp.canceladosProcessados(), "Lei 4.320/1964, art. 63: a liquida\u00e7\u00e3o reconhece o direito do credor.", "O cancelamento pode decorrer de prescri\u00e7\u00e3o, duplicidade de registro ou erro. Sozinho n\u00e3o indica irregularidade.", List.of("Obter os atos de cancelamento e a justificativa de cada um.", "Verificar se o credor foi pago por outra via ou se a d\u00edvida continua reconhecida no balan\u00e7o patrimonial.", "Conferir se as despesas canceladas tinham nota fiscal e atesto de recebimento."), List.of("RREO, Anexo 07 (Restos a Pagar por Poder e \u00d3rg\u00e3o): restos a pagar processados cancelados, linha de total")));
    }

    private static void constatarDivergenciaEntreAnexos(List<AuditoriaOrcamentaria.Constatacao> lista, List<LinhaRreo> funcoes, BigDecimal empenhadaBalanco, Parametros p) {
        if (funcoes == null || funcoes.isEmpty() || empenhadaBalanco == null) {
            return;
        }
        BigDecimal empenhadaFuncao = null;
        for (LinhaRreo l : funcoes) {
            if (!BLOCO_EXCETO_INTRA.equals(l.codConta()) || !MotorAuditoriaOrcamentaria.normalizar(l.conta()).startsWith("TOTAL") || Grandeza.de(l.coluna()) != Grandeza.EMPENHADA) continue;
            empenhadaFuncao = l.valor();
            break;
        }
        if (empenhadaFuncao == null) {
            return;
        }
        BigDecimal dif = empenhadaBalanco.subtract(empenhadaFuncao).abs();
        if (dif.compareTo(p.tolerancia()) <= 0) {
            return;
        }
        lista.add(new AuditoriaOrcamentaria.Constatacao("DIVERGENCIA_ENTRE_ANEXOS", AuditoriaOrcamentaria.Natureza.INCONSISTENCIA, "Total empenhado diferente entre os anexos", "O balan\u00e7o or\u00e7ament\u00e1rio registra " + MotorAuditoriaOrcamentaria.brl(empenhadaBalanco) + " de despesa empenhada; o anexo por fun\u00e7\u00e3o registra " + MotorAuditoriaOrcamentaria.brl(empenhadaFuncao) + ". A diferen\u00e7a \u00e9 de " + MotorAuditoriaOrcamentaria.brl(dif) + ".", dif, "Os dois anexos descrevem a mesma despesa sob classifica\u00e7\u00f5es diferentes e devem ter o mesmo total.", "\u00c9 um problema de consist\u00eancia da declara\u00e7\u00e3o, n\u00e3o uma evid\u00eancia sobre o gasto.", List.of("Conferir os dois demonstrativos na publica\u00e7\u00e3o oficial do ente.", "Verificar se h\u00e1 retifica\u00e7\u00e3o do RREO entregue ao Tesouro."), List.of("RREO, Anexo 01 (Balan\u00e7o Or\u00e7ament\u00e1rio): total das despesas", "RREO, Anexo 02 (Despesas por Fun\u00e7\u00e3o e Subfun\u00e7\u00e3o): linha de total")));
    }

    private static Map<String, Map<Grandeza, BigDecimal>> indexarPorConta(List<LinhaRreo> linhas) {
        HashMap<String, Map<Grandeza, BigDecimal>> indice = new HashMap<String, Map<Grandeza, BigDecimal>>();
        for (LinhaRreo l : linhas) {
            Grandeza g = Grandeza.de(l.coluna());
            if (g == null || l.codConta().isBlank()) continue;
            indice.computeIfAbsent(l.codConta(), k -> new EnumMap(Grandeza.class)).putIfAbsent(g, l.valor());
        }
        return indice;
    }

    private static String primeiraPresente(Map<String, Map<Grandeza, BigDecimal>> indice, String ... contas) {
        for (String c : contas) {
            if (!indice.containsKey(c)) continue;
            return c;
        }
        return contas[0];
    }

    private static BigDecimal valor(Map<String, Map<Grandeza, BigDecimal>> indice, String conta, Grandeza g) {
        Map<Grandeza, BigDecimal> linha = indice.get(conta);
        return linha == null ? null : linha.get((Object)g);
    }

    private static void acumular(Map<Grandeza, BigDecimal> destino, Map<Grandeza, BigDecimal> origem) {
        origem.forEach((g, v) -> destino.merge((Grandeza)((Object)g), (BigDecimal)v, BigDecimal::add));
    }

    static BigDecimal somar(BigDecimal ... valores) {
        BigDecimal total = null;
        for (BigDecimal v : valores) {
            if (v == null) continue;
            total = total == null ? v : total.add(v);
        }
        return total;
    }

    static BigDecimal subtrair(BigDecimal a, BigDecimal b) {
        return a == null || b == null ? null : a.subtract(b);
    }

    private static BigDecimal naoNegativo(BigDecimal v) {
        return v == null ? null : v.max(BigDecimal.ZERO);
    }

    private static BigDecimal primeiroNaoNulo(BigDecimal a, BigDecimal b) {
        return a != null ? a : b;
    }

    static BigDecimal percentual(BigDecimal parte, BigDecimal todo) {
        if (parte == null || todo == null || todo.signum() == 0) {
            return null;
        }
        return parte.multiply(CEM).divide(todo, 2, RoundingMode.HALF_UP);
    }

    private static boolean excede(BigDecimal maior, BigDecimal menor, Parametros p) {
        return maior != null && menor != null && maior.subtract(menor).compareTo(p.tolerancia()) > 0;
    }

    static String normalizar(String texto) {
        if (texto == null) {
            return "";
        }
        String semAcento = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return semAcento.toUpperCase(Locale.ROOT).replaceAll("\\([^)]*\\)", " ").replaceAll("[^A-Z0-9% ]", " ").replaceAll("\\s+", " ").trim();
    }

    static String brl(BigDecimal valor) {
        if (valor == null) {
            return "valor n\u00e3o informado";
        }
        DecimalFormat formato = new DecimalFormat("#,##0.00", new DecimalFormatSymbols(new Locale("pt", "BR")));
        formato.setRoundingMode(RoundingMode.HALF_UP);
        return "R$ " + formato.format(valor);
    }

    private static String pct(BigDecimal valor) {
        DecimalFormat formato = new DecimalFormat("#,##0.0", new DecimalFormatSymbols(new Locale("pt", "BR")));
        formato.setRoundingMode(RoundingMode.HALF_UP);
        return formato.format(valor) + "%";
    }

    private static <V> Map<String, V> ordenado(Object ... pares) {
        LinkedHashMap<String, V> mapa = new LinkedHashMap<>();
        for (int i = 0; i < pares.length; i += 2) {
            @SuppressWarnings("unchecked") V valor = (V)pares[i + 1];
            mapa.put((String)pares[i], valor);
        }
        return mapa;
    }

    public record Parametros(BigDecimal execucaoMinima, BigDecimal arrecadacaoMinima, BigDecimal arrecadacaoMaxima, BigDecimal alteracaoMaxima, BigDecimal restosAPagarMaximo, BigDecimal cancelamentoRelevante, BigDecimal tolerancia) {
        public static Parametros padrao() {
            return new Parametros(BigDecimal.valueOf(80L), BigDecimal.valueOf(90L), BigDecimal.valueOf(110L), BigDecimal.valueOf(20L), BigDecimal.valueOf(10L), BigDecimal.ONE, BigDecimal.ONE);
        }
    }

    static enum Grandeza {
        PREVISAO_INICIAL,
        PREVISAO_ATUALIZADA,
        RECEITA_REALIZADA,
        DOTACAO_INICIAL,
        DOTACAO_ATUALIZADA,
        EMPENHADA,
        LIQUIDADA,
        PAGA,
        RP_NAO_PROCESSADOS;


        static Grandeza de(String coluna) {
            String c = MotorAuditoriaOrcamentaria.normalizar(coluna);
            if (c.startsWith("PREVISAO INICIAL")) {
                return PREVISAO_INICIAL;
            }
            if (c.startsWith("PREVISAO ATUALIZADA")) {
                return PREVISAO_ATUALIZADA;
            }
            if (c.startsWith("DOTACAO INICIAL")) {
                return DOTACAO_INICIAL;
            }
            if (c.startsWith("DOTACAO ATUALIZADA")) {
                return DOTACAO_ATUALIZADA;
            }
            if (c.startsWith("DESPESAS EMPENHADAS ATE O BIMESTRE")) {
                return EMPENHADA;
            }
            if (c.startsWith("DESPESAS LIQUIDADAS ATE O BIMESTRE")) {
                return LIQUIDADA;
            }
            if (c.startsWith("DESPESAS PAGAS ATE O BIMESTRE")) {
                return PAGA;
            }
            if (c.startsWith("INSCRITAS EM RESTOS A PAGAR NAO PROCESSADOS")) {
                return RP_NAO_PROCESSADOS;
            }
            if (c.equals("ATE O BIMESTRE") || c.startsWith("RECEITAS REALIZADAS") && c.endsWith("ATE O BIMESTRE")) {
                return RECEITA_REALIZADA;
            }
            return null;
        }
    }
}

