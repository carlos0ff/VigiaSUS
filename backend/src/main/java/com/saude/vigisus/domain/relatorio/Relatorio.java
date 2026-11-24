package com.saude.vigisus.domain.relatorio;

import com.saude.vigisus.domain.indicador.Indicador;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * Definição salva de um relatório analítico.
 *
 * <p>Corresponde à tabela {@code reports}. Guarda o recorte — indicador,
 * território, período e base de comparação — e não os números: o relatório é
 * remontado a cada exportação sobre os valores correntes.</p>
 *
 * <p>A escolha é deliberada. Congelar os números tornaria o relatório um
 * retrato permanente, mas as fontes revisam séries, e um arquivo salvo em
 * março que continuasse afirmando o valor de março entraria em conflito com a
 * base da plataforma sem que ninguém percebesse. Cada exportação declara a
 * data de geração e a data da última sincronização da fonte, de modo que dois
 * arquivos divergentes se expliquem pela própria procedência.</p>
 */
@Entity
@Table(name = "relatorios")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Relatorio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Identificador estável e legível, usado nas rotas da API. */
    @Column(name = "codigo", unique = true, nullable = false, length = 60)
    private String codigo;

    @Column(name = "titulo", nullable = false, length = 255)
    private String titulo;

    /** Objetivo do relatório, impresso abaixo do título no documento. */
    @Column(name = "descricao", length = 1000)
    private String descricao;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "indicador_id", nullable = false)
    private Indicador indicador;

    /** Recorte territorial por UF; nulo abrange o país inteiro. */
    @Column(name = "sigla_uf", length = 2)
    private String siglaUf;

    /** Recorte territorial por município; nulo abrange todos. */
    @Column(name = "codigo_municipio")
    private Integer codigoMunicipio;

    @Column(name = "periodo_inicio", length = 10)
    private String periodoInicio;

    @Column(name = "periodo_fim", length = 10)
    private String periodoFim;

    /**
     * Apresenta os valores divididos pela população.
     *
     * <p>Só vale quando o indicador admite a operação; o serviço de montagem
     * ignora o pedido em caso contrário, em vez de produzir uma taxa sem
     * significado.</p>
     */
    @Column(name = "usar_per_capita", nullable = false)
    private boolean usarPerCapita;

    /** Observações do autor, impressas junto das limitações dos dados. */
    @Column(name = "observacoes", length = 2000)
    private String observacoes;

    @Column(name = "criado_em", nullable = false)
    private Instant criadoEm;

    @Column(name = "atualizado_em", nullable = false)
    private Instant atualizadoEm;
}
