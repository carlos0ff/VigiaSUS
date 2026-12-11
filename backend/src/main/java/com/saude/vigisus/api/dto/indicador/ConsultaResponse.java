package com.saude.vigisus.api.dto.indicador;

import com.saude.vigisus.api.dto.indicador.IndicadorResponse;
import com.saude.vigisus.api.dto.indicador.ValorResponse;
import java.time.Instant;
import java.util.List;

public record ConsultaResponse(IndicadorResponse indicador, FiltrosAplicados filtros, int pagina, int tamanhoPagina, long totalElementos, int totalPaginas, List<ValorResponse> valores) {

    public record FiltrosAplicados(String uf, Integer codigoMunicipio, String periodoInicio, String periodoFim, Instant geradoEm) {
    }
}

