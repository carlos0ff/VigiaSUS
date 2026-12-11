package com.saude.vigisus.service.alerta;

import com.saude.vigisus.service.alerta.AvaliadorRegras;
import com.saude.vigisus.service.alerta.ResultadoAvaliacao;
import com.saude.vigisus.service.fonte.IngestaoConcluida;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class AvaliacaoAposIngestao {
    private static final Logger log = LoggerFactory.getLogger(AvaliacaoAposIngestao.class);
    private final AvaliadorRegras avaliador;

    public AvaliacaoAposIngestao(AvaliadorRegras avaliador) {
        this.avaliador = avaliador;
    }

    @Async(value="ingestaoExecutor")
    @TransactionalEventListener(phase=TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public void aoConcluirIngestao(IngestaoConcluida evento) {
        if (evento.gravados() == 0L) {
            log.debug("Ingest\u00e3o de {} sem dado novo; regras n\u00e3o reavaliadas", (Object)evento.codigoFonte());
            return;
        }
        ResultadoAvaliacao resultado = this.avaliador.avaliarTodas();
        log.info("Regras reavaliadas ap\u00f3s ingest\u00e3o de {}: {} alertas novos", (Object)evento.codigoFonte(), (Object)resultado.alertasNovos());
    }
}

