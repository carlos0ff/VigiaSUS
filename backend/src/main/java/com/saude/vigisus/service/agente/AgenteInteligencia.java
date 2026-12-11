package com.saude.vigisus.service.agente;

import com.saude.vigisus.domain.agente.CicloAgente;
import com.saude.vigisus.domain.agente.EstadoAgente;
import com.saude.vigisus.domain.agente.StatusCiclo;
import com.saude.vigisus.domain.agente.TipoCiclo;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import com.saude.vigisus.domain.fonte.StatusFonte;
import com.saude.vigisus.domain.fonte.StatusSincronizacao;
import com.saude.vigisus.repository.agente.CicloAgenteRepository;
import com.saude.vigisus.repository.agente.EstadoAgenteRepository;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.repository.fonte.SincronizacaoFonteRepository;
import com.saude.vigisus.service.alerta.AvaliadorRegras;
import com.saude.vigisus.service.alerta.ResultadoAvaliacao;
import com.saude.vigisus.service.fonte.AgendadorIngestao;
import com.saude.vigisus.service.fonte.SincronizacaoService;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class AgenteInteligencia {
    private static final Logger log = LoggerFactory.getLogger(AgenteInteligencia.class);
    static final Set<StatusFonte> HABILITADAS = Set.of(StatusFonte.ATIVA, StatusFonte.COM_FALHA);
    static final Set<StatusCiclo> ABERTOS = EnumSet.of(StatusCiclo.EM_COLETA, StatusCiclo.EM_ANALISE);
    static final Set<StatusCiclo> FECHADOS = EnumSet.of(StatusCiclo.CONCLUIDO, StatusCiclo.CONCLUIDO_COM_FALHAS, StatusCiclo.FALHOU);
    private static final Set<StatusSincronizacao> PENDENTES = EnumSet.of(StatusSincronizacao.AGENDADA, StatusSincronizacao.EM_EXECUCAO);
    static final Duration PRAZO_COLETA = Duration.ofHours(12L);
    static final Duration ESPERA_MAXIMA = Duration.ofHours(24L);
    private final EstadoAgenteRepository estadoRepository;
    private final CicloAgenteRepository cicloRepository;
    private final FonteDadosRepository fonteRepository;
    private final SincronizacaoFonteRepository execucaoRepository;
    private final SincronizacaoService sincronizacao;
    private final AvaliadorRegras avaliador;
    private final JdbcTemplate jdbc;
    private final boolean habilitado;

    public AgenteInteligencia(EstadoAgenteRepository estadoRepository, CicloAgenteRepository cicloRepository, FonteDadosRepository fonteRepository, SincronizacaoFonteRepository execucaoRepository, SincronizacaoService sincronizacao, AvaliadorRegras avaliador, JdbcTemplate jdbc, @Value(value="${vigisus.agente.habilitado:true}") boolean habilitado) {
        this.estadoRepository = estadoRepository;
        this.cicloRepository = cicloRepository;
        this.fonteRepository = fonteRepository;
        this.execucaoRepository = execucaoRepository;
        this.sincronizacao = sincronizacao;
        this.avaliador = avaliador;
        this.jdbc = jdbc;
        this.habilitado = habilitado;
    }

    @Scheduled(cron="${vigisus.agente.cron-continuo:0 15 * * * *}", zone="America/Sao_Paulo")
    public void rodadaContinua() {
        if (!this.habilitado || this.estado().isPausado()) {
            return;
        }
        this.iniciar(TipoCiclo.CONTINUO, "AGENDADO");
    }

    @Scheduled(cron="${vigisus.agente.cron-semanal:0 0 2 * * SUN}", zone="America/Sao_Paulo")
    public void rodadaSemanal() {
        if (!this.habilitado || this.estado().isPausado()) {
            return;
        }
        this.iniciar(TipoCiclo.SEMANAL, "AGENDADO");
    }

    @Scheduled(fixedDelayString="${vigisus.agente.acompanhamento-ms:30000}", initialDelay=20000L)
    public void acompanhar() {
        for (CicloAgente ciclo : this.cicloRepository.findByStatusIn(ABERTOS)) {
            try {
                this.avancar(ciclo, Instant.now());
            }
            catch (Exception e) {
                log.error("Ciclo {} do agente falhou ao consolidar", (Object)ciclo.getId(), (Object)e);
                ciclo.setStatus(StatusCiclo.FALHOU);
                ciclo.setFinalizadoEm(Instant.now());
                ciclo.setResumo(AgenteInteligencia.limitar("Falha do agente ao consolidar o ciclo: " + e.getMessage(), 2000));
                this.cicloRepository.save(ciclo);
            }
        }
    }

    public boolean habilitado() {
        return this.habilitado;
    }

    public EstadoAgente estado() {
        return this.estadoRepository.findById(1L).orElseGet(() -> this.estadoRepository.save(EstadoAgente.builder().id(1L).pausado(false).alteradoEm(Instant.now()).build()));
    }

    public EstadoAgente pausar(String motivo) {
        EstadoAgente e = this.estado();
        e.setPausado(true);
        e.setMotivoPausa(AgenteInteligencia.limitar(motivo == null || motivo.isBlank() ? null : motivo.trim(), 300));
        e.setAlteradoEm(Instant.now());
        return this.estadoRepository.save(e);
    }

    public EstadoAgente retomar() {
        EstadoAgente e = this.estado();
        e.setPausado(false);
        e.setMotivoPausa(null);
        e.setAlteradoEm(Instant.now());
        return this.estadoRepository.save(e);
    }

    public synchronized Optional<CicloAgente> iniciar(TipoCiclo tipo, String disparo) {
        if (this.cicloRepository.existsByTipoAndStatusIn(tipo, ABERTOS)) {
            log.info("Agente: ciclo {} j\u00e1 em andamento, nova rodada ignorada", (Object)tipo);
            return Optional.empty();
        }
        Instant agora = Instant.now();
        Set<String> integradas = Set.copyOf(this.sincronizacao.codigosIntegrados());
        List<FonteDados> candidatas = this.fonteRepository.findAll().stream().filter(f -> integradas.contains(f.getCodigo()) && HABILITADAS.contains((Object)f.getStatus())).sorted(Comparator.comparing(FonteDados::getCodigo)).toList();
        ArrayList<Long> execucoes = new ArrayList<Long>();
        for (FonteDados fonte : candidatas) {
            if (this.execucaoRepository.existsByFonteAndStatus(fonte, StatusSincronizacao.EM_EXECUCAO) || this.execucaoRepository.existsByFonteAndStatus(fonte, StatusSincronizacao.AGENDADA)) continue;
            if (tipo == TipoCiclo.CONTINUO) {
                List<SincronizacaoFonte> recentes = this.execucaoRepository.findByFonteOrderByIniciadoEmDesc(fonte, PageRequest.of(0, 12));
                SincronizacaoFonte ultima = recentes.stream().filter(r -> r.getStatus() != StatusSincronizacao.IGNORADA).findFirst().orElse(null);
                if (!AgenteInteligencia.deveDisparar(fonte.getFrequenciaAtualizacao(), fonte.getUltimaSincronizacao(), ultima == null ? null : ultima.getStatus(), ultima == null ? null : ultima.getFinalizadoEm(), AgenteInteligencia.falhasConsecutivas(recentes), agora)) continue;
            }
            try {
                SincronizacaoFonte execucao = this.sincronizacao.disparar(fonte, "AGENTE");
                if (execucao.getStatus() != StatusSincronizacao.AGENDADA) continue;
                execucoes.add(execucao.getId());
            }
            catch (Exception e) {
                log.warn("Agente: n\u00e3o foi poss\u00edvel disparar {}: {}", (Object)fonte.getCodigo(), (Object)e.getMessage());
            }
        }
        EstadoAgente estado = this.estado();
        estado.setUltimaVerificacao(agora);
        this.estadoRepository.save(estado);
        if (tipo == TipoCiclo.CONTINUO && execucoes.isEmpty()) {
            return Optional.empty();
        }
        CicloAgente ciclo = this.cicloRepository.save(CicloAgente.builder().tipo(tipo).disparo(disparo).status(StatusCiclo.EM_COLETA).iniciadoEm(agora).fontesAvaliadas(candidatas.size()).fontesDisparadas(execucoes.size()).execucoes(execucoes.stream().map(String::valueOf).collect(Collectors.joining(","))).build());
        log.info("Agente: ciclo {} #{} iniciado com {} ingest\u00f5es de {} fontes habilitadas", new Object[]{tipo, ciclo.getId(), execucoes.size(), candidatas.size()});
        return Optional.of(ciclo);
    }

    void avancar(CicloAgente ciclo, Instant agora) {
        Integer novos;
        List<Long> ids = AgenteInteligencia.idsDe(ciclo.getExecucoes());
        List<SincronizacaoFonte> execucoes = ids.isEmpty() ? List.of() : this.execucaoRepository.findAllById(ids);
        long abertas = execucoes.stream().filter(r -> PENDENTES.contains((Object)r.getStatus())).count();
        boolean prazoVencido = agora.isAfter(ciclo.getIniciadoEm().plus(PRAZO_COLETA));
        if (abertas > 0L && !prazoVencido) {
            return;
        }
        int concluidas = 0;
        int falhas = 0;
        long lidos = 0L;
        long gravados = 0L;
        long semAlteracao = 0L;
        ArrayList<String> comFalha = new ArrayList<String>();
        for (SincronizacaoFonte r2 : execucoes) {
            if (r2.getStatus() == StatusSincronizacao.CONCLUIDA) {
                ++concluidas;
                lidos += AgenteInteligencia.nz(r2.getRegistrosLidos());
                gravados += AgenteInteligencia.nz(r2.getRegistrosPersistidos());
                semAlteracao += AgenteInteligencia.nz(r2.getRegistrosIgnorados());
                continue;
            }
            if (r2.getStatus() != StatusSincronizacao.FALHA && !PENDENTES.contains((Object)r2.getStatus())) continue;
            ++falhas;
            comFalha.add(r2.getFonte().getNome() + (PENDENTES.contains((Object)r2.getStatus()) ? " (sem resposta no prazo)" : ""));
        }
        ciclo.setColetaConcluidaEm(agora);
        ciclo.setFontesConcluidas(concluidas);
        ciclo.setFontesComFalha(falhas);
        ciclo.setRegistrosLidos(lidos);
        ciclo.setRegistrosGravados(gravados);
        ciclo.setRegistrosSemAlteracao(semAlteracao);
        ciclo.setStatus(StatusCiclo.EM_ANALISE);
        this.cicloRepository.save(ciclo);
        if (ciclo.getTipo() == TipoCiclo.SEMANAL) {
            ResultadoAvaliacao r3 = this.avaliador.avaliarTodas();
            ciclo.setRegrasAvaliadas(r3.regrasAvaliadas());
        }
        ciclo.setAlertasNovos((novos = this.jdbc.queryForObject("select count(*) from alertas_monitoramento where criado_em >= ?", Integer.class, Timestamp.from(ciclo.getIniciadoEm()))) == null ? 0 : novos);
        CicloAgente anterior = this.cicloRepository.findFirstByTipoAndStatusInAndIdNotOrderByIniciadoEmDesc(ciclo.getTipo(), FECHADOS, ciclo.getId()).orElse(null);
        ciclo.setResumo(AgenteInteligencia.limitar(AgenteInteligencia.resumo(ciclo, anterior, comFalha), 2000));
        ciclo.setStatus(falhas > 0 ? StatusCiclo.CONCLUIDO_COM_FALHAS : StatusCiclo.CONCLUIDO);
        ciclo.setFinalizadoEm(Instant.now());
        this.cicloRepository.save(ciclo);
        log.info("Agente: ciclo {} #{} encerrado \u2014 {} conclu\u00eddas, {} com falha, {} gravados, {} alertas novos", new Object[]{ciclo.getTipo(), ciclo.getId(), concluidas, falhas, gravados, ciclo.getAlertasNovos()});
    }

    static boolean deveDisparar(String frequencia, Instant ultimaComSucesso, StatusSincronizacao ultimoStatus, Instant ultimoFim, int falhasSeguidas, Instant agora) {
        if (!AgendadorIngestao.estaVencida(frequencia, ultimaComSucesso, agora)) {
            return false;
        }
        if (ultimoStatus == StatusSincronizacao.FALHA && ultimoFim != null) {
            return !agora.isBefore(ultimoFim.plus(AgenteInteligencia.espera(falhasSeguidas)));
        }
        return true;
    }

    static Duration espera(int falhasSeguidas) {
        if (falhasSeguidas <= 0) {
            return Duration.ZERO;
        }
        int expoente = Math.min(falhasSeguidas - 1, 10);
        Duration d = Duration.ofHours(1L << expoente);
        return d.compareTo(ESPERA_MAXIMA) > 0 ? ESPERA_MAXIMA : d;
    }

    static int falhasConsecutivas(List<SincronizacaoFonte> maisRecentesPrimeiro) {
        int n = 0;
        for (SincronizacaoFonte r : maisRecentesPrimeiro) {
            if (r.getStatus() == StatusSincronizacao.IGNORADA || PENDENTES.contains((Object)r.getStatus())) continue;
            if (r.getStatus() != StatusSincronizacao.FALHA) break;
            ++n;
        }
        return n;
    }

    static String resumo(CicloAgente atual, CicloAgente anterior, List<String> comFalha) {
        StringBuilder s = new StringBuilder();
        s.append(String.format("%d de %d ingest\u00f5es conclu\u00eddas; %d registros gravados (novos ou alterados), %d sem altera\u00e7\u00e3o; %d alertas novos.", AgenteInteligencia.nz(atual.getFontesConcluidas()), AgenteInteligencia.nz(atual.getFontesDisparadas()), AgenteInteligencia.nz(atual.getRegistrosGravados()), AgenteInteligencia.nz(atual.getRegistrosSemAlteracao()), AgenteInteligencia.nz(atual.getAlertasNovos())));
        if (anterior != null) {
            s.append(String.format(" Ciclo anterior (#%d): %d gravados, %d alertas novos, %d fontes com falha.", anterior.getId(), AgenteInteligencia.nz(anterior.getRegistrosGravados()), AgenteInteligencia.nz(anterior.getAlertasNovos()), AgenteInteligencia.nz(anterior.getFontesComFalha())));
        } else {
            s.append(" Primeiro ciclo deste tipo: sem base de compara\u00e7\u00e3o.");
        }
        if (!comFalha.isEmpty()) {
            s.append(" Com falha: ").append(String.join((CharSequence)", ", comFalha.subList(0, Math.min(10, comFalha.size()))));
            if (comFalha.size() > 10) {
                s.append(" e mais ").append(comFalha.size() - 10);
            }
            s.append('.');
        }
        return s.toString();
    }

    static List<Long> idsDe(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(csv.split(",")).map(String::trim).filter(t -> !t.isEmpty()).map(Long::valueOf).toList();
    }

    private static long nz(Long v) {
        return v == null ? 0L : v;
    }

    private static int nz(Integer v) {
        return v == null ? 0 : v;
    }

    private static String limitar(String t, int max) {
        return t == null || t.length() <= max ? t : t.substring(0, max - 1) + "\u2026";
    }
}

