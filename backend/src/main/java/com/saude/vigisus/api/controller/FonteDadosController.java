package com.saude.vigisus.api.controller;

import com.saude.vigisus.api.dto.fonte.CatalogoResumoResponse;
import com.saude.vigisus.api.dto.fonte.FonteResumoResponse;
import com.saude.vigisus.api.dto.fonte.SincronizacaoResponse;
import com.saude.vigisus.domain.fonte.CategoriaFonte;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.StatusFonte;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.service.fonte.SincronizacaoService;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(value={"/api/fontes"})
public class FonteDadosController {
    private static final int LIMITE_HISTORICO = 50;
    private final FonteDadosRepository repository;
    private final SincronizacaoService sincronizacaoService;

    public FonteDadosController(FonteDadosRepository repository, SincronizacaoService sincronizacaoService) {
        this.repository = repository;
        this.sincronizacaoService = sincronizacaoService;
    }

    @GetMapping
    public List<FonteResumoResponse> listar(@RequestParam(required=false) String categoria, @RequestParam(required=false) String status, @RequestParam(required=false) String busca) {
        String termo = busca == null ? null : busca.trim().toLowerCase();
        return this.repository.findAllByOrderByCategoriaAscNomeAsc().stream().filter(f -> categoria == null || f.getCategoria().name().equalsIgnoreCase(categoria)).filter(f -> status == null || f.getStatus().name().equalsIgnoreCase(status)).filter(f -> termo == null || termo.isEmpty() || this.casaComTermo((FonteDados)f, termo)).map(FonteResumoResponse::de).toList();
    }

    @GetMapping(value={"/resumo"})
    public CatalogoResumoResponse resumo() {
        List<FonteDados> fontes = this.repository.findAll();
        Map<CategoriaFonte, Long> porCategoria = fontes.stream().collect(Collectors.groupingBy(FonteDados::getCategoria, Collectors.counting()));
        List<CatalogoResumoResponse.CategoriaContagem> categorias = porCategoria.entrySet().stream().map(e -> new CatalogoResumoResponse.CategoriaContagem(((CategoriaFonte)((Object)((Object)e.getKey()))).name(), ((CategoriaFonte)((Object)((Object)e.getKey()))).getRotulo(), (Long)e.getValue())).sorted(Comparator.comparing(CatalogoResumoResponse.CategoriaContagem::rotulo)).toList();
        return new CatalogoResumoResponse(fontes.size(), this.repository.countByStatus(StatusFonte.ATIVA), this.repository.countByStatus(StatusFonte.COM_FALHA), this.repository.countByStatus(StatusFonte.PENDENTE), this.repository.countByStatus(StatusFonte.DESATIVADA), fontes.stream().map(FonteDados::getRegistrosProcessados).filter(Objects::nonNull).mapToLong(Long::longValue).sum(), categorias);
    }

    @GetMapping(value={"/{codigo}"})
    public ResponseEntity<FonteResumoResponse> detalhar(@PathVariable String codigo) {
        return this.repository.findByCodigo(codigo).map(FonteResumoResponse::de).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @GetMapping(value={"/{codigo}/sincronizacoes"})
    public ResponseEntity<List<SincronizacaoResponse>> historico(@PathVariable String codigo) {
        return this.repository.findByCodigo(codigo).map(fonte -> this.sincronizacaoService.historico((FonteDados)fonte, 50).stream().map(SincronizacaoResponse::de).toList()).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping(value={"/{codigo}/sincronizar"})
    public ResponseEntity<SincronizacaoResponse> sincronizar(@PathVariable String codigo) {
        return this.repository.findByCodigo(codigo).map(fonte -> this.sincronizacaoService.disparar((FonteDados)fonte, "MANUAL")).map(SincronizacaoResponse::de).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping(value={"/{codigo}/testar-conexao"})
    public ResponseEntity<TesteConexao> testarConexao(@PathVariable String codigo) {
        Optional<FonteDados> fonte = this.repository.findByCodigo(codigo);
        if (fonte.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return this.sincronizacaoService.adaptadorDe(codigo).map(adapter -> {
            try {
                boolean ok = adapter.testarConexao();
                return new TesteConexao(ok, ok ? "Origem respondeu normalmente." : "Origem n\u00e3o respondeu como esperado.");
            }
            catch (Exception e) {
                return new TesteConexao(false, e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.ok(new TesteConexao(false, "Fonte catalogada, sem adaptador de ingest\u00e3o implementado.")));
    }

    @GetMapping(value={"/sincronizacoes/recentes"})
    public List<SincronizacaoResponse> historicoGeral() {
        return this.sincronizacaoService.historicoGeral(50).stream().map(SincronizacaoResponse::de).toList();
    }

    private boolean casaComTermo(FonteDados fonte, String termo) {
        return fonte.getNome().toLowerCase().contains(termo) || fonte.getOrgao().toLowerCase().contains(termo) || fonte.getDescricao() != null && fonte.getDescricao().toLowerCase().contains(termo);
    }

    public record TesteConexao(boolean conectado, String mensagem) {
    }
}

