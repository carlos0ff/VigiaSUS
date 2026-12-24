package com.saude.vigisus.api.controller;

import com.saude.vigisus.service.mapa.MalhaGeografica;
import com.saude.vigisus.service.mapa.MapaService;
import com.saude.vigisus.service.mapa.PerfilTerritorialService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Mapa nacional: malha oficial do IBGE e camadas de dados por município.
 *
 * <p>Separa geometria de dados de propósito. A malha é grande e quase não
 * muda, então vai com cache longo no navegador; os valores mudam a cada
 * sincronização e são pedidos por camada, só quando o usuário a seleciona.</p>
 */
@RestController
@RequestMapping("/api/mapa")
public class MapaController {

    /** @var malha */
    private final MalhaGeografica malha;
    private final MapaService mapa;
    private final PerfilTerritorialService perfil;

    public MapaController(MalhaGeografica malha, MapaService mapa, PerfilTerritorialService perfil)
    {
        this.malha = malha;
        this.mapa = mapa;
        this.perfil = perfil;
    }

    /**
     * Limites geográficos oficiais.
     *
     * @param nivel {@code municipios} ou {@code ufs}
     * @return GeoJSON com uma feição por localidade, identificada por {@code codarea}
     */
    @GetMapping("/malha/{nivel}")
    public ResponseEntity<byte[]> malha(@PathVariable String nivel,
                                        @RequestHeader(value = "If-None-Match", required = false) String etagCliente) {
        try {
            MalhaGeografica.Malha m = malha.obter(nivel);
            String etag = m.etag();
            if (etag.equals(etagCliente)) {
                return ResponseEntity.status(304).eTag(etag).build();
            }
            // Revalidação a cada hora em vez de um dia de cache cego: se a
            // malha um dia vier errada, o erro não fica preso no navegador.
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("application/geo+json"))
                    .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).mustRevalidate())
                    .eTag(etag)
                    .header("X-Malha-Obtida-Em", m.obtidaEm().toString())
                    .body(m.conteudo());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * @return camadas disponíveis e planejadas, com procedência
     */
    @GetMapping("/camadas")
    public List<MapaService.Camada> camadas() {
        return mapa.camadas();
    }

    /**
     * Valores de uma camada por município e UF.
     *
     * @param codigo código da camada
     * @return os dados, ou 404 se a camada não existir
     */
    @GetMapping("/camadas/{codigo}")
    public ResponseEntity<MapaService.DadosCamada> camada(@PathVariable String codigo) 
    {
        return mapa.dados(codigo).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    /**
     * Painel de um município.
     *
     * @param codigo código IBGE de 7 dígitos
     * @return o painel, ou 404 se o município não estiver na base territorial
     */
    @GetMapping("/municipios/{codigo}")
    public ResponseEntity<MapaService.PainelMunicipio> municipio(@PathVariable Integer codigo) 
    {
        return mapa.municipio(codigo).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    /**
     * Painel de um estado: soma dos municípios dele.
     *
     * @param codigo código IBGE de 2 dígitos
     * @return o painel, ou 404 se a UF não estiver na base territorial
     */
    @GetMapping("/ufs/{codigo}")
    public ResponseEntity<MapaService.PainelUf> uf(@PathVariable Integer codigo)
    {
        return mapa.uf(codigo).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    /**
     * Área, densidade, porte e região de saúde, consultados nas fontes oficiais.
     *
     * @param codigo código IBGE de 7 (município) ou 2 (UF) dígitos
     * @return o perfil, ou 404 se a localidade não estiver na base territorial
     */
    @GetMapping("/perfil/{codigo}")
    public ResponseEntity<PerfilTerritorialService.Perfil> perfil(@PathVariable Integer codigo)
    {
        return perfil.perfil(codigo).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    /**
     * Estabelecimentos ativos de um indicador do CNES num município, lidos agora da API do CNES.
     *
     * @param codigo    código IBGE de 7 dígitos
     * @param indicador código do indicador (ex.: {@code caps})
     * @return a lista; 404 se município ou indicador não existirem; 502 se o CNES falhar
     */
    @GetMapping("/municipios/{codigo}/estabelecimentos")
    public ResponseEntity<?> estabelecimentos(@PathVariable Integer codigo, @RequestParam String indicador)
    {
        try {
            return perfil.estabelecimentos(codigo, indicador).<ResponseEntity<?>>map(ResponseEntity::ok)
                    .orElse(ResponseEntity.notFound().build());
        } catch (IllegalStateException e) {
            return ResponseEntity.status(502).body(Map.of("erro", e.getMessage()));
        }
    }

    /**
     * @return totais nacionais para os cards acima do mapa
     */
    @GetMapping("/resumo")
    public Map<String, Object> resumo() {
        return mapa.resumoNacional();
    }
}
