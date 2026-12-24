package com.saude.vigisus.domain.indicador;

import com.saude.vigisus.domain.fonte.FonteDados;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * Definição de uma medida acompanhada pela plataforma.
 *
 * <p>Corresponde à tabela {@code indicators}. O indicador não guarda números:
 * ele declara o que está sendo medido, em que unidade, com que periodicidade,
 * em qual granularidade territorial e — crucialmente — a partir de qual
 * {@link FonteDados}. Todo {@link ValorIndicador} herda essa procedência, de
 * modo que qualquer número exibido na interface pode ser rastreado até a base
 * oficial e a execução de ingestão que o trouxe.</p>
 */
@Entity
@Table(name = "indicadores")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Indicador {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Identificador estável e legível, usado nas rotas da API. */
    @Column(name = "codigo", unique = true, nullable = false, length = 60)
    private String codigo;

    @Column(name = "nome", nullable = false, length = 255)
    private String nome;

    @Column(name = "descricao", length = 1000)
    private String descricao;

    /** Base pública de onde os valores são importados. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fonte_id", nullable = false)
    private FonteDados fonte;

    /** Unidade dos valores brutos (ex.: {@code Mil Reais}, {@code Óbitos}). */
    @Column(name = "unidade", nullable = false, length = 60)
    private String unidade;

    @Enumerated(EnumType.STRING)
    @Column(name = "nivel_territorial", nullable = false, length = 15)
    private NivelTerritorial nivelTerritorial;

    /** Periodicidade da série: {@code Anual}, {@code Mensal}, {@code Semanal}. */
    @Column(name = "periodicidade", nullable = false, length = 30)
    private String periodicidade;

    /**
     * Como o número é produzido pela fonte e o que ele não cobre.
     *
     * <p>Acompanha o indicador em toda consulta e em todo relatório: um valor
     * sem método declarado não é verificável.</p>
     */
    @Column(name = "metodologia", length = 2000)
    private String metodologia;

    /**
     * {@code true} quando dividir o valor pela população produz leitura válida.
     *
     * <p>Comparar contagens absolutas entre municípios de portes distintos
     * distorce a leitura; o Explorador só oferece a taxa por habitante quando
     * este campo autoriza.</p>
     */
    @Column(name = "admite_per_capita", nullable = false)
    private boolean admitePerCapita;

    /**
     * Habitantes de referência da taxa: 1, 1.000 ou 100.000.
     *
     * <p>A convenção depende da grandeza. PIB se lê por habitante (35,76 mil
     * reais); hospitais e óbitos se leem por 100 mil — por habitante dariam
     * {@code 0,0000048}, número que ninguém compara de cabeça.</p>
     *
     * <p>Anulável porque a coluna chegou depois das primeiras linhas: um
     * {@code NOT NULL} sem valor padrão faria o {@code ddl-auto} falhar sobre
     * a tabela existente. Nulo equivale a 1.</p>
     */
    @Column(name = "fator_per_capita")
    private Integer fatorPerCapita;

    @Column(name = "criado_em", nullable = false)
    private Instant criadoEm;

    @Column(name = "atualizado_em", nullable = false)
    private Instant atualizadoEm;

    /**
     * @return fator efetivo da taxa, tratando ausência como 1
     */
    @Transient
    public int getFatorEfetivo() {
        return fatorPerCapita == null || fatorPerCapita < 1 ? 1 : fatorPerCapita;
    }

    /**
     * @return unidade da taxa, ex.: {@code "Hospitais por 100 mil habitantes"}
     */
    @Transient
    public String getUnidadePerCapita() {
        return TaxaPerCapita.rotulo(unidade, getFatorEfetivo());
    }
}
