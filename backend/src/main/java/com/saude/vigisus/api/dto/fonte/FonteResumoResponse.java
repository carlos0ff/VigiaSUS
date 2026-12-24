package com.saude.vigisus.api.dto.fonte;

import com.saude.vigisus.domain.fonte.FonteDados;

import java.time.Instant;

/**
 * Projeção de uma fonte para a listagem da Central de Fontes.
 *
 * @param codigo                identificador legível usado nas rotas
 * @param nome                  nome da base
 * @param orgao                 órgão responsável pela publicação
 * @param categoria             chave da categoria temática
 * @param categoriaRotulo       nome legível da categoria
 * @param descricao             o que a base divulga
 * @param metodoIntegracao      chave do método de integração
 * @param metodoRotulo          nome legível do método
 * @param status                chave do status operacional
 * @param statusRotulo          nome legível do status
 * @param frequenciaAtualizacao periodicidade declarada pela fonte
 * @param requerCredencial      se a integração depende de chave de acesso
 * @param urlOrigem             endereço oficial da base
 * @param ultimaSincronizacao   instante da última ingestão concluída, ou nulo
 * @param registrosProcessados  registros persistidos na última ingestão, ou nulo
 * @param ultimaMensagemErro    motivo da última falha, ou nulo
 */
public record FonteResumoResponse(
        String codigo,
        String nome,
        String orgao,
        String categoria,
        String categoriaRotulo,
        String descricao,
        String metodoIntegracao,
        String metodoRotulo,
        String status,
        String statusRotulo,
        String frequenciaAtualizacao,
        boolean requerCredencial,
        String urlOrigem,
        Instant ultimaSincronizacao,
        Long registrosProcessados,
        String ultimaMensagemErro) {

    /**
     * Converte a entidade persistida na projeção exposta pela API.
     *
     * @param fonte fonte do catálogo
     * @return projeção correspondente
     */
    public static FonteResumoResponse de(FonteDados fonte) {
        return new FonteResumoResponse(
                fonte.getCodigo(),
                fonte.getNome(),
                fonte.getOrgao(),
                fonte.getCategoria().name(),
                fonte.getCategoria().getRotulo(),
                fonte.getDescricao(),
                fonte.getMetodoIntegracao().name(),
                fonte.getMetodoIntegracao().getRotulo(),
                fonte.getStatus().name(),
                fonte.getStatus().getRotulo(),
                fonte.getFrequenciaAtualizacao(),
                fonte.isRequerCredencial(),
                fonte.getUrlOrigem(),
                fonte.getUltimaSincronizacao(),
                fonte.getRegistrosProcessados(),
                fonte.getUltimaMensagemErro());
    }
}
