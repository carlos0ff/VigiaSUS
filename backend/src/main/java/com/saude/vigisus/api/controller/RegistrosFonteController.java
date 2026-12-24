package com.saude.vigisus.api.controller;

import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.service.fonte.RegistroFonteStore;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/fontes")
public class RegistrosFonteController {
    private final RegistroFonteStore store;
    private final FonteDadosRepository fontes;
    public RegistrosFonteController(RegistroFonteStore store,FonteDadosRepository fontes) {
        this.store=store; this.fontes=fontes;
    }
    @GetMapping("/{codigo}/registros")
    public ResponseEntity<Map<String,Object>> listar(@PathVariable String codigo,
            @RequestParam(defaultValue="1") int pagina) {
        if (pagina<1 || pagina>100000) return ResponseEntity.badRequest().build();
        if (fontes.findByCodigo(codigo).isEmpty()) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(store.listar(codigo,pagina));
    }
}
