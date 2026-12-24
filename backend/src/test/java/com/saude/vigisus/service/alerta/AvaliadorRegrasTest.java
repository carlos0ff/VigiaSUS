package com.saude.vigisus.service.alerta;

import com.saude.vigisus.domain.alerta.*;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.fonte.StatusFonte;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.NivelTerritorial;
import com.saude.vigisus.domain.indicador.SituacaoValor;
import com.saude.vigisus.domain.indicador.ValorIndicador;
import com.saude.vigisus.repository.alerta.AlertaMonitoramentoRepository;
import com.saude.vigisus.repository.alerta.RegraAlertaRepository;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.ValorIndicadorRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Testa o motor de avaliação com repositórios dublês.
 *
 * <p>É a lógica mais delicada da plataforma: um erro de sinal no cálculo de
 * variação, um corte de população que não filtra ou uma deduplicação frouxa
 * produzem alertas errados — e um alerta errado custa o tempo de quem for
 * investigá-lo. Os cenários abaixo cobrem cada uma dessas armadilhas.</p>
 */
class AvaliadorRegrasTest {

    private RegraAlertaRepository regraRepository;
    private AlertaMonitoramentoRepository alertaRepository;
    private ValorIndicadorRepository valorRepository;
    private LocalidadeRepository localidadeRepository;
    private AvaliadorRegras avaliador;

    /** Alertas que o motor tentou gravar na rodada. */
    private final List<AlertaMonitoramento> gravados = new ArrayList<>();

    private static final int ARACAJU = 2800308;
    private static final int VILAREJO = 2800100;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void preparar() {
        regraRepository = mock(RegraAlertaRepository.class);
        alertaRepository = mock(AlertaMonitoramentoRepository.class);
        valorRepository = mock(ValorIndicadorRepository.class);
        localidadeRepository = mock(LocalidadeRepository.class);

        gravados.clear();
        when(alertaRepository.chavesExistentes()).thenReturn(Set.of());
        when(alertaRepository.saveAll(any())).thenAnswer(invocacao -> {
            gravados.addAll((List<AlertaMonitoramento>) invocacao.getArgument(0));
            return invocacao.getArgument(0);
        });
        when(alertaRepository.save(any())).thenAnswer(invocacao -> {
            gravados.add(invocacao.getArgument(0));
            return invocacao.getArgument(0);
        });
        when(localidadeRepository.findAll()).thenReturn(List.of(
                localidade(ARACAJU, "Aracaju", 623_328L),
                localidade(VILAREJO, "Amparo do São Francisco", 2_199L)));

        avaliador = new AvaliadorRegras(
                regraRepository, alertaRepository, valorRepository, localidadeRepository);
    }

    // ─── Variação percentual ────────────────────────────────────────────────

    @Test
    @DisplayName("gera alerta quando a queda supera o limiar configurado")
    void geraAlertaParaQuedaAcimaDoLimiar() {
        RegraAlerta regra = regraDeVariacao(ComparadorRegra.ABAIXO_DE, "-15", null, false);
        valoresDe(ARACAJU, "2022", "1000", "2023", "800");

        ResultadoAvaliacao resultado = avaliador.avaliarUma(regra);

        assertEquals(1, resultado.alertasNovos());
        AlertaMonitoramento alerta = gravados.get(0);
        assertEquals(0, new BigDecimal("-20.00").compareTo(alerta.getVariacaoPercentual()));
        assertEquals("2023", alerta.getPeriodo());
        assertEquals("2022", alerta.getPeriodoComparacao());
        assertEquals(SituacaoAlerta.ABERTO, alerta.getSituacao());
    }

    @Test
    @DisplayName("não gera alerta quando a queda fica dentro do limiar")
    void naoGeraAlertaParaQuedaPequena() {
        RegraAlerta regra = regraDeVariacao(ComparadorRegra.ABAIXO_DE, "-15", null, false);
        valoresDe(ARACAJU, "2022", "1000", "2023", "950");

        assertEquals(0, avaliador.avaliarUma(regra).alertasNovos());
    }

    @Test
    @DisplayName("uma alta não dispara regra configurada para queda")
    void altaNaoDisparaRegraDeQueda() {
        RegraAlerta regra = regraDeVariacao(ComparadorRegra.ABAIXO_DE, "-15", null, false);
        valoresDe(ARACAJU, "2022", "800", "2023", "1000");

        assertEquals(0, avaliador.avaliarUma(regra).alertasNovos());
    }

    @Test
    @DisplayName("comparador bidirecional pega queda e alta")
    void comparadorBidirecionalPegaAsDuasDirecoes() {
        RegraAlerta regra = regraDeVariacao(
                ComparadorRegra.VARIACAO_EM_QUALQUER_DIRECAO, "30", null, false);

        valoresDe(ARACAJU, "2022", "1000", "2023", "600");
        assertEquals(1, avaliador.avaliarUma(regra).alertasNovos());

        gravados.clear();
        valoresDe(ARACAJU, "2022", "1000", "2023", "1400");
        assertEquals(1, avaliador.avaliarUma(regra).alertasNovos());
    }

    @Test
    @DisplayName("base zero não vira variação infinita")
    void baseZeroNaoGeraAlerta() {
        RegraAlerta regra = regraDeVariacao(
                ComparadorRegra.VARIACAO_EM_QUALQUER_DIRECAO, "10", null, false);
        valoresDe(ARACAJU, "2022", "0", "2023", "500");

        assertEquals(0, avaliador.avaliarUma(regra).alertasNovos());
    }

    @Test
    @DisplayName("série com um único período não é comparada")
    void serieComUmPeriodoNaoGeraAlerta() {
        RegraAlerta regra = regraDeVariacao(ComparadorRegra.ABAIXO_DE, "-15", null, false);
        when(valorRepository.findByIndicador(any()))
                .thenReturn(List.of(valor(ARACAJU, "2023", "800", 623_328L, SituacaoValor.CONSOLIDADO)));

        assertEquals(0, avaliador.avaliarUma(regra).alertasNovos());
    }

    @Test
    @DisplayName("compara os dois últimos períodos de cada localidade, não da série")
    void comparaOsDoisUltimosPeriodosDaLocalidade() {
        // Aracaju publicou até 2023; o vilarejo parou em 2021. Fixar o período
        // globalmente compararia o dado novo de um com a ausência do outro.
        RegraAlerta regra = regraDeVariacao(ComparadorRegra.ABAIXO_DE, "-15", null, false);
        when(valorRepository.findByIndicador(any())).thenReturn(List.of(
                valor(ARACAJU, "2022", "1000", 623_328L, SituacaoValor.CONSOLIDADO),
                valor(ARACAJU, "2023", "900", 623_328L, SituacaoValor.CONSOLIDADO),
                valor(VILAREJO, "2020", "1000", 2_199L, SituacaoValor.CONSOLIDADO),
                valor(VILAREJO, "2021", "500", 2_199L, SituacaoValor.CONSOLIDADO)));

        ResultadoAvaliacao resultado = avaliador.avaliarUma(regra);

        assertEquals(1, resultado.alertasNovos());
        assertEquals("Amparo do São Francisco", gravados.get(0).getNomeLocalidade());
        assertEquals("2021", gravados.get(0).getPeriodo());
    }

    // ─── Salvaguardas contra ruído ──────────────────────────────────────────

    @Test
    @DisplayName("corte de população descarta municípios pequenos demais")
    void corteDePopulacaoDescartaMunicipioPequeno() {
        RegraAlerta regra = regraDeVariacao(ComparadorRegra.ABAIXO_DE, "-15", 50_000L, false);
        valoresDe(VILAREJO, "2022", "1000", "2023", "400");

        ResultadoAvaliacao resultado = avaliador.avaliarUma(regra);

        assertEquals(0, resultado.alertasNovos());
        assertEquals(0, resultado.localidadesAvaliadas());
    }

    @Test
    @DisplayName("valores preliminares ficam de fora por padrão")
    void valorPreliminarNaoEhAvaliado() {
        RegraAlerta regra = regraDeVariacao(ComparadorRegra.ABAIXO_DE, "-15", null, false);
        when(valorRepository.findByIndicador(any())).thenReturn(List.of(
                valor(ARACAJU, "2022", "1000", 623_328L, SituacaoValor.CONSOLIDADO),
                valor(ARACAJU, "2023", "500", 623_328L, SituacaoValor.PRELIMINAR)));

        assertEquals(0, avaliador.avaliarUma(regra).alertasNovos());
    }

    @Test
    @DisplayName("regra que inclui preliminares marca o alerta como tal")
    void alertaSobrePreliminarVemMarcado() {
        RegraAlerta regra = regraDeVariacao(ComparadorRegra.ABAIXO_DE, "-15", null, true);
        when(valorRepository.findByIndicador(any())).thenReturn(List.of(
                valor(ARACAJU, "2022", "1000", 623_328L, SituacaoValor.CONSOLIDADO),
                valor(ARACAJU, "2023", "500", 623_328L, SituacaoValor.PRELIMINAR)));

        assertEquals(1, avaliador.avaliarUma(regra).alertasNovos());
        assertTrue(gravados.get(0).isBaseadoEmPreliminar());
        assertTrue(gravados.get(0).getDetalhe().contains("preliminar"));
    }

    @Test
    @DisplayName("sem denominador, regra per capita não compara valor bruto")
    void semDenominadorRegraPerCapitaNaoAvalia() {
        RegraAlerta regra = regraDeVariacao(ComparadorRegra.ABAIXO_DE, "-15", null, false);
        regra.setUsarPerCapita(true);
        when(valorRepository.findByIndicador(any())).thenReturn(List.of(
                valor(ARACAJU, "2022", "1000", null, SituacaoValor.CONSOLIDADO),
                valor(ARACAJU, "2023", "500", null, SituacaoValor.CONSOLIDADO)));

        ResultadoAvaliacao resultado = avaliador.avaliarUma(regra);

        assertEquals(0, resultado.alertasNovos());
        assertEquals(0, resultado.localidadesAvaliadas());
    }

    @Test
    @DisplayName("regra per capita divide pelo denominador gravado")
    void regraPerCapitaUsaODenominadorGravado() {
        RegraAlerta regra = regraDeVariacao(ComparadorRegra.ABAIXO_DE, "-15", null, false);
        regra.setUsarPerCapita(true);
        // Valor bruto estável, população dobrando: per capita cai pela metade.
        when(valorRepository.findByIndicador(any())).thenReturn(List.of(
                valor(ARACAJU, "2022", "1000", 100L, SituacaoValor.CONSOLIDADO),
                valor(ARACAJU, "2023", "1000", 200L, SituacaoValor.CONSOLIDADO)));

        assertEquals(1, avaliador.avaliarUma(regra).alertasNovos());
        assertEquals(0, new BigDecimal("-50.00").compareTo(gravados.get(0).getVariacaoPercentual()));
    }

    @Test
    @DisplayName("achado já registrado não vira alerta de novo")
    void achadoRepetidoEhDeduplicado() {
        RegraAlerta regra = regraDeVariacao(ComparadorRegra.ABAIXO_DE, "-15", null, false);
        valoresDe(ARACAJU, "2022", "1000", "2023", "800");
        when(alertaRepository.chavesExistentes())
                .thenReturn(Set.of("queda|" + ARACAJU + "|2023"));

        ResultadoAvaliacao resultado = avaliador.avaliarUma(regra);

        assertEquals(0, resultado.alertasNovos());
        assertEquals(1, resultado.alertasRepetidos());
        assertTrue(gravados.isEmpty());
    }

    // ─── Limiar absoluto ────────────────────────────────────────────────────

    @Test
    @DisplayName("limiar absoluto dispara sobre o período mais recente")
    void limiarAbsolutoDisparaSobreOUltimoPeriodo() {
        RegraAlerta regra = regraDeVariacao(ComparadorRegra.ACIMA_DE, "900", null, false);
        regra.setTipo(TipoRegra.LIMIAR_ABSOLUTO);
        valoresDe(ARACAJU, "2022", "500", "2023", "1000");

        assertEquals(1, avaliador.avaliarUma(regra).alertasNovos());
        assertEquals("2023", gravados.get(0).getPeriodo());
        assertNull(gravados.get(0).getVariacaoPercentual());
    }

    // ─── Saúde da ingestão ──────────────────────────────────────────────────

    @Test
    @DisplayName("fonte com falha gera alerta de ingestão")
    void fonteComFalhaGeraAlerta() {
        RegraAlerta regra = regraDeIngestao(TipoRegra.FALHA_INGESTAO, "0",
                fonte(StatusFonte.COM_FALHA, Instant.now(), "500 Internal Server Error"));

        assertEquals(1, avaliador.avaliarUma(regra).alertasNovos());
        assertTrue(gravados.get(0).getDetalhe().contains("500 Internal Server Error"));
        assertNull(gravados.get(0).getCodigoLocalidade());
    }

    @Test
    @DisplayName("fonte saudável não gera alerta de ingestão")
    void fonteAtivaNaoGeraAlerta() {
        RegraAlerta regra = regraDeIngestao(TipoRegra.FALHA_INGESTAO, "0",
                fonte(StatusFonte.ATIVA, Instant.now(), null));

        assertEquals(0, avaliador.avaliarUma(regra).alertasNovos());
    }

    @Test
    @DisplayName("fonte sem sincronização há mais dias que o limiar gera alerta")
    void fonteAtrasadaGeraAlerta() {
        RegraAlerta regra = regraDeIngestao(TipoRegra.DADOS_DESATUALIZADOS, "400",
                fonte(StatusFonte.ATIVA, Instant.now().minus(500, ChronoUnit.DAYS), null));

        assertEquals(1, avaliador.avaliarUma(regra).alertasNovos());
        assertTrue(gravados.get(0).getTitulo().contains("500 dias"));
    }

    @Test
    @DisplayName("fonte dentro do prazo não gera alerta de atraso")
    void fonteDentroDoPrazoNaoGeraAlerta() {
        RegraAlerta regra = regraDeIngestao(TipoRegra.DADOS_DESATUALIZADOS, "400",
                fonte(StatusFonte.ATIVA, Instant.now().minus(30, ChronoUnit.DAYS), null));

        assertEquals(0, avaliador.avaliarUma(regra).alertasNovos());
    }

    @Test
    @DisplayName("fonte nunca sincronizada não é tratada como atrasada")
    void fonteNuncaSincronizadaNaoGeraAlertaDeAtraso() {
        // Ela está pendente de integração, condição já visível na Central de Fontes.
        RegraAlerta regra = regraDeIngestao(TipoRegra.DADOS_DESATUALIZADOS, "400",
                fonte(StatusFonte.PENDENTE, null, null));

        assertEquals(0, avaliador.avaliarUma(regra).alertasNovos());
    }

    @Test
    @DisplayName("regra mal configurada não interrompe a rodada")
    void regraSemAlvoNaoDerrubaAAvaliacao() {
        RegraAlerta quebrada = regraDeVariacao(ComparadorRegra.ABAIXO_DE, "-15", null, false);
        quebrada.setIndicador(null);

        RegraAlerta sadia = regraDeIngestao(TipoRegra.FALHA_INGESTAO, "0",
                fonte(StatusFonte.COM_FALHA, Instant.now(), "erro"));

        when(regraRepository.findByAtivaTrueOrderByNomeAsc()).thenReturn(List.of(quebrada, sadia));

        ResultadoAvaliacao resultado = avaliador.avaliarTodas();

        assertEquals(2, resultado.regrasAvaliadas());
        assertEquals(1, resultado.alertasNovos());
    }

    // ─── Montagem de cenários ───────────────────────────────────────────────

    private RegraAlerta regraDeVariacao(ComparadorRegra comparador, String limiar,
                                        Long populacaoMinima, boolean incluirPreliminares) {
        return RegraAlerta.builder()
                .codigo("queda")
                .nome("Queda abrupta")
                .tipo(TipoRegra.VARIACAO_PERCENTUAL)
                .indicador(indicador())
                .comparador(comparador)
                .limiar(new BigDecimal(limiar))
                .severidade(SeveridadeAlerta.ALTA)
                .usarPerCapita(false)
                .populacaoMinima(populacaoMinima)
                .incluirPreliminares(incluirPreliminares)
                .ativa(true)
                .criadoEm(Instant.now())
                .atualizadoEm(Instant.now())
                .build();
    }

    private RegraAlerta regraDeIngestao(TipoRegra tipo, String limiar, FonteDados fonte) {
        return RegraAlerta.builder()
                .codigo("ingestao")
                .nome("Saúde da ingestão")
                .tipo(tipo)
                .fonte(fonte)
                .comparador(ComparadorRegra.ACIMA_DE)
                .limiar(new BigDecimal(limiar))
                .severidade(SeveridadeAlerta.ALTA)
                .usarPerCapita(false)
                .incluirPreliminares(false)
                .ativa(true)
                .criadoEm(Instant.now())
                .atualizadoEm(Instant.now())
                .build();
    }

    private Indicador indicador() {
        return Indicador.builder()
                .codigo("pib-municipal")
                .nome("PIB municipal")
                .unidade("Mil Reais")
                .nivelTerritorial(NivelTerritorial.MUNICIPIO)
                .periodicidade("Anual")
                .admitePerCapita(true)
                .fonte(fonte(StatusFonte.ATIVA, Instant.now(), null))
                .criadoEm(Instant.now())
                .atualizadoEm(Instant.now())
                .build();
    }

    private FonteDados fonte(StatusFonte status, Instant ultimaSincronizacao, String erro) {
        return FonteDados.builder()
                .codigo("ibge-pib-municipal")
                .nome("PIB Municipal")
                .orgao("IBGE")
                .status(status)
                .frequenciaAtualizacao("Anual")
                .ultimaSincronizacao(ultimaSincronizacao)
                .ultimaMensagemErro(erro)
                .criadoEm(Instant.now())
                .atualizadoEm(Instant.now())
                .build();
    }

    private Localidade localidade(int codigo, String nome, Long populacao) {
        return Localidade.builder()
                .codigoIbge(codigo)
                .nome(nome)
                .tipo("MUNICIPIO")
                .siglaUf("SE")
                .populacao(populacao)
                .build();
    }

    private ValorIndicador valor(int localidade, String periodo, String valor,
                                 Long denominador, SituacaoValor situacao) {
        return ValorIndicador.builder()
                .codigoLocalidade(localidade)
                .periodo(periodo)
                .valor(new BigDecimal(valor))
                .denominadorPopulacional(denominador)
                .situacao(situacao)
                .atualizadoEm(Instant.now())
                .build();
    }

    /** Dois períodos consolidados de uma mesma localidade. */
    private void valoresDe(int localidade, String periodoA, String valorA,
                           String periodoB, String valorB) {
        Long populacao = localidade == ARACAJU ? 623_328L : 2_199L;
        when(valorRepository.findByIndicador(any())).thenReturn(List.of(
                valor(localidade, periodoA, valorA, populacao, SituacaoValor.CONSOLIDADO),
                valor(localidade, periodoB, valorB, populacao, SituacaoValor.CONSOLIDADO)));
    }
}
