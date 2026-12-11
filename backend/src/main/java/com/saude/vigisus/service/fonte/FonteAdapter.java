package com.saude.vigisus.service.fonte;

import com.saude.vigisus.service.fonte.ContextoIngestao;
import com.saude.vigisus.service.fonte.ResultadoSincronizacao;

public interface FonteAdapter {
    public String codigo();

    public boolean testarConexao();

    public ResultadoSincronizacao sincronizar(ContextoIngestao var1) throws Exception;
}

