package com.saude.vigisus.repository;

import com.saude.vigisus.domain.Estabelecimento;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

/**
 * Repositório JPA para a entidade {@link Estabelecimento}.
 *
 * <p>O método {@code findByCodigoCnes} é o ponto de entrada para verificar se
 * o estabelecimento já está em cache antes de chamar as APIs externas.</p>
 */
public interface EstabelecimentoRepository extends JpaRepository<Estabelecimento, Long> {

    /**
     * Busca um estabelecimento pelo código CNES único.
     *
     * @param codigoCnes código CNES de 7 dígitos
     * @return estabelecimento em cache ou {@link Optional#empty()} se nunca foi analisado
     */
    Optional<Estabelecimento> findByCodigoCnes(String codigoCnes);
}
