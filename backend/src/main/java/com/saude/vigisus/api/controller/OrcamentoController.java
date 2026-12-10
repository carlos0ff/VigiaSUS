package com.saude.vigisus.api.controller;

import com.saude.vigisus.client.siconfi.SiconfiRreoClient.SiconfiIndisponivel;
import com.saude.vigisus.service.orcamento.OrcamentoService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/**
 * Auditoria orçamentária de estados e municípios a partir do RREO.
 *
 * <p>Os números vêm do que o próprio ente declarou ao Tesouro Nacional; cada
 * resposta traz a consulta pública de origem e a impressão digital do
 * original, e {@code /demonstrativos/{id}/original} devolve o conteúdo exato
 * usado no cálculo.</p>
 */
@RestController
@RequestMapping("/api/orcamento")
public class OrcamentoController {

    private final OrcamentoService servico;

    public OrcamentoController(OrcamentoService servico) {
        this.servico = servico;
    }

    /**
     * @param codigo    código IBGE do município (7 dígitos) ou do estado (2 dígitos)
     * @param exercicio ano
     * @param atualizar consulta o SICONFI de novo em vez de usar o original guardado
     */
    @GetMapping("/entes/{codigo}/exercicios/{exercicio}")
    public OrcamentoService.Resultado auditar(@PathVariable int codigo, @PathVariable int exercicio,
                                              @RequestParam(defaultValue = "false") boolean atualizar) {
        try {
            return servico.auditar(codigo, exercicio, atualizar);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (SiconfiIndisponivel e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, e.getMessage());
        }
    }

    /** Metadados e verificação de integridade de um original guardado. */
    @GetMapping("/demonstrativos/{id}")
    public ResponseEntity<OrcamentoService.Original> original(@PathVariable long id) {
        return servico.original(id)
                .map(o -> new OrcamentoService.Original(o.id(), o.anexo(), o.url(), o.coletadoEm(), o.sha256(),
                        o.integro(), null))
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /** Conteúdo exato devolvido pelo SICONFI, para conferência. */
    @GetMapping(value = "/demonstrativos/{id}/original", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> conteudo(@PathVariable long id) {
        return servico.original(id)
                .map(o -> ResponseEntity.ok()
                        .header("X-Sha256", o.sha256())
                        .header("X-Integro", String.valueOf(o.integro()))
                        .header("Content-Disposition", "inline; filename=\"rreo-" + o.id() + ".json\"")
                        .body(o.conteudo()))
                .orElse(ResponseEntity.notFound().build());
    }
}
