package com.saude.vigisus.service.orcamento;

import com.saude.vigisus.client.siconfi.LinhaRreo;
import com.saude.vigisus.client.siconfi.SiconfiRreoClient;
import com.saude.vigisus.client.siconfi.SiconfiRreoClient.Demonstrativo;
import com.saude.vigisus.client.siconfi.SiconfiRreoClient.SiconfiIndisponivel;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.orcamento.DemonstrativoFiscal;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.orcamento.DemonstrativoFiscalRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Coleta o RREO no SICONFI, guarda o original e devolve a auditoria calculada.
 *
 * <p>Os originais ficam no PostgreSQL e são reaproveitados enquanto valem:
 * exercício encerrado muda raramente (só por retificação do ente), exercício
 * em andamento muda a cada bimestre. Mesmo vindo do banco, o cálculo é refeito
 * sobre o original — nada calculado é guardado.</p>
 */
@Service
public class OrcamentoService {

    private static final Logger log = LoggerFactory.getLogger(OrcamentoService.class);
    private static final ZoneId BRASILIA = ZoneId.of("America/Sao_Paulo");

    /** Primeiro exercício com RREO no formato atual da API. */
    public static final int PRIMEIRO_EXERCICIO = 2015;

    /** Validade de um anexo de exercício encerrado. */
    static final Duration VALIDADE_ENCERRADO = Duration.ofDays(30);
    /** Validade de um anexo de exercício em andamento, ou de uma consulta sem entrega. */
    static final Duration VALIDADE_CORRENTE = Duration.ofHours(12);

    private final SiconfiRreoClient cliente;
    private final DemonstrativoFiscalRepository repositorio;
    private final LocalidadeRepository localidades;
    private final Clock relogio;

    @Autowired
    public OrcamentoService(SiconfiRreoClient cliente, DemonstrativoFiscalRepository repositorio,
                            LocalidadeRepository localidades) {
        this(cliente, repositorio, localidades, Clock.system(BRASILIA));
    }

    OrcamentoService(SiconfiRreoClient cliente, DemonstrativoFiscalRepository repositorio,
                     LocalidadeRepository localidades, Clock relogio) {
        this.cliente = cliente;
        this.repositorio = repositorio;
        this.localidades = localidades;
        this.relogio = relogio;
    }

    /**
     * Auditoria orçamentária de um ente num exercício.
     *
     * @param codigoIbge código IBGE do município (7 dígitos) ou do estado (2 dígitos)
     * @param exercicio  ano
     * @param atualizar  {@code true} ignora o original guardado e consulta o SICONFI de novo
     * @return resultado com a auditoria e a procedência de cada anexo usado
     * @throws IllegalArgumentException se o ente ou o exercício não são válidos
     * @throws SiconfiIndisponivel      se o SICONFI não respondeu e não há original guardado
     */
    public Resultado auditar(int codigoIbge, int exercicio, boolean atualizar) {
        Localidade ente = localidades.findById(codigoIbge)
                .orElseThrow(() -> new IllegalArgumentException("Código IBGE desconhecido: " + codigoIbge
                        + ". Use 7 dígitos para município ou 2 para estado."));
        SiconfiRreoClient.esferaDe(codigoIbge);
        int anoAtual = LocalDate.now(relogio).getYear();
        if (exercicio < PRIMEIRO_EXERCICIO || exercicio > anoAtual) {
            throw new IllegalArgumentException("Exercício fora do intervalo disponível: "
                    + PRIMEIRO_EXERCICIO + " a " + anoAtual + ".");
        }

        List<String> avisos = new ArrayList<>();
        Optional<Coletado> balanco = Optional.empty();
        int ultimo = ultimoBimestrePossivel(exercicio);
        for (int periodo = ultimo; periodo >= 1 && balanco.isEmpty(); periodo--) {
            Coletado c = obter(codigoIbge, exercicio, periodo, SiconfiRreoClient.ANEXO_BALANCO, atualizar, avisos);
            if (!c.demonstrativo().vazio()) balanco = Optional.of(c);
        }
        if (balanco.isEmpty()) {
            return new Resultado(ente(ente), exercicio, null, null, List.of(), avisos,
                    "O ente não entregou ao Tesouro nenhum RREO de " + exercicio
                            + ". Ausência de declaração não é ausência de gasto: não há o que auditar.");
        }

        int periodo = balanco.get().demonstrativo().periodo();
        if (periodo < ultimo) {
            avisos.add(exercicio < anoAtual
                    ? "O relatório do 6º bimestre de " + exercicio + " não foi entregue. A análise usa o "
                            + periodo + "º bimestre, que não cobre o exercício inteiro."
                    : "O relatório mais recente entregue é o do " + periodo + "º bimestre.");
        }

        List<Coletado> usados = new ArrayList<>(List.of(balanco.get()));
        List<LinhaRreo> funcoes = complementar(codigoIbge, exercicio, periodo, SiconfiRreoClient.ANEXO_FUNCAO,
                atualizar, avisos, usados);
        List<LinhaRreo> restos = complementar(codigoIbge, exercicio, periodo, SiconfiRreoClient.ANEXO_RESTOS_A_PAGAR,
                atualizar, avisos, usados);

        AuditoriaOrcamentaria auditoria = MotorAuditoriaOrcamentaria.auditar(exercicio, periodo,
                balanco.get().demonstrativo().linhas(), funcoes, restos);

        List<Procedencia> fontes = usados.stream().map(Coletado::procedencia).toList();
        return new Resultado(ente(ente), exercicio, periodo, auditoria, fontes, avisos, null);
    }

    /**
     * Conteúdo original de um anexo guardado, para conferência.
     *
     * @param id identificador do registro
     * @return o original com a verificação de integridade
     */
    public Optional<Original> original(long id) {
        return repositorio.findById(id).map(d -> {
            String calculado = sha256(d.getConteudo().getBytes(StandardCharsets.UTF_8));
            return new Original(d.getId(), d.getAnexo(), d.getUrlOrigem(), d.getColetadoEm(), d.getSha256(),
                    calculado.equals(d.getSha256()), d.getConteudo());
        });
    }

    /** Último bimestre que pode ter sido publicado para o exercício. */
    int ultimoBimestrePossivel(int exercicio) {
        LocalDate hoje = LocalDate.now(relogio);
        if (exercicio < hoje.getYear()) return 6;
        // O RREO de um bimestre é publicado até 30 dias depois do fim dele
        // (LRF, art. 52). Em novembro, o mais recente possível é o do 5º.
        return Math.max(1, hoje.getMonthValue() / 2);
    }

    private List<LinhaRreo> complementar(int codigoIbge, int exercicio, int periodo, String anexo, boolean atualizar,
                                         List<String> avisos, List<Coletado> usados) {
        try {
            Coletado c = obter(codigoIbge, exercicio, periodo, anexo, atualizar, avisos);
            if (c.demonstrativo().vazio()) {
                avisos.add("O ente não entregou o " + anexo + " do " + periodo + "º bimestre.");
                return List.of();
            }
            usados.add(c);
            return c.demonstrativo().linhas();
        } catch (SiconfiIndisponivel e) {
            avisos.add("Não foi possível obter o " + anexo + ": " + e.getMessage());
            return List.of();
        }
    }

    /**
     * Um anexo, do banco quando ainda vale, do SICONFI quando não.
     * Se o SICONFI falhar e houver original guardado, usa o guardado e avisa.
     */
    private Coletado obter(int codigoIbge, int exercicio, int periodo, String anexo, boolean atualizar,
                           List<String> avisos) {
        Optional<DemonstrativoFiscal> guardado = repositorio
                .findFirstByCodigoIbgeAndExercicioAndPeriodoAndAnexoOrderByVerificadoEmDesc(
                        codigoIbge, exercicio, periodo, anexo);
        Instant agora = relogio.instant();
        if (!atualizar && guardado.isPresent() && valido(guardado.get(), agora)) {
            return deGuardado(guardado.get(), true);
        }
        Demonstrativo novo;
        try {
            novo = cliente.consultar(exercicio, periodo, codigoIbge, anexo);
        } catch (SiconfiIndisponivel e) {
            if (guardado.isPresent()) {
                avisos.add("O SICONFI não respondeu; o " + anexo + " usado é o coletado em "
                        + guardado.get().getVerificadoEm().atZone(BRASILIA).toLocalDate() + ".");
                return deGuardado(guardado.get(), true);
            }
            throw e;
        }
        return new Coletado(novo, gravar(novo, agora), false);
    }

    private boolean valido(DemonstrativoFiscal d, Instant agora) {
        boolean encerrado = d.getPeriodo() == 6 && d.getExercicio() < LocalDate.now(relogio).getYear();
        Duration validade = encerrado && d.getQuantidadeLinhas() > 0 ? VALIDADE_ENCERRADO : VALIDADE_CORRENTE;
        return d.getVerificadoEm().plus(validade).isAfter(agora);
    }

    private DemonstrativoFiscal gravar(Demonstrativo d, Instant agora) {
        Optional<DemonstrativoFiscal> mesmo = repositorio.findByCodigoIbgeAndExercicioAndPeriodoAndAnexoAndSha256(
                d.codigoIbge(), d.exercicio(), d.periodo(), d.anexo(), d.sha256());
        if (mesmo.isPresent()) {
            DemonstrativoFiscal existente = mesmo.get();
            existente.setVerificadoEm(agora);
            return repositorio.save(existente);
        }
        DemonstrativoFiscal registro = DemonstrativoFiscal.builder()
                .codigoIbge(d.codigoIbge()).exercicio(d.exercicio()).periodo(d.periodo()).anexo(d.anexo())
                .esfera(d.esfera()).instituicao(limitar(d.instituicao(), 200)).urlOrigem(limitar(d.url(), 600))
                .coletadoEm(agora).verificadoEm(agora).sha256(d.sha256())
                .quantidadeLinhas(d.linhas().size()).conteudo(d.corpo())
                .build();
        try {
            return repositorio.save(registro);
        } catch (DataIntegrityViolationException e) {
            // Outra requisição gravou o mesmo conteúdo ao mesmo tempo.
            log.debug("Demonstrativo gravado em paralelo: {}/{}/{} {}", d.codigoIbge(), d.exercicio(), d.periodo(), d.anexo());
            return repositorio.findByCodigoIbgeAndExercicioAndPeriodoAndAnexoAndSha256(
                    d.codigoIbge(), d.exercicio(), d.periodo(), d.anexo(), d.sha256()).orElseThrow(() -> e);
        }
    }

    private static Coletado deGuardado(DemonstrativoFiscal d, boolean doBanco) {
        Demonstrativo lido = SiconfiRreoClient.interpretar(d.getConteudo().getBytes(StandardCharsets.UTF_8),
                d.getExercicio(), d.getPeriodo(), d.getCodigoIbge(), d.getEsfera(), d.getAnexo(), d.getUrlOrigem(),
                d.getColetadoEm());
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
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(dados));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Um anexo obtido, com o registro que o guarda. */
    private record Coletado(Demonstrativo demonstrativo, DemonstrativoFiscal registro, boolean doBanco) {
        Procedencia procedencia() {
            return new Procedencia(registro.getId(), registro.getAnexo(), registro.getPeriodo(),
                    registro.getInstituicao(), registro.getUrlOrigem(), registro.getColetadoEm(),
                    registro.getVerificadoEm(), registro.getSha256(), registro.getQuantidadeLinhas(), doBanco);
        }
    }

    /**
     * @param codigoIbge código IBGE
     * @param nome       nome oficial
     * @param tipo       {@code UF} ou {@code MUNICIPIO}
     * @param uf         sigla da UF
     */
    public record Ente(int codigoIbge, String nome, String tipo, String uf) {
    }

    /**
     * De onde veio cada anexo usado.
     *
     * @param id          identificador do original guardado, para conferência
     * @param anexo       anexo do RREO
     * @param periodo     bimestre
     * @param instituicao declarante segundo o SICONFI
     * @param url         consulta pública que devolve o mesmo conteúdo
     * @param coletadoEm  primeira vez que este conteúdo foi recebido
     * @param verificadoEm última confirmação junto à fonte
     * @param sha256      impressão digital do original
     * @param linhas      células do demonstrativo
     * @param doBanco     {@code true} se esta resposta usou o original guardado
     */
    public record Procedencia(long id, String anexo, int periodo, String instituicao, String url, Instant coletadoEm,
                              Instant verificadoEm, String sha256, int linhas, boolean doBanco) {
    }

    /**
     * @param ente       ente analisado
     * @param exercicio  ano
     * @param periodo    bimestre do relatório usado; nulo se nada foi entregue
     * @param auditoria  indicadores e constatações; nulo se nada foi entregue
     * @param fontes     procedência de cada anexo usado
     * @param avisos     lacunas de coleta
     * @param semDados   explicação quando não há relatório
     */
    public record Resultado(Ente ente, int exercicio, Integer periodo, AuditoriaOrcamentaria auditoria,
                            List<Procedencia> fontes, List<String> avisos, String semDados) {
    }

    /**
     * @param id          identificador do registro
     * @param anexo       anexo do RREO
     * @param url         consulta de origem
     * @param coletadoEm  instante da coleta
     * @param sha256      impressão digital registrada na coleta
     * @param integro     {@code true} se o conteúdo ainda confere com a impressão digital
     * @param conteudo    resposta do SICONFI, sem transformação
     */
    public record Original(long id, String anexo, String url, Instant coletadoEm, String sha256, boolean integro,
                           String conteudo) {
    }
}
