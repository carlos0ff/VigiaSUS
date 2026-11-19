package com.saude.vigisus.api.controller;

import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Vocabulário territorial da plataforma: UFs e municípios do IBGE.
 *
 * <p>Alimenta os filtros territoriais do Explorador de Dados e fornece a
 * população usada como denominador das taxas.</p>
 */
@RestController
@RequestMapping("/api/localidades")
public class LocalidadeController {

    private final LocalidadeRepository repository;

    /**
     * @param repository repositório de localidades
     */
    public LocalidadeController(LocalidadeRepository repository) {
        this.repository = repository;
    }

    /**
     * @return as unidades federativas cadastradas, em ordem alfabética
     */
    @GetMapping("/ufs")
    public List<Localidade> ufs() {
        return repository.findByTipoOrderByNomeAsc("UF");
    }

    /**
     * Lista municípios, opcionalmente restritos a uma UF.
     *
     * @param uf sigla da unidade federativa, ou nulo para todos os municípios
     * @return municípios em ordem alfabética
     */
    @GetMapping("/municipios")
    public List<Localidade> municipios(@RequestParam(required = false) String uf) {
        if (uf == null || uf.isBlank()) {
            return repository.findByTipoOrderByNomeAsc("MUNICIPIO");
        }
        return repository.findByTipoAndSiglaUfOrderByNomeAsc("MUNICIPIO", uf.toUpperCase());
    }

    /**
     * Busca de municípios para os campos de filtro.
     *
     * @param q  trecho do nome (com ou sem acento) ou código IBGE
     * @param uf restringe a uma UF, opcional
     * @return até 12 municípios, os que começam pelo termo e os mais populosos primeiro
     */
    @GetMapping("/municipios/busca")
    public List<Localidade> buscarMunicipios(@RequestParam String q,
                                             @RequestParam(required = false) String uf) {
        String limpo = q == null ? "" : q.trim();
        if (limpo.length() < 2) return List.of();

        String semAcento = java.text.Normalizer.normalize(limpo.toLowerCase(), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                // % e _ são curingas do LIKE: digitados pelo usuário, valem como texto.
                .replace("\\", "").replace("%", "").replace("_", "");
        Integer codigo = limpo.matches("\\d{7}") ? Integer.valueOf(limpo) : null;
        String sigla = uf == null || uf.isBlank() ? null : uf.trim().toUpperCase();

        return repository.buscarMunicipios("%" + semAcento + "%", codigo, sigla, 12);
    }

    /**
     * Contagem do que já foi importado, usada para indicar base territorial vazia.
     *
     * @return totais de UFs e municípios cadastrados
     */
    @GetMapping("/resumo")
    public ResumoTerritorial resumo() {
        return new ResumoTerritorial(
                repository.countByTipo("UF"),
                repository.countByTipo("MUNICIPIO"));
    }

    /**
     * Totais da base territorial.
     *
     * @param ufs        unidades federativas cadastradas
     * @param municipios municípios cadastrados
     */
    public record ResumoTerritorial(long ufs, long municipios) 
    {
        
    }
}
