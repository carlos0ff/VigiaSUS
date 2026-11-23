package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import com.saude.vigisus.domain.fonte.StatusSincronizacao;
import com.saude.vigisus.repository.fonte.SincronizacaoFonteRepository;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(value=5)
public class RecuperacaoExecucoes
implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(RecuperacaoExecucoes.class);
    private final SincronizacaoFonteRepository repository;

    public RecuperacaoExecucoes(SincronizacaoFonteRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<SincronizacaoFonte> orfas = this.repository.findByStatusIn(EnumSet.of(StatusSincronizacao.AGENDADA, StatusSincronizacao.EM_EXECUCAO));
        Instant agora = Instant.now();
        for (SincronizacaoFonte execucao : orfas) {
            execucao.setStatus(StatusSincronizacao.FALHA);
            execucao.setFinalizadoEm(agora);
            execucao.setMensagemErro("Interrompida: o servidor foi reiniciado antes de a execu\u00e7\u00e3o terminar.");
            log.warn("Execu\u00e7\u00e3o {} de {} estava pendente na inicializa\u00e7\u00e3o e foi encerrada como falha", (Object)execucao.getId(), (Object)execucao.getFonte().getCodigo());
        }
        this.repository.saveAll(orfas);
    }
}

