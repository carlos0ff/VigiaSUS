package com.saude.vigisus.api.dto.indicador;

import java.time.Instant;
import java.util.List;

/**
 * Resultado de uma consulta do Explorador, com a procedência sempre junto.
 *
 * <p>Os metadados acompanham cada página de propósito: uma tabela exportada ou
 * copiada sem fonte, período e data de atualização deixa de ser verificável no
 * momento em que sai da tela.</p>
 *
 * @param indicador      definição e cobertura do indicador consultado
 * @param filtros        eco dos filtros efetivamente aplicados
 * @param pagina         índice da página, começando em zero
 * @param tamanhoPagina  itens por página
 * @param totalElementos total de linhas que atendem aos filtros
 * @param totalPaginas   total de páginas
 * @param valores        linhas da página
 */
public record ConsultaResponse(
        IndicadorResponse indicador,
        FiltrosAplicados filtros,
        int pagina,
        int tamanhoPagina,
        long totalElementos,
        int totalPaginas,
        List<ValorResponse> valores) {

    /**
     * Filtros considerados na consulta, já normalizados.
     *
     * @param uf             sigla da unidade federativa, ou nulo
     * @param codigoMunicipio código IBGE do município, ou nulo
     * @param periodoInicio  período inicial inclusivo, ou nulo
     * @param periodoFim     período final inclusivo, ou nulo
     * @param geradoEm       instante em que a consulta foi atendida
     */
    public record FiltrosAplicados(
            String uf,
            Integer codigoMunicipio,
            String periodoInicio,
            String periodoFim,
            Instant geradoEm) {
    }
}
