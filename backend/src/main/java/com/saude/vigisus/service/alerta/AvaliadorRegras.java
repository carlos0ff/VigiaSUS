package com.saude.vigisus.service.alerta;

import com.saude.vigisus.domain.alerta.*;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.fonte.StatusFonte;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.SituacaoValor;
import com.saude.vigisus.domain.indicador.TaxaPerCapita;
import com.saude.vigisus.domain.indicador.ValorIndicador;
import com.saude.vigisus.repository.alerta.AlertaMonitoramentoRepository;
import com.saude.vigisus.repository.alerta.RegraAlertaRepository;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.ValorIndicadorRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Motor que aplica as {@link RegraAlerta} e grava os sinais encontrados.
 *
 * <p>Os alertas produzidos aqui são <strong>indicações para investigação</strong>.
 * A plataforma compara números publicados; ela não distingue uma mudança real do
 * fenômeno de uma mudança no critério de registro, de uma correção retroativa da
 * fonte ou de atraso de notificação. Essa distinção é trabalho humano, e os
 * textos gerados dizem isso explicitamente.</p>
 *
 * <p>Três salvaguardas evitam que a lista de alertas vire ruído:</p>
 *
 * <ul>
 *   <li><strong>Corte de população.</strong> Em municípios pequenos, poucos casos
 *       a mais produzem variações percentuais enormes. Sem o corte, a lista é
 *       dominada por eles.</li>
 *   <li><strong>Dados preliminares de fora.</strong> Séries recentes sobem
 *       incompletas; a "queda" que mostram costuma ser atraso de registro.</li>
 *   <li><strong>Deduplicação por chave.</strong> Reavaliar as regras não pode
 *       recriar o mesmo achado.</li>
 * </ul>
 */
@Service
public class AvaliadorRegras {

    private static final Logger log = LoggerFactory.getLogger(AvaliadorRegras.class);

    /**
     * Teto de alertas gravados por regra em uma rodada.
     *
     * <p>Um limiar mal calibrado selecionaria os 5.570 municípios de uma vez. O
     * teto transforma esse erro de configuração em um aviso no log, em vez de
     * milhares de linhas que alguém terá de limpar à mão.</p>
     */
    private static final int MAX_ALERTAS_POR_REGRA = 500;

    private static final int ESCALA_VARIACAO = 2;

    private final RegraAlertaRepository regraRepository;
    private final AlertaMonitoramentoRepository alertaRepository;
    private final ValorIndicadorRepository valorRepository;
    private final LocalidadeRepository localidadeRepository;

    /**
     * @param regraRepository      regras configuradas
     * @param alertaRepository     alertas já gerados
     * @param valorRepository      valores dos indicadores
     * @param localidadeRepository base territorial, para nome e população
     */
    public AvaliadorRegras(RegraAlertaRepository regraRepository,
                           AlertaMonitoramentoRepository alertaRepository,
                           ValorIndicadorRepository valorRepository,
                           LocalidadeRepository localidadeRepository) {
        this.regraRepository = regraRepository;
        this.alertaRepository = alertaRepository;
        this.valorRepository = valorRepository;
        this.localidadeRepository = localidadeRepository;
    }

    /**
     * Avalia todas as regras habilitadas.
     *
     * @return totais consolidados da rodada
     */
    @Transactional
    public ResultadoAvaliacao avaliarTodas() {
        List<RegraAlerta> regras = regraRepository.findByAtivaTrueOrderByNomeAsc();
        Set<String> existentes = new HashSet<>(alertaRepository.chavesExistentes());
        Map<Integer, Localidade> localidades = localidades();

        ResultadoAvaliacao total = ResultadoAvaliacao.vazio();
        for (RegraAlerta regra : regras) {
            total = total.mais(avaliar(regra, existentes, localidades));
        }

        log.info("Avaliação concluída: {} regras, {} alertas novos, {} repetidos",
                total.regrasAvaliadas(), total.alertasNovos(), total.alertasRepetidos());
        return total;
    }

    /**
     * Avalia uma única regra.
     *
     * @param regra regra a aplicar
     * @return totais da avaliação
     */
    @Transactional
    public ResultadoAvaliacao avaliarUma(RegraAlerta regra) {
        return avaliar(regra,
                new HashSet<>(alertaRepository.chavesExistentes()),
                localidades());
    }

    /** Encaminha a regra ao avaliador do seu tipo. */
    private ResultadoAvaliacao avaliar(RegraAlerta regra, Set<String> existentes,
                                       Map<Integer, Localidade> localidades) {
        try {
            return switch (regra.getTipo()) {
                case VARIACAO_PERCENTUAL -> avaliarVariacao(regra, existentes, localidades);
                case LIMIAR_ABSOLUTO -> avaliarLimiar(regra, existentes, localidades);
                case RAZAO_ENTRE_INDICADORES -> avaliarRazao(regra, existentes, localidades);
                case DESVIO_DOS_PARES -> avaliarDesvioDosPares(regra, existentes, localidades);
                case FALHA_INGESTAO -> avaliarFalhaIngestao(regra, existentes);
                case DADOS_DESATUALIZADOS -> avaliarAtraso(regra, existentes);
            };
        } catch (Exception e) {
            // Uma regra mal configurada não pode impedir a avaliação das demais.
            log.warn("Regra {} falhou na avaliação: {}", regra.getCodigo(), e.toString());
            return new ResultadoAvaliacao(1, 0, 0, 0);
        }
    }

    // ─── Regras sobre valores de indicador ──────────────────────────────────

    /**
     * Compara o período mais recente de cada localidade com o anterior.
     *
     * <p>Usa os dois últimos períodos <em>daquela localidade</em>, não os dois
     * últimos da série inteira: fontes territoriais publicam com defasagens
     * diferentes por município, e fixar o período globalmente compararia um dado
     * novo de um lugar com a ausência de dado de outro.</p>
     */
    private ResultadoAvaliacao avaliarVariacao(RegraAlerta regra, Set<String> existentes,
                                               Map<Integer, Localidade> localidades) {
        Indicador indicador = exigirIndicador(regra);
        Map<Integer, List<ValorIndicador>> porLocalidade = valoresPorLocalidade(regra, indicador);

        List<AlertaMonitoramento> novos = new ArrayList<>();
        int repetidos = 0;
        int avaliadas = 0;

        for (Map.Entry<Integer, List<ValorIndicador>> entrada : porLocalidade.entrySet()) {
            List<ValorIndicador> serie = entrada.getValue();
            if (serie.size() < 2) continue;

            ValorIndicador atual = serie.get(serie.size() - 1);
            ValorIndicador anterior = serie.get(serie.size() - 2);

            Localidade localidade = localidades.get(entrada.getKey());
            if (!passaNoCorteDePopulacao(regra, localidade)) continue;

            BigDecimal valorAtual = valorDeAvaliacao(regra, atual);
            BigDecimal valorAnterior = valorDeAvaliacao(regra, anterior);
            if (valorAtual == null || valorAnterior == null) continue;

            avaliadas++;

            BigDecimal variacao = variacaoPercentual(valorAtual, valorAnterior);
            if (variacao == null || !dispara(regra, variacao)) continue;

            String chave = chave(regra, entrada.getKey(), atual.getPeriodo());
            if (!existentes.add(chave)) {
                repetidos++;
                continue;
            }
            if (novos.size() >= MAX_ALERTAS_POR_REGRA) {
                log.warn("Regra {} atingiu o teto de {} alertas por rodada; revise o limiar.",
                        regra.getCodigo(), MAX_ALERTAS_POR_REGRA);
                break;
            }

            novos.add(montarAlertaDeVariacao(
                    regra, indicador, localidade, entrada.getKey(),
                    atual, anterior, valorAtual, valorAnterior, variacao, chave));
        }

        alertaRepository.saveAll(novos);
        return new ResultadoAvaliacao(1, novos.size(), repetidos, avaliadas);
    }

    /** Compara o valor mais recente de cada localidade com um limiar fixo. */
    private ResultadoAvaliacao avaliarLimiar(RegraAlerta regra, Set<String> existentes,
                                             Map<Integer, Localidade> localidades) {
        Indicador indicador = exigirIndicador(regra);
        Map<Integer, List<ValorIndicador>> porLocalidade = valoresPorLocalidade(regra, indicador);

        List<AlertaMonitoramento> novos = new ArrayList<>();
        int repetidos = 0;
        int avaliadas = 0;

        for (Map.Entry<Integer, List<ValorIndicador>> entrada : porLocalidade.entrySet()) {
            List<ValorIndicador> serie = entrada.getValue();
            if (serie.isEmpty()) continue;

            ValorIndicador atual = serie.get(serie.size() - 1);
            Localidade localidade = localidades.get(entrada.getKey());
            if (!passaNoCorteDePopulacao(regra, localidade)) continue;

            BigDecimal valor = valorDeAvaliacao(regra, atual);
            if (valor == null) continue;

            avaliadas++;
            if (!dispara(regra, valor)) continue;

            String chave = chave(regra, entrada.getKey(), atual.getPeriodo());
            if (!existentes.add(chave)) {
                repetidos++;
                continue;
            }
            if (novos.size() >= MAX_ALERTAS_POR_REGRA) {
                log.warn("Regra {} atingiu o teto de {} alertas por rodada; revise o limiar.",
                        regra.getCodigo(), MAX_ALERTAS_POR_REGRA);
                break;
            }

            novos.add(montarAlertaDeLimiar(
                    regra, indicador, localidade, entrada.getKey(), atual, valor, chave));
        }

        alertaRepository.saveAll(novos);
        return new ResultadoAvaliacao(1, novos.size(), repetidos, avaliadas);
    }

    /**
     * Compara dois indicadores da mesma localidade no mesmo período.
     *
     * <p>É o cruzamento básico de auditoria: o que entrou contra o que foi
     * aplicado, o que foi reservado contra o que foi entregue. O valor
     * observado é o numerador como percentual do denominador.</p>
     */
    private ResultadoAvaliacao avaliarRazao(RegraAlerta regra, Set<String> existentes,
                                            Map<Integer, Localidade> localidades) {
        Indicador numerador = exigirIndicador(regra);
        Indicador denominador = regra.getIndicadorComparacao();
        if (denominador == null) {
            throw new IllegalStateException("Regra " + regra.getCodigo() + " de razão sem indicador de comparação.");
        }
        Map<Integer, List<ValorIndicador>> numeradores = valoresPorLocalidade(regra, numerador);
        Map<Integer, List<ValorIndicador>> denominadores = valoresPorLocalidade(regra, denominador);

        List<AlertaMonitoramento> novos = new ArrayList<>();
        int repetidos = 0;
        int avaliadas = 0;

        for (Map.Entry<Integer, List<ValorIndicador>> entrada : numeradores.entrySet()) {
            List<ValorIndicador> serie = entrada.getValue();
            if (serie.isEmpty()) continue;
            ValorIndicador atual = serie.get(serie.size() - 1);

            // Só compara valores do mesmo período: misturar exercícios criaria achado falso.
            ValorIndicador base = denominadores.getOrDefault(entrada.getKey(), List.of()).stream()
                    .filter(v -> v.getPeriodo().equals(atual.getPeriodo())).findFirst().orElse(null);
            if (base == null || base.getValor().signum() <= 0) continue;

            Localidade localidade = localidades.get(entrada.getKey());
            if (!passaNoCorteDePopulacao(regra, localidade)) continue;

            BigDecimal razao = atual.getValor().multiply(BigDecimal.valueOf(100))
                    .divide(base.getValor(), ESCALA_VARIACAO, RoundingMode.HALF_UP);
            avaliadas++;
            if (!dispara(regra, razao)) continue;

            String chave = chave(regra, entrada.getKey(), atual.getPeriodo());
            if (!existentes.add(chave)) {
                repetidos++;
                continue;
            }
            if (novos.size() >= MAX_ALERTAS_POR_REGRA) {
                log.warn("Regra {} atingiu o teto de {} alertas por rodada; revise o limiar.",
                        regra.getCodigo(), MAX_ALERTAS_POR_REGRA);
                break;
            }

            String nome = nomeDe(localidade, entrada.getKey());
            novos.add(montarAlertaDeAnalise(regra, numerador, localidade, entrada.getKey(), atual, razao,
                    base.getValor(), chave,
                    String.format("%s: %s equivale a %s%% de %s", nome, numerador.getNome(), formatar(razao),
                            denominador.getNome()),
                    String.format("Em %s, %s declarou %s em \"%s\" e %s em \"%s\": o primeiro equivale a %s%% do "
                                    + "segundo. A regra \"%s\" sinaliza razões %s %s%%. Os dois valores são declarados "
                                    + "pelo próprio município. Este é um sinal para investigação, não a confirmação "
                                    + "de um evento.",
                            atual.getPeriodo(), nome, formatar(atual.getValor()), numerador.getNome(),
                            formatar(base.getValor()), denominador.getNome(), formatar(razao), regra.getNome(),
                            regra.getComparador().getRotulo(), formatarLimiar(regra.getLimiar()))));
        }

        alertaRepository.saveAll(novos);
        return new ResultadoAvaliacao(1, novos.size(), repetidos, avaliadas);
    }

    /**
     * Mede quanto cada município se afasta dos municípios do mesmo estado.
     *
     * <p>O valor observado é o número de desvios robustos em relação à mediana
     * do estado, no período mais recente do indicador — ver {@link AnalisePares}.</p>
     */
    private ResultadoAvaliacao avaliarDesvioDosPares(RegraAlerta regra, Set<String> existentes,
                                                     Map<Integer, Localidade> localidades) {
        Indicador indicador = exigirIndicador(regra);
        List<ValorIndicador> valores = valorRepository.findByIndicador(indicador).stream()
                .filter(v -> regra.isIncluirPreliminares() || !ehPreliminar(v)).toList();
        String periodo = valores.stream().map(ValorIndicador::getPeriodo).max(String::compareTo).orElse(null);
        if (periodo == null) return new ResultadoAvaliacao(1, 0, 0, 0);

        // Valor de comparação de cada município, agrupado por UF.
        Map<String, Map<ValorIndicador, BigDecimal>> porUf = new HashMap<>();
        for (ValorIndicador v : valores) {
            if (!v.getPeriodo().equals(periodo)) continue;
            Localidade localidade = localidades.get(v.getCodigoLocalidade());
            if (localidade == null || localidade.getSiglaUf() == null) continue;
            if (regra.getSiglaUf() != null && !regra.getSiglaUf().equals(localidade.getSiglaUf())) continue;
            if (!passaNoCorteDePopulacao(regra, localidade)) continue;
            BigDecimal comparado = valorDeAvaliacao(regra, v);
            if (comparado == null) continue;
            porUf.computeIfAbsent(localidade.getSiglaUf(), k -> new LinkedHashMap<>()).put(v, comparado);
        }

        List<AlertaMonitoramento> novos = new ArrayList<>();
        int repetidos = 0;
        int avaliadas = 0;

        externo:
        for (Map.Entry<String, Map<ValorIndicador, BigDecimal>> uf : porUf.entrySet()) {
            AnalisePares.Referencia referencia = AnalisePares.referencia(uf.getValue().values());
            if (referencia == null) continue; // poucos pares: não há o que chamar de típico

            for (Map.Entry<ValorIndicador, BigDecimal> e : uf.getValue().entrySet()) {
                BigDecimal desvio = AnalisePares.desvio(e.getValue(), referencia);
                avaliadas++;
                if (!dispara(regra, desvio)) continue;

                ValorIndicador atual = e.getKey();
                String chave = chave(regra, atual.getCodigoLocalidade(), atual.getPeriodo());
                if (!existentes.add(chave)) {
                    repetidos++;
                    continue;
                }
                if (novos.size() >= MAX_ALERTAS_POR_REGRA) {
                    log.warn("Regra {} atingiu o teto de {} alertas por rodada; revise o limiar.",
                            regra.getCodigo(), MAX_ALERTAS_POR_REGRA);
                    break externo;
                }

                Localidade localidade = localidades.get(atual.getCodigoLocalidade());
                String nome = nomeDe(localidade, atual.getCodigoLocalidade());
                String unidade = unidadeDe(regra, indicador);
                novos.add(montarAlertaDeAnalise(regra, indicador, localidade, atual.getCodigoLocalidade(), atual,
                        e.getValue(), referencia.mediana(), chave,
                        String.format("%s: %s %s da mediana de %s", nome, indicador.getNome(),
                                desvio.signum() > 0 ? "muito acima" : "muito abaixo", uf.getKey()),
                        String.format("Em %s, %s registrou %s (%s) em \"%s\". A mediana dos %d municípios "
                                        + "comparados em %s é %s: o valor está a %s desvios robustos dela. A regra "
                                        + "\"%s\" sinaliza distâncias %s %s desvios. Valor fora do padrão não é "
                                        + "irregularidade por si só — pode ser um hospital regional, um erro de "
                                        + "classificação ou uma despesa pontual. É um sinal para investigação.",
                                atual.getPeriodo(), nome, formatar(e.getValue()), unidade, indicador.getNome(),
                                referencia.tamanho(), uf.getKey(), formatar(referencia.mediana()), formatar(desvio),
                                regra.getNome(), regra.getComparador().getRotulo(),
                                formatarLimiar(regra.getLimiar()))));
            }
        }

        alertaRepository.saveAll(novos);
        return new ResultadoAvaliacao(1, novos.size(), repetidos, avaliadas);
    }

    /** Alerta das regras de razão e de comparação com pares. */
    private AlertaMonitoramento montarAlertaDeAnalise(
            RegraAlerta regra, Indicador indicador, Localidade localidade, Integer codigoLocalidade,
            ValorIndicador atual, BigDecimal observado, BigDecimal comparacao, String chave,
            String titulo, String detalhe) {
        boolean preliminar = ehPreliminar(atual);
        Instant agora = Instant.now();
        return AlertaMonitoramento.builder()
                .regra(regra)
                .chaveDeduplicacao(chave)
                .severidade(regra.getSeveridade())
                .situacao(SituacaoAlerta.ABERTO)
                .titulo(titulo.length() > 250 ? titulo.substring(0, 250) : titulo)
                .detalhe(detalhe + (preliminar
                        ? " Atenção: o valor é preliminar e ainda pode ser revisado pela fonte." : ""))
                .codigoIndicador(indicador.getCodigo())
                .codigoFonte(indicador.getFonte().getCodigo())
                .codigoLocalidade(codigoLocalidade)
                .nomeLocalidade(nomeDe(localidade, codigoLocalidade))
                .siglaUf(localidade != null ? localidade.getSiglaUf() : null)
                .periodo(atual.getPeriodo())
                .valorObservado(observado)
                .valorComparacao(comparacao)
                .baseadoEmPreliminar(preliminar)
                .criadoEm(agora)
                .atualizadoEm(agora)
                .build();
    }

    // ─── Regras sobre a saúde da ingestão ───────────────────────────────────

    /** Sinaliza fonte cuja última execução terminou em erro. */
    private ResultadoAvaliacao avaliarFalhaIngestao(RegraAlerta regra, Set<String> existentes) {
        FonteDados fonte = exigirFonte(regra);
        if (fonte.getStatus() != StatusFonte.COM_FALHA) {
            return new ResultadoAvaliacao(1, 0, 0, 0);
        }

        // A chave inclui a última sincronização bem-sucedida: enquanto a fonte
        // seguir quebrada ela não muda, e o alerta não se repete a cada rodada.
        String chave = chave(regra, fonte.getCodigo(), marcoDe(fonte.getUltimaSincronizacao()));
        if (!existentes.add(chave)) {
            return new ResultadoAvaliacao(1, 0, 1, 0);
        }

        Instant agora = Instant.now();
        alertaRepository.save(AlertaMonitoramento.builder()
                .regra(regra)
                .chaveDeduplicacao(chave)
                .severidade(regra.getSeveridade())
                .situacao(SituacaoAlerta.ABERTO)
                .titulo("Falha na atualização de " + fonte.getNome())
                .detalhe(String.format(
                        "A última tentativa de ingestão da fonte %s (%s) terminou em erro: %s "
                        + "Enquanto a falha persistir, os indicadores derivados desta base "
                        + "continuam exibindo os valores da última importação bem-sucedida.",
                        fonte.getNome(), fonte.getOrgao(),
                        fonte.getUltimaMensagemErro() != null
                                ? fonte.getUltimaMensagemErro()
                                : "sem mensagem registrada."))
                .codigoFonte(fonte.getCodigo())
                .baseadoEmPreliminar(false)
                .criadoEm(agora)
                .atualizadoEm(agora)
                .build());

        return new ResultadoAvaliacao(1, 1, 0, 0);
    }

    /** Sinaliza fonte sem sincronização bem-sucedida há mais dias que o limiar. */
    private ResultadoAvaliacao avaliarAtraso(RegraAlerta regra, Set<String> existentes) {
        FonteDados fonte = exigirFonte(regra);
        long limiteDias = regra.getLimiar().longValue();

        Instant ultima = fonte.getUltimaSincronizacao();
        if (ultima == null) {
            // Fonte nunca sincronizada não está atrasada: está pendente de
            // integração, condição já visível na Central de Fontes.
            return new ResultadoAvaliacao(1, 0, 0, 0);
        }

        long dias = Duration.between(ultima, Instant.now()).toDays();
        if (dias < limiteDias) {
            return new ResultadoAvaliacao(1, 0, 0, 0);
        }

        String chave = chave(regra, fonte.getCodigo(), marcoDe(ultima));
        if (!existentes.add(chave)) {
            return new ResultadoAvaliacao(1, 0, 1, 0);
        }

        Instant agora = Instant.now();
        alertaRepository.save(AlertaMonitoramento.builder()
                .regra(regra)
                .chaveDeduplicacao(chave)
                .severidade(regra.getSeveridade())
                .situacao(SituacaoAlerta.ABERTO)
                .titulo("Dados de " + fonte.getNome() + " sem atualização há " + dias + " dias")
                .detalhe(String.format(
                        "A fonte %s (%s) declara atualização %s, mas a última sincronização "
                        + "bem-sucedida foi há %d dias, acima do limite de %d configurado. "
                        + "Verifique se a origem publicou nova versão e se a ingestão está rodando.",
                        fonte.getNome(), fonte.getOrgao(),
                        fonte.getFrequenciaAtualizacao() != null
                                ? fonte.getFrequenciaAtualizacao().toLowerCase()
                                : "sem periodicidade declarada",
                        dias, limiteDias))
                .codigoFonte(fonte.getCodigo())
                .baseadoEmPreliminar(false)
                .criadoEm(agora)
                .atualizadoEm(agora)
                .build());

        return new ResultadoAvaliacao(1, 1, 0, 0);
    }

    // ─── Montagem dos alertas de indicador ──────────────────────────────────

    private AlertaMonitoramento montarAlertaDeVariacao(
            RegraAlerta regra, Indicador indicador, Localidade localidade, Integer codigoLocalidade,
            ValorIndicador atual, ValorIndicador anterior,
            BigDecimal valorAtual, BigDecimal valorAnterior, BigDecimal variacao, String chave) {

        String nome = nomeDe(localidade, codigoLocalidade);
        String unidade = unidadeDe(regra, indicador);
        boolean preliminar = ehPreliminar(atual) || ehPreliminar(anterior);
        Instant agora = Instant.now();

        return AlertaMonitoramento.builder()
                .regra(regra)
                .chaveDeduplicacao(chave)
                .severidade(regra.getSeveridade())
                .situacao(SituacaoAlerta.ABERTO)
                .titulo(String.format("%s: %s%s%% em %s",
                        nome,
                        variacao.signum() > 0 ? "+" : "",
                        variacao.toPlainString(),
                        indicador.getNome()))
                .detalhe(String.format(
                        "%s passou de %s para %s (%s) entre %s e %s — variação de %s%%. "
                        + "A regra \"%s\" sinaliza %s %s%%. "
                        + "Este é um sinal para investigação, não a confirmação de um evento: "
                        + "a variação pode decorrer de mudança no critério de registro, de revisão "
                        + "retroativa da fonte ou de atraso de notificação.%s",
                        indicador.getNome(),
                        formatar(valorAnterior), formatar(valorAtual), unidade,
                        anterior.getPeriodo(), atual.getPeriodo(), variacao.toPlainString(),
                        regra.getNome(),
                        regra.getComparador().getRotulo(), formatarLimiar(regra.getLimiar()),
                        preliminar
                                ? " Atenção: ao menos um dos valores comparados é preliminar e "
                                  + "ainda pode ser revisado pela fonte."
                                : ""))
                .codigoIndicador(indicador.getCodigo())
                .codigoFonte(indicador.getFonte().getCodigo())
                .codigoLocalidade(codigoLocalidade)
                .nomeLocalidade(nome)
                .siglaUf(localidade != null ? localidade.getSiglaUf() : null)
                .periodo(atual.getPeriodo())
                .periodoComparacao(anterior.getPeriodo())
                .valorObservado(valorAtual)
                .valorComparacao(valorAnterior)
                .variacaoPercentual(variacao)
                .baseadoEmPreliminar(preliminar)
                .criadoEm(agora)
                .atualizadoEm(agora)
                .build();
    }

    private AlertaMonitoramento montarAlertaDeLimiar(
            RegraAlerta regra, Indicador indicador, Localidade localidade,
            Integer codigoLocalidade, ValorIndicador atual, BigDecimal valor, String chave) {

        String nome = nomeDe(localidade, codigoLocalidade);
        String unidade = unidadeDe(regra, indicador);
        boolean preliminar = ehPreliminar(atual);
        Instant agora = Instant.now();

        return AlertaMonitoramento.builder()
                .regra(regra)
                .chaveDeduplicacao(chave)
                .severidade(regra.getSeveridade())
                .situacao(SituacaoAlerta.ABERTO)
                .titulo(String.format("%s: %s em %s está %s o limiar",
                        nome, formatar(valor), indicador.getNome(),
                        regra.getComparador() == ComparadorRegra.ABAIXO_DE ? "abaixo d" : "acima d"))
                .detalhe(String.format(
                        "%s registrou %s (%s) em %s. A regra \"%s\" sinaliza valores %s %s. "
                        + "Este é um sinal para investigação, não a confirmação de um evento.%s",
                        indicador.getNome(), formatar(valor), unidade, atual.getPeriodo(),
                        regra.getNome(),
                        regra.getComparador().getRotulo(), formatarLimiar(regra.getLimiar()),
                        preliminar
                                ? " Atenção: o valor é preliminar e ainda pode ser revisado pela fonte."
                                : ""))
                .codigoIndicador(indicador.getCodigo())
                .codigoFonte(indicador.getFonte().getCodigo())
                .codigoLocalidade(codigoLocalidade)
                .nomeLocalidade(nome)
                .siglaUf(localidade != null ? localidade.getSiglaUf() : null)
                .periodo(atual.getPeriodo())
                .valorObservado(valor)
                .baseadoEmPreliminar(preliminar)
                .criadoEm(agora)
                .atualizadoEm(agora)
                .build();
    }

    // ─── Apoio ──────────────────────────────────────────────────────────────

    /**
     * Valores do indicador agrupados por localidade e ordenados por período.
     *
     * <p>A ordenação por período funciona como texto porque os períodos são
     * gravados normalizados ({@code 2021}, {@code 2021-03}), formato em que a
     * ordem lexicográfica coincide com a cronológica.</p>
     */
    private Map<Integer, List<ValorIndicador>> valoresPorLocalidade(RegraAlerta regra, Indicador indicador) {
        return valorRepository.findByIndicador(indicador).stream()
                .filter(v -> regra.isIncluirPreliminares() || !ehPreliminar(v))
                .collect(Collectors.groupingBy(
                        ValorIndicador::getCodigoLocalidade,
                        Collectors.collectingAndThen(
                                Collectors.toList(),
                                lista -> {
                                    lista.sort(Comparator.comparing(ValorIndicador::getPeriodo));
                                    return lista;
                                })));
    }

    /** Base territorial indexada por código IBGE. */
    private Map<Integer, Localidade> localidades() {
        return localidadeRepository.findAll().stream()
                .collect(Collectors.toMap(Localidade::getCodigoIbge, Function.identity()));
    }

    /**
     * Valor a comparar, já convertido para a base pedida pela regra.
     *
     * @return o valor, ou {@code null} quando a regra pede per capita e não há
     *         denominador — comparar bruto nesse caso produziria um achado falso
     */
    private BigDecimal valorDeAvaliacao(RegraAlerta regra, ValorIndicador valor) {
        if (!regra.isUsarPerCapita()) return valor.getValor();

        return TaxaPerCapita.calcular(
                valor.getValor(),
                valor.getDenominadorPopulacional(),
                regra.getIndicador().getFatorEfetivo());
    }

    /**
     * @return variação percentual entre os dois valores, ou {@code null} quando
     *         a base é zero e a divisão não tem significado
     */
    private BigDecimal variacaoPercentual(BigDecimal atual, BigDecimal anterior) {
        if (anterior.signum() == 0) return null;

        return atual.subtract(anterior)
                .divide(anterior.abs(), 6, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100))
                .setScale(ESCALA_VARIACAO, RoundingMode.HALF_UP);
    }

    /** Aplica o comparador da regra ao valor observado. */
    private boolean dispara(RegraAlerta regra, BigDecimal observado) {
        BigDecimal limiar = regra.getLimiar();
        return switch (regra.getComparador()) {
            case ACIMA_DE -> observado.compareTo(limiar) > 0;
            case ABAIXO_DE -> observado.compareTo(limiar) < 0;
            case VARIACAO_EM_QUALQUER_DIRECAO -> observado.abs().compareTo(limiar.abs()) > 0;
        };
    }

    /** @return {@code true} se a localidade atende ao corte mínimo de população */
    private boolean passaNoCorteDePopulacao(RegraAlerta regra, Localidade localidade) {
        if (regra.getPopulacaoMinima() == null) return true;
        if (localidade == null || localidade.getPopulacao() == null) return false;
        return localidade.getPopulacao() >= regra.getPopulacaoMinima();
    }

    private boolean ehPreliminar(ValorIndicador valor) {
        return valor.getSituacao() == SituacaoValor.PRELIMINAR;
    }

    private String nomeDe(Localidade localidade, Integer codigo) {
        return localidade != null ? localidade.getNome() : String.valueOf(codigo);
    }

    private String unidadeDe(RegraAlerta regra, Indicador indicador) {
        return regra.isUsarPerCapita()
                ? indicador.getUnidadePerCapita()
                : indicador.getUnidade();
    }

    /**
     * Formata o limiar como foi configurado, sem zeros decorativos.
     *
     * <p>O limiar é persistido com quatro casas por causa da coluna; exibir
     * "abaixo de -15,0000%" numa frase explicativa só adiciona ruído.</p>
     */
    private String formatarLimiar(BigDecimal limiar) {
        return limiar.stripTrailingZeros().toPlainString();
    }

    private String formatar(BigDecimal valor) {
        return valor.setScale(valor.abs().compareTo(BigDecimal.valueOf(100)) < 0 ? 2 : 0,
                RoundingMode.HALF_UP).toPlainString();
    }

    /** Identifica o estado da ingestão na chave de deduplicação. */
    private String marcoDe(Instant ultimaSincronizacao) {
        return ultimaSincronizacao != null ? ultimaSincronizacao.toString() : "nunca";
    }

    private String chave(RegraAlerta regra, Object alvo, String periodo) {
        return regra.getCodigo() + "|" + alvo + "|" + periodo;
    }

    private Indicador exigirIndicador(RegraAlerta regra) {
        if (regra.getIndicador() == null) {
            throw new IllegalStateException(
                    "Regra " + regra.getCodigo() + " é do tipo " + regra.getTipo()
                            + " mas não aponta para nenhum indicador.");
        }
        return regra.getIndicador();
    }

    private FonteDados exigirFonte(RegraAlerta regra) {
        if (regra.getFonte() == null) {
            throw new IllegalStateException(
                    "Regra " + regra.getCodigo() + " é do tipo " + regra.getTipo()
                            + " mas não aponta para nenhuma fonte.");
        }
        return regra.getFonte();
    }
}
