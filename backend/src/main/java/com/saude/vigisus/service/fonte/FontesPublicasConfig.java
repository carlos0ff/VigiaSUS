package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Configuration
public class FontesPublicasConfig {
    private final RegistroFonteStore store;
    private final ObjectMapper mapper;
    private final int exercicio;
    public FontesPublicasConfig(RegistroFonteStore store,ObjectMapper mapper,
            @Value("${cegep.exercicio:0}") int exercicio) {
        this.store=store; this.mapper=mapper;
        this.exercicio=exercicio;
    }
    private int ano() { return exercicio==0 ? hoje().getYear()-1 : exercicio; }
    private static LocalDate hoje() { return LocalDate.now(ZoneId.of("America/Sao_Paulo")); }
    private FonteAdapter bcb(String codigo,int serie) {
        return new JsonPublicoAdapter(codigo,()->URI.create("https://api.bcb.gov.br/dados/serie/bcdata.sgs."
            +serie+"/dados?formato=json&dataInicial=01/01/"+hoje().getYear()+"&dataFinal="
            +hoje().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))),
            ()->String.valueOf(hoje().getYear()),List.of("data"),List.of("data","valor"),store,mapper);
    }
    @Bean public FonteAdapter bcbCambio() { return bcb("bcb-cambio",1); }
    @Bean public FonteAdapter bcbJuros() { return bcb("bcb-juros",432); }
    @Bean public FonteAdapter bcbIndices() { return bcb("bcb-indices",433); }
}
