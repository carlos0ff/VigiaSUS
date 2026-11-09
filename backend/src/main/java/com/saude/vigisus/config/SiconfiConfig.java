package com.saude.vigisus.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Cliente HTTP da API de dados abertos do SICONFI (Tesouro Nacional).
 *
 * <p>Fica numa classe própria, e não em {@link AppConfig}, para que a nova
 * integração não se misture às demais configurações de cliente.</p>
 */
@Configuration
public class SiconfiConfig {

    /**
     * @param baseUrl endereço base da API do SICONFI
     * @return cliente com tempos de espera curtos: são milhares de consultas
     *         pequenas, e uma que trava não pode segurar a execução inteira
     */
    @Bean
    public RestClient siconfiRestClient(
            @Value("${siconfi.api.base-url:https://apidatalake.tesouro.gov.br/ords/siconfi/tt}") String baseUrl) {
        SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(Duration.ofSeconds(10));
        fabrica.setReadTimeout(Duration.ofSeconds(30));

        return RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Accept", "application/json")
                .requestFactory(fabrica)
                .build();
    }
}
