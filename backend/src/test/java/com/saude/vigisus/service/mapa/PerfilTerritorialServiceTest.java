package com.saude.vigisus.service.mapa;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class PerfilTerritorialServiceTest {

    @Test
    void classificaPortePelasFaixasDaPnas() {
        assertThat(PerfilTerritorialService.porte(null)).isNull();
        assertThat(PerfilTerritorialService.porte(20_000L)).isEqualTo("Pequeno porte I");
        assertThat(PerfilTerritorialService.porte(20_001L)).isEqualTo("Pequeno porte II");
        assertThat(PerfilTerritorialService.porte(85_806L)).isEqualTo("Médio porte");
        assertThat(PerfilTerritorialService.porte(100_001L)).isEqualTo("Grande porte");
        assertThat(PerfilTerritorialService.porte(900_001L)).isEqualTo("Metrópole");
    }

    @Test
    void densidadeSoComPopulacaoEAreaValidas() {
        assertThat(PerfilTerritorialService.densidade(85_806L, new BigDecimal("445.405")))
                .isEqualByComparingTo("192.6");
        assertThat(PerfilTerritorialService.densidade(null, BigDecimal.TEN)).isNull();
        assertThat(PerfilTerritorialService.densidade(10L, BigDecimal.ZERO)).isNull();
    }
}
