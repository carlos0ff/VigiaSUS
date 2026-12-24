package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import com.saude.vigisus.domain.fonte.StatusSincronizacao;
import com.saude.vigisus.repository.fonte.SincronizacaoFonteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;

/**
 * Encerra, na inicialização, as execuções que o servidor deixou pela metade.
 *
 * <p>Uma execução marcada como agendada ou em execução impede novo disparo da
 * mesma fonte. Se o servidor cai no meio da ingestão — desligamento do WSL,
 * reinício do container —, a thread morre e a marca fica: a fonte passa a
 * recusar toda sincronização, para sempre, sem erro visível. Foi o que
 * aconteceu com o PIB e o CNES depois de um desligamento.</p>
 *
 * <p>Na subida não há thread nenhuma trabalhando, então toda execução nesses
 * estados é órfã por definição. Ela vira falha com o motivo registrado, e a
 * fonte volta a aceitar disparos.</p>
 */
@Component
@Order(5)
public class RecuperacaoExecucoes implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(RecuperacaoExecucoes.class);

    private final SincronizacaoFonteRepository repository;

    /**
     * @param repository histórico de execuções
     */
    public RecuperacaoExecucoes(SincronizacaoFonteRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<SincronizacaoFonte> orfas = repository.findByStatusIn(
                EnumSet.of(StatusSincronizacao.AGENDADA, StatusSincronizacao.EM_EXECUCAO));

        Instant agora = Instant.now();
        for (SincronizacaoFonte execucao : orfas) {
            execucao.setStatus(StatusSincronizacao.FALHA);
            execucao.setFinalizadoEm(agora);
            execucao.setMensagemErro("Interrompida: o servidor foi reiniciado antes de a execução terminar.");
            log.warn("Execução {} de {} estava pendente na inicialização e foi encerrada como falha",
                    execucao.getId(), execucao.getFonte().getCodigo());
        }
        repository.saveAll(orfas);
    }
}
