package com.saude.vigisus.domain.fonte;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/**
 * Cadastro de uma base pública integrada ou catalogada pela plataforma.
 *
 * <p>Corresponde à tabela {@code data_sources} do modelo de dados e é a
 * entidade central da Central de Fontes: toda sincronização, indicador e
 * valor exibido na interface aponta para um registro desta tabela, o que
 * garante a rastreabilidade até a origem oficial.</p>
 */
@Entity
@Table(name = "fontes_dados")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class FonteDados {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Identificador estável e legível da fonte, usado nas rotas da API. */
    @Column(name = "codigo", unique = true, nullable = false, length = 60)
    private String codigo;

    @Column(name = "nome", nullable = false, length = 255)
    private String nome;

    /** Órgão responsável pela publicação dos dados (CGU, DATASUS, IBGE...). */
    @Column(name = "orgao", nullable = false, length = 120)
    private String orgao;

    @Enumerated(EnumType.STRING)
    @Column(name = "categoria", nullable = false, length = 40)
    private CategoriaFonte categoria;

    @Column(name = "descricao", length = 1000)
    private String descricao;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_integracao", nullable = false, length = 30)
    private MetodoIntegracao metodoIntegracao;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private StatusFonte status;

    /** Endereço oficial de acesso ou documentação da base. */
    @Column(name = "url_origem", length = 500)
    private String urlOrigem;

    /** Periodicidade declarada pela fonte (diária, mensal, anual, eventual). */
    @Column(name = "frequencia_atualizacao", length = 60)
    private String frequenciaAtualizacao;

    /** {@code true} quando a fonte exige chave de acesso configurada no ambiente. */
    @Column(name = "requer_credencial", nullable = false)
    private boolean requerCredencial;

    /** Início da última sincronização concluída, nulo enquanto nunca sincronizou. */
    @Column(name = "ultima_sincronizacao")
    private Instant ultimaSincronizacao;

    /** Total de registros persistidos pela última sincronização concluída. */
    @Column(name = "registros_processados")
    private Long registrosProcessados;

    /** Mensagem da última falha, preservada até a próxima execução bem-sucedida. */
    @Column(name = "ultima_mensagem_erro", length = 1000)
    private String ultimaMensagemErro;

    @Column(name = "criado_em", nullable = false)
    private Instant criadoEm;

    @Column(name = "atualizado_em", nullable = false)
    private Instant atualizadoEm;

    /**
     * @return {@code true} quando existe adaptador capaz de sincronizar a fonte
     */
    @Transient
    public boolean isIntegravel() {
        return status == StatusFonte.ATIVA || status == StatusFonte.COM_FALHA;
    }
}
