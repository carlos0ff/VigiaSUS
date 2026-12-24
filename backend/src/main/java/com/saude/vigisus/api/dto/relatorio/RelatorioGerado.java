package com.saude.vigisus.api.dto.relatorio;

import com.saude.vigisus.api.dto.indicador.ValorResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Relatório montado, pronto para ser exibido ou exportado.
 *
 * <p>Os três exportadores — CSV, XLSX e PDF — consomem esta mesma estrutura.
 * Nenhum deles busca dado por conta própria, para que os arquivos gerados a
 * partir de uma mesma requisição não possam divergir entre si.</p>
 *
 * @param codigo       identificador do relatório
 * @param titulo       título impresso no documento
 * @param descricao    objetivo do relatório
 * @param procedencia  de onde vêm os números
 * @param recorte      filtros aplicados, em texto legível
 * @param estatisticas resumo numérico das linhas
 * @param limitacoes   ressalvas apuradas sobre os dados desta consulta
 * @param observacoes  anotações do autor do relatório
 * @param unidade      unidade dos valores, já ajustada ao modo per capita
 * @param perCapita    {@code true} quando a coluna de valor traz a taxa por habitante
 * @param geradoEm     instante da montagem
 * @param linhas       dados do relatório
 * @param truncado     {@code true} quando o resultado excedeu o teto de linhas
 * @param totalDisponivel linhas que atenderiam ao recorte, antes do teto
 */
public record RelatorioGerado(
        String codigo,
        String titulo,
        String descricao,
        Procedencia procedencia,
        Recorte recorte,
        Estatisticas estatisticas,
        List<String> limitacoes,
        String observacoes,
        String unidade,
        boolean perCapita,
        Instant geradoEm,
        List<ValorResponse> linhas,
        boolean truncado,
        long totalDisponivel) {

    /**
     * Origem dos números, reproduzida em todo arquivo exportado.
     *
     * @param indicadorCodigo   código do indicador
     * @param indicadorNome     nome do indicador
     * @param metodologia       como a fonte produz o número e o que ele não cobre
     * @param fonteNome         nome da base de origem
     * @param fonteOrgao        órgão responsável pela publicação
     * @param fonteUrl          endereço oficial da base
     * @param periodicidade     periodicidade declarada da série
     * @param ultimaAtualizacao última sincronização concluída da fonte
     * @param periodosCobertos  faixa de períodos efetivamente importada
     */
    public record Procedencia(
            String indicadorCodigo,
            String indicadorNome,
            String metodologia,
            String fonteNome,
            String fonteOrgao,
            String fonteUrl,
            String periodicidade,
            Instant ultimaAtualizacao,
            String periodosCobertos) {
    }

    /**
     * Filtros aplicados, já resolvidos para exibição.
     *
     * @param territorio   descrição do recorte territorial
     * @param periodo      descrição do recorte temporal
     * @param baseDeCalculo {@code Valor bruto} ou {@code Por habitante}
     */
    public record Recorte(String territorio, String periodo, String baseDeCalculo) {
    }

    /**
     * Resumo numérico das linhas do relatório.
     *
     * <p>A média é simples entre localidades, não ponderada por população. Em
     * um recorte municipal isso dá a cada município o mesmo peso,
     * independentemente do tamanho — leitura legítima, mas diferente da média
     * nacional do indicador. O rótulo diz isso em todo arquivo exportado.</p>
     *
     * @param linhas          quantidade de valores
     * @param localidades     localidades distintas
     * @param periodos        períodos distintos
     * @param menorValor      menor valor observado
     * @param maiorValor      maior valor observado
     * @param mediaSimples    média aritmética dos valores
     * @param rotuloDaMedia   descrição do que a média representa
     */
    public record Estatisticas(
            int linhas,
            long localidades,
            long periodos,
            BigDecimal menorValor,
            BigDecimal maiorValor,
            BigDecimal mediaSimples,
            String rotuloDaMedia) {
    }
}
