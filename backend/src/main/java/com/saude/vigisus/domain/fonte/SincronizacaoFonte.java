package com.saude.vigisus.domain.fonte;

import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.StatusSincronizacao;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Duration;
import java.time.Instant;
import lombok.Generated;

@Entity
@Table(name="sincronizacoes_fonte", indexes={@Index(name="idx_sincronizacao_fonte", columnList="fonte_id, iniciado_em")})
public class SincronizacaoFonte {
    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="fonte_id", nullable=false)
    private FonteDados fonte;
    @Enumerated(value=EnumType.STRING)
    @Column(name="status", nullable=false, length=20)
    private StatusSincronizacao status;
    @Column(name="disparo", nullable=false, length=20)
    private String disparo;
    @Column(name="iniciado_em", nullable=false)
    private Instant iniciadoEm;
    @Column(name="finalizado_em")
    private Instant finalizadoEm;
    @Column(name="registros_lidos")
    private Long registrosLidos;
    @Column(name="registros_persistidos")
    private Long registrosPersistidos;
    @Column(name="registros_ignorados")
    private Long registrosIgnorados;
    @Column(name="mensagem_erro", length=2000)
    private String mensagemErro;
    @Column(name="periodo_referencia", length=60)
    private String periodoReferencia;

    @Transient
    public Duration getDuracao() {
        if (this.iniciadoEm == null || this.finalizadoEm == null) {
            return null;
        }
        return Duration.between(this.iniciadoEm, this.finalizadoEm);
    }

    @Generated
    public static SincronizacaoFonteBuilder builder() {
        return new SincronizacaoFonteBuilder();
    }

    @Generated
    public Long getId() {
        return this.id;
    }

    @Generated
    public FonteDados getFonte() {
        return this.fonte;
    }

    @Generated
    public StatusSincronizacao getStatus() {
        return this.status;
    }

    @Generated
    public String getDisparo() {
        return this.disparo;
    }

    @Generated
    public Instant getIniciadoEm() {
        return this.iniciadoEm;
    }

    @Generated
    public Instant getFinalizadoEm() {
        return this.finalizadoEm;
    }

    @Generated
    public Long getRegistrosLidos() {
        return this.registrosLidos;
    }

    @Generated
    public Long getRegistrosPersistidos() {
        return this.registrosPersistidos;
    }

    @Generated
    public Long getRegistrosIgnorados() {
        return this.registrosIgnorados;
    }

    @Generated
    public String getMensagemErro() {
        return this.mensagemErro;
    }

    @Generated
    public String getPeriodoReferencia() {
        return this.periodoReferencia;
    }

    @Generated
    public void setId(Long id) {
        this.id = id;
    }

    @Generated
    public void setFonte(FonteDados fonte) {
        this.fonte = fonte;
    }

    @Generated
    public void setStatus(StatusSincronizacao status) {
        this.status = status;
    }

    @Generated
    public void setDisparo(String disparo) {
        this.disparo = disparo;
    }

    @Generated
    public void setIniciadoEm(Instant iniciadoEm) {
        this.iniciadoEm = iniciadoEm;
    }

    @Generated
    public void setFinalizadoEm(Instant finalizadoEm) {
        this.finalizadoEm = finalizadoEm;
    }

    @Generated
    public void setRegistrosLidos(Long registrosLidos) {
        this.registrosLidos = registrosLidos;
    }

    @Generated
    public void setRegistrosPersistidos(Long registrosPersistidos) {
        this.registrosPersistidos = registrosPersistidos;
    }

    @Generated
    public void setRegistrosIgnorados(Long registrosIgnorados) {
        this.registrosIgnorados = registrosIgnorados;
    }

    @Generated
    public void setMensagemErro(String mensagemErro) {
        this.mensagemErro = mensagemErro;
    }

    @Generated
    public void setPeriodoReferencia(String periodoReferencia) {
        this.periodoReferencia = periodoReferencia;
    }

    @Generated
    public SincronizacaoFonte() {
    }

    @Generated
    public SincronizacaoFonte(Long id, FonteDados fonte, StatusSincronizacao status, String disparo, Instant iniciadoEm, Instant finalizadoEm, Long registrosLidos, Long registrosPersistidos, Long registrosIgnorados, String mensagemErro, String periodoReferencia) {
        this.id = id;
        this.fonte = fonte;
        this.status = status;
        this.disparo = disparo;
        this.iniciadoEm = iniciadoEm;
        this.finalizadoEm = finalizadoEm;
        this.registrosLidos = registrosLidos;
        this.registrosPersistidos = registrosPersistidos;
        this.registrosIgnorados = registrosIgnorados;
        this.mensagemErro = mensagemErro;
        this.periodoReferencia = periodoReferencia;
    }

    @Generated
    public static class SincronizacaoFonteBuilder {
        @Generated
        private Long id;
        @Generated
        private FonteDados fonte;
        @Generated
        private StatusSincronizacao status;
        @Generated
        private String disparo;
        @Generated
        private Instant iniciadoEm;
        @Generated
        private Instant finalizadoEm;
        @Generated
        private Long registrosLidos;
        @Generated
        private Long registrosPersistidos;
        @Generated
        private Long registrosIgnorados;
        @Generated
        private String mensagemErro;
        @Generated
        private String periodoReferencia;

        @Generated
        SincronizacaoFonteBuilder() {
        }

        @Generated
        public SincronizacaoFonteBuilder id(Long id) {
            this.id = id;
            return this;
        }

        @Generated
        public SincronizacaoFonteBuilder fonte(FonteDados fonte) {
            this.fonte = fonte;
            return this;
        }

        @Generated
        public SincronizacaoFonteBuilder status(StatusSincronizacao status) {
            this.status = status;
            return this;
        }

        @Generated
        public SincronizacaoFonteBuilder disparo(String disparo) {
            this.disparo = disparo;
            return this;
        }

        @Generated
        public SincronizacaoFonteBuilder iniciadoEm(Instant iniciadoEm) {
            this.iniciadoEm = iniciadoEm;
            return this;
        }

        @Generated
        public SincronizacaoFonteBuilder finalizadoEm(Instant finalizadoEm) {
            this.finalizadoEm = finalizadoEm;
            return this;
        }

        @Generated
        public SincronizacaoFonteBuilder registrosLidos(Long registrosLidos) {
            this.registrosLidos = registrosLidos;
            return this;
        }

        @Generated
        public SincronizacaoFonteBuilder registrosPersistidos(Long registrosPersistidos) {
            this.registrosPersistidos = registrosPersistidos;
            return this;
        }

        @Generated
        public SincronizacaoFonteBuilder registrosIgnorados(Long registrosIgnorados) {
            this.registrosIgnorados = registrosIgnorados;
            return this;
        }

        @Generated
        public SincronizacaoFonteBuilder mensagemErro(String mensagemErro) {
            this.mensagemErro = mensagemErro;
            return this;
        }

        @Generated
        public SincronizacaoFonteBuilder periodoReferencia(String periodoReferencia) {
            this.periodoReferencia = periodoReferencia;
            return this;
        }

        @Generated
        public SincronizacaoFonte build() {
            return new SincronizacaoFonte(this.id, this.fonte, this.status, this.disparo, this.iniciadoEm, this.finalizadoEm, this.registrosLidos, this.registrosPersistidos, this.registrosIgnorados, this.mensagemErro, this.periodoReferencia);
        }

        @Generated
        public String toString() {
            return "SincronizacaoFonte.SincronizacaoFonteBuilder(id=" + this.id + ", fonte=" + String.valueOf(this.fonte) + ", status=" + String.valueOf((Object)this.status) + ", disparo=" + this.disparo + ", iniciadoEm=" + String.valueOf(this.iniciadoEm) + ", finalizadoEm=" + String.valueOf(this.finalizadoEm) + ", registrosLidos=" + this.registrosLidos + ", registrosPersistidos=" + this.registrosPersistidos + ", registrosIgnorados=" + this.registrosIgnorados + ", mensagemErro=" + this.mensagemErro + ", periodoReferencia=" + this.periodoReferencia + ")";
        }
    }
}

