package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import com.saude.vigisus.domain.fonte.StatusFonte;
import com.saude.vigisus.domain.fonte.StatusSincronizacao;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.repository.fonte.SincronizacaoFonteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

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

    /**
     * @param fonteRepository         catálogo de fontes
     * @param sincronizacaoRepository histórico de execuções
     */
    public ExecutorIngestao(FonteDadosRepository fonteRepository,
                            SincronizacaoFonteRepository sincronizacaoRepository) {
        this.fonteRepository = fonteRepository;
        this.sincronizacaoRepository = sincronizacaoRepository;
    }

    /**
     * Executa o adaptador e grava o resultado.
     *
     * @param execucaoId id da execução previamente registrada como {@code AGENDADA}
     * @param adapter    adaptador responsável pela ingestão
     */
    @Async("ingestaoExecutor")
    @Transactional
    public void executar(Long execucaoId, FonteAdapter adapter) {
        SincronizacaoFonte execucao = sincronizacaoRepository.findById(execucaoId).orElse(null);
        if (execucao == null) return;

        execucao.setStatus(StatusSincronizacao.EM_EXECUCAO);
        execucao.setIniciadoEm(Instant.now());
        sincronizacaoRepository.save(execucao);

        FonteDados fonte = execucao.getFonte();

        try {
            ResultadoSincronizacao resultado = adapter.sincronizar(new ContextoIngestao(execucao));

            execucao.setStatus(StatusSincronizacao.CONCLUIDA);
            execucao.setRegistrosLidos(resultado.registrosLidos());
            execucao.setRegistrosPersistidos(resultado.registrosPersistidos());
            execucao.setRegistrosIgnorados(resultado.registrosIgnorados());
            execucao.setPeriodoReferencia(resultado.periodoReferencia());
            execucao.setFinalizadoEm(Instant.now());

            fonte.setStatus(StatusFonte.ATIVA);
            fonte.setUltimaSincronizacao(execucao.getFinalizadoEm());
            fonte.setRegistrosProcessados(resultado.registrosPersistidos());
            fonte.setUltimaMensagemErro(null);

            log.info("Sincronização concluída: fonte={} lidos={} persistidos={}",
                    fonte.getCodigo(), resultado.registrosLidos(), resultado.registrosPersistidos());

        } catch (Exception e) {
            String mensagem = e.getClass().getSimpleName() + ": " + e.getMessage();

            execucao.setStatus(StatusSincronizacao.FALHA);
            execucao.setMensagemErro(mensagem);
            execucao.setFinalizadoEm(Instant.now());

            fonte.setStatus(StatusFonte.COM_FALHA);
            fonte.setUltimaMensagemErro(mensagem);

            log.warn("Sincronização falhou: fonte={} erro={}", fonte.getCodigo(), mensagem);
        }

        fonte.setAtualizadoEm(Instant.now());
        fonteRepository.save(fonte);
        sincronizacaoRepository.save(execucao);
    }
}
