package com.saude.vigisus.service.mapa;

import com.fasterxml.jackson.databind.JsonNode;
import com.saude.vigisus.client.cnes.CnesEstabelecimentosClient;
import com.saude.vigisus.client.cnes.CnesEstabelecimentosClient.FichaEstabelecimento;
import com.saude.vigisus.client.ibge.IbgeClient;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import com.saude.vigisus.service.indicador.CatalogoIndicadoresSeeder;
import com.saude.vigisus.service.indicador.EstabelecimentosCnesAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

/**
 * Dados de contexto da ficha territorial consultados sob demanda nas fontes oficiais.
 *
 * <p>Área territorial (malha do IBGE), região de saúde (Ministério da Saúde) e a
 * lista nominal de estabelecimentos do CNES não têm ingestão em lote: são
 * consultados quando a ficha é aberta e guardados em memória por algumas horas.
 * Falha de uma fonte deixa só aquele campo vazio, com o motivo em
 * {@code avisos}; nada é preenchido por estimativa.</p>
 */
@Service
public class PerfilTerritorialService {

    private static final Logger log = LoggerFactory.getLogger(PerfilTerritorialService.class);

    private static final Duration VALIDADE_PERFIL = Duration.ofHours(24);
    private static final Duration VALIDADE_LISTA = Duration.ofHours(1);
    private static final Duration ESPERA_FONTE = Duration.ofSeconds(20);

    /** Teto de registros lidos por tipo de unidade, contra paginação sem fim. */
    static final int MAXIMO_REGISTROS = 1_000;

    private final IbgeClient ibge;
    private final CnesEstabelecimentosClient cnes;
    private final LocalidadeRepository localidades;
    private final IndicadorRepository indicadores;
    private final CatalogoIndicadoresSeeder catalogo;

    private final Map<String, Guardado<?>> cache = new ConcurrentHashMap<>();
    private final ExecutorService consultas = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "perfil-territorial");
        t.setDaemon(true);
        return t;
    });

    public PerfilTerritorialService(IbgeClient ibge, CnesEstabelecimentosClient cnes,
                                    LocalidadeRepository localidades, IndicadorRepository indicadores,
                                    CatalogoIndicadoresSeeder catalogo) {
        this.ibge = ibge;
        this.cnes = cnes;
        this.localidades = localidades;
        this.indicadores = indicadores;
        this.catalogo = catalogo;
    }

    // ─── Contratos da API ───────────────────────────────────────────────────

    /**
     * Contexto territorial de um município ou estado.
     *
     * @param codigoIbge        código IBGE
     * @param nivel             {@code MUNICIPIO} ou {@code UF}
     * @param populacao         população usada na densidade
     * @param anoPopulacao      ano da população
     * @param areaKm2           área territorial oficial, em km²
     * @param densidade         habitantes por km²
     * @param porte             faixa populacional (só municípios)
     * @param criterioPorte     de onde vem a faixa
     * @param regiaoSaude       região de saúde (só municípios)
     * @param codigoRegiaoSaude código da região de saúde
     * @param macrorregiaoSaude macrorregião de saúde
     * @param fonteArea         procedência da área
     * @param fonteRegiao       procedência da região de saúde
     * @param avisos            fontes que não responderam
     */
    public record Perfil(Integer codigoIbge, String nivel, Long populacao, Integer anoPopulacao,
                         BigDecimal areaKm2, BigDecimal densidade, String porte, String criterioPorte,
                         String regiaoSaude, String codigoRegiaoSaude, String macrorregiaoSaude,
                         String fonteArea, String fonteRegiao, List<String> avisos) {
    }

    /**
     * Estabelecimentos ativos de um indicador do CNES num município.
     *
     * @param indicador     código do indicador
     * @param nome          nome do indicador
     * @param codigoIbge    município
     * @param tipos         tipos de unidade do CNES contados no indicador
     * @param itens         estabelecimentos ativos, por nome
     * @param desabilitados registros com motivo de desabilitação, omitidos como no indicador
     * @param truncado      se o teto de registros foi atingido
     * @param consultadoEm  quando a API do CNES foi consultada
     * @param fonte         procedência
     */
    public record ListaEstabelecimentos(String indicador, String nome, Integer codigoIbge, List<Integer> tipos,
                                        List<FichaEstabelecimento> itens, int desabilitados, boolean truncado,
                                        Instant consultadoEm, String fonte) {
    }

    private record Guardado<T>(T valor, Instant expira) {
    }

    // ─── Operações ──────────────────────────────────────────────────────────

    /**
     * @param codigoIbge código de 7 (município) ou 2 (UF) dígitos
     * @return o perfil, ou vazio se a localidade não estiver na base territorial
     */
    public Optional<Perfil> perfil(Integer codigoIbge) {
        Optional<Localidade> encontrada = localidades.findById(codigoIbge);
        if (encontrada.isEmpty()) return Optional.empty();
        Localidade l = encontrada.get();
        boolean municipio = "MUNICIPIO".equals(l.getTipo());

        Long populacao = municipio ? l.getPopulacao()
                : localidades.findByTipoAndSiglaUfOrderByNomeAsc("MUNICIPIO", l.getSiglaUf()).stream()
                        .map(Localidade::getPopulacao).filter(Objects::nonNull).reduce(Long::sum).orElse(null);
        Integer ano = municipio ? l.getAnoPopulacao()
                : localidades.findByTipoAndSiglaUfOrderByNomeAsc("MUNICIPIO", l.getSiglaUf()).stream()
                        .map(Localidade::getAnoPopulacao).filter(Objects::nonNull).findFirst().orElse(null);

        List<String> avisos = new ArrayList<>();
        Future<BigDecimal> area = consultas.submit(() ->
                guardado("area:" + codigoIbge, VALIDADE_PERFIL, () -> lerArea(municipio, codigoIbge)));
        Future<JsonNode> regiao = municipio
                ? consultas.submit(() -> guardado("regiao:" + codigoIbge, VALIDADE_PERFIL,
                        () -> cnes.regiaoSaude(codigoIbge / 10)))
                : null;

        BigDecimal areaKm2 = esperar(area, "Área territorial do IBGE", avisos);
        JsonNode r = regiao == null ? null : esperar(regiao, "Região de saúde do Ministério da Saúde", avisos);
        if (municipio && regiao != null && r == null && avisos.stream().noneMatch(a -> a.startsWith("Região"))) {
            avisos.add("Região de saúde: município não consta na tabela do Ministério da Saúde.");
        }

        return Optional.of(new Perfil(codigoIbge, l.getTipo(), populacao, ano, areaKm2,
                densidade(populacao, areaKm2),
                municipio ? porte(populacao) : null,
                municipio && populacao != null
                        ? "Faixas da Política Nacional de Assistência Social (PNAS/2004) sobre a população estimada do IBGE"
                        : null,
                r == null ? null : r.path("regiao_saude").asText(null),
                r == null ? null : r.path("codigo_regiao_saude").asText(null),
                r == null ? null : r.path("macrorregiao_saude").asText(null),
                "Malha territorial do IBGE (API de malhas v3)",
                municipio ? "Regiões e macrorregiões de saúde (Ministério da Saúde, API de dados abertos)" : null,
                avisos));
    }

    /**
     * @param codigoIbge município de 7 dígitos
     * @param indicador  código de um indicador da fonte CNES
     * @return a lista, ou vazio se o município ou o indicador não existirem
     * @throws IllegalStateException se a API do CNES falhar
     */
    public Optional<ListaEstabelecimentos> estabelecimentos(Integer codigoIbge, String indicador) {
        Optional<Localidade> municipio = localidades.findById(codigoIbge)
                .filter(l -> "MUNICIPIO".equals(l.getTipo()));
        Optional<Indicador> ind = indicadores.findByCodigo(indicador)
                .filter(i -> EstabelecimentosCnesAdapter.CODIGO.equals(i.getFonte().getCodigo()));
        if (municipio.isEmpty() || ind.isEmpty()) return Optional.empty();

        List<Integer> tipos = tiposDe(indicador);
        if (tipos.isEmpty()) return Optional.empty();

        return Optional.of(guardado("lista:" + codigoIbge + ":" + indicador, VALIDADE_LISTA, () -> {
            Map<String, FichaEstabelecimento> porCnes = new LinkedHashMap<>();
            boolean truncado = false;
            for (int tipo : tipos) {
                truncado |= lerTodas(tipo, codigoIbge / 10, porCnes);
            }
            List<FichaEstabelecimento> ativos = porCnes.values().stream().filter(f -> !f.desabilitado())
                    .sorted(Comparator.comparing((FichaEstabelecimento f) ->
                            Objects.requireNonNullElse(f.nomeFantasia(), Objects.requireNonNullElse(f.razaoSocial(), ""))))
                    .toList();
            int desabilitados = (int) porCnes.values().stream().filter(FichaEstabelecimento::desabilitado).count();
            return new ListaEstabelecimentos(indicador, ind.get().getNome(), codigoIbge, tipos, ativos,
                    desabilitados, truncado, Instant.now(), "CNES (DATASUS / MS), API de dados abertos");
        }));
    }

    /**
     * Lê todas as páginas de um tipo de unidade num município.
     *
     * <p>Em novembro de 2026 a API do CNES tratava {@code offset} como índice de
     * página ({@code offset=1} devolve os registros 21 a 40), e não como
     * deslocamento em registros. Para não depender disso, a semântica é
     * detectada comparando as duas primeiras respostas: se {@code offset=1}
     * começa no segundo registro de {@code offset=0}, é deslocamento.</p>
     *
     * @return {@code true} se o teto de registros foi atingido
     */
    private boolean lerTodas(int tipo, int municipio6, Map<String, FichaEstabelecimento> destino) {
        int tamanho = CnesEstabelecimentosClient.TAMANHO_PAGINA;
        List<FichaEstabelecimento> primeira = cnes.paginaMunicipio(tipo, municipio6, 0);
        guardar(tipo, primeira, destino);
        if (primeira.size() < tamanho) return false;

        List<FichaEstabelecimento> segunda = cnes.paginaMunicipio(tipo, municipio6, 1);
        boolean porRegistro = !segunda.isEmpty()
                && segunda.get(0).codigoCnes().equals(primeira.get(1).codigoCnes());
        guardar(tipo, segunda, destino);
        if (!porRegistro && segunda.size() < tamanho) return false;

        int passo = porRegistro ? tamanho : 1;
        int offset = porRegistro ? tamanho : 2;
        int lidos = primeira.size() + segunda.size();
        while (lidos < MAXIMO_REGISTROS) {
            List<FichaEstabelecimento> pagina = cnes.paginaMunicipio(tipo, municipio6, offset);
            guardar(tipo, pagina, destino);
            lidos += pagina.size();
            if (pagina.size() < tamanho) return false;
            offset += passo;
        }
        return true;
    }

    /** Mesma conferência do adaptador: a API ignora em silêncio filtro com nome errado. */
    private static void guardar(int tipo, List<FichaEstabelecimento> pagina, Map<String, FichaEstabelecimento> destino) {
        for (FichaEstabelecimento f : pagina) {
            if (f.codigoTipoUnidade() != tipo) {
                throw new IllegalStateException("A API do CNES devolveu registro fora do tipo pedido.");
            }
            destino.putIfAbsent(f.codigoCnes(), f);
        }
    }

    // ─── Regras puras ───────────────────────────────────────────────────────

    /**
     * Faixa populacional da PNAS/2004, usada também em políticas de saúde.
     *
     * @return a faixa, ou nulo sem população
     */
    static String porte(Long populacao) {
        if (populacao == null) return null;
        if (populacao <= 20_000) return "Pequeno porte I";
        if (populacao <= 50_000) return "Pequeno porte II";
        if (populacao <= 100_000) return "Médio porte";
        if (populacao <= 900_000) return "Grande porte";
        return "Metrópole";
    }

    /** Habitantes por km², com uma casa; nulo sem um dos termos. */
    static BigDecimal densidade(Long populacao, BigDecimal areaKm2) {
        if (populacao == null || areaKm2 == null || areaKm2.signum() <= 0) return null;
        return BigDecimal.valueOf(populacao).divide(areaKm2, 1, RoundingMode.HALF_UP);
    }

    // ─── Apoio ──────────────────────────────────────────────────────────────

    private BigDecimal lerArea(boolean municipio, int codigo) {
        JsonNode r = ibge.metadadosMalha(municipio ? "municipios" : "estados", codigo);
        if (r == null || !r.isArray() || r.isEmpty()) return null;
        String dimensao = r.get(0).path("area").path("dimensao").asText("");
        return dimensao.isBlank() ? null : new BigDecimal(dimensao);
    }

    private List<Integer> tiposDe(String indicador) {
        String bruto = catalogo.parametroOrigem(indicador);
        if (bruto == null || !bruto.startsWith("tipos=")) return List.of();
        List<Integer> tipos = new ArrayList<>();
        for (String t : bruto.substring("tipos=".length()).split("\\|")) tipos.add(Integer.parseInt(t.trim()));
        return tipos;
    }

    private <T> T esperar(Future<T> futuro, String fonte, List<String> avisos) {
        try {
            return futuro.get(ESPERA_FONTE.toSeconds(), TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            futuro.cancel(true);
            avisos.add(fonte + ": sem resposta em " + ESPERA_FONTE.toSeconds() + " s.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            avisos.add(fonte + ": consulta interrompida.");
        } catch (ExecutionException e) {
            log.warn("{} indisponível: {}", fonte, e.getCause() != null ? e.getCause().getMessage() : e.getMessage());
            avisos.add(fonte + ": fonte não respondeu.");
        }
        return null;
    }

    /** Lê do cache ou consulta; resultados nulos e falhas não são guardados. */
    @SuppressWarnings("unchecked")
    private <T> T guardado(String chave, Duration validade, Supplier<T> consulta) {
        Guardado<?> g = cache.get(chave);
        if (g != null && g.expira().isAfter(Instant.now())) return (T) g.valor();
        T valor = consulta.get();
        if (valor != null) cache.put(chave, new Guardado<>(valor, Instant.now().plus(validade)));
        return valor;
    }
}
