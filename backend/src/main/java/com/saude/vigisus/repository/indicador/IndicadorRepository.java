package com.saude.vigisus.repository.indicador;

import com.saude.vigisus.domain.indicador.Indicador;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Repositório JPA das definições de indicadores.
 *
 * <p>As consultas trazem a fonte no mesmo {@code select}: com
 * {@code open-in-view} desligado, a sessão já está fechada quando o DTO lê o
 * nome da base de origem.</p>
 */
public interface IndicadorRepository extends JpaRepository<Indicador, Long> {

    /**
     * Busca um indicador pelo identificador legível.
     *
     * @param codigo código estável do indicador
     * @return o indicador, ou vazio se o código não existir
     */
    @EntityGraph(attributePaths = "fonte")
    Optional<Indicador> findByCodigo(String codigo);

    /**
     * @return todos os indicadores em ordem alfabética, com a fonte carregada
     */
    @EntityGraph(attributePaths = "fonte")
    List<Indicador> findAllByOrderByNomeAsc();
}
