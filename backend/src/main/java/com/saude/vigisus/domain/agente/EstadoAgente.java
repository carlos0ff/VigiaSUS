package com.saude.vigisus.domain.agente;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Generated;

@Entity
@Table(name="agente_estado")
public class EstadoAgente {
    public static final long ID = 1L;
    @Id
    private Long id;
    @Column(name="pausado", nullable=false)
    private boolean pausado;
    @Column(name="motivo_pausa", length=300)
    private String motivoPausa;
    @Column(name="alterado_em")
    private Instant alteradoEm;
    @Column(name="ultima_verificacao")
    private Instant ultimaVerificacao;

    @Generated
    public static EstadoAgenteBuilder builder() {
        return new EstadoAgenteBuilder();
    }

    @Generated
    public Long getId() {
        return this.id;
    }

    @Generated
    public boolean isPausado() {
        return this.pausado;
    }

    @Generated
    public String getMotivoPausa() {
        return this.motivoPausa;
    }

    @Generated
    public Instant getAlteradoEm() {
        return this.alteradoEm;
    }

    @Generated
    public Instant getUltimaVerificacao() {
        return this.ultimaVerificacao;
    }

    @Generated
    public void setId(Long id) {
        this.id = id;
    }

    @Generated
    public void setPausado(boolean pausado) {
        this.pausado = pausado;
    }

    @Generated
    public void setMotivoPausa(String motivoPausa) {
        this.motivoPausa = motivoPausa;
    }

    @Generated
    public void setAlteradoEm(Instant alteradoEm) {
        this.alteradoEm = alteradoEm;
    }

    @Generated
    public void setUltimaVerificacao(Instant ultimaVerificacao) {
        this.ultimaVerificacao = ultimaVerificacao;
    }

    @Generated
    public EstadoAgente() {
    }

    @Generated
    public EstadoAgente(Long id, boolean pausado, String motivoPausa, Instant alteradoEm, Instant ultimaVerificacao) {
        this.id = id;
        this.pausado = pausado;
        this.motivoPausa = motivoPausa;
        this.alteradoEm = alteradoEm;
        this.ultimaVerificacao = ultimaVerificacao;
    }

    @Generated
    public static class EstadoAgenteBuilder {
        @Generated
        private Long id;
        @Generated
        private boolean pausado;
        @Generated
        private String motivoPausa;
        @Generated
        private Instant alteradoEm;
        @Generated
        private Instant ultimaVerificacao;

        @Generated
        EstadoAgenteBuilder() {
        }

        @Generated
        public EstadoAgenteBuilder id(Long id) {
            this.id = id;
            return this;
        }

        @Generated
        public EstadoAgenteBuilder pausado(boolean pausado) {
            this.pausado = pausado;
            return this;
        }

        @Generated
        public EstadoAgenteBuilder motivoPausa(String motivoPausa) {
            this.motivoPausa = motivoPausa;
            return this;
        }

        @Generated
        public EstadoAgenteBuilder alteradoEm(Instant alteradoEm) {
            this.alteradoEm = alteradoEm;
            return this;
        }

        @Generated
        public EstadoAgenteBuilder ultimaVerificacao(Instant ultimaVerificacao) {
            this.ultimaVerificacao = ultimaVerificacao;
            return this;
        }

        @Generated
        public EstadoAgente build() {
            return new EstadoAgente(this.id, this.pausado, this.motivoPausa, this.alteradoEm, this.ultimaVerificacao);
        }

        @Generated
        public String toString() {
            return "EstadoAgente.EstadoAgenteBuilder(id=" + this.id + ", pausado=" + this.pausado + ", motivoPausa=" + this.motivoPausa + ", alteradoEm=" + String.valueOf(this.alteradoEm) + ", ultimaVerificacao=" + String.valueOf(this.ultimaVerificacao) + ")";
        }
    }
}

