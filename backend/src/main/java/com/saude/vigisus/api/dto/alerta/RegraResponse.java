package com.saude.vigisus.api.dto.alerta;

import com.saude.vigisus.domain.alerta.RegraAlerta;

import java.math.BigDecimal;

/**
 * Projeção de uma regra de monitoramento.
 *
 * @param codigo              identificador legível
 * @param nome                nome da regra
 * @param descricao           o que a regra vigia e por quê
 * @param tipo                chave do tipo de regra
 * @param tipoRotulo          nome legível do tipo
 * @param alvo                código do indicador ou da fonte vigiada
 * @param alvoNome            nome do indicador ou da fonte vigiada
 * @param comparador          chave do comparador
 * @param comparadorRotulo    trecho legível do comparador
 * @param limiar              valor de corte na unidade do tipo
 * @param severidade          chave da prioridade sugerida
 * @param severidadeRotulo    nome legível da prioridade
 * @param siglaUf             recorte territorial, ou nulo para o país inteiro
 * @param usarPerCapita       se compara valores por habitante
 * @param populacaoMinima     corte mínimo de população, ou nulo
 * @param incluirPreliminares se avalia também valores preliminares
 * @param ativa               se a regra é avaliada
 */
public record RegraResponse(
        String codigo,
        String nome,
        String descricao,
        String tipo,
        String tipoRotulo,
        String alvo,
        String alvoNome,
        String comparador,
        String comparadorRotulo,
        BigDecimal limiar,
        String severidade,
        String severidadeRotulo,
        String siglaUf,
        boolean usarPerCapita,
        Long populacaoMinima,
        boolean incluirPreliminares,
        boolean ativa) {

    /**
     * Converte a entidade persistida na projeção exposta pela API.
     *
     * @param regra regra configurada
     * @return projeção correspondente
     */
    public static RegraResponse de(RegraAlerta regra) {
        boolean sobreIndicador = regra.getIndicador() != null;

        return new RegraResponse(
                regra.getCodigo(),
                regra.getNome(),
                regra.getDescricao(),
                regra.getTipo().name(),
                regra.getTipo().getRotulo(),
                sobreIndicador ? regra.getIndicador().getCodigo()
                        : regra.getFonte() != null ? regra.getFonte().getCodigo() : null,
                sobreIndicador ? regra.getIndicador().getNome()
                        : regra.getFonte() != null ? regra.getFonte().getNome() : null,
                regra.getComparador().name(),
                regra.getComparador().getRotulo(),
                regra.getLimiar(),
                regra.getSeveridade().name(),
                regra.getSeveridade().getRotulo(),
                regra.getSiglaUf(),
                regra.isUsarPerCapita(),
                regra.getPopulacaoMinima(),
                regra.isIncluirPreliminares(),
                regra.isAtiva());
    }
}
