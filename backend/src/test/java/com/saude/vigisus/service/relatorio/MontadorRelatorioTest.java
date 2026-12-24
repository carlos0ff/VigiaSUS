package com.saude.vigisus.service.relatorio;

import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.fonte.StatusFonte;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.NivelTerritorial;
import com.saude.vigisus.domain.indicador.SituacaoValor;
import com.saude.vigisus.domain.indicador.ValorIndicador;
import com.saude.vigisus.domain.relatorio.Relatorio;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.ValorIndicadorRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Testa a montagem do relatório, com foco nas limitações apuradas.
 *
 * <p>As ressalvas são a parte do relatório que impede leitura equivocada. Uma
 * que deixe de aparecer quando se aplica é pior que a ausência de ressalvas:
 * o documento passa a afirmar implicitamente que não há o que ressalvar.</p>
 */
class MontadorRelatorioTest {

    private ValorIndicadorRepository valorRepository;
    private LocalidadeRepository localidadeRepository;
    private MontadorRelatorio montador;

    private static final int ARACAJU = 2800308;

    @BeforeEach
    void preparar() {
        valorRepository = mock(ValorIndicadorRepository.class);
        localidadeRepository = mock(LocalidadeRepository.class);

        when(localidadeRepository.findAllById(any()))
                .thenReturn(List.of(localidade(ARACAJU, "Aracaju", 623_328L)));
        when(localidadeRepository.findById(anyInt())).thenReturn(Optional.empty());
        when(localidadeRepository.findByTipoOrderByNomeAsc("UF"))
                .thenReturn(List.of(Localidade.builder()
                        .codigoIbge(28).nome("Sergipe").tipo("UF").siglaUf("SE").build()));
        when(valorRepository.periodosDisponiveis(any()))
                .thenReturn(List.of("2018", "2019", "2020", "2021", "2022", "2023"));

        montador = new MontadorRelatorio(valorRepository, localidadeRepository);
    }

    @Test
    @DisplayName("monta o relatório com procedência e recorte legíveis")
    void montaProcedenciaERecorte() {
        valores(List.of(valor("2023", "22291877", 623_328L, SituacaoValor.CONSOLIDADO)), 1);

        RelatorioGerado gerado = montador.montar(relatorio(true, "SE", "2021", "2023"));

        assertEquals("PIB Municipal", gerado.procedencia().fonteNome());
        assertEquals("IBGE", gerado.procedencia().fonteOrgao());
        assertEquals("2018 a 2023", gerado.procedencia().periodosCobertos());
        assertEquals("Sergipe (SE)", gerado.recorte().territorio());
        assertEquals("2021 a 2023", gerado.recorte().periodo());
        assertEquals("Por habitante", gerado.recorte().baseDeCalculo());
        assertEquals("Mil Reais por habitante", gerado.unidade());
        assertTrue(gerado.perCapita());
    }

    @Test
    @DisplayName("cai para valor bruto quando o indicador não admite per capita")
    void indicadorSemPerCapitaCaiParaBruto() {
        valores(List.of(valor("2023", "1000", 500L, SituacaoValor.CONSOLIDADO)), 1);

        Relatorio relatorio = relatorio(true, null, null, null);
        relatorio.getIndicador().setAdmitePerCapita(false);

        RelatorioGerado gerado = montador.montar(relatorio);

        assertFalse(gerado.perCapita());
        assertEquals("Valor bruto", gerado.recorte().baseDeCalculo());
        assertTrue(contem(gerado, "não admite a divisão pela população"),
                "o relatório precisa dizer que ignorou o pedido de taxa");
    }

    @Test
    @DisplayName("avisa quantos valores são preliminares")
    void contaValoresPreliminares() {
        valores(List.of(
                valor("2023", "100", 1000L, SituacaoValor.PRELIMINAR),
                valor("2022", "200", 1000L, SituacaoValor.CONSOLIDADO),
                valor("2021", "300", 1000L, SituacaoValor.PRELIMINAR)), 3);

        RelatorioGerado gerado = montador.montar(relatorio(false, null, null, null));

        assertTrue(contem(gerado, "2 dos 3 valores são preliminares"),
                "limitações: " + gerado.limitacoes());
    }

    @Test
    @DisplayName("avisa quando a última ingestão da fonte falhou")
    void avisaIngestaoQuebrada() {
        valores(List.of(valor("2023", "100", 1000L, SituacaoValor.CONSOLIDADO)), 1);

        Relatorio relatorio = relatorio(false, null, null, null);
        relatorio.getIndicador().getFonte().setStatus(StatusFonte.COM_FALHA);

        RelatorioGerado gerado = montador.montar(relatorio);

        assertTrue(contem(gerado, "falhou"), "limitações: " + gerado.limitacoes());
        assertTrue(contem(gerado, "importação bem-sucedida anterior"));
    }

    @Test
    @DisplayName("conta as linhas que ficaram sem taxa por falta de denominador")
    void contaLinhasSemDenominador() {
        valores(List.of(
                valor("2023", "100", 1000L, SituacaoValor.CONSOLIDADO),
                valor("2022", "200", null, SituacaoValor.CONSOLIDADO)), 2);

        RelatorioGerado gerado = montador.montar(relatorio(true, null, null, null));

        assertTrue(contem(gerado, "1 das 2 linhas ficaram sem taxa"),
                "limitações: " + gerado.limitacoes());
    }

    @Test
    @DisplayName("explica que a taxa usa a população da ingestão")
    void explicaODenominadorUsado() {
        valores(List.of(valor("2023", "100", 1000L, SituacaoValor.CONSOLIDADO)), 1);

        RelatorioGerado gerado = montador.montar(relatorio(true, null, null, null));

        assertTrue(contem(gerado, "população capturada na ingestão"));
    }

    @Test
    @DisplayName("avisa quando o recorte extrapola a série importada")
    void avisaRecorteForaDaCobertura() {
        valores(List.of(valor("2023", "100", 1000L, SituacaoValor.CONSOLIDADO)), 1);

        RelatorioGerado gerado = montador.montar(relatorio(false, null, "2010", "2030"));

        assertTrue(contem(gerado, "começa em 2010, mas a série importada começa em 2018"),
                "limitações: " + gerado.limitacoes());
        assertTrue(contem(gerado, "vai até 2030, mas a série importada termina em 2023"));
    }

    @Test
    @DisplayName("declara o truncamento quando o recorte excede o teto de linhas")
    void declaraTruncamento() {
        valores(List.of(valor("2023", "100", 1000L, SituacaoValor.CONSOLIDADO)), 90_000);

        RelatorioGerado gerado = montador.montar(relatorio(false, null, null, null));

        assertTrue(gerado.truncado());
        assertEquals(90_000, gerado.totalDisponivel());
        assertTrue(contem(gerado, "90000 linhas, das quais 1 foram incluídas"),
                "limitações: " + gerado.limitacoes());
    }

    @Test
    @DisplayName("relatório sem resultado explica o vazio em vez de sair em branco")
    void recorteVazioExplicaOMotivo() {
        valores(List.of(), 0);

        RelatorioGerado gerado = montador.montar(relatorio(false, "SE", "2021", "2023"));

        assertEquals(1, gerado.limitacoes().size());
        assertTrue(contem(gerado, "não retornou nenhum valor"));
        assertEquals(0, gerado.estatisticas().linhas());
    }

    @Test
    @DisplayName("sem ressalvas aplicáveis, a lista traz só a data de sincronização")
    void serieLimpaNaoInventaRessalva() {
        valores(List.of(valor("2023", "100", 1000L, SituacaoValor.CONSOLIDADO)), 1);

        RelatorioGerado gerado = montador.montar(relatorio(false, null, null, null));

        assertEquals(1, gerado.limitacoes().size(), "limitações: " + gerado.limitacoes());
        assertTrue(contem(gerado, "última sincronização da fonte"));
    }

    @Test
    @DisplayName("as estatísticas descrevem a base efetivamente apresentada")
    void estatisticasSeguemABase() {
        valores(List.of(
                valor("2023", "1000", 100L, SituacaoValor.CONSOLIDADO),
                valor("2022", "2000", 100L, SituacaoValor.CONSOLIDADO)), 2);

        RelatorioGerado bruto = montador.montar(relatorio(false, null, null, null));
        assertEquals(0, new BigDecimal("1000").compareTo(bruto.estatisticas().menorValor()));
        assertEquals(0, new BigDecimal("2000").compareTo(bruto.estatisticas().maiorValor()));

        RelatorioGerado taxa = montador.montar(relatorio(true, null, null, null));
        assertEquals(0, new BigDecimal("10").compareTo(taxa.estatisticas().menorValor()));
        assertEquals(0, new BigDecimal("20").compareTo(taxa.estatisticas().maiorValor()));
        assertTrue(taxa.estatisticas().rotuloDaMedia().contains("sem ponderação"),
                "a média precisa dizer que não é ponderada por população");
    }

    // ─── Montagem de cenários ───────────────────────────────────────────────

    private void valores(List<ValorIndicador> valores, long total) {
        Page<ValorIndicador> pagina = new PageImpl<>(valores, Pageable.unpaged(), total);
        when(valorRepository.buscar(any(), any(), any(), any(), any(), any(PageRequest.class)))
                .thenReturn(pagina);
    }

    private boolean contem(RelatorioGerado gerado, String trecho) {
        return gerado.limitacoes().stream().anyMatch(l -> l.contains(trecho));
    }

    private Relatorio relatorio(boolean perCapita, String uf, String inicio, String fim) {
        return Relatorio.builder()
                .codigo("pib-sergipe")
                .titulo("PIB de Sergipe")
                .indicador(indicador())
                .siglaUf(uf)
                .periodoInicio(inicio)
                .periodoFim(fim)
                .usarPerCapita(perCapita)
                .criadoEm(Instant.now())
                .atualizadoEm(Instant.now())
                .build();
    }

    private Indicador indicador() {
        return Indicador.builder()
                .codigo("pib-municipal")
                .nome("PIB municipal a preços correntes")
                .unidade("Mil Reais")
                .nivelTerritorial(NivelTerritorial.MUNICIPIO)
                .periodicidade("Anual")
                .metodologia("Sistema de Contas Regionais do IBGE.")
                .admitePerCapita(true)
                .fonte(FonteDados.builder()
                        .codigo("ibge-pib-municipal")
                        .nome("PIB Municipal")
                        .orgao("IBGE")
                        .status(StatusFonte.ATIVA)
                        .urlOrigem("https://servicodados.ibge.gov.br/api/docs")
                        .frequenciaAtualizacao("Anual")
                        .ultimaSincronizacao(Instant.parse("2026-10-26T16:41:00Z"))
                        .criadoEm(Instant.now())
                        .atualizadoEm(Instant.now())
                        .build())
                .criadoEm(Instant.now())
                .atualizadoEm(Instant.now())
                .build();
    }

    private ValorIndicador valor(String periodo, String valor, Long denominador,
                                 SituacaoValor situacao) {
        return ValorIndicador.builder()
                .codigoLocalidade(ARACAJU)
                .periodo(periodo)
                .valor(new BigDecimal(valor))
                .denominadorPopulacional(denominador)
                .situacao(situacao)
                .atualizadoEm(Instant.now())
                .build();
    }

    private Localidade localidade(int codigo, String nome, Long populacao) {
        return Localidade.builder()
                .codigoIbge(codigo).nome(nome).tipo("MUNICIPIO")
                .siglaUf("SE").populacao(populacao).build();
    }
}
