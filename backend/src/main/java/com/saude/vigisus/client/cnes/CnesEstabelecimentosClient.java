package com.saude.vigisus.client.cnes;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.ArrayList;
import java.util.List;

/**
 * Paginação da listagem de estabelecimentos da API de dados abertos do CNES.
 *
 * <p>Diferente do {@link DatasusClient}, que consulta um estabelecimento por
 * código, este percorre o cadastro por tipo de unidade e UF para contagens
 * agregadas. A API devolve no máximo 20 registros por página, então uma
 * varredura nacional de unidades básicas passa de duas mil requisições — uma
 * falha transitória em qualquer uma delas não pode derrubar a execução inteira,
 * daí as retentativas com espera crescente.</p>
 */
@Component
public class CnesEstabelecimentosClient {

    private static final Logger log = LoggerFactory.getLogger(CnesEstabelecimentosClient.class);

    /** Máximo de registros por página aceito pela API; valores maiores são ignorados. */
    public static final int TAMANHO_PAGINA = 20;

    private static final int TENTATIVAS = 4;
    private static final long ESPERA_INICIAL_MS = 1_000;

    private final RestClient restClient;

    /**
     * @param restClient cliente HTTP configurado com a base da API de dados abertos da saúde
     */
    public CnesEstabelecimentosClient(@Qualifier("datasusRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * Resumo de um estabelecimento, só com o que a contagem precisa.
     *
     * @param codigoCnes          código do estabelecimento
     * @param codigoMunicipio     código IBGE de 6 dígitos, sem o verificador
     * @param codigoUf            código IBGE da UF
     * @param codigoTipoUnidade   tipo de unidade no CNES
     * @param desabilitado        {@code true} quando há motivo de desabilitação registrado
     */
    public record Estabelecimento(String codigoCnes, int codigoMunicipio, int codigoUf,
                                  int codigoTipoUnidade, boolean desabilitado) {
    }

    /**
     * Busca uma página do cadastro filtrado por tipo de unidade e UF.
     *
     * @param tipoUnidade código do tipo de unidade
     * @param codigoUf    código IBGE da UF
     * @param offset      deslocamento, em registros
     * @return estabelecimentos da página; lista vazia marca o fim
     * @throws IllegalStateException quando a página falha após todas as tentativas
     */
    public List<Estabelecimento> pagina(int tipoUnidade, int codigoUf, int offset) {
        RestClientException ultimaFalha = null;

        for (int tentativa = 1; tentativa <= TENTATIVAS; tentativa++) {
            try {
                JsonNode resposta = restClient.get()
                        .uri("/cnes/estabelecimentos?codigo_tipo_unidade={tipo}&codigo_uf={uf}&limit={limite}&offset={offset}",
                                tipoUnidade, codigoUf, TAMANHO_PAGINA, offset)
                        .retrieve()
                        .body(JsonNode.class);

                return converter(resposta);

            } catch (RestClientException e) {
                ultimaFalha = e;
                if (tentativa < TENTATIVAS) {
                    long espera = ESPERA_INICIAL_MS << (tentativa - 1);
                    log.debug("CNES tipo={} uf={} offset={}: tentativa {} falhou ({}), nova em {} ms",
                            tipoUnidade, codigoUf, offset, tentativa, e.getMessage(), espera);
                    dormir(espera);
                }
            }
        }

        throw new IllegalStateException(String.format(
                "Página do CNES falhou após %d tentativas (tipo %d, UF %d, offset %d): %s",
                TENTATIVAS, tipoUnidade, codigoUf, offset,
                ultimaFalha != null ? ultimaFalha.getMessage() : "sem detalhe"));
    }

    /**
     * Verifica se a API responde, sem percorrer nada.
     *
     * @return {@code true} se a primeira página de hospitais gerais veio com conteúdo
     */
    public boolean disponivel() {
        try {
            JsonNode resposta = restClient.get()
                    .uri("/cnes/estabelecimentos?codigo_tipo_unidade=5&limit=1&offset=0")
                    .retrieve()
                    .body(JsonNode.class);
            return resposta != null && resposta.path("estabelecimentos").isArray();
        } catch (Exception e) {
            return false;
        }
    }

    private List<Estabelecimento> converter(JsonNode resposta) {
        List<Estabelecimento> lista = new ArrayList<>();
        if (resposta == null) return lista;

        for (JsonNode e : resposta.path("estabelecimentos")) {
            String motivo = e.path("codigo_motivo_desabilitacao_estabelecimento").asText("");
            lista.add(new Estabelecimento(
                    e.path("codigo_cnes").asText(),
                    e.path("codigo_municipio").asInt(),
                    e.path("codigo_uf").asInt(),
                    e.path("codigo_tipo_unidade").asInt(),
                    !motivo.isBlank() && !"null".equals(motivo)));
        }
        return lista;
    }

    private void dormir(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Ingestão do CNES interrompida", e);
        }
    }
}
