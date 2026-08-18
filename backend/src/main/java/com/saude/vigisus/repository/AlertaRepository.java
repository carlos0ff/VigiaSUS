package com.saude.vigisus.repository;

import com.saude.vigisus.domain.Alerta;
import com.saude.vigisus.domain.Estabelecimento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;

/**
 * Repositório JPA para a entidade {@link Alerta}.
 *
 * <p>A operação de exclusão por estabelecimento é usada antes de cada re-análise
 * para garantir que alertas obsoletos não permaneçam na base.</p>
 */
public interface AlertaRepository extends JpaRepository<Alerta, Long> {

    /**
     * Retorna todos os alertas de um estabelecimento.
     *
     * @param estabelecimento estabelecimento alvo
     * @return lista de alertas associados; vazia se não houver nenhum
     */
    List<Alerta> findByEstabelecimento(Estabelecimento estabelecimento);

    /**
     * Remove todos os alertas de um estabelecimento dentro de uma transação.
     *
     * @param estabelecimento estabelecimento cujos alertas serão excluídos
     */
    void deleteByEstabelecimento(Estabelecimento estabelecimento);

    /**
     * Conta alertas pelo nível de severidade.
     *
     * @param severidade {@code "alto"}, {@code "medio"} ou {@code "baixo"}
     * @return quantidade de alertas com a severidade informada
     */
    long countBySeveridade(String severidade);

    /**
     * Conta quantos estabelecimentos distintos possuem ao menos um alerta.
     *
     * @return número de estabelecimentos com alerta
     */
    @Query("SELECT COUNT(DISTINCT a.estabelecimento) FROM Alerta a")
    long countEstabelecimentosComAlerta();
}
