package com.saude.vigisus.service.indicador;

import com.saude.vigisus.client.siconfi.SiconfiClient;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.SituacaoValor;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import com.saude.vigisus.service.fonte.ContextoIngestao;
import com.saude.vigisus.service.fonte.FonteAdapter;
import com.saude.vigisus.service.fonte.ResultadoSincronizacao;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.Year;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Despesa municipal em saúde declarada ao Tesouro, a partir do SICONFI.
 *
 * <p>É a primeira camada financeira da plataforma: quanto cada município
 * empenhou, liquidou e pagou na função saúde, segundo a Declaração de Contas
 * Anuais que ele mesmo entrega ao Tesouro Nacional. Importa os dois últimos
 * exercícios publicados, para que as regras de variação tenham com o que
 * comparar.</p>
 *
 * <p>Três diferenças em relação à ingestão do CNES, todas por causa da
 * natureza da fonte:</p>
 *
 * <ul>
 *   <li><strong>Ausência não é zero.</strong> Município que não entregou a DCA
 *       fica sem valor, nunca com despesa zero. Gravar zero afirmaria que ele
 *       não gastou nada com saúde, quando o fato é que não declarou.</li>
 *   <li><strong>O ritmo é ditado pela fonte.</strong> O Tesouro responde HTTP
 *       429 a quem consulta rápido demais. O cliente pausa e desacelera sozinho;
 *       a varredura completa leva algumas horas, e isso é esperado.</li>
 *   <li><strong>Grava em lotes e retoma.</strong> Uma varredura de horas não
 *       pode ser perdida por uma reinicialização. Os valores são confirmados no
 *       banco a cada lote, em transação própria, e a execução seguinte pula os
 *       municípios importados há pouco.</li>
 *   <li><strong>Falha parcial é tolerada.</strong> Como nada é preenchido por
 *       omissão, um município cuja consulta falhou apenas fica sem atualização.
 *       Acima de 5% de falhas a execução é registrada como falha — o que já foi
 *       lido continua gravado, e a próxima execução completa o resto.</li>
 *   <li><strong>É dado declarado, não auditado.</strong> O valor é o que o
 *       município informou. Divergência com o que ele recebeu ou com o que os
 *       órgãos de controle apuraram é justamente o que a fiscalização investiga.</li>
 * </ul>
 */
@Component
public class DespesaSaudeSiconfiAdapter implements FonteAdapter {

    private static final Logger log = LoggerFactory.getLogger(DespesaSaudeSiconfiAdapter.class);

    /** Código da fonte no catálogo {@code catalogo/fontes.csv}. */
    public static final String CODIGO = "siconfi";

    /** Fração de consultas com falha a partir da qual a execução é registrada como falha. */
    static final double FALHAS_TOLERADAS = 0.05;

    /** Município de referência para descobrir o exercício mais recente publicado. */
    private static final int SENTINELA = 2800308;

    /** Consultas concluídas entre duas gravações no banco. */
    static final int TAMANHO_LOTE = 250;

    /** Importação mais nova que isto não é refeita: é o que permite retomar uma execução interrompida. */
    static final Duration VALIDADE_RETOMADA = Duration.ofHours(36);

    /**
     * Registro das consultas concluídas, mantido pelo próprio adaptador.
     *
     * <p>A retomada não pode se basear nos valores gravados: um valor que não
     * mudou não é regravado, e município sem declaração não grava nada — os
     * dois pareceriam "nunca consultados". Aqui fica quando cada município foi
     * de fato consultado em cada exercício, com ou sem dado.</p>
     */
    private static final String CRIAR_REGISTRO = """
            create table if not exists siconfi_consultas (
                codigo_localidade integer not null,
                exercicio varchar(4) not null,
                consultado_em timestamp with time zone not null,
                primary key (codigo_localidade, exercicio)
            )
            """;

    private static final String JA_CONSULTADOS =
            "select codigo_localidade, exercicio from siconfi_consultas where consultado_em > ?";

    private static final String MARCAR_CONSULTA = """
            insert into siconfi_consultas (codigo_localidade, exercicio, consultado_em) values (?, ?, ?)
            on conflict (codigo_localidade, exercicio) do update set consultado_em = excluded.consultado_em
            """;

    private final SiconfiClient client;
    private final IndicadorRepository indicadorRepository;
    private final LocalidadeRepository localidadeRepository;
    private final GravadorValores gravador;
    private final CatalogoIndicadoresSeeder catalogo;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transacaoPropria;
    private final int paralelismo;
    private final AtomicInteger falhasRegistradas = new AtomicInteger();

    public DespesaSaudeSiconfiAdapter(SiconfiClient client,
                                      IndicadorRepository indicadorRepository,
                                      LocalidadeRepository localidadeRepository,
                                      GravadorValores gravador,
                                      CatalogoIndicadoresSeeder catalogo,
                                      JdbcTemplate jdbc,
                                      PlatformTransactionManager transacoes,
                                      @Value("${siconfi.ingestao.paralelismo:2}") int paralelismo) {
        this.client = client;
        this.indicadorRepository = indicadorRepository;
        this.localidadeRepository = localidadeRepository;
        this.gravador = gravador;
        this.catalogo = catalogo;
        this.jdbc = jdbc;
        // Transação nova a cada lote: o que foi lido fica gravado mesmo que a
        // execução, que roda numa transação longa, seja interrompida depois.
        this.transacaoPropria = new TransactionTemplate(transacoes);
        this.transacaoPropria.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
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
        Map<Indicador, String> chavePorIndicador = new LinkedHashMap<>();
        for (Indicador indicador : indicadorRepository.findAllByOrderByNomeAsc()) {
            if (!CODIGO.equals(indicador.getFonte().getCodigo())) continue;
            chavePorIndicador.put(indicador, chaveDe(catalogo.parametroOrigem(indicador.getCodigo()), indicador.getCodigo()));
        }
        if (chavePorIndicador.isEmpty()) {
            throw new IllegalStateException("Nenhum indicador do catálogo aponta para a fonte " + CODIGO + ".");
        }

        List<Localidade> municipios = localidadeRepository.findByTipoOrderByNomeAsc("MUNICIPIO");
        if (municipios.isEmpty()) {
            throw new IllegalStateException("Base territorial vazia. Sincronize a fonte ibge-localidades antes do SICONFI.");
        }

        falhasRegistradas.set(0);
        int ultimo = exercicioMaisRecente();
        List<Integer> exercicios = List.of(ultimo - 1, ultimo);

        Set<String> jaImportados = jaImportados(Instant.now().minus(VALIDADE_RETOMADA));
        List<Object[]> pendentes = new ArrayList<>();
        for (Localidade municipio : municipios) {
            for (int exercicio : exercicios) {
                if (!jaImportados.contains(municipio.getCodigoIbge() + "|" + exercicio)) {
                    pendentes.add(new Object[]{municipio, exercicio});
                }
            }
        }
        int total = municipios.size() * exercicios.size();
        int retomados = total - pendentes.size();
        log.info("SICONFI {}–{}: {} consultas a fazer ({} já importadas nas últimas {} h)",
                exercicios.get(0), ultimo, pendentes.size(), retomados, VALIDADE_RETOMADA.toHours());

        Lote lote = new Lote(chavePorIndicador.keySet(), contexto.execucao().getId());
        AtomicInteger semDeclaracao = new AtomicInteger();
        List<Object[]> falhas = Collections.synchronizedList(new ArrayList<>());

        ExecutorService pool = Executors.newFixedThreadPool(paralelismo, r -> {
            Thread t = new Thread(r, "siconfi-consulta");
            t.setDaemon(true);
            return t;
        });
        try {
            List<Future<?>> tarefas = new ArrayList<>();
            for (Object[] p : pendentes) {
                tarefas.add(pool.submit(() -> {
                    if (!consultar((Localidade) p[0], (int) p[1], chavePorIndicador, lote, semDeclaracao)) falhas.add(p);
                    lote.concluida(pendentes.size(), semDeclaracao.get(), falhas.size());
                }));
            }
            for (Future<?> tarefa : tarefas) tarefa.get();
        } catch (ExecutionException e) {
            throw new IllegalStateException("Consulta ao SICONFI interrompida: " + e.getCause(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Ingestão do SICONFI interrompida", e);
        } finally {
            pool.shutdownNow();
        }

        // Segunda passada, uma consulta por vez: o que falhou na primeira costuma
        // ser instabilidade passageira da API, não um município problemático.
        int primeiraPassada = falhas.size();
        int persistentes = 0;
        for (Object[] p : List.copyOf(falhas)) {
            if (!consultar((Localidade) p[0], (int) p[1], chavePorIndicador, lote, semDeclaracao)) persistentes++;
        }
        lote.gravar();
        if (primeiraPassada > 0) {
            log.info("SICONFI: {} consultas falharam na primeira passada; {} continuaram falhando na segunda",
                    primeiraPassada, persistentes);
        }

        log.info("SICONFI {}–{}: {} consultas, {} sem declaração, {} falhas, {} valores gravados",
                exercicios.get(0), ultimo, pendentes.size(), semDeclaracao.get(), persistentes, lote.gravados);

        if (excedeFalhas(persistentes, pendentes.size())) {
            throw new IllegalStateException(String.format(
                    "%d de %d consultas ao SICONFI falharam — acima de %.0f%%. O que foi lido está gravado (%d valores); "
                            + "sincronize de novo para completar os municípios que faltaram.",
                    persistentes, pendentes.size(), FALHAS_TOLERADAS * 100, lote.gravados));
        }

        // O período de referência é um campo curto (60 caracteres): leva só os
        // exercícios. Declarações não entregues e falhas ficam no log acima.
        return new ResultadoSincronizacao(lote.lidos, lote.gravados, lote.ignorados,
                String.format("Exercícios %d e %d", exercicios.get(0), ultimo));
    }

    /** @return {@code true} quando as falhas passam da fração tolerada */
    static boolean excedeFalhas(int falhas, int consultas) {
        return consultas > 0 && (double) falhas / consultas > FALHAS_TOLERADAS;
    }

    /** Pares município|exercício consultados depois de {@code desde}. */
    private Set<String> jaImportados(Instant desde) {
        jdbc.execute(CRIAR_REGISTRO);
        Set<String> consultados = new HashSet<>();
        jdbc.query(JA_CONSULTADOS, rs -> {
            consultados.add(rs.getInt(1) + "|" + rs.getString(2));
        }, Timestamp.from(desde));
        return consultados;
    }

    /**
     * Descobre o exercício mais recente já publicado.
     *
     * <p>A DCA de um ano é entregue até abril do ano seguinte. Em vez de
     * presumir, pergunta à API por uma capital, começando pelo ano passado.</p>
     */
    private int exercicioMaisRecente() {
        String chaveSaude = SiconfiClient.chave(SiconfiClient.ANEXO_DESPESA_POR_FUNCAO,
                SiconfiClient.FUNCAO_SAUDE, "Despesas Pagas");
        int ano = Year.now().getValue() - 1;
        for (int tentativa = 0; tentativa < 3; tentativa++, ano--) {
            if (client.declaracao(ano, SENTINELA).filter(m -> m.containsKey(chaveSaude)).isPresent()) return ano;
        }
        throw new IllegalStateException("O SICONFI não devolveu nenhuma DCA recente para o município de referência.");
    }

    /**
     * Consulta um município num exercício e acumula os valores encontrados.
     *
     * @return {@code false} se a consulta falhou após as retentativas
     */
    private boolean consultar(Localidade municipio, int exercicio, Map<Indicador, String> chavePorIndicador,
                              Lote lote, AtomicInteger semDeclaracao) {
        try {
            Optional<Map<String, BigDecimal>> declaracao = client.declaracao(exercicio, municipio.getCodigoIbge());
            lote.consultada(municipio.getCodigoIbge(), exercicio);
            if (declaracao.isEmpty()) {
                semDeclaracao.incrementAndGet();
                return true;
            }
            for (Map.Entry<Indicador, String> e : chavePorIndicador.entrySet()) {
                BigDecimal valor = declaracao.get().get(e.getValue());
                if (valor == null) continue;
                lote.adicionar(e.getKey(), new GravadorValores.Linha(
                        municipio.getCodigoIbge(), String.valueOf(exercicio), valor,
                        e.getKey().isAdmitePerCapita() ? municipio.getPopulacao() : null,
                        SituacaoValor.CONSOLIDADO));
            }
            return true;
        } catch (IllegalStateException e) {
            // As primeiras falhas vão para o log em nível de aviso: sem a causa
            // à vista, uma varredura inteira pode falhar sem que se saiba por quê.
            if (falhasRegistradas.incrementAndGet() <= 5) {
                log.warn("SICONFI {}/{}: {}", municipio.getCodigoIbge(), exercicio, e.getMessage());
            } else {
                log.debug("SICONFI {}/{}: {}", municipio.getCodigoIbge(), exercicio, e.getMessage());
            }
            return false;
        }
    }

    /**
     * Traduz o parâmetro de origem do catálogo na chave da linha da declaração.
     *
     * <p>Formato {@code anexo=DCA-Anexo I-C|conta=RO1.7.1.3.00.0.0|coluna=Receitas Brutas Realizadas}.
     * Sem {@code anexo}, vale o de despesa por função; sem {@code conta}, a
     * função saúde inteira.</p>
     *
     * @return a chave no formato de {@link SiconfiClient#chave}
     */
    static String chaveDe(String parametro, String codigoIndicador) {
        if (parametro == null || parametro.isBlank()) {
            throw new IllegalStateException("Indicador " + codigoIndicador + " sem parâmetro de origem.");
        }
        String anexo = SiconfiClient.ANEXO_DESPESA_POR_FUNCAO;
        String conta = SiconfiClient.FUNCAO_SAUDE;
        String coluna = null;
        for (String parte : parametro.split("\\|")) {
            String[] kv = parte.split("=", 2);
            if (kv.length != 2) continue;
            switch (kv[0].trim()) {
                case "anexo" -> anexo = kv[1].trim();
                case "conta" -> conta = kv[1].trim();
                case "coluna" -> coluna = kv[1].trim();
                default -> { }
            }
        }
        if (coluna == null) {
            throw new IllegalStateException("Indicador " + codigoIndicador + " sem coluna no parâmetro de origem.");
        }
        return SiconfiClient.chave(anexo, conta, coluna);
    }

    /**
     * Valores lidos e ainda não gravados. A cada {@link #TAMANHO_LOTE} consultas
     * concluídas, grava tudo numa transação própria.
     */
    private final class Lote {
        private final Map<Indicador, List<GravadorValores.Linha>> linhas = new LinkedHashMap<>();
        private final Long execucaoId;
        private final List<Object[]> consultadas = new ArrayList<>();
        private int concluidas;
        private long lidos, gravados, ignorados;

        Lote(Collection<Indicador> indicadores, Long execucaoId) {
            indicadores.forEach(i -> linhas.put(i, new ArrayList<>()));
            this.execucaoId = execucaoId;
        }

        /** Anota que a consulta teve resposta, com ou sem declaração. */
        synchronized void consultada(int codigoIbge, int exercicio) {
            consultadas.add(new Object[]{codigoIbge, String.valueOf(exercicio)});
        }

        synchronized void adicionar(Indicador indicador, GravadorValores.Linha linha) {
            linhas.get(indicador).add(linha);
        }

        synchronized void concluida(int total, int semDeclaracao, int falhas) {
            if (++concluidas % TAMANHO_LOTE == 0) {
                gravar();
                log.info("SICONFI: {} de {} consultas · {} valores lidos, {} gravados, {} sem mudança · "
                                + "{} sem declaração, {} falhas",
                        concluidas, total, lidos, gravados, ignorados, semDeclaracao, falhas);
            }
        }

        synchronized void gravar() {
            transacaoPropria.executeWithoutResult(status -> {
                for (Map.Entry<Indicador, List<GravadorValores.Linha>> e : linhas.entrySet()) {
                    if (e.getValue().isEmpty()) continue;
                    lidos += e.getValue().size();
                    // A DCA pode ser retificada: valor fechado que muda é marcado como revisado.
                    GravadorValores.Totais totais = gravador.gravar(e.getKey(), e.getValue(), execucaoId, true);
                    gravados += totais.gravados();
                    ignorados += totais.ignorados();
                }
                // Na mesma transação dos valores: ou ficam os dois, ou nenhum.
                Timestamp agora = Timestamp.from(Instant.now());
                jdbc.batchUpdate(MARCAR_CONSULTA, consultadas, consultadas.size() + 1, (ps, c) -> {
                    ps.setInt(1, (Integer) c[0]);
                    ps.setString(2, (String) c[1]);
                    ps.setTimestamp(3, agora);
                });
            });
            linhas.values().forEach(List::clear);
            consultadas.clear();
        }
    }
}
