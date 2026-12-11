package com.saude.vigisus.service.mapa;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public final class FinancasLocalidade {
    public static final String TOTAL_PAGO = "despesa-total-paga";
    public static final String SAUDE_PAGA = "despesa-saude-paga";
    public static final String SAUDE_EMPENHADA = "despesa-saude-empenhada";
    public static final String SAUDE_LIQUIDADA = "despesa-saude-liquidada";
    public static final List<String> SUBFUNCOES = List.of("saude-atencao-basica-paga", "saude-hospitalar-paga", "saude-profilatico-paga", "saude-vigilancia-sanitaria-paga", "saude-administracao-paga", "saude-demais-subfuncoes-paga");
    public static final String RECEITA_CORRENTE = "receita-corrente";
    public static final String RECEITA_CAPITAL = "receita-capital";
    public static final String SUS_UNIAO = "transf-sus-uniao";
    public static final String SUS_UNIAO_CAPITAL = "transf-sus-uniao-capital";
    public static final String SUS_ESTADO = "transf-sus-estado";
    public static final List<String> BLOCOS_UNIAO = List.of("transf-sus-bloco-atencao-primaria", "transf-sus-bloco-especializada", "transf-sus-bloco-vigilancia", "transf-sus-bloco-farmaceutica", "transf-sus-bloco-gestao");
    public static final List<String> INDICADORES;

    private FinancasLocalidade() {
    }

    public static List<Exercicio> agregar(List<Linha> linhas, int municipiosTotal, Map<String, String> nomes) {
        TreeMap<String, Map<String, Map<Integer, Linha>>> mapa = new TreeMap<>(Comparator.reverseOrder());
        for (Linha l : linhas) {
            mapa.computeIfAbsent(l.periodo(), k -> new HashMap<>()).computeIfAbsent(l.indicador(), k -> new HashMap<>()).put(l.localidade(), l);
        }
        ArrayList<Exercicio> exercicios = new ArrayList<Exercicio>();
        for (Map.Entry<String, Map<String, Map<Integer, Linha>>> e : mapa.entrySet()) {
            Map<String, Map<Integer, Linha>> doPeriodo = e.getValue();
            Map<Integer, Linha> saude = doPeriodo.getOrDefault(SAUDE_PAGA, Map.of());
            Map<Integer, Linha> total = doPeriodo.getOrDefault(TOTAL_PAGO, Map.of());
            if (saude.isEmpty() && total.isEmpty() && !doPeriodo.containsKey(SUS_UNIAO) && !doPeriodo.containsKey(RECEITA_CORRENTE)) continue;
            BigDecimal saudePaga = FinancasLocalidade.soma(saude.values());
            Long populacao = saude.values().stream().map(Linha::populacao).filter(Objects::nonNull).reduce(Long::sum).orElse(null);
            BigDecimal saudeComTotal = BigDecimal.ZERO;
            BigDecimal totalComSaude = BigDecimal.ZERO;
            for (Map.Entry<Integer, Linha> s2 : saude.entrySet()) {
                Linha t = total.get(s2.getKey());
                if (t == null) continue;
                saudeComTotal = saudeComTotal.add(s2.getValue().valor());
                totalComSaude = totalComSaude.add(t.valor());
            }
            ArrayList<Parcela> parcelas = new ArrayList<Parcela>();
            for (String codigo : SUBFUNCOES) {
                Map<Integer, Linha> sub = doPeriodo.get(codigo);
                if (sub == null || sub.isEmpty()) continue;
                BigDecimal valor = FinancasLocalidade.soma(sub.values());
                parcelas.add(new Parcela(codigo, nomes.getOrDefault(codigo, codigo), valor, FinancasLocalidade.percentual(valor, saude.isEmpty() ? null : saudePaga)));
            }
            BigDecimal receita = FinancasLocalidade.somaDeVarios(doPeriodo, RECEITA_CORRENTE, RECEITA_CAPITAL);
            BigDecimal uniao = FinancasLocalidade.somaDeVarios(doPeriodo, SUS_UNIAO, SUS_UNIAO_CAPITAL);
            BigDecimal estado = FinancasLocalidade.somaOuNulo(doPeriodo.get(SUS_ESTADO));
            ArrayList<Parcela> origem = new ArrayList<Parcela>();
            BigDecimal transferencias = null;
            if (uniao != null || estado != null) {
                transferencias = (uniao != null ? uniao : BigDecimal.ZERO).add(estado != null ? estado : BigDecimal.ZERO);
                if (uniao != null) {
                    origem.add(new Parcela(SUS_UNIAO, "Uni\u00e3o (Fundo Nacional de Sa\u00fade)", uniao, FinancasLocalidade.percentual(uniao, transferencias)));
                }
                if (estado != null) {
                    origem.add(new Parcela(SUS_ESTADO, "Estado (fundo estadual de sa\u00fade)", estado, FinancasLocalidade.percentual(estado, transferencias)));
                }
            }
            BigDecimal transfComSaude = BigDecimal.ZERO;
            BigDecimal saudeComTransf = BigDecimal.ZERO;
            for (Map.Entry<Integer, Linha> sp : saude.entrySet()) {
                BigDecimal t = BigDecimal.ZERO;
                boolean tem = false;
                for (String cod : List.of(SUS_UNIAO, SUS_UNIAO_CAPITAL, SUS_ESTADO)) {
                    Linha x = doPeriodo.getOrDefault(cod, Map.of()).get(sp.getKey());
                    if (x == null) continue;
                    t = t.add(x.valor());
                    tem = true;
                }
                if (!tem) continue;
                transfComSaude = transfComSaude.add(t);
                saudeComTransf = saudeComTransf.add(sp.getValue().valor());
            }
            BigDecimal custeioUniao = FinancasLocalidade.somaOuNulo(doPeriodo.get(SUS_UNIAO));
            ArrayList<Parcela> blocos = new ArrayList<Parcela>();
            for (String codigo : BLOCOS_UNIAO) {
                Map<Integer, Linha> b = doPeriodo.get(codigo);
                if (b == null || b.isEmpty()) continue;
                BigDecimal valor = FinancasLocalidade.soma(b.values());
                blocos.add(new Parcela(codigo, nomes.getOrDefault(codigo, codigo), valor, FinancasLocalidade.percentual(valor, custeioUniao)));
            }
            exercicios.add(new Exercicio(e.getKey(), total.isEmpty() ? null : FinancasLocalidade.soma(total.values()), FinancasLocalidade.somaOuNulo(doPeriodo.get(SAUDE_EMPENHADA)), FinancasLocalidade.somaOuNulo(doPeriodo.get(SAUDE_LIQUIDADA)), saude.isEmpty() ? null : saudePaga, totalComSaude.signum() > 0 ? FinancasLocalidade.percentual(saudeComTotal, totalComSaude) : null, saude.isEmpty() || populacao == null || populacao == 0L ? null : saudePaga.divide(BigDecimal.valueOf(populacao), 2, RoundingMode.HALF_UP), populacao, saude.size(), municipiosTotal, parcelas, receita, origem, transferencias, saudeComTransf.signum() > 0 ? FinancasLocalidade.percentual(transfComSaude, saudeComTransf) : null, blocos));
        }
        return exercicios;
    }

    private static BigDecimal soma(Collection<Linha> linhas) {
        return linhas.stream().map(Linha::valor).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal somaDeVarios(Map<String, Map<Integer, Linha>> doPeriodo, String ... codigos) {
        BigDecimal total = null;
        for (String c : codigos) {
            BigDecimal v = FinancasLocalidade.somaOuNulo(doPeriodo.get(c));
            if (v == null) continue;
            total = total == null ? v : total.add(v);
        }
        return total;
    }

    private static BigDecimal somaOuNulo(Map<Integer, Linha> linhas) {
        return linhas == null || linhas.isEmpty() ? null : FinancasLocalidade.soma(linhas.values());
    }

    private static BigDecimal percentual(BigDecimal parte, BigDecimal todo) {
        if (todo == null || todo.signum() == 0) {
            return null;
        }
        return parte.multiply(BigDecimal.valueOf(100L)).divide(todo, 2, RoundingMode.HALF_UP);
    }

    static {
        ArrayList<String> todos = new ArrayList<String>(List.of(TOTAL_PAGO, SAUDE_PAGA, SAUDE_EMPENHADA, SAUDE_LIQUIDADA, RECEITA_CORRENTE, RECEITA_CAPITAL, SUS_UNIAO, SUS_UNIAO_CAPITAL, SUS_ESTADO));
        todos.addAll(SUBFUNCOES);
        todos.addAll(BLOCOS_UNIAO);
        INDICADORES = List.copyOf(todos);
    }

    public record Linha(String indicador, int localidade, String periodo, BigDecimal valor, Long populacao) {
    }

    public record Parcela(String codigo, String nome, BigDecimal valor, BigDecimal percentual) {
    }

    public record Exercicio(String exercicio, BigDecimal despesaTotal, BigDecimal saudeEmpenhada, BigDecimal saudeLiquidada, BigDecimal saudePaga, BigDecimal percentualSaude, BigDecimal saudePorHabitante, Long populacao, int municipiosComDado, int municipiosTotal, List<Parcela> subfuncoes, BigDecimal receitaTotal, List<Parcela> origem, BigDecimal transferenciasSus, BigDecimal coberturaSus, List<Parcela> blocosUniao) {
    }

    public record Financas(boolean disponivel, String motivo, List<Exercicio> exercicios, String fonte, Instant ultimaAtualizacao, String observacao) {
    }
}

