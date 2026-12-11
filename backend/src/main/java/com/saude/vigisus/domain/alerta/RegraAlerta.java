package com.saude.vigisus.domain.alerta;

import com.saude.vigisus.domain.alerta.ComparadorRegra;
import com.saude.vigisus.domain.alerta.SeveridadeAlerta;
import com.saude.vigisus.domain.alerta.TipoRegra;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.indicador.Indicador;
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
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Generated;

@Entity
@Table(name="regras_alerta")
public class RegraAlerta {
    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @Column(name="codigo", unique=true, nullable=false, length=60)
    private String codigo;
    @Column(name="nome", nullable=false, length=255)
    private String nome;
    @Column(name="descricao", length=1000)
    private String descricao;
    @Enumerated(value=EnumType.STRING)
    @Column(name="tipo", nullable=false, length=30)
    private TipoRegra tipo;
    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="indicador_id")
    private Indicador indicador;
    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="indicador_comparacao_id")
    private Indicador indicadorComparacao;
    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="fonte_id")
    private FonteDados fonte;
    @Enumerated(value=EnumType.STRING)
    @Column(name="comparador", nullable=false, length=35)
    private ComparadorRegra comparador;
    @Column(name="limiar", nullable=false, precision=20, scale=4)
    private BigDecimal limiar;
    @Enumerated(value=EnumType.STRING)
    @Column(name="severidade", nullable=false, length=10)
    private SeveridadeAlerta severidade;
    @Column(name="sigla_uf", length=2)
    private String siglaUf;
    @Column(name="usar_per_capita", nullable=false)
    private boolean usarPerCapita;
    @Column(name="populacao_minima")
    private Long populacaoMinima;
    @Column(name="incluir_preliminares", nullable=false)
    private boolean incluirPreliminares;
    @Column(name="ativa", nullable=false)
    private boolean ativa;
    @Column(name="criado_em", nullable=false)
    private Instant criadoEm;
    @Column(name="atualizado_em", nullable=false)
    private Instant atualizadoEm;

    @Generated
    public static RegraAlertaBuilder builder() {
        return new RegraAlertaBuilder();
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
    public TipoRegra getTipo() {
        return this.tipo;
    }

    @Generated
    public Indicador getIndicador() {
        return this.indicador;
    }

    @Generated
    public Indicador getIndicadorComparacao() {
        return this.indicadorComparacao;
    }

    @Generated
    public FonteDados getFonte() {
        return this.fonte;
    }

    @Generated
    public ComparadorRegra getComparador() {
        return this.comparador;
    }

    @Generated
    public BigDecimal getLimiar() {
        return this.limiar;
    }

    @Generated
    public SeveridadeAlerta getSeveridade() {
        return this.severidade;
    }

    @Generated
    public String getSiglaUf() {
        return this.siglaUf;
    }

    @Generated
    public boolean isUsarPerCapita() {
        return this.usarPerCapita;
    }

    @Generated
    public Long getPopulacaoMinima() {
        return this.populacaoMinima;
    }

    @Generated
    public boolean isIncluirPreliminares() {
        return this.incluirPreliminares;
    }

    @Generated
    public boolean isAtiva() {
        return this.ativa;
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
    public void setTipo(TipoRegra tipo) {
        this.tipo = tipo;
    }

    @Generated
    public void setIndicador(Indicador indicador) {
        this.indicador = indicador;
    }

    @Generated
    public void setIndicadorComparacao(Indicador indicadorComparacao) {
        this.indicadorComparacao = indicadorComparacao;
    }

    @Generated
    public void setFonte(FonteDados fonte) {
        this.fonte = fonte;
    }

    @Generated
    public void setComparador(ComparadorRegra comparador) {
        this.comparador = comparador;
    }

    @Generated
    public void setLimiar(BigDecimal limiar) {
        this.limiar = limiar;
    }

    @Generated
    public void setSeveridade(SeveridadeAlerta severidade) {
        this.severidade = severidade;
    }

    @Generated
    public void setSiglaUf(String siglaUf) {
        this.siglaUf = siglaUf;
    }

    @Generated
    public void setUsarPerCapita(boolean usarPerCapita) {
        this.usarPerCapita = usarPerCapita;
    }

    @Generated
    public void setPopulacaoMinima(Long populacaoMinima) {
        this.populacaoMinima = populacaoMinima;
    }

    @Generated
    public void setIncluirPreliminares(boolean incluirPreliminares) {
        this.incluirPreliminares = incluirPreliminares;
    }

    @Generated
    public void setAtiva(boolean ativa) {
        this.ativa = ativa;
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
    public RegraAlerta() {
    }

    @Generated
    public RegraAlerta(Long id, String codigo, String nome, String descricao, TipoRegra tipo, Indicador indicador, Indicador indicadorComparacao, FonteDados fonte, ComparadorRegra comparador, BigDecimal limiar, SeveridadeAlerta severidade, String siglaUf, boolean usarPerCapita, Long populacaoMinima, boolean incluirPreliminares, boolean ativa, Instant criadoEm, Instant atualizadoEm) {
        this.id = id;
        this.codigo = codigo;
        this.nome = nome;
        this.descricao = descricao;
        this.tipo = tipo;
        this.indicador = indicador;
        this.indicadorComparacao = indicadorComparacao;
        this.fonte = fonte;
        this.comparador = comparador;
        this.limiar = limiar;
        this.severidade = severidade;
        this.siglaUf = siglaUf;
        this.usarPerCapita = usarPerCapita;
        this.populacaoMinima = populacaoMinima;
        this.incluirPreliminares = incluirPreliminares;
        this.ativa = ativa;
        this.criadoEm = criadoEm;
        this.atualizadoEm = atualizadoEm;
    }

    @Generated
    public static class RegraAlertaBuilder {
        @Generated
        private Long id;
        @Generated
        private String codigo;
        @Generated
        private String nome;
        @Generated
        private String descricao;
        @Generated
        private TipoRegra tipo;
        @Generated
        private Indicador indicador;
        @Generated
        private Indicador indicadorComparacao;
        @Generated
        private FonteDados fonte;
        @Generated
        private ComparadorRegra comparador;
        @Generated
        private BigDecimal limiar;
        @Generated
        private SeveridadeAlerta severidade;
        @Generated
        private String siglaUf;
        @Generated
        private boolean usarPerCapita;
        @Generated
        private Long populacaoMinima;
        @Generated
        private boolean incluirPreliminares;
        @Generated
        private boolean ativa;
        @Generated
        private Instant criadoEm;
        @Generated
        private Instant atualizadoEm;

        @Generated
        RegraAlertaBuilder() {
        }

        @Generated
        public RegraAlertaBuilder id(Long id) {
            this.id = id;
            return this;
        }

        @Generated
        public RegraAlertaBuilder codigo(String codigo) {
            this.codigo = codigo;
            return this;
        }

        @Generated
        public RegraAlertaBuilder nome(String nome) {
            this.nome = nome;
            return this;
        }

        @Generated
        public RegraAlertaBuilder descricao(String descricao) {
            this.descricao = descricao;
            return this;
        }

        @Generated
        public RegraAlertaBuilder tipo(TipoRegra tipo) {
            this.tipo = tipo;
            return this;
        }

        @Generated
        public RegraAlertaBuilder indicador(Indicador indicador) {
            this.indicador = indicador;
            return this;
        }

        @Generated
        public RegraAlertaBuilder indicadorComparacao(Indicador indicadorComparacao) {
            this.indicadorComparacao = indicadorComparacao;
            return this;
        }

        @Generated
        public RegraAlertaBuilder fonte(FonteDados fonte) {
            this.fonte = fonte;
            return this;
        }

        @Generated
        public RegraAlertaBuilder comparador(ComparadorRegra comparador) {
            this.comparador = comparador;
            return this;
        }

        @Generated
        public RegraAlertaBuilder limiar(BigDecimal limiar) {
            this.limiar = limiar;
            return this;
        }

        @Generated
        public RegraAlertaBuilder severidade(SeveridadeAlerta severidade) {
            this.severidade = severidade;
            return this;
        }

        @Generated
        public RegraAlertaBuilder siglaUf(String siglaUf) {
            this.siglaUf = siglaUf;
            return this;
        }

        @Generated
        public RegraAlertaBuilder usarPerCapita(boolean usarPerCapita) {
            this.usarPerCapita = usarPerCapita;
            return this;
        }

        @Generated
        public RegraAlertaBuilder populacaoMinima(Long populacaoMinima) {
            this.populacaoMinima = populacaoMinima;
            return this;
        }

        @Generated
        public RegraAlertaBuilder incluirPreliminares(boolean incluirPreliminares) {
            this.incluirPreliminares = incluirPreliminares;
            return this;
        }

        @Generated
        public RegraAlertaBuilder ativa(boolean ativa) {
            this.ativa = ativa;
            return this;
        }

        @Generated
        public RegraAlertaBuilder criadoEm(Instant criadoEm) {
            this.criadoEm = criadoEm;
            return this;
        }

        @Generated
        public RegraAlertaBuilder atualizadoEm(Instant atualizadoEm) {
            this.atualizadoEm = atualizadoEm;
            return this;
        }

        @Generated
        public RegraAlerta build() {
            return new RegraAlerta(this.id, this.codigo, this.nome, this.descricao, this.tipo, this.indicador, this.indicadorComparacao, this.fonte, this.comparador, this.limiar, this.severidade, this.siglaUf, this.usarPerCapita, this.populacaoMinima, this.incluirPreliminares, this.ativa, this.criadoEm, this.atualizadoEm);
        }

        @Generated
        public String toString() {
            return "RegraAlerta.RegraAlertaBuilder(id=" + this.id + ", codigo=" + this.codigo + ", nome=" + this.nome + ", descricao=" + this.descricao + ", tipo=" + String.valueOf((Object)this.tipo) + ", indicador=" + String.valueOf(this.indicador) + ", indicadorComparacao=" + String.valueOf(this.indicadorComparacao) + ", fonte=" + String.valueOf(this.fonte) + ", comparador=" + String.valueOf((Object)this.comparador) + ", limiar=" + String.valueOf(this.limiar) + ", severidade=" + String.valueOf((Object)this.severidade) + ", siglaUf=" + this.siglaUf + ", usarPerCapita=" + this.usarPerCapita + ", populacaoMinima=" + this.populacaoMinima + ", incluirPreliminares=" + this.incluirPreliminares + ", ativa=" + this.ativa + ", criadoEm=" + String.valueOf(this.criadoEm) + ", atualizadoEm=" + String.valueOf(this.atualizadoEm) + ")";
        }
    }
}

