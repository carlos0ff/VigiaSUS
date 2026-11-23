package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.JsonNode;
import com.saude.vigisus.client.ibge.IbgeClient;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.service.fonte.ContextoIngestao;
import com.saude.vigisus.service.fonte.FonteAdapter;
import com.saude.vigisus.service.fonte.ResultadoSincronizacao;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class LocalidadesIbgeAdapter
implements FonteAdapter {
    private static final Logger log = LoggerFactory.getLogger(LocalidadesIbgeAdapter.class);
    public static final String CODIGO = "ibge-localidades";
    private final IbgeClient client;
    private final LocalidadeRepository repository;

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
        return this.client.disponivel();
    }

    @Override
    public ResultadoSincronizacao sincronizar(ContextoIngestao contexto) {
        ArrayList<Localidade> localidades = new ArrayList<Localidade>();
        JsonNode estados = this.client.listarEstados();
        if (estados == null || !estados.isArray() || estados.isEmpty()) {
            throw new IllegalStateException("API de localidades do IBGE n\u00e3o retornou estados.");
        }
        for (JsonNode uf : estados) {
            localidades.add(Localidade.builder().codigoIbge(uf.path("id").asInt()).nome(uf.path("nome").asText()).tipo("UF").siglaUf(uf.path("sigla").asText()).regiao(uf.path("regiao").path("nome").asText(null)).build());
        }
        JsonNode municipios = this.client.listarMunicipios();
        if (municipios == null || !municipios.isArray() || municipios.isEmpty()) {
            throw new IllegalStateException("API de localidades do IBGE n\u00e3o retornou munic\u00edpios.");
        }
        Populacoes populacoes = this.carregarPopulacoes();
        for (JsonNode municipio : municipios) {
            int codigo = municipio.path("id").asInt();
            JsonNode uf = municipio.path("microrregiao").path("mesorregiao").path("UF");
            if (uf.isMissingNode() || uf.isNull() || !uf.has("sigla")) {
                uf = municipio.path("regiao-imediata").path("regiao-intermediaria").path("UF");
            }
            localidades.add(Localidade.builder().codigoIbge(codigo).nome(municipio.path("nome").asText()).tipo("MUNICIPIO").siglaUf(uf.path("sigla").asText(null)).codigoUf(uf.path("id").isMissingNode() ? null : Integer.valueOf(uf.path("id").asInt())).regiao(uf.path("regiao").path("nome").asText(null)).populacao(populacoes.porMunicipio().get(codigo)).anoPopulacao(populacoes.ano()).build());
        }
        this.repository.saveAll(localidades);
        long total = localidades.size();
        return new ResultadoSincronizacao(total, total, 0L, populacoes.ano() != null ? "Popula\u00e7\u00e3o de " + populacoes.ano() : null);
    }

    private Populacoes carregarPopulacoes() {
        HashMap<Integer, Long> populacoes = new HashMap<Integer, Long>();
        Integer ano = null;
        try {
            JsonNode resposta = this.client.populacaoMunicipios();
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
                        if (!valor.matches("\\d+")) continue;
                        populacoes.put(codigo, Long.parseLong(valor));
                        ano = Integer.parseInt(anoSerie);
                    }
                }
            }
        }
        catch (Exception e) {
            log.warn("Popula\u00e7\u00e3o do IBGE indispon\u00edvel nesta execu\u00e7\u00e3o ({}); munic\u00edpios ser\u00e3o gravados sem denominador.", (Object)e.getMessage());
        }
        return new Populacoes(populacoes, ano);
    }

    private record Populacoes(Map<Integer, Long> porMunicipio, Integer ano) {
    }
}

