package com.saude.vigisus.api.controller;

import com.saude.vigisus.api.dto.alerta.AlertaResponse;
import com.saude.vigisus.api.dto.alerta.PainelAlertasResponse;
import com.saude.vigisus.api.dto.alerta.RegraResponse;
import com.saude.vigisus.domain.alerta.AlertaMonitoramento;
import com.saude.vigisus.domain.alerta.SeveridadeAlerta;
import com.saude.vigisus.domain.alerta.SituacaoAlerta;
import com.saude.vigisus.repository.alerta.AlertaMonitoramentoRepository;
import com.saude.vigisus.repository.alerta.RegraAlertaRepository;
import com.saude.vigisus.service.alerta.AvaliadorRegras;
import com.saude.vigisus.service.alerta.ResultadoAvaliacao;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

/**
 * Monitoramento: regras configuradas e sinais gerados por elas.
 *
 * <p>Os alertas devolvidos aqui são indicações para investigação. Nenhuma rota
 * afirma que houve surto, fraude ou irregularidade — a mudança de situação
 * registra o que a equipe concluiu, inclusive o descarte.</p>
 */
@RestController
@RequestMapping("/api/monitoramento")
public class AlertaMonitoramentoController {

    /** Itens por página quando o cliente não informa. */
    private static final int TAMANHO_PADRAO_PAGINA = 25;

    /** Teto de itens por página, para um filtro largo não derrubar o servidor. */
    private static final int TAMANHO_MAXIMO_PAGINA = 200;

    private final RegraAlertaRepository regraRepository;
    private final AlertaMonitoramentoRepository alertaRepository;
    private final AvaliadorRegras avaliador;

    /**
     * @param regraRepository  regras configuradas
     * @param alertaRepository alertas gerados
     * @param avaliador        motor de avaliação
     */
    public AlertaMonitoramentoController(RegraAlertaRepository regraRepository,
                                         AlertaMonitoramentoRepository alertaRepository,
                                         AvaliadorRegras avaliador) {
        this.regraRepository = regraRepository;
        this.alertaRepository = alertaRepository;
        this.avaliador = avaliador;
    }

    /**
     * Lista as regras configuradas.
     *
     * @return regras em ordem alfabética
     */
    @GetMapping("/regras")
    public List<RegraResponse> regras() {
        return regraRepository.findAllByOrderByNomeAsc().stream()
                .map(RegraResponse::de)
                .toList();
    }

    /**
     * Consolidado dos alertas para os cards do painel.
     *
     * @return totais por situação e por severidade entre os abertos
     */
    @GetMapping("/painel")
    public PainelAlertasResponse painel() {
        return new PainelAlertasResponse(
                alertaRepository.countBySituacao(SituacaoAlerta.ABERTO),
                alertaRepository.countBySituacao(SituacaoAlerta.EM_ANALISE),
                alertaRepository.countBySituacao(SituacaoAlerta.CONFIRMADO),
                alertaRepository.countBySituacao(SituacaoAlerta.DESCARTADO),
                alertaRepository.countBySeveridadeAndSituacao(SeveridadeAlerta.ALTA, SituacaoAlerta.ABERTO),
                alertaRepository.countBySeveridadeAndSituacao(SeveridadeAlerta.MEDIA, SituacaoAlerta.ABERTO),
                alertaRepository.countBySeveridadeAndSituacao(SeveridadeAlerta.BAIXA, SituacaoAlerta.ABERTO),
                regraRepository.countByAtivaTrue());
    }

    /**
     * Consulta paginada de alertas com filtros combináveis.
     *
     * @param situacao   estágio de tratamento, ou ausente para todos
     * @param severidade prioridade, ou ausente para todas
     * @param uf         sigla da unidade federativa, ou ausente para todas
     * @param regra      código da regra, ou ausente para todas
     * @param pagina     índice da página, começando em zero
     * @param tamanho    itens por página
     * @return página de alertas, dos mais severos e recentes para os demais
     */
    @GetMapping("/alertas")
    public PaginaAlertas alertas(
            @RequestParam(required = false) String situacao,
            @RequestParam(required = false) String severidade,
            @RequestParam(required = false) String uf,
            @RequestParam(required = false) String regra,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + TAMANHO_PADRAO_PAGINA) int tamanho) {

        Page<AlertaMonitoramento> resultado = alertaRepository.buscar(
                enumOuNulo(SituacaoAlerta.class, situacao),
                enumOuNulo(SeveridadeAlerta.class, severidade),
                textoOuNulo(uf) != null ? uf.trim().toUpperCase() : null,
                textoOuNulo(regra),
                PageRequest.of(
                        Math.max(pagina, 0),
                        Math.min(Math.max(tamanho, 1), TAMANHO_MAXIMO_PAGINA),
                        Sort.by(Sort.Order.asc("severidade"), Sort.Order.desc("criadoEm"))));

        return new PaginaAlertas(
                resultado.getNumber(),
                resultado.getSize(),
                resultado.getTotalElements(),
                resultado.getTotalPages(),
                resultado.getContent().stream().map(AlertaResponse::de).toList());
    }

    /**
     * Dispara a avaliação de todas as regras habilitadas.
     *
     * <p>Síncrona de propósito: a rodada percorre valores já carregados no banco
     * e termina em segundos, diferente das ingestões, que vão à rede.</p>
     *
     * @return totais da rodada
     */
    @PostMapping("/avaliar")
    public ResultadoAvaliacao avaliar() {
        return avaliador.avaliarTodas();
    }

    /**
     * Dispara a avaliação de uma única regra.
     *
     * @param codigo código da regra
     * @return totais da avaliação, ou 404 se o código não existir
     */
    @PostMapping("/regras/{codigo}/avaliar")
    public ResponseEntity<ResultadoAvaliacao> avaliarRegra(@PathVariable String codigo) {
        return regraRepository.findByCodigo(codigo)
                .map(avaliador::avaliarUma)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Registra o desfecho da investigação de um alerta.
     *
     * @param id       identificador do alerta
     * @param situacao nova situação e observação da equipe
     * @return o alerta atualizado, 404 se não existir, 400 se a situação for inválida
     */
    @PatchMapping("/alertas/{id}")
    @Transactional
    public ResponseEntity<AlertaResponse> atualizarSituacao(
            @PathVariable Long id,
            @RequestBody MudancaSituacao situacao) {

        SituacaoAlerta nova = enumOuNulo(SituacaoAlerta.class, situacao.situacao());
        if (nova == null) return ResponseEntity.badRequest().build();

        return alertaRepository.findById(id)
                .map(alerta -> {
                    alerta.setSituacao(nova);
                    alerta.setObservacao(textoOuNulo(situacao.observacao()));
                    alerta.setAtualizadoEm(Instant.now());
                    return AlertaResponse.de(alertaRepository.save(alerta));
                })
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /** Converte texto em enum, devolvendo nulo para ausente ou desconhecido. */
    private <E extends Enum<E>> E enumOuNulo(Class<E> tipo, String valor) {
        if (textoOuNulo(valor) == null) return null;
        try {
            return Enum.valueOf(tipo, valor.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String textoOuNulo(String valor) {
        if (valor == null) return null;
        String limpo = valor.trim();
        return limpo.isEmpty() ? null : limpo;
    }

    /**
     * Página de alertas devolvida pela consulta.
     *
     * @param pagina         índice da página, começando em zero
     * @param tamanhoPagina  itens por página
     * @param totalElementos total de alertas que atendem aos filtros
     * @param totalPaginas   total de páginas
     * @param alertas        alertas da página
     */
    public record PaginaAlertas(
            int pagina,
            int tamanhoPagina,
            long totalElementos,
            int totalPaginas,
            List<AlertaResponse> alertas) {
    }

    /**
     * Corpo da mudança de situação de um alerta.
     *
     * @param situacao   nova situação
     * @param observacao anotação da equipe sobre o desfecho
     */
    public record MudancaSituacao(String situacao, String observacao) {
    }
}
