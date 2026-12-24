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
import com.saude.vigisus.api.dto.alerta.Procedencia;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.ValorIndicador;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import com.saude.vigisus.repository.indicador.ValorIndicadorRepository;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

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
    private final LocalidadeRepository localidadeRepository;
    private final FonteDadosRepository fonteRepository;
    private final IndicadorRepository indicadorRepository;
    private final ValorIndicadorRepository valorRepository;

    /**
     * @param regraRepository  regras configuradas
     * @param alertaRepository alertas gerados
     * @param avaliador        motor de avaliação
     */
    public AlertaMonitoramentoController(RegraAlertaRepository regraRepository,
                                         AlertaMonitoramentoRepository alertaRepository,
                                         AvaliadorRegras avaliador,
                                         LocalidadeRepository localidadeRepository,
                                         FonteDadosRepository fonteRepository,
                                         IndicadorRepository indicadorRepository,
                                         ValorIndicadorRepository valorRepository) {
        this.localidadeRepository = localidadeRepository;
        this.fonteRepository = fonteRepository;
        this.indicadorRepository = indicadorRepository;
        this.valorRepository = valorRepository;
        this.regraRepository = regraRepository;
        this.alertaRepository = alertaRepository;
        this.avaliador = avaliador;
    }

    /**
     * Lista as regras configuradas.
     * @return regras em ordem alfabética
     */
    @GetMapping("/regras")
    public List<RegraResponse> regras() 
    {
        return regraRepository.findAllByOrderByNomeAsc().stream().map(RegraResponse::de).toList();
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
    @Transactional(readOnly = true)
    public PaginaAlertas alertas(
            @RequestParam(required = false) String situacao,
            @RequestParam(required = false) String severidade,
            @RequestParam(required = false) String uf,
            @RequestParam(required = false) Integer municipio,
            @RequestParam(required = false) String regra,
            @RequestParam(required = false) String periodo,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + TAMANHO_PADRAO_PAGINA) int tamanho) {

        Recorte r = recorte(situacao, severidade, uf, municipio, regra, periodo);
        Page<AlertaMonitoramento> resultado = alertaRepository.buscar(
                r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo(),
                PageRequest.of(
                        Math.max(pagina, 0),
                        Math.min(Math.max(tamanho, 1), TAMANHO_MAXIMO_PAGINA),
                        // O id fecha o empate: sem ele, dois sinais criados no mesmo
                        // instante podem trocar de página e aparecer duas vezes.
                        Sort.by(Sort.Order.asc("severidade"), Sort.Order.desc("criadoEm"), Sort.Order.desc("id"))));

        Map<String, FonteDados> fontes = fontes();
        return new PaginaAlertas(
                resultado.getNumber(),
                resultado.getSize(),
                resultado.getTotalElements(),
                resultado.getTotalPages(),
                resultado.getContent().stream()
                        .map(a -> AlertaResponse.de(a, fontes.get(a.getCodigoFonte()))).toList());
    }

    /**
     * Números do painel para o mesmo recorte da listagem.
     *
     * <p>Não há total financeiro: os valores observados dos sinais têm unidades
     * diferentes (reais por habitante, percentuais, desvios) e somá-los
     * produziria um número sem significado.</p>
     *
     * @return contagens por situação, severidade, UF, município, regra, período, fonte e confiabilidade
     */
    @GetMapping("/resumo")
    @Transactional(readOnly = true)
    public ResumoAlertas resumo(
            @RequestParam(required = false) String situacao,
            @RequestParam(required = false) String severidade,
            @RequestParam(required = false) String uf,
            @RequestParam(required = false) Integer municipio,
            @RequestParam(required = false) String regra,
            @RequestParam(required = false) String periodo) {

        Recorte r = recorte(situacao, severidade, uf, municipio, regra, periodo);
        Map<String, FonteDados> fontes = fontes();

        List<Contagem> porSituacao = alertaRepository.contarPorSituacao(
                        r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo()).stream()
                .map(l -> new Contagem(((SituacaoAlerta) l[0]).name(), ((SituacaoAlerta) l[0]).getRotulo(), null, (Long) l[1]))
                .toList();
        List<Contagem> porSeveridade = alertaRepository.contarPorSeveridade(
                        r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo()).stream()
                .map(l -> new Contagem(((SeveridadeAlerta) l[0]).name(), ((SeveridadeAlerta) l[0]).getRotulo(), null, (Long) l[1]))
                .toList();
        List<Contagem> porUf = alertaRepository.contarPorUf(
                        r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo()).stream()
                .map(l -> new Contagem((String) l[0], (String) l[0], null, (Long) l[1])).toList();
        List<Contagem> porMunicipio = alertaRepository.contarPorMunicipio(
                        r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo(),
                        PageRequest.of(0, 10)).stream()
                .map(l -> new Contagem(String.valueOf(l[0]), (String) l[1], (String) l[2], (Long) l[3])).toList();
        List<Contagem> porRegra = alertaRepository.contarPorRegra(
                        r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo()).stream()
                .map(l -> new Contagem((String) l[0], (String) l[1],
                        ((com.saude.vigisus.domain.alerta.TipoRegra) l[2]).getRotulo(), (Long) l[3])).toList();
        List<Contagem> porPeriodo = alertaRepository.contarPorPeriodo(
                        r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo()).stream()
                .map(l -> new Contagem((String) l[0], (String) l[0], null, (Long) l[1])).toList();
        List<Contagem> porFonte = alertaRepository.contarPorFonte(
                        r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo()).stream()
                .map(l -> {
                    FonteDados f = fontes.get((String) l[0]);
                    return new Contagem((String) l[0], f != null ? f.getNome() : (String) l[0],
                            f != null ? f.getOrgao() : null, (Long) l[1]);
                }).toList();

        long total = porSituacao.stream().mapToLong(Contagem::quantidade).sum();

        // Confiabilidade: sinais sobre a ingestão são registros da plataforma;
        // os que usam valor preliminar estão em validação; o resto é dado oficial.
        long integrados = porRegra.stream()
                .filter(c -> regraRepository.findByCodigo(c.codigo())
                        .map(g -> !g.getTipo().avaliaIndicador()).orElse(false))
                .mapToLong(Contagem::quantidade).sum();
        long emValidacao = alertaRepository.contarPreliminares(
                r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo());
        List<Contagem> porConfiabilidade = new ArrayList<>();
        for (Procedencia.Classificacao c : Procedencia.Classificacao.values()) {
            long q = switch (c) {
                case OFICIAL -> total - integrados - emValidacao;
                case INTEGRADO -> integrados;
                case EM_VALIDACAO -> emValidacao;
                case DEMONSTRATIVO -> 0;
            };
            porConfiabilidade.add(new Contagem(c.name(), c.getRotulo(), null, q));
        }

        return new ResumoAlertas(total, r.descricao(), porSituacao, porSeveridade, porUf, porMunicipio,
                porRegra, porPeriodo, porFonte, porConfiabilidade);
    }

    /**
     * Um sinal com as evidências em que ele se apoia.
     *
     * @param id identificador do sinal
     * @return o sinal, a procedência e os valores importados que o geraram
     */
    @GetMapping("/alertas/{id}")
    @Transactional(readOnly = true)
    public ResponseEntity<DetalheAlerta> detalhe(@PathVariable Long id) {
        Optional<AlertaMonitoramento> encontrado = alertaRepository.findById(id);
        if (encontrado.isEmpty()) return ResponseEntity.notFound().build();
        AlertaMonitoramento alerta = encontrado.get();

        List<Evidencia> evidencias = new ArrayList<>();
        if (alerta.getCodigoIndicador() != null && alerta.getCodigoLocalidade() != null) {
            List<Indicador> indicadores = new ArrayList<>();
            indicadorRepository.findByCodigo(alerta.getCodigoIndicador()).ifPresent(indicadores::add);
            if (alerta.getRegra().getIndicadorComparacao() != null) {
                indicadores.add(alerta.getRegra().getIndicadorComparacao());
            }
            if (!indicadores.isEmpty()) {
                for (ValorIndicador v : valorRepository.deIndicadoresELocalidades(
                        indicadores, List.of(alerta.getCodigoLocalidade()))) {
                    boolean usado = v.getPeriodo().equals(alerta.getPeriodo())
                            || v.getPeriodo().equals(alerta.getPeriodoComparacao());
                    if (!usado) continue;
                    evidencias.add(new Evidencia(v.getIndicador().getCodigo(), v.getIndicador().getNome(),
                            v.getIndicador().getUnidade(), v.getPeriodo(), v.getValor(),
                            v.getDenominadorPopulacional(), v.getSituacao().name(), v.getAtualizadoEm(),
                            v.getSincronizacao() != null ? v.getSincronizacao().getId() : null));
                }
                evidencias.sort(java.util.Comparator.comparing(Evidencia::indicadorNome)
                        .thenComparing(Evidencia::periodo));
            }
        }

        return ResponseEntity.ok(new DetalheAlerta(
                AlertaResponse.de(alerta, fontes().get(alerta.getCodigoFonte())), evidencias));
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
                    AlertaMonitoramento salvo = alertaRepository.save(alerta);
                    return AlertaResponse.de(salvo, fontes().get(salvo.getCodigoFonte()));
                }).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    /** Converte texto em enum, devolvendo nulo para ausente ou desconhecido. */
    /** Fontes do catálogo indexadas por código, para montar a procedência. */
    private Map<String, FonteDados> fontes() {
        return fonteRepository.findAll().stream()
                .collect(Collectors.toMap(FonteDados::getCodigo, Function.identity(), (a, b) -> a));
    }

    /**
     * Valida e normaliza os filtros.
     *
     * <p>UF e município são conferidos contra a base territorial do IBGE: um
     * código que não existe, ou um município que não pertence à UF pedida, é
     * erro do pedido (400) e não uma lista vazia — lista vazia diria "não há
     * sinais ali", o que seria falso.</p>
     */
    private Recorte recorte(String situacao, String severidade, String uf, Integer municipio,
                            String regra, String periodo) {
        String sigla = textoOuNulo(uf) != null ? uf.trim().toUpperCase() : null;
        Localidade estado = null;
        if (sigla != null) {
            String s = sigla;
            estado = localidadeRepository.findByTipoOrderByNomeAsc("UF").stream()
                    .filter(l -> s.equals(l.getSiglaUf())).findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "UF desconhecida: " + s + ". Use a sigla oficial, como SP."));
        }

        Localidade cidade = null;
        if (municipio != null) {
            cidade = localidadeRepository.findById(municipio)
                    .filter(l -> "MUNICIPIO".equals(l.getTipo()))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Município desconhecido: " + municipio + ". Use o código IBGE de 7 dígitos."));
            if (sigla != null && !sigla.equals(cidade.getSiglaUf())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        cidade.getNome() + " pertence a " + cidade.getSiglaUf() + ", não a " + sigla + ".");
            }
        }

        String descricao = cidade != null ? cidade.getNome() + " (" + cidade.getSiglaUf() + ")"
                : estado != null ? estado.getNome() : "Brasil";

        return new Recorte(enumOuNulo(SituacaoAlerta.class, situacao), enumOuNulo(SeveridadeAlerta.class, severidade),
                sigla, municipio, textoOuNulo(regra), textoOuNulo(periodo), descricao);
    }

    private record Recorte(SituacaoAlerta situacao, SeveridadeAlerta severidade, String siglaUf,
                           Integer codigoMunicipio, String regra, String periodo, String descricao) {
    }

    /**
     * @param codigo     chave do grupo (sigla, código IBGE, código da regra...)
     * @param nome       nome exibido
     * @param complemento informação extra do grupo (UF do município, tipo da regra, órgão da fonte)
     * @param quantidade sinais no grupo
     */
    public record Contagem(String codigo, String nome, String complemento, long quantidade) {
    }

    /**
     * @param total             sinais no recorte
     * @param abrangencia       território do recorte, por extenso
     * @param porSituacao       contagem por estágio da investigação
     * @param porSeveridade     contagem por prioridade sugerida
     * @param porUf             contagem por estado
     * @param porMunicipio      dez municípios com mais sinais
     * @param porRegra          contagem por regra (categoria do sinal)
     * @param porPeriodo        contagem por período de referência
     * @param porFonte          contagem por fonte de origem
     * @param porConfiabilidade contagem por classificação de confiabilidade
     */
    public record ResumoAlertas(long total, String abrangencia, List<Contagem> porSituacao,
                                List<Contagem> porSeveridade, List<Contagem> porUf, List<Contagem> porMunicipio,
                                List<Contagem> porRegra, List<Contagem> porPeriodo, List<Contagem> porFonte,
                                List<Contagem> porConfiabilidade) {
    }

    /**
     * Valor importado em que o sinal se apoia.
     *
     * @param indicadorCodigo  indicador
     * @param indicadorNome    nome do indicador
     * @param unidade          unidade do valor
     * @param periodo          período de referência
     * @param valor            valor importado da fonte
     * @param populacao        população usada como denominador, quando há
     * @param situacao         PRELIMINAR, CONSOLIDADO ou REVISADO na fonte
     * @param coletadoEm       quando este valor foi gravado pela importação
     * @param sincronizacaoId  execução de importação que o trouxe
     */
    public record Evidencia(String indicadorCodigo, String indicadorNome, String unidade, String periodo,
                            BigDecimal valor, Long populacao, String situacao, Instant coletadoEm,
                            Long sincronizacaoId) {
    }

    /**
     * @param alerta     o sinal, com a procedência
     * @param evidencias valores importados que o geraram
     */
    public record DetalheAlerta(AlertaResponse alerta, List<Evidencia> evidencias) {
    }

    private <E extends Enum<E>> E enumOuNulo(Class<E> tipo, String valor) 
    {
        if (textoOuNulo(valor) == null) return null;
        try {
            return Enum.valueOf(tipo, valor.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String textoOuNulo(String valor)
    {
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
    public record MudancaSituacao(String situacao, String observacao) 
    {

    }
}
