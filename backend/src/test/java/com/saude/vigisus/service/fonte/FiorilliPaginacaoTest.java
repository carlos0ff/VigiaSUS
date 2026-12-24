package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.io.ByteArrayInputStream;
import java.util.HashSet;
import java.util.zip.ZipInputStream;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FiorilliPaginacaoTest {
    @Test void coletaTodasPaginasEPreservaOriginaisEmArquivoVerificavel() throws Exception {
        var store=mock(RegistroFonteStore.class);
        var adapter=new FiorilliPncpAdapter(store,new ObjectMapper(),7) {
            @Override byte[] consultar(URI uri) {
                String pagina=uri.getQuery().replaceAll(".*&pagina=(\\d+)&.*","$1");
                return ("{\"totalPaginas\":3,\"data\":[{\"usuarioNome\":\"Fiorilli Software\",\"numeroControlePNCP\":\"ID-"+pagina+"\"}]}").getBytes(StandardCharsets.UTF_8);
            }
        };
        var resultado=adapter.sincronizar(new ContextoIngestao(SincronizacaoFonte.builder().id(99L).build()));
        assertEquals(3,resultado.registrosLidos());
        var original=ArgumentCaptor.forClass(byte[].class);
        verify(store).salvar(eq(FiorilliPncpAdapter.CODIGO),anyString(),eq(99L),anyString(),anyString(),original.capture(),argThat(rows->rows.size()==3),argThat(keys->new HashSet<>(keys).size()==3));
        var arquivos=new HashSet<String>();
        try(var zip=new ZipInputStream(new ByteArrayInputStream(original.getValue()))) {
            for(var entry=zip.getNextEntry();entry!=null;entry=zip.getNextEntry()) arquivos.add(entry.getName());
        }
        assertEquals(java.util.Set.of("pagina-1.json","pagina-2.json","pagina-3.json","manifesto.json"),arquivos);
    }
    @Test void naoGravaSeUmaPaginaFalhar() {
        var store=mock(RegistroFonteStore.class);
        var adapter=new FiorilliPncpAdapter(store,new ObjectMapper(),7) {
            @Override byte[] consultar(URI uri) {
                if(uri.getQuery().contains("&pagina=2&")) throw new IllegalStateException("Fonte indisponível");
                return "{\"totalPaginas\":3,\"data\":[{\"usuarioNome\":\"Fiorilli Software\",\"numeroControlePNCP\":\"A\"}]}".getBytes(StandardCharsets.UTF_8);
            }
        };
        assertThrows(Exception.class,()->adapter.sincronizar(new ContextoIngestao(SincronizacaoFonte.builder().id(99L).build())));
        verifyNoInteractions(store);
    }
}
