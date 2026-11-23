package com.saude.vigisus.api.dto.fonte;

import java.util.List;

public record CatalogoResumoResponse(long totalFontes, long fontesAtivas, long fontesComFalha, long fontesPendentes, long fontesDesativadas, long registrosTotais, List<CategoriaContagem> categorias) {

    public record CategoriaContagem(String categoria, String rotulo, long total) {
    }
}

