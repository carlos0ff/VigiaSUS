package com.saude.vigisus.service.fonte;

/**
 * Evento publicado quando uma ingestão termina com sucesso.
 *
 * <p>Desacopla o que acontece depois da ingestão do código que a executa: o
 * {@link ExecutorIngestao} não precisa saber que existem regras de alerta, e o
 * monitoramento não precisa saber como as fontes são importadas.</p>
 *
 * @param codigoFonte código da fonte sincronizada
 * @param execucaoId  execução que acabou de concluir
 * @param gravados    registros gravados ou alterados; zero indica nada novo
 */
public record IngestaoConcluida(String codigoFonte, Long execucaoId, long gravados) {
}
