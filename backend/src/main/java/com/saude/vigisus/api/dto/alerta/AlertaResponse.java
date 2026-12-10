package com.saude.vigisus.api.dto.alerta;

import com.saude.vigisus.domain.alerta.AlertaMonitoramento;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Projeção de um alerta gerado.
 *
 * <p>Carrega os valores que motivaram o sinal, não apenas a referência a eles:
 * a fonte pode revisar a série depois, e o alerta precisa continuar explicando
 * a própria origem.</p>
 *
 * @param id                   identificador do alerta
 * @param regraCodigo          código da regra que o gerou
 * @param regraNome            nome da regra que o gerou
 * @param severidade           chave da prioridade sugerida
 * @param severidadeRotulo     nome legível da prioridade
 * @param situacao             chave do estágio de tratamento
 * @param situacaoRotulo       nome legível do estágio
 * @param titulo               resumo do achado
 * @param detalhe              explicação com os números e a ressalva de interpretação
 * @param codigoIndicador      indicador avaliado, ou nulo nos alertas de ingestão
 * @param codigoFonte          base de origem
 * @param codigoLocalidade     código IBGE da localidade, ou nulo
 * @param nomeLocalidade       nome da localidade no momento do alerta
 * @param siglaUf              unidade federativa
 * @param periodo              período avaliado
 * @param periodoComparacao    período usado como base, nas regras de variação
 * @param valorObservado       valor que disparou o sinal
 * @param valorComparacao      valor de referência
 * @param variacaoPercentual   variação apurada, nas regras de variação
 * @param baseadoEmPreliminar  se algum valor avaliado ainda era preliminar
 * @param observacao           anotação da equipe
 * @param criadoEm             quando o alerta foi gerado
 * @param atualizadoEm         última mudança de situação
 */
public record AlertaResponse(
        Long id,
        String regraCodigo,
        String regraNome,
        String severidade,
        String severidadeRotulo,
        String situacao,
        String situacaoRotulo,
        String titulo,
        String detalhe,
        String codigoIndicador,
        String codigoFonte,
        Integer codigoLocalidade,
        String nomeLocalidade,
        String siglaUf,
        String periodo,
        String periodoComparacao,
        BigDecimal valorObservado,
        BigDecimal valorComparacao,
        BigDecimal variacaoPercentual,
        boolean baseadoEmPreliminar,
        String observacao,
        Instant criadoEm,
        Instant atualizadoEm,
        String regraTipo,
        String regraTipoRotulo,
        Procedencia procedencia) {

    /**
     * Converte a entidade persistida na projeção exposta pela API.
     *
     * @param alerta alerta gerado
     * @return projeção correspondente
     */
    public static AlertaResponse de(AlertaMonitoramento alerta, com.saude.vigisus.domain.fonte.FonteDados fonte) 
    {
        return new AlertaResponse(
                alerta.getId(),
                alerta.getRegra().getCodigo(),
                alerta.getRegra().getNome(),
                alerta.getSeveridade().name(),
                alerta.getSeveridade().getRotulo(),
                alerta.getSituacao().name(),
                alerta.getSituacao().getRotulo(),
                alerta.getTitulo(),
                alerta.getDetalhe(),
                alerta.getCodigoIndicador(),
                alerta.getCodigoFonte(),
                alerta.getCodigoLocalidade(),
                alerta.getNomeLocalidade(),
                alerta.getSiglaUf(),
                alerta.getPeriodo(),
                alerta.getPeriodoComparacao(),
                alerta.getValorObservado(),
                alerta.getValorComparacao(),
                alerta.getVariacaoPercentual(),
                alerta.isBaseadoEmPreliminar(),
                alerta.getObservacao(),
                alerta.getCriadoEm(),
                alerta.getAtualizadoEm(),
                alerta.getRegra().getTipo().name(),
                alerta.getRegra().getTipo().getRotulo(),
                Procedencia.de(alerta, fonte));
    }
}
