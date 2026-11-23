package com.saude.vigisus.api.controller;

import com.saude.vigisus.api.dto.indicador.ConsultaResponse;
import com.saude.vigisus.api.dto.indicador.IndicadorResponse;
import com.saude.vigisus.api.dto.indicador.SerieResponse;
import com.saude.vigisus.service.indicador.ExploradorService;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(value={"/api/indicadores"})
public class IndicadorController {
    private static final int TAMANHO_PADRAO_PAGINA = 50;
    private final ExploradorService explorador;

    public IndicadorController(ExploradorService explorador) {
        this.explorador = explorador;
    }

    @GetMapping
    public List<IndicadorResponse> listar() {
        return this.explorador.listar();
    }

    @GetMapping(value={"/{codigo}"})
    public ResponseEntity<IndicadorResponse> detalhar(@PathVariable String codigo) {
        return this.explorador.detalhar(codigo).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @GetMapping(value={"/{codigo}/valores"})
    public ResponseEntity<ConsultaResponse> valores(@PathVariable String codigo, @RequestParam(required=false) String uf, @RequestParam(required=false) Integer municipio, @RequestParam(required=false) String periodoInicio, @RequestParam(required=false) String periodoFim, @RequestParam(defaultValue="0") int pagina, @RequestParam(defaultValue="50") int tamanho) {
        return this.explorador.consultar(codigo, uf, municipio, periodoInicio, periodoFim, pagina, tamanho).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @GetMapping(value={"/{codigo}/serie"})
    public ResponseEntity<SerieResponse> serie(@PathVariable String codigo, @RequestParam Integer localidade) {
        return this.explorador.serie(codigo, localidade).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }
}

