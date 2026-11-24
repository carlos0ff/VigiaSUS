package com.saude.vigisus.api.controller;

import com.saude.vigisus.api.dto.fonte.CatalogoResumoResponse;
import com.saude.vigisus.api.dto.fonte.FonteResumoResponse;
import com.saude.vigisus.api.dto.fonte.SincronizacaoResponse;
import com.saude.vigisus.domain.fonte.CategoriaFonte;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.StatusFonte;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.service.fonte.SincronizacaoService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Central de Fontes: catálogo das bases públicas e controle das ingestões.
 *
 * <p>Expõe o cadastro completo — integradas e apenas catalogadas — com o órgão
 * responsável, o método de integração, a frequência declarada e o resultado da
 * última sincronização, de modo que a interface nunca precise inventar
 * procedência para um dado exibido.</p>
 */
@RestController
@RequestMapping("/api/fontes")
public class FonteDadosController {

    /** Limite de execuções devolvidas pelas rotas de histórico. */
    private static final int LIMITE_HISTORICO = 50;

    private final FonteDadosRepository repository;
    private final SincronizacaoService sincronizacaoService;

    /**
     * @param repository           catálogo de fontes
     * @param sincronizacaoService orquestrador das ingestões
     */
    public FonteDadosController(FonteDadosRepository repository, SincronizacaoService sincronizacaoService) {
        this.repository = repository;
        this.sincronizacaoService = sincronizacaoService;
    }

    /**
     * Lista as fontes catalogadas, opcionalmente filtradas.
     *
     * @param categoria chave de {@link CategoriaFonte}, ou nulo para todas
     * @param status    chave de {@link StatusFonte}, ou nulo para todos
     * @param busca     termo livre aplicado a nome, órgão e descrição
     * @return fontes ordenadas por categoria e nome
     */
    @GetMapping
    public List<FonteResumoResponse> listar(
            @RequestParam(required = false) String categoria,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String busca) {

        String termo = busca == null ? null : busca.trim().toLowerCase();

        return repository.findAllByOrderByCategoriaAscNomeAsc().stream()
                .filter(f -> categoria == null || f.getCategoria().name().equalsIgnoreCase(categoria))
                .filter(f -> status == null || f.getStatus().name().equalsIgnoreCase(status))
                .filter(f -> termo == null || termo.isEmpty() || casaComTermo(f, termo))
                .map(FonteResumoResponse::de)
                .toList();
    }

    /**
     * Consolidado do catálogo para os cards do painel.
     *
     * @return totais por status, soma de registros e contagem por categoria
     */
    @GetMapping("/resumo")
    public CatalogoResumoResponse resumo() {
        List<FonteDados> fontes = repository.findAll();

        Map<CategoriaFonte, Long> porCategoria = fontes.stream()
                .collect(java.util.stream.Collectors.groupingBy(
                        FonteDados::getCategoria, java.util.stream.Collectors.counting()));

        List<CatalogoResumoResponse.CategoriaContagem> categorias = porCategoria.entrySet().stream()
                .map(e -> new CatalogoResumoResponse.CategoriaContagem(
                        e.getKey().name(), e.getKey().getRotulo(), e.getValue()))
                .sorted(Comparator.comparing(CatalogoResumoResponse.CategoriaContagem::rotulo))
                .toList();

        return new CatalogoResumoResponse(
                fontes.size(),
                repository.countByStatus(StatusFonte.ATIVA),
                repository.countByStatus(StatusFonte.COM_FALHA),
                repository.countByStatus(StatusFonte.PENDENTE),
                repository.countByStatus(StatusFonte.DESATIVADA),
                fontes.stream()
                        .map(FonteDados::getRegistrosProcessados)
                        .filter(java.util.Objects::nonNull)
                        .mapToLong(Long::longValue)
                        .sum(),
                categorias);
    }

    /**
     * Detalha uma fonte específica.
     *
     * @param codigo identificador legível da fonte
     * @return a fonte, ou 404 se o código não existir
     */
    @GetMapping("/{codigo}")
    public ResponseEntity<FonteResumoResponse> detalhar(@PathVariable String codigo) {
        return repository.findByCodigo(codigo)
                .map(FonteResumoResponse::de)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Histórico de ingestões de uma fonte.
     *
     * @param codigo identificador legível da fonte
     * @return execuções da mais recente para a mais antiga, ou 404 se o código não existir
     */
    @GetMapping("/{codigo}/sincronizacoes")
    public ResponseEntity<List<SincronizacaoResponse>> historico(@PathVariable String codigo) {
        return repository.findByCodigo(codigo)
                .map(fonte -> sincronizacaoService.historico(fonte, LIMITE_HISTORICO).stream()
                        .map(SincronizacaoResponse::de)
                        .toList())
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Dispara a ingestão de uma fonte.
     *
     * <p>Retorna assim que a execução é registrada: o processamento segue em
     * segundo plano e o progresso é acompanhado pelo histórico.</p>
     *
     * @param codigo identificador legível da fonte
     * @return a execução criada, ou 404 se o código não existir
     */
    @PostMapping("/{codigo}/sincronizar")
    public ResponseEntity<SincronizacaoResponse> sincronizar(@PathVariable String codigo) {
        return repository.findByCodigo(codigo)
                .map(fonte -> sincronizacaoService.disparar(fonte, "MANUAL"))
                .map(SincronizacaoResponse::de)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Testa a conexão com a origem oficial, sem gravar nada.
     *
     * @param codigo identificador legível da fonte
     * @return resultado do teste, ou 404 se o código não existir
     */
    @PostMapping("/{codigo}/testar-conexao")
    public ResponseEntity<TesteConexao> testarConexao(@PathVariable String codigo) {
        Optional<FonteDados> fonte = repository.findByCodigo(codigo);
        if (fonte.isEmpty()) return ResponseEntity.notFound().build();

        return sincronizacaoService.adaptadorDe(codigo)
                .map(adapter -> {
                    try {
                        boolean ok = adapter.testarConexao();
                        return new TesteConexao(ok, ok
                                ? "Origem respondeu normalmente."
                                : "Origem não respondeu como esperado.");
                    } catch (Exception e) {
                        return new TesteConexao(false,
                                e.getClass().getSimpleName() + ": " + e.getMessage());
                    }
                })
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.ok(new TesteConexao(false,
                        "Fonte catalogada, sem adaptador de ingestão implementado.")));
    }

    /**
     * Histórico consolidado de todas as fontes.
     *
     * @return execuções mais recentes da plataforma
     */
    @GetMapping("/sincronizacoes/recentes")
    public List<SincronizacaoResponse> historicoGeral() {
        return sincronizacaoService.historicoGeral(LIMITE_HISTORICO).stream()
                .map(SincronizacaoResponse::de)
                .toList();
    }

    /** Verifica se o termo de busca aparece no nome, no órgão ou na descrição. */
    private boolean casaComTermo(FonteDados fonte, String termo) {
        return fonte.getNome().toLowerCase().contains(termo)
                || fonte.getOrgao().toLowerCase().contains(termo)
                || (fonte.getDescricao() != null && fonte.getDescricao().toLowerCase().contains(termo));
    }

    /**
     * Resultado de um teste de conexão com a origem oficial.
     *
     * @param conectado {@code true} se a origem respondeu
     * @param mensagem  detalhe legível do resultado
     */
    public record TesteConexao(boolean conectado, String mensagem) {
    }
}
