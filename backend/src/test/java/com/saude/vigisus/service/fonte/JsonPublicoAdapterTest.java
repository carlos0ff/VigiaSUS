package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JsonPublicoAdapterTest {
    private final RegistroFonteStore store=mock(RegistroFonteStore.class);
    private JsonPublicoAdapter adapter() {
        return new JsonPublicoAdapter("cegep-contratos",()->URI.create("https://example.test"),()->"2025",
            List.of("EMPRESA","CODIGO"),List.of("EMPRESA","CODIGO","ANO"),store,new ObjectMapper());
    }
    private byte[] bytes(String data) { return data.getBytes(StandardCharsets.UTF_8); }
    @Test void rejeitaHtmlObjetoErroENullSemGravar() {
        for(String raw:List.of("<html>erro</html>","{\"erro\":\"indisponível\"}","null","[1]"))
            assertThrows(Exception.class,()->adapter().validar(bytes(raw)));
        verifyNoInteractions(store);
    }
    @Test void validaIdentidadeEConservaCamposOriginais() throws Exception {
        var a=adapter();
        var rows=a.validar(bytes("[{\"EMPRESA\":\"6\",\"CODIGO\":\"8492/25\",\"ANO\":\"2025\",\"VALCON\":\"9425,4\"}]"));
        assertEquals("9425,4",rows.get(0).get("VALCON").asText());
        assertEquals(a.chaves(rows,"2025"),a.chaves(rows,"2025"));
        assertNotEquals(a.chaves(rows,"2025"),a.chaves(rows,"2026"));
        var outra=a.validar(bytes("[{\"EMPRESA\":\"7\",\"CODIGO\":\"8492/25\",\"ANO\":\"2025\"}]"));
        assertNotEquals(a.chaves(rows,"2025"),a.chaves(outra,"2025"));
        assertThrows(IllegalStateException.class,()->a.chaves(List.of(rows.get(0),rows.get(0)),"2025"));
        assertThrows(IllegalStateException.class,()->a.validar(bytes("[{\"CODIGO\":\"1\"}]")));
    }
    @Test void listaVaziaEhValidaSemFabricarRegistros() throws Exception {
        assertTrue(adapter().validar(bytes("[]")).isEmpty());
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",JsonPublicoAdapter.hash(bytes("")));
    }
    @Test void licitacoesComMesmoNumeroMantemIdentificadoresInternosDistintos() throws Exception {
        var a=new JsonPublicoAdapter("cegep-licitacoes",()->URI.create("https://example.test"),()->"2025",
            List.of("EMPRESA","NLICITACAO"),List.of("EMPRESA","NLICITACAO","ANO"),store,new ObjectMapper());
        var rows=a.validar(bytes("[{\"EMPRESA\":\"8\",\"NLICITACAO\":\"1\",\"NUMERO\":\"20\",\"ANO\":\"25\"},"
            +"{\"EMPRESA\":\"8\",\"NLICITACAO\":\"2\",\"NUMERO\":\"20\",\"ANO\":\"25\"}]"));
        var keys=a.chaves(rows,"2025");
        assertNotEquals(keys.get(0),keys.get(1));
    }
}
