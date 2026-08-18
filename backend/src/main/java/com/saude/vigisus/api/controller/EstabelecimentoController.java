package com.saude.vigisus.api.controller;

import com.saude.vigisus.api.dto.AnaliseResponse;
import com.saude.vigisus.service.EstabelecimentoService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Endpoint de análise de estabelecimentos de saúde por código CNES.
 *
 * <p>Delega ao {@link com.saude.vigisus.service.EstabelecimentoService} toda a lógica
 * de busca, persistência e detecção de alertas.</p>
 */
@RestController
@RequestMapping("/api/estabelecimentos")
public class EstabelecimentoController {

    private final EstabelecimentoService service;

    /**
     * @param service serviço principal de análise de estabelecimentos
     */
    public EstabelecimentoController(EstabelecimentoService service) {
        this.service = service;
    }

    /**
     * Analisa um estabelecimento consultando CNES, BNAFAR, Transparência e TCU.
     *
     * @param codigoCnes código CNES de 7 dígitos do estabelecimento
     * @return {@code 200} com {@link AnaliseResponse} ou {@code 404} se o CNES não existir
     */
    @GetMapping("/{codigoCnes}")
    public ResponseEntity<AnaliseResponse> analisar(@PathVariable String codigoCnes) {
        return service.analisar(codigoCnes).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }
}
