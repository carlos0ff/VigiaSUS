package com.saude.vigisus.api.dto.fonte;

import java.util.List;

/**
 * Consolidado do catálogo para os cards do painel e o cabeçalho da Central de Fontes.
 *
 * @param totalFontes       fontes catalogadas
 * @param fontesAtivas      fontes com ingestão implementada e última execução bem-sucedida
 * @param fontesComFalha    fontes cuja última execução falhou
 * @param fontesPendentes   fontes catalogadas sem adaptador implementado
 * @param fontesDesativadas fontes desligadas pelo operador
 * @param registrosTotais   soma dos registros persistidos pelas fontes integradas
 * @param categorias        contagem de fontes por categoria
 */
public record CatalogoResumoResponse(
        long totalFontes,
        long fontesAtivas,
        long fontesComFalha,
        long fontesPendentes,
        long fontesDesativadas,
        long registrosTotais,
        List<CategoriaContagem> categorias) {

    /**
     * Quantidade de fontes em uma categoria temática.
     *
     * @param categoria chave da categoria
     * @param rotulo    nome legível da categoria
     * @param total     fontes catalogadas na categoria
     */
    public record CategoriaContagem(String categoria, String rotulo, long total) {
    }
}
