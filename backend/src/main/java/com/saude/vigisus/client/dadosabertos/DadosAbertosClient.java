package com.saude.vigisus.client.dadosabertos;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Optional;

/**
 * Cliente HTTP para o portal Dados Abertos Saúde (dadosabertos.saude.gov.br).
 *
 * <p>Consulta o grupo temático <em>economia-da-saude</em> via API CKAN,
 * listando os datasets disponíveis para análises econômicas do SUS.</p>
 */
@Component
public class DadosAbertosClient {

    private static final Logger log = LoggerFactory.getLogger(DadosAbertosClient.class);

    private final RestClient restClient;

    /**
     * @param restClient bean {@code dadosAbertosRestClient} pré-configurado com a URL base do portal
     */
    public DadosAbertosClient(@Qualifier("dadosAbertosRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * Lista os datasets do grupo temático "economia-da-saude" no portal Dados Abertos Saúde.
     *
     * @return resposta da API CKAN ou {@link Optional#empty()} se o portal estiver indisponível
     */
    public Optional<DadosAbertosResponse> buscarGrupoEconomiaSaude() 
    {
        try {
            DadosAbertosResponse response = restClient.get()
                    .uri("/api/3/action/group_show?id=economia-da-saude&include_datasets=true")
                    .retrieve()
                    .body(DadosAbertosResponse.class);
            return Optional.ofNullable(response);
        } catch (RestClientException e) {
            log.warn("Dados Abertos Saúde (economia-da-saude) indisponível: {}", e.getMessage());
            return Optional.empty();
        }
    }
}
