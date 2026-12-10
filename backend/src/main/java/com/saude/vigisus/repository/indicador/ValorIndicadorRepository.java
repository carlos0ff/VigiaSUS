package com.saude.vigisus.repository.indicador;

import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.ValorIndicador;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Repositório JPA dos valores agregados consultados pelo Explorador de Dados.
 *
 * <p>Os filtros territoriais e temporais são resolvidos no banco, não em
 * memória: uma série municipal tem dezenas de milhares de linhas, e trazer
 * tudo para filtrar na aplicação inviabilizaria a paginação.</p>
 *
 * <p>O recorte temporal compara os períodos como texto. Isso funciona porque os
 * períodos são gravados normalizados e zero-padded ({@code 2021}, {@code 2021-03}),
 * formato em que a ordem lexicográfica coincide com a cronológica.</p>
 */
public interface ValorIndicadorRepository extends JpaRepository<ValorIndicador, Long> {

    /**
     * Consulta paginada com filtros combináveis; parâmetros nulos são ignorados.
     *
     * @param indicador     indicador obrigatório
     * @param siglaUf       sigla da unidade federativa, ou nulo para todas
     * @param codigoMunicipio código IBGE de um município específico, ou nulo
     * @param periodoInicio período inicial inclusivo, ou nulo
     * @param periodoFim    período final inclusivo, ou nulo
     * @param pageable      paginação e ordenação
     * @return página de valores
     */
    @Query("""
            select v from ValorIndicador v
            where v.indicador = :indicador
              and (:codigoMunicipio is null or v.codigoLocalidade = :codigoMunicipio)
              and (:periodoInicio is null or v.periodo >= :periodoInicio)
              and (:periodoFim is null or v.periodo <= :periodoFim)
              and (:siglaUf is null or v.codigoLocalidade in
                   (select l.codigoIbge from Localidade l where l.siglaUf = :siglaUf))
            """)
    Page<ValorIndicador> buscar(@Param("indicador") Indicador indicador,
                                @Param("siglaUf") String siglaUf,
                                @Param("codigoMunicipio") Integer codigoMunicipio,
                                @Param("periodoInicio") String periodoInicio,
                                @Param("periodoFim") String periodoFim,
                                Pageable pageable);

    /**
     * Série temporal de uma única localidade, em ordem cronológica.
     *
     * @param indicador       indicador alvo
     * @param codigoLocalidade código IBGE da localidade
     * @return valores ordenados por período
     */
    List<ValorIndicador> findByIndicadorAndCodigoLocalidadeOrderByPeriodoAsc(
            Indicador indicador, Integer codigoLocalidade);

    /**
     * Valores de um indicador num período, sobre todas as localidades.
     *
     * @param indicador indicador alvo
     * @param periodo   período
     * @return um valor por localidade
     */
    List<ValorIndicador> findByIndicadorAndPeriodo(Indicador indicador, String periodo);

    /**
     * Todos os valores de um indicador, usados pela ingestão para decidir entre
     * inserir e atualizar sem uma consulta por linha.
     *
     * @param indicador indicador alvo
     * @return valores existentes
     */
    List<ValorIndicador> findByIndicador(Indicador indicador);

    /**
     * @param indicador indicador alvo
     * @return quantidade de valores armazenados
     */
    long countByIndicador(Indicador indicador);

    /**
     * Períodos distintos disponíveis para um indicador, em ordem cronológica.
     *
     * @param indicador indicador alvo
     * @return lista de períodos
     */
    @Query("select distinct v.periodo from ValorIndicador v where v.indicador = :indicador order by v.periodo")
    List<String> periodosDisponiveis(@Param("indicador") Indicador indicador);

    /**
     * Soma dos valores de um período, sobre todas as localidades.
     *
     * <p>Para contagens e valores monetários, a soma municipal é o total
     * nacional: hospitais do país, PIB do país. Não faz sentido para taxas,
     * e por isso nenhum indicador do catálogo é armazenado como taxa — a taxa
     * é sempre calculada na leitura.</p>
     *
     * @param indicador indicador alvo
     * @param periodo   período somado
     * @return a soma, ou {@code null} quando o período não tem valores
     */
    @Query("select sum(v.valor) from ValorIndicador v where v.indicador = :indicador and v.periodo = :periodo")
    java.math.BigDecimal somaNoPeriodo(@Param("indicador") Indicador indicador, @Param("periodo") String periodo);

    /**
     * @return {@code true} se o período tem ao menos um valor na situação informada
     */
    boolean existsByIndicadorAndPeriodoAndSituacao(Indicador indicador, String periodo,
                                                   com.saude.vigisus.domain.indicador.SituacaoValor situacao);

    /**
     * @param indicador indicador alvo
     * @return quantidade de localidades distintas com valor
     */
    @Query("select count(distinct v.codigoLocalidade) from ValorIndicador v where v.indicador = :indicador")
    long contarLocalidades(@Param("indicador") Indicador indicador);

    /**
     * Valores de vários indicadores para um conjunto de localidades, em todos os períodos.
     *
     * @param indicadores indicadores desejados
     * @param codigos     códigos IBGE das localidades
     * @return os valores encontrados, com o indicador carregado
     */
    @Query("""
            select v from ValorIndicador v join fetch v.indicador
            where v.indicador in :indicadores and v.codigoLocalidade in :codigos
            """)
    List<ValorIndicador> deIndicadoresELocalidades(@Param("indicadores") java.util.Collection<Indicador> indicadores,
                                                   @Param("codigos") java.util.Collection<Integer> codigos);
}
