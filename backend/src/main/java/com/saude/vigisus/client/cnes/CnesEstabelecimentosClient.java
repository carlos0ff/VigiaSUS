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

    /**
     * Ficha resumida de um estabelecimento, para listagem na interface.
     *
     * <p>Telefone e e-mail ficam de fora de propósito: muitas unidades pequenas
     * registram contatos pessoais do responsável, e a listagem não precisa deles.</p>
     *
     * @param codigoCnes       código do estabelecimento
     * @param nomeFantasia     nome fantasia
     * @param razaoSocial      razão social
     * @param bairro           bairro declarado
     * @param endereco         logradouro e número
     * @param cep              CEP
     * @param esfera           esfera administrativa (municipal, estadual, privada…)
     * @param atendeSus        se declara atendimento ambulatorial SUS ({@code SIM}/{@code NAO})
     * @param turno            turno de atendimento
     * @param codigoTipoUnidade tipo de unidade no CNES
     * @param desabilitado     se há motivo de desabilitação registrado
     * @param dataAtualizacao  última atualização do registro no CNES
     */
    public record FichaEstabelecimento(String codigoCnes, String nomeFantasia, String razaoSocial, String bairro,
                                       String endereco, String cep, String esfera, String atendeSus, String turno,
                                       int codigoTipoUnidade, boolean desabilitado, String dataAtualizacao) {
    }

    /**
     * Uma página do cadastro de um tipo de unidade num município.
     *
     * @param tipoUnidade     código do tipo de unidade
     * @param codigoMunicipio código IBGE de 6 dígitos, como o CNES o usa
     * @param offset          deslocamento, em registros
     * @return fichas da página; lista vazia marca o fim
     */
    public List<FichaEstabelecimento> paginaMunicipio(int tipoUnidade, int codigoMunicipio, int offset) {
        RestClientException ultimaFalha = null;
        for (int tentativa = 1; tentativa <= TENTATIVAS; tentativa++) {
            try {
                JsonNode resposta = restClient.get()
                        .uri("/cnes/estabelecimentos?codigo_tipo_unidade={tipo}&codigo_municipio={municipio}&limit={limite}&offset={offset}",
                                tipoUnidade, codigoMunicipio, TAMANHO_PAGINA, offset)
                        .retrieve()
                        .body(JsonNode.class);
                List<FichaEstabelecimento> lista = new ArrayList<>();
                if (resposta == null) return lista;
                for (JsonNode e : resposta.path("estabelecimentos")) {
                    String motivo = texto(e, "codigo_motivo_desabilitacao_estabelecimento");
                    String logradouro = texto(e, "endereco_estabelecimento");
                    String numero = texto(e, "numero_estabelecimento");
                    lista.add(new FichaEstabelecimento(
                            e.path("codigo_cnes").asText(),
                            texto(e, "nome_fantasia"),
                            texto(e, "nome_razao_social"),
                            texto(e, "bairro_estabelecimento"),
                            logradouro == null ? null : numero == null ? logradouro : logradouro + ", " + numero,
                            texto(e, "codigo_cep_estabelecimento"),
                            texto(e, "descricao_esfera_administrativa"),
                            texto(e, "estabelecimento_faz_atendimento_ambulatorial_sus"),
                            texto(e, "descricao_turno_atendimento"),
                            e.path("codigo_tipo_unidade").asInt(),
                            motivo != null,
                            texto(e, "data_atualizacao")));
                }
                return lista;
            } catch (RestClientException e) {
                ultimaFalha = e;
                if (tentativa < TENTATIVAS) dormir(ESPERA_INICIAL_MS << (tentativa - 1));
            }
        }
        throw new IllegalStateException(String.format(
                "Página do CNES falhou após %d tentativas (tipo %d, município %d, offset %d): %s",
                TENTATIVAS, tipoUnidade, codigoMunicipio, offset,
                ultimaFalha != null ? ultimaFalha.getMessage() : "sem detalhe"));
    }

    /**
     * Região e macrorregião de saúde de um município, segundo o Ministério da Saúde.
     *
     * @param codigoMunicipio código IBGE de 6 dígitos
     * @return o registro da API, ou {@code null} se o município não constar
     */
    public JsonNode regiaoSaude(int codigoMunicipio) {
        JsonNode resposta = restClient.get()
                .uri("/macrorregiao-e-regiao-de-saude/municipio?codigo_municipio={municipio}&limit=1&offset=0",
                        codigoMunicipio)
                .retrieve()
                .body(JsonNode.class);
        JsonNode lista = resposta == null ? null : resposta.path("macrorregiao_regiao_saude_municipios");
        return lista == null || !lista.isArray() || lista.isEmpty() ? null : lista.get(0);
    }

    /** Texto do campo, ou nulo quando ausente, vazio ou a palavra "null". */
    private static String texto(JsonNode no, String campo) {
        JsonNode v = no.path(campo);
        if (v.isMissingNode() || v.isNull()) return null;
        String t = v.asText("").trim();
        return t.isEmpty() || "null".equalsIgnoreCase(t) ? null : t;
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
