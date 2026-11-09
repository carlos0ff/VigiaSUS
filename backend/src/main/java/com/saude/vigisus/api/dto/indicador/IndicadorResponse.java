package com.saude.vigisus.api.dto.indicador;

import com.saude.vigisus.domain.indicador.Indicador;

import java.time.Instant;
import java.util.List;

/**
 * Definição de um indicador com a cobertura efetivamente importada.
 *
 * <p>A cobertura não é declarada no catálogo: ela é medida sobre os valores
 * gravados. Um indicador cadastrado mas nunca sincronizado aparece com zero
 * valores e nenhum período, em vez de parecer disponível.</p>
 *
 * @param codigo            identificador legível
 * @param nome              nome do indicador
 * @param descricao         o que a medida representa
 * @param unidade           unidade dos valores brutos
 * @param nivelTerritorial  chave do nível territorial
 * @param nivelRotulo       nome legível do nível territorial
 * @param periodicidade     periodicidade da série
 * @param metodologia       como o número é produzido e o que não cobre
 * @param admitePerCapita   se dividir pela população produz leitura válida
 * @param fatorPerCapita    habitantes de referência da taxa (1, 1.000, 100.000)
 * @param unidadePerCapita  rótulo da taxa, ex.: {@code Hospitais por 100 mil habitantes}
 * @param fonteCodigo       código da base de origem
 * @param fonteNome         nome da base de origem
 * @param fonteOrgao        órgão responsável pela base
 * @param ultimaAtualizacao última sincronização concluída da base de origem
 * @param totalValores      valores já importados
 * @param totalLocalidades  localidades distintas com valor
 * @param periodos          períodos disponíveis, em ordem cronológica
 * @param ultimoPeriodo     período mais recente com valores, ou nulo
 * @param totalUltimoPeriodo soma nacional do período mais recente, ou nulo
 * @param ultimoPeriodoPreliminar {@code true} quando o período mais recente ainda pode mudar
 */
public record IndicadorResponse(
        String codigo,
        String nome,
        String descricao,
        String unidade,
        String nivelTerritorial,
        String nivelRotulo,
        String periodicidade,
        String metodologia,
        boolean admitePerCapita,
        int fatorPerCapita,
        String unidadePerCapita,
        String fonteCodigo,
        String fonteNome,
        String fonteOrgao,
        Instant ultimaAtualizacao,
        long totalValores,
        long totalLocalidades,
        List<String> periodos,
        String ultimoPeriodo,
        java.math.BigDecimal totalUltimoPeriodo,
        boolean ultimoPeriodoPreliminar) {

    /**
     * Monta a projeção somando a definição à cobertura medida.
     *
     * @param indicador        definição persistida
     * @param totalValores     valores importados
     * @param totalLocalidades localidades distintas com valor
     * @param periodos         períodos disponíveis
     * @param totalUltimo      soma nacional do período mais recente
     * @param preliminar       se o período mais recente ainda é preliminar
     * @return projeção correspondente
     */
    public static IndicadorResponse de(Indicador indicador, long totalValores,
                                       long totalLocalidades, List<String> periodos,
                                       java.math.BigDecimal totalUltimo, boolean preliminar) {
        return new IndicadorResponse(
                indicador.getCodigo(),
                indicador.getNome(),
                indicador.getDescricao(),
                indicador.getUnidade(),
                indicador.getNivelTerritorial().name(),
                indicador.getNivelTerritorial().getRotulo(),
                indicador.getPeriodicidade(),
                indicador.getMetodologia(),
                indicador.isAdmitePerCapita(),
                indicador.getFatorEfetivo(),
                indicador.getUnidadePerCapita(),
                indicador.getFonte().getCodigo(),
                indicador.getFonte().getNome(),
                indicador.getFonte().getOrgao(),
                indicador.getFonte().getUltimaSincronizacao(),
                totalValores,
                totalLocalidades,
                periodos,
                periodos.isEmpty() ? null : periodos.get(periodos.size() - 1),
                totalUltimo,
                preliminar);
    }
}
