package com.saude.vigisus.service.orcamento;

import com.saude.vigisus.client.siconfi.LinhaRreo;
import com.saude.vigisus.client.siconfi.SiconfiRreoClient;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.orcamento.DemonstrativoFiscal;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.orcamento.DemonstrativoFiscalRepository;
import com.saude.vigisus.service.orcamento.AuditoriaOrcamentaria;
import com.saude.vigisus.service.orcamento.MotorAuditoriaOrcamentaria;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class OrcamentoService {
    private static final Logger log = LoggerFactory.getLogger(OrcamentoService.class);
    private static final ZoneId BRASILIA = ZoneId.of("America/Sao_Paulo");
    public static final int PRIMEIRO_EXERCICIO = 2015;
    static final Duration VALIDADE_ENCERRADO = Duration.ofDays(30L);
    static final Duration VALIDADE_CORRENTE = Duration.ofHours(12L);
    private final SiconfiRreoClient cliente;
    private final DemonstrativoFiscalRepository repositorio;
    private final LocalidadeRepository localidades;
    private final Clock relogio;

    @Autowired
    public OrcamentoService(SiconfiRreoClient cliente, DemonstrativoFiscalRepository repositorio, LocalidadeRepository localidades) {
        this(cliente, repositorio, localidades, Clock.system(BRASILIA));
    }

    OrcamentoService(SiconfiRreoClient cliente, DemonstrativoFiscalRepository repositorio, LocalidadeRepository localidades, Clock relogio) {
        this.cliente = cliente;
        this.repositorio = repositorio;
        this.localidades = localidades;
        this.relogio = relogio;
    }

    public Resultado auditar(int codigoIbge, int exercicio, boolean atualizar) {
        int ultimo;
        int periodo;
        Localidade ente = (Localidade)this.localidades.findById(codigoIbge).orElseThrow(() -> new IllegalArgumentException("C\u00f3digo IBGE desconhecido: " + codigoIbge + ". Use 7 d\u00edgitos para munic\u00edpio ou 2 para estado."));
        SiconfiRreoClient.esferaDe(codigoIbge);
        int anoAtual = LocalDate.now(this.relogio).getYear();
        if (exercicio < 2015 || exercicio > anoAtual) {
            throw new IllegalArgumentException("Exerc\u00edcio fora do intervalo dispon\u00edvel: 2015 a " + anoAtual + ".");
        }
        ArrayList<String> avisos = new ArrayList<String>();
        Optional<Object> balanco = Optional.empty();
        for (periodo = ultimo = this.ultimoBimestrePossivel(exercicio); periodo >= 1 && balanco.isEmpty(); --periodo) {
            Coletado c = this.obter(codigoIbge, exercicio, periodo, "RREO-Anexo 01", atualizar, avisos);
            if (c.demonstrativo().vazio()) continue;
            balanco = Optional.of(c);
        }
        if (balanco.isEmpty()) {
            return new Resultado(OrcamentoService.ente(ente), exercicio, null, null, List.of(), avisos, "O ente n\u00e3o entregou ao Tesouro nenhum RREO de " + exercicio + ". Aus\u00eancia de declara\u00e7\u00e3o n\u00e3o \u00e9 aus\u00eancia de gasto: n\u00e3o h\u00e1 o que auditar.");
        }
        periodo = ((Coletado)balanco.get()).demonstrativo().periodo();
        if (periodo < ultimo) {
            avisos.add(exercicio < anoAtual ? "O relat\u00f3rio do 6\u00ba bimestre de " + exercicio + " n\u00e3o foi entregue. A an\u00e1lise usa o " + periodo + "\u00ba bimestre, que n\u00e3o cobre o exerc\u00edcio inteiro." : "O relat\u00f3rio mais recente entregue \u00e9 o do " + periodo + "\u00ba bimestre.");
        }
        ArrayList<Coletado> usados = new ArrayList<Coletado>(List.of((Coletado)balanco.get()));
        List<LinhaRreo> funcoes = this.complementar(codigoIbge, exercicio, periodo, "RREO-Anexo 02", atualizar, avisos, usados);
        List<LinhaRreo> restos = this.complementar(codigoIbge, exercicio, periodo, "RREO-Anexo 07", atualizar, avisos, usados);
        AuditoriaOrcamentaria auditoria = MotorAuditoriaOrcamentaria.auditar(exercicio, periodo, ((Coletado)balanco.get()).demonstrativo().linhas(), funcoes, restos);
        List<Procedencia> fontes = usados.stream().map(Coletado::procedencia).toList();
        return new Resultado(OrcamentoService.ente(ente), exercicio, periodo, auditoria, fontes, avisos, null);
    }

    public Optional<Original> original(long id) {
        return this.repositorio.findById(id).map(d -> {
            String calculado = OrcamentoService.sha256(d.getConteudo().getBytes(StandardCharsets.UTF_8));
            return new Original(d.getId(), d.getAnexo(), d.getUrlOrigem(), d.getColetadoEm(), d.getSha256(), calculado.equals(d.getSha256()), d.getConteudo());
        });
    }

    int ultimoBimestrePossivel(int exercicio) {
        LocalDate hoje = LocalDate.now(this.relogio);
        if (exercicio < hoje.getYear()) {
            return 6;
        }
        return Math.max(1, hoje.getMonthValue() / 2);
    }

    private List<LinhaRreo> complementar(int codigoIbge, int exercicio, int periodo, String anexo, boolean atualizar, List<String> avisos, List<Coletado> usados) {
        try {
            Coletado c = this.obter(codigoIbge, exercicio, periodo, anexo, atualizar, avisos);
            if (c.demonstrativo().vazio()) {
                avisos.add("O ente n\u00e3o entregou o " + anexo + " do " + periodo + "\u00ba bimestre.");
                return List.of();
            }
            usados.add(c);
            return c.demonstrativo().linhas();
        }
        catch (SiconfiRreoClient.SiconfiIndisponivel e) {
            avisos.add("N\u00e3o foi poss\u00edvel obter o " + anexo + ": " + e.getMessage());
            return List.of();
        }
    }

    private Coletado obter(int codigoIbge, int exercicio, int periodo, String anexo, boolean atualizar, List<String> avisos) {
        SiconfiRreoClient.Demonstrativo novo;
        Optional<DemonstrativoFiscal> guardado = this.repositorio.findFirstByCodigoIbgeAndExercicioAndPeriodoAndAnexoOrderByVerificadoEmDesc(codigoIbge, exercicio, periodo, anexo);
        Instant agora = this.relogio.instant();
        if (!atualizar && guardado.isPresent() && this.valido(guardado.get(), agora)) {
            return OrcamentoService.deGuardado(guardado.get(), true);
        }
        try {
            novo = this.cliente.consultar(exercicio, periodo, codigoIbge, anexo);
        }
        catch (SiconfiRreoClient.SiconfiIndisponivel e) {
            if (guardado.isPresent()) {
                avisos.add("O SICONFI n\u00e3o respondeu; o " + anexo + " usado \u00e9 o coletado em " + String.valueOf(guardado.get().getVerificadoEm().atZone(BRASILIA).toLocalDate()) + ".");
                return OrcamentoService.deGuardado(guardado.get(), true);
            }
            throw e;
        }
        return new Coletado(novo, this.gravar(novo, agora), false);
    }

    private boolean valido(DemonstrativoFiscal d, Instant agora) {
        boolean encerrado = d.getPeriodo() == 6 && d.getExercicio() < LocalDate.now(this.relogio).getYear();
        Duration validade = encerrado && d.getQuantidadeLinhas() > 0 ? VALIDADE_ENCERRADO : VALIDADE_CORRENTE;
        return d.getVerificadoEm().plus(validade).isAfter(agora);
    }

    private DemonstrativoFiscal gravar(SiconfiRreoClient.Demonstrativo d, Instant agora) {
        Optional<DemonstrativoFiscal> mesmo = this.repositorio.findByCodigoIbgeAndExercicioAndPeriodoAndAnexoAndSha256(d.codigoIbge(), d.exercicio(), d.periodo(), d.anexo(), d.sha256());
        if (mesmo.isPresent()) {
            DemonstrativoFiscal existente = mesmo.get();
            existente.setVerificadoEm(agora);
            return this.repositorio.save(existente);
        }
        DemonstrativoFiscal registro = DemonstrativoFiscal.builder().codigoIbge(d.codigoIbge()).exercicio(d.exercicio()).periodo(d.periodo()).anexo(d.anexo()).esfera(d.esfera()).instituicao(OrcamentoService.limitar(d.instituicao(), 200)).urlOrigem(OrcamentoService.limitar(d.url(), 600)).coletadoEm(agora).verificadoEm(agora).sha256(d.sha256()).quantidadeLinhas(d.linhas().size()).conteudo(d.corpo()).build();
        try {
            return this.repositorio.save(registro);
        }
        catch (DataIntegrityViolationException e) {
            log.debug("Demonstrativo gravado em paralelo: {}/{}/{} {}", d.codigoIbge(), d.exercicio(), d.periodo(), d.anexo());
            return this.repositorio.findByCodigoIbgeAndExercicioAndPeriodoAndAnexoAndSha256(d.codigoIbge(), d.exercicio(), d.periodo(), d.anexo(), d.sha256()).orElseThrow(() -> e);
        }
    }

    private static Coletado deGuardado(DemonstrativoFiscal d, boolean doBanco) {
        SiconfiRreoClient.Demonstrativo lido = SiconfiRreoClient.interpretar(d.getConteudo().getBytes(StandardCharsets.UTF_8), d.getExercicio(), d.getPeriodo(), d.getCodigoIbge(), d.getEsfera(), d.getAnexo(), d.getUrlOrigem(), d.getColetadoEm());
        return new Coletado(lido, d, doBanco);
    }

    private static Ente ente(Localidade l) {
        return new Ente(l.getCodigoIbge(), l.getNome(), l.getTipo(), l.getSiglaUf());
    }

    private static String limitar(String texto, int maximo) {
        return texto == null || texto.length() <= maximo ? texto : texto.substring(0, maximo);
    }

    private static String sha256(byte[] dados) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(dados));
        }
        catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private record Coletado(SiconfiRreoClient.Demonstrativo demonstrativo, DemonstrativoFiscal registro, boolean doBanco) {
        Procedencia procedencia() {
            return new Procedencia(this.registro.getId(), this.registro.getAnexo(), this.registro.getPeriodo(), this.registro.getInstituicao(), this.registro.getUrlOrigem(), this.registro.getColetadoEm(), this.registro.getVerificadoEm(), this.registro.getSha256(), this.registro.getQuantidadeLinhas(), this.doBanco);
        }
    }

    public record Resultado(Ente ente, int exercicio, Integer periodo, AuditoriaOrcamentaria auditoria, List<Procedencia> fontes, List<String> avisos, String semDados) {
    }

    public record Ente(int codigoIbge, String nome, String tipo, String uf) {
    }

    public record Original(long id, String anexo, String url, Instant coletadoEm, String sha256, boolean integro, String conteudo) {
    }

    public record Procedencia(long id, String anexo, int periodo, String instituicao, String url, Instant coletadoEm, Instant verificadoEm, String sha256, int linhas, boolean doBanco) {
    }
}

