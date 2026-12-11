package com.saude.vigisus.service.indicador;

import com.saude.vigisus.client.cnes.CnesEstabelecimentosClient;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.SituacaoValor;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import com.saude.vigisus.repository.indicador.ValorIndicadorRepository;
import com.saude.vigisus.service.fonte.ContextoIngestao;
import com.saude.vigisus.service.fonte.FonteAdapter;
import com.saude.vigisus.service.fonte.ResultadoSincronizacao;
import com.saude.vigisus.service.indicador.CatalogoIndicadoresSeeder;
import com.saude.vigisus.service.indicador.GravadorValores;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class EstabelecimentosCnesAdapter
implements FonteAdapter {
    private static final Logger log = LoggerFactory.getLogger(EstabelecimentosCnesAdapter.class);
    public static final String CODIGO = "cnes";
    static final double QUEDA_MAXIMA_ACEITA = 0.5;
    private static final int OFFSET_MAXIMO = 200000;
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private final CnesEstabelecimentosClient client;
    private final IndicadorRepository indicadorRepository;
    private final ValorIndicadorRepository valorRepository;
    private final LocalidadeRepository localidadeRepository;
    private final GravadorValores gravador;
    private final CatalogoIndicadoresSeeder catalogo;
    private final int paralelismo;

    public EstabelecimentosCnesAdapter(CnesEstabelecimentosClient client, IndicadorRepository indicadorRepository, ValorIndicadorRepository valorRepository, LocalidadeRepository localidadeRepository, GravadorValores gravador, CatalogoIndicadoresSeeder catalogo, @Value(value="${cnes.ingestao.paralelismo:4}") int paralelismo) {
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
        return this.client.disponivel();
    }

    @Override
    public ResultadoSincronizacao sincronizar(ContextoIngestao contexto) {
        List<Indicador> indicadores = this.indicadorRepository.findAllByOrderByNomeAsc().stream().filter(i -> CODIGO.equals(i.getFonte().getCodigo())).toList();
        if (indicadores.isEmpty()) {
            throw new IllegalStateException("Nenhum indicador do cat\u00e1logo aponta para a fonte cnes.");
        }
        List<Localidade> ufs = this.localidadeRepository.findByTipoOrderByNomeAsc("UF");
        List<Localidade> municipios = this.localidadeRepository.findByTipoOrderByNomeAsc("MUNICIPIO");
        if (ufs.isEmpty() || municipios.isEmpty()) {
            throw new IllegalStateException("Base territorial vazia. Sincronize a fonte ibge-localidades antes do CNES.");
        }
        String periodo = YearMonth.now(FUSO).toString();
        long lidos = 0L;
        long gravados = 0L;
        long ignorados = 0L;
        for (Indicador indicador : indicadores) {
            Set<Integer> tipos = this.tiposDe(indicador);
            Contagem contagem = this.contar(tipos, ufs);
            lidos += contagem.lidos();
            Map<Integer, Integer> porMunicipio = this.mapearParaIbge(contagem, municipios, indicador);
            this.verificarQueda(indicador, porMunicipio);
            ArrayList<GravadorValores.Linha> linhas = new ArrayList<GravadorValores.Linha>();
            for (Localidade municipio : municipios) {
                linhas.add(new GravadorValores.Linha(municipio.getCodigoIbge(), periodo, BigDecimal.valueOf(porMunicipio.getOrDefault(municipio.getCodigoIbge(), 0).intValue()), indicador.isAdmitePerCapita() ? municipio.getPopulacao() : null, SituacaoValor.PRELIMINAR));
            }
            GravadorValores.Totais totais = this.gravador.gravar(indicador, linhas, contexto.execucao().getId(), false);
            int consolidados = this.gravador.consolidarAnteriores(indicador, periodo);
            gravados += totais.gravados();
            ignorados += totais.ignorados();
            log.info("Indicador {}: {} ativos em {} munic\u00edpios ({} desabilitados descartados), {} gravados, {} sem altera\u00e7\u00e3o, {} meses anteriores consolidados", indicador.getCodigo(), porMunicipio.values().stream().mapToInt(Integer::intValue).sum(), porMunicipio.size(), contagem.desabilitados(), totais.gravados(), totais.ignorados(), consolidados);
        }
        return new ResultadoSincronizacao(lidos, gravados, ignorados, "Cadastro de " + periodo);
    }

    Contagem contar(Set<Integer> tipos, List<Localidade> ufs) {
        ExecutorService pool = Executors.newFixedThreadPool(this.paralelismo, r -> {
            Thread t = new Thread(r, "cnes-varredura");
            t.setDaemon(true);
            return t;
        });
        ConcurrentHashMap.KeySetView vistos = ConcurrentHashMap.newKeySet();
        ConcurrentHashMap ativos = new ConcurrentHashMap();
        AtomicLong lidos = new AtomicLong();
        AtomicLong desabilitados = new AtomicLong();
        try {
            ArrayList<Future<?>> tarefas = new ArrayList<>();
            for (int tipo : tipos) {
                for (Localidade uf : ufs) {
                    int codigoUf = uf.getCodigoIbge();
                    tarefas.add(pool.submit(() -> this.varrer(tipo, codigoUf, vistos, ativos, lidos, desabilitados)));
                }
            }
            for (Future<?> future : tarefas) {
                future.get();
            }
        }
        catch (ExecutionException e) {
            RuntimeException runtimeException;
            Throwable causa;
            Throwable throwable = causa = e.getCause() != null ? e.getCause() : e;
            if (causa instanceof RuntimeException) {
                RuntimeException runtimeException2 = (RuntimeException)causa;
                runtimeException = runtimeException2;
            } else {
                runtimeException = new IllegalStateException(causa);
            }
            throw runtimeException;
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Varredura do CNES interrompida", e);
        }
        finally {
            pool.shutdownNow();
        }
        return new Contagem(Map.copyOf(ativos), lidos.get(), desabilitados.get());
    }

    private void varrer(int tipo, int codigoUf, Set<String> vistos, Map<Integer, Integer> ativos, AtomicLong lidos, AtomicLong desabilitados) {
        for (int offset = 0; offset < 200000; offset += 20) {
            List<CnesEstabelecimentosClient.Estabelecimento> pagina = this.client.pagina(tipo, codigoUf, offset);
            if (pagina.isEmpty()) {
                return;
            }
            for (CnesEstabelecimentosClient.Estabelecimento e : pagina) {
                if (e.codigoTipoUnidade() != tipo || e.codigoUf() != codigoUf) {
                    throw new IllegalStateException(String.format("A API do CNES devolveu um registro fora do filtro pedido (pedido tipo %d / UF %d, recebido tipo %d / UF %d, CNES %s). O filtro pode ter sido ignorado \u2014 nada foi gravado.", tipo, codigoUf, e.codigoTipoUnidade(), e.codigoUf(), e.codigoCnes()));
                }
                lidos.incrementAndGet();
                if (!vistos.add(e.codigoCnes())) continue;
                if (e.desabilitado()) {
                    desabilitados.incrementAndGet();
                    continue;
                }
                ativos.merge(e.codigoMunicipio(), 1, Integer::sum);
            }
        }
        throw new IllegalStateException(String.format("Pagina\u00e7\u00e3o do CNES n\u00e3o terminou antes do offset %d (tipo %d, UF %d).", 200000, tipo, codigoUf));
    }

    Map<Integer, Integer> mapearParaIbge(Contagem contagem, List<Localidade> municipios, Indicador indicador) {
        HashMap<Integer, Integer> seisParaSete = new HashMap<Integer, Integer>();
        for (Localidade m : municipios) {
            seisParaSete.put(m.getCodigoIbge() / 10, m.getCodigoIbge());
        }
        HashMap<Integer, Integer> porMunicipio = new HashMap<Integer, Integer>();
        int semCorrespondencia = 0;
        for (Map.Entry<Integer, Integer> e : contagem.ativosPorMunicipio6().entrySet()) {
            Integer ibge = (Integer)seisParaSete.get(e.getKey());
            if (ibge == null) {
                semCorrespondencia += e.getValue().intValue();
                continue;
            }
            porMunicipio.merge(ibge, e.getValue(), Integer::sum);
        }
        if (semCorrespondencia > 0) {
            log.warn("Indicador {}: {} estabelecimentos com munic\u00edpio fora da base territorial foram descartados", (Object)indicador.getCodigo(), (Object)semCorrespondencia);
        }
        return porMunicipio;
    }

    private void verificarQueda(Indicador indicador, Map<Integer, Integer> porMunicipio) {
        long totalAtual;
        List<String> periodos = this.valorRepository.periodosDisponiveis(indicador);
        String periodoAtual = YearMonth.now(FUSO).toString();
        Optional<String> anterior = periodos.stream().filter(p -> p.compareTo(periodoAtual) < 0).reduce((a, b) -> b);
        if (anterior.isEmpty()) {
            return;
        }
        long totalAnterior = this.valorRepository.findByIndicador(indicador).stream().filter(v -> v.getPeriodo().equals(anterior.get())).mapToLong(v -> v.getValor().longValue()).sum();
        if (EstabelecimentosCnesAdapter.quedaSuspeita(totalAnterior, totalAtual = porMunicipio.values().stream().mapToLong(Integer::longValue).sum())) {
            throw new IllegalStateException(String.format("Indicador %s: total nacional caiu de %d para %d em rela\u00e7\u00e3o a %s. Queda dessa magnitude num m\u00eas sugere falha da API, n\u00e3o fechamento real \u2014 nada foi gravado.", indicador.getCodigo(), totalAnterior, totalAtual, anterior.get()));
        }
    }

    static boolean quedaSuspeita(long totalAnterior, long totalAtual) {
        return totalAnterior > 0L && (double)totalAtual < (double)totalAnterior * 0.5;
    }

    private Set<Integer> tiposDe(Indicador indicador) {
        String bruto = this.catalogo.parametroOrigem(indicador.getCodigo());
        if (bruto == null || !bruto.startsWith("tipos=")) {
            throw new IllegalStateException("Indicador " + indicador.getCodigo() + " sem tipos de unidade no par\u00e2metro de origem.");
        }
        TreeSet<Integer> tipos = new TreeSet<Integer>();
        for (String tipo : bruto.substring("tipos=".length()).split("\\|")) {
            tipos.add(Integer.parseInt(tipo.trim()));
        }
        return tipos;
    }

    record Contagem(Map<Integer, Integer> ativosPorMunicipio6, long lidos, long desabilitados) {
    }
}

