package com.saude.vigisus.service.relatorio;

import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;
import com.saude.vigisus.domain.relatorio.FormatoExportacao;

public interface ExportadorRelatorio {
    public FormatoExportacao formato();

    public byte[] exportar(RelatorioGerado var1) throws Exception;
}

