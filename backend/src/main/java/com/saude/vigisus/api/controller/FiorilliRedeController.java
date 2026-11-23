package com.saude.vigisus.api.controller;

import com.saude.vigisus.api.dto.fonte.FonteResumoResponse;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.service.fonte.FiorilliFila;
import com.saude.vigisus.service.fonte.FiorilliPortais;
import com.saude.vigisus.service.fonte.SincronizacaoService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(value={"/api/fontes/fiorilli"})
public class FiorilliRedeController {
    private final FonteDadosRepository fontes;
    private final SincronizacaoService sincronizacao;
    private final FiorilliFila fila;

    public FiorilliRedeController(FonteDadosRepository fontes, SincronizacaoService sincronizacao, FiorilliFila fila) {
        this.fontes = fontes;
        this.sincronizacao = sincronizacao;
        this.fila = fila;
    }

    @GetMapping(value={"/cobertura"})
    public Map<String, Object> cobertura() {
        List<CoberturaPortal> portais = FiorilliPortais.carregar().stream().map(p -> new CoberturaPortal(p.id(), p.nome(), p.entidades(), p.base(), p.provedor(), p.uf(), p.diretorio(), List.of("contratos", "licitacoes").stream().flatMap(t -> this.fontes.findByCodigo(p.codigo((String)t)).stream()).map(FonteResumoResponse::de).toList())).toList();
        long coletados = portais.stream().filter(p -> p.fontes().stream().anyMatch(f -> f.ultimaSincronizacao() != null)).count();
        return Map.of("diretorio", "https://fiorilli.com.br/representantes", "portais", portais, "totalPortais", portais.size(), "portaisColetados", coletados, "fila", this.fila.resumo(), "nacional", this.fontes.findByCodigo("fiorilli-pncp-brasil").map(FonteResumoResponse::de).orElse(null), "limite", "Consulta nacional Fiorilli pelo PNCP e coleta direta por instala\u00e7\u00e3o. Os portais locais ainda est\u00e3o em mapeamento, sem alega\u00e7\u00e3o de cobertura integral.");
    }

    @PostMapping(value={"/sincronizar"})
    public Map<String, Object> sincronizar() {
        return Map.of("fontesEnfileiradas", this.fila.enfileirar(), "fila", this.fila.resumo());
    }

    public record CoberturaPortal(String id, String nome, List<String> entidades, String origem, String provedor, String uf, String diretorio, List<FonteResumoResponse> fontes) {
    }
}

