package com.saude.vigisus.api.controller;

import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;
import com.saude.vigisus.api.dto.relatorio.RelatorioResponse;
import com.saude.vigisus.domain.relatorio.FormatoExportacao;
import com.saude.vigisus.domain.relatorio.Relatorio;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import com.saude.vigisus.repository.relatorio.RelatorioRepository;
import com.saude.vigisus.service.relatorio.RelatorioService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

/**
 * Relatórios analíticos: definição, pré-visualização e exportação.
 *
 * <p>Toda saída — tela, CSV, XLSX ou PDF — carrega fonte, órgão, período
 * coberto, data da última sincronização, metodologia e as limitações apuradas
 * sobre aquele recorte.</p>
 */
@RestController
@RequestMapping("/api/relatorios")
public class RelatorioController {

    private final RelatorioRepository repository;
    private final IndicadorRepository indicadorRepository;
    private final RelatorioService service;

    /**
     * @param repository          definições salvas
     * @param indicadorRepository catálogo de indicadores, para resolver o alvo
     * @param service             montagem e exportação
     */
    public RelatorioController(RelatorioRepository repository,
                               IndicadorRepository indicadorRepository,
                               RelatorioService service) {
        this.repository = repository;
        this.indicadorRepository = indicadorRepository;
        this.service = service;
    }

    /**
     * @return relatórios salvos, do mais recente para o mais antigo
     */
    @GetMapping
    public List<RelatorioResponse> listar() {
        return repository.findAllByOrderByAtualizadoEmDesc().stream()
                .map(RelatorioResponse::de)
                .toList();
    }

    /**
     * @return formatos de exportação com exportador implementado
     */
    @GetMapping("/formatos")
    public List<String> formatos() {
        return service.formatosDisponiveis().stream()
                .map(Enum::name)
                .toList();
    }

    /**
     * Detalha uma definição salva.
     *
     * @param codigo identificador legível do relatório
     * @return a definição, ou 404 se o código não existir
     */
    @GetMapping("/{codigo}")
    public ResponseEntity<RelatorioResponse> detalhar(@PathVariable String codigo) {
        return repository.findByCodigo(codigo)
                .map(RelatorioResponse::de)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Monta o relatório sobre os valores correntes, sem gerar arquivo.
     *
     * @param codigo identificador legível do relatório
     * @return o relatório montado, ou 404 se o código não existir
     */
    @GetMapping("/{codigo}/previa")
    public ResponseEntity<RelatorioGerado> previa(@PathVariable String codigo) {
        return service.gerar(codigo)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Exporta o relatório como arquivo.
     *
     * @param codigo  identificador legível do relatório
     * @param formato {@code CSV}, {@code XLSX} ou {@code PDF}
     * @return o arquivo para download, 404 se o relatório não existir,
     *         400 se o formato for desconhecido
     */
    @GetMapping("/{codigo}/exportar")
    public ResponseEntity<byte[]> exportar(@PathVariable String codigo,
                                           @RequestParam String formato) throws Exception {

        FormatoExportacao alvo;
        try {
            alvo = FormatoExportacao.valueOf(formato.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }

        return service.exportar(codigo, alvo)
                .map(arquivo -> ResponseEntity.ok()
                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                "attachment; filename=\"" + arquivo.nome() + "\"")
                        .contentType(MediaType.parseMediaType(arquivo.tipoConteudo()))
                        .body(arquivo.conteudo()))
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Cria uma definição de relatório.
     *
     * @param pedido dados da definição
     * @return o relatório criado, 400 se o indicador não existir ou o código repetir
     */
    @PostMapping
    @Transactional
    public ResponseEntity<RelatorioResponse> criar(@RequestBody PedidoRelatorio pedido) {
        if (pedido.codigo() == null || pedido.codigo().isBlank()
                || pedido.titulo() == null || pedido.titulo().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        if (repository.existsByCodigo(pedido.codigo().trim())) {
            return ResponseEntity.badRequest().build();
        }

        var indicador = indicadorRepository.findByCodigo(
                pedido.indicadorCodigo() != null ? pedido.indicadorCodigo().trim() : "").orElse(null);
        if (indicador == null) return ResponseEntity.badRequest().build();

        Instant agora = Instant.now();
        Relatorio relatorio = repository.save(Relatorio.builder()
                .codigo(pedido.codigo().trim())
                .titulo(pedido.titulo().trim())
                .descricao(textoOuNulo(pedido.descricao()))
                .indicador(indicador)
                .siglaUf(pedido.siglaUf() != null && !pedido.siglaUf().isBlank()
                        ? pedido.siglaUf().trim().toUpperCase() : null)
                .codigoMunicipio(pedido.codigoMunicipio())
                .periodoInicio(textoOuNulo(pedido.periodoInicio()))
                .periodoFim(textoOuNulo(pedido.periodoFim()))
                .usarPerCapita(pedido.usarPerCapita())
                .observacoes(textoOuNulo(pedido.observacoes()))
                .criadoEm(agora)
                .atualizadoEm(agora)
                .build());

        return ResponseEntity.ok(RelatorioResponse.de(relatorio));
    }

    /**
     * Remove uma definição de relatório.
     *
     * @param codigo identificador legível do relatório
     * @return 204 na remoção, 404 se o código não existir
     */
    @DeleteMapping("/{codigo}")
    @Transactional
    public ResponseEntity<Void> remover(@PathVariable String codigo) {
        return repository.findByCodigo(codigo)
                .map(relatorio -> {
                    repository.delete(relatorio);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private String textoOuNulo(String valor) {
        if (valor == null) return null;
        String limpo = valor.trim();
        return limpo.isEmpty() ? null : limpo;
    }

    /**
     * Corpo da criação de um relatório.
     *
     * @param codigo          identificador legível
     * @param titulo          título impresso no documento
     * @param descricao       objetivo do relatório
     * @param indicadorCodigo indicador analisado
     * @param siglaUf         recorte por unidade federativa
     * @param codigoMunicipio recorte por município
     * @param periodoInicio   período inicial do recorte
     * @param periodoFim      período final do recorte
     * @param usarPerCapita   apresentar os valores por habitante
     * @param observacoes     anotações do autor
     */
    public record PedidoRelatorio(
            String codigo,
            String titulo,
            String descricao,
            String indicadorCodigo,
            String siglaUf,
            Integer codigoMunicipio,
            String periodoInicio,
            String periodoFim,
            boolean usarPerCapita,
            String observacoes) {
    }
}
