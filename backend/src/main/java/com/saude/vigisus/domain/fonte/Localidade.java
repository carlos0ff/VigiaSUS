package com.saude.vigisus.domain.fonte;

import jakarta.persistence.*;
import lombok.*;

/**
 * Estado ou município brasileiro, na codificação oficial do IBGE.
 *
 * <p>Corresponde à tabela {@code geographic_locations}. Serve de chave
 * territorial comum entre bases distintas e de denominador populacional
 * para o cálculo de taxas — comparar contagens absolutas entre localidades
 * de portes diferentes produziria leituras enganosas.</p>
 */
@Entity
@Table(name = "localidades", indexes = {
        @Index(name = "idx_localidade_uf", columnList = "sigla_uf")
})
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Localidade {

    /** Código IBGE: 2 dígitos para UF, 7 dígitos para município. */
    @Id
    @Column(name = "codigo_ibge", nullable = false)
    private Integer codigoIbge;

    @Column(name = "nome", nullable = false, length = 150)
    private String nome;

    /** {@code UF} ou {@code MUNICIPIO}. */
    @Column(name = "tipo", nullable = false, length = 15)
    private String tipo;

    @Column(name = "sigla_uf", length = 2)
    private String siglaUf;

    /** Código IBGE da UF à qual o município pertence; nulo para UFs. */
    @Column(name = "codigo_uf")
    private Integer codigoUf;

    @Column(name = "regiao", length = 20)
    private String regiao;

    /** População estimada mais recente importada do IBGE, se disponível. */
    @Column(name = "populacao")
    private Long populacao;

    /** Ano de referência da população, exibido junto de qualquer taxa calculada. */
    @Column(name = "ano_populacao")
    private Integer anoPopulacao;
}
