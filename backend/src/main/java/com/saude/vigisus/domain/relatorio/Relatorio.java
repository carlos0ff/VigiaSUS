package com.saude.vigisus.domain.relatorio;

import com.saude.vigisus.domain.indicador.Indicador;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Generated;

@Entity
@Table(name="relatorios")
public class Relatorio {
    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @Column(name="codigo", unique=true, nullable=false, length=60)
    private String codigo;
    @Column(name="titulo", nullable=false, length=255)
    private String titulo;
    @Column(name="descricao", length=1000)
    private String descricao;
    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="indicador_id", nullable=false)
    private Indicador indicador;
    @Column(name="sigla_uf", length=2)
    private String siglaUf;
    @Column(name="codigo_municipio")
    private Integer codigoMunicipio;
    @Column(name="periodo_inicio", length=10)
    private String periodoInicio;
    @Column(name="periodo_fim", length=10)
    private String periodoFim;
    @Column(name="usar_per_capita", nullable=false)
    private boolean usarPerCapita;
    @Column(name="observacoes", length=2000)
    private String observacoes;
    @Column(name="criado_em", nullable=false)
    private Instant criadoEm;
    @Column(name="atualizado_em", nullable=false)
    private Instant atualizadoEm;

    @Generated
    public static RelatorioBuilder builder() {
        return new RelatorioBuilder();
    }

    @Generated
    public Long getId() {
        return this.id;
    }

    @Generated
    public String getCodigo() {
        return this.codigo;
    }

    @Generated
    public String getTitulo() {
        return this.titulo;
    }

    @Generated
    public String getDescricao() {
        return this.descricao;
    }

    @Generated
    public Indicador getIndicador() {
        return this.indicador;
    }

    @Generated
    public String getSiglaUf() {
        return this.siglaUf;
    }

    @Generated
    public Integer getCodigoMunicipio() {
        return this.codigoMunicipio;
    }

    @Generated
    public String getPeriodoInicio() {
        return this.periodoInicio;
    }

    @Generated
    public String getPeriodoFim() {
        return this.periodoFim;
    }

    @Generated
    public boolean isUsarPerCapita() {
        return this.usarPerCapita;
    }

    @Generated
    public String getObservacoes() {
        return this.observacoes;
    }

    @Generated
    public Instant getCriadoEm() {
        return this.criadoEm;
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
    public void setCodigo(String codigo) {
        this.codigo = codigo;
    }

    @Generated
    public void setTitulo(String titulo) {
        this.titulo = titulo;
    }

    @Generated
    public void setDescricao(String descricao) {
        this.descricao = descricao;
    }

    @Generated
    public void setIndicador(Indicador indicador) {
        this.indicador = indicador;
    }

    @Generated
    public void setSiglaUf(String siglaUf) {
        this.siglaUf = siglaUf;
    }

    @Generated
    public void setCodigoMunicipio(Integer codigoMunicipio) {
        this.codigoMunicipio = codigoMunicipio;
    }

    @Generated
    public void setPeriodoInicio(String periodoInicio) {
        this.periodoInicio = periodoInicio;
    }

    @Generated
    public void setPeriodoFim(String periodoFim) {
        this.periodoFim = periodoFim;
    }

    @Generated
    public void setUsarPerCapita(boolean usarPerCapita) {
        this.usarPerCapita = usarPerCapita;
    }

    @Generated
    public void setObservacoes(String observacoes) {
        this.observacoes = observacoes;
    }

    @Generated
    public void setCriadoEm(Instant criadoEm) {
        this.criadoEm = criadoEm;
    }

    @Generated
    public void setAtualizadoEm(Instant atualizadoEm) {
        this.atualizadoEm = atualizadoEm;
    }

    @Generated
    public Relatorio() {
    }

    @Generated
    public Relatorio(Long id, String codigo, String titulo, String descricao, Indicador indicador, String siglaUf, Integer codigoMunicipio, String periodoInicio, String periodoFim, boolean usarPerCapita, String observacoes, Instant criadoEm, Instant atualizadoEm) {
        this.id = id;
        this.codigo = codigo;
        this.titulo = titulo;
        this.descricao = descricao;
        this.indicador = indicador;
        this.siglaUf = siglaUf;
        this.codigoMunicipio = codigoMunicipio;
        this.periodoInicio = periodoInicio;
        this.periodoFim = periodoFim;
        this.usarPerCapita = usarPerCapita;
        this.observacoes = observacoes;
        this.criadoEm = criadoEm;
        this.atualizadoEm = atualizadoEm;
    }

    @Generated
    public static class RelatorioBuilder {
        @Generated
        private Long id;
        @Generated
        private String codigo;
        @Generated
        private String titulo;
        @Generated
        private String descricao;
        @Generated
        private Indicador indicador;
        @Generated
        private String siglaUf;
        @Generated
        private Integer codigoMunicipio;
        @Generated
        private String periodoInicio;
        @Generated
        private String periodoFim;
        @Generated
        private boolean usarPerCapita;
        @Generated
        private String observacoes;
        @Generated
        private Instant criadoEm;
        @Generated
        private Instant atualizadoEm;

        @Generated
        RelatorioBuilder() {
        }

        @Generated
        public RelatorioBuilder id(Long id) {
            this.id = id;
            return this;
        }

        @Generated
        public RelatorioBuilder codigo(String codigo) {
            this.codigo = codigo;
            return this;
        }

        @Generated
        public RelatorioBuilder titulo(String titulo) {
            this.titulo = titulo;
            return this;
        }

        @Generated
        public RelatorioBuilder descricao(String descricao) {
            this.descricao = descricao;
            return this;
        }

        @Generated
        public RelatorioBuilder indicador(Indicador indicador) {
            this.indicador = indicador;
            return this;
        }

        @Generated
        public RelatorioBuilder siglaUf(String siglaUf) {
            this.siglaUf = siglaUf;
            return this;
        }

        @Generated
        public RelatorioBuilder codigoMunicipio(Integer codigoMunicipio) {
            this.codigoMunicipio = codigoMunicipio;
            return this;
        }

        @Generated
        public RelatorioBuilder periodoInicio(String periodoInicio) {
            this.periodoInicio = periodoInicio;
            return this;
        }

        @Generated
        public RelatorioBuilder periodoFim(String periodoFim) {
            this.periodoFim = periodoFim;
            return this;
        }

        @Generated
        public RelatorioBuilder usarPerCapita(boolean usarPerCapita) {
            this.usarPerCapita = usarPerCapita;
            return this;
        }

        @Generated
        public RelatorioBuilder observacoes(String observacoes) {
            this.observacoes = observacoes;
            return this;
        }

        @Generated
        public RelatorioBuilder criadoEm(Instant criadoEm) {
            this.criadoEm = criadoEm;
            return this;
        }

        @Generated
        public RelatorioBuilder atualizadoEm(Instant atualizadoEm) {
            this.atualizadoEm = atualizadoEm;
            return this;
        }

        @Generated
        public Relatorio build() {
            return new Relatorio(this.id, this.codigo, this.titulo, this.descricao, this.indicador, this.siglaUf, this.codigoMunicipio, this.periodoInicio, this.periodoFim, this.usarPerCapita, this.observacoes, this.criadoEm, this.atualizadoEm);
        }

        @Generated
        public String toString() {
            return "Relatorio.RelatorioBuilder(id=" + this.id + ", codigo=" + this.codigo + ", titulo=" + this.titulo + ", descricao=" + this.descricao + ", indicador=" + String.valueOf(this.indicador) + ", siglaUf=" + this.siglaUf + ", codigoMunicipio=" + this.codigoMunicipio + ", periodoInicio=" + this.periodoInicio + ", periodoFim=" + this.periodoFim + ", usarPerCapita=" + this.usarPerCapita + ", observacoes=" + this.observacoes + ", criadoEm=" + String.valueOf(this.criadoEm) + ", atualizadoEm=" + String.valueOf(this.atualizadoEm) + ")";
        }
    }
}

