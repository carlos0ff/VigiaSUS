package com.saude.vigisus.domain.agente;

import com.saude.vigisus.domain.agente.StatusCiclo;
import com.saude.vigisus.domain.agente.TipoCiclo;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Generated;

@Entity
@Table(name="agente_ciclos", indexes={@Index(name="idx_ciclo_inicio", columnList="iniciado_em")})
public class CicloAgente {
    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @Enumerated(value=EnumType.STRING)
    @Column(name="tipo", nullable=false, length=15)
    private TipoCiclo tipo;
    @Column(name="disparo", nullable=false, length=15)
    private String disparo;
    @Enumerated(value=EnumType.STRING)
    @Column(name="status", nullable=false, length=25)
    private StatusCiclo status;
    @Column(name="iniciado_em", nullable=false)
    private Instant iniciadoEm;
    @Column(name="coleta_concluida_em")
    private Instant coletaConcluidaEm;
    @Column(name="finalizado_em")
    private Instant finalizadoEm;
    @Column(name="execucoes", columnDefinition="text")
    private String execucoes;
    @Column(name="fontes_avaliadas")
    private Integer fontesAvaliadas;
    @Column(name="fontes_disparadas")
    private Integer fontesDisparadas;
    @Column(name="fontes_concluidas")
    private Integer fontesConcluidas;
    @Column(name="fontes_com_falha")
    private Integer fontesComFalha;
    @Column(name="registros_lidos")
    private Long registrosLidos;
    @Column(name="registros_gravados")
    private Long registrosGravados;
    @Column(name="registros_sem_alteracao")
    private Long registrosSemAlteracao;
    @Column(name="regras_avaliadas")
    private Integer regrasAvaliadas;
    @Column(name="alertas_novos")
    private Integer alertasNovos;
    @Column(name="resumo", length=2000)
    private String resumo;

    @Generated
    public static CicloAgenteBuilder builder() {
        return new CicloAgenteBuilder();
    }

    @Generated
    public Long getId() {
        return this.id;
    }

    @Generated
    public TipoCiclo getTipo() {
        return this.tipo;
    }

    @Generated
    public String getDisparo() {
        return this.disparo;
    }

    @Generated
    public StatusCiclo getStatus() {
        return this.status;
    }

    @Generated
    public Instant getIniciadoEm() {
        return this.iniciadoEm;
    }

    @Generated
    public Instant getColetaConcluidaEm() {
        return this.coletaConcluidaEm;
    }

    @Generated
    public Instant getFinalizadoEm() {
        return this.finalizadoEm;
    }

    @Generated
    public String getExecucoes() {
        return this.execucoes;
    }

    @Generated
    public Integer getFontesAvaliadas() {
        return this.fontesAvaliadas;
    }

    @Generated
    public Integer getFontesDisparadas() {
        return this.fontesDisparadas;
    }

    @Generated
    public Integer getFontesConcluidas() {
        return this.fontesConcluidas;
    }

    @Generated
    public Integer getFontesComFalha() {
        return this.fontesComFalha;
    }

    @Generated
    public Long getRegistrosLidos() {
        return this.registrosLidos;
    }

    @Generated
    public Long getRegistrosGravados() {
        return this.registrosGravados;
    }

    @Generated
    public Long getRegistrosSemAlteracao() {
        return this.registrosSemAlteracao;
    }

    @Generated
    public Integer getRegrasAvaliadas() {
        return this.regrasAvaliadas;
    }

    @Generated
    public Integer getAlertasNovos() {
        return this.alertasNovos;
    }

    @Generated
    public String getResumo() {
        return this.resumo;
    }

    @Generated
    public void setId(Long id) {
        this.id = id;
    }

    @Generated
    public void setTipo(TipoCiclo tipo) {
        this.tipo = tipo;
    }

    @Generated
    public void setDisparo(String disparo) {
        this.disparo = disparo;
    }

    @Generated
    public void setStatus(StatusCiclo status) {
        this.status = status;
    }

    @Generated
    public void setIniciadoEm(Instant iniciadoEm) {
        this.iniciadoEm = iniciadoEm;
    }

    @Generated
    public void setColetaConcluidaEm(Instant coletaConcluidaEm) {
        this.coletaConcluidaEm = coletaConcluidaEm;
    }

    @Generated
    public void setFinalizadoEm(Instant finalizadoEm) {
        this.finalizadoEm = finalizadoEm;
    }

    @Generated
    public void setExecucoes(String execucoes) {
        this.execucoes = execucoes;
    }

    @Generated
    public void setFontesAvaliadas(Integer fontesAvaliadas) {
        this.fontesAvaliadas = fontesAvaliadas;
    }

    @Generated
    public void setFontesDisparadas(Integer fontesDisparadas) {
        this.fontesDisparadas = fontesDisparadas;
    }

    @Generated
    public void setFontesConcluidas(Integer fontesConcluidas) {
        this.fontesConcluidas = fontesConcluidas;
    }

    @Generated
    public void setFontesComFalha(Integer fontesComFalha) {
        this.fontesComFalha = fontesComFalha;
    }

    @Generated
    public void setRegistrosLidos(Long registrosLidos) {
        this.registrosLidos = registrosLidos;
    }

    @Generated
    public void setRegistrosGravados(Long registrosGravados) {
        this.registrosGravados = registrosGravados;
    }

    @Generated
    public void setRegistrosSemAlteracao(Long registrosSemAlteracao) {
        this.registrosSemAlteracao = registrosSemAlteracao;
    }

    @Generated
    public void setRegrasAvaliadas(Integer regrasAvaliadas) {
        this.regrasAvaliadas = regrasAvaliadas;
    }

    @Generated
    public void setAlertasNovos(Integer alertasNovos) {
        this.alertasNovos = alertasNovos;
    }

    @Generated
    public void setResumo(String resumo) {
        this.resumo = resumo;
    }

    @Generated
    public CicloAgente() {
    }

    @Generated
    public CicloAgente(Long id, TipoCiclo tipo, String disparo, StatusCiclo status, Instant iniciadoEm, Instant coletaConcluidaEm, Instant finalizadoEm, String execucoes, Integer fontesAvaliadas, Integer fontesDisparadas, Integer fontesConcluidas, Integer fontesComFalha, Long registrosLidos, Long registrosGravados, Long registrosSemAlteracao, Integer regrasAvaliadas, Integer alertasNovos, String resumo) {
        this.id = id;
        this.tipo = tipo;
        this.disparo = disparo;
        this.status = status;
        this.iniciadoEm = iniciadoEm;
        this.coletaConcluidaEm = coletaConcluidaEm;
        this.finalizadoEm = finalizadoEm;
        this.execucoes = execucoes;
        this.fontesAvaliadas = fontesAvaliadas;
        this.fontesDisparadas = fontesDisparadas;
        this.fontesConcluidas = fontesConcluidas;
        this.fontesComFalha = fontesComFalha;
        this.registrosLidos = registrosLidos;
        this.registrosGravados = registrosGravados;
        this.registrosSemAlteracao = registrosSemAlteracao;
        this.regrasAvaliadas = regrasAvaliadas;
        this.alertasNovos = alertasNovos;
        this.resumo = resumo;
    }

    @Generated
    public static class CicloAgenteBuilder {
        @Generated
        private Long id;
        @Generated
        private TipoCiclo tipo;
        @Generated
        private String disparo;
        @Generated
        private StatusCiclo status;
        @Generated
        private Instant iniciadoEm;
        @Generated
        private Instant coletaConcluidaEm;
        @Generated
        private Instant finalizadoEm;
        @Generated
        private String execucoes;
        @Generated
        private Integer fontesAvaliadas;
        @Generated
        private Integer fontesDisparadas;
        @Generated
        private Integer fontesConcluidas;
        @Generated
        private Integer fontesComFalha;
        @Generated
        private Long registrosLidos;
        @Generated
        private Long registrosGravados;
        @Generated
        private Long registrosSemAlteracao;
        @Generated
        private Integer regrasAvaliadas;
        @Generated
        private Integer alertasNovos;
        @Generated
        private String resumo;

        @Generated
        CicloAgenteBuilder() {
        }

        @Generated
        public CicloAgenteBuilder id(Long id) {
            this.id = id;
            return this;
        }

        @Generated
        public CicloAgenteBuilder tipo(TipoCiclo tipo) {
            this.tipo = tipo;
            return this;
        }

        @Generated
        public CicloAgenteBuilder disparo(String disparo) {
            this.disparo = disparo;
            return this;
        }

        @Generated
        public CicloAgenteBuilder status(StatusCiclo status) {
            this.status = status;
            return this;
        }

        @Generated
        public CicloAgenteBuilder iniciadoEm(Instant iniciadoEm) {
            this.iniciadoEm = iniciadoEm;
            return this;
        }

        @Generated
        public CicloAgenteBuilder coletaConcluidaEm(Instant coletaConcluidaEm) {
            this.coletaConcluidaEm = coletaConcluidaEm;
            return this;
        }

        @Generated
        public CicloAgenteBuilder finalizadoEm(Instant finalizadoEm) {
            this.finalizadoEm = finalizadoEm;
            return this;
        }

        @Generated
        public CicloAgenteBuilder execucoes(String execucoes) {
            this.execucoes = execucoes;
            return this;
        }

        @Generated
        public CicloAgenteBuilder fontesAvaliadas(Integer fontesAvaliadas) {
            this.fontesAvaliadas = fontesAvaliadas;
            return this;
        }

        @Generated
        public CicloAgenteBuilder fontesDisparadas(Integer fontesDisparadas) {
            this.fontesDisparadas = fontesDisparadas;
            return this;
        }

        @Generated
        public CicloAgenteBuilder fontesConcluidas(Integer fontesConcluidas) {
            this.fontesConcluidas = fontesConcluidas;
            return this;
        }

        @Generated
        public CicloAgenteBuilder fontesComFalha(Integer fontesComFalha) {
            this.fontesComFalha = fontesComFalha;
            return this;
        }

        @Generated
        public CicloAgenteBuilder registrosLidos(Long registrosLidos) {
            this.registrosLidos = registrosLidos;
            return this;
        }

        @Generated
        public CicloAgenteBuilder registrosGravados(Long registrosGravados) {
            this.registrosGravados = registrosGravados;
            return this;
        }

        @Generated
        public CicloAgenteBuilder registrosSemAlteracao(Long registrosSemAlteracao) {
            this.registrosSemAlteracao = registrosSemAlteracao;
            return this;
        }

        @Generated
        public CicloAgenteBuilder regrasAvaliadas(Integer regrasAvaliadas) {
            this.regrasAvaliadas = regrasAvaliadas;
            return this;
        }

        @Generated
        public CicloAgenteBuilder alertasNovos(Integer alertasNovos) {
            this.alertasNovos = alertasNovos;
            return this;
        }

        @Generated
        public CicloAgenteBuilder resumo(String resumo) {
            this.resumo = resumo;
            return this;
        }

        @Generated
        public CicloAgente build() {
            return new CicloAgente(this.id, this.tipo, this.disparo, this.status, this.iniciadoEm, this.coletaConcluidaEm, this.finalizadoEm, this.execucoes, this.fontesAvaliadas, this.fontesDisparadas, this.fontesConcluidas, this.fontesComFalha, this.registrosLidos, this.registrosGravados, this.registrosSemAlteracao, this.regrasAvaliadas, this.alertasNovos, this.resumo);
        }

        @Generated
        public String toString() {
            return "CicloAgente.CicloAgenteBuilder(id=" + this.id + ", tipo=" + String.valueOf((Object)this.tipo) + ", disparo=" + this.disparo + ", status=" + String.valueOf((Object)this.status) + ", iniciadoEm=" + String.valueOf(this.iniciadoEm) + ", coletaConcluidaEm=" + String.valueOf(this.coletaConcluidaEm) + ", finalizadoEm=" + String.valueOf(this.finalizadoEm) + ", execucoes=" + this.execucoes + ", fontesAvaliadas=" + this.fontesAvaliadas + ", fontesDisparadas=" + this.fontesDisparadas + ", fontesConcluidas=" + this.fontesConcluidas + ", fontesComFalha=" + this.fontesComFalha + ", registrosLidos=" + this.registrosLidos + ", registrosGravados=" + this.registrosGravados + ", registrosSemAlteracao=" + this.registrosSemAlteracao + ", regrasAvaliadas=" + this.regrasAvaliadas + ", alertasNovos=" + this.alertasNovos + ", resumo=" + this.resumo + ")";
        }
    }
}

