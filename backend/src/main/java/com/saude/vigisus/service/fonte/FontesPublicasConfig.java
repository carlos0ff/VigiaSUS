package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saude.vigisus.service.fonte.FonteAdapter;
import com.saude.vigisus.service.fonte.JsonPublicoAdapter;
import com.saude.vigisus.service.fonte.RegistroFonteStore;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FontesPublicasConfig {
    private final RegistroFonteStore store;
    private final ObjectMapper mapper;
    private final int exercicio;

    public FontesPublicasConfig(RegistroFonteStore store, ObjectMapper mapper, @Value(value="${cegep.exercicio:0}") int exercicio) {
        this.store = store;
        this.mapper = mapper;
        this.exercicio = exercicio;
    }

    private int ano() {
        return this.exercicio == 0 ? FontesPublicasConfig.hoje().getYear() - 1 : this.exercicio;
    }

    private static LocalDate hoje() {
        return LocalDate.now(ZoneId.of("America/Sao_Paulo"));
    }

    private FonteAdapter bcb(String codigo, int serie) {
        return new JsonPublicoAdapter(codigo, () -> URI.create("https://api.bcb.gov.br/dados/serie/bcdata.sgs." + serie + "/dados?formato=json&dataInicial=01/01/" + FontesPublicasConfig.hoje().getYear() + "&dataFinal=" + FontesPublicasConfig.hoje().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))), () -> String.valueOf(FontesPublicasConfig.hoje().getYear()), List.of("data"), List.of("data", "valor"), this.store, this.mapper);
    }

    @Bean
    public FonteAdapter bcbCambio() {
        return this.bcb("bcb-cambio", 1);
    }

    @Bean
    public FonteAdapter bcbJuros() {
        return this.bcb("bcb-juros", 432);
    }

    @Bean
    public FonteAdapter bcbIndices() {
        return this.bcb("bcb-indices", 433);
    }
}

