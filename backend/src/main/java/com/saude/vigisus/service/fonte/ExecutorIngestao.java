package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import com.saude.vigisus.domain.fonte.StatusFonte;
import com.saude.vigisus.domain.fonte.StatusSincronizacao;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.repository.fonte.SincronizacaoFonteRepository;
import com.saude.vigisus.service.fonte.ContextoIngestao;
import com.saude.vigisus.service.fonte.FonteAdapter;
import com.saude.vigisus.service.fonte.IngestaoConcluida;
import com.saude.vigisus.service.fonte.ResultadoSincronizacao;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class ExecutorIngestao {
    private static final Logger log = LoggerFactory.getLogger(ExecutorIngestao.class);
    private final FonteDadosRepository fonteRepository;
    private final SincronizacaoFonteRepository sincronizacaoRepository;
    private final ApplicationEventPublisher eventos;
    private final TransactionTemplate transacao;

    public ExecutorIngestao(FonteDadosRepository fonteRepository, SincronizacaoFonteRepository sincronizacaoRepository, ApplicationEventPublisher eventos, PlatformTransactionManager transacoes) {
        this.fonteRepository = fonteRepository;
        this.sincronizacaoRepository = sincronizacaoRepository;
        this.eventos = eventos;
        this.transacao = new TransactionTemplate(transacoes);
    }

    @Async(value="ingestaoExecutor")
    public void executar(Long execucaoId, FonteAdapter adapter) {
        ResultadoSincronizacao resultado;
        SincronizacaoFonte iniciada = this.transacao.execute(status -> {
            SincronizacaoFonte execucao = this.sincronizacaoRepository.findById(execucaoId).orElse(null);
            if (execucao == null) {
                return null;
            }
            execucao.setStatus(StatusSincronizacao.EM_EXECUCAO);
            execucao.setIniciadoEm(Instant.now());
            return this.sincronizacaoRepository.save(execucao);
        });
        if (iniciada == null) {
            return;
        }
        try {
            resultado = this.transacao.execute(status -> {
                try {
                    return adapter.sincronizar(new ContextoIngestao(iniciada));
                }
                catch (RuntimeException e) {
                    throw e;
                }
                catch (Exception e) {
                    throw new FalhaIngestao(e);
                }
            });
        }
        catch (Exception e) {
            Throwable causa = e instanceof FalhaIngestao && e.getCause() != null ? e.getCause() : e;
            this.registrarFalha(execucaoId, causa.getClass().getSimpleName() + ": " + causa.getMessage());
            return;
        }
        try {
            this.registrarSucesso(execucaoId, resultado);
        }
        catch (Exception e) {
            log.error("Ingest\u00e3o conclu\u00edda, mas o registro do resultado falhou (execu\u00e7\u00e3o {})", (Object)execucaoId, (Object)e);
            this.registrarFalha(execucaoId, "A importa\u00e7\u00e3o terminou e os dados foram gravados, mas o registro do resultado falhou: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    static String limitar(String texto, int maximo) {
        if (texto == null || texto.length() <= maximo) {
            return texto;
        }
        return texto.substring(0, maximo - 1) + "\u2026";
    }

    private void registrarSucesso(Long execucaoId, ResultadoSincronizacao resultado) {
        this.transacao.executeWithoutResult(status -> {
            SincronizacaoFonte execucao = (SincronizacaoFonte)this.sincronizacaoRepository.findById(execucaoId).orElseThrow();
            FonteDados fonte = execucao.getFonte();
            execucao.setStatus(StatusSincronizacao.CONCLUIDA);
            execucao.setRegistrosLidos(resultado.registrosLidos());
            execucao.setRegistrosPersistidos(resultado.registrosPersistidos());
            execucao.setRegistrosIgnorados(resultado.registrosIgnorados());
            execucao.setPeriodoReferencia(ExecutorIngestao.limitar(resultado.periodoReferencia(), 60));
            execucao.setFinalizadoEm(Instant.now());
            fonte.setStatus(StatusFonte.ATIVA);
            fonte.setUltimaSincronizacao(execucao.getFinalizadoEm());
            fonte.setRegistrosProcessados(resultado.registrosPersistidos());
            fonte.setUltimaMensagemErro(null);
            fonte.setAtualizadoEm(Instant.now());
            this.fonteRepository.save(fonte);
            this.sincronizacaoRepository.save(execucao);
            log.info("Sincroniza\u00e7\u00e3o conclu\u00edda: fonte={} lidos={} persistidos={}", fonte.getCodigo(), resultado.registrosLidos(), resultado.registrosPersistidos());
            this.eventos.publishEvent(new IngestaoConcluida(fonte.getCodigo(), execucao.getId(), resultado.registrosPersistidos()));
        });
    }

    private void registrarFalha(Long execucaoId, String mensagem) {
        this.transacao.executeWithoutResult(status -> {
            SincronizacaoFonte execucao = (SincronizacaoFonte)this.sincronizacaoRepository.findById(execucaoId).orElseThrow();
            FonteDados fonte = execucao.getFonte();
            execucao.setStatus(StatusSincronizacao.FALHA);
            execucao.setMensagemErro(ExecutorIngestao.limitar(mensagem, 2000));
            execucao.setFinalizadoEm(Instant.now());
            fonte.setStatus(StatusFonte.COM_FALHA);
            fonte.setUltimaMensagemErro(ExecutorIngestao.limitar(mensagem, 1000));
            fonte.setAtualizadoEm(Instant.now());
            this.fonteRepository.save(fonte);
            this.sincronizacaoRepository.save(execucao);
            log.warn("Sincroniza\u00e7\u00e3o falhou: fonte={} erro={}", (Object)fonte.getCodigo(), (Object)mensagem);
        });
    }

    private static final class FalhaIngestao
    extends RuntimeException {
        FalhaIngestao(Throwable causa) {
            super(causa);
        }
    }
}

