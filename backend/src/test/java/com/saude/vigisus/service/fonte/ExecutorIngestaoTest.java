package com.saude.vigisus.service.fonte;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExecutorIngestaoTest {

    @Test
    @DisplayName("texto que cabe na coluna passa intacto")
    void cabe() {
        assertEquals("Exercícios 2024 e 2025", ExecutorIngestao.limitar("Exercícios 2024 e 2025", 60));
        assertNull(ExecutorIngestao.limitar(null, 60));
    }

    @Test
    @DisplayName("texto maior que a coluna é cortado, em vez de derrubar o registro do resultado")
    void corta() {
        String longo = "Exercícios 2024 e 2025 · 83 declarações não entregues · 0 consultas com falha";
        String cortado = ExecutorIngestao.limitar(longo, 60);
        assertEquals(60, cortado.length());
        assertTrue(cortado.endsWith("…"));
    }
}
