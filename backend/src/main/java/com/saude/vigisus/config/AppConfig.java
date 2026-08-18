package com.saude.vigisus.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Configuração central de infraestrutura HTTP e CORS do VigiaSUS.
 *
 * <p>Registra um {@link RestClient} nomeado para cada API externa consumida
 * e libera CORS para o frontend Angular em qualquer origem (desenvolvimento e produção).</p>
 *
 * <p>As URLs base podem ser sobrescritas via propriedades de ambiente, útil
 * para apontar para ambientes de homologação sem rebuild da imagem.</p>
 */
@Configuration
public class AppConfig implements WebMvcConfigurer {

    @Value("${datasus.api.base-url:https://apidadosabertos.saude.gov.br}")
    private String datasusBaseUrl;

    @Value("${transparencia.api.base-url:https://api.portaldatransparencia.gov.br/api-de-dados}")
    private String transparenciaBaseUrl;

    @Value("${tcu.api.base-url:https://certidoes-apf.apps.tcu.gov.br}")
    private String tcuBaseUrl;

    @Value("${dados.abertos.saude.base-url:https://dadosabertos.saude.gov.br}")
    private String dadosAbertosBaseUrl;

    /**
     * {@link RestClient} para as APIs CNES e BNAFAR/HORUS do Ministério da Saúde.
     *
     * @return cliente configurado com a URL base {@code datasus.api.base-url}
     */
    @Bean
    public RestClient datasusRestClient() {
        return RestClient.builder().baseUrl(datasusBaseUrl).defaultHeader("Accept", "application/json").build();
    }

    /**
     * {@link RestClient} para a API de Dados do Portal da Transparência.
     *
     * <p>A chave de acesso ({@code TRANSPARENCIA_API_KEY}) é injetada por
     * {@link com.saude.vigisus.client.transparencia.TransparenciaClient} no cabeçalho
     * de cada requisição, e não aqui, para evitar que o bean vaze a credencial.</p>
     *
     * @return cliente configurado com a URL base {@code transparencia.api.base-url}
     */
    @Bean
    public RestClient transparenciaRestClient() {
        return RestClient.builder().baseUrl(transparenciaBaseUrl).defaultHeader("Accept", "application/json").build();
    }

    /**
     * {@link RestClient} para a API de Certidões de Fornecedores do TCU.
     *
     * @return cliente configurado com a URL base {@code tcu.api.base-url}
     */
    @Bean
    public RestClient tcuRestClient() {
        return RestClient.builder()
                .baseUrl(tcuBaseUrl)
                .defaultHeader("Accept", "application/json")
                .build();
    }

    /**
     * {@link RestClient} compartilhado para o portal Dados Abertos Saúde (CKAN).
     *
     * <p>Usado tanto por {@link com.saude.vigisus.client.dadosabertos.DadosAbertosClient}
     * quanto por {@link com.saude.vigisus.client.dadosabertos.SiopsClient}.</p>
     *
     * @return cliente configurado com a URL base {@code dados.abertos.saude.base-url}
     */
    @Bean
    public RestClient dadosAbertosRestClient() {
        return RestClient.builder()
                .baseUrl(dadosAbertosBaseUrl)
                .defaultHeader("Accept", "application/json")
                .build();
    }

    /**
     * Libera CORS para todos os endpoints {@code /api/**}.
     *
     * <p>Permite qualquer origem e os métodos GET, POST e OPTIONS,
     * possibilitando que o frontend Angular acesse a API sem restrição de origem.</p>
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "OPTIONS");
    }
}
