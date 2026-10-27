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
 * @param fonteCodigo       código da base de origem
 * @param fonteNome         nome da base de origem
 * @param fonteOrgao        órgão responsável pela base
 * @param ultimaAtualizacao última sincronização concluída da base de origem
 * @param totalValores      valores já importados
 * @param totalLocalidades  localidades distintas com valor
 * @param periodos          períodos disponíveis, em ordem cronológica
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
        String fonteCodigo,
        String fonteNome,
        String fonteOrgao,
        Instant ultimaAtualizacao,
        long totalValores,
        long totalLocalidades,
        List<String> periodos) {

    /**
     * Monta a projeção somando a definição à cobertura medida.
     *
     * @param indicador        definição persistida
     * @param totalValores     valores importados
     * @param totalLocalidades localidades distintas com valor
     * @param periodos         períodos disponíveis
     * @return projeção correspondente
     */
    public static IndicadorResponse de(Indicador indicador, long totalValores,
                                       long totalLocalidades, List<String> periodos) {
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
                indicador.getFonte().getCodigo(),
                indicador.getFonte().getNome(),
                indicador.getFonte().getOrgao(),
                indicador.getFonte().getUltimaSincronizacao(),
                totalValores,
                totalLocalidades,
                periodos);
    }
}
