package com.saude.vigisus.neo4j;

import org.springframework.data.neo4j.repository.Neo4jRepository;
import java.util.Optional;

/**
 * Repositório Spring Data Neo4j para nós {@link EstabelecimentoNode}.
 *
 * <p>Usado para criar ou atualizar o nó no grafo após cada análise de estabelecimento.</p>
 */
public interface EstabelecimentoNodeRepository extends Neo4jRepository<EstabelecimentoNode, Long> {

    /**
     * Localiza um nó pelo código CNES.
     *
     * @param codigoCnes código CNES de 7 dígitos
     * @return nó existente ou {@link Optional#empty()} se ainda não foi sincronizado ao grafo
     */
    Optional<EstabelecimentoNode> findByCodigoCnes(String codigoCnes);
}
