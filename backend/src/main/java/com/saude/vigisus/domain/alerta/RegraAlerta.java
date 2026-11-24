package com.saude.vigisus.domain.alerta;

import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.indicador.Indicador;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Condição configurável que, quando atendida, gera um {@link AlertaMonitoramento}.
 *
 * <p>Corresponde à tabela {@code alert_rules}. Uma regra declara o que vigiar
 * (indicador ou fonte), com que comparação, a partir de qual limiar e sobre
 * qual recorte territorial.</p>
 */
@Entity
@Table(name = "regras_alerta")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class RegraAlerta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Identificador estável e legível, usado nas rotas da API. */
    @Column(name = "codigo", unique = true, nullable = false, length = 60)
    private String codigo;

    @Column(name = "nome", nullable = false, length = 255)
    private String nome;

    @Column(name = "descricao", length = 1000)
    private String descricao;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo", nullable = false, length = 30)
    private TipoRegra tipo;

    /** Indicador vigiado; nulo nas regras que avaliam a ingestão. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "indicador_id")
    private Indicador indicador;

    /** Denominador das regras de razão entre indicadores; nulo nas demais. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "indicador_comparacao_id")
    private Indicador indicadorComparacao;

    /** Fonte vigiada; nulo nas regras que avaliam valores de indicador. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fonte_id")
    private FonteDados fonte;

    @Enumerated(EnumType.STRING)
    @Column(name = "comparador", nullable = false, length = 35)
    private ComparadorRegra comparador;

    /**
     * Limiar da comparação.
     *
     * <p>Em pontos percentuais para {@link TipoRegra#VARIACAO_PERCENTUAL}, na
     * unidade do indicador para {@link TipoRegra#LIMIAR_ABSOLUTO}, em dias para
     * {@link TipoRegra#DADOS_DESATUALIZADOS}.</p>
     */
    @Column(name = "limiar", nullable = false, precision = 20, scale = 4)
    private BigDecimal limiar;

    @Enumerated(EnumType.STRING)
    @Column(name = "severidade", nullable = false, length = 10)
    private SeveridadeAlerta severidade;

    /** Restringe a avaliação a uma UF; nulo aplica a regra ao país inteiro. */
    @Column(name = "sigla_uf", length = 2)
    private String siglaUf;

    /**
     * Compara valores por habitante em vez de valores brutos.
     *
     * <p>Sem isso, uma regra de limiar absoluto sobre municípios selecionaria
     * sempre as mesmas capitais — o valor acompanha o tamanho da população, não
     * a condição que se quer vigiar.</p>
     */
    @Column(name = "usar_per_capita", nullable = false)
    private boolean usarPerCapita;

    /**
     * População mínima para a localidade ser avaliada; nulo não filtra.
     *
     * <p>Em municípios muito pequenos, poucos casos a mais produzem variações
     * percentuais enormes que são ruído estatístico, não sinal. Sem este corte,
     * a lista de alertas é dominada por eles e perde utilidade.</p>
     */
    @Column(name = "populacao_minima")
    private Long populacaoMinima;

    /**
     * Avalia também valores marcados como preliminares.
     *
     * <p>Desligado por padrão: séries recentes sobem incompletas e a
     * "queda" que elas mostram costuma ser atraso de notificação.</p>
     */
    @Column(name = "incluir_preliminares", nullable = false)
    private boolean incluirPreliminares;

    @Column(name = "ativa", nullable = false)
    private boolean ativa;

    @Column(name = "criado_em", nullable = false)
    private Instant criadoEm;

    @Column(name = "atualizado_em", nullable = false)
    private Instant atualizadoEm;
}
