package com.saude.vigisus.api.controller;

import java.util.Optional;

import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;
import com.saude.vigisus.api.dto.relatorio.RelatorioResponse;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.relatorio.FormatoExportacao;
import com.saude.vigisus.domain.relatorio.Relatorio;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import com.saude.vigisus.repository.relatorio.RelatorioRepository;
import com.saude.vigisus.service.relatorio.RelatorioService;
import java.time.Instant;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(value={"/api/relatorios"})
public class RelatorioController {
    private final RelatorioRepository repository;
    private final IndicadorRepository indicadorRepository;
    private final RelatorioService service;

    public RelatorioController(RelatorioRepository repository, IndicadorRepository indicadorRepository, RelatorioService service) {
        this.repository = repository;
        this.indicadorRepository = indicadorRepository;
        this.service = service;
    }

    @GetMapping
    public List<RelatorioResponse> listar() {
        return this.repository.findAllByOrderByAtualizadoEmDesc().stream().map(RelatorioResponse::de).toList();
    }

    @GetMapping(value={"/formatos"})
    public List<String> formatos() {
        return this.service.formatosDisponiveis().stream().map(Enum::name).toList();
    }

    @GetMapping(value={"/{codigo}"})
    public ResponseEntity<RelatorioResponse> detalhar(@PathVariable String codigo) {
        return this.repository.findByCodigo(codigo).map(RelatorioResponse::de).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @GetMapping(value={"/{codigo}/previa"})
    public ResponseEntity<RelatorioGerado> previa(@PathVariable String codigo) {
        return this.service.gerar(codigo).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @GetMapping(value={"/{codigo}/exportar"})
    public ResponseEntity<byte[]> exportar(@PathVariable String codigo, @RequestParam String formato) throws Exception {
        FormatoExportacao alvo;
        try {
            alvo = FormatoExportacao.valueOf(formato.trim().toUpperCase());
        }
        catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
        return this.service.exportar(codigo, alvo).map(arquivo -> ((ResponseEntity.BodyBuilder)ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"" + arquivo.nome() + "\"")).contentType(MediaType.parseMediaType(arquivo.tipoConteudo())).body(arquivo.conteudo())).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    @Transactional
    public ResponseEntity<RelatorioResponse> criar(@RequestBody PedidoRelatorio pedido) {
        if (pedido.codigo() == null || pedido.codigo().isBlank() || pedido.titulo() == null || pedido.titulo().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        if (this.repository.existsByCodigo(pedido.codigo().trim())) {
            return ResponseEntity.badRequest().build();
        }
        Indicador indicador = this.indicadorRepository.findByCodigo(pedido.indicadorCodigo() != null ? pedido.indicadorCodigo().trim() : "").orElse(null);
        if (indicador == null) {
            return ResponseEntity.badRequest().build();
        }
        Instant agora = Instant.now();
        Relatorio relatorio = this.repository.save(Relatorio.builder().codigo(pedido.codigo().trim()).titulo(pedido.titulo().trim()).descricao(this.textoOuNulo(pedido.descricao())).indicador(indicador).siglaUf(pedido.siglaUf() != null && !pedido.siglaUf().isBlank() ? pedido.siglaUf().trim().toUpperCase() : null).codigoMunicipio(pedido.codigoMunicipio()).periodoInicio(this.textoOuNulo(pedido.periodoInicio())).periodoFim(this.textoOuNulo(pedido.periodoFim())).usarPerCapita(pedido.usarPerCapita()).observacoes(this.textoOuNulo(pedido.observacoes())).criadoEm(agora).atualizadoEm(agora).build());
        return ResponseEntity.ok(RelatorioResponse.de(relatorio));
    }

    @DeleteMapping(value={"/{codigo}"})
    @Transactional
    public ResponseEntity<Void> remover(@PathVariable String codigo) {
        Optional<Relatorio> relatorio = this.repository.findByCodigo(codigo);
        if (relatorio.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        this.repository.delete(relatorio.get());
        return ResponseEntity.noContent().build();
    }

    private String textoOuNulo(String valor) {
        if (valor == null) {
            return null;
        }
        String limpo = valor.trim();
        return limpo.isEmpty() ? null : limpo;
    }

    public record PedidoRelatorio(String codigo, String titulo, String descricao, String indicadorCodigo, String siglaUf, Integer codigoMunicipio, String periodoInicio, String periodoFim, boolean usarPerCapita, String observacoes) {
    }
}

