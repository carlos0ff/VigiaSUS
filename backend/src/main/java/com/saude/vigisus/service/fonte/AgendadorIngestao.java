package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.StatusFonte;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Dispara automaticamente as ingestões cujo prazo venceu.
 *
 * <p>Roda uma vez por dia e compara a última sincronização bem-sucedida de
 * cada fonte com a frequência que ela declara. Fonte mensal sincronizada há 31
 * dias é disparada; sincronizada há 10, não. Não há agenda por fonte para
 * manter — o catálogo já diz a cadência de cada uma.</p>
 *
 * <p>A falha se resolve sozinha: como o marco usado é a última sincronização
 * <em>bem-sucedida</em>, uma fonte que falhou continua vencida e é tentada de
 * novo no dia seguinte, sem regra extra.</p>
 *
 * <p>Frequências que não se traduzem em prazo — "Variável", "Eventual",
 * "Contínua" — ficam fora do agendamento. Inventar uma cadência para elas
 * produziria disparos sem fundamento sobre APIs públicas.</p>
 */
@Component
public class AgendadorIngestao {

    private static final Logger log = LoggerFactory.getLogger(AgendadorIngestao.class);

    /** Dias de cada frequência declarada no catálogo, já sem acento e em minúsculas. */
    private static final Map<String, Integer> DIAS_POR_FREQUENCIA = Map.ofEntries(
            Map.entry("diaria", 1),
            Map.entry("semanal", 7),
            Map.entry("quinzenal", 15),
            Map.entry("mensal", 30),
            Map.entry("bimestral", 60),
            Map.entry("trimestral", 90),
            Map.entry("quadrimestral", 120),
            Map.entry("semestral", 180),
            Map.entry("anual", 365),
            Map.entry("bienal", 730),
            Map.entry("decenal", 3650));

    /** Status em que a fonte entra no agendamento; desativada e pendente ficam de fora. */
    private static final Set<StatusFonte> AGENDAVEIS = Set.of(StatusFonte.ATIVA, StatusFonte.COM_FALHA);

    private final FonteDadosRepository fonteRepository;
    private final SincronizacaoService sincronizacaoService;
    private final boolean habilitado;

    /**
     * @param fonteRepository      catálogo de fontes
     * @param sincronizacaoService disparo das ingestões
     * @param habilitado           desliga o agendamento em ambientes de teste ou demonstração
     */
    public AgendadorIngestao(FonteDadosRepository fonteRepository,
                             SincronizacaoService sincronizacaoService,
                             @Value("${vigisus.agendamento.habilitado:true}") boolean habilitado) {
        this.fonteRepository = fonteRepository;
        this.sincronizacaoService = sincronizacaoService;
        this.habilitado = habilitado;
    }

    /**
     * Rodada diária, de madrugada, quando as APIs públicas estão menos carregadas.
     */
    @Scheduled(cron = "${vigisus.agendamento.cron:0 0 3 * * *}", zone = "America/Sao_Paulo")
    public void executar() {
        if (!habilitado) return;

        Set<String> integrados = Set.copyOf(sincronizacaoService.codigosIntegrados());
        Instant agora = Instant.now();
        int disparadas = 0;

        for (FonteDados fonte : fonteRepository.findAll()) {
            if (!integrados.contains(fonte.getCodigo()) || !AGENDAVEIS.contains(fonte.getStatus())) {
                continue;
            }
            if (estaVencida(fonte.getFrequenciaAtualizacao(), fonte.getUltimaSincronizacao(), agora)) {
                sincronizacaoService.disparar(fonte, "AGENDADO");
                disparadas++;
            }
        }

        log.info("Agendamento: {} ingestões disparadas", disparadas);
    }

    /**
     * Decide se a fonte deve ser sincronizada agora.
     *
     * @param frequencia          frequência declarada no catálogo
     * @param ultimaSincronizacao última sincronização bem-sucedida, ou {@code null}
     * @param agora               instante de referência
     * @return {@code true} quando nunca sincronizou ou o prazo da frequência passou;
     *         {@code false} quando a frequência não se traduz em prazo
     */
    public static boolean estaVencida(String frequencia, Instant ultimaSincronizacao, Instant agora) {
        OptionalInt dias = diasDe(frequencia);
        if (dias.isEmpty()) return false;
        if (ultimaSincronizacao == null) return true;

        return !Duration.between(ultimaSincronizacao, agora).minusDays(dias.getAsInt()).isNegative();
    }

    /**
     * @param frequencia frequência declarada, com ou sem acento
     * @return dias equivalentes, ou vazio quando a frequência não define prazo
     */
    public static OptionalInt diasDe(String frequencia) {
        if (frequencia == null || frequencia.isBlank()) return OptionalInt.empty();

        String normalizada = Normalizer.normalize(frequencia.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase();

        Integer dias = DIAS_POR_FREQUENCIA.get(normalizada);
        return dias != null ? OptionalInt.of(dias) : OptionalInt.empty();
    }
}
