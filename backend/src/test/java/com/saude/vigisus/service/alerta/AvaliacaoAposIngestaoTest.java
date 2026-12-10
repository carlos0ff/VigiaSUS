package com.saude.vigisus.service.alerta;

import com.saude.vigisus.service.fonte.IngestaoConcluida;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.*;

/**
 * Testa a decisão de reavaliar as regras depois de uma ingestão.
 */
class AvaliacaoAposIngestaoTest {

    @Test
    @DisplayName("reavalia as regras quando a ingestão trouxe dado novo")
    void reavaliaComDadoNovo() {
        AvaliadorRegras avaliador = mock(AvaliadorRegras.class);
        when(avaliador.avaliarTodas()).thenReturn(new ResultadoAvaliacao(7, 3, 0, 1712));

        new AvaliacaoAposIngestao(avaliador)
                .aoConcluirIngestao(new IngestaoConcluida("cnes", 42L, 5570));

        verify(avaliador).avaliarTodas();
    }

    @Test
    @DisplayName("não reavalia quando nada mudou")
    void naoReavaliaSemMudanca() {
        // A rodada agendada é quase sempre uma reexecução sem novidade.
        // Reavaliar todas as regras a cada uma seria trabalho sem efeito.
        AvaliadorRegras avaliador = mock(AvaliadorRegras.class);

        new AvaliacaoAposIngestao(avaliador)
                .aoConcluirIngestao(new IngestaoConcluida("ibge-pib-municipal", 43L, 0));

        verifyNoInteractions(avaliador);
    }
}
