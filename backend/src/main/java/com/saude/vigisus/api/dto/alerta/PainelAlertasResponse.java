package com.saude.vigisus.api.dto.alerta;

public record PainelAlertasResponse(long abertos, long emAnalise, long confirmados, long descartados, long altaAberta, long mediaAberta, long baixaAberta, long regrasAtivas) {
}

