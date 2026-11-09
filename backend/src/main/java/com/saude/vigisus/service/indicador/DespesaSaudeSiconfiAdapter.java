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
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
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
 *   <li><strong>Falha parcial é tolerada.</strong> Como nada é preenchido por
 *       omissão, um município cuja consulta falhou apenas fica sem atualização
 *       nesta rodada. Acima de 5% de falhas a execução é abortada: aí o
 *       problema é a API, não um município.</li>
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

    /** Fração de consultas com falha a partir da qual a execução é abortada. */
    static final double FALHAS_TOLERADAS = 0.05;

    /** Município de referência para descobrir o exercício mais recente publicado. */
    private static final int SENTINELA = 2800308;

    private final SiconfiClient client;
    private final IndicadorRepository indicadorRepository;
    private final LocalidadeRepository localidadeRepository;
    private final GravadorValores gravador;
    private final CatalogoIndicadoresSeeder catalogo;
    private final int paralelismo;

    public DespesaSaudeSiconfiAdapter(SiconfiClient client,
                                      IndicadorRepository indicadorRepository,
                                      LocalidadeRepository localidadeRepository,
                                      GravadorValores gravador,
                                      CatalogoIndicadoresSeeder catalogo,
                                      @Value("${siconfi.ingestao.paralelismo:4}") int paralelismo) {
        this.client = client;
        this.indicadorRepository = indicadorRepository;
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
        Map<Indicador, String> colunaPorIndicador = new LinkedHashMap<>();
        for (Indicador indicador : indicadorRepository.findAllByOrderByNomeAsc()) {
            if (!CODIGO.equals(indicador.getFonte().getCodigo())) continue;
            colunaPorIndicador.put(indicador, colunaDe(indicador));
        }
        if (colunaPorIndicador.isEmpty()) {
            throw new IllegalStateException("Nenhum indicador do catálogo aponta para a fonte " + CODIGO + ".");
        }

        List<Localidade> municipios = localidadeRepository.findByTipoOrderByNomeAsc("MUNICIPIO");
        if (municipios.isEmpty()) {
            throw new IllegalStateException("Base territorial vazia. Sincronize a fonte ibge-localidades antes do SICONFI.");
        }

        int ultimo = exercicioMaisRecente();
        List<Integer> exercicios = List.of(ultimo - 1, ultimo);

        Map<String, List<GravadorValores.Linha>> linhas = new HashMap<>();
        colunaPorIndicador.keySet().forEach(i -> linhas.put(i.getCodigo(), Collections.synchronizedList(new ArrayList<>())));

        AtomicInteger consultas = new AtomicInteger();
        AtomicInteger falhas = new AtomicInteger();
        AtomicInteger semDeclaracao = new AtomicInteger();

        ExecutorService pool = Executors.newFixedThreadPool(paralelismo, r -> {
            Thread t = new Thread(r, "siconfi-consulta");
            t.setDaemon(true);
            return t;
        });
        try {
            List<Future<?>> tarefas = new ArrayList<>();
            for (Localidade municipio : municipios) {
                for (int exercicio : exercicios) {
                    tarefas.add(pool.submit(() -> {
                        consultas.incrementAndGet();
                        try {
                            Optional<Map<String, BigDecimal>> despesa =
                                    client.despesaSaude(exercicio, municipio.getCodigoIbge());
                            if (despesa.isEmpty()) {
                                semDeclaracao.incrementAndGet();
                                return;
                            }
                            for (Map.Entry<Indicador, String> e : colunaPorIndicador.entrySet()) {
                                BigDecimal valor = despesa.get().get(e.getValue());
                                if (valor == null) continue;
                                linhas.get(e.getKey().getCodigo()).add(new GravadorValores.Linha(
                                        municipio.getCodigoIbge(), String.valueOf(exercicio), valor,
                                        e.getKey().isAdmitePerCapita() ? municipio.getPopulacao() : null,
                                        SituacaoValor.CONSOLIDADO));
                            }
                        } catch (IllegalStateException e) {
                            falhas.incrementAndGet();
                            log.debug("SICONFI {}/{}: {}", municipio.getCodigoIbge(), exercicio, e.getMessage());
                        }
                    }));
                }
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

        if (excedeFalhas(falhas.get(), consultas.get())) {
            throw new IllegalStateException(String.format(
                    "%d de %d consultas ao SICONFI falharam — acima de %.0f%%, o que indica a API fora do ar. "
                            + "Nada foi gravado.", falhas.get(), consultas.get(), FALHAS_TOLERADAS * 100));
        }

        long gravados = 0, ignorados = 0, lidos = 0;
        for (Indicador indicador : colunaPorIndicador.keySet()) {
            List<GravadorValores.Linha> doIndicador = linhas.get(indicador.getCodigo());
            lidos += doIndicador.size();
            // A DCA pode ser retificada: valor fechado que muda é marcado como revisado.
            GravadorValores.Totais totais = gravador.gravar(indicador, doIndicador, contexto.execucao().getId(), true);
            gravados += totais.gravados();
            ignorados += totais.ignorados();
        }

        log.info("SICONFI {}–{}: {} consultas, {} sem declaração, {} falhas, {} valores gravados",
                exercicios.get(0), ultimo, consultas.get(), semDeclaracao.get(), falhas.get(), gravados);

        return new ResultadoSincronizacao(lidos, gravados, ignorados, String.format(
                "Exercícios %d e %d · %d declarações não entregues · %d consultas com falha",
                exercicios.get(0), ultimo, semDeclaracao.get(), falhas.get()));
    }

    /** @return {@code true} quando as falhas passam da fração tolerada */
    static boolean excedeFalhas(int falhas, int consultas) {
        return consultas > 0 && (double) falhas / consultas > FALHAS_TOLERADAS;
    }

    /**
     * Descobre o exercício mais recente já publicado.
     *
     * <p>A DCA de um ano é entregue até abril do ano seguinte. Em vez de
     * presumir, pergunta à API por uma capital, começando pelo ano passado.</p>
     */
    private int exercicioMaisRecente() {
        int ano = Year.now().getValue() - 1;
        for (int tentativa = 0; tentativa < 3; tentativa++, ano--) {
            if (client.despesaSaude(ano, SENTINELA).filter(m -> !m.isEmpty()).isPresent()) return ano;
        }
        throw new IllegalStateException("O SICONFI não devolveu nenhuma DCA recente para o município de referência.");
    }

    /** Lê {@code coluna=Despesas Pagas} do catálogo. */
    private String colunaDe(Indicador indicador) {
        String bruto = catalogo.parametroOrigem(indicador.getCodigo());
        if (bruto == null || !bruto.startsWith("coluna=")) {
            throw new IllegalStateException("Indicador " + indicador.getCodigo() + " sem coluna no parâmetro de origem.");
        }
        return bruto.substring("coluna=".length()).trim();
    }
}
