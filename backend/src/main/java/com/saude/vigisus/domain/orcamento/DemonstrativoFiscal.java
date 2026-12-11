package com.saude.vigisus.domain.orcamento;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.Generated;

@Entity
@Table(name="demonstrativos_fiscais", uniqueConstraints={@UniqueConstraint(name="uk_demonstrativo_fiscal", columnNames={"codigo_ibge", "exercicio", "periodo", "anexo", "sha256"})}, indexes={@Index(name="idx_demonstrativo_ente", columnList="codigo_ibge, exercicio")})
public class DemonstrativoFiscal {
    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @Column(name="codigo_ibge", nullable=false)
    private Integer codigoIbge;
    @Column(name="exercicio", nullable=false)
    private Integer exercicio;
    @Column(name="periodo", nullable=false)
    private Integer periodo;
    @Column(name="anexo", nullable=false, length=30)
    private String anexo;
    @Column(name="esfera", nullable=false, length=1)
    private String esfera;
    @Column(name="instituicao", length=200)
    private String instituicao;
    @Column(name="url_origem", nullable=false, length=600)
    private String urlOrigem;
    @Column(name="coletado_em", nullable=false)
    private Instant coletadoEm;
    @Column(name="verificado_em", nullable=false)
    private Instant verificadoEm;
    @Column(name="sha256", nullable=false, length=64)
    private String sha256;
    @Column(name="quantidade_linhas", nullable=false)
    private Integer quantidadeLinhas;
    @Column(name="conteudo", nullable=false, columnDefinition="text")
    private String conteudo;

    @Generated
    public static DemonstrativoFiscalBuilder builder() {
        return new DemonstrativoFiscalBuilder();
    }

    @Generated
    public Long getId() {
        return this.id;
    }

    @Generated
    public Integer getCodigoIbge() {
        return this.codigoIbge;
    }

    @Generated
    public Integer getExercicio() {
        return this.exercicio;
    }

    @Generated
    public Integer getPeriodo() {
        return this.periodo;
    }

    @Generated
    public String getAnexo() {
        return this.anexo;
    }

    @Generated
    public String getEsfera() {
        return this.esfera;
    }

    @Generated
    public String getInstituicao() {
        return this.instituicao;
    }

    @Generated
    public String getUrlOrigem() {
        return this.urlOrigem;
    }

    @Generated
    public Instant getColetadoEm() {
        return this.coletadoEm;
    }

    @Generated
    public Instant getVerificadoEm() {
        return this.verificadoEm;
    }

    @Generated
    public String getSha256() {
        return this.sha256;
    }

    @Generated
    public Integer getQuantidadeLinhas() {
        return this.quantidadeLinhas;
    }

    @Generated
    public String getConteudo() {
        return this.conteudo;
    }

    @Generated
    public void setId(Long id) {
        this.id = id;
    }

    @Generated
    public void setCodigoIbge(Integer codigoIbge) {
        this.codigoIbge = codigoIbge;
    }

    @Generated
    public void setExercicio(Integer exercicio) {
        this.exercicio = exercicio;
    }

    @Generated
    public void setPeriodo(Integer periodo) {
        this.periodo = periodo;
    }

    @Generated
    public void setAnexo(String anexo) {
        this.anexo = anexo;
    }

    @Generated
    public void setEsfera(String esfera) {
        this.esfera = esfera;
    }

    @Generated
    public void setInstituicao(String instituicao) {
        this.instituicao = instituicao;
    }

    @Generated
    public void setUrlOrigem(String urlOrigem) {
        this.urlOrigem = urlOrigem;
    }

    @Generated
    public void setColetadoEm(Instant coletadoEm) {
        this.coletadoEm = coletadoEm;
    }

    @Generated
    public void setVerificadoEm(Instant verificadoEm) {
        this.verificadoEm = verificadoEm;
    }

    @Generated
    public void setSha256(String sha256) {
        this.sha256 = sha256;
    }

    @Generated
    public void setQuantidadeLinhas(Integer quantidadeLinhas) {
        this.quantidadeLinhas = quantidadeLinhas;
    }

    @Generated
    public void setConteudo(String conteudo) {
        this.conteudo = conteudo;
    }

    @Generated
    public DemonstrativoFiscal() {
    }

    @Generated
    public DemonstrativoFiscal(Long id, Integer codigoIbge, Integer exercicio, Integer periodo, String anexo, String esfera, String instituicao, String urlOrigem, Instant coletadoEm, Instant verificadoEm, String sha256, Integer quantidadeLinhas, String conteudo) {
        this.id = id;
        this.codigoIbge = codigoIbge;
        this.exercicio = exercicio;
        this.periodo = periodo;
        this.anexo = anexo;
        this.esfera = esfera;
        this.instituicao = instituicao;
        this.urlOrigem = urlOrigem;
        this.coletadoEm = coletadoEm;
        this.verificadoEm = verificadoEm;
        this.sha256 = sha256;
        this.quantidadeLinhas = quantidadeLinhas;
        this.conteudo = conteudo;
    }

    @Generated
    public static class DemonstrativoFiscalBuilder {
        @Generated
        private Long id;
        @Generated
        private Integer codigoIbge;
        @Generated
        private Integer exercicio;
        @Generated
        private Integer periodo;
        @Generated
        private String anexo;
        @Generated
        private String esfera;
        @Generated
        private String instituicao;
        @Generated
        private String urlOrigem;
        @Generated
        private Instant coletadoEm;
        @Generated
        private Instant verificadoEm;
        @Generated
        private String sha256;
        @Generated
        private Integer quantidadeLinhas;
        @Generated
        private String conteudo;

        @Generated
        DemonstrativoFiscalBuilder() {
        }

        @Generated
        public DemonstrativoFiscalBuilder id(Long id) {
            this.id = id;
            return this;
        }

        @Generated
        public DemonstrativoFiscalBuilder codigoIbge(Integer codigoIbge) {
            this.codigoIbge = codigoIbge;
            return this;
        }

        @Generated
        public DemonstrativoFiscalBuilder exercicio(Integer exercicio) {
            this.exercicio = exercicio;
            return this;
        }

        @Generated
        public DemonstrativoFiscalBuilder periodo(Integer periodo) {
            this.periodo = periodo;
            return this;
        }

        @Generated
        public DemonstrativoFiscalBuilder anexo(String anexo) {
            this.anexo = anexo;
            return this;
        }

        @Generated
        public DemonstrativoFiscalBuilder esfera(String esfera) {
            this.esfera = esfera;
            return this;
        }

        @Generated
        public DemonstrativoFiscalBuilder instituicao(String instituicao) {
            this.instituicao = instituicao;
            return this;
        }

        @Generated
        public DemonstrativoFiscalBuilder urlOrigem(String urlOrigem) {
            this.urlOrigem = urlOrigem;
            return this;
        }

        @Generated
        public DemonstrativoFiscalBuilder coletadoEm(Instant coletadoEm) {
            this.coletadoEm = coletadoEm;
            return this;
        }

        @Generated
        public DemonstrativoFiscalBuilder verificadoEm(Instant verificadoEm) {
            this.verificadoEm = verificadoEm;
            return this;
        }

        @Generated
        public DemonstrativoFiscalBuilder sha256(String sha256) {
            this.sha256 = sha256;
            return this;
        }

        @Generated
        public DemonstrativoFiscalBuilder quantidadeLinhas(Integer quantidadeLinhas) {
            this.quantidadeLinhas = quantidadeLinhas;
            return this;
        }

        @Generated
        public DemonstrativoFiscalBuilder conteudo(String conteudo) {
            this.conteudo = conteudo;
            return this;
        }

        @Generated
        public DemonstrativoFiscal build() {
            return new DemonstrativoFiscal(this.id, this.codigoIbge, this.exercicio, this.periodo, this.anexo, this.esfera, this.instituicao, this.urlOrigem, this.coletadoEm, this.verificadoEm, this.sha256, this.quantidadeLinhas, this.conteudo);
        }

        @Generated
        public String toString() {
            return "DemonstrativoFiscal.DemonstrativoFiscalBuilder(id=" + this.id + ", codigoIbge=" + this.codigoIbge + ", exercicio=" + this.exercicio + ", periodo=" + this.periodo + ", anexo=" + this.anexo + ", esfera=" + this.esfera + ", instituicao=" + this.instituicao + ", urlOrigem=" + this.urlOrigem + ", coletadoEm=" + String.valueOf(this.coletadoEm) + ", verificadoEm=" + String.valueOf(this.verificadoEm) + ", sha256=" + this.sha256 + ", quantidadeLinhas=" + this.quantidadeLinhas + ", conteudo=" + this.conteudo + ")";
        }
    }
}

