package com.saude.vigisus.service.mapa;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;

/**
 * Quanto um município ou estado gastou no total e quanto disso foi para a saúde.
 *
 * <p>Tudo vem da Declaração de Contas Anuais que cada município entrega ao
 * SICONFI. No estado, os valores são a <strong>soma dos municípios</strong>
 * que declararam — não incluem o que o governo estadual gastou por conta
 * própria, que é outra declaração.</p>
 *
 * <p>O percentual da saúde é calculado só sobre os municípios que declararam
 * as duas coisas, despesa total e despesa em saúde, para que um município
 * sem uma delas não distorça a proporção.</p>
 */
public final class FinancasLocalidade {

    public static final String TOTAL_PAGO = "despesa-total-paga";
    public static final String SAUDE_PAGA = "despesa-saude-paga";
    public static final String SAUDE_EMPENHADA = "despesa-saude-empenhada";
    public static final String SAUDE_LIQUIDADA = "despesa-saude-liquidada";

    /** Subfunções da saúde, na ordem de exibição. */
    public static final List<String> SUBFUNCOES = List.of(
            "saude-atencao-basica-paga", "saude-hospitalar-paga", "saude-profilatico-paga",
            "saude-vigilancia-sanitaria-paga", "saude-administracao-paga", "saude-demais-subfuncoes-paga");

    public static final String RECEITA_CORRENTE = "receita-corrente";
    public static final String RECEITA_CAPITAL = "receita-capital";
    public static final String SUS_UNIAO = "transf-sus-uniao";
    public static final String SUS_UNIAO_CAPITAL = "transf-sus-uniao-capital";
    public static final String SUS_ESTADO = "transf-sus-estado";

    /** Blocos do repasse federal de custeio do SUS, na ordem de exibição. */
    public static final List<String> BLOCOS_UNIAO = List.of(
            "transf-sus-bloco-atencao-primaria", "transf-sus-bloco-especializada", "transf-sus-bloco-vigilancia",
            "transf-sus-bloco-farmaceutica", "transf-sus-bloco-gestao");

    /** Todos os indicadores que alimentam o bloco. */
    public static final List<String> INDICADORES;

    static {
        List<String> todos = new ArrayList<>(List.of(TOTAL_PAGO, SAUDE_PAGA, SAUDE_EMPENHADA, SAUDE_LIQUIDADA,
                RECEITA_CORRENTE, RECEITA_CAPITAL, SUS_UNIAO, SUS_UNIAO_CAPITAL, SUS_ESTADO));
        todos.addAll(SUBFUNCOES);
        todos.addAll(BLOCOS_UNIAO);
        INDICADORES = List.copyOf(todos);
    }

    private FinancasLocalidade() {
    }

    /**
     * @param disponivel        se há ao menos um exercício declarado
     * @param motivo            por que não há dado, quando indisponível
     * @param exercicios        exercícios, do mais recente para o mais antigo
     * @param fonte             fonte de origem
     * @param ultimaAtualizacao última sincronização da fonte
     * @param observacao        o que os números significam e o que não incluem
     */
    public record Financas(boolean disponivel, String motivo, List<Exercicio> exercicios, String fonte,
                           Instant ultimaAtualizacao, String observacao) {
    }

    /**
     * @param exercicio         ano
     * @param despesaTotal      tudo o que foi pago, em todas as funções
     * @param saudeEmpenhada    reservado para a saúde
     * @param saudeLiquidada    saúde com entrega atestada
     * @param saudePaga         efetivamente pago em saúde
     * @param percentualSaude   saúde paga / despesa total paga, em %
     * @param saudePorHabitante saúde paga por habitante
     * @param populacao         população usada na taxa
     * @param municipiosComDado municípios que declararam a saúde no exercício
     * @param municipiosTotal   municípios da localidade
     * @param subfuncoes        onde o dinheiro da saúde foi aplicado
     * @param receitaTotal      receitas correntes e de capital arrecadadas e recebidas
     * @param origem            transferências do SUS recebidas, por esfera
     * @param transferenciasSus soma das transferências do SUS recebidas
     * @param coberturaSus      transferências do SUS / saúde paga, em %
     * @param blocosUniao       repasse federal de custeio por bloco
     */
    public record Exercicio(String exercicio, BigDecimal despesaTotal, BigDecimal saudeEmpenhada,
                            BigDecimal saudeLiquidada, BigDecimal saudePaga, BigDecimal percentualSaude,
                            BigDecimal saudePorHabitante, Long populacao, int municipiosComDado,
                            int municipiosTotal, List<Parcela> subfuncoes, BigDecimal receitaTotal,
                            List<Parcela> origem, BigDecimal transferenciasSus, BigDecimal coberturaSus,
                            List<Parcela> blocosUniao) {
    }

    /**
     * @param codigo     indicador
     * @param nome       subfunção
     * @param valor      valor pago
     * @param percentual fatia da saúde paga, em %
     */
    public record Parcela(String codigo, String nome, BigDecimal valor, BigDecimal percentual) {
    }

    /** Um valor importado, desacoplado da entidade JPA. */
    public record Linha(String indicador, int localidade, String periodo, BigDecimal valor, Long populacao)
    {
        
    }

    /**
     * Agrega os valores por exercício.
     *
     * @param linhas          valores dos indicadores de {@link #INDICADORES}
     * @param municipiosTotal quantos municípios a localidade tem
     * @param nomes           nome de exibição de cada subfunção
     * @return exercícios do mais recente para o mais antigo
     */
    public static List<Exercicio> agregar(List<Linha> linhas, int municipiosTotal, Map<String, String> nomes) {
        // periodo -> indicador -> localidade -> linha
        Map<String, Map<String, Map<Integer, Linha>>> mapa = new TreeMap<>(Comparator.reverseOrder());
        for (Linha l : linhas) {
            mapa.computeIfAbsent(l.periodo(), k -> new HashMap<>())
                    .computeIfAbsent(l.indicador(), k -> new HashMap<>())
                    .put(l.localidade(), l);
        }

        List<Exercicio> exercicios = new ArrayList<>();
        for (Map.Entry<String, Map<String, Map<Integer, Linha>>> e : mapa.entrySet()) {
            Map<String, Map<Integer, Linha>> doPeriodo = e.getValue();
            Map<Integer, Linha> saude = doPeriodo.getOrDefault(SAUDE_PAGA, Map.of());
            Map<Integer, Linha> total = doPeriodo.getOrDefault(TOTAL_PAGO, Map.of());
            if (saude.isEmpty() && total.isEmpty() && !doPeriodo.containsKey(SUS_UNIAO)
                    && !doPeriodo.containsKey(RECEITA_CORRENTE)) continue;

            BigDecimal saudePaga = soma(saude.values());
            Long populacao = saude.values().stream().map(Linha::populacao).filter(Objects::nonNull)
                    .reduce(Long::sum).orElse(null);

            BigDecimal saudeComTotal = BigDecimal.ZERO;
            BigDecimal totalComSaude = BigDecimal.ZERO;
            for (Map.Entry<Integer, Linha> s : saude.entrySet()) {
                Linha t = total.get(s.getKey());
                if (t == null) continue;
                saudeComTotal = saudeComTotal.add(s.getValue().valor());
                totalComSaude = totalComSaude.add(t.valor());
            }

            List<Parcela> parcelas = new ArrayList<>();
            for (String codigo : SUBFUNCOES) {
                Map<Integer, Linha> sub = doPeriodo.get(codigo);
                if (sub == null || sub.isEmpty()) continue;
                BigDecimal valor = soma(sub.values());
                parcelas.add(new Parcela(codigo, nomes.getOrDefault(codigo, codigo), valor,
                        percentual(valor, saude.isEmpty() ? null : saudePaga)));
            }

            // Receita total: soma de corrente e capital de cada município que declarou alguma.
            BigDecimal receita = somaDeVarios(doPeriodo, RECEITA_CORRENTE, RECEITA_CAPITAL);

            // Origem do dinheiro do SUS que entrou no caixa municipal.
            BigDecimal uniao = somaDeVarios(doPeriodo, SUS_UNIAO, SUS_UNIAO_CAPITAL);
            BigDecimal estado = somaOuNulo(doPeriodo.get(SUS_ESTADO));
            List<Parcela> origem = new ArrayList<>();
            BigDecimal transferencias = null;
            if (uniao != null || estado != null) {
                transferencias = (uniao != null ? uniao : BigDecimal.ZERO).add(estado != null ? estado : BigDecimal.ZERO);
                if (uniao != null) origem.add(new Parcela(SUS_UNIAO, "União (Fundo Nacional de Saúde)", uniao,
                        percentual(uniao, transferencias)));
                if (estado != null) origem.add(new Parcela(SUS_ESTADO, "Estado (fundo estadual de saúde)", estado,
                        percentual(estado, transferencias)));
            }

            // Cobertura: só municípios com as duas informações, como no percentual da saúde.
            BigDecimal transfComSaude = BigDecimal.ZERO, saudeComTransf = BigDecimal.ZERO;
            for (Map.Entry<Integer, Linha> sp : saude.entrySet()) {
                BigDecimal t = BigDecimal.ZERO;
                boolean tem = false;
                for (String cod : List.of(SUS_UNIAO, SUS_UNIAO_CAPITAL, SUS_ESTADO)) {
                    Linha x = doPeriodo.getOrDefault(cod, Map.of()).get(sp.getKey());
                    if (x != null) { t = t.add(x.valor()); tem = true; }
                }
                if (!tem) continue;
                transfComSaude = transfComSaude.add(t);
                saudeComTransf = saudeComTransf.add(sp.getValue().valor());
            }

            BigDecimal custeioUniao = somaOuNulo(doPeriodo.get(SUS_UNIAO));
            List<Parcela> blocos = new ArrayList<>();
            for (String codigo : BLOCOS_UNIAO) {
                Map<Integer, Linha> b = doPeriodo.get(codigo);
                if (b == null || b.isEmpty()) continue;
                BigDecimal valor = soma(b.values());
                blocos.add(new Parcela(codigo, nomes.getOrDefault(codigo, codigo), valor, percentual(valor, custeioUniao)));
            }

            exercicios.add(new Exercicio(e.getKey(),
                    total.isEmpty() ? null : soma(total.values()),
                    somaOuNulo(doPeriodo.get(SAUDE_EMPENHADA)),
                    somaOuNulo(doPeriodo.get(SAUDE_LIQUIDADA)),
                    saude.isEmpty() ? null : saudePaga,
                    totalComSaude.signum() > 0 ? percentual(saudeComTotal, totalComSaude) : null,
                    saude.isEmpty() || populacao == null || populacao == 0 ? null
                            : saudePaga.divide(BigDecimal.valueOf(populacao), 2, RoundingMode.HALF_UP),
                    populacao, saude.size(), municipiosTotal, parcelas, receita, origem, transferencias,
                    saudeComTransf.signum() > 0 ? percentual(transfComSaude, saudeComTransf) : null, blocos));
        }
        return exercicios;
    }

    private static BigDecimal soma(Collection<Linha> linhas) {
        return linhas.stream().map(Linha::valor).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Soma de vários indicadores; nulo se nenhum tiver valor. */
    private static BigDecimal somaDeVarios(Map<String, Map<Integer, Linha>> doPeriodo, String... codigos) {
        BigDecimal total = null;
        for (String c : codigos) {
            BigDecimal v = somaOuNulo(doPeriodo.get(c));
            if (v != null) total = total == null ? v : total.add(v);
        }
        return total;
    }

    private static BigDecimal somaOuNulo(Map<Integer, Linha> linhas) {
        return linhas == null || linhas.isEmpty() ? null : soma(linhas.values());
    }

    private static BigDecimal percentual(BigDecimal parte, BigDecimal todo) {
        if (todo == null || todo.signum() == 0) return null;
        return parte.multiply(BigDecimal.valueOf(100)).divide(todo, 2, RoundingMode.HALF_UP);
    }
}
