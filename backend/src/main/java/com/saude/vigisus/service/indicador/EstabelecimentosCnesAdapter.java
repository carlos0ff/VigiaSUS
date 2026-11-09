package com.saude.vigisus.service.indicador;

import com.saude.vigisus.client.cnes.CnesEstabelecimentosClient;
import com.saude.vigisus.client.cnes.CnesEstabelecimentosClient.Estabelecimento;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.SituacaoValor;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import com.saude.vigisus.repository.indicador.ValorIndicadorRepository;
import com.saude.vigisus.service.fonte.ContextoIngestao;
import com.saude.vigisus.service.fonte.FonteAdapter;
import com.saude.vigisus.service.fonte.ResultadoSincronizacao;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Contagem de estabelecimentos de saúde por município a partir do CNES.
 *
 * <p>Atende a fonte {@code cnes} e produz os indicadores do catálogo que
 * apontam para ela — hoje, hospitais e unidades básicas. É a primeira série de
 * saúde da plataforma com ingestão própria.</p>
 *
 * <p>A API publica só o cadastro corrente, sem histórico. Cada execução grava
 * o retrato do mês em curso, marcado como preliminar até a competência virar;
 * a série cresce um mês por execução, e os meses já encerrados passam a
 * consolidados.</p>
 *
 * <p>Quatro salvaguardas, cada uma motivada pelo que a API realmente devolve:</p>
 *
 * <ul>
 *   <li><strong>Filtro conferido registro a registro.</strong> A API ignora em
 *       silêncio um parâmetro com nome errado e devolve o cadastro inteiro. Sem
 *       a conferência, um erro de digitação contaria todo tipo de unidade como
 *       hospital, sem nenhum aviso.</li>
 *   <li><strong>Desabilitados de fora.</strong> Na amostra verificada, um em
 *       cada cinco hospitais tinha motivo de desabilitação registrado. Contá-los
 *       inflaria o indicador em 20%.</li>
 *   <li><strong>Zero explícito, mas só com varredura completa.</strong> O
 *       cadastro é exaustivo: município ausente tem de fato zero unidades
 *       ativas, e o zero precisa ser gravado — sem ele, o município cujo último
 *       hospital fechou sumiria da série em vez de aparecer zerado. Por isso
 *       mesmo, qualquer página que falhe aborta a execução inteira antes de
 *       gravar: uma varredura parcial escreveria zeros falsos.</li>
 *   <li><strong>Queda abrupta recusada.</strong> Se o total nacional cair a menos
 *       da metade do mês anterior, a execução falha em vez de gravar. Fechamento
 *       real de metade dos hospitais do país num mês não acontece; API devolvendo
 *       páginas vazias por instabilidade, sim.</li>
 * </ul>
 */
@Component
public class EstabelecimentosCnesAdapter implements FonteAdapter {

    private static final Logger log = LoggerFactory.getLogger(EstabelecimentosCnesAdapter.class);

    /** Código da fonte correspondente no catálogo {@code catalogo/fontes.csv}. */
    public static final String CODIGO = "cnes";

    /** Fração mínima do total anterior aceita sem suspeita de falha da API. */
    static final double QUEDA_MAXIMA_ACEITA = 0.5;

    /** Teto de offset por tipo e UF, contra paginação que nunca termina. */
    private static final int OFFSET_MAXIMO = 200_000;

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final CnesEstabelecimentosClient client;
    private final IndicadorRepository indicadorRepository;
    private final ValorIndicadorRepository valorRepository;
    private final LocalidadeRepository localidadeRepository;
    private final GravadorValores gravador;
    private final CatalogoIndicadoresSeeder catalogo;
    private final int paralelismo;

    /**
     * @param client               paginação do cadastro do CNES
     * @param indicadorRepository  definições de indicadores
     * @param valorRepository      valores já gravados, para a checagem de queda
     * @param localidadeRepository base territorial: UFs, municípios e população
     * @param gravador             gravação em lote dos valores
     * @param catalogo             catálogo que declara os tipos de unidade de cada indicador
     * @param paralelismo          UFs varridas ao mesmo tempo; baixo de propósito, para não
     *                             sobrecarregar uma API pública
     */
    public EstabelecimentosCnesAdapter(CnesEstabelecimentosClient client,
                                       IndicadorRepository indicadorRepository,
                                       ValorIndicadorRepository valorRepository,
                                       LocalidadeRepository localidadeRepository,
                                       GravadorValores gravador,
                                       CatalogoIndicadoresSeeder catalogo,
                                       @Value("${cnes.ingestao.paralelismo:4}") int paralelismo) {
        this.client = client;
        this.indicadorRepository = indicadorRepository;
        this.valorRepository = valorRepository;
        this.localidadeRepository = localidadeRepository;
        this.gravador = gravador;
        this.catalogo = catalogo;
        this.paralelismo = Math.max(1, paralelismo);
    }

    @Override
    public String codigo() {
        return CODIGO;
    }

    @Override
    public boolean testarConexao() {
        return client.disponivel();
    }

    @Override
    public ResultadoSincronizacao sincronizar(ContextoIngestao contexto) {
        List<Indicador> indicadores = indicadorRepository.findAllByOrderByNomeAsc().stream()
                .filter(i -> CODIGO.equals(i.getFonte().getCodigo()))
                .toList();
        if (indicadores.isEmpty()) {
            throw new IllegalStateException("Nenhum indicador do catálogo aponta para a fonte " + CODIGO + ".");
        }

        List<Localidade> ufs = localidadeRepository.findByTipoOrderByNomeAsc("UF");
        List<Localidade> municipios = localidadeRepository.findByTipoOrderByNomeAsc("MUNICIPIO");
        if (ufs.isEmpty() || municipios.isEmpty()) {
            throw new IllegalStateException(
                    "Base territorial vazia. Sincronize a fonte ibge-localidades antes do CNES.");
        }

        String periodo = YearMonth.now(FUSO).toString();
        long lidos = 0, gravados = 0, ignorados = 0;

        for (Indicador indicador : indicadores) {
            Set<Integer> tipos = tiposDe(indicador);
            Contagem contagem = contar(tipos, ufs);
            lidos += contagem.lidos();

            Map<Integer, Integer> porMunicipio = mapearParaIbge(contagem, municipios, indicador);
            verificarQueda(indicador, porMunicipio);

            List<GravadorValores.Linha> linhas = new ArrayList<>();
            for (Localidade municipio : municipios) {
                linhas.add(new GravadorValores.Linha(
                        municipio.getCodigoIbge(),
                        periodo,
                        BigDecimal.valueOf(porMunicipio.getOrDefault(municipio.getCodigoIbge(), 0)),
                        indicador.isAdmitePerCapita() ? municipio.getPopulacao() : null,
                        SituacaoValor.PRELIMINAR));
            }

            GravadorValores.Totais totais = gravador.gravar(
                    indicador, linhas, contexto.execucao().getId(), false);
            int consolidados = gravador.consolidarAnteriores(indicador, periodo);

            gravados += totais.gravados();
            ignorados += totais.ignorados();

            log.info("Indicador {}: {} ativos em {} municípios ({} desabilitados descartados), "
                            + "{} gravados, {} sem alteração, {} meses anteriores consolidados",
                    indicador.getCodigo(),
                    porMunicipio.values().stream().mapToInt(Integer::intValue).sum(),
                    porMunicipio.size(), contagem.desabilitados(),
                    totais.gravados(), totais.ignorados(), consolidados);
        }

        return new ResultadoSincronizacao(lidos, gravados, ignorados, "Cadastro de " + periodo);
    }

    /**
     * Resultado bruto da varredura de um indicador.
     *
     * @param ativosPorMunicipio6 contagem de ativos por código de município de 6 dígitos
     * @param lidos               registros recebidos da API
     * @param desabilitados       registros descartados por desabilitação
     */
    record Contagem(Map<Integer, Integer> ativosPorMunicipio6, long lidos, long desabilitados) {
    }

    /**
     * Varre o cadastro dos tipos pedidos, UF a UF, com paralelismo limitado.
     *
     * <p>Um código CNES visto duas vezes conta uma só: a API pagina por
     * deslocamento sobre um cadastro que muda durante a leitura, e um registro
     * pode escorregar de uma página para a seguinte.</p>
     */
    Contagem contar(Set<Integer> tipos, List<Localidade> ufs) {
        ExecutorService pool = Executors.newFixedThreadPool(paralelismo, r -> {
            Thread t = new Thread(r, "cnes-varredura");
            t.setDaemon(true);
            return t;
        });

        Set<String> vistos = ConcurrentHashMap.newKeySet();
        Map<Integer, Integer> ativos = new ConcurrentHashMap<>();
        AtomicLong lidos = new AtomicLong();
        AtomicLong desabilitados = new AtomicLong();

        try {
            List<Future<?>> tarefas = new ArrayList<>();
            for (int tipo : tipos) {
                for (Localidade uf : ufs) {
                    int codigoUf = uf.getCodigoIbge();
                    tarefas.add(pool.submit(() -> varrer(tipo, codigoUf, vistos, ativos, lidos, desabilitados)));
                }
            }

            // Qualquer falha propaga e aborta tudo antes da gravação: varredura
            // parcial produziria zeros falsos nos municípios não alcançados.
            for (Future<?> tarefa : tarefas) {
                tarefa.get();
            }
        } catch (ExecutionException e) {
            Throwable causa = e.getCause() != null ? e.getCause() : e;
            throw causa instanceof RuntimeException r ? r : new IllegalStateException(causa);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Varredura do CNES interrompida", e);
        } finally {
            pool.shutdownNow();
        }

        return new Contagem(Map.copyOf(ativos), lidos.get(), desabilitados.get());
    }

    /** Percorre todas as páginas de um tipo de unidade numa UF. */
    private void varrer(int tipo, int codigoUf, Set<String> vistos, Map<Integer, Integer> ativos,
                        AtomicLong lidos, AtomicLong desabilitados) {
        for (int offset = 0; offset < OFFSET_MAXIMO; offset += CnesEstabelecimentosClient.TAMANHO_PAGINA) {
            List<Estabelecimento> pagina = client.pagina(tipo, codigoUf, offset);
            if (pagina.isEmpty()) return;

            for (Estabelecimento e : pagina) {
                if (e.codigoTipoUnidade() != tipo || e.codigoUf() != codigoUf) {
                    throw new IllegalStateException(String.format(
                            "A API do CNES devolveu um registro fora do filtro pedido (pedido tipo %d / UF %d, "
                                    + "recebido tipo %d / UF %d, CNES %s). O filtro pode ter sido ignorado — "
                                    + "nada foi gravado.",
                            tipo, codigoUf, e.codigoTipoUnidade(), e.codigoUf(), e.codigoCnes()));
                }

                lidos.incrementAndGet();
                if (!vistos.add(e.codigoCnes())) continue;

                if (e.desabilitado()) {
                    desabilitados.incrementAndGet();
                } else {
                    ativos.merge(e.codigoMunicipio(), 1, Integer::sum);
                }
            }
        }
        throw new IllegalStateException(String.format(
                "Paginação do CNES não terminou antes do offset %d (tipo %d, UF %d).",
                OFFSET_MAXIMO, tipo, codigoUf));
    }

    /**
     * Converte o código de município do CNES (6 dígitos) no do IBGE (7 dígitos).
     *
     * <p>O sétimo dígito é verificador; o prefixo de seis é único no país.
     * Códigos sem correspondência são registrados e descartados — não há onde
     * colocá-los, e atribuí-los a um município vizinho seria inventar dado.</p>
     */
    Map<Integer, Integer> mapearParaIbge(Contagem contagem, List<Localidade> municipios, Indicador indicador) {
        Map<Integer, Integer> seisParaSete = new HashMap<>();
        for (Localidade m : municipios) {
            seisParaSete.put(m.getCodigoIbge() / 10, m.getCodigoIbge());
        }

        Map<Integer, Integer> porMunicipio = new HashMap<>();
        int semCorrespondencia = 0;
        for (Map.Entry<Integer, Integer> e : contagem.ativosPorMunicipio6().entrySet()) {
            Integer ibge = seisParaSete.get(e.getKey());
            if (ibge == null) {
                semCorrespondencia += e.getValue();
                continue;
            }
            porMunicipio.merge(ibge, e.getValue(), Integer::sum);
        }

        if (semCorrespondencia > 0) {
            log.warn("Indicador {}: {} estabelecimentos com município fora da base territorial foram descartados",
                    indicador.getCodigo(), semCorrespondencia);
        }
        return porMunicipio;
    }

    /** Recusa gravar se o total nacional despencou em relação ao mês anterior. */
    private void verificarQueda(Indicador indicador, Map<Integer, Integer> porMunicipio) {
        List<String> periodos = valorRepository.periodosDisponiveis(indicador);
        String periodoAtual = YearMonth.now(FUSO).toString();
        Optional<String> anterior = periodos.stream()
                .filter(p -> p.compareTo(periodoAtual) < 0)
                .reduce((a, b) -> b);
        if (anterior.isEmpty()) return;

        long totalAnterior = valorRepository
                .findByIndicador(indicador).stream()
                .filter(v -> v.getPeriodo().equals(anterior.get()))
                .mapToLong(v -> v.getValor().longValue())
                .sum();
        long totalAtual = porMunicipio.values().stream().mapToLong(Integer::longValue).sum();

        if (quedaSuspeita(totalAnterior, totalAtual)) {
            throw new IllegalStateException(String.format(
                    "Indicador %s: total nacional caiu de %d para %d em relação a %s. Queda dessa "
                            + "magnitude num mês sugere falha da API, não fechamento real — nada foi gravado.",
                    indicador.getCodigo(), totalAnterior, totalAtual, anterior.get()));
        }
    }

    /**
     * @return {@code true} quando o total atual é menor que a fração aceita do anterior
     */
    static boolean quedaSuspeita(long totalAnterior, long totalAtual) {
        return totalAnterior > 0 && totalAtual < totalAnterior * QUEDA_MAXIMA_ACEITA;
    }

    /** Lê {@code tipos=5|7} do catálogo. */
    private Set<Integer> tiposDe(Indicador indicador) {
        String bruto = catalogo.parametroOrigem(indicador.getCodigo());
        if (bruto == null || !bruto.startsWith("tipos=")) {
            throw new IllegalStateException(
                    "Indicador " + indicador.getCodigo() + " sem tipos de unidade no parâmetro de origem.");
        }

        Set<Integer> tipos = new TreeSet<>();
        for (String tipo : bruto.substring("tipos=".length()).split("\\|")) {
            tipos.add(Integer.parseInt(tipo.trim()));
        }
        return tipos;
    }
}
