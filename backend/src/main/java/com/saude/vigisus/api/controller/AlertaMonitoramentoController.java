package com.saude.vigisus.api.controller;

import com.saude.vigisus.api.dto.alerta.AlertaResponse;
import com.saude.vigisus.api.dto.alerta.PainelAlertasResponse;
import com.saude.vigisus.api.dto.alerta.Procedencia;
import com.saude.vigisus.api.dto.alerta.RegraResponse;
import com.saude.vigisus.domain.alerta.AlertaEvento;
import com.saude.vigisus.domain.alerta.AlertaMonitoramento;
import com.saude.vigisus.domain.alerta.SeveridadeAlerta;
import com.saude.vigisus.domain.alerta.SituacaoAlerta;
import com.saude.vigisus.domain.alerta.TipoRegra;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.ValorIndicador;
import com.saude.vigisus.repository.alerta.AlertaEventoRepository;
import com.saude.vigisus.repository.alerta.AlertaMonitoramentoRepository;
import com.saude.vigisus.repository.alerta.RegraAlertaRepository;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import com.saude.vigisus.repository.indicador.ValorIndicadorRepository;
import com.saude.vigisus.service.alerta.AvaliadorRegras;
import com.saude.vigisus.service.alerta.ResultadoAvaliacao;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping(value={"/api/monitoramento"})
public class AlertaMonitoramentoController {
    private static final int TAMANHO_PADRAO_PAGINA = 25;
    private static final int TAMANHO_MAXIMO_PAGINA = 200;
    private final RegraAlertaRepository regraRepository;
    private final AlertaMonitoramentoRepository alertaRepository;
    private final AvaliadorRegras avaliador;
    private final LocalidadeRepository localidadeRepository;
    private final FonteDadosRepository fonteRepository;
    private final IndicadorRepository indicadorRepository;
    private final ValorIndicadorRepository valorRepository;
    private final AlertaEventoRepository eventoRepository;

    public AlertaMonitoramentoController(RegraAlertaRepository regraRepository, AlertaMonitoramentoRepository alertaRepository, AvaliadorRegras avaliador, LocalidadeRepository localidadeRepository, FonteDadosRepository fonteRepository, IndicadorRepository indicadorRepository, ValorIndicadorRepository valorRepository, AlertaEventoRepository eventoRepository) {
        this.eventoRepository = eventoRepository;
        this.localidadeRepository = localidadeRepository;
        this.fonteRepository = fonteRepository;
        this.indicadorRepository = indicadorRepository;
        this.valorRepository = valorRepository;
        this.regraRepository = regraRepository;
        this.alertaRepository = alertaRepository;
        this.avaliador = avaliador;
    }

    @GetMapping(value={"/regras"})
    public List<RegraResponse> regras() {
        return this.regraRepository.findAllByOrderByNomeAsc().stream().map(RegraResponse::de).toList();
    }

    @GetMapping(value={"/painel"})
    public PainelAlertasResponse painel() {
        return new PainelAlertasResponse(this.alertaRepository.countBySituacao(SituacaoAlerta.ABERTO), this.alertaRepository.countBySituacao(SituacaoAlerta.EM_ANALISE), this.alertaRepository.countBySituacao(SituacaoAlerta.CONFIRMADO), this.alertaRepository.countBySituacao(SituacaoAlerta.DESCARTADO), this.alertaRepository.countBySeveridadeAndSituacao(SeveridadeAlerta.ALTA, SituacaoAlerta.ABERTO), this.alertaRepository.countBySeveridadeAndSituacao(SeveridadeAlerta.MEDIA, SituacaoAlerta.ABERTO), this.alertaRepository.countBySeveridadeAndSituacao(SeveridadeAlerta.BAIXA, SituacaoAlerta.ABERTO), this.regraRepository.countByAtivaTrue());
    }

    @GetMapping(value={"/alertas"})
    @Transactional(readOnly=true)
    public PaginaAlertas alertas(@RequestParam(required=false) String situacao, @RequestParam(required=false) String severidade, @RequestParam(required=false) String uf, @RequestParam(required=false) Integer municipio, @RequestParam(required=false) String regra, @RequestParam(required=false) String periodo, @RequestParam(defaultValue="0") int pagina, @RequestParam(defaultValue="25") int tamanho) {
        Recorte r = this.recorte(situacao, severidade, uf, municipio, regra, periodo);
        Page<AlertaMonitoramento> resultado = this.alertaRepository.buscar(r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo(), PageRequest.of(Math.max(pagina, 0), Math.min(Math.max(tamanho, 1), 200), Sort.by(Sort.Order.asc("severidade"), Sort.Order.desc("criadoEm"), Sort.Order.desc("id"))));
        Map<String, FonteDados> fontes = this.fontes();
        return new PaginaAlertas(resultado.getNumber(), resultado.getSize(), resultado.getTotalElements(), resultado.getTotalPages(), resultado.getContent().stream().map(a -> AlertaResponse.de(a, (FonteDados)fontes.get(a.getCodigoFonte()))).toList());
    }

    @GetMapping(value={"/resumo"})
    @Transactional(readOnly=true)
    public ResumoAlertas resumo(@RequestParam(required=false) String situacao, @RequestParam(required=false) String severidade, @RequestParam(required=false) String uf, @RequestParam(required=false) Integer municipio, @RequestParam(required=false) String regra, @RequestParam(required=false) String periodo) {
        Recorte r = this.recorte(situacao, severidade, uf, municipio, regra, periodo);
        Map<String, FonteDados> fontes = this.fontes();
        List<Contagem> porSituacao = this.alertaRepository.contarPorSituacao(r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo()).stream().map(l -> new Contagem(((SituacaoAlerta)((Object)((Object)l[0]))).name(), ((SituacaoAlerta)((Object)((Object)l[0]))).getRotulo(), null, (Long)l[1])).toList();
        List<Contagem> porSeveridade = this.alertaRepository.contarPorSeveridade(r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo()).stream().map(l -> new Contagem(((SeveridadeAlerta)((Object)((Object)l[0]))).name(), ((SeveridadeAlerta)((Object)((Object)l[0]))).getRotulo(), null, (Long)l[1])).toList();
        List<Contagem> porUf = this.alertaRepository.contarPorUf(r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo()).stream().map(l -> new Contagem((String)l[0], (String)l[0], null, (Long)l[1])).toList();
        List<Contagem> porMunicipio = this.alertaRepository.contarPorMunicipio(r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo(), PageRequest.of(0, 10)).stream().map(l -> new Contagem(String.valueOf(l[0]), (String)l[1], (String)l[2], (Long)l[3])).toList();
        List<Contagem> porRegra = this.alertaRepository.contarPorRegra(r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo()).stream().map(l -> new Contagem((String)l[0], (String)l[1], ((TipoRegra)((Object)((Object)l[2]))).getRotulo(), (Long)l[3])).toList();
        List<Contagem> porPeriodo = this.alertaRepository.contarPorPeriodo(r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo()).stream().map(l -> new Contagem((String)l[0], (String)l[0], null, (Long)l[1])).toList();
        List<Contagem> porFonte = this.alertaRepository.contarPorFonte(r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo()).stream().map(l -> {
            FonteDados f = (FonteDados)fontes.get((String)l[0]);
            return new Contagem((String)l[0], f != null ? f.getNome() : (String)l[0], f != null ? f.getOrgao() : null, (Long)l[1]);
        }).toList();
        long total = porSituacao.stream().mapToLong(Contagem::quantidade).sum();
        long integrados = porRegra.stream().filter(c -> this.regraRepository.findByCodigo(c.codigo()).map(g -> !g.getTipo().avaliaIndicador()).orElse(false)).mapToLong(Contagem::quantidade).sum();
        long emValidacao = this.alertaRepository.contarPreliminares(r.situacao(), r.severidade(), r.siglaUf(), r.codigoMunicipio(), r.regra(), r.periodo());
        ArrayList<Contagem> porConfiabilidade = new ArrayList<Contagem>();
        for (Procedencia.Classificacao c2 : Procedencia.Classificacao.values()) {
            long q = switch (c2) {
                default -> throw new IncompatibleClassChangeError();
                case OFICIAL -> total - integrados - emValidacao;
                case INTEGRADO -> integrados;
                case EM_VALIDACAO -> emValidacao;
                case DEMONSTRATIVO -> 0L;
            };
            porConfiabilidade.add(new Contagem(c2.name(), c2.getRotulo(), null, q));
        }
        return new ResumoAlertas(total, r.descricao(), porSituacao, porSeveridade, porUf, porMunicipio, porRegra, porPeriodo, porFonte, porConfiabilidade);
    }

    @GetMapping(value={"/alertas/novos"})
    @Transactional(readOnly=true)
    public NovosAlertas novos(@RequestParam(required=false) Long depoisDe) {
        if (depoisDe == null) {
            Long ultimo = this.alertaRepository.findTopByOrderByIdDesc().map(AlertaMonitoramento::getId).orElse(0L);
            return new NovosAlertas(ultimo, List.of());
        }
        Map<String, FonteDados> fontes = this.fontes();
        List<AlertaResponse> novos = this.alertaRepository.findTop20ByIdGreaterThanOrderByIdAsc(depoisDe).stream().map(a -> AlertaResponse.de(a, (FonteDados)fontes.get(a.getCodigoFonte()))).toList();
        Long ultimo = novos.isEmpty() ? depoisDe : novos.get(novos.size() - 1).id();
        return new NovosAlertas(ultimo, novos);
    }

    @GetMapping(value={"/alertas/{id}"})
    @Transactional(readOnly=true)
    public ResponseEntity<DetalheAlerta> detalhe(@PathVariable Long id) {
        Optional encontrado = this.alertaRepository.findById(id);
        if (encontrado.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        AlertaMonitoramento alerta = (AlertaMonitoramento)encontrado.get();
        ArrayList<Evidencia> evidencias = new ArrayList<Evidencia>();
        if (alerta.getCodigoIndicador() != null && alerta.getCodigoLocalidade() != null) {
            ArrayList<Indicador> indicadores = new ArrayList<Indicador>();
            this.indicadorRepository.findByCodigo(alerta.getCodigoIndicador()).ifPresent(indicadores::add);
            if (alerta.getRegra().getIndicadorComparacao() != null) {
                indicadores.add(alerta.getRegra().getIndicadorComparacao());
            }
            if (!indicadores.isEmpty()) {
                for (ValorIndicador v : this.valorRepository.deIndicadoresELocalidades(indicadores, List.of(alerta.getCodigoLocalidade()))) {
                    boolean usado;
                    boolean bl = usado = v.getPeriodo().equals(alerta.getPeriodo()) || v.getPeriodo().equals(alerta.getPeriodoComparacao());
                    if (!usado) continue;
                    evidencias.add(new Evidencia(v.getIndicador().getCodigo(), v.getIndicador().getNome(), v.getIndicador().getUnidade(), v.getPeriodo(), v.getValor(), v.getDenominadorPopulacional(), v.getSituacao().name(), v.getAtualizadoEm(), v.getSincronizacao() != null ? v.getSincronizacao().getId() : null));
                }
                evidencias.sort(Comparator.comparing(Evidencia::indicadorNome).thenComparing(Evidencia::periodo));
            }
        }
        return ResponseEntity.ok(new DetalheAlerta(AlertaResponse.de(alerta, this.fontes().get(alerta.getCodigoFonte())), evidencias));
    }

    @PostMapping(value={"/avaliar"})
    public ResultadoAvaliacao avaliar() {
        return this.avaliador.avaliarTodas();
    }

    @PostMapping(value={"/regras/{codigo}/avaliar"})
    public ResponseEntity<ResultadoAvaliacao> avaliarRegra(@PathVariable String codigo) {
        return this.regraRepository.findByCodigo(codigo).map(this.avaliador::avaliarUma).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @PatchMapping(value={"/alertas/{id}"})
    @Transactional
    public ResponseEntity<AlertaResponse> atualizarSituacao(@PathVariable Long id, @RequestBody MudancaSituacao situacao) {
        SituacaoAlerta nova = this.enumOuNulo(SituacaoAlerta.class, situacao.situacao());
        if (nova == null) {
            return ResponseEntity.badRequest().build();
        }
        return this.alertaRepository.findById(id).map(alerta -> {
            this.eventoRepository.save(AlertaEvento.builder().alertaId(alerta.getId()).situacaoAnterior(alerta.getSituacao()).situacaoNova(nova).observacao(this.textoOuNulo(situacao.observacao())).origem("REVISAO").registradoEm(Instant.now()).build());
            alerta.setSituacao(nova);
            alerta.setObservacao(this.textoOuNulo(situacao.observacao()));
            alerta.setAtualizadoEm(Instant.now());
            AlertaMonitoramento salvo = this.alertaRepository.save(alerta);
            return AlertaResponse.de(salvo, this.fontes().get(salvo.getCodigoFonte()));
        }).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @GetMapping(value={"/alertas/{id}/historico"})
    public ResponseEntity<List<AlertaEvento>> historico(@PathVariable Long id) {
        if (!this.alertaRepository.existsById(id)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(this.eventoRepository.findByAlertaIdOrderByRegistradoEmAsc(id));
    }

    private Map<String, FonteDados> fontes() {
        return this.fonteRepository.findAll().stream().collect(Collectors.toMap(FonteDados::getCodigo, Function.identity(), (a, b) -> a));
    }

    private Recorte recorte(String situacao, String severidade, String uf, Integer municipio, String regra, String periodo) {
        String sigla = this.textoOuNulo(uf) != null ? uf.trim().toUpperCase() : null;
        Localidade estado = null;
        if (sigla != null) {
            String s = sigla;
            estado = this.localidadeRepository.findByTipoOrderByNomeAsc("UF").stream().filter(l -> s.equals(l.getSiglaUf())).findFirst().orElseThrow(() -> new ResponseStatusException((HttpStatusCode)HttpStatus.BAD_REQUEST, "UF desconhecida: " + s + ". Use a sigla oficial, como SP."));
        }
        Localidade cidade = null;
        if (municipio != null) {
            cidade = this.localidadeRepository.findById(municipio).filter(l -> "MUNICIPIO".equals(l.getTipo())).orElseThrow(() -> new ResponseStatusException((HttpStatusCode)HttpStatus.BAD_REQUEST, "Munic\u00edpio desconhecido: " + municipio + ". Use o c\u00f3digo IBGE de 7 d\u00edgitos."));
            if (sigla != null && !sigla.equals(cidade.getSiglaUf())) {
                throw new ResponseStatusException((HttpStatusCode)HttpStatus.BAD_REQUEST, cidade.getNome() + " pertence a " + cidade.getSiglaUf() + ", n\u00e3o a " + sigla + ".");
            }
        }
        String descricao = cidade != null ? cidade.getNome() + " (" + cidade.getSiglaUf() + ")" : (estado != null ? estado.getNome() : "Brasil");
        return new Recorte(this.enumOuNulo(SituacaoAlerta.class, situacao), this.enumOuNulo(SeveridadeAlerta.class, severidade), sigla, municipio, this.textoOuNulo(regra), this.textoOuNulo(periodo), descricao);
    }

    private <E extends Enum<E>> E enumOuNulo(Class<E> tipo, String valor) {
        if (this.textoOuNulo(valor) == null) {
            return null;
        }
        try {
            return Enum.valueOf(tipo, valor.trim().toUpperCase());
        }
        catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String textoOuNulo(String valor) {
        if (valor == null) {
            return null;
        }
        String limpo = valor.trim();
        return limpo.isEmpty() ? null : limpo;
    }

    private record Recorte(SituacaoAlerta situacao, SeveridadeAlerta severidade, String siglaUf, Integer codigoMunicipio, String regra, String periodo, String descricao) {
    }

    public record PaginaAlertas(int pagina, int tamanhoPagina, long totalElementos, int totalPaginas, List<AlertaResponse> alertas) {
    }

    public record Contagem(String codigo, String nome, String complemento, long quantidade) {
    }

    public record ResumoAlertas(long total, String abrangencia, List<Contagem> porSituacao, List<Contagem> porSeveridade, List<Contagem> porUf, List<Contagem> porMunicipio, List<Contagem> porRegra, List<Contagem> porPeriodo, List<Contagem> porFonte, List<Contagem> porConfiabilidade) {
    }

    public record NovosAlertas(Long ultimoId, List<AlertaResponse> alertas) {
    }

    public record Evidencia(String indicadorCodigo, String indicadorNome, String unidade, String periodo, BigDecimal valor, Long populacao, String situacao, Instant coletadoEm, Long sincronizacaoId) {
    }

    public record DetalheAlerta(AlertaResponse alerta, List<Evidencia> evidencias) {
    }

    public record MudancaSituacao(String situacao, String observacao) {
    }
}

