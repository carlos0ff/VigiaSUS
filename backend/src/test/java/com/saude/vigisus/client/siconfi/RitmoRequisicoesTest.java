package com.saude.vigisus.client.siconfi;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RitmoRequisicoesTest {

    /** Ritmo com relógio controlado: dormir apenas avança o tempo. */
    private static final class RitmoDeTeste extends RitmoRequisicoes {
        long relogio = 1_000_000;

        RitmoDeTeste() {
            super(600, 30_000);
        }

        @Override
        long agora() {
            return relogio;
        }

        @Override
        void dormir(long ms) {
            relogio += ms;
        }
    }

    @Test
    @DisplayName("espaça as requisições pelo intervalo mínimo")
    void espacaRequisicoes() throws InterruptedException {
        RitmoDeTeste r = new RitmoDeTeste();
        long inicio = r.relogio;
        r.aguardarVez();
        r.aguardarVez();
        r.aguardarVez();
        assertEquals(1_200, r.relogio - inicio);
    }

    @Test
    @DisplayName("um 429 pausa todos e alarga o intervalo")
    void limitePausaEDesacelera() throws InterruptedException {
        RitmoDeTeste r = new RitmoDeTeste();
        r.aguardarVez();
        assertEquals(30_000, r.limiteExcedido());
        assertEquals(900, r.intervaloMs());

        long antes = r.relogio;
        r.aguardarVez();
        assertEquals(30_000, r.relogio - antes);
    }

    @Test
    @DisplayName("vários 429 da mesma rajada contam como uma penalidade só")
    void rajadaContaUmaVez() {
        RitmoDeTeste r = new RitmoDeTeste();
        r.limiteExcedido();
        r.relogio += 200;
        r.limiteExcedido();
        r.relogio += 200;
        r.limiteExcedido();
        assertEquals(900, r.intervaloMs());
    }

    @Test
    @DisplayName("bloqueios repetidos dobram a pausa, até o teto")
    void pausaCresce() {
        RitmoDeTeste r = new RitmoDeTeste();
        assertEquals(30_000, r.limiteExcedido());
        r.relogio += 40_000;
        assertEquals(60_000, r.limiteExcedido());
        for (int i = 0; i < 10; i++) {
            r.relogio += 300_000;
            r.limiteExcedido();
        }
        r.relogio += 300_000;
        assertEquals(RitmoRequisicoes.PAUSA_MAXIMA_MS, r.limiteExcedido());
        assertEquals(RitmoRequisicoes.INTERVALO_MAXIMO_MS, r.intervaloMs());
    }

    @Test
    @DisplayName("sequência longa de sucessos volta a acelerar, sem passar do ritmo inicial")
    void sucessoAcelera() {
        RitmoDeTeste r = new RitmoDeTeste();
        r.limiteExcedido();
        for (int i = 0; i < RitmoRequisicoes.SUCESSOS_PARA_ACELERAR * 10; i++) r.sucesso();
        assertEquals(600, r.intervaloMs());
    }
}
