package com.saude.vigisus.service.relatorio;

import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;
import com.saude.vigisus.domain.relatorio.FormatoExportacao;

/**
 * Converte um {@link RelatorioGerado} em arquivo.
 *
 * <p>Todos os exportadores recebem o relatório já montado e nenhum consulta o
 * banco: é o que garante que o PDF, o CSV e o XLSX de uma mesma requisição
 * descrevam exatamente os mesmos números.</p>
 *
 * <p>Independentemente do formato, o arquivo precisa carregar a procedência —
 * fonte, órgão, período coberto, data da última sincronização, metodologia e
 * limitações. Uma tabela que sai da plataforma sem isso deixa de ser
 * verificável no momento em que alguém a abre em outro lugar.</p>
 */
public interface ExportadorRelatorio {

    /**
     * @return formato atendido por este exportador
     */
    FormatoExportacao formato();

    /**
     * Serializa o relatório.
     *
     * @param relatorio relatório montado
     * @return conteúdo do arquivo
     * @throws Exception falha de serialização; o chamador devolve erro ao cliente
     */
    byte[] exportar(RelatorioGerado relatorio) throws Exception;
}
