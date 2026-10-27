package com.saude.vigisus.domain.alerta;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Sinal gerado quando uma {@link RegraAlerta} encontra a condição que vigia.
 *
 * <p>Corresponde à tabela {@code alerts}. Um alerta é <strong>indicação de que
 * algo merece ser olhado</strong>, nunca confirmação de surto, fraude ou
 * irregularidade: a plataforma compara números publicados e não tem como saber
 * se a variação veio do fenômeno real, de mudança de critério de registro ou de
 * atraso de notificação.</p>
 *
 * <p>Os valores que motivaram o alerta ficam copiados aqui, e não apenas
 * referenciados. Quando a fonte revisa a série — o que acontece rotineiramente
 * no SIM e no SINAN — o alerta precisa continuar mostrando o número que
 * efetivamente o disparou, ou o histórico deixa de explicar a própria decisão.</p>
 */
@Entity
@Table(name = "alertas_monitoramento",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_alerta_deduplicacao",
                columnNames = "chave_deduplicacao"),
        indexes = {
                @Index(name = "idx_alerta_situacao", columnList = "situacao, severidade"),
                @Index(name = "idx_alerta_criado", columnList = "criado_em")
        })
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AlertaMonitoramento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "regra_id", nullable = false)
    private RegraAlerta regra;

    /**
     * Identidade do alerta, usada para não repetir o mesmo sinal.
     *
     * <p>Combina regra, alvo e período. Reavaliar as regras todo dia não pode
     * encher a tela com cópias do mesmo achado — a restrição única no banco
     * garante isso mesmo se duas avaliações rodarem em paralelo.</p>
     */
    @Column(name = "chave_deduplicacao", nullable = false, length = 255)
    private String chaveDeduplicacao;

    @Enumerated(EnumType.STRING)
    @Column(name = "severidade", nullable = false, length = 10)
    private SeveridadeAlerta severidade;

    @Enumerated(EnumType.STRING)
    @Column(name = "situacao", nullable = false, length = 15)
    private SituacaoAlerta situacao;

    @Column(name = "titulo", nullable = false, length = 255)
    private String titulo;

    @Column(name = "detalhe", length = 2000)
    private String detalhe;

    /** Código do indicador avaliado; nulo nos alertas de ingestão. */
    @Column(name = "codigo_indicador", length = 60)
    private String codigoIndicador;

    /** Código da fonte envolvida, sempre preenchido. */
    @Column(name = "codigo_fonte", nullable = false, length = 60)
    private String codigoFonte;

    /** Código IBGE da localidade; nulo nos alertas de ingestão. */
    @Column(name = "codigo_localidade")
    private Integer codigoLocalidade;

    /** Nome da localidade no momento do alerta. */
    @Column(name = "nome_localidade", length = 150)
    private String nomeLocalidade;

    @Column(name = "sigla_uf", length = 2)
    private String siglaUf;

    @Column(name = "periodo", length = 10)
    private String periodo;

    /** Período usado como base de comparação nas regras de variação. */
    @Column(name = "periodo_comparacao", length = 10)
    private String periodoComparacao;

    @Column(name = "valor_observado", precision = 20, scale = 4)
    private BigDecimal valorObservado;

    @Column(name = "valor_comparacao", precision = 20, scale = 4)
    private BigDecimal valorComparacao;

    /** Variação percentual apurada, quando a regra é de variação. */
    @Column(name = "variacao_percentual", precision = 12, scale = 2)
    private BigDecimal variacaoPercentual;

    /** {@code true} quando algum valor avaliado ainda era preliminar. */
    @Column(name = "baseado_em_preliminar", nullable = false)
    private boolean baseadoEmPreliminar;

    /** Anotação da equipe ao mudar a situação. */
    @Column(name = "observacao", length = 1000)
    private String observacao;

    @Column(name = "criado_em", nullable = false)
    private Instant criadoEm;

    @Column(name = "atualizado_em", nullable = false)
    private Instant atualizadoEm;
}
