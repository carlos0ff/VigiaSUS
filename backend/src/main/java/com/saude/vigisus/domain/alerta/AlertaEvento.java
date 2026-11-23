package com.saude.vigisus.domain.alerta;

import com.saude.vigisus.domain.alerta.SituacaoAlerta;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Generated;

@Entity
@Table(name="alertas_eventos", indexes={@Index(name="idx_evento_alerta", columnList="alerta_id, registrado_em")})
public class AlertaEvento {
    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @Column(name="alerta_id", nullable=false)
    private Long alertaId;
    @Enumerated(value=EnumType.STRING)
    @Column(name="situacao_anterior", length=15)
    private SituacaoAlerta situacaoAnterior;
    @Enumerated(value=EnumType.STRING)
    @Column(name="situacao_nova", nullable=false, length=15)
    private SituacaoAlerta situacaoNova;
    @Column(name="observacao", length=1000)
    private String observacao;
    @Column(name="origem", nullable=false, length=15)
    private String origem;
    @Column(name="registrado_em", nullable=false)
    private Instant registradoEm;

    @Generated
    public static AlertaEventoBuilder builder() {
        return new AlertaEventoBuilder();
    }

    @Generated
    public Long getId() {
        return this.id;
    }

    @Generated
    public Long getAlertaId() {
        return this.alertaId;
    }

    @Generated
    public SituacaoAlerta getSituacaoAnterior() {
        return this.situacaoAnterior;
    }

    @Generated
    public SituacaoAlerta getSituacaoNova() {
        return this.situacaoNova;
    }

    @Generated
    public String getObservacao() {
        return this.observacao;
    }

    @Generated
    public String getOrigem() {
        return this.origem;
    }

    @Generated
    public Instant getRegistradoEm() {
        return this.registradoEm;
    }

    @Generated
    public void setId(Long id) {
        this.id = id;
    }

    @Generated
    public void setAlertaId(Long alertaId) {
        this.alertaId = alertaId;
    }

    @Generated
    public void setSituacaoAnterior(SituacaoAlerta situacaoAnterior) {
        this.situacaoAnterior = situacaoAnterior;
    }

    @Generated
    public void setSituacaoNova(SituacaoAlerta situacaoNova) {
        this.situacaoNova = situacaoNova;
    }

    @Generated
    public void setObservacao(String observacao) {
        this.observacao = observacao;
    }

    @Generated
    public void setOrigem(String origem) {
        this.origem = origem;
    }

    @Generated
    public void setRegistradoEm(Instant registradoEm) {
        this.registradoEm = registradoEm;
    }

    @Generated
    public AlertaEvento() {
    }

    @Generated
    public AlertaEvento(Long id, Long alertaId, SituacaoAlerta situacaoAnterior, SituacaoAlerta situacaoNova, String observacao, String origem, Instant registradoEm) {
        this.id = id;
        this.alertaId = alertaId;
        this.situacaoAnterior = situacaoAnterior;
        this.situacaoNova = situacaoNova;
        this.observacao = observacao;
        this.origem = origem;
        this.registradoEm = registradoEm;
    }

    @Generated
    public static class AlertaEventoBuilder {
        @Generated
        private Long id;
        @Generated
        private Long alertaId;
        @Generated
        private SituacaoAlerta situacaoAnterior;
        @Generated
        private SituacaoAlerta situacaoNova;
        @Generated
        private String observacao;
        @Generated
        private String origem;
        @Generated
        private Instant registradoEm;

        @Generated
        AlertaEventoBuilder() {
        }

        @Generated
        public AlertaEventoBuilder id(Long id) {
            this.id = id;
            return this;
        }

        @Generated
        public AlertaEventoBuilder alertaId(Long alertaId) {
            this.alertaId = alertaId;
            return this;
        }

        @Generated
        public AlertaEventoBuilder situacaoAnterior(SituacaoAlerta situacaoAnterior) {
            this.situacaoAnterior = situacaoAnterior;
            return this;
        }

        @Generated
        public AlertaEventoBuilder situacaoNova(SituacaoAlerta situacaoNova) {
            this.situacaoNova = situacaoNova;
            return this;
        }

        @Generated
        public AlertaEventoBuilder observacao(String observacao) {
            this.observacao = observacao;
            return this;
        }

        @Generated
        public AlertaEventoBuilder origem(String origem) {
            this.origem = origem;
            return this;
        }

        @Generated
        public AlertaEventoBuilder registradoEm(Instant registradoEm) {
            this.registradoEm = registradoEm;
            return this;
        }

        @Generated
        public AlertaEvento build() {
            return new AlertaEvento(this.id, this.alertaId, this.situacaoAnterior, this.situacaoNova, this.observacao, this.origem, this.registradoEm);
        }

        @Generated
        public String toString() {
            return "AlertaEvento.AlertaEventoBuilder(id=" + this.id + ", alertaId=" + this.alertaId + ", situacaoAnterior=" + String.valueOf((Object)this.situacaoAnterior) + ", situacaoNova=" + String.valueOf((Object)this.situacaoNova) + ", observacao=" + this.observacao + ", origem=" + this.origem + ", registradoEm=" + String.valueOf(this.registradoEm) + ")";
        }
    }
}

