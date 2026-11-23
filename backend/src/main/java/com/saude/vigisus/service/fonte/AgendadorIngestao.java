package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.agente.EstadoAgente;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.StatusFonte;
import com.saude.vigisus.repository.agente.EstadoAgenteRepository;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.service.fonte.SincronizacaoService;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AgendadorIngestao {
    private static final Logger log = LoggerFactory.getLogger(AgendadorIngestao.class);
    private static final Map<String, Integer> DIAS_POR_FREQUENCIA = Map.ofEntries(Map.entry("diaria", 1), Map.entry("semanal", 7), Map.entry("quinzenal", 15), Map.entry("mensal", 30), Map.entry("bimestral", 60), Map.entry("trimestral", 90), Map.entry("quadrimestral", 120), Map.entry("semestral", 180), Map.entry("anual", 365), Map.entry("bienal", 730), Map.entry("decenal", 3650));
    private static final Set<StatusFonte> AGENDAVEIS = Set.of(StatusFonte.ATIVA, StatusFonte.COM_FALHA);
    private final FonteDadosRepository fonteRepository;
    private final SincronizacaoService sincronizacaoService;
    private final boolean habilitado;
    private final EstadoAgenteRepository estadoAgente;
    private final boolean agenteHabilitado;

    public AgendadorIngestao(FonteDadosRepository fonteRepository, SincronizacaoService sincronizacaoService, @Value(value="${vigisus.agendamento.habilitado:true}") boolean habilitado, EstadoAgenteRepository estadoAgente, @Value(value="${vigisus.agente.habilitado:true}") boolean agenteHabilitado) {
        this.estadoAgente = estadoAgente;
        this.agenteHabilitado = agenteHabilitado;
        this.fonteRepository = fonteRepository;
        this.sincronizacaoService = sincronizacaoService;
        this.habilitado = habilitado;
    }

    @Scheduled(cron="${vigisus.agendamento.cron:0 0 3 * * *}", zone="America/Sao_Paulo")
    public void executar() {
        if (!this.habilitado) {
            return;
        }
        if (this.agenteHabilitado) {
            log.info("Agendamento di\u00e1rio: o agente de monitoramento coordena os disparos; rodada ignorada");
            return;
        }
        if (this.estadoAgente.findById(1L).map(EstadoAgente::isPausado).orElse(false).booleanValue()) {
            log.info("Agendamento di\u00e1rio: monitoramento pausado; nada disparado");
            return;
        }
        Set<String> integrados = Set.copyOf(this.sincronizacaoService.codigosIntegrados());
        Instant agora = Instant.now();
        int disparadas = 0;
        for (FonteDados fonte : this.fonteRepository.findAll()) {
            if (!integrados.contains(fonte.getCodigo()) || !AGENDAVEIS.contains((Object)fonte.getStatus()) || !AgendadorIngestao.estaVencida(fonte.getFrequenciaAtualizacao(), fonte.getUltimaSincronizacao(), agora)) continue;
            this.sincronizacaoService.disparar(fonte, "AGENDADO");
            ++disparadas;
        }
        log.info("Agendamento: {} ingest\u00f5es disparadas", (Object)disparadas);
    }

    public static boolean estaVencida(String frequencia, Instant ultimaSincronizacao, Instant agora) {
        OptionalInt dias = AgendadorIngestao.diasDe(frequencia);
        if (dias.isEmpty()) {
            return false;
        }
        if (ultimaSincronizacao == null) {
            return true;
        }
        return !Duration.between(ultimaSincronizacao, agora).minusDays(dias.getAsInt()).isNegative();
    }

    public static OptionalInt diasDe(String frequencia) {
        if (frequencia == null || frequencia.isBlank()) {
            return OptionalInt.empty();
        }
        String normalizada = Normalizer.normalize(frequencia.trim(), Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase();
        Integer dias = DIAS_POR_FREQUENCIA.get(normalizada);
        return dias != null ? OptionalInt.of(dias) : OptionalInt.empty();
    }
}

