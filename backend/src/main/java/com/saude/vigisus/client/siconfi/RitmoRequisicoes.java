package com.saude.vigisus.client.siconfi;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RitmoRequisicoes {
    static final long INTERVALO_MAXIMO_MS = 3000L;
    static final long PAUSA_MAXIMA_MS = 240000L;
    static final long JANELA_RAJADA_MS = 5000L;
    static final int SUCESSOS_PARA_ACELERAR = 150;
    private final long intervaloInicialMs;
    private final long pausaInicialMs;
    private long intervaloMs;
    private long proximaLiberacao;
    private long pausaMs;
    private int sucessosSeguidos;
    private long ultimaPenalidade = -4611686018427387904L;

    @Autowired
    public RitmoRequisicoes(@Value(value="${siconfi.ritmo.intervalo-ms:600}") long intervaloInicialMs, @Value(value="${siconfi.ritmo.pausa-ms:30000}") long pausaInicialMs) {
        this.intervaloInicialMs = Math.max(1L, intervaloInicialMs);
        this.pausaInicialMs = Math.max(1L, pausaInicialMs);
        this.intervaloMs = this.intervaloInicialMs;
        this.pausaMs = this.pausaInicialMs;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public void aguardarVez() throws InterruptedException {
        long espera;
        RitmoRequisicoes ritmoRequisicoes = this;
        synchronized (ritmoRequisicoes) {
            long agora = this.agora();
            long vez = Math.max(agora, this.proximaLiberacao);
            this.proximaLiberacao = vez + this.intervaloMs;
            espera = vez - agora;
        }
        if (espera > 0L) {
            this.dormir(espera);
        }
    }

    public synchronized void sucesso() {
        this.pausaMs = this.pausaInicialMs;
        if (++this.sucessosSeguidos >= 150 && this.intervaloMs > this.intervaloInicialMs) {
            this.intervaloMs = Math.max(this.intervaloInicialMs, Math.round((double)this.intervaloMs * 0.85));
            this.sucessosSeguidos = 0;
        }
    }

    public synchronized long limiteExcedido() {
        long agora = this.agora();
        long pausa = this.pausaMs;
        if (agora - this.ultimaPenalidade >= 5000L) {
            this.ultimaPenalidade = agora;
            this.proximaLiberacao = agora + pausa;
            this.intervaloMs = Math.min(3000L, Math.round((double)this.intervaloMs * 1.5));
            this.pausaMs = Math.min(240000L, this.pausaMs * 2L);
        }
        this.sucessosSeguidos = 0;
        return Math.max(0L, this.proximaLiberacao - agora);
    }

    public synchronized long intervaloMs() {
        return this.intervaloMs;
    }

    long agora() {
        return System.currentTimeMillis();
    }

    void dormir(long ms) throws InterruptedException {
        Thread.sleep(ms);
    }
}

