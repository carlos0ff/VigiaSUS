package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import com.saude.vigisus.domain.fonte.StatusSincronizacao;
import com.saude.vigisus.repository.fonte.SincronizacaoFonteRepository;
import com.saude.vigisus.service.fonte.ExecutorIngestao;
import com.saude.vigisus.service.fonte.FonteAdapter;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class SincronizacaoService {
    private final SincronizacaoFonteRepository sincronizacaoRepository;
    private final ExecutorIngestao executorIngestao;
    private final Map<String, FonteAdapter> adaptadores;

    public SincronizacaoService(SincronizacaoFonteRepository sincronizacaoRepository, ExecutorIngestao executorIngestao, List<FonteAdapter> adaptadores) {
        this.sincronizacaoRepository = sincronizacaoRepository;
        this.executorIngestao = executorIngestao;
        this.adaptadores = adaptadores.stream().collect(Collectors.toMap(FonteAdapter::codigo, Function.identity()));
    }

    public List<String> codigosIntegrados() {
        return this.adaptadores.keySet().stream().sorted().toList();
    }

    public Optional<FonteAdapter> adaptadorDe(String codigo) {
        return Optional.ofNullable(this.adaptadores.get(codigo));
    }

    @Transactional
    public SincronizacaoFonte disparar(FonteDados fonte, String disparo) {
        FonteAdapter adapter = this.adaptadores.get(fonte.getCodigo());
        if (adapter == null) {
            return this.registrarRecusa(fonte, disparo, "Fonte catalogada, sem adaptador de ingest\u00e3o implementado.");
        }
        if (this.sincronizacaoRepository.existsByFonteAndStatus(fonte, StatusSincronizacao.EM_EXECUCAO) || this.sincronizacaoRepository.existsByFonteAndStatus(fonte, StatusSincronizacao.AGENDADA)) {
            return this.registrarRecusa(fonte, disparo, "J\u00e1 existe uma sincroniza\u00e7\u00e3o em andamento para esta fonte.");
        }
        SincronizacaoFonte execucao = this.sincronizacaoRepository.save(SincronizacaoFonte.builder().fonte(fonte).status(StatusSincronizacao.AGENDADA).disparo(disparo).iniciadoEm(Instant.now()).build());
        this.iniciarAposCommit(execucao.getId(), adapter);
        return execucao;
    }

    public List<SincronizacaoFonte> historico(FonteDados fonte, int limite) {
        return this.sincronizacaoRepository.findByFonteOrderByIniciadoEmDesc(fonte, PageRequest.of(0, limite));
    }

    public List<SincronizacaoFonte> historicoGeral(int limite) {
        return this.sincronizacaoRepository.findAllByOrderByIniciadoEmDesc(PageRequest.of(0, limite));
    }

    private void iniciarAposCommit(final Long execucaoId, final FonteAdapter adapter) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            this.executorIngestao.executar(execucaoId, adapter);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){

            @Override
            public void afterCommit() {
                SincronizacaoService.this.executorIngestao.executar(execucaoId, adapter);
            }
        });
    }

    private SincronizacaoFonte registrarRecusa(FonteDados fonte, String disparo, String motivo) {
        Instant agora = Instant.now();
        return this.sincronizacaoRepository.save(SincronizacaoFonte.builder().fonte(fonte).status(StatusSincronizacao.IGNORADA).disparo(disparo).iniciadoEm(agora).finalizadoEm(agora).mensagemErro(motivo).build());
    }
}

