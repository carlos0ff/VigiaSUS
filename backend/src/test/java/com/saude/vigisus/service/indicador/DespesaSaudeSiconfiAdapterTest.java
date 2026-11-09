package com.saude.vigisus.service.indicador;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Testa o limite de falhas da ingestão do SICONFI.
 *
 * <p>Como município sem declaração nunca vira zero, uma falha isolada só deixa
 * aquele município sem atualização. O limite separa esse caso do de uma API
 * fora do ar, em que a rodada inteira precisa ser abortada.</p>
 */
class DespesaSaudeSiconfiAdapterTest {

    @Test
    @DisplayName("tolera falhas isoladas")
    void toleraFalhasIsoladas() {
        assertFalse(DespesaSaudeSiconfiAdapter.excedeFalhas(50, 11_140));
    }

    @Test
    @DisplayName("aborta quando mais de 5% das consultas falham")
    void abortaComApiForaDoAr() {
        assertTrue(DespesaSaudeSiconfiAdapter.excedeFalhas(600, 11_140));
        assertTrue(DespesaSaudeSiconfiAdapter.excedeFalhas(11_140, 11_140));
    }

    @Test
    @DisplayName("sem consultas não há o que abortar")
    void semConsultas() {
        assertFalse(DespesaSaudeSiconfiAdapter.excedeFalhas(0, 0));
    }
}
