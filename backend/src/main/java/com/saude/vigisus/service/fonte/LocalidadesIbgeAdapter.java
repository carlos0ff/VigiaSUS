package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.JsonNode;
import com.saude.vigisus.client.ibge.IbgeClient;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Ingestão da malha político-administrativa e da população estimada do IBGE.
 *
 * <p>É a fonte de base territorial da plataforma: as 27 UFs e os mais de 5.500
 * municípios, com código IBGE, sigla, região e a população residente estimada
 * mais recente. Sem ela, os filtros territoriais não têm vocabulário comum e
 * nenhuma taxa por habitante pode ser calculada.</p>
 *
 * <p>A ingestão é idempotente porque {@link Localidade} usa o código IBGE como
 * chave primária: reexecutar sobrescreve o mesmo registro em vez de duplicá-lo.
 * A população é opcional — se o agregado estiver indisponível, os municípios
 * ainda são gravados e o campo permanece nulo, para que a interface não exiba
 * taxa calculada sobre denominador inexistente.</p>
 */
@Component
public class LocalidadesIbgeAdapter implements FonteAdapter {

    private static final Logger log = LoggerFactory.getLogger(LocalidadesIbgeAdapter.class);

    /** Código da fonte correspondente no catálogo {@code catalogo/fontes.csv}. */
    public static final String CODIGO = "ibge-localidades";

    private final IbgeClient client;
    private final LocalidadeRepository repository;

    /**
     * @param client     cliente HTTP do IBGE
     * @param repository repositório de localidades
     */
    public LocalidadesIbgeAdapter(IbgeClient client, LocalidadeRepository repository) {
        this.client = client;
        this.repository = repository;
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
        List<Localidade> localidades = new ArrayList<>();

        JsonNode estados = client.listarEstados();
        if (estados == null || !estados.isArray() || estados.isEmpty()) {
            throw new IllegalStateException("API de localidades do IBGE não retornou estados.");
        }
        for (JsonNode uf : estados) {
            localidades.add(Localidade.builder()
                    .codigoIbge(uf.path("id").asInt())
                    .nome(uf.path("nome").asText())
                    .tipo("UF")
                    .siglaUf(uf.path("sigla").asText())
                    .regiao(uf.path("regiao").path("nome").asText(null))
                    .build());
        }

        JsonNode municipios = client.listarMunicipios();
        if (municipios == null || !municipios.isArray() || municipios.isEmpty()) {
            throw new IllegalStateException("API de localidades do IBGE não retornou municípios.");
        }
        Populacoes populacoes = carregarPopulacoes();

        for (JsonNode municipio : municipios) {
            int codigo = municipio.path("id").asInt();
            JsonNode uf = municipio.path("microrregiao").path("mesorregiao").path("UF");
            if (uf.isMissingNode() || uf.isNull() || !uf.has("sigla")) {
                // Municípios recentes (Boa Esperança do Norte/MT, 2023) vêm sem microrregião;
                // a UF fica na região geográfica imediata.
                uf = municipio.path("regiao-imediata").path("regiao-intermediaria").path("UF");
            }

            localidades.add(Localidade.builder()
                    .codigoIbge(codigo)
                    .nome(municipio.path("nome").asText())
                    .tipo("MUNICIPIO")
                    .siglaUf(uf.path("sigla").asText(null))
                    .codigoUf(uf.path("id").isMissingNode() ? null : uf.path("id").asInt())
                    .regiao(uf.path("regiao").path("nome").asText(null))
                    .populacao(populacoes.porMunicipio().get(codigo))
                    .anoPopulacao(populacoes.ano())
                    .build());
        }

        repository.saveAll(localidades);

        long total = localidades.size();
        return new ResultadoSincronizacao(total, total, 0,
                populacoes.ano() != null ? "População de " + populacoes.ano() : null);
    }

    /**
     * População estimada por município e o ano a que ela se refere.
     *
     * @param porMunicipio mapa de código IBGE para população
     * @param ano          ano de referência, nulo quando o agregado não pôde ser lido
     */
    private record Populacoes(Map<Integer, Long> porMunicipio, Integer ano) {
    }

    /**
     * Lê a população estimada por município.
     *
     * <p>Falhas aqui são registradas e engolidas de propósito: a malha
     * territorial é mais importante que o denominador, e um agregado fora do ar
     * não deve impedir o cadastro dos municípios.</p>
     *
     * @return populações por código IBGE; mapa vazio e ano nulo se o agregado falhar
     */
    private Populacoes carregarPopulacoes() {
        Map<Integer, Long> populacoes = new HashMap<>();
        Integer ano = null;

        try {
            JsonNode resposta = client.populacaoMunicipios();
            if (resposta == null || !resposta.isArray() || resposta.isEmpty()) {
                return new Populacoes(populacoes, null);
            }

            for (JsonNode resultado : resposta.get(0).path("resultados")) {
                for (JsonNode serie : resultado.path("series")) {
                    int codigo = serie.path("localidade").path("id").asInt();
                    JsonNode valores = serie.path("serie");

                    Iterator<String> anos = valores.fieldNames();
                    while (anos.hasNext()) {
                        String anoSerie = anos.next();
                        String valor = valores.path(anoSerie).asText();
                        if (valor.matches("\\d+")) {
                            populacoes.put(codigo, Long.parseLong(valor));
                            ano = Integer.parseInt(anoSerie);
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.warn("População do IBGE indisponível nesta execução ({}); municípios serão gravados sem denominador.",
                    e.getMessage());
        }
        return new Populacoes(populacoes, ano);
    }
}
