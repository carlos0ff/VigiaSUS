package com.saude.vigisus.service.fonte;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Testa a decisão de vencimento do agendador, sem subir o contexto.
 */
class AgendadorIngestaoTest {

    private static final Instant AGORA = Instant.parse("2026-11-02T06:00:00Z");

    @Test
    @DisplayName("reconhece a frequência com ou sem acento")
    void reconheceComOuSemAcento() {
        assertEquals(1, AgendadorIngestao.diasDe("Diária").getAsInt());
        assertEquals(1, AgendadorIngestao.diasDe("diaria").getAsInt());
        assertEquals(30, AgendadorIngestao.diasDe("Mensal").getAsInt());
        assertEquals(365, AgendadorIngestao.diasDe(" Anual ").getAsInt());
    }

    @Test
    @DisplayName("frequência sem prazo definido fica fora do agendamento")
    void frequenciaSemPrazoNaoAgenda() {
        assertTrue(AgendadorIngestao.diasDe("Variável").isEmpty());
        assertTrue(AgendadorIngestao.diasDe("Eventual").isEmpty());
        assertTrue(AgendadorIngestao.diasDe(null).isEmpty());

        assertFalse(AgendadorIngestao.estaVencida("Variável", null, AGORA),
                "fonte sem cadência não pode ser disparada só por nunca ter sincronizado");
    }

    @Test
    @DisplayName("fonte nunca sincronizada está vencida")
    void nuncaSincronizadaEstaVencida() {
        assertTrue(AgendadorIngestao.estaVencida("Mensal", null, AGORA));
    }

    @Test
    @DisplayName("fonte mensal vence exatamente aos 30 dias")
    void venceNoLimite() {
        assertFalse(AgendadorIngestao.estaVencida("Mensal",
                AGORA.minus(29, ChronoUnit.DAYS), AGORA));
        assertTrue(AgendadorIngestao.estaVencida("Mensal",
                AGORA.minus(30, ChronoUnit.DAYS), AGORA));
        assertTrue(AgendadorIngestao.estaVencida("Mensal",
                AGORA.minus(31, ChronoUnit.DAYS), AGORA));
    }

    @Test
    @DisplayName("fonte anual sincronizada há dez dias não é disparada")
    void anualRecenteNaoDispara() {
        assertFalse(AgendadorIngestao.estaVencida("Anual",
                AGORA.minus(10, ChronoUnit.DAYS), AGORA));
    }
}
