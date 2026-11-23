package com.saude.vigisus.domain.fonte;

import com.saude.vigisus.domain.fonte.CategoriaFonte;
import com.saude.vigisus.domain.fonte.MetodoIntegracao;
import com.saude.vigisus.domain.fonte.StatusFonte;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import lombok.Generated;

@Entity
@Table(name="fontes_dados")
public class FonteDados {
    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @Column(name="codigo", unique=true, nullable=false, length=60)
    private String codigo;
    @Column(name="nome", nullable=false, length=255)
    private String nome;
    @Column(name="orgao", nullable=false, length=120)
    private String orgao;
    @Enumerated(value=EnumType.STRING)
    @Column(name="categoria", nullable=false, length=40)
    private CategoriaFonte categoria;
    @Column(name="descricao", length=1000)
    private String descricao;
    @Enumerated(value=EnumType.STRING)
    @Column(name="metodo_integracao", nullable=false, length=30)
    private MetodoIntegracao metodoIntegracao;
    @Enumerated(value=EnumType.STRING)
    @Column(name="status", nullable=false, length=20)
    private StatusFonte status;
    @Column(name="url_origem", length=500)
    private String urlOrigem;
    @Column(name="frequencia_atualizacao", length=60)
    private String frequenciaAtualizacao;
    @Column(name="requer_credencial", nullable=false)
    private boolean requerCredencial;
    @Column(name="ultima_sincronizacao")
    private Instant ultimaSincronizacao;
    @Column(name="registros_processados")
    private Long registrosProcessados;
    @Column(name="ultima_mensagem_erro", length=1000)
    private String ultimaMensagemErro;
    @Column(name="criado_em", nullable=false)
    private Instant criadoEm;
    @Column(name="atualizado_em", nullable=false)
    private Instant atualizadoEm;

    @Transient
    public boolean isIntegravel() {
        return this.status == StatusFonte.ATIVA || this.status == StatusFonte.COM_FALHA;
    }

    @Generated
    public static FonteDadosBuilder builder() {
        return new FonteDadosBuilder();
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
    public String getOrgao() {
        return this.orgao;
    }

    @Generated
    public CategoriaFonte getCategoria() {
        return this.categoria;
    }

    @Generated
    public String getDescricao() {
        return this.descricao;
    }

    @Generated
    public MetodoIntegracao getMetodoIntegracao() {
        return this.metodoIntegracao;
    }

    @Generated
    public StatusFonte getStatus() {
        return this.status;
    }

    @Generated
    public String getUrlOrigem() {
        return this.urlOrigem;
    }

    @Generated
    public String getFrequenciaAtualizacao() {
        return this.frequenciaAtualizacao;
    }

    @Generated
    public boolean isRequerCredencial() {
        return this.requerCredencial;
    }

    @Generated
    public Instant getUltimaSincronizacao() {
        return this.ultimaSincronizacao;
    }

    @Generated
    public Long getRegistrosProcessados() {
        return this.registrosProcessados;
    }

    @Generated
    public String getUltimaMensagemErro() {
        return this.ultimaMensagemErro;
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
    public void setOrgao(String orgao) {
        this.orgao = orgao;
    }

    @Generated
    public void setCategoria(CategoriaFonte categoria) {
        this.categoria = categoria;
    }

    @Generated
    public void setDescricao(String descricao) {
        this.descricao = descricao;
    }

    @Generated
    public void setMetodoIntegracao(MetodoIntegracao metodoIntegracao) {
        this.metodoIntegracao = metodoIntegracao;
    }

    @Generated
    public void setStatus(StatusFonte status) {
        this.status = status;
    }

    @Generated
    public void setUrlOrigem(String urlOrigem) {
        this.urlOrigem = urlOrigem;
    }

    @Generated
    public void setFrequenciaAtualizacao(String frequenciaAtualizacao) {
        this.frequenciaAtualizacao = frequenciaAtualizacao;
    }

    @Generated
    public void setRequerCredencial(boolean requerCredencial) {
        this.requerCredencial = requerCredencial;
    }

    @Generated
    public void setUltimaSincronizacao(Instant ultimaSincronizacao) {
        this.ultimaSincronizacao = ultimaSincronizacao;
    }

    @Generated
    public void setRegistrosProcessados(Long registrosProcessados) {
        this.registrosProcessados = registrosProcessados;
    }

    @Generated
    public void setUltimaMensagemErro(String ultimaMensagemErro) {
        this.ultimaMensagemErro = ultimaMensagemErro;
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
    public FonteDados() {
    }

    @Generated
    public FonteDados(Long id, String codigo, String nome, String orgao, CategoriaFonte categoria, String descricao, MetodoIntegracao metodoIntegracao, StatusFonte status, String urlOrigem, String frequenciaAtualizacao, boolean requerCredencial, Instant ultimaSincronizacao, Long registrosProcessados, String ultimaMensagemErro, Instant criadoEm, Instant atualizadoEm) {
        this.id = id;
        this.codigo = codigo;
        this.nome = nome;
        this.orgao = orgao;
        this.categoria = categoria;
        this.descricao = descricao;
        this.metodoIntegracao = metodoIntegracao;
        this.status = status;
        this.urlOrigem = urlOrigem;
        this.frequenciaAtualizacao = frequenciaAtualizacao;
        this.requerCredencial = requerCredencial;
        this.ultimaSincronizacao = ultimaSincronizacao;
        this.registrosProcessados = registrosProcessados;
        this.ultimaMensagemErro = ultimaMensagemErro;
        this.criadoEm = criadoEm;
        this.atualizadoEm = atualizadoEm;
    }

    @Generated
    public static class FonteDadosBuilder {
        @Generated
        private Long id;
        @Generated
        private String codigo;
        @Generated
        private String nome;
        @Generated
        private String orgao;
        @Generated
        private CategoriaFonte categoria;
        @Generated
        private String descricao;
        @Generated
        private MetodoIntegracao metodoIntegracao;
        @Generated
        private StatusFonte status;
        @Generated
        private String urlOrigem;
        @Generated
        private String frequenciaAtualizacao;
        @Generated
        private boolean requerCredencial;
        @Generated
        private Instant ultimaSincronizacao;
        @Generated
        private Long registrosProcessados;
        @Generated
        private String ultimaMensagemErro;
        @Generated
        private Instant criadoEm;
        @Generated
        private Instant atualizadoEm;

        @Generated
        FonteDadosBuilder() {
        }

        @Generated
        public FonteDadosBuilder id(Long id) {
            this.id = id;
            return this;
        }

        @Generated
        public FonteDadosBuilder codigo(String codigo) {
            this.codigo = codigo;
            return this;
        }

        @Generated
        public FonteDadosBuilder nome(String nome) {
            this.nome = nome;
            return this;
        }

        @Generated
        public FonteDadosBuilder orgao(String orgao) {
            this.orgao = orgao;
            return this;
        }

        @Generated
        public FonteDadosBuilder categoria(CategoriaFonte categoria) {
            this.categoria = categoria;
            return this;
        }

        @Generated
        public FonteDadosBuilder descricao(String descricao) {
            this.descricao = descricao;
            return this;
        }

        @Generated
        public FonteDadosBuilder metodoIntegracao(MetodoIntegracao metodoIntegracao) {
            this.metodoIntegracao = metodoIntegracao;
            return this;
        }

        @Generated
        public FonteDadosBuilder status(StatusFonte status) {
            this.status = status;
            return this;
        }

        @Generated
        public FonteDadosBuilder urlOrigem(String urlOrigem) {
            this.urlOrigem = urlOrigem;
            return this;
        }

        @Generated
        public FonteDadosBuilder frequenciaAtualizacao(String frequenciaAtualizacao) {
            this.frequenciaAtualizacao = frequenciaAtualizacao;
            return this;
        }

        @Generated
        public FonteDadosBuilder requerCredencial(boolean requerCredencial) {
            this.requerCredencial = requerCredencial;
            return this;
        }

        @Generated
        public FonteDadosBuilder ultimaSincronizacao(Instant ultimaSincronizacao) {
            this.ultimaSincronizacao = ultimaSincronizacao;
            return this;
        }

        @Generated
        public FonteDadosBuilder registrosProcessados(Long registrosProcessados) {
            this.registrosProcessados = registrosProcessados;
            return this;
        }

        @Generated
        public FonteDadosBuilder ultimaMensagemErro(String ultimaMensagemErro) {
            this.ultimaMensagemErro = ultimaMensagemErro;
            return this;
        }

        @Generated
        public FonteDadosBuilder criadoEm(Instant criadoEm) {
            this.criadoEm = criadoEm;
            return this;
        }

        @Generated
        public FonteDadosBuilder atualizadoEm(Instant atualizadoEm) {
            this.atualizadoEm = atualizadoEm;
            return this;
        }

        @Generated
        public FonteDados build() {
            return new FonteDados(this.id, this.codigo, this.nome, this.orgao, this.categoria, this.descricao, this.metodoIntegracao, this.status, this.urlOrigem, this.frequenciaAtualizacao, this.requerCredencial, this.ultimaSincronizacao, this.registrosProcessados, this.ultimaMensagemErro, this.criadoEm, this.atualizadoEm);
        }

        @Generated
        public String toString() {
            return "FonteDados.FonteDadosBuilder(id=" + this.id + ", codigo=" + this.codigo + ", nome=" + this.nome + ", orgao=" + this.orgao + ", categoria=" + String.valueOf((Object)this.categoria) + ", descricao=" + this.descricao + ", metodoIntegracao=" + String.valueOf((Object)this.metodoIntegracao) + ", status=" + String.valueOf((Object)this.status) + ", urlOrigem=" + this.urlOrigem + ", frequenciaAtualizacao=" + this.frequenciaAtualizacao + ", requerCredencial=" + this.requerCredencial + ", ultimaSincronizacao=" + String.valueOf(this.ultimaSincronizacao) + ", registrosProcessados=" + this.registrosProcessados + ", ultimaMensagemErro=" + this.ultimaMensagemErro + ", criadoEm=" + String.valueOf(this.criadoEm) + ", atualizadoEm=" + String.valueOf(this.atualizadoEm) + ")";
        }
    }
}

