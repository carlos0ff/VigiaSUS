package com.saude.vigisus.service.mapa;

import com.fasterxml.jackson.databind.JsonNode;
import com.saude.vigisus.client.cnes.CnesEstabelecimentosClient;
import com.saude.vigisus.client.ibge.IbgeClient;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import com.saude.vigisus.service.indicador.CatalogoIndicadoresSeeder;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PerfilTerritorialService {
    private static final Logger log = LoggerFactory.getLogger(PerfilTerritorialService.class);
    private static final Duration VALIDADE_PERFIL = Duration.ofHours(24L);
    private static final Duration VALIDADE_LISTA = Duration.ofHours(1L);
    private static final Duration ESPERA_FONTE = Duration.ofSeconds(20L);
    static final int MAXIMO_REGISTROS = 1000;
    private final IbgeClient ibge;
    private final CnesEstabelecimentosClient cnes;
    private final LocalidadeRepository localidades;
    private final IndicadorRepository indicadores;
    private final CatalogoIndicadoresSeeder catalogo;
    private final Map<String, Guardado<?>> cache = new ConcurrentHashMap();
    private final ExecutorService consultas = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "perfil-territorial");
        t.setDaemon(true);
        return t;
    });

    public PerfilTerritorialService(IbgeClient ibge, CnesEstabelecimentosClient cnes, LocalidadeRepository localidades, IndicadorRepository indicadores, CatalogoIndicadoresSeeder catalogo) {
        this.ibge = ibge;
        this.cnes = cnes;
        this.localidades = localidades;
        this.indicadores = indicadores;
        this.catalogo = catalogo;
    }

    public Optional<Perfil> perfil(Integer codigoIbge) {
        JsonNode r;
        Optional encontrada = this.localidades.findById(codigoIbge);
        if (encontrada.isEmpty()) {
            return Optional.empty();
        }
        Localidade l = (Localidade)encontrada.get();
        boolean municipio = "MUNICIPIO".equals(l.getTipo());
        Long populacao = municipio ? l.getPopulacao() : (Long)this.localidades.findByTipoAndSiglaUfOrderByNomeAsc("MUNICIPIO", l.getSiglaUf()).stream().map(Localidade::getPopulacao).filter(Objects::nonNull).reduce(Long::sum).orElse(null);
        Integer ano = municipio ? l.getAnoPopulacao() : (Integer)this.localidades.findByTipoAndSiglaUfOrderByNomeAsc("MUNICIPIO", l.getSiglaUf()).stream().map(Localidade::getAnoPopulacao).filter(Objects::nonNull).findFirst().orElse(null);
        ArrayList<String> avisos = new ArrayList<String>();
        Future<BigDecimal> area = this.consultas.submit(() -> this.guardado("area:" + codigoIbge, VALIDADE_PERFIL, () -> this.lerArea(municipio, codigoIbge)));
        Future<JsonNode> regiao = municipio ? this.consultas.submit(() -> this.guardado("regiao:" + codigoIbge, VALIDADE_PERFIL, () -> this.cnes.regiaoSaude(codigoIbge / 10))) : null;
        BigDecimal areaKm2 = this.esperar(area, "\u00c1rea territorial do IBGE", avisos);
        JsonNode jsonNode = r = regiao == null ? null : this.esperar(regiao, "Regi\u00e3o de sa\u00fade do Minist\u00e9rio da Sa\u00fade", avisos);
        if (municipio && regiao != null && r == null && avisos.stream().noneMatch(a -> a.startsWith("Regi\u00e3o"))) {
            avisos.add("Regi\u00e3o de sa\u00fade: munic\u00edpio n\u00e3o consta na tabela do Minist\u00e9rio da Sa\u00fade.");
        }
        return Optional.of(new Perfil(codigoIbge, l.getTipo(), populacao, ano, areaKm2, PerfilTerritorialService.densidade(populacao, areaKm2), municipio ? PerfilTerritorialService.porte(populacao) : null, municipio && populacao != null ? "Faixas da Pol\u00edtica Nacional de Assist\u00eancia Social (PNAS/2004) sobre a popula\u00e7\u00e3o estimada do IBGE" : null, r == null ? null : r.path("regiao_saude").asText(null), r == null ? null : r.path("codigo_regiao_saude").asText(null), r == null ? null : r.path("macrorregiao_saude").asText(null), "Malha territorial do IBGE (API de malhas v3)", municipio ? "Regi\u00f5es e macrorregi\u00f5es de sa\u00fade (Minist\u00e9rio da Sa\u00fade, API de dados abertos)" : null, avisos));
    }

    public Optional<ListaEstabelecimentos> estabelecimentos(Integer codigoIbge, String indicador) {
        Optional<Localidade> municipio = this.localidades.findById(codigoIbge).filter(l -> "MUNICIPIO".equals(l.getTipo()));
        Optional<Indicador> ind = this.indicadores.findByCodigo(indicador).filter(i -> "cnes".equals(i.getFonte().getCodigo()));
        if (municipio.isEmpty() || ind.isEmpty()) {
            return Optional.empty();
        }
        List<Integer> tipos = this.tiposDe(indicador);
        if (tipos.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(this.guardado("lista:" + codigoIbge + ":" + indicador, VALIDADE_LISTA, () -> {
            LinkedHashMap<String, CnesEstabelecimentosClient.FichaEstabelecimento> porCnes = new LinkedHashMap<String, CnesEstabelecimentosClient.FichaEstabelecimento>();
            boolean truncado = false;
            Iterator iterator = tipos.iterator();
            while (iterator.hasNext()) {
                int tipo = (Integer)iterator.next();
                truncado |= this.lerTodas(tipo, codigoIbge / 10, porCnes);
            }
            List<CnesEstabelecimentosClient.FichaEstabelecimento> ativos = porCnes.values().stream().filter(f -> !f.desabilitado()).sorted(Comparator.comparing(f -> Objects.requireNonNullElse(f.nomeFantasia(), Objects.requireNonNullElse(f.razaoSocial(), "")))).toList();
            int desabilitados = (int)porCnes.values().stream().filter(CnesEstabelecimentosClient.FichaEstabelecimento::desabilitado).count();
            return new ListaEstabelecimentos(indicador, ((Indicador)ind.get()).getNome(), codigoIbge, tipos, ativos, desabilitados, truncado, Instant.now(), "CNES (DATASUS / MS), API de dados abertos");
        }));
    }

    private boolean lerTodas(int tipo, int municipio6, Map<String, CnesEstabelecimentosClient.FichaEstabelecimento> destino) {
        int tamanho = 20;
        List<CnesEstabelecimentosClient.FichaEstabelecimento> primeira = this.cnes.paginaMunicipio(tipo, municipio6, 0);
        PerfilTerritorialService.guardar(tipo, primeira, destino);
        if (primeira.size() < tamanho) {
            return false;
        }
        List<CnesEstabelecimentosClient.FichaEstabelecimento> segunda = this.cnes.paginaMunicipio(tipo, municipio6, 1);
        boolean porRegistro = !segunda.isEmpty() && segunda.get(0).codigoCnes().equals(primeira.get(1).codigoCnes());
        PerfilTerritorialService.guardar(tipo, segunda, destino);
        if (!porRegistro && segunda.size() < tamanho) {
            return false;
        }
        int passo = porRegistro ? tamanho : 1;
        int offset = porRegistro ? tamanho : 2;
        int lidos = primeira.size() + segunda.size();
        while (lidos < 1000) {
            List<CnesEstabelecimentosClient.FichaEstabelecimento> pagina = this.cnes.paginaMunicipio(tipo, municipio6, offset);
            PerfilTerritorialService.guardar(tipo, pagina, destino);
            lidos += pagina.size();
            if (pagina.size() < tamanho) {
                return false;
            }
            offset += passo;
        }
        return true;
    }

    private static void guardar(int tipo, List<CnesEstabelecimentosClient.FichaEstabelecimento> pagina, Map<String, CnesEstabelecimentosClient.FichaEstabelecimento> destino) {
        for (CnesEstabelecimentosClient.FichaEstabelecimento f : pagina) {
            if (f.codigoTipoUnidade() != tipo) {
                throw new IllegalStateException("A API do CNES devolveu registro fora do tipo pedido.");
            }
            destino.putIfAbsent(f.codigoCnes(), f);
        }
    }

    static String porte(Long populacao) {
        if (populacao == null) {
            return null;
        }
        if (populacao <= 20000L) {
            return "Pequeno porte I";
        }
        if (populacao <= 50000L) {
            return "Pequeno porte II";
        }
        if (populacao <= 100000L) {
            return "M\u00e9dio porte";
        }
        if (populacao <= 900000L) {
            return "Grande porte";
        }
        return "Metr\u00f3pole";
    }

    static BigDecimal densidade(Long populacao, BigDecimal areaKm2) {
        if (populacao == null || areaKm2 == null || areaKm2.signum() <= 0) {
            return null;
        }
        return BigDecimal.valueOf(populacao).divide(areaKm2, 1, RoundingMode.HALF_UP);
    }

    private BigDecimal lerArea(boolean municipio, int codigo) {
        JsonNode r = this.ibge.metadadosMalha(municipio ? "municipios" : "estados", codigo);
        if (r == null || !r.isArray() || r.isEmpty()) {
            return null;
        }
        String dimensao = r.get(0).path("area").path("dimensao").asText("");
        return dimensao.isBlank() ? null : new BigDecimal(dimensao);
    }

    private List<Integer> tiposDe(String indicador) {
        String bruto = this.catalogo.parametroOrigem(indicador);
        if (bruto == null || !bruto.startsWith("tipos=")) {
            return List.of();
        }
        ArrayList<Integer> tipos = new ArrayList<Integer>();
        for (String t : bruto.substring("tipos=".length()).split("\\|")) {
            tipos.add(Integer.parseInt(t.trim()));
        }
        return tipos;
    }

    private <T> T esperar(Future<T> futuro, String fonte, List<String> avisos) {
        try {
            return futuro.get(ESPERA_FONTE.toSeconds(), TimeUnit.SECONDS);
        }
        catch (TimeoutException e) {
            futuro.cancel(true);
            avisos.add(fonte + ": sem resposta em " + ESPERA_FONTE.toSeconds() + " s.");
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            avisos.add(fonte + ": consulta interrompida.");
        }
        catch (ExecutionException e) {
            log.warn("{} indispon\u00edvel: {}", (Object)fonte, (Object)(e.getCause() != null ? e.getCause().getMessage() : e.getMessage()));
            avisos.add(fonte + ": fonte n\u00e3o respondeu.");
        }
        return null;
    }

    private <T> T guardado(String chave, Duration validade, Supplier<T> consulta) {
        Guardado<?> g = this.cache.get(chave);
        if (g != null && g.expira().isAfter(Instant.now())) {
            return (T)g.valor();
        }
        T valor = consulta.get();
        if (valor != null) {
            this.cache.put(chave, new Guardado<T>(valor, Instant.now().plus(validade)));
        }
        return valor;
    }

    public record Perfil(Integer codigoIbge, String nivel, Long populacao, Integer anoPopulacao, BigDecimal areaKm2, BigDecimal densidade, String porte, String criterioPorte, String regiaoSaude, String codigoRegiaoSaude, String macrorregiaoSaude, String fonteArea, String fonteRegiao, List<String> avisos) {
    }

    public record ListaEstabelecimentos(String indicador, String nome, Integer codigoIbge, List<Integer> tipos, List<CnesEstabelecimentosClient.FichaEstabelecimento> itens, int desabilitados, boolean truncado, Instant consultadoEm, String fonte) {
    }

    private record Guardado<T>(T valor, Instant expira) {
    }
}

