package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import com.saude.vigisus.domain.fonte.StatusFonte;
import com.saude.vigisus.domain.fonte.StatusSincronizacao;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.repository.fonte.SincronizacaoFonteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;

/**
 * Roda um {@link FonteAdapter} fora da thread da requisição e consolida o
 * desfecho no histórico e no catálogo.
 *
 * <p>Fica separado do {@link SincronizacaoService} porque {@code @Async} só
 * tem efeito quando a chamada atravessa o proxy do Spring: invocar o método
 * de dentro do próprio serviço o executaria de forma síncrona.</p>
 *
 * <p>Nenhuma exceção escapa daqui. Toda falha vira mensagem persistida na
 * execução e no campo {@code ultimaMensagemErro} da fonte, para que a Central
 * de Fontes mostre o motivo sem exigir acesso aos logs do servidor.</p>
 */
@Component
public class ExecutorIngestao {

    private static final Logger log = LoggerFactory.getLogger(ExecutorIngestao.class);

    private final FonteDadosRepository fonteRepository;
    private final SincronizacaoFonteRepository sincronizacaoRepository;
    private final ApplicationEventPublisher eventos;
    private final TransactionTemplate transacao;

    /**
     * @param fonteRepository         catálogo de fontes
     * @param sincronizacaoRepository histórico de execuções
     * @param eventos                 publica {@link IngestaoConcluida} para quem reage à ingestão
     * @param transacoes              gerenciador de transações, para as três etapas separadas
     */
    public ExecutorIngestao(FonteDadosRepository fonteRepository,
                            SincronizacaoFonteRepository sincronizacaoRepository,
                            ApplicationEventPublisher eventos,
                            PlatformTransactionManager transacoes) {
        this.fonteRepository = fonteRepository;
        this.sincronizacaoRepository = sincronizacaoRepository;
        this.eventos = eventos;
        this.transacao = new TransactionTemplate(transacoes);
    }

    /**
     * Executa o adaptador e grava o resultado.
     *
     * <p>Três transações, de propósito. A primeira, curta, marca a execução
     * como em andamento e é confirmada na hora: antes, essa marca ficava presa
     * na transação da ingestão inteira e só aparecia no fim — durante os
     * quinze minutos de uma varredura do CNES, a tela mostrava "agendada". A
     * segunda roda o adaptador. A terceira registra o desfecho, em transação
     * nova também quando a segunda falha, para a mensagem de erro não ser
     * desfeita junto com ela.</p>
     *
     * @param execucaoId id da execução previamente registrada como {@code AGENDADA}
     * @param adapter    adaptador responsável pela ingestão
     */
    @Async("ingestaoExecutor")
    public void executar(Long execucaoId, FonteAdapter adapter) {
        SincronizacaoFonte iniciada = transacao.execute(status -> {
            SincronizacaoFonte execucao = sincronizacaoRepository.findById(execucaoId).orElse(null);
            if (execucao == null) return null;
            execucao.setStatus(StatusSincronizacao.EM_EXECUCAO);
            execucao.setIniciadoEm(Instant.now());
            return sincronizacaoRepository.save(execucao);
        });
        if (iniciada == null) return;

        ResultadoSincronizacao resultado;
        try {
            resultado = transacao.execute(status -> {
                try {
                    return adapter.sincronizar(new ContextoIngestao(iniciada));
                } catch (RuntimeException e) {
                    throw e;
                } catch (Exception e) {
                    throw new FalhaIngestao(e);
                }
            });
        } catch (Exception e) {
            Throwable causa = e instanceof FalhaIngestao && e.getCause() != null ? e.getCause() : e;
            registrarFalha(execucaoId, causa.getClass().getSimpleName() + ": " + causa.getMessage());
            return;
        }

        try {
            registrarSucesso(execucaoId, resultado);
        } catch (Exception e) {
            // Sem isto, um erro ao gravar o desfecho deixava a execução "em
            // andamento" para sempre, com os dados já importados e ninguém avisado.
            log.error("Ingestão concluída, mas o registro do resultado falhou (execução {})", execucaoId, e);
            registrarFalha(execucaoId, "A importação terminou e os dados foram gravados, mas o registro do "
                    + "resultado falhou: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    /** Corta o texto no tamanho da coluna que vai recebê-lo. */
    static String limitar(String texto, int maximo) {
        if (texto == null || texto.length() <= maximo) return texto;
        return texto.substring(0, maximo - 1) + "…";
    }

    /** Consolida a execução bem-sucedida e avisa quem reage à ingestão. */
    private void registrarSucesso(Long execucaoId, ResultadoSincronizacao resultado) {
        transacao.executeWithoutResult(status -> {
            SincronizacaoFonte execucao = sincronizacaoRepository.findById(execucaoId).orElseThrow();
            FonteDados fonte = execucao.getFonte();

            execucao.setStatus(StatusSincronizacao.CONCLUIDA);
            execucao.setRegistrosLidos(resultado.registrosLidos());
            execucao.setRegistrosPersistidos(resultado.registrosPersistidos());
            execucao.setRegistrosIgnorados(resultado.registrosIgnorados());
            execucao.setPeriodoReferencia(limitar(resultado.periodoReferencia(), 60));
            execucao.setFinalizadoEm(Instant.now());

            fonte.setStatus(StatusFonte.ATIVA);
            fonte.setUltimaSincronizacao(execucao.getFinalizadoEm());
            fonte.setRegistrosProcessados(resultado.registrosPersistidos());
            fonte.setUltimaMensagemErro(null);
            fonte.setAtualizadoEm(Instant.now());

            fonteRepository.save(fonte);
            sincronizacaoRepository.save(execucao);

            log.info("Sincronização concluída: fonte={} lidos={} persistidos={}",
                    fonte.getCodigo(), resultado.registrosLidos(), resultado.registrosPersistidos());

            // Publicado dentro da transação: o ouvinte de AFTER_COMMIT só dispara
            // para eventos publicados com uma transação ativa.
            eventos.publishEvent(new IngestaoConcluida(
                    fonte.getCodigo(), execucao.getId(), resultado.registrosPersistidos()));
        });
    }

    /** Registra a falha numa transação própria, que não é desfeita com a da ingestão. */
    private void registrarFalha(Long execucaoId, String mensagem) {
        transacao.executeWithoutResult(status -> {
            SincronizacaoFonte execucao = sincronizacaoRepository.findById(execucaoId).orElseThrow();
            FonteDados fonte = execucao.getFonte();

            execucao.setStatus(StatusSincronizacao.FALHA);
            execucao.setMensagemErro(limitar(mensagem, 2000));
            execucao.setFinalizadoEm(Instant.now());

            fonte.setStatus(StatusFonte.COM_FALHA);
            fonte.setUltimaMensagemErro(limitar(mensagem, 1000));
            fonte.setAtualizadoEm(Instant.now());

            fonteRepository.save(fonte);
            sincronizacaoRepository.save(execucao);
            log.warn("Sincronização falhou: fonte={} erro={}", fonte.getCodigo(), mensagem);
        });
    }

    /** Embrulha exceção verificada do adaptador para atravessar o {@link TransactionTemplate}. */
    private static final class FalhaIngestao extends RuntimeException {
        FalhaIngestao(Throwable causa) {
            super(causa);
        }
    }
}
