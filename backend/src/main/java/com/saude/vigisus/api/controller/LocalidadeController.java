package com.saude.vigisus.api.controller;

import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import java.text.Normalizer;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(value={"/api/localidades"})
public class LocalidadeController {
    private final LocalidadeRepository repository;

    public LocalidadeController(LocalidadeRepository repository) {
        this.repository = repository;
    }

    @GetMapping(value={"/ufs"})
    public List<Localidade> ufs() {
        return this.repository.findByTipoOrderByNomeAsc("UF");
    }

    @GetMapping(value={"/municipios"})
    public List<Localidade> municipios(@RequestParam(required=false) String uf) {
        if (uf == null || uf.isBlank()) {
            return this.repository.findByTipoOrderByNomeAsc("MUNICIPIO");
        }
        return this.repository.findByTipoAndSiglaUfOrderByNomeAsc("MUNICIPIO", uf.toUpperCase());
    }

    @GetMapping(value={"/municipios/busca"})
    public List<Localidade> buscarMunicipios(@RequestParam String q, @RequestParam(required=false) String uf) {
        String limpo;
        String string = limpo = q == null ? "" : q.trim();
        if (limpo.length() < 2) {
            return List.of();
        }
        String semAcento = Normalizer.normalize(limpo.toLowerCase(), Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace("\\", "").replace("%", "").replace("_", "");
        Integer codigo = limpo.matches("\\d{7}") ? Integer.valueOf(limpo) : null;
        String sigla = uf == null || uf.isBlank() ? null : uf.trim().toUpperCase();
        return this.repository.buscarMunicipios("%" + semAcento + "%", codigo, sigla, 12);
    }

    @GetMapping(value={"/resumo"})
    public ResumoTerritorial resumo() {
        return new ResumoTerritorial(this.repository.countByTipo("UF"), this.repository.countByTipo("MUNICIPIO"));
    }

    public record ResumoTerritorial(long ufs, long municipios) {
    }
}

