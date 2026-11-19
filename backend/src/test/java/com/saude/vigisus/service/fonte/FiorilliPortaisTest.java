package com.saude.vigisus.service.fonte;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import java.util.HashSet;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class FiorilliPortaisTest {
    @Test void incluiTodoDiretorioSemTreinamentoEConsolidaMesmoServidor() {
        var portais=FiorilliPortais.carregar();
        assertTrue(portais.size()>=29);
        var ids=new HashSet<String>();
        for(var portal:portais) {
            assertFalse(portal.nome().equals("Treinamento"));
            for(String tipo:List.of("contratos","licitacoes")) {
                assertTrue(ids.add(portal.codigo(tipo)));
                assertTrue(portal.codigo(tipo).length()<=60);
            }
        }
        var goiana=portais.stream().filter(p->p.id().equals("goiana")).findFirst().orElseThrow();
        assertEquals(2,goiana.entidades().size());
        assertEquals("cegep-contratos",goiana.codigo("contratos"));
    }
    @Test void cadaPortalTemOrigemPropriaEParametroConsolidado() {
        var portais=FiorilliPortais.carregar();
        assertEquals(portais.size(),portais.stream().map(p->p.consulta("contratos",2025)).distinct().count());
        var uri=portais.get(0).consulta("licitacoes",2026);
        assertTrue(uri.getQuery().contains("Ano=2026"));
        assertTrue(uri.getQuery().contains("MostraDadosConsolidado=True"));
        assertThrows(IllegalArgumentException.class,()->portais.get(0).consulta("senha",2025));
    }
    @Test void aceitaAnoOmitidoSemInventarCampoOriginal() throws Exception {
        var adapter=new JsonPublicoAdapter("fonte",()->java.net.URI.create("https://example.test"),()->"2025",
            List.of("EMPRESA","CODIGO"),List.of("EMPRESA","CODIGO"),
            org.mockito.Mockito.mock(RegistroFonteStore.class),new com.fasterxml.jackson.databind.ObjectMapper());
        var rows=adapter.validar("[{\"EMPRESA\":\"1\",\"CODIGO\":\"1/25\"}]".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(1,rows.size());
        assertFalse(rows.get(0).has("ANO"));
        assertEquals(1,adapter.chaves(rows,"2025").size());
    }
    @Test void registraDoisAdaptadoresPorPortal() {
        var factory=new DefaultListableBeanFactory();
        var registrar=new FiorilliFontesRegistrar();
        registrar.postProcessBeanDefinitionRegistry(factory);
        assertEquals(FiorilliPortais.carregar().size()*2,factory.getBeanDefinitionCount());
    }
}
