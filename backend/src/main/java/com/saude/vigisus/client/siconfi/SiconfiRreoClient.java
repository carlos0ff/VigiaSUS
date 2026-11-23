package com.saude.vigisus.client.siconfi;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.saude.vigisus.client.siconfi.LinhaRreo;
import com.saude.vigisus.client.siconfi.RitmoRequisicoes;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class SiconfiRreoClient {
    private static final Logger log = LoggerFactory.getLogger(SiconfiRreoClient.class);
    public static final String ANEXO_BALANCO = "RREO-Anexo 01";
    public static final String ANEXO_FUNCAO = "RREO-Anexo 02";
    public static final String ANEXO_RESTOS_A_PAGAR = "RREO-Anexo 07";
    private static final int TENTATIVAS = 3;
    private static final int PAUSAS_POR_CONSULTA = 2;
    private static final ObjectReader LEITOR = new ObjectMapper().reader().with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    private final RestClient restClient;
    private final RitmoRequisicoes ritmo;
    private final String baseUrl;

    public SiconfiRreoClient(@Qualifier(value="siconfiRestClient") RestClient restClient, RitmoRequisicoes ritmo, @Value(value="${siconfi.api.base-url:https://apidatalake.tesouro.gov.br/ords/siconfi/tt}") String baseUrl) {
        this.restClient = restClient;
        this.ritmo = ritmo;
        this.baseUrl = baseUrl;
    }

    public Demonstrativo consultar(int exercicio, int periodo, int codigoIbge, String anexo) {
        String esfera = SiconfiRreoClient.esferaDe(codigoIbge);
        String url = UriComponentsBuilder.fromUriString(this.baseUrl + "/rreo").queryParam("an_exercicio", exercicio).queryParam("nr_periodo", periodo).queryParam("co_tipo_demonstrativo", "RREO").queryParam("no_anexo", anexo).queryParam("co_esfera", esfera).queryParam("id_ente", codigoIbge).build().encode().toUriString();
        byte[] corpo = this.buscar(exercicio, periodo, codigoIbge, anexo, esfera);
        return SiconfiRreoClient.interpretar(corpo, exercicio, periodo, codigoIbge, esfera, anexo, url, Instant.now());
    }

    public static Demonstrativo interpretar(byte[] corpo, int exercicio, int periodo, int codigoIbge, String esfera, String anexo, String url, Instant coletadoEm) {
        JsonNode raiz;
        try {
            raiz = LEITOR.readTree(corpo);
        }
        catch (IOException e) {
            throw new SiconfiIndisponivel("O SICONFI devolveu uma resposta que n\u00e3o \u00e9 JSON.", e);
        }
        JsonNode itens = raiz.path("items");
        if (!itens.isArray()) {
            throw new SiconfiIndisponivel("Resposta do SICONFI sem a lista de itens esperada.", null);
        }
        if (raiz.path("hasMore").asBoolean(false)) {
            throw new SiconfiIndisponivel(anexo + " de " + codigoIbge + "/" + exercicio + " veio paginado.", null);
        }
        ArrayList<LinhaRreo> linhas = new ArrayList<LinhaRreo>(itens.size());
        String instituicao = null;
        for (JsonNode item : itens) {
            JsonNode valor = item.path("valor");
            if (!valor.isNumber()) continue;
            if (instituicao == null) {
                instituicao = item.path("instituicao").asText(null);
            }
            linhas.add(new LinhaRreo(item.path("anexo").asText(anexo).trim(), item.path("rotulo").asText("").trim(), item.path("cod_conta").asText("").trim(), item.path("conta").asText("").trim(), item.path("coluna").asText("").trim(), valor.decimalValue()));
        }
        return new Demonstrativo(exercicio, periodo, codigoIbge, esfera, anexo, url, coletadoEm, new String(corpo, StandardCharsets.UTF_8), SiconfiRreoClient.sha256(corpo), instituicao, List.copyOf(linhas));
    }

    public static String esferaDe(int codigoIbge) {
        if (codigoIbge >= 1000000 && codigoIbge <= 9999999) {
            return "M";
        }
        if (codigoIbge >= 11 && codigoIbge <= 53) {
            return "E";
        }
        throw new IllegalArgumentException("C\u00f3digo IBGE inv\u00e1lido: " + codigoIbge);
    }

    private byte[] buscar(int exercicio, int periodo, int codigoIbge, String anexo, String esfera) {
        RestClientException ultima = null;
        int pausas = 0;
        int tentativa = 1;
        while (tentativa <= 3) {
            try {
                this.ritmo.aguardarVez();
                byte[] corpo = this.restClient.get().uri("/rreo?an_exercicio={ano}&nr_periodo={periodo}&co_tipo_demonstrativo=RREO&no_anexo={anexo}&co_esfera={esfera}&id_ente={ente}", exercicio, periodo, anexo, esfera, codigoIbge).retrieve().body(byte[].class);
                this.ritmo.sucesso();
                if (corpo != null && corpo.length > 0) {
                    return corpo;
                }
            }
            catch (HttpClientErrorException.TooManyRequests e) {
                ultima = e;
                if (++pausas > 2) {
                    throw new SiconfiIndisponivel("O SICONFI est\u00e1 limitando o ritmo de consultas. Tente novamente em alguns minutos.", e);
                }
                long espera = this.ritmo.limiteExcedido();
                log.debug("SICONFI limitou o ritmo na consulta ao RREO; pausa de {} ms", (Object)espera);
                continue;
            }
            catch (RestClientException e) {
                ultima = e;
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new SiconfiIndisponivel("Consulta ao SICONFI interrompida.", e);
            }
            if (tentativa++ == 3) break;
            try {
                Thread.sleep(800L << tentativa - 2);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new SiconfiIndisponivel("Consulta ao SICONFI interrompida.", e);
            }
        }
        throw new SiconfiIndisponivel("O SICONFI n\u00e3o respondeu \u00e0 consulta do " + anexo + " de " + codigoIbge + "/" + exercicio + (String)(ultima != null ? ": " + ultima.getMessage() : "."), ultima);
    }

    private static String sha256(byte[] dados) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(dados));
        }
        catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public record Demonstrativo(int exercicio, int periodo, int codigoIbge, String esfera, String anexo, String url, Instant coletadoEm, String corpo, String sha256, String instituicao, List<LinhaRreo> linhas) {
        public boolean vazio() {
            return this.linhas.isEmpty();
        }
    }

    public static class SiconfiIndisponivel
    extends RuntimeException {
        public SiconfiIndisponivel(String mensagem, Throwable causa) {
            super(mensagem, causa);
        }
    }
}

