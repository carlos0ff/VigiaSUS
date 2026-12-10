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

    @Test
    @DisplayName("sem conta no parâmetro, vale a função saúde inteira")
    void chavePadraoEhSaude() {
        assertEquals("DCA-Anexo I-E#10 - Saúde|Despesas Pagas",
                DespesaSaudeSiconfiAdapter.chaveDe("coluna=Despesas Pagas", "x"));
    }

    @Test
    @DisplayName("lê conta e coluna do parâmetro de origem")
    void chaveComConta() {
        assertEquals("DCA-Anexo I-E#Despesas Exceto Intraorçamentárias|Despesas Pagas",
                DespesaSaudeSiconfiAdapter.chaveDe("conta=Despesas Exceto Intraorçamentárias|coluna=Despesas Pagas", "x"));
    }

    @Test
    @DisplayName("parâmetro sem coluna é recusado")
    void semColuna() {
        assertThrows(IllegalStateException.class,
                () -> DespesaSaudeSiconfiAdapter.chaveDe("conta=10 - Saúde", "x"));
    }

    @Test
    @DisplayName("lê o anexo de receitas pelo código da conta")
    void chaveComAnexo() {
        assertEquals("DCA-Anexo I-C#RO1.7.1.3.00.0.0|Receitas Brutas Realizadas",
                DespesaSaudeSiconfiAdapter.chaveDe(
                        "anexo=DCA-Anexo I-C|conta=RO1.7.1.3.00.0.0|coluna=Receitas Brutas Realizadas", "x"));
    }
}
