package com.saude.vigisus.service.mapa;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Testa a validação da malha antes de ela ir para o cache.
 *
 * <p>O caso do SVG é real: com o parâmetro de formato mal codificado, a API do
 * IBGE devolveu SVG com status 200, e o mapa quebrou sem erro no servidor.</p>
 */
class MalhaGeograficaTest {

    @Test
    @DisplayName("aceita o GeoJSON devolvido pelo IBGE")
    void aceitaGeojson() {
        assertTrue(MalhaGeografica.ehGeojson(
                "{\"type\":\"FeatureCollection\",\"features\":[]}".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("recusa SVG, que o IBGE devolve quando não reconhece o formato")
    void recusaSvg() {
        assertFalse(MalhaGeografica.ehGeojson(
                "<?xml version=\"1.0\"?><svg xmlns=\"http://www.w3.org/2000/svg\">".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("recusa JSON que não é coleção de feições")
    void recusaOutroJson() {
        assertFalse(MalhaGeografica.ehGeojson("{\"erro\":\"formato inválido\"}".getBytes(StandardCharsets.UTF_8)));
    }
}
