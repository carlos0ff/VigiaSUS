package com.saude.vigisus.api.controller;

import com.saude.vigisus.service.mapa.MalhaGeografica;
import com.saude.vigisus.service.mapa.MapaService;
import com.saude.vigisus.service.mapa.PerfilTerritorialService;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(value={"/api/mapa"})
public class MapaController {
    private final MalhaGeografica malha;
    private final MapaService mapa;
    private final PerfilTerritorialService perfil;

    public MapaController(MalhaGeografica malha, MapaService mapa, PerfilTerritorialService perfil) {
        this.malha = malha;
        this.mapa = mapa;
        this.perfil = perfil;
    }

    @GetMapping(value={"/malha/{nivel}"})
    public ResponseEntity<byte[]> malha(@PathVariable String nivel, @RequestHeader(value="If-None-Match", required=false) String etagCliente) {
        try {
            MalhaGeografica.Malha m = this.malha.obter(nivel);
            String etag = m.etag();
            if (etag.equals(etagCliente)) {
                return ((ResponseEntity.BodyBuilder)ResponseEntity.status(304).eTag(etag)).build();
            }
            return ((ResponseEntity.BodyBuilder)((ResponseEntity.BodyBuilder)((ResponseEntity.BodyBuilder)ResponseEntity.ok().contentType(MediaType.parseMediaType("application/geo+json")).cacheControl(CacheControl.maxAge(Duration.ofHours(1L)).mustRevalidate())).eTag(etag)).header("X-Malha-Obtida-Em", m.obtidaEm().toString())).body(m.conteudo());
        }
        catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping(value={"/camadas"})
    public List<MapaService.Camada> camadas() {
        return this.mapa.camadas();
    }

    @GetMapping(value={"/camadas/{codigo}"})
    public ResponseEntity<MapaService.DadosCamada> camada(@PathVariable String codigo) {
        return this.mapa.dados(codigo).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @GetMapping(value={"/municipios/{codigo}"})
    public ResponseEntity<MapaService.PainelMunicipio> municipio(@PathVariable Integer codigo) {
        return this.mapa.municipio(codigo).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @GetMapping(value={"/ufs/{codigo}"})
    public ResponseEntity<MapaService.PainelUf> uf(@PathVariable Integer codigo) {
        return this.mapa.uf(codigo).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @GetMapping(value={"/perfil/{codigo}"})
    public ResponseEntity<PerfilTerritorialService.Perfil> perfil(@PathVariable Integer codigo) {
        return this.perfil.perfil(codigo).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @GetMapping(value={"/municipios/{codigo}/estabelecimentos"})
    public ResponseEntity<?> estabelecimentos(@PathVariable Integer codigo, @RequestParam String indicador) {
        try {
            return this.perfil.estabelecimentos(codigo, indicador).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
        }
        catch (IllegalStateException e) {
            return ResponseEntity.status(502).body(Map.of("erro", e.getMessage()));
        }
    }

    @GetMapping(value={"/resumo"})
    public Map<String, Object> resumo() {
        return this.mapa.resumoNacional();
    }
}

