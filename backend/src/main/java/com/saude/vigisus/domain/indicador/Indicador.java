package com.saude.vigisus.domain.indicador;

import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.indicador.NivelTerritorial;
import com.saude.vigisus.domain.indicador.TaxaPerCapita;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import lombok.Generated;

@Entity
@Table(name="indicadores")
public class Indicador {
    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @Column(name="codigo", unique=true, nullable=false, length=60)
    private String codigo;
    @Column(name="nome", nullable=false, length=255)
    private String nome;
    @Column(name="descricao", length=1000)
    private String descricao;
    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="fonte_id", nullable=false)
    private FonteDados fonte;
    @Column(name="unidade", nullable=false, length=60)
    private String unidade;
    @Enumerated(value=EnumType.STRING)
    @Column(name="nivel_territorial", nullable=false, length=15)
    private NivelTerritorial nivelTerritorial;
    @Column(name="periodicidade", nullable=false, length=30)
    private String periodicidade;
    @Column(name="metodologia", length=2000)
    private String metodologia;
    @Column(name="admite_per_capita", nullable=false)
    private boolean admitePerCapita;
    @Column(name="fator_per_capita")
    private Integer fatorPerCapita;
    @Column(name="criado_em", nullable=false)
    private Instant criadoEm;
    @Column(name="atualizado_em", nullable=false)
    private Instant atualizadoEm;

    @Transient
    public int getFatorEfetivo() {
        return this.fatorPerCapita == null || this.fatorPerCapita < 1 ? 1 : this.fatorPerCapita;
    }

    @Transient
    public String getUnidadePerCapita() {
        return TaxaPerCapita.rotulo(this.unidade, this.getFatorEfetivo());
    }

    @Generated
    public static IndicadorBuilder builder() {
        return new IndicadorBuilder();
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
    public String getNome() {
        return this.nome;
    }

    @Generated
    public String getDescricao() {
        return this.descricao;
    }

    @Generated
    public FonteDados getFonte() {
        return this.fonte;
    }

    @Generated
    public String getUnidade() {
        return this.unidade;
    }

    @Generated
    public NivelTerritorial getNivelTerritorial() {
        return this.nivelTerritorial;
    }

    @Generated
    public String getPeriodicidade() {
        return this.periodicidade;
    }

    @Generated
    public String getMetodologia() {
        return this.metodologia;
    }

    @Generated
    public boolean isAdmitePerCapita() {
        return this.admitePerCapita;
    }

    @Generated
    public Integer getFatorPerCapita() {
        return this.fatorPerCapita;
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
    public void setNome(String nome) {
        this.nome = nome;
    }

    @Generated
    public void setDescricao(String descricao) {
        this.descricao = descricao;
    }

    @Generated
    public void setFonte(FonteDados fonte) {
        this.fonte = fonte;
    }

    @Generated
    public void setUnidade(String unidade) {
        this.unidade = unidade;
    }

    @Generated
    public void setNivelTerritorial(NivelTerritorial nivelTerritorial) {
        this.nivelTerritorial = nivelTerritorial;
    }

    @Generated
    public void setPeriodicidade(String periodicidade) {
        this.periodicidade = periodicidade;
    }

    @Generated
    public void setMetodologia(String metodologia) {
        this.metodologia = metodologia;
    }

    @Generated
    public void setAdmitePerCapita(boolean admitePerCapita) {
        this.admitePerCapita = admitePerCapita;
    }

    @Generated
    public void setFatorPerCapita(Integer fatorPerCapita) {
        this.fatorPerCapita = fatorPerCapita;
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
    public Indicador() {
    }

    @Generated
    public Indicador(Long id, String codigo, String nome, String descricao, FonteDados fonte, String unidade, NivelTerritorial nivelTerritorial, String periodicidade, String metodologia, boolean admitePerCapita, Integer fatorPerCapita, Instant criadoEm, Instant atualizadoEm) {
        this.id = id;
        this.codigo = codigo;
        this.nome = nome;
        this.descricao = descricao;
        this.fonte = fonte;
        this.unidade = unidade;
        this.nivelTerritorial = nivelTerritorial;
        this.periodicidade = periodicidade;
        this.metodologia = metodologia;
        this.admitePerCapita = admitePerCapita;
        this.fatorPerCapita = fatorPerCapita;
        this.criadoEm = criadoEm;
        this.atualizadoEm = atualizadoEm;
    }

    @Generated
    public static class IndicadorBuilder {
        @Generated
        private Long id;
        @Generated
        private String codigo;
        @Generated
        private String nome;
        @Generated
        private String descricao;
        @Generated
        private FonteDados fonte;
        @Generated
        private String unidade;
        @Generated
        private NivelTerritorial nivelTerritorial;
        @Generated
        private String periodicidade;
        @Generated
        private String metodologia;
        @Generated
        private boolean admitePerCapita;
        @Generated
        private Integer fatorPerCapita;
        @Generated
        private Instant criadoEm;
        @Generated
        private Instant atualizadoEm;

        @Generated
        IndicadorBuilder() {
        }

        @Generated
        public IndicadorBuilder id(Long id) {
            this.id = id;
            return this;
        }

        @Generated
        public IndicadorBuilder codigo(String codigo) {
            this.codigo = codigo;
            return this;
        }

        @Generated
        public IndicadorBuilder nome(String nome) {
            this.nome = nome;
            return this;
        }

        @Generated
        public IndicadorBuilder descricao(String descricao) {
            this.descricao = descricao;
            return this;
        }

        @Generated
        public IndicadorBuilder fonte(FonteDados fonte) {
            this.fonte = fonte;
            return this;
        }

        @Generated
        public IndicadorBuilder unidade(String unidade) {
            this.unidade = unidade;
            return this;
        }

        @Generated
        public IndicadorBuilder nivelTerritorial(NivelTerritorial nivelTerritorial) {
            this.nivelTerritorial = nivelTerritorial;
            return this;
        }

        @Generated
        public IndicadorBuilder periodicidade(String periodicidade) {
            this.periodicidade = periodicidade;
            return this;
        }

        @Generated
        public IndicadorBuilder metodologia(String metodologia) {
            this.metodologia = metodologia;
            return this;
        }

        @Generated
        public IndicadorBuilder admitePerCapita(boolean admitePerCapita) {
            this.admitePerCapita = admitePerCapita;
            return this;
        }

        @Generated
        public IndicadorBuilder fatorPerCapita(Integer fatorPerCapita) {
            this.fatorPerCapita = fatorPerCapita;
            return this;
        }

        @Generated
        public IndicadorBuilder criadoEm(Instant criadoEm) {
            this.criadoEm = criadoEm;
            return this;
        }

        @Generated
        public IndicadorBuilder atualizadoEm(Instant atualizadoEm) {
            this.atualizadoEm = atualizadoEm;
            return this;
        }

        @Generated
        public Indicador build() {
            return new Indicador(this.id, this.codigo, this.nome, this.descricao, this.fonte, this.unidade, this.nivelTerritorial, this.periodicidade, this.metodologia, this.admitePerCapita, this.fatorPerCapita, this.criadoEm, this.atualizadoEm);
        }

        @Generated
        public String toString() {
            return "Indicador.IndicadorBuilder(id=" + this.id + ", codigo=" + this.codigo + ", nome=" + this.nome + ", descricao=" + this.descricao + ", fonte=" + String.valueOf(this.fonte) + ", unidade=" + this.unidade + ", nivelTerritorial=" + String.valueOf((Object)this.nivelTerritorial) + ", periodicidade=" + this.periodicidade + ", metodologia=" + this.metodologia + ", admitePerCapita=" + this.admitePerCapita + ", fatorPerCapita=" + this.fatorPerCapita + ", criadoEm=" + String.valueOf(this.criadoEm) + ", atualizadoEm=" + String.valueOf(this.atualizadoEm) + ")";
        }
    }
}

