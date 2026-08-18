package com.saude.vigisus.client.cnes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Optional;

/**
 * Cliente HTTP para as APIs de Dados Abertos do Ministério da Saúde (DATASUS).
 *
 * <p>Consome dois endpoints:</p>
 * <ul>
 *   <li>CNES — cadastro de estabelecimentos de saúde</li>
 *   <li>BNAFAR/HORUS — estoque de medicamentos do SUS</li>
 * </ul>
 *
 * <p>Erros de rede são tratados com log de aviso e retorno de valor vazio,
 * permitindo que o sistema continue operando parcialmente sem as APIs externas.</p>
 */
@Component
public class DatasusClient {

    private static final Logger log = LoggerFactory.getLogger(DatasusClient.class);

    private final RestClient restClient;

    /**
     * @param restClient bean {@code datasusRestClient} pré-configurado com a URL base da API DATASUS
     */
    public DatasusClient(@Qualifier("datasusRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * Busca os dados cadastrais de um estabelecimento na API CNES.
     *
     * @param codigoCnes código CNES de 7 dígitos
     * @return {@link CnesResponse} ou {@link Optional#empty()} se a API estiver indisponível
     */
    public Optional<CnesResponse> buscarEstabelecimento(String codigoCnes) {
        try {
            CnesResponse response = restClient.get().uri("/cnes/estabelecimentos/{cnes}", codigoCnes)
                    .retrieve().body(CnesResponse.class);
            return Optional.ofNullable(response);
        } catch (RestClientException e) {
            log.warn("CNES API indisponível para CNES {}: {}", codigoCnes, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Busca os itens de estoque de medicamentos registrados no BNAFAR/HORUS para o estabelecimento.
     *
     * <p>Limitado a 20 registros por consulta. Retorna lista vazia se a API estiver indisponível
     * ou se não houver estoque cadastrado.</p>
     *
     * @param codigoCnes código CNES de 7 dígitos
     * @return lista de {@link BnafarResponse.BnafarItem}; nunca {@code null}
     */
    public List<BnafarResponse.BnafarItem> buscarEstoque(String codigoCnes) {
        try {
            BnafarResponse response = restClient.get()
                    .uri("/daf/estoque-medicamentos-bnafar-horus?codigo_cnes={cnes}&limit=20", codigoCnes)
                    .retrieve()
                    .body(BnafarResponse.class);
            if (response != null && response.parametros() != null) {
                return response.parametros();
            }
        } catch (RestClientException e) {
            log.warn("BNAFAR API indisponível para CNES {}: {}", codigoCnes, e.getMessage());
        }

        return List.of();
    }
}
