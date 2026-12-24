package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import com.saude.vigisus.service.fonte.ConsultasPublicasAdapter.Consulta;
import com.saude.vigisus.service.fonte.ConsultasPublicasAdapter.Resposta;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ConsultasPublicasAdapterTest {

    private final ObjectMapper mapper = new ObjectMapper();

    /** Guarda o que seria gravado, sem banco. */
    static class StoreFalso extends RegistroFonteStore {
        String periodo, origem;
        byte[] original;
        List<JsonNode> linhas;
        List<String> chaves;

        StoreFalso() {
            super(null, new ObjectMapper());
        }

        @Override
        public long salvar(String fonte, String periodo, long execucao, String origem, String hash, byte[] original,
                           List<JsonNode> rows, List<String> keys) {
            this.periodo = periodo;
            this.origem = origem;
            this.original = original;
            this.linhas = rows;
            this.chaves = keys;
            return rows.size();
        }
    }

    private static Resposta ok(String json) {
        return new Resposta(200, json.getBytes(StandardCharsets.UTF_8));
    }

    private static ContextoIngestao contexto() {
        SincronizacaoFonte s = new SincronizacaoFonte();
        s.setId(7L);
        return new ContextoIngestao(s);
    }

    private Consulta olinda(String rotulo, List<String> uris, List<String> ids) {
        return new Consulta(rotulo, () -> uris.stream().map(URI::create).toList(), "value", ids, List.of("AnoMes"),
                Map.of("conjunto", "teste"), 5);
    }

    @Test
    @DisplayName("período mais recente vazio cai no anterior; o original e o SHA de cada resposta ficam no envelope")
    void candidatos() throws Exception {
        Map<String, Resposta> respostas = Map.of(
                "https://x/202610", ok("{\"value\":[]}"),
                "https://x/202609", ok("{\"value\":[{\"AnoMes\":202609,\"VALOR\":1.5}]}"));
        StoreFalso store = new StoreFalso();
        var adapter = new ConsultasPublicasAdapter("bcb-teste",
                List.of(olinda("pix", List.of("https://x/202610", "https://x/202609"), List.of("AnoMes"))),
                () -> "2026", store, mapper, (uri, s) -> respostas.get(uri.toString()));

        ResultadoSincronizacao r = adapter.sincronizar(contexto());

        assertEquals(1, r.registrosLidos());
        assertEquals("https://x/202609", store.origem);
        assertEquals("pix", store.linhas.get(0).get("_consulta").asText());
        assertEquals("teste", store.linhas.get(0).get("conjunto").asText());
        JsonNode envelope = mapper.readTree(store.original);
        assertEquals("https://x/202609", envelope.get(0).get("url").asText());
        assertEquals(JsonPublicoAdapter.hash("{\"value\":[{\"AnoMes\":202609,\"VALOR\":1.5}]}".getBytes(StandardCharsets.UTF_8)),
                envelope.get(0).get("sha256").asText());
    }

    @Test
    @DisplayName("linhas com o mesmo identificador ficam separadas, com número de ocorrência, e nada é somado")
    void repetidas() throws Exception {
        StoreFalso store = new StoreFalso();
        var adapter = new ConsultasPublicasAdapter("bcb-teste",
                List.of(olinda("pix", List.of("https://x/1"), List.of("AnoMes"))), () -> "2026", store, mapper,
                (uri, s) -> ok("{\"value\":[{\"AnoMes\":1,\"VALOR\":2},{\"AnoMes\":1,\"VALOR\":3}]}"));

        adapter.sincronizar(contexto());

        assertEquals(2, store.linhas.size());
        assertEquals(2, new HashSet<>(store.chaves).size());
        assertEquals(2, store.linhas.get(1).get("_ocorrencia").asInt());
        assertEquals(3, store.linhas.get(1).get("VALOR").asInt());
    }

    @Test
    @DisplayName("erro do servidor interrompe a coleta em vez de cair num período antigo")
    void erroDoServidor() {
        var adapter = new ConsultasPublicasAdapter("bcb-teste",
                List.of(olinda("pix", List.of("https://x/1", "https://x/2"), List.of("AnoMes"))), () -> "2026",
                new StoreFalso(), mapper, (uri, s) -> new Resposta(503, new byte[0]));
        Exception e = assertThrows(IllegalStateException.class, () -> adapter.sincronizar(contexto()));
        assertTrue(e.getMessage().contains("503"));
    }

    @Test
    @DisplayName("nenhum período com dados: falha explícita, nada gravado")
    void semDados() {
        StoreFalso store = new StoreFalso();
        var adapter = new ConsultasPublicasAdapter("bcb-teste",
                List.of(olinda("pix", List.of("https://x/1"), List.of("AnoMes"))), () -> "2026", store, mapper,
                (uri, s) -> new Resposta(204, new byte[0]));
        assertThrows(IllegalStateException.class, () -> adapter.sincronizar(contexto()));
        assertNull(store.linhas);
    }

    @Test
    @DisplayName("campo obrigatório ausente recusa a resposta")
    void obrigatorio() {
        var adapter = new ConsultasPublicasAdapter("bcb-teste",
                List.of(olinda("pix", List.of("https://x/1"), List.of("AnoMes"))), () -> "2026", new StoreFalso(), mapper,
                (uri, s) -> ok("{\"value\":[{\"VALOR\":2}]}"));
        assertThrows(IllegalStateException.class, () -> adapter.sincronizar(contexto()));
    }

    @Test
    @DisplayName("série do SGS: lista na raiz, código, nome e unidade em cada linha")
    void serieSgs() throws Exception {
        StoreFalso store = new StoreFalso();
        Consulta serie = FontesBcbConfig.serie(1788, "Base", "R$ mil", "Mensal");
        assertTrue(serie.candidatas().get().get(0).toString().contains("bcdata.sgs.1788/dados?formato=json&dataInicial=01/01/"));
        var adapter = new ConsultasPublicasAdapter("bcb-base-monetaria", List.of(serie), () -> "2026", store, mapper,
                (uri, s) -> ok("[{\"data\":\"01/09/2026\",\"valor\":\"434922566\"}]"));
        adapter.sincronizar(contexto());
        JsonNode linha = store.linhas.get(0);
        assertEquals("1788", linha.get("serie").asText());
        assertEquals("R$ mil", linha.get("unidade").asText());
        assertEquals("434922566", linha.get("valor").asText());
    }

    @Test
    @DisplayName("Olinda: parâmetro entre aspas para texto e sem aspas para número")
    void enderecosOlinda() {
        assertTrue(FontesBcbConfig.olinda("Pix_DadosAbertos", "ChavesPix", "Data", "2026-09-30", true).toString()
                .contains("ChavesPix(Data=@Data)?@Data=%272026-09-30%27&$format=json"));
        assertTrue(FontesBcbConfig.olinda("IFDATA", "IfDataCadastro", "AnoMes", "202606", false).toString()
                .contains("@AnoMes=202606&"));
        assertTrue(FontesBcbConfig.trimestresRecentes(2).stream().allMatch(t -> t.getMonthValue() % 3 == 0));
    }
}
