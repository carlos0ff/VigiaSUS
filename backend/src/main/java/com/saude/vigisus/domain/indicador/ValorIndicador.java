package com.saude.vigisus.domain.indicador;

import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Valor de um {@link Indicador} para uma localidade e um período.
 *
 * <p>Corresponde à tabela {@code indicator_values} e é a unidade mínima
 * consultada pelo Explorador de Dados.</p>
 *
 * <p>A restrição única sobre indicador, localidade e período é o que torna a
 * ingestão idempotente: reimportar a mesma série atualiza as linhas existentes
 * em vez de duplicá-las. Cada valor guarda ainda a execução de ingestão que o
 * gravou, fechando a cadeia de rastreabilidade até a origem oficial.</p>
 */
@Entity
@Table(name = "valores_indicador",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_valor_indicador",
                columnNames = {"indicador_id", "codigo_localidade", "periodo"}),
        indexes = {
                @Index(name = "idx_valor_indicador_periodo", columnList = "indicador_id, periodo"),
                @Index(name = "idx_valor_localidade", columnList = "codigo_localidade")
        })
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ValorIndicador {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "indicador_id", nullable = false)
    private Indicador indicador;

    /** Código IBGE da UF ou do município a que o valor se refere. */
    @Column(name = "codigo_localidade", nullable = false)
    private Integer codigoLocalidade;

    /** Período de referência normalizado: {@code 2021} ou {@code 2021-03}. */
    @Column(name = "periodo", nullable = false, length = 10)
    private String periodo;

    /** Valor bruto na unidade declarada pelo indicador. */
    @Column(name = "valor", nullable = false, precision = 20, scale = 4)
    private BigDecimal valor;

    /**
     * População usada como denominador, capturada na ingestão.
     *
     * <p>Fica gravada em vez de ser buscada na consulta porque a população de
     * uma localidade muda a cada estimativa: recalcular taxas antigas com o
     * denominador de hoje mudaria, retroativamente, séries já publicadas.</p>
     */
    @Column(name = "denominador_populacional")
    private Long denominadorPopulacional;

    @Enumerated(EnumType.STRING)
    @Column(name = "situacao", nullable = false, length = 15)
    private SituacaoValor situacao;

    /** Execução de ingestão que gravou este valor. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sincronizacao_id")
    private SincronizacaoFonte sincronizacao;

    @Column(name = "atualizado_em", nullable = false)
    private Instant atualizadoEm;
}
