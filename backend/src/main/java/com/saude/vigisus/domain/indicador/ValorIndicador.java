package com.saude.vigisus.domain.indicador;

import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.SituacaoValor;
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
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Generated;

@Entity
@Table(name="valores_indicador", uniqueConstraints={@UniqueConstraint(name="uk_valor_indicador", columnNames={"indicador_id", "codigo_localidade", "periodo"})}, indexes={@Index(name="idx_valor_indicador_periodo", columnList="indicador_id, periodo"), @Index(name="idx_valor_localidade", columnList="codigo_localidade")})
public class ValorIndicador {
    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="indicador_id", nullable=false)
    private Indicador indicador;
    @Column(name="codigo_localidade", nullable=false)
    private Integer codigoLocalidade;
    @Column(name="periodo", nullable=false, length=10)
    private String periodo;
    @Column(name="valor", nullable=false, precision=20, scale=4)
    private BigDecimal valor;
    @Column(name="denominador_populacional")
    private Long denominadorPopulacional;
    @Enumerated(value=EnumType.STRING)
    @Column(name="situacao", nullable=false, length=15)
    private SituacaoValor situacao;
    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="sincronizacao_id")
    private SincronizacaoFonte sincronizacao;
    @Column(name="atualizado_em", nullable=false)
    private Instant atualizadoEm;

    @Generated
    public static ValorIndicadorBuilder builder() {
        return new ValorIndicadorBuilder();
    }

    @Generated
    public Long getId() {
        return this.id;
    }

    @Generated
    public Indicador getIndicador() {
        return this.indicador;
    }

    @Generated
    public Integer getCodigoLocalidade() {
        return this.codigoLocalidade;
    }

    @Generated
    public String getPeriodo() {
        return this.periodo;
    }

    @Generated
    public BigDecimal getValor() {
        return this.valor;
    }

    @Generated
    public Long getDenominadorPopulacional() {
        return this.denominadorPopulacional;
    }

    @Generated
    public SituacaoValor getSituacao() {
        return this.situacao;
    }

    @Generated
    public SincronizacaoFonte getSincronizacao() {
        return this.sincronizacao;
    }

    @Generated
    public Instant getAtualizadoEm() {
        return this.atualizadoEm;
    }

    @Generated
    public void setId(Long id) {
        this.id = id;
    }

    @Generated
    public void setIndicador(Indicador indicador) {
        this.indicador = indicador;
    }

    @Generated
    public void setCodigoLocalidade(Integer codigoLocalidade) {
        this.codigoLocalidade = codigoLocalidade;
    }

    @Generated
    public void setPeriodo(String periodo) {
        this.periodo = periodo;
    }

    @Generated
    public void setValor(BigDecimal valor) {
        this.valor = valor;
    }

    @Generated
    public void setDenominadorPopulacional(Long denominadorPopulacional) {
        this.denominadorPopulacional = denominadorPopulacional;
    }

    @Generated
    public void setSituacao(SituacaoValor situacao) {
        this.situacao = situacao;
    }

    @Generated
    public void setSincronizacao(SincronizacaoFonte sincronizacao) {
        this.sincronizacao = sincronizacao;
    }

    @Generated
    public void setAtualizadoEm(Instant atualizadoEm) {
        this.atualizadoEm = atualizadoEm;
    }

    @Generated
    public ValorIndicador() {
    }

    @Generated
    public ValorIndicador(Long id, Indicador indicador, Integer codigoLocalidade, String periodo, BigDecimal valor, Long denominadorPopulacional, SituacaoValor situacao, SincronizacaoFonte sincronizacao, Instant atualizadoEm) {
        this.id = id;
        this.indicador = indicador;
        this.codigoLocalidade = codigoLocalidade;
        this.periodo = periodo;
        this.valor = valor;
        this.denominadorPopulacional = denominadorPopulacional;
        this.situacao = situacao;
        this.sincronizacao = sincronizacao;
        this.atualizadoEm = atualizadoEm;
    }

    @Generated
    public static class ValorIndicadorBuilder {
        @Generated
        private Long id;
        @Generated
        private Indicador indicador;
        @Generated
        private Integer codigoLocalidade;
        @Generated
        private String periodo;
        @Generated
        private BigDecimal valor;
        @Generated
        private Long denominadorPopulacional;
        @Generated
        private SituacaoValor situacao;
        @Generated
        private SincronizacaoFonte sincronizacao;
        @Generated
        private Instant atualizadoEm;

        @Generated
        ValorIndicadorBuilder() {
        }

        @Generated
        public ValorIndicadorBuilder id(Long id) {
            this.id = id;
            return this;
        }

        @Generated
        public ValorIndicadorBuilder indicador(Indicador indicador) {
            this.indicador = indicador;
            return this;
        }

        @Generated
        public ValorIndicadorBuilder codigoLocalidade(Integer codigoLocalidade) {
            this.codigoLocalidade = codigoLocalidade;
            return this;
        }

        @Generated
        public ValorIndicadorBuilder periodo(String periodo) {
            this.periodo = periodo;
            return this;
        }

        @Generated
        public ValorIndicadorBuilder valor(BigDecimal valor) {
            this.valor = valor;
            return this;
        }

        @Generated
        public ValorIndicadorBuilder denominadorPopulacional(Long denominadorPopulacional) {
            this.denominadorPopulacional = denominadorPopulacional;
            return this;
        }

        @Generated
        public ValorIndicadorBuilder situacao(SituacaoValor situacao) {
            this.situacao = situacao;
            return this;
        }

        @Generated
        public ValorIndicadorBuilder sincronizacao(SincronizacaoFonte sincronizacao) {
            this.sincronizacao = sincronizacao;
            return this;
        }

        @Generated
        public ValorIndicadorBuilder atualizadoEm(Instant atualizadoEm) {
            this.atualizadoEm = atualizadoEm;
            return this;
        }

        @Generated
        public ValorIndicador build() {
            return new ValorIndicador(this.id, this.indicador, this.codigoLocalidade, this.periodo, this.valor, this.denominadorPopulacional, this.situacao, this.sincronizacao, this.atualizadoEm);
        }

        @Generated
        public String toString() {
            return "ValorIndicador.ValorIndicadorBuilder(id=" + this.id + ", indicador=" + String.valueOf(this.indicador) + ", codigoLocalidade=" + this.codigoLocalidade + ", periodo=" + this.periodo + ", valor=" + String.valueOf(this.valor) + ", denominadorPopulacional=" + this.denominadorPopulacional + ", situacao=" + String.valueOf((Object)this.situacao) + ", sincronizacao=" + String.valueOf(this.sincronizacao) + ", atualizadoEm=" + String.valueOf(this.atualizadoEm) + ")";
        }
    }
}

