package com.saude.vigisus.client.siconfi;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Consulta à Declaração de Contas Anuais (DCA) no SICONFI.
 *
 * <p>A API só responde por ente: não há consulta em lote nem filtro por conta.
 * Em compensação, sem o parâmetro {@code no_anexo} ela devolve todos os anexos
 * da declaração de uma vez (cerca de 1.900 linhas, abaixo do limite de 5.000
 * por página). Uma consulta por município e exercício alimenta, portanto, a
 * despesa por função (Anexo I-E) e as receitas (Anexo I-C) juntas.</p>
 *
 * <p>O Tesouro limita o ritmo de requisições e responde HTTP 429 a quem o
 * excede, sem informar o tempo de espera. Por isso todas as consultas passam
 * por {@link RitmoRequisicoes}: um 429 pausa todas as linhas de execução e
 * reduz o ritmo, em vez de ser tratado como falha do município.</p>
 *
 * <p>Município que não entregou a declaração devolve lista vazia — o que não é
 * despesa zero. O retorno distingue os dois casos.</p>
 */
@Component
public class SiconfiClient {

    private static final Logger log = LoggerFactory.getLogger(SiconfiClient.class);

    /** Anexo da DCA com a despesa por função. */
    public static final String ANEXO_DESPESA_POR_FUNCAO = "DCA-Anexo I-E";

    /** Anexo da DCA com as receitas orçamentárias, incluindo as transferências do SUS. */
    public static final String ANEXO_RECEITAS = "DCA-Anexo I-C";

    /** Rótulo da função saúde no anexo de despesa. */
    public static final String FUNCAO_SAUDE = "10 - Saúde";

    /** Linha com a despesa total do ente, sem as operações entre órgãos do próprio ente. */
    public static final String CONTA_TOTAL = "Despesas Exceto Intraorçamentárias";

    /** Tentativas por consulta para erros que não são limite de ritmo (rede, 5xx). */
    private static final int TENTATIVAS = 4;

    /** Quantas pausas por limite de ritmo uma mesma consulta aguenta antes de desistir. */
    private static final int PAUSAS_POR_CONSULTA = 12;

    private final RestClient restClient;
    private final RitmoRequisicoes ritmo;

    public SiconfiClient(@Qualifier("siconfiRestClient") RestClient restClient, RitmoRequisicoes ritmo) {
        this.restClient = restClient;
        this.ritmo = ritmo;
    }

    /**
     * Todas as linhas da DCA de um município num exercício.
     *
     * <p>Cada linha entra duas vezes no mapa, pelo rótulo ({@code conta}) e pelo
     * código ({@code cod_conta}, como {@code RO1.7.1.3.00.0.0}), sempre com o
     * anexo na frente — ver {@link #chave}. Nas receitas o código é o caminho
     * seguro, porque os rótulos vêm com caracteres trocados.</p>
     *
     * @param exercicio  ano da declaração
     * @param codigoIbge código IBGE de 7 dígitos
     * @return valores por anexo, conta e coluna, ou vazio se o município não
     *         entregou a declaração daquele ano
     * @throws IllegalStateException quando a API falha após as retentativas
     */
    public Optional<Map<String, BigDecimal>> declaracao(int exercicio, int codigoIbge) {
        JsonNode resposta = consultar(exercicio, codigoIbge, TENTATIVAS);
        JsonNode itens = resposta.path("items");
        if (!itens.isArray() || itens.isEmpty()) return Optional.empty();
        if (resposta.path("hasMore").asBoolean(false)) {
            // Nunca visto: a declaração inteira cabe numa página. Se um dia não
            // couber, é melhor falhar do que gravar uma declaração pela metade.
            throw new IllegalStateException("DCA de " + codigoIbge + "/" + exercicio + " veio paginada.");
        }

        Map<String, BigDecimal> valores = new HashMap<>();
        for (JsonNode item : itens) {
            String anexo = item.path("anexo").asText();
            String coluna = item.path("coluna").asText();
            BigDecimal valor = item.path("valor").decimalValue();
            valores.put(chave(anexo, item.path("conta").asText(), coluna), valor);
            String codigo = item.path("cod_conta").asText("");
            if (!codigo.isBlank()) valores.put(chave(anexo, codigo, coluna), valor);
        }
        return Optional.of(valores);
    }

    /** Chave de uma linha da declaração: anexo, conta (rótulo ou código) e coluna. */
    public static String chave(String anexo, String conta, String coluna) {
        return anexo.trim() + "#" + conta.trim() + "|" + coluna.trim();
    }

    /** @return {@code true} se a API responde para um ente conhecido */
    public boolean disponivel() {
        try {
            return consultar(2024, 2800308, 1).path("items").isArray();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * @param exercicio  ano da declaração
     * @param codigoIbge código IBGE do ente
     * @param tentativas quantas vezes tentar em caso de erro de rede ou do servidor
     */
    private JsonNode consultar(int exercicio, int codigoIbge, int tentativas) {
        RestClientException ultima = null;
        int pausas = 0;
        for (int tentativa = 1; tentativa <= tentativas; ) {
            try {
                ritmo.aguardarVez();
                JsonNode resposta = restClient.get()
                        .uri("/dca?an_exercicio={ano}&id_ente={ente}", exercicio, codigoIbge)
                        .retrieve()
                        .body(JsonNode.class);
                ritmo.sucesso();
                if (resposta != null) return resposta;
            } catch (HttpClientErrorException.TooManyRequests e) {
                // Limite de ritmo não é falha do município: pausa geral e tenta de novo,
                // sem gastar uma tentativa.
                ultima = e;
                if (++pausas > PAUSAS_POR_CONSULTA) break;
                long espera = ritmo.limiteExcedido();
                log.debug("SICONFI limitou o ritmo; pausa de {} ms (intervalo agora {} ms)", espera, ritmo.intervaloMs());
                continue;
            } catch (RestClientException e) {
                ultima = e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Consulta ao SICONFI interrompida", e);
            }

            if (tentativa++ == tentativas) break;
            try {
                Thread.sleep(1000L << (tentativa - 2));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Consulta ao SICONFI interrompida", e);
            }
        }
        throw new IllegalStateException(String.format("SICONFI falhou para %d/%d: %s",
                codigoIbge, exercicio, ultima != null ? ultima.getMessage() : "resposta vazia"));
    }
}
