package com.saude.vigisus.domain.alerta;

import com.saude.vigisus.domain.alerta.RegraAlerta;
import com.saude.vigisus.domain.alerta.SeveridadeAlerta;
import com.saude.vigisus.domain.alerta.SituacaoAlerta;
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
@Table(name="alertas_monitoramento", uniqueConstraints={@UniqueConstraint(name="uk_alerta_deduplicacao", columnNames={"chave_deduplicacao"})}, indexes={@Index(name="idx_alerta_situacao", columnList="situacao, severidade"), @Index(name="idx_alerta_criado", columnList="criado_em")})
public class AlertaMonitoramento {
    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="regra_id", nullable=false)
    private RegraAlerta regra;
    @Column(name="chave_deduplicacao", nullable=false, length=255)
    private String chaveDeduplicacao;
    @Enumerated(value=EnumType.STRING)
    @Column(name="severidade", nullable=false, length=10)
    private SeveridadeAlerta severidade;
    @Enumerated(value=EnumType.STRING)
    @Column(name="situacao", nullable=false, length=15)
    private SituacaoAlerta situacao;
    @Column(name="titulo", nullable=false, length=255)
    private String titulo;
    @Column(name="detalhe", length=2000)
    private String detalhe;
    @Column(name="codigo_indicador", length=60)
    private String codigoIndicador;
    @Column(name="codigo_fonte", nullable=false, length=60)
    private String codigoFonte;
    @Column(name="codigo_localidade")
    private Integer codigoLocalidade;
    @Column(name="nome_localidade", length=150)
    private String nomeLocalidade;
    @Column(name="sigla_uf", length=2)
    private String siglaUf;
    @Column(name="periodo", length=10)
    private String periodo;
    @Column(name="periodo_comparacao", length=10)
    private String periodoComparacao;
    @Column(name="valor_observado", precision=20, scale=4)
    private BigDecimal valorObservado;
    @Column(name="valor_comparacao", precision=20, scale=4)
    private BigDecimal valorComparacao;
    @Column(name="variacao_percentual", precision=12, scale=2)
    private BigDecimal variacaoPercentual;
    @Column(name="baseado_em_preliminar", nullable=false)
    private boolean baseadoEmPreliminar;
    @Column(name="observacao", length=1000)
    private String observacao;
    @Column(name="criado_em", nullable=false)
    private Instant criadoEm;
    @Column(name="atualizado_em", nullable=false)
    private Instant atualizadoEm;

    @Generated
    public static AlertaMonitoramentoBuilder builder() {
        return new AlertaMonitoramentoBuilder();
    }

    @Generated
    public Long getId() {
        return this.id;
    }

    @Generated
    public RegraAlerta getRegra() {
        return this.regra;
    }

    @Generated
    public String getChaveDeduplicacao() {
        return this.chaveDeduplicacao;
    }

    @Generated
    public SeveridadeAlerta getSeveridade() {
        return this.severidade;
    }

    @Generated
    public SituacaoAlerta getSituacao() {
        return this.situacao;
    }

    @Generated
    public String getTitulo() {
        return this.titulo;
    }

    @Generated
    public String getDetalhe() {
        return this.detalhe;
    }

    @Generated
    public String getCodigoIndicador() {
        return this.codigoIndicador;
    }

    @Generated
    public String getCodigoFonte() {
        return this.codigoFonte;
    }

    @Generated
    public Integer getCodigoLocalidade() {
        return this.codigoLocalidade;
    }

    @Generated
    public String getNomeLocalidade() {
        return this.nomeLocalidade;
    }

    @Generated
    public String getSiglaUf() {
        return this.siglaUf;
    }

    @Generated
    public String getPeriodo() {
        return this.periodo;
    }

    @Generated
    public String getPeriodoComparacao() {
        return this.periodoComparacao;
    }

    @Generated
    public BigDecimal getValorObservado() {
        return this.valorObservado;
    }

    @Generated
    public BigDecimal getValorComparacao() {
        return this.valorComparacao;
    }

    @Generated
    public BigDecimal getVariacaoPercentual() {
        return this.variacaoPercentual;
    }

    @Generated
    public boolean isBaseadoEmPreliminar() {
        return this.baseadoEmPreliminar;
    }

    @Generated
    public String getObservacao() {
        return this.observacao;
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
    public void setRegra(RegraAlerta regra) {
        this.regra = regra;
    }

    @Generated
    public void setChaveDeduplicacao(String chaveDeduplicacao) {
        this.chaveDeduplicacao = chaveDeduplicacao;
    }

    @Generated
    public void setSeveridade(SeveridadeAlerta severidade) {
        this.severidade = severidade;
    }

    @Generated
    public void setSituacao(SituacaoAlerta situacao) {
        this.situacao = situacao;
    }

    @Generated
    public void setTitulo(String titulo) {
        this.titulo = titulo;
    }

    @Generated
    public void setDetalhe(String detalhe) {
        this.detalhe = detalhe;
    }

    @Generated
    public void setCodigoIndicador(String codigoIndicador) {
        this.codigoIndicador = codigoIndicador;
    }

    @Generated
    public void setCodigoFonte(String codigoFonte) {
        this.codigoFonte = codigoFonte;
    }

    @Generated
    public void setCodigoLocalidade(Integer codigoLocalidade) {
        this.codigoLocalidade = codigoLocalidade;
    }

    @Generated
    public void setNomeLocalidade(String nomeLocalidade) {
        this.nomeLocalidade = nomeLocalidade;
    }

    @Generated
    public void setSiglaUf(String siglaUf) {
        this.siglaUf = siglaUf;
    }

    @Generated
    public void setPeriodo(String periodo) {
        this.periodo = periodo;
    }

    @Generated
    public void setPeriodoComparacao(String periodoComparacao) {
        this.periodoComparacao = periodoComparacao;
    }

    @Generated
    public void setValorObservado(BigDecimal valorObservado) {
        this.valorObservado = valorObservado;
    }

    @Generated
    public void setValorComparacao(BigDecimal valorComparacao) {
        this.valorComparacao = valorComparacao;
    }

    @Generated
    public void setVariacaoPercentual(BigDecimal variacaoPercentual) {
        this.variacaoPercentual = variacaoPercentual;
    }

    @Generated
    public void setBaseadoEmPreliminar(boolean baseadoEmPreliminar) {
        this.baseadoEmPreliminar = baseadoEmPreliminar;
    }

    @Generated
    public void setObservacao(String observacao) {
        this.observacao = observacao;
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
    public AlertaMonitoramento() {
    }

    @Generated
    public AlertaMonitoramento(Long id, RegraAlerta regra, String chaveDeduplicacao, SeveridadeAlerta severidade, SituacaoAlerta situacao, String titulo, String detalhe, String codigoIndicador, String codigoFonte, Integer codigoLocalidade, String nomeLocalidade, String siglaUf, String periodo, String periodoComparacao, BigDecimal valorObservado, BigDecimal valorComparacao, BigDecimal variacaoPercentual, boolean baseadoEmPreliminar, String observacao, Instant criadoEm, Instant atualizadoEm) {
        this.id = id;
        this.regra = regra;
        this.chaveDeduplicacao = chaveDeduplicacao;
        this.severidade = severidade;
        this.situacao = situacao;
        this.titulo = titulo;
        this.detalhe = detalhe;
        this.codigoIndicador = codigoIndicador;
        this.codigoFonte = codigoFonte;
        this.codigoLocalidade = codigoLocalidade;
        this.nomeLocalidade = nomeLocalidade;
        this.siglaUf = siglaUf;
        this.periodo = periodo;
        this.periodoComparacao = periodoComparacao;
        this.valorObservado = valorObservado;
        this.valorComparacao = valorComparacao;
        this.variacaoPercentual = variacaoPercentual;
        this.baseadoEmPreliminar = baseadoEmPreliminar;
        this.observacao = observacao;
        this.criadoEm = criadoEm;
        this.atualizadoEm = atualizadoEm;
    }

    @Generated
    public static class AlertaMonitoramentoBuilder {
        @Generated
        private Long id;
        @Generated
        private RegraAlerta regra;
        @Generated
        private String chaveDeduplicacao;
        @Generated
        private SeveridadeAlerta severidade;
        @Generated
        private SituacaoAlerta situacao;
        @Generated
        private String titulo;
        @Generated
        private String detalhe;
        @Generated
        private String codigoIndicador;
        @Generated
        private String codigoFonte;
        @Generated
        private Integer codigoLocalidade;
        @Generated
        private String nomeLocalidade;
        @Generated
        private String siglaUf;
        @Generated
        private String periodo;
        @Generated
        private String periodoComparacao;
        @Generated
        private BigDecimal valorObservado;
        @Generated
        private BigDecimal valorComparacao;
        @Generated
        private BigDecimal variacaoPercentual;
        @Generated
        private boolean baseadoEmPreliminar;
        @Generated
        private String observacao;
        @Generated
        private Instant criadoEm;
        @Generated
        private Instant atualizadoEm;

        @Generated
        AlertaMonitoramentoBuilder() {
        }

        @Generated
        public AlertaMonitoramentoBuilder id(Long id) {
            this.id = id;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder regra(RegraAlerta regra) {
            this.regra = regra;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder chaveDeduplicacao(String chaveDeduplicacao) {
            this.chaveDeduplicacao = chaveDeduplicacao;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder severidade(SeveridadeAlerta severidade) {
            this.severidade = severidade;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder situacao(SituacaoAlerta situacao) {
            this.situacao = situacao;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder titulo(String titulo) {
            this.titulo = titulo;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder detalhe(String detalhe) {
            this.detalhe = detalhe;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder codigoIndicador(String codigoIndicador) {
            this.codigoIndicador = codigoIndicador;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder codigoFonte(String codigoFonte) {
            this.codigoFonte = codigoFonte;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder codigoLocalidade(Integer codigoLocalidade) {
            this.codigoLocalidade = codigoLocalidade;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder nomeLocalidade(String nomeLocalidade) {
            this.nomeLocalidade = nomeLocalidade;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder siglaUf(String siglaUf) {
            this.siglaUf = siglaUf;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder periodo(String periodo) {
            this.periodo = periodo;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder periodoComparacao(String periodoComparacao) {
            this.periodoComparacao = periodoComparacao;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder valorObservado(BigDecimal valorObservado) {
            this.valorObservado = valorObservado;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder valorComparacao(BigDecimal valorComparacao) {
            this.valorComparacao = valorComparacao;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder variacaoPercentual(BigDecimal variacaoPercentual) {
            this.variacaoPercentual = variacaoPercentual;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder baseadoEmPreliminar(boolean baseadoEmPreliminar) {
            this.baseadoEmPreliminar = baseadoEmPreliminar;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder observacao(String observacao) {
            this.observacao = observacao;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder criadoEm(Instant criadoEm) {
            this.criadoEm = criadoEm;
            return this;
        }

        @Generated
        public AlertaMonitoramentoBuilder atualizadoEm(Instant atualizadoEm) {
            this.atualizadoEm = atualizadoEm;
            return this;
        }

        @Generated
        public AlertaMonitoramento build() {
            return new AlertaMonitoramento(this.id, this.regra, this.chaveDeduplicacao, this.severidade, this.situacao, this.titulo, this.detalhe, this.codigoIndicador, this.codigoFonte, this.codigoLocalidade, this.nomeLocalidade, this.siglaUf, this.periodo, this.periodoComparacao, this.valorObservado, this.valorComparacao, this.variacaoPercentual, this.baseadoEmPreliminar, this.observacao, this.criadoEm, this.atualizadoEm);
        }

        @Generated
        public String toString() {
            return "AlertaMonitoramento.AlertaMonitoramentoBuilder(id=" + this.id + ", regra=" + String.valueOf(this.regra) + ", chaveDeduplicacao=" + this.chaveDeduplicacao + ", severidade=" + String.valueOf((Object)this.severidade) + ", situacao=" + String.valueOf((Object)this.situacao) + ", titulo=" + this.titulo + ", detalhe=" + this.detalhe + ", codigoIndicador=" + this.codigoIndicador + ", codigoFonte=" + this.codigoFonte + ", codigoLocalidade=" + this.codigoLocalidade + ", nomeLocalidade=" + this.nomeLocalidade + ", siglaUf=" + this.siglaUf + ", periodo=" + this.periodo + ", periodoComparacao=" + this.periodoComparacao + ", valorObservado=" + String.valueOf(this.valorObservado) + ", valorComparacao=" + String.valueOf(this.valorComparacao) + ", variacaoPercentual=" + String.valueOf(this.variacaoPercentual) + ", baseadoEmPreliminar=" + this.baseadoEmPreliminar + ", observacao=" + this.observacao + ", criadoEm=" + String.valueOf(this.criadoEm) + ", atualizadoEm=" + String.valueOf(this.atualizadoEm) + ")";
        }
    }
}

