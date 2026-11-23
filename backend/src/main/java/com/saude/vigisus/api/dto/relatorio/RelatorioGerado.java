package com.saude.vigisus.api.dto.relatorio;

import com.saude.vigisus.api.dto.indicador.ValorResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record RelatorioGerado(String codigo, String titulo, String descricao, Procedencia procedencia, Recorte recorte, Estatisticas estatisticas, List<String> limitacoes, String observacoes, String unidade, boolean perCapita, Instant geradoEm, List<ValorResponse> linhas, boolean truncado, long totalDisponivel) {

    public record Procedencia(String indicadorCodigo, String indicadorNome, String metodologia, String fonteNome, String fonteOrgao, String fonteUrl, String periodicidade, Instant ultimaAtualizacao, String periodosCobertos) {
    }

    public record Recorte(String territorio, String periodo, String baseDeCalculo) {
    }

    public record Estatisticas(int linhas, long localidades, long periodos, BigDecimal menorValor, BigDecimal maiorValor, BigDecimal mediaSimples, String rotuloDaMedia) {
    }
}

