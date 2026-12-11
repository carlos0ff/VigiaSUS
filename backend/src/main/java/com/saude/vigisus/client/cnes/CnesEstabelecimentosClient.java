package com.saude.vigisus.client.cnes;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class CnesEstabelecimentosClient {
    private static final Logger log = LoggerFactory.getLogger(CnesEstabelecimentosClient.class);
    public static final int TAMANHO_PAGINA = 20;
    private static final int TENTATIVAS = 4;
    private static final long ESPERA_INICIAL_MS = 1000L;
    private final RestClient restClient;

    public CnesEstabelecimentosClient(@Qualifier(value="datasusRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public List<Estabelecimento> pagina(int tipoUnidade, int codigoUf, int offset) {
        RestClientException ultimaFalha = null;
        for (int tentativa = 1; tentativa <= 4; ++tentativa) {
            try {
                JsonNode resposta = this.restClient.get().uri("/cnes/estabelecimentos?codigo_tipo_unidade={tipo}&codigo_uf={uf}&limit={limite}&offset={offset}", tipoUnidade, codigoUf, 20, offset).retrieve().body(JsonNode.class);
                return this.converter(resposta);
            }
            catch (RestClientException e) {
                ultimaFalha = e;
                if (tentativa >= 4) continue;
                long espera = 1000L << tentativa - 1;
                log.debug("CNES tipo={} uf={} offset={}: tentativa {} falhou ({}), nova em {} ms", tipoUnidade, codigoUf, offset, tentativa, e.getMessage(), espera);
                this.dormir(espera);
                continue;
            }
        }
        throw new IllegalStateException(String.format("P\u00e1gina do CNES falhou ap\u00f3s %d tentativas (tipo %d, UF %d, offset %d): %s", 4, tipoUnidade, codigoUf, offset, ultimaFalha != null ? ultimaFalha.getMessage() : "sem detalhe"));
    }

    public boolean disponivel() {
        try {
            JsonNode resposta = this.restClient.get().uri("/cnes/estabelecimentos?codigo_tipo_unidade=5&limit=1&offset=0", new Object[0]).retrieve().body(JsonNode.class);
            return resposta != null && resposta.path("estabelecimentos").isArray();
        }
        catch (Exception e) {
            return false;
        }
    }

    public List<FichaEstabelecimento> paginaMunicipio(int tipoUnidade, int codigoMunicipio, int offset) {
        RestClientException ultimaFalha = null;
        for (int tentativa = 1; tentativa <= 4; ++tentativa) {
            try {
                JsonNode resposta = this.restClient.get().uri("/cnes/estabelecimentos?codigo_tipo_unidade={tipo}&codigo_municipio={municipio}&limit={limite}&offset={offset}", tipoUnidade, codigoMunicipio, 20, offset).retrieve().body(JsonNode.class);
                ArrayList<FichaEstabelecimento> lista = new ArrayList<FichaEstabelecimento>();
                if (resposta == null) {
                    return lista;
                }
                for (JsonNode e : resposta.path("estabelecimentos")) {
                    String motivo = CnesEstabelecimentosClient.texto(e, "codigo_motivo_desabilitacao_estabelecimento");
                    String logradouro = CnesEstabelecimentosClient.texto(e, "endereco_estabelecimento");
                    String numero = CnesEstabelecimentosClient.texto(e, "numero_estabelecimento");
                    lista.add(new FichaEstabelecimento(e.path("codigo_cnes").asText(), CnesEstabelecimentosClient.texto(e, "nome_fantasia"), CnesEstabelecimentosClient.texto(e, "nome_razao_social"), CnesEstabelecimentosClient.texto(e, "bairro_estabelecimento"), (String)(logradouro == null ? null : (numero == null ? logradouro : logradouro + ", " + numero)), CnesEstabelecimentosClient.texto(e, "codigo_cep_estabelecimento"), CnesEstabelecimentosClient.texto(e, "descricao_esfera_administrativa"), CnesEstabelecimentosClient.texto(e, "estabelecimento_faz_atendimento_ambulatorial_sus"), CnesEstabelecimentosClient.texto(e, "descricao_turno_atendimento"), e.path("codigo_tipo_unidade").asInt(), motivo != null, CnesEstabelecimentosClient.texto(e, "data_atualizacao")));
                }
                return lista;
            }
            catch (RestClientException e) {
                ultimaFalha = e;
                if (tentativa >= 4) continue;
                this.dormir(1000L << tentativa - 1);
                continue;
            }
        }
        throw new IllegalStateException(String.format("P\u00e1gina do CNES falhou ap\u00f3s %d tentativas (tipo %d, munic\u00edpio %d, offset %d): %s", 4, tipoUnidade, codigoMunicipio, offset, ultimaFalha != null ? ultimaFalha.getMessage() : "sem detalhe"));
    }

    public JsonNode regiaoSaude(int codigoMunicipio) {
        JsonNode resposta = this.restClient.get().uri("/macrorregiao-e-regiao-de-saude/municipio?codigo_municipio={municipio}&limit=1&offset=0", codigoMunicipio).retrieve().body(JsonNode.class);
        JsonNode lista = resposta == null ? null : resposta.path("macrorregiao_regiao_saude_municipios");
        return lista == null || !lista.isArray() || lista.isEmpty() ? null : lista.get(0);
    }

    private static String texto(JsonNode no, String campo) {
        JsonNode v = no.path(campo);
        if (v.isMissingNode() || v.isNull()) {
            return null;
        }
        String t = v.asText("").trim();
        return t.isEmpty() || "null".equalsIgnoreCase(t) ? null : t;
    }

    private List<Estabelecimento> converter(JsonNode resposta) {
        ArrayList<Estabelecimento> lista = new ArrayList<Estabelecimento>();
        if (resposta == null) {
            return lista;
        }
        for (JsonNode e : resposta.path("estabelecimentos")) {
            String motivo = e.path("codigo_motivo_desabilitacao_estabelecimento").asText("");
            lista.add(new Estabelecimento(e.path("codigo_cnes").asText(), e.path("codigo_municipio").asInt(), e.path("codigo_uf").asInt(), e.path("codigo_tipo_unidade").asInt(), !motivo.isBlank() && !"null".equals(motivo)));
        }
        return lista;
    }

    private void dormir(long ms) {
        try {
            Thread.sleep(ms);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Ingest\u00e3o do CNES interrompida", e);
        }
    }

    public record FichaEstabelecimento(String codigoCnes, String nomeFantasia, String razaoSocial, String bairro, String endereco, String cep, String esfera, String atendeSus, String turno, int codigoTipoUnidade, boolean desabilitado, String dataAtualizacao) {
    }

    public record Estabelecimento(String codigoCnes, int codigoMunicipio, int codigoUf, int codigoTipoUnidade, boolean desabilitado) {
    }
}

