package com.saude.vigisus.client.cnes;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * Resposta da API BNAFAR/HORUS de estoque de medicamentos do SUS.
 *
 * <p>O campo {@code parametros} contém a lista de itens de estoque
 * retornados pelo endpoint {@code /daf/estoque-medicamentos-bnafar-horus}.</p>
 *
 * @param parametros lista de itens de estoque; pode ser {@code null} quando vazia na API
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BnafarResponse(List<BnafarItem> parametros) {

    /**
     * Item individual de estoque de medicamento registrado no BNAFAR/HORUS.
     *
     * @param codigo_cnes              código CNES do estabelecimento
     * @param descricao_produto        nome do medicamento ou produto
     * @param codigo_catmat            código CATMAT (catálogo de materiais do governo federal)
     * @param quantidade_estoque       quantidade disponível em estoque
     * @param numero_lote              número do lote do produto
     * @param data_validade            data de validade do lote
     * @param data_posicao_estoque     data de referência da posição de estoque
     * @param tipo_produto             classificação do produto (ex.: medicamento, insumo)
     * @param sigla_programa_saude     sigla do programa do SUS ao qual o item pertence
     * @param descricao_programa_saude nome completo do programa de saúde
     * @param sigla_sistema_origem     sistema de origem do registro (BNAFAR, HORUS, etc.)
     * @param razao_social             razão social do estabelecimento
     * @param nome_fantasia            nome fantasia do estabelecimento
     * @param municipio                município onde está o estabelecimento
     * @param uf                       unidade federativa do estabelecimento
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BnafarItem(
            Integer codigo_cnes,
            String descricao_produto,
            String codigo_catmat,
            Integer quantidade_estoque,
            String numero_lote,
            String data_validade,
            String data_posicao_estoque,
            String tipo_produto,
            String sigla_programa_saude,
            String descricao_programa_saude,
            String sigla_sistema_origem,
            String razao_social,
            String nome_fantasia,
            String municipio,
            String uf
    ) {}
}
