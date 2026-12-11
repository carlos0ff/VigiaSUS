package com.saude.vigisus.config;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class SiconfiConfig {
    @Bean
    public RestClient siconfiRestClient(@Value(value="${siconfi.api.base-url:https://apidatalake.tesouro.gov.br/ords/siconfi/tt}") String baseUrl) {
        SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(Duration.ofSeconds(10L));
        fabrica.setReadTimeout(Duration.ofSeconds(30L));
        return RestClient.builder().baseUrl(baseUrl).defaultHeader("Accept", "application/json").requestFactory(fabrica).build();
    }
}

