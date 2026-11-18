package com.saude.vigisus.client.siconfi;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Consulta ao Relatório Resumido da Execução Orçamentária (RREO) no SICONFI.
 *
 * <p>O RREO é o demonstrativo que estados e municípios entregam ao Tesouro a
 * cada bimestre, por força da Lei de Responsabilidade Fiscal (art. 52). É a
 * única fonte aberta que traz, lado a lado, o que foi <em>planejado</em>
 * (previsão de receita, dotação) e o que foi <em>executado</em> (arrecadação,
 * empenho, liquidação, pagamento) — a Declaração de Contas Anuais, já
 * importada pela plataforma, só tem a execução.</p>
 *
 * <p>Usa o mesmo {@link RitmoRequisicoes} da ingestão da DCA: o limite do
 * Tesouro é por endereço de origem, e duas contagens separadas fariam uma
 * consulta derrubar a outra.</p>
 *
 * <p>O corpo da resposta é devolvido exatamente como chegou, com a impressão
 * digital, para ser guardado como original: quem lê um número calculado tem
 * de conseguir conferi-lo na declaração do próprio ente.</p>
 */
@Component
public class SiconfiRreoClient {

    private static final Logger log = LoggerFactory.getLogger(SiconfiRreoClient.class);

    /** Balanço orçamentário: receitas previstas e realizadas, dotações e sua execução. */
    public static final String ANEXO_BALANCO = "RREO-Anexo 01";

    /** Despesa por função e subfunção. */
    public static final String ANEXO_FUNCAO = "RREO-Anexo 02";

    /** Restos a pagar por poder e órgão. */
    public static final String ANEXO_RESTOS_A_PAGAR = "RREO-Anexo 07";

    /** Tentativas em erro de rede ou do servidor. */
    private static final int TENTATIVAS = 3;

    /**
     * Pausas por limite de ritmo toleradas numa consulta. São poucas de
     * propósito: esta consulta atende alguém esperando na tela, e é melhor
     * dizer "tente daqui a pouco" do que segurar a requisição por minutos.
     */
    private static final int PAUSAS_POR_CONSULTA = 2;

    private static final ObjectReader LEITOR = new ObjectMapper().reader()
            .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    private final RestClient restClient;
    private final RitmoRequisicoes ritmo;
    private final String baseUrl;

    public SiconfiRreoClient(@Qualifier("siconfiRestClient") RestClient restClient, RitmoRequisicoes ritmo,
                             @Value("${siconfi.api.base-url:https://apidatalake.tesouro.gov.br/ords/siconfi/tt}") String baseUrl) {
        this.restClient = restClient;
        this.ritmo = ritmo;
        this.baseUrl = baseUrl;
    }

    /**
     * Um anexo do RREO de um ente num bimestre.
     *
     * @param exercicio  ano do relatório
     * @param periodo    bimestre, de 1 a 6; os valores "até o bimestre" são acumulados no ano
     * @param codigoIbge código IBGE: 7 dígitos para município, 2 para estado
     * @param anexo      um dos anexos conhecidos, como {@link #ANEXO_BALANCO}
     * @return o demonstrativo; {@link Demonstrativo#linhas()} vem vazio quando o
     *         ente não entregou o relatório daquele bimestre — o que não é o
     *         mesmo que ter execução zero
     * @throws SiconfiIndisponivel quando a API falha ou limita o ritmo além do tolerado
     */
    public Demonstrativo consultar(int exercicio, int periodo, int codigoIbge, String anexo) {
        String esfera = esferaDe(codigoIbge);
        String url = UriComponentsBuilder.fromUriString(baseUrl + "/rreo")
                .queryParam("an_exercicio", exercicio)
                .queryParam("nr_periodo", periodo)
                .queryParam("co_tipo_demonstrativo", "RREO")
                .queryParam("no_anexo", anexo)
                .queryParam("co_esfera", esfera)
                .queryParam("id_ente", codigoIbge)
                .build().encode().toUriString();

        byte[] corpo = buscar(exercicio, periodo, codigoIbge, anexo, esfera);
        return interpretar(corpo, exercicio, periodo, codigoIbge, esfera, anexo, url, Instant.now());
    }

    /**
     * Lê o corpo de uma resposta do SICONFI.
     *
     * <p>Fica separado da chamada de rede para que o original guardado no
     * banco seja relido pelo mesmo código que leu a resposta ao vivo.</p>
     */
    public static Demonstrativo interpretar(byte[] corpo, int exercicio, int periodo, int codigoIbge, String esfera,
                                            String anexo, String url, Instant coletadoEm) {
        JsonNode raiz;
        try {
            raiz = LEITOR.readTree(corpo);
        } catch (IOException e) {
            throw new SiconfiIndisponivel("O SICONFI devolveu uma resposta que não é JSON.", e);
        }
        JsonNode itens = raiz.path("items");
        if (!itens.isArray()) {
            throw new SiconfiIndisponivel("Resposta do SICONFI sem a lista de itens esperada.", null);
        }
        if (raiz.path("hasMore").asBoolean(false)) {
            // Um anexo de um ente cabe folgado numa página (o maior tem cerca de
            // 1.100 linhas para um limite de 5.000). Se um dia não couber, é melhor
            // falhar do que calcular sobre um demonstrativo pela metade.
            throw new SiconfiIndisponivel(anexo + " de " + codigoIbge + "/" + exercicio + " veio paginado.", null);
        }

        List<LinhaRreo> linhas = new ArrayList<>(itens.size());
        String instituicao = null;
        for (JsonNode item : itens) {
            JsonNode valor = item.path("valor");
            if (!valor.isNumber()) continue;
            if (instituicao == null) instituicao = item.path("instituicao").asText(null);
            linhas.add(new LinhaRreo(
                    item.path("anexo").asText(anexo).trim(),
                    item.path("rotulo").asText("").trim(),
                    item.path("cod_conta").asText("").trim(),
                    item.path("conta").asText("").trim(),
                    item.path("coluna").asText("").trim(),
                    valor.decimalValue()));
        }
        return new Demonstrativo(exercicio, periodo, codigoIbge, esfera, anexo, url, coletadoEm,
                new String(corpo, StandardCharsets.UTF_8), sha256(corpo), instituicao, List.copyOf(linhas));
    }

    /**
     * @param codigoIbge código do ente
     * @return {@code M} para município e {@code E} para estado ou Distrito Federal
     */
    public static String esferaDe(int codigoIbge) {
        if (codigoIbge >= 1_000_000 && codigoIbge <= 9_999_999) return "M";
        if (codigoIbge >= 11 && codigoIbge <= 53) return "E";
        throw new IllegalArgumentException("Código IBGE inválido: " + codigoIbge);
    }

    private byte[] buscar(int exercicio, int periodo, int codigoIbge, String anexo, String esfera) {
        RestClientException ultima = null;
        int pausas = 0;
        for (int tentativa = 1; tentativa <= TENTATIVAS; ) {
            try {
                ritmo.aguardarVez();
                // Lido como bytes: o conversor de texto do Spring assumiria ISO-8859-1
                // quando a resposta não declara o conjunto de caracteres, e os
                // rótulos ("PREVISÃO", "DOTAÇÃO") chegariam trocados.
                byte[] corpo = restClient.get()
                        .uri("/rreo?an_exercicio={ano}&nr_periodo={periodo}&co_tipo_demonstrativo=RREO"
                                + "&no_anexo={anexo}&co_esfera={esfera}&id_ente={ente}",
                                exercicio, periodo, anexo, esfera, codigoIbge)
                        .retrieve()
                        .body(byte[].class);
                ritmo.sucesso();
                if (corpo != null && corpo.length > 0) return corpo;
            } catch (HttpClientErrorException.TooManyRequests e) {
                ultima = e;
                if (++pausas > PAUSAS_POR_CONSULTA) {
                    throw new SiconfiIndisponivel("O SICONFI está limitando o ritmo de consultas. "
                            + "Tente novamente em alguns minutos.", e);
                }
                long espera = ritmo.limiteExcedido();
                log.debug("SICONFI limitou o ritmo na consulta ao RREO; pausa de {} ms", espera);
                continue;
            } catch (RestClientException e) {
                ultima = e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new SiconfiIndisponivel("Consulta ao SICONFI interrompida.", e);
            }

            if (tentativa++ == TENTATIVAS) break;
            try {
                Thread.sleep(800L << (tentativa - 2));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new SiconfiIndisponivel("Consulta ao SICONFI interrompida.", e);
            }
        }
        throw new SiconfiIndisponivel("O SICONFI não respondeu à consulta do " + anexo + " de "
                + codigoIbge + "/" + exercicio + (ultima != null ? ": " + ultima.getMessage() : "."), ultima);
    }

    private static String sha256(byte[] dados) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(dados));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Um anexo do RREO como veio do SICONFI.
     *
     * @param exercicio   ano do relatório
     * @param periodo     bimestre
     * @param codigoIbge  ente declarante
     * @param esfera      {@code M} ou {@code E}
     * @param anexo       anexo consultado
     * @param url         endereço público da consulta
     * @param coletadoEm  instante da resposta
     * @param corpo       resposta exatamente como recebida
     * @param sha256      impressão digital do corpo
     * @param instituicao nome do declarante, como o SICONFI o registra
     * @param linhas      células do demonstrativo; vazio se o ente não entregou
     */
    public record Demonstrativo(int exercicio, int periodo, int codigoIbge, String esfera, String anexo, String url,
                                Instant coletadoEm, String corpo, String sha256, String instituicao,
                                List<LinhaRreo> linhas) {

        /** @return {@code true} quando o ente não entregou este anexo no bimestre */
        public boolean vazio() {
            return linhas.isEmpty();
        }
    }

    /** O SICONFI não respondeu de forma utilizável. Nunca é tratado como "sem dados". */
    public static class SiconfiIndisponivel extends RuntimeException {
        public SiconfiIndisponivel(String mensagem, Throwable causa) {
            super(mensagem, causa);
        }
    }
}
