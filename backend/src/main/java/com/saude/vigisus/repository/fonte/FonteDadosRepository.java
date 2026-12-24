package com.saude.vigisus.repository.fonte;

import com.saude.vigisus.domain.fonte.CategoriaFonte;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.StatusFonte;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

/**
 * Repositório JPA do catálogo de fontes de dados.
 *
 * <p>As consultas por código sustentam as rotas da Central de Fontes, que
 * identificam a base pelo identificador legível e não pelo id numérico.</p>
 */
public interface FonteDadosRepository extends JpaRepository<FonteDados, Long> {

    /**
     * Busca uma fonte pelo identificador legível.
     *
     * @param codigo código estável da fonte (ex.: {@code cnes})
     * @return a fonte, ou vazio se o código não existir
     */
    Optional<FonteDados> findByCodigo(String codigo);

    /**
     * @return fontes da categoria informada, ordenadas por nome
     */
    List<FonteDados> findByCategoriaOrderByNomeAsc(CategoriaFonte categoria);

    /**
     * @return fontes no status informado, ordenadas por nome
     */
    List<FonteDados> findByStatusOrderByNomeAsc(StatusFonte status);

    /**
     * Conta as fontes em determinado status, para os cards do painel.
     *
     * @param status status alvo
     * @return quantidade de fontes no status
     */
    long countByStatus(StatusFonte status);

    /**
     * @return todas as fontes ordenadas por categoria e nome, como exibido na interface
     */
    List<FonteDados> findAllByOrderByCategoriaAscNomeAsc();
}
