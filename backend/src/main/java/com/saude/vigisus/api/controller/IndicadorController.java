package com.saude.vigisus.api.controller;

import com.saude.vigisus.api.dto.indicador.ConsultaResponse;
import com.saude.vigisus.api.dto.indicador.IndicadorResponse;
import com.saude.vigisus.api.dto.indicador.SerieResponse;
import com.saude.vigisus.service.indicador.ExploradorService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Explorador de Dados: consulta aos indicadores e aos seus valores agregados.
 *
 * <p>Toda resposta carrega a procedência do número — fonte, órgão, período
 * coberto, data da última atualização e metodologia —, de modo que um resultado
 * copiado ou exportado continue verificável fora da tela.</p>
 */
@RestController
@RequestMapping("/api/indicadores")
public class IndicadorController {

    /** Itens por página quando o cliente não informa. */
    private static final int TAMANHO_PADRAO_PAGINA = 50;

    private final ExploradorService explorador;

    /**
     * @param explorador serviço de consulta
     */
    public IndicadorController(ExploradorService explorador) {
        this.explorador = explorador;
    }

    /**
     * Lista os indicadores cadastrados com a cobertura já importada.
     *
     * @return indicadores em ordem alfabética
     */
    @GetMapping
    public List<IndicadorResponse> listar() {
        return explorador.listar();
    }

    /**
     * Detalha um indicador.
     *
     * @param codigo identificador legível do indicador
     * @return a definição com sua cobertura, ou 404 se o código não existir
     */
    @GetMapping("/{codigo}")
    public ResponseEntity<IndicadorResponse> detalhar(@PathVariable String codigo) {
        return explorador.detalhar(codigo)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Consulta paginada de valores, com filtros territoriais e temporais combináveis.
     *
     * @param codigo         identificador legível do indicador
     * @param uf             sigla da unidade federativa, ou ausente para todas
     * @param municipio      código IBGE de um município, ou ausente para todos
     * @param periodoInicio  período inicial inclusivo, no formato gravado na série
     * @param periodoFim     período final inclusivo
     * @param pagina         índice da página, começando em zero
     * @param tamanho        itens por página
     * @return a página de resultados com os metadados de procedência, ou 404
     */
    @GetMapping("/{codigo}/valores")
    public ResponseEntity<ConsultaResponse> valores(
            @PathVariable String codigo,
            @RequestParam(required = false) String uf,
            @RequestParam(required = false) Integer municipio,
            @RequestParam(required = false) String periodoInicio,
            @RequestParam(required = false) String periodoFim,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + TAMANHO_PADRAO_PAGINA) int tamanho) {

        return explorador
                .consultar(codigo, uf, municipio, periodoInicio, periodoFim, pagina, tamanho)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Série temporal de uma localidade, no formato consumido pelos gráficos.
     *
     * @param codigo     identificador legível do indicador
     * @param localidade código IBGE da localidade
     * @return a série em ordem cronológica, ou 404 se o indicador não existir
     */
    @GetMapping("/{codigo}/serie")
    public ResponseEntity<SerieResponse> serie(
            @PathVariable String codigo,
            @RequestParam Integer localidade) {

        return explorador.serie(codigo, localidade)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}
