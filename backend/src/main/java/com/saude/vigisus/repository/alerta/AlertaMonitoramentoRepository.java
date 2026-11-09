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
    @Query("""
            select a from AlertaMonitoramento a
            where (:situacao is null or a.situacao = :situacao)
              and (:severidade is null or a.severidade = :severidade)
              and (:siglaUf is null or a.siglaUf = :siglaUf)
              and (:codigoRegra is null or a.regra.codigo = :codigoRegra)
            """)
    @EntityGraph(attributePaths = "regra")
    Page<AlertaMonitoramento> buscar(@Param("situacao") SituacaoAlerta situacao,
                                     @Param("severidade") SeveridadeAlerta severidade,
                                     @Param("siglaUf") String siglaUf,
                                     @Param("codigoRegra") String codigoRegra,
                                     Pageable pageable);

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
