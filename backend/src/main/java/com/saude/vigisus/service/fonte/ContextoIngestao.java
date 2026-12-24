package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.fonte.SincronizacaoFonte;

/**
 * Dados da execução corrente, entregues ao adaptador durante a ingestão.
 *
 * <p>Carrega a {@link SincronizacaoFonte} para que os registros gravados possam
 * apontar para a execução que os trouxe. Sem esse elo, um valor exibido na
 * interface só poderia ser rastreado até a base de origem, não até o momento e
 * o resultado da importação específica que o produziu.</p>
 *
 * @param execucao execução de ingestão em andamento
 */
public record ContextoIngestao(SincronizacaoFonte execucao) {
}
