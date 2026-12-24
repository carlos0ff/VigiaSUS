package com.saude.vigisus.api.dto.alerta;

/**
 * Consolidado dos alertas para os cards do painel de monitoramento.
 *
 * @param abertos       alertas ainda não analisados
 * @param emAnalise     alertas sob investigação
 * @param confirmados   alertas investigados e considerados relevantes
 * @param descartados   alertas investigados e considerados sem relevância
 * @param altaAberta    alertas abertos de severidade alta
 * @param mediaAberta   alertas abertos de severidade média
 * @param baixaAberta   alertas abertos de severidade baixa
 * @param regrasAtivas  regras habilitadas para avaliação
 */
public record PainelAlertasResponse(
        long abertos,
        long emAnalise,
        long confirmados,
        long descartados,
        long altaAberta,
        long mediaAberta,
        long baixaAberta,
        long regrasAtivas) {
}
