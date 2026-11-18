package com.saude.vigisus.client.siconfi;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Controle de ritmo das requisições ao SICONFI, compartilhado por todas as
 * linhas de execução.
 *
 * <p>O Tesouro não publica o limite nem devolve {@code Retry-After}; o que se
 * observa é que, depois de algumas centenas de consultas rápidas, a API passa
 * a responder HTTP 429 por dezenas de segundos. A estratégia é adaptativa:</p>
 *
 * <ul>
 *   <li>há um intervalo mínimo entre duas requisições quaisquer;</li>
 *   <li>cada 429 pausa todo mundo e alarga o intervalo — insistir durante o
 *       bloqueio só o prolonga;</li>
 *   <li>uma sequência longa de sucessos estreita o intervalo aos poucos, até
 *       o valor inicial.</li>
 * </ul>
 */
@Component
public class RitmoRequisicoes {

    static final long INTERVALO_MAXIMO_MS = 3_000;
    static final long PAUSA_MAXIMA_MS = 240_000;
    /** 429 recebidos dentro desta janela contam como uma única penalidade. */
    static final long JANELA_RAJADA_MS = 5_000;
    /** Sucessos seguidos necessários para voltar a acelerar. */
    static final int SUCESSOS_PARA_ACELERAR = 150;

    private final long intervaloInicialMs;
    private final long pausaInicialMs;

    private long intervaloMs;
    private long proximaLiberacao;
    private long pausaMs;
    private int sucessosSeguidos;
    private long ultimaPenalidade = Long.MIN_VALUE / 2;

    @Autowired
    public RitmoRequisicoes(@Value("${siconfi.ritmo.intervalo-ms:600}") long intervaloInicialMs,
                            @Value("${siconfi.ritmo.pausa-ms:30000}") long pausaInicialMs) {
        this.intervaloInicialMs = Math.max(1, intervaloInicialMs);
        this.pausaInicialMs = Math.max(1, pausaInicialMs);
        this.intervaloMs = this.intervaloInicialMs;
        this.pausaMs = this.pausaInicialMs;
    }

    /** Bloqueia até chegar a vez desta requisição. */
    public void aguardarVez() throws InterruptedException {
        long espera;
        synchronized (this) {
            long agora = agora();
            long vez = Math.max(agora, proximaLiberacao);
            proximaLiberacao = vez + intervaloMs;
            espera = vez - agora;
        }
        if (espera > 0) dormir(espera);
    }

    /** Registra uma resposta bem-sucedida. */
    public synchronized void sucesso() {
        pausaMs = pausaInicialMs;
        if (++sucessosSeguidos >= SUCESSOS_PARA_ACELERAR && intervaloMs > intervaloInicialMs) {
            intervaloMs = Math.max(intervaloInicialMs, Math.round(intervaloMs * 0.85));
            sucessosSeguidos = 0;
        }
    }

    /**
     * Registra um HTTP 429: adia todas as próximas requisições e alarga o intervalo.
     *
     * @return quanto tempo, em ms, as requisições ficarão suspensas
     */
    public synchronized long limiteExcedido() {
        long agora = agora();
        long pausa = pausaMs;
        // Vários 429 chegam juntos, um por linha de execução: só o primeiro de
        // cada rajada alonga a pausa e o intervalo.
        if (agora - ultimaPenalidade >= JANELA_RAJADA_MS) {
            ultimaPenalidade = agora;
            proximaLiberacao = agora + pausa;
            intervaloMs = Math.min(INTERVALO_MAXIMO_MS, Math.round(intervaloMs * 1.5));
            pausaMs = Math.min(PAUSA_MAXIMA_MS, pausaMs * 2);
        }
        sucessosSeguidos = 0;
        return Math.max(0, proximaLiberacao - agora);
    }

    /** @return intervalo atual entre requisições, em ms */
    public synchronized long intervaloMs() {
        return intervaloMs;
    }

    // Relógio e espera isolados para os testes controlarem o tempo.
    long agora() {
        return System.currentTimeMillis();
    }

    void dormir(long ms) throws InterruptedException {
        Thread.sleep(ms);
    }
}
