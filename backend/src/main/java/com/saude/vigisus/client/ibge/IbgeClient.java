package com.saude.vigisus.client.ibge;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class IbgeClient {
    private static final String AGREGADO_POPULACAO = "6579";
    private static final String VARIAVEL_POPULACAO = "9324";
    private final RestClient restClient;

    public IbgeClient(@Qualifier(value="ibgeRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public JsonNode listarEstados() {
        return this.restClient.get().uri("/api/v1/localidades/estados?orderBy=nome", new Object[0]).retrieve().body(JsonNode.class);
    }

    public JsonNode listarMunicipios() {
        return this.restClient.get().uri("/api/v1/localidades/municipios?orderBy=nome", new Object[0]).retrieve().body(JsonNode.class);
    }

    public JsonNode populacaoMunicipios() {
        return this.restClient.get().uri("/api/v3/agregados/{agregado}/periodos/-1/variaveis/{variavel}?localidades=N6[all]", AGREGADO_POPULACAO, VARIAVEL_POPULACAO).retrieve().body(JsonNode.class);
    }

    public JsonNode agregado(String agregado, String periodos, String variaveis, String nivel) {
        return this.restClient.get().uri("/api/v3/agregados/{agregado}/periodos/{periodos}/variaveis/{variaveis}?localidades={nivel}[all]", agregado, periodos, variaveis, nivel).retrieve().body(JsonNode.class);
    }

    public byte[] malhaDoBrasil(String intrarregiao) {
        return this.restClient.get().uri("/api/v3/malhas/paises/BR?formato={formato}&qualidade=minima&intrarregiao={nivel}", "application/vnd.geo+json", intrarregiao).retrieve().body(byte[].class);
    }

    public JsonNode metadadosMalha(String nivel, int codigo) {
        return this.restClient.get().uri("/api/v3/malhas/{nivel}/{codigo}/metadados", nivel, codigo).retrieve().body(JsonNode.class);
    }

    public boolean disponivel() {
        try {
            JsonNode estados = this.listarEstados();
            return estados != null && estados.isArray() && !estados.isEmpty();
        }
        catch (Exception e) {
            return false;
        }
    }
}

