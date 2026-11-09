package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import com.saude.vigisus.domain.fonte.StatusSincronizacao;
import com.saude.vigisus.repository.fonte.SincronizacaoFonteRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Ponto de entrada das ingestões: valida o disparo, registra a execução e
 * delega o processamento ao {@link ExecutorIngestao}.
 *
 * <p>A ingestão nunca ocorre dentro da requisição do usuário — o disparo apenas
 * grava a execução como {@code AGENDADA} e devolve o controle, enquanto o
 * adaptador roda em uma thread do pool dedicado. Importações longas, como as
 * malhas territoriais do IBGE, não bloqueiam a navegação.</p>
 *
 * <p>Uma fonte com execução em andamento não aceita novo disparo: a tentativa é
 * registrada como {@code IGNORADA}, o que mantém o histórico honesto sem
 * duplicar carga sobre a origem oficial.</p>
 */
@Service
public class SincronizacaoService {

    private final SincronizacaoFonteRepository sincronizacaoRepository;
    private final ExecutorIngestao executorIngestao;
    private final Map<String, FonteAdapter> adaptadores;

    /**
     * @param sincronizacaoRepository histórico de execuções
     * @param executorIngestao        executor assíncrono que roda os adaptadores
     * @param adaptadores             adaptadores publicados como bean, indexados pelo código da fonte
     */
    public SincronizacaoService(SincronizacaoFonteRepository sincronizacaoRepository,
                                ExecutorIngestao executorIngestao,
                                List<FonteAdapter> adaptadores) {
        this.sincronizacaoRepository = sincronizacaoRepository;
        this.executorIngestao = executorIngestao;
        this.adaptadores = adaptadores.stream()
                .collect(Collectors.toMap(FonteAdapter::codigo, Function.identity()));
    }

    /**
     * @return códigos das fontes que possuem adaptador implementado
     */
    public List<String> codigosIntegrados() {
        return adaptadores.keySet().stream().sorted().toList();
    }

    /**
     * @param codigo código da fonte
     * @return o adaptador correspondente, se existir
     */
    public Optional<FonteAdapter> adaptadorDe(String codigo) {
        return Optional.ofNullable(adaptadores.get(codigo));
    }

    /**
     * Enfileira a ingestão de uma fonte e devolve a execução recém-criada.
     *
     * @param fonte   fonte a sincronizar
     * @param disparo origem do disparo ({@code MANUAL}, {@code AGENDADO}, {@code INICIALIZACAO})
     * @return execução registrada, com status {@code AGENDADA} ou {@code IGNORADA}
     */
    @Transactional
    public SincronizacaoFonte disparar(FonteDados fonte, String disparo) {
        FonteAdapter adapter = adaptadores.get(fonte.getCodigo());

        if (adapter == null) {
            return registrarRecusa(fonte, disparo,
                    "Fonte catalogada, sem adaptador de ingestão implementado.");
        }
        if (sincronizacaoRepository.existsByFonteAndStatus(fonte, StatusSincronizacao.EM_EXECUCAO)
                || sincronizacaoRepository.existsByFonteAndStatus(fonte, StatusSincronizacao.AGENDADA)) {
            return registrarRecusa(fonte, disparo,
                    "Já existe uma sincronização em andamento para esta fonte.");
        }

        SincronizacaoFonte execucao = sincronizacaoRepository.save(SincronizacaoFonte.builder()
                .fonte(fonte)
                .status(StatusSincronizacao.AGENDADA)
                .disparo(disparo)
                .iniciadoEm(Instant.now())
                .build());

        iniciarAposCommit(execucao.getId(), adapter);
        return execucao;
    }

    /**
     * Histórico de execuções de uma fonte.
     *
     * @param fonte  fonte alvo
     * @param limite quantidade máxima de execuções
     * @return execuções da mais recente para a mais antiga
     */
    public List<SincronizacaoFonte> historico(FonteDados fonte, int limite) {
        return sincronizacaoRepository.findByFonteOrderByIniciadoEmDesc(fonte, PageRequest.of(0, limite));
    }

    /**
     * Histórico consolidado de todas as fontes.
     *
     * @param limite quantidade máxima de execuções
     * @return execuções da mais recente para a mais antiga
     */
    public List<SincronizacaoFonte> historicoGeral(int limite) {
        return sincronizacaoRepository.findAllByOrderByIniciadoEmDesc(PageRequest.of(0, limite));
    }

    /**
     * Entrega a execução ao executor só depois que a transação do disparo confirmar.
     *
     * <p>O executor roda em outra thread e começa procurando a execução no
     * banco. Chamado antes do commit, ele às vezes não a encontrava, encerrava
     * sem registrar nada, e a execução ficava "agendada" para sempre —
     * bloqueando qualquer novo disparo da fonte. Funcionava ou não conforme o
     * tempo de cada thread.</p>
     */
    private void iniciarAposCommit(Long execucaoId, FonteAdapter adapter) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            executorIngestao.executar(execucaoId, adapter);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                executorIngestao.executar(execucaoId, adapter);
            }
        });
    }

    /** Registra uma tentativa recusada, preservando o motivo no histórico. */
    private SincronizacaoFonte registrarRecusa(FonteDados fonte, String disparo, String motivo) {
        Instant agora = Instant.now();
        return sincronizacaoRepository.save(SincronizacaoFonte.builder()
                .fonte(fonte)
                .status(StatusSincronizacao.IGNORADA)
                .disparo(disparo)
                .iniciadoEm(agora)
                .finalizadoEm(agora)
                .mensagemErro(motivo)
                .build());
    }
}
