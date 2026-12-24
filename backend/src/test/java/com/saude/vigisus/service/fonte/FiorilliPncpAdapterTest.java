package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.LocalDate;

class FiorilliPncpAdapterTest {
    final ObjectMapper mapper=new ObjectMapper();
    final FiorilliPncpAdapter adapter=new FiorilliPncpAdapter(mock(RegistroFonteStore.class),mapper,7);
    @Test void cobreBrasilSemFiltroDeMunicipioOrgaoOuUf() {
        String query=adapter.uri(LocalDate.of(2026,11,10),LocalDate.of(2026,11,16),1).getQuery();
        assertEquals("dataInicial=20261110&dataFinal=20261116&pagina=1&tamanhoPagina=500",query);
    }
    @Test void guardaSomentePublicacoesDaFiorilli() throws Exception {
        var page=mapper.readTree("""
            {"totalPaginas":1,"data":[
              {"usuarioNome":"Compras.gov.br","numeroControlePNCP":"A"},
              {"usuarioNome":"Fiorilli Software","numeroControlePNCP":"B","unidadeOrgao":{"ufSigla":"RS"}},
              {"usuarioNome":"Fiorilli Software","numeroControlePNCP":"C","unidadeOrgao":{"ufSigla":"AM"}},
              {"usuarioNome":"Outro sistema","objetoContrato":"Serviço Fiorilli","numeroControlePNCP":"D"}]}
            """);
        var rows=adapter.selecionar(page);
        assertEquals(2,rows.size());
        assertEquals("B",rows.get(0).path("numeroControlePNCP").asText());
        assertEquals("AM",rows.get(1).path("unidadeOrgao").path("ufSigla").asText());
    }
    @Test void rejeitaRespostaSemPaginacaoOuSemPublicador() throws Exception {
        assertThrows(IllegalStateException.class,()->adapter.selecionar(mapper.readTree("{}")));
        assertThrows(IllegalStateException.class,()->adapter.selecionar(mapper.readTree("{\"totalPaginas\":1,\"data\":[{}]}")));
    }
}
