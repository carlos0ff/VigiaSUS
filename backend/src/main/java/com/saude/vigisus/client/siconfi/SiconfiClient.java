package com.saude.vigisus.client.siconfi;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Consulta à Declaração de Contas Anuais (DCA) no SICONFI.
 *
 * <p>Usa o Anexo I-E, despesa por função e subfunção, de onde sai a função 10
 * (Saúde) de cada município, separada em empenhado, liquidado e pago. A API
 * só filtra por ente: não há como pedir apenas a linha da saúde, então cada
 * consulta traz o anexo inteiro, de cerca de 100 KB, e a linha é escolhida
 * aqui.</p>
 *
 * <p>Município que não entregou a declaração devolve lista vazia — o que não é
 * despesa zero. O retorno distingue os dois casos.</p>
 */
@Component
public class SiconfiClient {

    /** Anexo da DCA com a despesa por função. */
    public static final String ANEXO_DESPESA_POR_FUNCAO = "DCA-Anexo I-E";

    /** Rótulo da função saúde no anexo. */
    private static final String FUNCAO_SAUDE = "10 - Saúde";

    private static final int TENTATIVAS = 3;

    private final RestClient restClient;

    public SiconfiClient(@Qualifier("siconfiRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * Despesa em saúde declarada por um município num exercício.
     *
     * @param exercicio  ano da declaração
     * @param codigoIbge código IBGE de 7 dígitos
     * @return valor de cada coluna (empenhado, liquidado, pago...), ou vazio se
     *         o município não entregou a declaração daquele ano
     * @throws IllegalStateException quando a API falha após as retentativas
     */
    public Optional<Map<String, BigDecimal>> despesaSaude(int exercicio, int codigoIbge) {
        JsonNode resposta = consultar(exercicio, codigoIbge);
        JsonNode itens = resposta.path("items");
        if (!itens.isArray() || itens.isEmpty()) return Optional.empty();

        Map<String, BigDecimal> colunas = new HashMap<>();
        for (JsonNode item : itens) {
            if (FUNCAO_SAUDE.equals(item.path("conta").asText())) {
                colunas.put(item.path("coluna").asText(), item.path("valor").decimalValue());
            }
        }
        // Declaração entregue sem a linha da saúde é diferente de não declarar:
        // devolve mapa vazio, que o adaptador trata como valor ausente.
        return Optional.of(colunas);
    }

    /** @return {@code true} se a API responde para um ente conhecido */
    public boolean disponivel() {
        try {
            return consultar(2024, 2800308).path("items").isArray();
        } catch (Exception e) {
            return false;
        }
    }

    private JsonNode consultar(int exercicio, int codigoIbge) {
        RestClientException ultima = null;
        for (int tentativa = 1; tentativa <= TENTATIVAS; tentativa++) {
            try {
                JsonNode resposta = restClient.get()
                        .uri("/dca?an_exercicio={ano}&no_anexo={anexo}&id_ente={ente}",
                                exercicio, ANEXO_DESPESA_POR_FUNCAO, codigoIbge)
                        .retrieve()
                        .body(JsonNode.class);
                if (resposta != null) return resposta;
            } catch (RestClientException e) {
                ultima = e;
            }
            try {
                Thread.sleep(500L << (tentativa - 1));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Consulta ao SICONFI interrompida", e);
            }
        }
        throw new IllegalStateException(String.format("SICONFI falhou para %d/%d após %d tentativas: %s",
                codigoIbge, exercicio, TENTATIVAS, ultima != null ? ultima.getMessage() : "resposta vazia"));
    }
}
