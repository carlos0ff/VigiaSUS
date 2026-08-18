package com.saude.vigisus.service;

import com.saude.vigisus.client.cnes.BnafarResponse.BnafarItem;
import com.saude.vigisus.client.cnes.CnesResponse;
import com.saude.vigisus.client.tcu.TcuResponse;
import com.saude.vigisus.client.transparencia.TransparenciaItem;
import com.saude.vigisus.domain.Alerta;
import com.saude.vigisus.domain.Estabelecimento;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Componente de detecção de irregularidades em estabelecimentos de saúde.
 *
 * <p>Aplica um conjunto de regras heurísticas sobre dados do CNES, BNAFAR/HORUS,
 * Portal da Transparência e TCU para gerar alertas classificados por severidade.</p>
 *
 * <p>Regras implementadas:</p>
 * <ul>
 *   <li>{@link #detectarSancoesTcu} — CNPJ com inidoneidade no TCU (alto)</li>
 *   <li>{@link #detectarGastosPublicosElevados} — repasse federal acima do limiar por tipo de unidade (médio)</li>
 *   <li>{@link #detectarTipoIncompativelComEstoque} — tipo de unidade sem farmácia com estoque (alto)</li>
 *   <li>{@link #detectarSusInativoComEstoqueSus} — unidade não-SUS com estoque vinculado ao SUS (alto)</li>
 *   <li>{@link #detectarDadosDesatualizados} — cadastro CNES com mais de 1 ano sem atualização (médio)</li>
 *   <li>{@link #detectarEstoqueSemPrograma} — itens sem programa de saúde declarado (baixo)</li>
 *   <li>{@link #detectarEstoqueExcessivo} — volume de estoque acima do esperado para o tipo (médio)</li>
 * </ul>
 */
@Component
public class AlertaDetector {

    /** Códigos de tipo de unidade CNES que possuem dispensação de medicamentos. */
    private static final Set<Integer> TIPOS_COM_FARMACIA = Set.of(1, 2, 4, 5, 7, 15, 20, 39, 43, 71, 76);

    /** Número de dias sem atualização no CNES a partir do qual o cadastro é considerado desatualizado. */
    private static final long DIAS_SEM_ATUALIZACAO = 365;

    /**
     * Executa todas as regras de detecção e retorna a lista consolidada de alertas.
     *
     * @param est      entidade do estabelecimento persistida no PostgreSQL
     * @param cnes     dados cadastrais obtidos da API CNES
     * @param estoque  itens de estoque obtidos do BNAFAR/HORUS
     * @param despesas despesas federais obtidas do Portal da Transparência
     * @param tcuOpt   resultado da consulta ao TCU; vazio se a API estava indisponível
     * @return lista de alertas detectados (pode ser vazia)
     */
    public List<Alerta> detectar(
            Estabelecimento est,
            CnesResponse cnes,
            List<BnafarItem> estoque,
            List<TransparenciaItem> despesas,
            Optional<TcuResponse> tcuOpt) {

        List<Alerta> alertas = new ArrayList<>();

        detectarSancoesTcu(est, tcuOpt, alertas);
        detectarGastosPublicosElevados(est, cnes, despesas, alertas);
        detectarTipoIncompativelComEstoque(est, cnes, estoque, alertas);
        detectarSusInativoComEstoqueSus(est, cnes, estoque, alertas);
        detectarDadosDesatualizados(est, cnes, alertas);
        detectarEstoqueSemPrograma(est, estoque, alertas);
        detectarEstoqueExcessivo(est, cnes, estoque, alertas);

        return alertas;
    }

    /**
     * Gera alerta alto se o CNPJ do estabelecimento consta como inidôneo no TCU.
     */
    private void detectarSancoesTcu(
            Estabelecimento est, Optional<TcuResponse> tcuOpt, List<Alerta> alertas) {

        tcuOpt.ifPresent(tcu -> {
            if (!tcu.inidoneidade()) return;
            int total = tcu.ocorrencias() != null ? tcu.ocorrencias().size() : 1;
            String detalhe = tcu.ocorrencias() != null && !tcu.ocorrencias().isEmpty()
                    ? tcu.ocorrencias().stream()
                        .map(o -> o.tipo() + ": " + o.descricao())
                        .reduce((a, b) -> a + " | " + b)
                        .orElse("Inidoneidade registrada no TCU.")
                    : "CNPJ consta como inidôneo no cadastro de fornecedores do TCU (APF).";

            alertas.add(Alerta.builder()
                    .estabelecimento(est)
                    .severidade("alto")
                    .tipo("CNPJ_SANCIONADO_TCU")
                    .titulo("CNPJ sancionado pelo TCU — inidoneidade registrada")
                    .detalhe(String.format(
                            "%d ocorrência(s) registrada(s) no TCU: %s",
                            total, detalhe))
                    .criadoEm(Instant.now())
                    .build());
        });
    }

    /**
     * Gera alerta médio se o total de repasses federais supera o limiar calibrado por tipo de unidade.
     *
     * <p>Os limiares são baseados em valores típicos observados por porte de unidade
     * (ver {@link #limiteGastoPorTipo}).</p>
     */
    private void detectarGastosPublicosElevados(
            Estabelecimento est, CnesResponse cnes,
            List<TransparenciaItem> despesas, List<Alerta> alertas) {

        if (despesas.isEmpty()) return;

        double totalPago = despesas.stream()
                .mapToDouble(d -> d.valorPago() != null ? d.valorPago() : 0.0)
                .sum();

        int tipo = cnes.codigo_tipo_unidade() != null ? cnes.codigo_tipo_unidade() : 0;
        double limiteAmostra = limiteGastoPorTipo(tipo);

        if (totalPago > limiteAmostra) {
            alertas.add(Alerta.builder()
                    .estabelecimento(est)
                    .severidade("medio")
                    .tipo("GASTOS_PUBLICOS_ELEVADOS")
                    .titulo("Volume de repasses federais acima do esperado para o tipo de unidade")
                    .detalhe(String.format(
                            "Total de R$ %,.2f identificado nas %d despesas mais recentes do Portal da Transparência " +
                            "(favorecido pelo CNPJ). Para unidades do tipo %d, o limiar de atenção é R$ %,.2f. " +
                            "Verifique se os repasses condizem com o porte e capacidade declarados no CNES.",
                            totalPago, despesas.size(), tipo, limiteAmostra))
                    .valorEstimado(String.format("R$ %,.2f", totalPago))
                    .criadoEm(Instant.now())
                    .build());
        }
    }

    /**
     * Gera alerta alto se o tipo de unidade não está na whitelist {@link #TIPOS_COM_FARMACIA}
     * mas possui itens no BNAFAR/HORUS.
     */
    private void detectarTipoIncompativelComEstoque(
            Estabelecimento est, CnesResponse cnes,
            List<BnafarItem> estoque, List<Alerta> alertas) {

        if (estoque.isEmpty()) return;
        int tipo = cnes.codigo_tipo_unidade() != null ? cnes.codigo_tipo_unidade() : 0;
        if (tipo != 0 && !TIPOS_COM_FARMACIA.contains(tipo)) {
            alertas.add(Alerta.builder()
                    .estabelecimento(est)
                    .severidade("alto")
                    .tipo("TIPO_SEM_FARMACIA")
                    .titulo("Tipo de unidade incompatível com estoque de medicamentos")
                    .detalhe(String.format(
                            "Unidade do tipo %d (código) possui %d registros de estoque no BNAFAR-HORUS. " +
                            "Este tipo de unidade geralmente não faz dispensação de medicamentos.",
                            tipo, estoque.size()))
                    .criadoEm(Instant.now())
                    .build());
        }
    }

    /**
     * Gera alerta alto se a unidade não declara atendimento SUS ambulatorial mas possui
     * estoque registrado nos sistemas BNAFAR ou HORUS, que são exclusivos do SUS.
     */
    private void detectarSusInativoComEstoqueSus(
            Estabelecimento est, CnesResponse cnes,
            List<BnafarItem> estoque, List<Alerta> alertas) {

        if (estoque.isEmpty()) return;
        String sus = cnes.estabelecimento_faz_atendimento_ambulatorial_sus();
        if (sus == null) return;

        boolean naoAtendeSus = !sus.equalsIgnoreCase("SIM") && !sus.equalsIgnoreCase("1");
        boolean temEstoqueSus = estoque.stream()
                .anyMatch(i -> i.sigla_sistema_origem() != null &&
                        (i.sigla_sistema_origem().contains("BNAFAR") ||
                         i.sigla_sistema_origem().contains("HORUS")));

        if (naoAtendeSus && temEstoqueSus) {
            alertas.add(Alerta.builder()
                    .estabelecimento(est)
                    .severidade("alto")
                    .tipo("SUS_INATIVO_COM_ESTOQUE")
                    .titulo("Unidade sem atendimento SUS com estoque do SUS")
                    .detalhe(String.format(
                            "Estabelecimento declarado como '%s' para atendimento SUS ambulatorial, " +
                            "mas possui %d itens de estoque vinculados ao BNAFAR/HORUS (sistema de dispensação SUS).",
                            sus, estoque.size()))
                    .criadoEm(Instant.now())
                    .build());
        }
    }

    /**
     * Gera alerta médio se o campo {@code data_atualizacao} do CNES indica mais de
     * {@link #DIAS_SEM_ATUALIZACAO} dias sem registro.
     *
     * <p>Aceita os formatos {@code yyyy-MM-dd}, {@code dd/MM/yyyy} e {@code yyyyMMdd}.</p>
     */
    private void detectarDadosDesatualizados(
            Estabelecimento est, CnesResponse cnes, List<Alerta> alertas) {

        String dataStr = cnes.data_atualizacao();
        if (dataStr == null || dataStr.isBlank()) return;

        try {
            LocalDate dataAtual = parseData(dataStr);
            long diasDesde = java.time.temporal.ChronoUnit.DAYS.between(dataAtual, LocalDate.now());
            if (diasDesde > DIAS_SEM_ATUALIZACAO) {
                alertas.add(Alerta.builder()
                        .estabelecimento(est)
                        .severidade("medio")
                        .tipo("DADOS_DESATUALIZADOS")
                        .titulo("Cadastro CNES desatualizado há mais de 1 ano")
                        .detalhe(String.format(
                                "Última atualização registrada no CNES: %s (%d dias atrás). " +
                                "Dados desatualizados podem mascarar irregularidades ou encerramento de atividades.",
                                dataStr, diasDesde))
                        .criadoEm(Instant.now())
                        .build());
            }
        } catch (DateTimeParseException ignored) {
        }
    }

    /**
     * Gera alerta baixo se 3 ou mais itens de estoque não possuem programa de saúde associado,
     * o que pode indicar dispensação irregular ou falha de registro.
     */
    private void detectarEstoqueSemPrograma(
            Estabelecimento est, List<BnafarItem> estoque, List<Alerta> alertas) {

        long semPrograma = estoque.stream()
                .filter(i -> i.sigla_programa_saude() == null || i.sigla_programa_saude().isBlank())
                .count();

        if (semPrograma >= 3) {
            alertas.add(Alerta.builder()
                    .estabelecimento(est)
                    .severidade("baixo")
                    .tipo("ESTOQUE_SEM_PROGRAMA")
                    .titulo("Medicamentos sem programa de saúde declarado")
                    .detalhe(String.format(
                            "%d item(s) de estoque no BNAFAR-HORUS não possuem programa de saúde associado. " +
                            "Pode indicar dispensação irregular ou falha no registro.",
                            semPrograma))
                    .criadoEm(Instant.now())
                    .build());
        }
    }

    /**
     * Gera alerta médio se o total de unidades em estoque supera o limiar para o tipo de unidade.
     *
     * <p>Os limiares por tipo de unidade estão definidos em {@link #limiteEstoquePorTipo}.</p>
     */
    private void detectarEstoqueExcessivo(
            Estabelecimento est, CnesResponse cnes,
            List<BnafarItem> estoque, List<Alerta> alertas) {

        if (estoque.isEmpty()) return;

        long totalUnidades = estoque.stream()
                .mapToLong(i -> i.quantidade_estoque() != null ? i.quantidade_estoque() : 0)
                .sum();

        int tipo = cnes.codigo_tipo_unidade() != null ? cnes.codigo_tipo_unidade() : 0;
        long limite = limiteEstoquePorTipo(tipo);

        if (totalUnidades > limite) {
            alertas.add(Alerta.builder()
                    .estabelecimento(est)
                    .severidade("medio")
                    .tipo("ESTOQUE_EXCESSIVO")
                    .titulo("Volume de estoque acima do esperado para o tipo de unidade")
                    .detalhe(String.format(
                            "Total de %,d unidades em estoque. Para unidades do tipo %d, " +
                            "o limite esperado é de %,d unidades. Pode indicar acúmulo irregular ou desvio.",
                            totalUnidades, tipo, limite))
                    .valorEstimado(String.format("%,d unidades", totalUnidades))
                    .criadoEm(Instant.now())
                    .build());
        }
    }

    /**
     * Retorna o limiar de gasto federal (em reais) considerado atípico para um dado tipo de unidade CNES.
     *
     * @param tipo código do tipo de unidade CNES
     * @return valor de referência em reais
     */
    private double limiteGastoPorTipo(int tipo) {
        return switch (tipo) {
            case 5, 7  -> 50_000_000.0;  // hospital geral / especializado
            case 15, 20, 39 -> 20_000_000.0; // unidade mista / pronto socorro / UPA
            case 2  -> 5_000_000.0;  // UBS
            case 1  -> 2_000_000.0;  // posto de saúde
            default -> 10_000_000.0;
        };
    }

    /**
     * Retorna o limite de unidades em estoque considerado atípico para um dado tipo de unidade CNES.
     *
     * @param tipo código do tipo de unidade CNES
     * @return quantidade máxima esperada de unidades em estoque
     */
    private long limiteEstoquePorTipo(int tipo) {
        return switch (tipo) {
            case 5, 7  -> 100_000L;
            case 15, 20, 39 -> 50_000L;
            case 2  -> 20_000L;
            case 1  -> 10_000L;
            case 71 -> 15_000L;
            default -> 5_000L;
        };
    }

    /**
     * Tenta converter uma string de data nos formatos usados pelo CNES para {@link LocalDate}.
     *
     * <p>Formatos tentados em ordem: {@code yyyy-MM-dd}, {@code dd/MM/yyyy}, {@code yyyyMMdd}.</p>
     *
     * @param data string de data a ser convertida
     * @return data convertida
     * @throws DateTimeParseException se nenhum dos formatos reconhecer a string
     */
    private LocalDate parseData(String data) {
        for (DateTimeFormatter fmt : List.of(
                DateTimeFormatter.ofPattern("yyyy-MM-dd"),
                DateTimeFormatter.ofPattern("dd/MM/yyyy"),
                DateTimeFormatter.ofPattern("yyyyMMdd"))) {
            try {
                return LocalDate.parse(data.trim(), fmt);
            } catch (DateTimeParseException ignored) {}
        }
        throw new DateTimeParseException("Formato desconhecido", data, 0);
    }
}
