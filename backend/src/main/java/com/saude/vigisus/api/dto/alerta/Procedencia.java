package com.saude.vigisus.api.dto.alerta;

import com.saude.vigisus.domain.alerta.AlertaMonitoramento;
import com.saude.vigisus.domain.alerta.TipoRegra;
import com.saude.vigisus.domain.fonte.FonteDados;
import java.time.Instant;

public record Procedencia(String classificacao, String classificacaoRotulo, String classificacaoMotivo, String fonteCodigo, String fonteNome, String orgao, String urlOrigem, Instant coletadoEm, String periodoReferencia, String identificadorOriginal, String situacaoValidacao) {
    public static Classificacao classificar(TipoRegra tipo, boolean baseadoEmPreliminar) {
        if (!tipo.avaliaIndicador()) {
            return Classificacao.INTEGRADO;
        }
        return baseadoEmPreliminar ? Classificacao.EM_VALIDACAO : Classificacao.OFICIAL;
    }

    public static Procedencia de(AlertaMonitoramento alerta, FonteDados fonte) {
        TipoRegra tipo = alerta.getRegra().getTipo();
        Classificacao c = Procedencia.classificar(tipo, alerta.isBaseadoEmPreliminar());
        String motivo = switch (c.ordinal()) {
            default -> throw new IncompatibleClassChangeError();
            case 1 -> "Registro gerado pela pr\u00f3pria plataforma sobre a importa\u00e7\u00e3o da fonte, n\u00e3o um dado publicado por ela.";
            case 2 -> "O valor usado ainda \u00e9 preliminar na fonte e pode ser revisado.";
            case 0 -> "Calculado sobre valor consolidado, importado de fonte governamental identificada.";
            case 3 -> "Dado de demonstra\u00e7\u00e3o.";
        };
        String identificador = null;
        if (tipo.avaliaIndicador() && alerta.getCodigoIndicador() != null) {
            identificador = "indicador " + alerta.getCodigoIndicador() + (String)(alerta.getCodigoLocalidade() != null ? " \u00b7 IBGE " + alerta.getCodigoLocalidade() : "") + (String)(alerta.getPeriodo() != null ? " \u00b7 " + alerta.getPeriodo() : "");
        }
        String validacao = switch (c.ordinal()) {
            case 1 -> "N\u00e3o se aplica";
            case 2 -> "Preliminar na fonte";
            default -> "Consolidado na fonte";
        };
        return new Procedencia(c.name(), c.getRotulo(), motivo, alerta.getCodigoFonte(), fonte != null ? fonte.getNome() : null, fonte != null ? fonte.getOrgao() : null, fonte != null ? fonte.getUrlOrigem() : null, fonte != null ? fonte.getUltimaSincronizacao() : null, alerta.getPeriodo(), identificador, validacao);
    }

    public static enum Classificacao {
        OFICIAL("Dado oficial"),
        INTEGRADO("Dado integrado"),
        EM_VALIDACAO("Dado em valida\u00e7\u00e3o"),
        DEMONSTRATIVO("Dado demonstrativo");

        private final String rotulo;

        private Classificacao(String rotulo) {
            this.rotulo = rotulo;
        }

        public String getRotulo() {
            return this.rotulo;
        }
    }
}

