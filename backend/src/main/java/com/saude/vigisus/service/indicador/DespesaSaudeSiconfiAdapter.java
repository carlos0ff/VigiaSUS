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
import com.saude.vigisus.service.indicador.CatalogoIndicadoresSeeder;
import com.saude.vigisus.service.indicador.GravadorValores;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class DespesaSaudeSiconfiAdapter
implements FonteAdapter {
    private static final Logger log = LoggerFactory.getLogger(DespesaSaudeSiconfiAdapter.class);
    public static final String CODIGO = "siconfi";
    static final double FALHAS_TOLERADAS = 0.05;
    private static final int SENTINELA = 2800308;
    static final int TAMANHO_LOTE = 250;
    static final Duration VALIDADE_RETOMADA = Duration.ofHours(36L);
    private static final String CRIAR_REGISTRO = "create table if not exists siconfi_consultas (\n    codigo_localidade integer not null,\n    exercicio varchar(4) not null,\n    consultado_em timestamp with time zone not null,\n    primary key (codigo_localidade, exercicio)\n)\n";
    private static final String JA_CONSULTADOS = "select codigo_localidade, exercicio from siconfi_consultas where consultado_em > ?";
    private static final String MARCAR_CONSULTA = "insert into siconfi_consultas (codigo_localidade, exercicio, consultado_em) values (?, ?, ?)\non conflict (codigo_localidade, exercicio) do update set consultado_em = excluded.consultado_em\n";
    private final SiconfiClient client;
    private final IndicadorRepository indicadorRepository;
    private final LocalidadeRepository localidadeRepository;
    private final GravadorValores gravador;
    private final CatalogoIndicadoresSeeder catalogo;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transacaoPropria;
    private final int paralelismo;
    private final AtomicInteger falhasRegistradas = new AtomicInteger();

    public DespesaSaudeSiconfiAdapter(SiconfiClient client, IndicadorRepository indicadorRepository, LocalidadeRepository localidadeRepository, GravadorValores gravador, CatalogoIndicadoresSeeder catalogo, JdbcTemplate jdbc, PlatformTransactionManager transacoes, @Value(value="${siconfi.ingestao.paralelismo:2}") int paralelismo) {
        this.client = client;
        this.indicadorRepository = indicadorRepository;
        this.localidadeRepository = localidadeRepository;
        this.gravador = gravador;
        this.catalogo = catalogo;
        this.jdbc = jdbc;
        this.transacaoPropria = new TransactionTemplate(transacoes);
        this.transacaoPropria.setPropagationBehavior(3);
        this.paralelismo = Math.max(1, paralelismo);
    }

    @Override
    public String codigo() {
        return CODIGO;
    }

    @Override
    public boolean testarConexao() {
        return this.client.disponivel();
    }

    @Override
    public ResultadoSincronizacao sincronizar(ContextoIngestao contexto) {
        LinkedHashMap<Indicador, String> chavePorIndicador = new LinkedHashMap<Indicador, String>();
        for (Indicador indicador : this.indicadorRepository.findAllByOrderByNomeAsc()) {
            if (!CODIGO.equals(indicador.getFonte().getCodigo())) continue;
            chavePorIndicador.put(indicador, DespesaSaudeSiconfiAdapter.chaveDe(this.catalogo.parametroOrigem(indicador.getCodigo()), indicador.getCodigo()));
        }
        if (chavePorIndicador.isEmpty()) {
            throw new IllegalStateException("Nenhum indicador do cat\u00e1logo aponta para a fonte siconfi.");
        }
        List<Localidade> municipios = this.localidadeRepository.findByTipoOrderByNomeAsc("MUNICIPIO");
        if (municipios.isEmpty()) {
            throw new IllegalStateException("Base territorial vazia. Sincronize a fonte ibge-localidades antes do SICONFI.");
        }
        this.falhasRegistradas.set(0);
        int ultimo = this.exercicioMaisRecente();
        List<Integer> exercicios = List.of(Integer.valueOf(ultimo - 1), Integer.valueOf(ultimo));
        Set<String> jaImportados = this.jaImportados(Instant.now().minus(VALIDADE_RETOMADA));
        ArrayList<Object[]> pendentes = new ArrayList<Object[]>();
        for (Localidade municipio : municipios) {
            for (int exercicio : exercicios) {
                if (jaImportados.contains(municipio.getCodigoIbge() + "|" + exercicio)) continue;
                pendentes.add(new Object[]{municipio, exercicio});
            }
        }
        int total = municipios.size() * exercicios.size();
        int retomados = total - pendentes.size();
        log.info("SICONFI {}\u2013{}: {} consultas a fazer ({} j\u00e1 importadas nas \u00faltimas {} h)", exercicios.get(0), ultimo, pendentes.size(), retomados, VALIDADE_RETOMADA.toHours());
        Lote lote = new Lote(chavePorIndicador.keySet(), contexto.execucao().getId());
        AtomicInteger semDeclaracao = new AtomicInteger();
        List<Object[]> falhas = Collections.synchronizedList(new ArrayList<>());
        ExecutorService pool = Executors.newFixedThreadPool(this.paralelismo, r -> {
            Thread t = new Thread(r, "siconfi-consulta");
            t.setDaemon(true);
            return t;
        });
        try {
            ArrayList<Future<?>> tarefas = new ArrayList<>();
            for (Object[] p : pendentes) {
                tarefas.add(pool.submit(() -> {
                    if (!this.consultar((Localidade)p[0], (Integer)p[1], chavePorIndicador, lote, semDeclaracao)) {
                        falhas.add(p);
                    }
                    lote.concluida(pendentes.size(), semDeclaracao.get(), falhas.size());
                }));
            }
            for (Future<?> future : tarefas) {
                future.get();
            }
        }
        catch (ExecutionException e) {
            throw new IllegalStateException("Consulta ao SICONFI interrompida: " + String.valueOf(e.getCause()), e);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Ingest\u00e3o do SICONFI interrompida", e);
        }
        finally {
            pool.shutdownNow();
        }
        int primeiraPassada = falhas.size();
        int persistentes = 0;
        for (Object[] p : List.copyOf(falhas)) {
            if (this.consultar((Localidade)p[0], (Integer)p[1], chavePorIndicador, lote, semDeclaracao)) continue;
            ++persistentes;
        }
        lote.gravar();
        if (primeiraPassada > 0) {
            log.info("SICONFI: {} consultas falharam na primeira passada; {} continuaram falhando na segunda", (Object)primeiraPassada, (Object)persistentes);
        }
        log.info("SICONFI {}\u2013{}: {} consultas, {} sem declara\u00e7\u00e3o, {} falhas, {} valores gravados", exercicios.get(0), ultimo, pendentes.size(), semDeclaracao.get(), persistentes, lote.gravados);
        if (DespesaSaudeSiconfiAdapter.excedeFalhas(persistentes, pendentes.size())) {
            throw new IllegalStateException(String.format("%d de %d consultas ao SICONFI falharam \u2014 acima de %.0f%%. O que foi lido est\u00e1 gravado (%d valores); sincronize de novo para completar os munic\u00edpios que faltaram.", persistentes, pendentes.size(), 5.0, lote.gravados));
        }
        return new ResultadoSincronizacao(lote.lidos, lote.gravados, lote.ignorados, String.format("Exerc\u00edcios %d e %d", exercicios.get(0), ultimo));
    }

    static boolean excedeFalhas(int falhas, int consultas) {
        return consultas > 0 && (double)falhas / (double)consultas > 0.05;
    }

    private Set<String> jaImportados(Instant desde) {
        this.jdbc.execute(CRIAR_REGISTRO);
        HashSet<String> consultados = new HashSet<String>();
        this.jdbc.query(JA_CONSULTADOS, (RowCallbackHandler) rs -> consultados.add(rs.getInt(1) + "|" + rs.getString(2)), Timestamp.from(desde));
        return consultados;
    }

    private int exercicioMaisRecente() {
        String chaveSaude = SiconfiClient.chave("DCA-Anexo I-E", "10 - Sa\u00fade", "Despesas Pagas");
        int ano = Year.now().getValue() - 1;
        int tentativa = 0;
        while (tentativa < 3) {
            if (this.client.declaracao(ano, 2800308).filter(m -> m.containsKey(chaveSaude)).isPresent()) {
                return ano;
            }
            ++tentativa;
            --ano;
        }
        throw new IllegalStateException("O SICONFI n\u00e3o devolveu nenhuma DCA recente para o munic\u00edpio de refer\u00eancia.");
    }

    private boolean consultar(Localidade municipio, int exercicio, Map<Indicador, String> chavePorIndicador, Lote lote, AtomicInteger semDeclaracao) {
        try {
            Optional<Map<String, BigDecimal>> declaracao = this.client.declaracao(exercicio, municipio.getCodigoIbge());
            lote.consultada(municipio.getCodigoIbge(), exercicio);
            if (declaracao.isEmpty()) {
                semDeclaracao.incrementAndGet();
                return true;
            }
            for (Map.Entry<Indicador, String> e : chavePorIndicador.entrySet()) {
                BigDecimal valor = declaracao.get().get(e.getValue());
                if (valor == null) continue;
                lote.adicionar(e.getKey(), new GravadorValores.Linha(municipio.getCodigoIbge(), String.valueOf(exercicio), valor, e.getKey().isAdmitePerCapita() ? municipio.getPopulacao() : null, SituacaoValor.CONSOLIDADO));
            }
            return true;
        }
        catch (IllegalStateException e) {
            if (this.falhasRegistradas.incrementAndGet() <= 5) {
                log.warn("SICONFI {}/{}: {}", municipio.getCodigoIbge(), exercicio, e.getMessage());
            } else {
                log.debug("SICONFI {}/{}: {}", municipio.getCodigoIbge(), exercicio, e.getMessage());
            }
            return false;
        }
    }

    static String chaveDe(String parametro, String codigoIndicador) {
        if (parametro == null || parametro.isBlank()) {
            throw new IllegalStateException("Indicador " + codigoIndicador + " sem par\u00e2metro de origem.");
        }
        String anexo = "DCA-Anexo I-E";
        String conta = "10 - Sa\u00fade";
        String coluna = null;
        block10: for (String parte : parametro.split("\\|")) {
            String[] kv = parte.split("=", 2);
            if (kv.length != 2) continue;
            switch (kv[0].trim()) {
                case "anexo": {
                    anexo = kv[1].trim();
                    continue block10;
                }
                case "conta": {
                    conta = kv[1].trim();
                    continue block10;
                }
                case "coluna": {
                    coluna = kv[1].trim();
                    continue block10;
                }
            }
        }
        if (coluna == null) {
            throw new IllegalStateException("Indicador " + codigoIndicador + " sem coluna no par\u00e2metro de origem.");
        }
        return SiconfiClient.chave(anexo, conta, coluna);
    }

    private final class Lote {
        private final Map<Indicador, List<GravadorValores.Linha>> linhas = new LinkedHashMap<Indicador, List<GravadorValores.Linha>>();
        private final Long execucaoId;
        private final List<Object[]> consultadas = new ArrayList<Object[]>();
        private int concluidas;
        private long lidos;
        private long gravados;
        private long ignorados;

        Lote(Collection<Indicador> indicadores, Long execucaoId) {
            indicadores.forEach(i -> this.linhas.put((Indicador)i, new ArrayList()));
            this.execucaoId = execucaoId;
        }

        synchronized void consultada(int codigoIbge, int exercicio) {
            this.consultadas.add(new Object[]{codigoIbge, String.valueOf(exercicio)});
        }

        synchronized void adicionar(Indicador indicador, GravadorValores.Linha linha) {
            this.linhas.get(indicador).add(linha);
        }

        synchronized void concluida(int total, int semDeclaracao, int falhas) {
            if (++this.concluidas % 250 == 0) {
                this.gravar();
                log.info("SICONFI: {} de {} consultas \u00b7 {} valores lidos, {} gravados, {} sem mudan\u00e7a \u00b7 {} sem declara\u00e7\u00e3o, {} falhas", this.concluidas, total, this.lidos, this.gravados, this.ignorados, semDeclaracao, falhas);
            }
        }

        synchronized void gravar() {
            DespesaSaudeSiconfiAdapter.this.transacaoPropria.executeWithoutResult(status -> {
                for (Map.Entry<Indicador, List<GravadorValores.Linha>> e : this.linhas.entrySet()) {
                    if (e.getValue().isEmpty()) continue;
                    this.lidos += (long)e.getValue().size();
                    GravadorValores.Totais totais = DespesaSaudeSiconfiAdapter.this.gravador.gravar(e.getKey(), e.getValue(), this.execucaoId, true);
                    this.gravados += totais.gravados();
                    this.ignorados += totais.ignorados();
                }
                Timestamp agora = Timestamp.from(Instant.now());
                DespesaSaudeSiconfiAdapter.this.jdbc.batchUpdate(DespesaSaudeSiconfiAdapter.MARCAR_CONSULTA, this.consultadas, this.consultadas.size() + 1, (ps, c) -> {
                    ps.setInt(1, (Integer)c[0]);
                    ps.setString(2, (String)c[1]);
                    ps.setTimestamp(3, agora);
                });
            });
            this.linhas.values().forEach(List::clear);
            this.consultadas.clear();
        }
    }
}

