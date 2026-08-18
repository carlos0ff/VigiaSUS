package com.saude.vigisus.client.dadosabertos;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Optional;

/**
 * Cliente HTTP para o dataset SIOPS no portal Dados Abertos Saúde.
 *
 * <p>O SIOPS (Sistema de Informações sobre Orçamentos Públicos em Saúde) publica
 * dados de investimento em saúde por ente federativo. Este cliente recupera
 * os metadados e recursos disponíveis para o dataset.</p>
 */
@Component
public class SiopsClient {

    private static final Logger log = LoggerFactory.getLogger(SiopsClient.class);

    private final RestClient restClient;

    /**
     * @param restClient bean {@code dadosAbertosRestClient} pré-configurado com a URL base do portal
     */
    public SiopsClient(@Qualifier("dadosAbertosRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * Recupera os metadados e lista de recursos do dataset SIOPS.
     *
     * @return {@link SiopsResponse} com metadados e links de download, ou
     *         {@link Optional#empty()} se o portal estiver indisponível
     */
    public Optional<SiopsResponse> buscarDatasets() {
        try {
            SiopsResponse response = restClient.get()
                    .uri("/api/3/action/package_show?id=siops")
                    .retrieve()
                    .body(SiopsResponse.class);
            return Optional.ofNullable(response);
        } catch (RestClientException e) {
            log.warn("SIOPS (Dados Abertos Saúde) indisponível: {}", e.getMessage());
            return Optional.empty();
        }
    }
}
