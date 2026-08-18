package com.saude.vigisus.client.dadosabertos;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * Resposta da API CKAN do portal Dados Abertos Saúde para a ação {@code group_show}.
 *
 * @param success indica se a requisição foi processada com sucesso pela API
 * @param result  detalhes do grupo temático e seus datasets
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DadosAbertosResponse(
        boolean success,
        @JsonProperty("result") Result result
) {
    /**
     * Metadados do grupo temático retornado pela API CKAN.
     *
     * @param id           identificador interno do grupo
     * @param name         slug do grupo (ex.: {@code economia-da-saude})
     * @param displayName  nome de exibição
     * @param packageCount total de datasets no grupo
     * @param packages     lista resumida dos datasets
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Result(
            String id,
            String name,
            @JsonProperty("display_name") String displayName,
            @JsonProperty("package_count") int packageCount,
            List<Dataset> packages
    ) {}

    /**
     * Resumo de um dataset pertencente ao grupo temático.
     *
     * @param id               identificador UUID do dataset
     * @param name             slug do dataset
     * @param title            título legível
     * @param numResources     quantidade de arquivos/recursos vinculados
     * @param metadataModified data ISO-8601 da última modificação dos metadados
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Dataset(
            String id,
            String name,
            String title,
            @JsonProperty("num_resources") int numResources,
            @JsonProperty("metadata_modified") String metadataModified
    ) {}
}
