package com.saude.vigisus.repository.alerta;

import com.saude.vigisus.domain.alerta.AlertaMonitoramento;
import com.saude.vigisus.domain.alerta.SeveridadeAlerta;
import com.saude.vigisus.domain.alerta.SituacaoAlerta;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Set;

/**
 * Repositório JPA dos alertas gerados.
 *
 * <p>A consulta de chaves existentes é o que permite ao motor de avaliação
 * decidir, em memória e de uma vez, quais achados já viraram alerta — verificar
 * um a um geraria uma consulta por localidade avaliada.</p>
 */
public interface AlertaMonitoramentoRepository extends JpaRepository<AlertaMonitoramento, Long> {

    /**
     * Consulta paginada com filtros combináveis; parâmetros nulos são ignorados.
     *
     * @param situacao   estágio de tratamento, ou nulo para todos
     * @param severidade prioridade, ou nulo para todas
     * @param siglaUf    unidade federativa, ou nulo para todas
     * @param codigoRegra código da regra, ou nulo para todas
     * @param pageable   paginação e ordenação
     * @return página de alertas
     */
    /**
     * Predicado comum da listagem e de todos os agrupamentos do resumo: os
     * números do painel e a lista saem sempre do mesmo recorte.
     */
    String FILTRO = """
             where (:situacao is null or a.situacao = :situacao)
               and (:severidade is null or a.severidade = :severidade)
               and (:siglaUf is null or a.siglaUf = :siglaUf)
               and (:codigoLocalidade is null or a.codigoLocalidade = :codigoLocalidade)
               and (:codigoRegra is null or a.regra.codigo = :codigoRegra)
               and (:periodo is null or a.periodo = :periodo)
            """;

    @Query("select a from AlertaMonitoramento a" + FILTRO)
    @EntityGraph(attributePaths = {"regra", "regra.indicadorComparacao"})
    Page<AlertaMonitoramento> buscar(@Param("situacao") SituacaoAlerta situacao,
                                     @Param("severidade") SeveridadeAlerta severidade,
                                     @Param("siglaUf") String siglaUf,
                                     @Param("codigoLocalidade") Integer codigoLocalidade,
                                     @Param("codigoRegra") String codigoRegra,
                                     @Param("periodo") String periodo,
                                     Pageable pageable);

    // ─── Agrupamentos do resumo: cada um devolve [chave..., quantidade] ──────

    @Query("select a.situacao, count(a) from AlertaMonitoramento a" + FILTRO + " group by a.situacao")
    java.util.List<Object[]> contarPorSituacao(@Param("situacao") SituacaoAlerta situacao,
            @Param("severidade") SeveridadeAlerta severidade, @Param("siglaUf") String siglaUf,
            @Param("codigoLocalidade") Integer codigoLocalidade, @Param("codigoRegra") String codigoRegra,
            @Param("periodo") String periodo);

    @Query("select a.severidade, count(a) from AlertaMonitoramento a" + FILTRO + " group by a.severidade")
    java.util.List<Object[]> contarPorSeveridade(@Param("situacao") SituacaoAlerta situacao,
            @Param("severidade") SeveridadeAlerta severidade, @Param("siglaUf") String siglaUf,
            @Param("codigoLocalidade") Integer codigoLocalidade, @Param("codigoRegra") String codigoRegra,
            @Param("periodo") String periodo);

    @Query("select a.siglaUf, count(a) from AlertaMonitoramento a" + FILTRO
            + " and a.siglaUf is not null group by a.siglaUf order by count(a) desc")
    java.util.List<Object[]> contarPorUf(@Param("situacao") SituacaoAlerta situacao,
            @Param("severidade") SeveridadeAlerta severidade, @Param("siglaUf") String siglaUf,
            @Param("codigoLocalidade") Integer codigoLocalidade, @Param("codigoRegra") String codigoRegra,
            @Param("periodo") String periodo);

    @Query("select a.codigoLocalidade, a.nomeLocalidade, a.siglaUf, count(a) from AlertaMonitoramento a" + FILTRO
            + " and a.codigoLocalidade is not null group by a.codigoLocalidade, a.nomeLocalidade, a.siglaUf"
            + " order by count(a) desc, a.nomeLocalidade asc")
    java.util.List<Object[]> contarPorMunicipio(@Param("situacao") SituacaoAlerta situacao,
            @Param("severidade") SeveridadeAlerta severidade, @Param("siglaUf") String siglaUf,
            @Param("codigoLocalidade") Integer codigoLocalidade, @Param("codigoRegra") String codigoRegra,
            @Param("periodo") String periodo, Pageable limite);

    @Query("select a.regra.codigo, a.regra.nome, a.regra.tipo, count(a) from AlertaMonitoramento a" + FILTRO
            + " group by a.regra.codigo, a.regra.nome, a.regra.tipo order by count(a) desc")
    java.util.List<Object[]> contarPorRegra(@Param("situacao") SituacaoAlerta situacao,
            @Param("severidade") SeveridadeAlerta severidade, @Param("siglaUf") String siglaUf,
            @Param("codigoLocalidade") Integer codigoLocalidade, @Param("codigoRegra") String codigoRegra,
            @Param("periodo") String periodo);

    @Query("select a.periodo, count(a) from AlertaMonitoramento a" + FILTRO
            + " and a.periodo is not null group by a.periodo order by a.periodo desc")
    java.util.List<Object[]> contarPorPeriodo(@Param("situacao") SituacaoAlerta situacao,
            @Param("severidade") SeveridadeAlerta severidade, @Param("siglaUf") String siglaUf,
            @Param("codigoLocalidade") Integer codigoLocalidade, @Param("codigoRegra") String codigoRegra,
            @Param("periodo") String periodo);

    @Query("select a.codigoFonte, count(a) from AlertaMonitoramento a" + FILTRO
            + " and a.codigoFonte is not null group by a.codigoFonte order by count(a) desc")
    java.util.List<Object[]> contarPorFonte(@Param("situacao") SituacaoAlerta situacao,
            @Param("severidade") SeveridadeAlerta severidade, @Param("siglaUf") String siglaUf,
            @Param("codigoLocalidade") Integer codigoLocalidade, @Param("codigoRegra") String codigoRegra,
            @Param("periodo") String periodo);

    /** Quantos sinais do recorte se apoiam em valor preliminar (ainda em validação pela fonte). */
    @Query("select count(a) from AlertaMonitoramento a" + FILTRO + " and a.baseadoEmPreliminar = true")
    long contarPreliminares(@Param("situacao") SituacaoAlerta situacao,
            @Param("severidade") SeveridadeAlerta severidade, @Param("siglaUf") String siglaUf,
            @Param("codigoLocalidade") Integer codigoLocalidade, @Param("codigoRegra") String codigoRegra,
            @Param("periodo") String periodo);

    /**
     * Chaves de deduplicação já registradas, para o motor não recriar alertas.
     *
     * @return conjunto de chaves existentes
     */
    @Query("select a.chaveDeduplicacao from AlertaMonitoramento a")
    Set<String> chavesExistentes();

    /**
     * Alertas de uma localidade, do mais recente para o mais antigo.
     *
     * @param codigoLocalidade código IBGE da localidade
     * @return alertas da localidade
     */
    @EntityGraph(attributePaths = "regra")
    java.util.List<AlertaMonitoramento> findByCodigoLocalidadeOrderByCriadoEmDesc(Integer codigoLocalidade);

    /**
     * @param situacao estágio de tratamento
     * @return quantidade de alertas nesse estágio
     */
    long countBySituacao(SituacaoAlerta situacao);

    /**
     * @param severidade prioridade
     * @param situacao   estágio de tratamento
     * @return quantidade de alertas que combinam os dois
     */
    long countBySeveridadeAndSituacao(SeveridadeAlerta severidade, SituacaoAlerta situacao);
}
