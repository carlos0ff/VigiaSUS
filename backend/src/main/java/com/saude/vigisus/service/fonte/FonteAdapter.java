package com.saude.vigisus.service.fonte;

/**
 * Contrato de ingestão de uma fonte pública.
 *
 * <p>Cada base integrada tem um adaptador próprio, responsável por consultar
 * a origem oficial, validar o formato recebido, normalizar os campos e
 * persistir o resultado de forma idempotente — executar o mesmo adaptador
 * duas vezes não pode duplicar registros.</p>
 *
 * <p>Adicionar uma nova fonte significa publicar um novo bean deste tipo:
 * nenhum componente central precisa ser alterado. Fontes apenas catalogadas,
 * sem adaptador, permanecem com status {@code PENDENTE} na Central de Fontes.</p>
 */
public interface FonteAdapter {

    /**
     * @return código da {@link com.saude.vigisus.domain.fonte.FonteDados} atendida por este adaptador
     */
    String codigo();

    /**
     * Verifica se a origem está acessível, sem gravar nada.
     *
     * @return {@code true} se a fonte respondeu
     */
    boolean testarConexao();

    /**
     * Executa a ingestão completa da fonte.
     *
     * @param contexto execução corrente, para que os registros gravados possam
     *                 apontar para a importação que os produziu
     * @return estatísticas da execução
     * @throws Exception qualquer falha de rede, formato ou persistência; o chamador
     *                   registra a mensagem no histórico e marca a fonte como com falha
     */
    ResultadoSincronizacao sincronizar(ContextoIngestao contexto) throws Exception;
}
