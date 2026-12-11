package com.saude.vigisus.api.controller;

import com.saude.vigisus.client.siconfi.SiconfiRreoClient;
import com.saude.vigisus.service.orcamento.OrcamentoService;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping(value={"/api/orcamento"})
public class OrcamentoController {
    private final OrcamentoService servico;

    public OrcamentoController(OrcamentoService servico) {
        this.servico = servico;
    }

    @GetMapping(value={"/entes/{codigo}/exercicios/{exercicio}"})
    public OrcamentoService.Resultado auditar(@PathVariable int codigo, @PathVariable int exercicio, @RequestParam(defaultValue="false") boolean atualizar) {
        try {
            return this.servico.auditar(codigo, exercicio, atualizar);
        }
        catch (IllegalArgumentException e) {
            throw new ResponseStatusException((HttpStatusCode)HttpStatus.BAD_REQUEST, e.getMessage());
        }
        catch (SiconfiRreoClient.SiconfiIndisponivel e) {
            throw new ResponseStatusException((HttpStatusCode)HttpStatus.BAD_GATEWAY, e.getMessage());
        }
    }

    @GetMapping(value={"/demonstrativos/{id}"})
    public ResponseEntity<OrcamentoService.Original> original(@PathVariable long id) {
        return this.servico.original(id).map(o -> new OrcamentoService.Original(o.id(), o.anexo(), o.url(), o.coletadoEm(), o.sha256(), o.integro(), null)).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @GetMapping(value={"/demonstrativos/{id}/original"}, produces={"application/json"})
    public ResponseEntity<String> conteudo(@PathVariable long id) {
        return this.servico.original(id).map(o -> ((ResponseEntity.BodyBuilder)((ResponseEntity.BodyBuilder)((ResponseEntity.BodyBuilder)ResponseEntity.ok().header("X-Sha256", o.sha256())).header("X-Integro", String.valueOf(o.integro()))).header("Content-Disposition", "inline; filename=\"rreo-" + o.id() + ".json\"")).body(o.conteudo())).orElse(ResponseEntity.notFound().build());
    }
}

