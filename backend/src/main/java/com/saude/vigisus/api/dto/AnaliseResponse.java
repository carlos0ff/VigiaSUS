package com.saude.vigisus.api.dto;

import com.saude.vigisus.client.cnes.BnafarResponse.BnafarItem;
import com.saude.vigisus.client.cnes.CnesResponse;
import java.util.List;

/**
 * Resposta consolidada da análise de um estabelecimento de saúde.
 *
 * <p>Agrega dados do CNES, estoque BNAFAR/HORUS, alertas detectados,
 * despesas do Portal da Transparência e situação no TCU em um único payload.</p>
 *
 * @param cnes        dados cadastrais vindos da API CNES
 * @param estoque     itens de estoque de medicamentos do BNAFAR/HORUS
 * @param alertas     irregularidades detectadas pelo {@link com.saude.vigisus.service.AlertaDetector}
 * @param despesas    repasses federais do Portal da Transparência
 * @param tcu         situação de inidoneidade no TCU
 * @param fonte       {@code "live"} quando dados foram buscados ao vivo, {@code "cache"} quando servidos do banco local
 * @param sincronizado timestamp ISO-8601 da última sincronização com as APIs externas
 */
public record AnaliseResponse(
    CnesResponse cnes,
    List<BnafarItem> estoque,
    List<AlertaDto> alertas,
    List<DespesaDto> despesas,
    TcuDto tcu,
    String fonte,
    String sincronizado
) {
    /**
     * Representação resumida de um alerta para transporte via API.
     *
     * @param id        identificador da entidade {@link com.saude.vigisus.domain.Alerta}
     * @param severidade nível de risco: {@code "alto"}, {@code "medio"} ou {@code "baixo"}
     * @param titulo    descrição curta exibida no card de alerta
     * @param detalhe   explicação completa com valores e contexto
     * @param valor     valor monetário ou quantitativo estimado, formatado para exibição
     */
    public record AlertaDto(
            String id,
            String severidade,
            String titulo,
            String detalhe,
            String valor
    ) {}

    /**
     * Despesa federal do Portal da Transparência associada ao CNPJ do estabelecimento.
     *
     * @param ano           ano do empenho/pagamento
     * @param mes           mês do empenho/pagamento
     * @param tipoDocumento tipo de documento (NE, OB, etc.)
     * @param valorPago     valor efetivamente pago em reais
     * @param funcao        função orçamentária descritiva
     * @param orgao         órgão superior responsável pelo repasse
     */
    public record DespesaDto(String ano, String mes, String tipoDocumento, Double valorPago, String funcao, String orgao)
    {

    }

    /**
     * Situação do estabelecimento (via CNPJ) no cadastro de fornecedores do TCU.
     *
     * @param status          {@code "limpo"}, {@code "sancionado"} ou {@code "indisponivel"}
     * @param sancionado      {@code true} se há registro de inidoneidade ativo
     * @param totalOcorrencias quantidade de ocorrências registradas
     */
    public record TcuDto(String status, boolean sancionado, int totalOcorrencias)
    {
        /** Retorna instância indicando que a API do TCU estava indisponível. */
        public static TcuDto indisponivel() {
            return new TcuDto("indisponivel", false, 0);
        }

        /** Retorna instância para estabelecimento sem restrições no TCU. */
        public static TcuDto limpo() {
            return new TcuDto("limpo", false, 0);
        }

        /**
         * Retorna instância para estabelecimento com inidoneidade registrada.
         *
         * @param ocorrencias número de ocorrências encontradas na API do TCU
         */
        public static TcuDto sancionado(int ocorrencias) {
            return new TcuDto("sancionado", true, ocorrencias);
        }
    }
}
