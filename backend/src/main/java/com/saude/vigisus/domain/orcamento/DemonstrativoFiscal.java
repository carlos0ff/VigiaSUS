package com.saude.vigisus.domain.orcamento;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * Um anexo do RREO guardado exatamente como o SICONFI o devolveu.
 *
 * <p>A auditoria orçamentária não grava números calculados: guarda o original
 * e recalcula a cada consulta. Assim, todo valor exibido pode ser conferido
 * contra o documento de origem — endereço, instante da coleta e impressão
 * digital ficam ao lado do conteúdo — e uma correção no cálculo vale também
 * para o que já foi coletado.</p>
 *
 * <p>Uma retificação do ente não apaga a versão anterior: conteúdo diferente
 * vira um registro novo, e a análise usa o confirmado mais recentemente. Assim
 * fica registrado que o número mudou, e quando.</p>
 *
 * <p>Um registro com {@code quantidadeLinhas} zero é informação, não lacuna:
 * significa que o ente foi consultado e não havia entregue aquele bimestre.</p>
 */
@Entity
@Table(name = "demonstrativos_fiscais",
        uniqueConstraints = @UniqueConstraint(name = "uk_demonstrativo_fiscal",
                columnNames = {"codigo_ibge", "exercicio", "periodo", "anexo", "sha256"}),
        indexes = @Index(name = "idx_demonstrativo_ente", columnList = "codigo_ibge, exercicio"))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class DemonstrativoFiscal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Código IBGE do ente declarante: 7 dígitos para município, 2 para estado. */
    @Column(name = "codigo_ibge", nullable = false)
    private Integer codigoIbge;

    @Column(name = "exercicio", nullable = false)
    private Integer exercicio;

    /** Bimestre do relatório, de 1 a 6. */
    @Column(name = "periodo", nullable = false)
    private Integer periodo;

    /** Anexo do RREO, como {@code RREO-Anexo 01}. */
    @Column(name = "anexo", nullable = false, length = 30)
    private String anexo;

    /** {@code M} para município, {@code E} para estado. */
    @Column(name = "esfera", nullable = false, length = 1)
    private String esfera;

    /** Nome do declarante registrado no SICONFI. */
    @Column(name = "instituicao", length = 200)
    private String instituicao;

    /** Endereço público da consulta que produziu este conteúdo. */
    @Column(name = "url_origem", nullable = false, length = 600)
    private String urlOrigem;

    /** Primeira vez que este conteúdo exato foi recebido. */
    @Column(name = "coletado_em", nullable = false)
    private Instant coletadoEm;

    /** Última vez que a fonte devolveu este mesmo conteúdo. */
    @Column(name = "verificado_em", nullable = false)
    private Instant verificadoEm;

    /** SHA-256 do conteúdo, para detectar alteração do original guardado. */
    @Column(name = "sha256", nullable = false, length = 64)
    private String sha256;

    @Column(name = "quantidade_linhas", nullable = false)
    private Integer quantidadeLinhas;

    /** Resposta do SICONFI, sem nenhuma transformação. */
    @Column(name = "conteudo", nullable = false, columnDefinition = "text")
    private String conteudo;
}
