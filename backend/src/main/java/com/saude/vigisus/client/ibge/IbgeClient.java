package com.saude.vigisus.client.ibge;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Cliente da API pública de dados do IBGE (servicodados.ibge.gov.br).
 *
 * <p>Atende dois endpoints: a malha político-administrativa (UFs e municípios,
 * API de Localidades v1) e a população residente estimada (API de Agregados v3,
 * agregado 6579). O retorno é entregue como {@link JsonNode} porque os agregados
 * do IBGE têm forma variável conforme o nível territorial consultado, e mapear
 * tudo em records acrescentaria mais acoplamento do que clareza.</p>
 *
 * <p>Nenhum dos endpoints exige credencial.</p>
 */
@Component
public class IbgeClient {

    /** Agregado "População residente estimada" na API de agregados. */
    private static final String AGREGADO_POPULACAO = "6579";

    /** Variável de população dentro do agregado 6579. */
    private static final String VARIAVEL_POPULACAO = "9324";

    private final RestClient restClient;

    /**
     * @param restClient cliente HTTP configurado com a base do IBGE
     */
    public IbgeClient(@Qualifier("ibgeRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * Lista as 27 unidades federativas com região e sigla.
     *
     * @return array JSON de estados
     */
    public JsonNode listarEstados() {
        return restClient.get()
                .uri("/api/v1/localidades/estados?orderBy=nome")
                .retrieve()
                .body(JsonNode.class);
    }

    /**
     * Lista todos os municípios brasileiros com o respectivo estado aninhado.
     *
     * @return array JSON de municípios
     */
    public JsonNode listarMunicipios() {
        return restClient.get()
                .uri("/api/v1/localidades/municipios?orderBy=nome")
                .retrieve()
                .body(JsonNode.class);
    }

    /**
     * Busca a população residente estimada mais recente de todos os municípios.
     *
     * @return array JSON no formato da API de agregados v3
     */
    public JsonNode populacaoMunicipios() {
        return restClient.get()
                .uri("/api/v3/agregados/{agregado}/periodos/-1/variaveis/{variavel}?localidades=N6[all]",
                        AGREGADO_POPULACAO, VARIAVEL_POPULACAO)
                .retrieve()
                .body(JsonNode.class);
    }

    /**
     * Consulta uma série da API de agregados em um nível territorial.
     *
     * @param agregado  id do agregado (ex.: {@code 5938} para PIB municipal)
     * @param periodos  recorte de períodos aceito pela API (ex.: {@code -6} para os seis últimos)
     * @param variaveis ids de variáveis separados por barra vertical (ex.: {@code 37|525})
     * @param nivel     nível territorial (ex.: {@code N6} para municípios)
     * @return array JSON com um objeto por variável solicitada
     */
    public JsonNode agregado(String agregado, String periodos, String variaveis, String nivel) {
        return restClient.get()
                .uri("/api/v3/agregados/{agregado}/periodos/{periodos}/variaveis/{variaveis}?localidades={nivel}[all]",
                        agregado, periodos, variaveis, nivel)
                .retrieve()
                .body(JsonNode.class);
    }

    /**
     * Baixa a malha geográfica oficial do país, subdividida no nível pedido.
     *
     * <p>Devolve os bytes crus do GeoJSON: o arquivo só é repassado ao mapa,
     * e montar milhares de polígonos como objetos Java para depois
     * serializá-los de novo seria trabalho sem efeito.</p>
     *
     * @param intrarregiao {@code municipio} ou {@code UF}
     * @return GeoJSON com uma feição por localidade, identificada por {@code codarea}
     */
    public byte[] malhaDoBrasil(String intrarregiao) {
        // O formato vai como variável, não escrito no modelo: o "+" precisa chegar
        // codificado uma única vez. Escrito como "%2B" no modelo, o Spring codifica
        // o "%" de novo, o IBGE não reconhece o formato e devolve SVG.
        return restClient.get()
                .uri("/api/v3/malhas/paises/BR?formato={formato}&qualidade=minima&intrarregiao={nivel}",
                        "application/vnd.geo+json", intrarregiao)
                .retrieve()
                .body(byte[].class);
    }

    /**
     * Metadados da malha de uma localidade: área territorial oficial e centroide.
     *
     * @param nivel  {@code municipios} ou {@code estados}
     * @param codigo código IBGE da localidade
     * @return array JSON com um objeto, cujo campo {@code area.dimensao} traz a área em km²
     */
    public JsonNode metadadosMalha(String nivel, int codigo) {
        return restClient.get()
                .uri("/api/v3/malhas/{nivel}/{codigo}/metadados", nivel, codigo)
                .retrieve()
                .body(JsonNode.class);
    }

    /**
     * Verifica se a API responde, sem processar o corpo completo.
     *
     * @return {@code true} se o endpoint de estados respondeu com conteúdo
     */
    public boolean disponivel() {
        try {
            JsonNode estados = listarEstados();
            return estados != null && estados.isArray() && !estados.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }
}
