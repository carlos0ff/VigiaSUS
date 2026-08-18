package com.saude.vigisus.client.dadosabertos;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * Resposta da API CKAN para o dataset SIOPS no portal Dados Abertos Saúde.
 *
 * @param success indica se a requisição foi bem-sucedida
 * @param result  metadados do dataset e seus recursos para download
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SiopsResponse(
        boolean success,
        @JsonProperty("result") Result result
) {
    /**
     * Metadados do dataset SIOPS retornados pela API CKAN.
     *
     * @param id        identificador UUID do dataset
     * @param name      slug do dataset ({@code siops})
     * @param title     título legível
     * @param notes     descrição textual do dataset
     * @param resources lista de arquivos disponíveis para download
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Result(
            String id,
            String name,
            String title,
            String notes,
            List<Resource> resources
    ) {}

    /**
     * Arquivo individual disponível no dataset SIOPS.
     *
     * @param id           identificador UUID do recurso
     * @param name         nome do arquivo
     * @param url          URL de download
     * @param format       formato do arquivo (CSV, XLSX, etc.)
     * @param description  descrição do conteúdo do recurso
     * @param lastModified data ISO-8601 da última modificação
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Resource(
            String id,
            String name,
            String url,
            String format,
            String description,
            @JsonProperty("last_modified") String lastModified
    ) {}
}
