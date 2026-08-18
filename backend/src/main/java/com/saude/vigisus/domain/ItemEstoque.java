package com.saude.vigisus.domain;

import jakarta.persistence.*;
import lombok.*;

/**
 * Item de estoque de medicamentos vinculado a um estabelecimento, persistido a partir
 * dos dados do BNAFAR/HORUS.
 *
 * <p>Os itens são apagados e recriados integralmente a cada análise do estabelecimento.</p>
 */
@Entity
@Table(name = "itens_estoque")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ItemEstoque {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "estabelecimento_id", nullable = false)
    private Estabelecimento estabelecimento;

    @Column(name = "codigo_catmat", length = 50)
    private String codigoCatmat;

    @Column(name = "descricao_produto", length = 500)
    private String descricaoProduto;

    @Column(name = "quantidade_estoque")
    private Integer quantidadeEstoque;

    @Column(name = "sigla_programa_saude", length = 100)
    private String siglaProgramaSaude;

    @Column(name = "descricao_programa_saude", length = 500)
    private String descricaoProgramaSaude;

    @Column(name = "sigla_sistema_origem", length = 100)
    private String siglaSistemaOrigem;

    @Column(name = "data_posicao_estoque", length = 50)
    private String dataPosicaoEstoque;

    @Column(name = "data_validade", length = 50)
    private String dataValidade;
}
