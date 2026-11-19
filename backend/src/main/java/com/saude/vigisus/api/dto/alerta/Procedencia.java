package com.saude.vigisus.api.dto.alerta;

import com.saude.vigisus.domain.alerta.AlertaMonitoramento;
import com.saude.vigisus.domain.alerta.TipoRegra;
import com.saude.vigisus.domain.fonte.FonteDados;

import java.time.Instant;

/**
 * De onde vem a informação em que um sinal se apoia e quão confiável ela é.
 *
 * <p>Todo sinal do monitoramento é calculado pela plataforma sobre valores
 * importados de uma fonte do catálogo. A procedência diz qual fonte, quando
 * foi coletada e em que estágio de validação o dado está — nunca transforma
 * o sinal em constatação.</p>
 *
 * @param classificacao         código da classificação de confiabilidade
 * @param classificacaoRotulo   nome exibido da classificação
 * @param classificacaoMotivo   por que o sinal recebeu essa classificação
 * @param fonteCodigo           código da fonte no catálogo
 * @param fonteNome             nome da fonte
 * @param orgao                 órgão responsável pela fonte
 * @param urlOrigem             endereço oficial da fonte
 * @param coletadoEm            última importação bem-sucedida da fonte
 * @param periodoReferencia     período a que o dado se refere
 * @param identificadorOriginal como localizar o registro na fonte
 * @param situacaoValidacao     estágio de validação do dado na fonte
 */
public record Procedencia(
        String classificacao,
        String classificacaoRotulo,
        String classificacaoMotivo,
        String fonteCodigo,
        String fonteNome,
        String orgao,
        String urlOrigem,
        Instant coletadoEm,
        String periodoReferencia,
        String identificadorOriginal,
        String situacaoValidacao) {

    /** Classificações de confiabilidade exibidas em cada sinal. */
    public enum Classificacao {
        OFICIAL("Dado oficial"),
        INTEGRADO("Dado integrado"),
        EM_VALIDACAO("Dado em validação"),
        DEMONSTRATIVO("Dado demonstrativo");

        private final String rotulo;

        Classificacao(String rotulo) {
            this.rotulo = rotulo;
        }

        public String getRotulo() {
            return rotulo;
        }
    }

    /**
     * Classifica o dado em que o sinal se apoia.
     *
     * <ul>
     *   <li>Sinais sobre a própria importação (falha, atraso) não vêm de uma
     *       fonte externa: são registros da plataforma — dado integrado.</li>
     *   <li>Valor que a fonte ainda marca como preliminar está em validação.</li>
     *   <li>Os demais se apoiam em valor consolidado de fonte governamental.</li>
     * </ul>
     *
     * <p>{@link Classificacao#DEMONSTRATIVO} nunca é produzido aqui: o
     * monitoramento não lê dados de demonstração, que ficam isolados nas
     * telas de exemplo do frontend.</p>
     */
    public static Classificacao classificar(TipoRegra tipo, boolean baseadoEmPreliminar) {
        if (!tipo.avaliaIndicador()) return Classificacao.INTEGRADO;
        return baseadoEmPreliminar ? Classificacao.EM_VALIDACAO : Classificacao.OFICIAL;
    }

    /**
     * @param alerta sinal do monitoramento
     * @param fonte  fonte do catálogo a que o sinal se refere; pode ser nula
     *               se a fonte tiver saído do catálogo
     */
    public static Procedencia de(AlertaMonitoramento alerta, FonteDados fonte) {
        TipoRegra tipo = alerta.getRegra().getTipo();
        Classificacao c = classificar(tipo, alerta.isBaseadoEmPreliminar());

        String motivo = switch (c) {
            case INTEGRADO -> "Registro gerado pela própria plataforma sobre a importação da fonte, "
                    + "não um dado publicado por ela.";
            case EM_VALIDACAO -> "O valor usado ainda é preliminar na fonte e pode ser revisado.";
            case OFICIAL -> "Calculado sobre valor consolidado, importado de fonte governamental identificada.";
            case DEMONSTRATIVO -> "Dado de demonstração.";
        };

        String identificador = null;
        if (tipo.avaliaIndicador() && alerta.getCodigoIndicador() != null) {
            identificador = "indicador " + alerta.getCodigoIndicador()
                    + (alerta.getCodigoLocalidade() != null ? " · IBGE " + alerta.getCodigoLocalidade() : "")
                    + (alerta.getPeriodo() != null ? " · " + alerta.getPeriodo() : "");
        }

        String validacao = switch (c) {
            case INTEGRADO -> "Não se aplica";
            case EM_VALIDACAO -> "Preliminar na fonte";
            default -> "Consolidado na fonte";
        };

        return new Procedencia(c.name(), c.getRotulo(), motivo,
                alerta.getCodigoFonte(),
                fonte != null ? fonte.getNome() : null,
                fonte != null ? fonte.getOrgao() : null,
                fonte != null ? fonte.getUrlOrigem() : null,
                fonte != null ? fonte.getUltimaSincronizacao() : null,
                alerta.getPeriodo(), identificador, validacao);
    }
}
