package com.saude.vigisus.domain.fonte;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Generated;

@Entity
@Table(name="localidades", indexes={@Index(name="idx_localidade_uf", columnList="sigla_uf")})
public class Localidade {
    @Id
    @Column(name="codigo_ibge", nullable=false)
    private Integer codigoIbge;
    @Column(name="nome", nullable=false, length=150)
    private String nome;
    @Column(name="tipo", nullable=false, length=15)
    private String tipo;
    @Column(name="sigla_uf", length=2)
    private String siglaUf;
    @Column(name="codigo_uf")
    private Integer codigoUf;
    @Column(name="regiao", length=20)
    private String regiao;
    @Column(name="populacao")
    private Long populacao;
    @Column(name="ano_populacao")
    private Integer anoPopulacao;

    @Generated
    public static LocalidadeBuilder builder() {
        return new LocalidadeBuilder();
    }

    @Generated
    public Integer getCodigoIbge() {
        return this.codigoIbge;
    }

    @Generated
    public String getNome() {
        return this.nome;
    }

    @Generated
    public String getTipo() {
        return this.tipo;
    }

    @Generated
    public String getSiglaUf() {
        return this.siglaUf;
    }

    @Generated
    public Integer getCodigoUf() {
        return this.codigoUf;
    }

    @Generated
    public String getRegiao() {
        return this.regiao;
    }

    @Generated
    public Long getPopulacao() {
        return this.populacao;
    }

    @Generated
    public Integer getAnoPopulacao() {
        return this.anoPopulacao;
    }

    @Generated
    public void setCodigoIbge(Integer codigoIbge) {
        this.codigoIbge = codigoIbge;
    }

    @Generated
    public void setNome(String nome) {
        this.nome = nome;
    }

    @Generated
    public void setTipo(String tipo) {
        this.tipo = tipo;
    }

    @Generated
    public void setSiglaUf(String siglaUf) {
        this.siglaUf = siglaUf;
    }

    @Generated
    public void setCodigoUf(Integer codigoUf) {
        this.codigoUf = codigoUf;
    }

    @Generated
    public void setRegiao(String regiao) {
        this.regiao = regiao;
    }

    @Generated
    public void setPopulacao(Long populacao) {
        this.populacao = populacao;
    }

    @Generated
    public void setAnoPopulacao(Integer anoPopulacao) {
        this.anoPopulacao = anoPopulacao;
    }

    @Generated
    public Localidade() {
    }

    @Generated
    public Localidade(Integer codigoIbge, String nome, String tipo, String siglaUf, Integer codigoUf, String regiao, Long populacao, Integer anoPopulacao) {
        this.codigoIbge = codigoIbge;
        this.nome = nome;
        this.tipo = tipo;
        this.siglaUf = siglaUf;
        this.codigoUf = codigoUf;
        this.regiao = regiao;
        this.populacao = populacao;
        this.anoPopulacao = anoPopulacao;
    }

    @Generated
    public static class LocalidadeBuilder {
        @Generated
        private Integer codigoIbge;
        @Generated
        private String nome;
        @Generated
        private String tipo;
        @Generated
        private String siglaUf;
        @Generated
        private Integer codigoUf;
        @Generated
        private String regiao;
        @Generated
        private Long populacao;
        @Generated
        private Integer anoPopulacao;

        @Generated
        LocalidadeBuilder() {
        }

        @Generated
        public LocalidadeBuilder codigoIbge(Integer codigoIbge) {
            this.codigoIbge = codigoIbge;
            return this;
        }

        @Generated
        public LocalidadeBuilder nome(String nome) {
            this.nome = nome;
            return this;
        }

        @Generated
        public LocalidadeBuilder tipo(String tipo) {
            this.tipo = tipo;
            return this;
        }

        @Generated
        public LocalidadeBuilder siglaUf(String siglaUf) {
            this.siglaUf = siglaUf;
            return this;
        }

        @Generated
        public LocalidadeBuilder codigoUf(Integer codigoUf) {
            this.codigoUf = codigoUf;
            return this;
        }

        @Generated
        public LocalidadeBuilder regiao(String regiao) {
            this.regiao = regiao;
            return this;
        }

        @Generated
        public LocalidadeBuilder populacao(Long populacao) {
            this.populacao = populacao;
            return this;
        }

        @Generated
        public LocalidadeBuilder anoPopulacao(Integer anoPopulacao) {
            this.anoPopulacao = anoPopulacao;
            return this;
        }

        @Generated
        public Localidade build() {
            return new Localidade(this.codigoIbge, this.nome, this.tipo, this.siglaUf, this.codigoUf, this.regiao, this.populacao, this.anoPopulacao);
        }

        @Generated
        public String toString() {
            return "Localidade.LocalidadeBuilder(codigoIbge=" + this.codigoIbge + ", nome=" + this.nome + ", tipo=" + this.tipo + ", siglaUf=" + this.siglaUf + ", codigoUf=" + this.codigoUf + ", regiao=" + this.regiao + ", populacao=" + this.populacao + ", anoPopulacao=" + this.anoPopulacao + ")";
        }
    }
}

