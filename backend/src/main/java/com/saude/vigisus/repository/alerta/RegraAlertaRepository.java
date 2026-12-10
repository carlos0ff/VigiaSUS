package com.saude.vigisus.repository.alerta;

import com.saude.vigisus.domain.alerta.RegraAlerta;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Repositório JPA das regras de monitoramento.
 *
 * <p>As consultas carregam indicador e fonte no mesmo {@code select}: com
 * {@code open-in-view} desligado, a sessão já está fechada quando o motor de
 * avaliação ou o DTO lêem esses vínculos.</p>
 */
public interface RegraAlertaRepository extends JpaRepository<RegraAlerta, Long> {

    /**
     * @param codigo código estável da regra
     * @return a regra, ou vazio se o código não existir
     */
    @EntityGraph(attributePaths = {"indicador", "fonte"})
    Optional<RegraAlerta> findByCodigo(String codigo);

    /**
     * @return todas as regras em ordem alfabética
     */
    @EntityGraph(attributePaths = {"indicador", "fonte"})
    List<RegraAlerta> findAllByOrderByNomeAsc();

    /**
     * @return apenas as regras habilitadas, que são as efetivamente avaliadas
     */
    @EntityGraph(attributePaths = {"indicador", "fonte"})
    List<RegraAlerta> findByAtivaTrueOrderByNomeAsc();

    /**
     * @return quantidade de regras habilitadas
     */
    long countByAtivaTrue();
}
