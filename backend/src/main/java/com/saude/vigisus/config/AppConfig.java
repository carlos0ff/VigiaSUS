package com.saude.vigisus.config;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class AppConfig
implements WebMvcConfigurer {
    @Value(value="${datasus.api.base-url:https://apidadosabertos.saude.gov.br}")
    private String datasusBaseUrl;
    @Value(value="${transparencia.api.base-url:https://api.portaldatransparencia.gov.br/api-de-dados}")
    private String transparenciaBaseUrl;
    @Value(value="${tcu.api.base-url:https://certidoes-apf.apps.tcu.gov.br}")
    private String tcuBaseUrl;
    @Value(value="${dados.abertos.saude.base-url:https://dadosabertos.saude.gov.br}")
    private String dadosAbertosBaseUrl;
    @Value(value="${ibge.api.base-url:https://servicodados.ibge.gov.br}")
    private String ibgeBaseUrl;

    @Bean
    public RestClient datasusRestClient() {
        return RestClient.builder().baseUrl(this.datasusBaseUrl).defaultHeader("Accept", "application/json").build();
    }

    @Bean
    public RestClient transparenciaRestClient() {
        return RestClient.builder().baseUrl(this.transparenciaBaseUrl).defaultHeader("Accept", "application/json").build();
    }

    @Bean
    public RestClient tcuRestClient() {
        return RestClient.builder().baseUrl(this.tcuBaseUrl).defaultHeader("Accept", "application/json").build();
    }

    @Bean
    public RestClient dadosAbertosRestClient() {
        return RestClient.builder().baseUrl(this.dadosAbertosBaseUrl).defaultHeader("Accept", "application/json").build();
    }

    @Bean
    public RestClient ibgeRestClient() {
        return RestClient.builder().baseUrl(this.ibgeBaseUrl).defaultHeader("Accept", "application/json").requestFactory(this.bufferAmpliado()).build();
    }

    private SimpleClientHttpRequestFactory bufferAmpliado() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(15L));
        factory.setReadTimeout(Duration.ofMinutes(2L));
        return factory;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**").allowedOriginPatterns("*").allowedMethods("GET", "POST", "OPTIONS");
    }
}

