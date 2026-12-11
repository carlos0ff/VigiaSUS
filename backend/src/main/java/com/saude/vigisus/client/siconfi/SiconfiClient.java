package com.saude.vigisus.client.siconfi;

import com.fasterxml.jackson.databind.JsonNode;
import com.saude.vigisus.client.siconfi.RitmoRequisicoes;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class SiconfiClient {
    private static final Logger log = LoggerFactory.getLogger(SiconfiClient.class);
    public static final String ANEXO_DESPESA_POR_FUNCAO = "DCA-Anexo I-E";
    public static final String ANEXO_RECEITAS = "DCA-Anexo I-C";
    public static final String FUNCAO_SAUDE = "10 - Sa\u00fade";
    public static final String CONTA_TOTAL = "Despesas Exceto Intraor\u00e7ament\u00e1rias";
    private static final int TENTATIVAS = 4;
    private static final int PAUSAS_POR_CONSULTA = 12;
    private final RestClient restClient;
    private final RitmoRequisicoes ritmo;

    public SiconfiClient(@Qualifier(value="siconfiRestClient") RestClient restClient, RitmoRequisicoes ritmo) {
        this.restClient = restClient;
        this.ritmo = ritmo;
    }

    public Optional<Map<String, BigDecimal>> declaracao(int exercicio, int codigoIbge) {
        JsonNode resposta = this.consultar(exercicio, codigoIbge, 4);
        JsonNode itens = resposta.path("items");
        if (!itens.isArray() || itens.isEmpty()) {
            return Optional.empty();
        }
        if (resposta.path("hasMore").asBoolean(false)) {
            throw new IllegalStateException("DCA de " + codigoIbge + "/" + exercicio + " veio paginada.");
        }
        HashMap<String, BigDecimal> valores = new HashMap<String, BigDecimal>();
        for (JsonNode item : itens) {
            String anexo = item.path("anexo").asText();
            String coluna = item.path("coluna").asText();
            BigDecimal valor = item.path("valor").decimalValue();
            valores.put(SiconfiClient.chave(anexo, item.path("conta").asText(), coluna), valor);
            String codigo = item.path("cod_conta").asText("");
            if (codigo.isBlank()) continue;
            valores.put(SiconfiClient.chave(anexo, codigo, coluna), valor);
        }
        return Optional.of(valores);
    }

    public static String chave(String anexo, String conta, String coluna) {
        return anexo.trim() + "#" + conta.trim() + "|" + coluna.trim();
    }

    public boolean disponivel() {
        try {
            return this.consultar(2024, 2800308, 1).path("items").isArray();
        }
        catch (Exception e) {
            return false;
        }
    }

    private JsonNode consultar(int exercicio, int codigoIbge, int tentativas) {
        RestClientException ultima = null;
        int pausas = 0;
        int tentativa = 1;
        while (tentativa <= tentativas) {
            try {
                this.ritmo.aguardarVez();
                JsonNode resposta = this.restClient.get().uri("/dca?an_exercicio={ano}&id_ente={ente}", exercicio, codigoIbge).retrieve().body(JsonNode.class);
                this.ritmo.sucesso();
                if (resposta != null) {
                    return resposta;
                }
            }
            catch (HttpClientErrorException.TooManyRequests e) {
                ultima = e;
                if (++pausas > 12) break;
                long espera = this.ritmo.limiteExcedido();
                log.debug("SICONFI limitou o ritmo; pausa de {} ms (intervalo agora {} ms)", (Object)espera, (Object)this.ritmo.intervaloMs());
                continue;
            }
            catch (RestClientException e) {
                ultima = e;
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Consulta ao SICONFI interrompida", e);
            }
            if (tentativa++ == tentativas) break;
            try {
                Thread.sleep(1000L << tentativa - 2);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Consulta ao SICONFI interrompida", e);
            }
        }
        throw new IllegalStateException(String.format("SICONFI falhou para %d/%d: %s", codigoIbge, exercicio, ultima != null ? ultima.getMessage() : "resposta vazia"));
    }
}

