package com.saude.vigisus.client.tcu;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Optional;

/**
 * Cliente HTTP para a API de Certidões de Fornecedores do TCU (Tribunal de Contas da União).
 *
 * <p>Consulta o sistema APF (Administração Pública Federal) para verificar se o CNPJ
 * de um estabelecimento possui registro de inidoneidade ou outras sanções.</p>
 */
@Component
public class TcuClient {

    private static final Logger log = LoggerFactory.getLogger(TcuClient.class);

    private final RestClient restClient;

    /**
     * @param restClient bean {@code tcuRestClient} pré-configurado com a URL base da API do TCU
     */
    public TcuClient(@Qualifier("tcuRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * Verifica a situação de um CNPJ no cadastro de fornecedores sancionados do TCU.
     *
     * <p>O CNPJ é normalizado (remoção de {@code . - /}) antes de enviar à API,
     * pois a API aceita apenas dígitos numéricos.</p>
     *
     * @param cnpj CNPJ do estabelecimento, com ou sem máscara
     * @return {@link TcuResponse} com o resultado da consulta, ou
     *         {@link Optional#empty()} se o CNPJ for nulo/em branco ou a API estiver indisponível
     */
    public Optional<TcuResponse> verificarCnpj(String cnpj) {
        if (cnpj == null || cnpj.isBlank()) return Optional.empty();
        String cnpjLimpo = cnpj.replaceAll("[.\\-/]", "");
        try {
            TcuResponse response = restClient.get()
                    .uri("/api/v1/fornecedor/pesquisar?cnpj={cnpj}", cnpjLimpo)
                    .retrieve()
                    .body(TcuResponse.class);
            return Optional.ofNullable(response);
        } catch (RestClientException e) {
            log.warn("TCU Certidões indisponível para CNPJ {}: {}", cnpj, e.getMessage());
            return Optional.empty();
        }
    }
}
