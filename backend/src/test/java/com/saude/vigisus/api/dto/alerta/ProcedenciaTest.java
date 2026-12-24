package com.saude.vigisus.api.dto.alerta;

import com.saude.vigisus.api.dto.alerta.Procedencia.Classificacao;
import com.saude.vigisus.domain.alerta.AlertaMonitoramento;
import com.saude.vigisus.domain.alerta.RegraAlerta;
import com.saude.vigisus.domain.alerta.TipoRegra;
import com.saude.vigisus.domain.fonte.FonteDados;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProcedenciaTest {

    @Test
    @DisplayName("valor consolidado de fonte governamental é dado oficial")
    void oficial() {
        assertEquals(Classificacao.OFICIAL, Procedencia.classificar(TipoRegra.VARIACAO_PERCENTUAL, false));
        assertEquals(Classificacao.OFICIAL, Procedencia.classificar(TipoRegra.RAZAO_ENTRE_INDICADORES, false));
    }

    @Test
    @DisplayName("valor preliminar na fonte fica em validação")
    void emValidacao() {
        assertEquals(Classificacao.EM_VALIDACAO, Procedencia.classificar(TipoRegra.DESVIO_DOS_PARES, true));
    }

    @Test
    @DisplayName("sinal sobre a própria importação é registro da plataforma")
    void integrado() {
        assertEquals(Classificacao.INTEGRADO, Procedencia.classificar(TipoRegra.FALHA_INGESTAO, false));
        assertEquals(Classificacao.INTEGRADO, Procedencia.classificar(TipoRegra.DADOS_DESATUALIZADOS, true));
    }

    @Test
    @DisplayName("o monitoramento nunca classifica um sinal como demonstrativo")
    void nuncaDemonstrativo() {
        for (TipoRegra tipo : TipoRegra.values()) {
            assertNotEquals(Classificacao.DEMONSTRATIVO, Procedencia.classificar(tipo, false));
            assertNotEquals(Classificacao.DEMONSTRATIVO, Procedencia.classificar(tipo, true));
        }
    }

    @Test
    @DisplayName("a procedência traz fonte, órgão, endereço e identificador do registro")
    void procedenciaCompleta() {
        RegraAlerta regra = RegraAlerta.builder().codigo("r").tipo(TipoRegra.VARIACAO_PERCENTUAL).build();
        AlertaMonitoramento alerta = AlertaMonitoramento.builder()
                .regra(regra).codigoFonte("siconfi").codigoIndicador("despesa-saude-paga")
                .codigoLocalidade(2800308).periodo("2025").build();
        FonteDados fonte = FonteDados.builder().codigo("siconfi").nome("SICONFI").orgao("Tesouro Nacional")
                .urlOrigem("https://exemplo.gov.br").build();

        Procedencia p = Procedencia.de(alerta, fonte);

        assertEquals("OFICIAL", p.classificacao());
        assertEquals("Tesouro Nacional", p.orgao());
        assertEquals("https://exemplo.gov.br", p.urlOrigem());
        assertEquals("indicador despesa-saude-paga · IBGE 2800308 · 2025", p.identificadorOriginal());
    }

    @Test
    @DisplayName("fonte fora do catálogo não quebra a procedência")
    void semFonte() {
        RegraAlerta regra = RegraAlerta.builder().codigo("r").tipo(TipoRegra.FALHA_INGESTAO).build();
        AlertaMonitoramento alerta = AlertaMonitoramento.builder().regra(regra).codigoFonte("x").build();

        Procedencia p = Procedencia.de(alerta, null);

        assertEquals("INTEGRADO", p.classificacao());
        assertNull(p.fonteNome());
        assertNull(p.identificadorOriginal());
    }
}
