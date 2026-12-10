package com.saude.vigisus.api.dto.relatorio;

import com.saude.vigisus.domain.relatorio.Relatorio;

import java.time.Instant;

/**
 * Projeção de uma definição de relatório salva.
 *
 * @param codigo          identificador legível
 * @param titulo          título do relatório
 * @param descricao       objetivo do relatório
 * @param indicadorCodigo indicador analisado
 * @param indicadorNome   nome do indicador analisado
 * @param fonteNome       base de origem do indicador
 * @param siglaUf         recorte por unidade federativa, ou nulo
 * @param codigoMunicipio recorte por município, ou nulo
 * @param periodoInicio   período inicial do recorte, ou nulo
 * @param periodoFim      período final do recorte, ou nulo
 * @param usarPerCapita   se apresenta os valores por habitante
 * @param observacoes     anotações do autor
 * @param criadoEm        quando o relatório foi criado
 * @param atualizadoEm    última alteração da definição
 */
public record RelatorioResponse(
        String codigo,
        String titulo,
        String descricao,
        String indicadorCodigo,
        String indicadorNome,
        String fonteNome,
        String siglaUf,
        Integer codigoMunicipio,
        String periodoInicio,
        String periodoFim,
        boolean usarPerCapita,
        String observacoes,
        Instant criadoEm,
        Instant atualizadoEm) {

    /**
     * Converte a entidade persistida na projeção exposta pela API.
     *
     * @param relatorio definição salva
     * @return projeção correspondente
     */
    public static RelatorioResponse de(Relatorio relatorio) {
        return new RelatorioResponse(
                relatorio.getCodigo(),
                relatorio.getTitulo(),
                relatorio.getDescricao(),
                relatorio.getIndicador().getCodigo(),
                relatorio.getIndicador().getNome(),
                relatorio.getIndicador().getFonte().getNome(),
                relatorio.getSiglaUf(),
                relatorio.getCodigoMunicipio(),
                relatorio.getPeriodoInicio(),
                relatorio.getPeriodoFim(),
                relatorio.isUsarPerCapita(),
                relatorio.getObservacoes(),
                relatorio.getCriadoEm(),
                relatorio.getAtualizadoEm());
    }
}
