package com.saude.vigisus.domain.fonte;

import jakarta.persistence.*;
import lombok.*;
import java.time.Duration;
import java.time.Instant;

/**
 * Registro histórico de uma execução de ingestão de uma {@link FonteDados}.
 *
 * <p>Corresponde à tabela {@code data_source_runs}. Cada tentativa gera uma
 * linha — inclusive as que falham — para que a Central de Fontes consiga
 * exibir o histórico completo, as mensagens de erro e as datas de referência
 * sem depender de logs da aplicação.</p>
 */
@Entity
@Table(name = "sincronizacoes_fonte", indexes = {
        @Index(name = "idx_sincronizacao_fonte", columnList = "fonte_id, iniciado_em")
})
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SincronizacaoFonte {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fonte_id", nullable = false)
    private FonteDados fonte;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private StatusSincronizacao status;

    /** Origem do disparo: {@code MANUAL}, {@code AGENDADO} ou {@code INICIALIZACAO}. */
    @Column(name = "disparo", nullable = false, length = 20)
    private String disparo;

    @Column(name = "iniciado_em", nullable = false)
    private Instant iniciadoEm;

    @Column(name = "finalizado_em")
    private Instant finalizadoEm;

    /** Registros lidos da origem, antes de deduplicação. */
    @Column(name = "registros_lidos")
    private Long registrosLidos;

    /** Registros efetivamente gravados ou atualizados na base local. */
    @Column(name = "registros_persistidos")
    private Long registrosPersistidos;

    /** Registros descartados por já existirem com o mesmo conteúdo. */
    @Column(name = "registros_ignorados")
    private Long registrosIgnorados;

    @Column(name = "mensagem_erro", length = 2000)
    private String mensagemErro;

    /** Período de referência dos dados importados, quando a fonte o informa. */
    @Column(name = "periodo_referencia", length = 60)
    private String periodoReferencia;

    /**
     * @return duração da execução, ou {@code null} enquanto ela não terminou
     */
    @Transient
    public Duration getDuracao() {
        if (iniciadoEm == null || finalizadoEm == null) return null;
        return Duration.between(iniciadoEm, finalizadoEm);
    }
}
