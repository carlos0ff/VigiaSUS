package com.saude.vigisus.repository;

import com.saude.vigisus.domain.Estabelecimento;
import com.saude.vigisus.domain.ItemEstoque;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

/**
 * Repositório JPA para a entidade {@link ItemEstoque}.
 *
 * <p>Os itens de estoque são apagados e recriados integralmente a cada nova análise,
 * portanto a operação de exclusão em lote é o caso de uso principal deste repositório.</p>
 */
public interface ItemEstoqueRepository extends JpaRepository<ItemEstoque, Long> {

    /**
     * Retorna todos os itens de estoque de um estabelecimento.
     *
     * @param estabelecimento estabelecimento alvo
     * @return lista de itens; vazia se não houver estoque cadastrado
     */
    List<ItemEstoque> findByEstabelecimento(Estabelecimento estabelecimento);

    /**
     * Remove todos os itens de estoque de um estabelecimento.
     *
     * <p>Chamado antes de recriar o estoque com dados frescos do BNAFAR/HORUS.</p>
     *
     * @param estabelecimento estabelecimento cujos itens serão excluídos
     */
    void deleteByEstabelecimento(Estabelecimento estabelecimento);
}
