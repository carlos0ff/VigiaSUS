package com.saude.vigisus.service.indicador;

import com.saude.vigisus.client.cnes.CnesEstabelecimentosClient;
import com.saude.vigisus.client.cnes.CnesEstabelecimentosClient.Estabelecimento;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import com.saude.vigisus.repository.indicador.ValorIndicadorRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Testa a varredura e a contagem do CNES com um cliente dublê.
 *
 * <p>Cada cenário reproduz um comportamento observado na API real: o filtro
 * ignorado em silêncio, os estabelecimentos desabilitados, o código de
 * município de seis dígitos e o registro que escorrega entre páginas.</p>
 */
class EstabelecimentosCnesAdapterTest {

    private static final int SERGIPE = 28;
    private static final int HOSPITAL_GERAL = 5;

    private CnesEstabelecimentosClient client;
    private EstabelecimentosCnesAdapter adapter;

    @BeforeEach
    void preparar() {
        client = mock(CnesEstabelecimentosClient.class);
        adapter = new EstabelecimentosCnesAdapter(
                client,
                mock(IndicadorRepository.class),
                mock(ValorIndicadorRepository.class),
                mock(LocalidadeRepository.class),
                mock(GravadorValores.class),
                mock(CatalogoIndicadoresSeeder.class),
                2);
    }

    @Test
    @DisplayName("conta os ativos por município e para na página vazia")
    void contaAtivosPorMunicipio() {
        paginas(List.of(
                ativo("1", 280030), ativo("2", 280030), ativo("3", 280290)));

        var contagem = adapter.contar(Set.of(HOSPITAL_GERAL), List.of(uf(SERGIPE)));

        assertEquals(Map.of(280030, 2, 280290, 1), contagem.ativosPorMunicipio6());
        assertEquals(3, contagem.lidos());
    }

    @Test
    @DisplayName("descarta os estabelecimentos desabilitados")
    void descartaDesabilitados() {
        paginas(List.of(
                ativo("1", 280030),
                new Estabelecimento("2", 280030, SERGIPE, HOSPITAL_GERAL, true)));

        var contagem = adapter.contar(Set.of(HOSPITAL_GERAL), List.of(uf(SERGIPE)));

        assertEquals(Map.of(280030, 1), contagem.ativosPorMunicipio6());
        assertEquals(1, contagem.desabilitados());
    }

    @Test
    @DisplayName("aborta se a API devolver registro fora do filtro pedido")
    void abortaQuandoOFiltroEhIgnorado() {
        // É o que a API faz com parâmetro de nome errado: devolve o cadastro
        // inteiro, sem erro. Contar isso como hospital seria silencioso e errado.
        paginas(List.of(
                ativo("1", 280030),
                new Estabelecimento("2", 280030, SERGIPE, 22, false)));

        var erro = assertThrows(IllegalStateException.class,
                () -> adapter.contar(Set.of(HOSPITAL_GERAL), List.of(uf(SERGIPE))));
        assertTrue(erro.getMessage().contains("fora do filtro"));
    }

    @Test
    @DisplayName("aborta tudo se uma página falhar, em vez de contar parcialmente")
    void falhaDePaginaAbortaAVarredura() {
        when(client.pagina(eq(HOSPITAL_GERAL), eq(SERGIPE), eq(0)))
                .thenReturn(List.of(ativo("1", 280030)));
        when(client.pagina(eq(HOSPITAL_GERAL), eq(SERGIPE), eq(20)))
                .thenThrow(new IllegalStateException("Página do CNES falhou após 4 tentativas"));

        assertThrows(IllegalStateException.class,
                () -> adapter.contar(Set.of(HOSPITAL_GERAL), List.of(uf(SERGIPE))));
    }

    @Test
    @DisplayName("um código CNES repetido entre páginas conta uma vez")
    void deduplicaEntrePaginas() {
        when(client.pagina(eq(HOSPITAL_GERAL), eq(SERGIPE), eq(0)))
                .thenReturn(List.of(ativo("1", 280030), ativo("2", 280030)));
        when(client.pagina(eq(HOSPITAL_GERAL), eq(SERGIPE), eq(20)))
                .thenReturn(List.of(ativo("2", 280030), ativo("3", 280030)));
        when(client.pagina(eq(HOSPITAL_GERAL), eq(SERGIPE), eq(40)))
                .thenReturn(List.of());

        var contagem = adapter.contar(Set.of(HOSPITAL_GERAL), List.of(uf(SERGIPE)));

        assertEquals(Map.of(280030, 3), contagem.ativosPorMunicipio6());
    }

    @Test
    @DisplayName("converte o código de 6 dígitos no de 7 do IBGE")
    void mapeiaSeisParaSeteDigitos() {
        var contagem = new EstabelecimentosCnesAdapter.Contagem(
                Map.of(280030, 4, 999999, 2), 6, 0);

        Map<Integer, Integer> porMunicipio = adapter.mapearParaIbge(
                contagem,
                List.of(municipio(2800308, "Aracaju")),
                Indicador.builder().codigo("hospitais").build());

        assertEquals(Map.of(2800308, 4), porMunicipio,
                "município sem correspondência é descartado, não atribuído a outro");
    }

    @Test
    @DisplayName("recusa gravar quando o total cai a menos da metade")
    void detectaQuedaSuspeita() {
        assertTrue(EstabelecimentosCnesAdapter.quedaSuspeita(8_400, 4_000));
        assertFalse(EstabelecimentosCnesAdapter.quedaSuspeita(8_400, 8_350));
        assertFalse(EstabelecimentosCnesAdapter.quedaSuspeita(0, 8_400),
                "primeira execução não tem base de comparação");
    }

    // ─── Montagem de cenários ───────────────────────────────────────────────

    /** Uma página com os registros dados, seguida de página vazia. */
    private void paginas(List<Estabelecimento> primeira) {
        when(client.pagina(eq(HOSPITAL_GERAL), eq(SERGIPE), eq(0))).thenReturn(primeira);
        when(client.pagina(eq(HOSPITAL_GERAL), eq(SERGIPE), eq(20))).thenReturn(List.of());
    }

    private Estabelecimento ativo(String cnes, int municipio6) {
        return new Estabelecimento(cnes, municipio6, SERGIPE, HOSPITAL_GERAL, false);
    }

    private Localidade uf(int codigo) {
        return Localidade.builder().codigoIbge(codigo).nome("Sergipe").tipo("UF").siglaUf("SE").build();
    }

    private Localidade municipio(int codigo, String nome) {
        return Localidade.builder().codigoIbge(codigo).nome(nome).tipo("MUNICIPIO").siglaUf("SE").build();
    }
}
