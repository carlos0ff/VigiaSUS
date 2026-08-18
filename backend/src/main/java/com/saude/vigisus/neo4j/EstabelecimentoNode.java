package com.saude.vigisus.neo4j;

import lombok.*;
import org.springframework.data.neo4j.core.schema.GeneratedValue;
import org.springframework.data.neo4j.core.schema.Id;
import org.springframework.data.neo4j.core.schema.Node;
import org.springframework.data.neo4j.core.schema.Property;

/**
 * Nó do grafo Neo4j representando um estabelecimento de saúde.
 *
 * <p>Mantém os atributos mínimos necessários para consultas de grafo — como
 * agrupamento por UF/município e ranqueamento por total de alertas — sem
 * duplicar todos os dados relacionais do PostgreSQL.</p>
 */
@Node("Estabelecimento")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class EstabelecimentoNode {

    @Id @GeneratedValue
    private Long id;

    @Property("codigoCnes")
    private String codigoCnes;

    @Property("nome")
    private String nome;

    @Property("tipoUnidade")
    private String tipoUnidade;

    @Property("uf")
    private String uf;

    @Property("municipio")
    private String municipio;

    @Property("cnpj")
    private String cnpj;

    @Property("atendimentoSus")
    private String atendimentoSus;

    @Property("totalAlertas")
    private int totalAlertas;
}
