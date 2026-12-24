package com.saude.vigisus.service.alerta;

import com.saude.vigisus.service.fonte.IngestaoConcluida;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Reavalia as regras de alerta logo depois de uma ingestão que trouxe dado novo.
 *
 * <p>Fecha o ciclo do monitoramento: sem isto, um valor importado de madrugada
 * só viraria alerta quando alguém lembrasse de clicar em "Avaliar regras". A
 * deduplicação do motor garante que reavaliar não repete sinais já gerados.</p>
 *
 * <p>Dois detalhes de transação sustentam o funcionamento:</p>
 *
 * <ul>
 *   <li>{@code AFTER_COMMIT} faz a avaliação enxergar os valores recém-gravados.
 *       Ouvir o evento antes do commit avaliaria a base de antes da ingestão.</li>
 *   <li>{@code REQUIRES_NEW} protege contra quem um dia remover o
 *       {@code @Async}. Na mesma thread, a transação da ingestão já confirmada
 *       continua associada durante o {@code AFTER_COMMIT}, e um método
 *       {@code REQUIRED} entraria nela: os alertas gerados seriam descartados
 *       em silêncio, sem erro algum. Com {@code @Async} a thread é outra e o
 *       problema não ocorre, mas a anotação deixa o requisito explícito.</li>
 * </ul>
 */
@Component
public class AvaliacaoAposIngestao {

    private static final Logger log = LoggerFactory.getLogger(AvaliacaoAposIngestao.class);

    private final AvaliadorRegras avaliador;

    /**
     * @param avaliador motor de avaliação das regras
     */
    public AvaliacaoAposIngestao(AvaliadorRegras avaliador) {
        this.avaliador = avaliador;
    }

    /**
     * Avalia as regras quando a ingestão gravou ao menos um valor novo.
     *
     * @param evento ingestão concluída
     */
    @Async("ingestaoExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void aoConcluirIngestao(IngestaoConcluida evento) {
        if (evento.gravados() == 0) {
            log.debug("Ingestão de {} sem dado novo; regras não reavaliadas", evento.codigoFonte());
            return;
        }

        ResultadoAvaliacao resultado = avaliador.avaliarTodas();
        log.info("Regras reavaliadas após ingestão de {}: {} alertas novos",
                evento.codigoFonte(), resultado.alertasNovos());
    }
}
