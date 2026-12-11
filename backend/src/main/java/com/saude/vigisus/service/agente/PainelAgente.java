package com.saude.vigisus.service.agente;

import com.saude.vigisus.domain.agente.CicloAgente;
import com.saude.vigisus.domain.agente.EstadoAgente;
import com.saude.vigisus.repository.agente.CicloAgenteRepository;
import com.saude.vigisus.service.agente.AgenteInteligencia;
import com.saude.vigisus.service.fonte.AgendadorIngestao;
import com.saude.vigisus.service.fonte.SincronizacaoService;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;

@Service
public class PainelAgente {
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private final AgenteInteligencia agente;
    private final CicloAgenteRepository ciclos;
    private final SincronizacaoService sincronizacao;
    private final JdbcTemplate jdbc;
    private final String cronContinuo;
    private final String cronSemanal;

    public PainelAgente(AgenteInteligencia agente, CicloAgenteRepository ciclos, SincronizacaoService sincronizacao, JdbcTemplate jdbc, @Value(value="${vigisus.agente.cron-continuo:0 15 * * * *}") String cronContinuo, @Value(value="${vigisus.agente.cron-semanal:0 0 2 * * SUN}") String cronSemanal) {
        this.agente = agente;
        this.ciclos = ciclos;
        this.sincronizacao = sincronizacao;
        this.jdbc = jdbc;
        this.cronContinuo = cronContinuo;
        this.cronSemanal = cronSemanal;
    }

    public Painel painel() {
        Instant agora = Instant.now();
        List<Integracao> integracoes = this.integracoes(agora);
        int monitoradas = (int)integracoes.stream().filter(i -> "ATIVA".equals(i.status()) || "COM_FALHA".equals(i.status())).count();
        int sincronizadas = (int)integracoes.stream().filter(i -> i.ultimaSincronizacao() != null).count();
        Atividade atividade = this.atividade();
        return new Painel(agora, this.estado(agora, integracoes), integracoes.size(), monitoradas, sincronizadas, integracoes.size() - monitoradas, this.janela(7, agora), this.janela(30, agora), this.alertas(agora), atividade, integracoes, this.ciclos.findAllByOrderByIniciadoEmDesc(PageRequest.of(0, 25)).stream().map(this::ciclo).toList());
    }

    public List<Ciclo> historico(int limite) {
        return this.ciclos.findAllByOrderByIniciadoEmDesc(PageRequest.of(0, Math.max(1, Math.min(limite, 200)))).stream().map(this::ciclo).toList();
    }

    public Atividade atividade() {
        Instant agora = Instant.now();
        List<ExecucaoAtiva> execucoes = this.jdbc.query("select s.id, f.codigo, f.nome, s.status, s.disparo, s.iniciado_em\n  from sincronizacoes_fonte s join fontes_dados f on f.id = s.fonte_id\n where s.status in ('AGENDADA','EM_EXECUCAO')\n order by s.iniciado_em", (rs, i) -> new ExecucaoAtiva(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant()));
        Instant inicioDia = ZonedDateTime.now(FUSO).toLocalDate().atStartOfDay(FUSO).toInstant();
        Map<String, Object> hoje = this.jdbc.queryForMap("select count(*) filter (where status = 'CONCLUIDA') concluidas,\n       count(*) filter (where status = 'FALHA') falhas\n  from sincronizacoes_fonte where iniciado_em >= ?", Timestamp.from(inicioDia));
        EstadoAgente e = this.agente.estado();
        List<Ciclo> abertos = this.ciclos.findByStatusIn(AgenteInteligencia.ABERTOS).stream().map(this::ciclo).toList();
        return new Atividade(agora, this.statusCurto(e, abertos.isEmpty() && execucoes.isEmpty()), e.isPausado(), execucoes, abertos, ((Number)hoje.get("concluidas")).longValue(), ((Number)hoje.get("falhas")).longValue());
    }

    private Estado estado(Instant agora, List<Integracao> integracoes) {
        String status;
        boolean falhas;
        EstadoAgente e = this.agente.estado();
        boolean bl = falhas = integracoes.stream().anyMatch(i -> "COM_FALHA".equals(i.status())) || this.ciclos.findAllByOrderByIniciadoEmDesc(PageRequest.of(0, 1)).stream().anyMatch(c -> c.getStatus().name().equals("FALHOU"));
        String rotulo = switch (status = !this.agente.habilitado() ? "DESABILITADO" : (e.isPausado() ? "PAUSADO" : (falhas ? "COM_FALHAS" : "ATIVO"))) {
            case "DESABILITADO" -> "Desabilitado neste ambiente";
            case "PAUSADO" -> "Pausado";
            case "COM_FALHAS" -> "Ativo, com falhas";
            default -> "Ativo";
        };
        boolean roda = this.agente.habilitado() && !e.isPausado();
        return new Estado(status, rotulo, this.agente.habilitado(), e.isPausado(), e.getMotivoPausa(), e.getAlteradoEm(), e.getUltimaVerificacao(), roda ? this.proxima(this.cronContinuo) : null, roda ? this.proxima(this.cronSemanal) : null, "De hora em hora (" + this.cronContinuo + ")", "Semanal (" + this.cronSemanal + ")");
    }

    private String statusCurto(EstadoAgente e, boolean ocioso) {
        if (!this.agente.habilitado()) {
            return "DESABILITADO";
        }
        if (e.isPausado()) {
            return "PAUSADO";
        }
        return ocioso ? "AGUARDANDO" : "TRABALHANDO";
    }

    private Janela janela(int dias, Instant agora) {
        Map<String, Object> m = this.jdbc.queryForMap("select count(*) filter (where status <> 'IGNORADA') execucoes,\n       count(*) filter (where status = 'CONCLUIDA') concluidas,\n       count(*) filter (where status = 'FALHA') falhas,\n       sum(registros_persistidos) filter (where status = 'CONCLUIDA') gravados,\n       sum(registros_ignorados) filter (where status = 'CONCLUIDA') sem_alteracao,\n       avg(extract(epoch from (finalizado_em - iniciado_em))) filter (where status = 'CONCLUIDA') duracao\n  from sincronizacoes_fonte where iniciado_em >= ?", Timestamp.from(agora.minus(Duration.ofDays(dias))));
        long concluidas = PainelAgente.num(m.get("concluidas"));
        long falhas = PainelAgente.num(m.get("falhas"));
        return new Janela(dias, PainelAgente.num(m.get("execucoes")), concluidas, falhas, m.get("gravados") == null ? null : Long.valueOf(PainelAgente.num(m.get("gravados"))), m.get("sem_alteracao") == null ? null : Long.valueOf(PainelAgente.num(m.get("sem_alteracao"))), concluidas + falhas == 0L ? null : Double.valueOf(100.0 * (double)concluidas / (double)(concluidas + falhas)), m.get("duracao") == null ? null : Double.valueOf(((Number)m.get("duracao")).doubleValue()));
    }

    private Alertas alertas(Instant agora) {
        Map<String, Object> m = this.jdbc.queryForMap("select count(*) filter (where situacao <> 'DESCARTADO') ativos,\n       count(*) filter (where situacao = 'ABERTO') abertos,\n       count(*) filter (where situacao = 'EM_ANALISE') em_analise,\n       count(*) filter (where criado_em >= ?) novos\n  from alertas_monitoramento", Timestamp.from(agora.minus(Duration.ofDays(7L))));
        long abertos = PainelAgente.num(m.get("abertos"));
        long analise = PainelAgente.num(m.get("em_analise"));
        return new Alertas(PainelAgente.num(m.get("ativos")), abertos + analise, abertos, analise, PainelAgente.num(m.get("novos")));
    }

    private List<Integracao> integracoes(Instant agora) {
        Set<String> integradas = Set.copyOf(this.sincronizacao.codigosIntegrados());
        HashMap<String, List<String>> historico = new HashMap<>();
        HashMap<String, Instant> fimUltima = new HashMap<>();
        HashMap<String, String> erroUltima = new HashMap<>();
        this.jdbc.query("select f.codigo, s.status, s.finalizado_em, s.mensagem_erro\n  from (select *, row_number() over (partition by fonte_id order by iniciado_em desc) n\n          from sincronizacoes_fonte where status <> 'IGNORADA') s\n  join fontes_dados f on f.id = s.fonte_id\n where s.n <= 12 order by f.codigo, s.n", rs -> {
            String codigo = rs.getString(1);
            List<String> lista = historico.computeIfAbsent(codigo, k -> new ArrayList<>());
            if (lista.isEmpty()) {
                Timestamp fim = rs.getTimestamp(3);
                fimUltima.put(codigo, fim == null ? null : fim.toInstant());
                erroUltima.put(codigo, rs.getString(4));
            }
            lista.add(rs.getString(2));
        });
        ArrayList<Integracao> lista = new ArrayList<Integracao>();
        this.jdbc.query("select codigo, nome, orgao, status, frequencia_atualizacao, requer_credencial,\n       ultima_sincronizacao, url_origem from fontes_dados order by nome", rs -> {
            String criterio;
            Timestamp ts;
            String codigo = rs.getString(1);
            if (!integradas.contains(codigo)) {
                return;
            }
            List<String> h = historico.getOrDefault(codigo, List.of());
            int falhas = 0;
            for (String s : h) {
                if ("AGENDADA".equals(s) || "EM_EXECUCAO".equals(s)) continue;
                if (!"FALHA".equals(s)) break;
                ++falhas;
            }
            Instant ultimaOk = (ts = rs.getTimestamp(7)) == null ? null : ts.toInstant();
            String freq = rs.getString(5);
            String status = rs.getString(4);
            Instant proxima = null;
            OptionalInt dias = AgendadorIngestao.diasDe(freq);
            if (!AgenteInteligencia.HABILITADAS.stream().map(Enum::name).toList().contains(status)) {
                criterio = "Fora das rodadas at\u00e9 a fonte ser habilitada (status " + status + ").";
            } else if (dias.isEmpty()) {
                proxima = this.proxima(this.cronSemanal);
                criterio = "Frequ\u00eancia \"" + (freq == null ? "n\u00e3o declarada" : freq) + "\" sem prazo: s\u00f3 na varredura semanal.";
            } else {
                String ultimoStatus;
                Instant porPrazo = ultimaOk == null ? agora : ultimaOk.plus(Duration.ofDays(dias.getAsInt()));
                String string = ultimoStatus = h.isEmpty() ? null : (String)h.get(0);
                if ("FALHA".equals(ultimoStatus) && fimUltima.get(codigo) != null) {
                    Instant porEspera = ((Instant)fimUltima.get(codigo)).plus(AgenteInteligencia.espera(falhas));
                    proxima = porPrazo.isAfter(porEspera) ? porPrazo : porEspera;
                    criterio = "Prazo " + freq.toLowerCase() + "; " + falhas + " falha(s) seguida(s), nova tentativa ap\u00f3s " + AgenteInteligencia.espera(falhas).toHours() + " h.";
                } else {
                    proxima = porPrazo;
                    criterio = "Prazo " + freq.toLowerCase() + " desde a \u00faltima sincroniza\u00e7\u00e3o bem-sucedida.";
                }
                Instant rodada = PainelAgente.proximaApos(this.cronContinuo, proxima.isBefore(agora) ? agora : proxima);
                if (rodada != null) {
                    proxima = rodada;
                }
            }
            lista.add(new Integracao(codigo, rs.getString(2), rs.getString(3), status, freq, rs.getBoolean(6), ultimaOk, h.isEmpty() ? null : (String)h.get(0), (Instant)fimUltima.get(codigo), (String)erroUltima.get(codigo), falhas, proxima, criterio, rs.getString(8)));
        });
        return lista;
    }

    private Ciclo ciclo(CicloAgente c) {
        return new Ciclo(c.getId(), c.getTipo().name(), c.getTipo().getRotulo(), c.getDisparo(), c.getStatus().name(), c.getStatus().getRotulo(), c.getIniciadoEm(), c.getColetaConcluidaEm(), c.getFinalizadoEm(), c.getFontesAvaliadas(), c.getFontesDisparadas(), c.getFontesConcluidas(), c.getFontesComFalha(), c.getRegistrosLidos(), c.getRegistrosGravados(), c.getRegistrosSemAlteracao(), c.getRegrasAvaliadas(), c.getAlertasNovos(), c.getResumo());
    }

    private Instant proxima(String cron) {
        return PainelAgente.proximaApos(cron, Instant.now());
    }

    private static Instant proximaApos(String cron, Instant depois) {
        try {
            ZonedDateTime z = CronExpression.parse(cron).next(depois.atZone(FUSO));
            return z == null ? null : z.toInstant();
        }
        catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static long num(Object o) {
        return o == null ? 0L : ((Number)o).longValue();
    }

    public record Atividade(Instant em, String status, boolean pausado, List<ExecucaoAtiva> execucoes, List<Ciclo> ciclosAbertos, long concluidasHoje, long falhasHoje) {
    }

    public record Painel(Instant geradoEm, Estado estado, int fontesIntegradas, int apisMonitoradas, int basesSincronizadas, int pendentesConfiguracao, Janela semana, Janela mes, Alertas alertas, Atividade atividade, List<Integracao> integracoes, List<Ciclo> ciclos) {
    }

    public record Estado(String status, String rotulo, boolean habilitado, boolean pausado, String motivoPausa, Instant alteradoEm, Instant ultimaVerificacao, Instant proximaContinua, Instant proximaSemanal, String cadenciaContinua, String cadenciaSemanal) {
    }

    public record Janela(int dias, long execucoes, long concluidas, long falhas, Long registrosGravados, Long registrosSemAlteracao, Double taxaSucesso, Double duracaoMediaSegundos) {
    }

    public record Alertas(long ativos, long pendentesRevisao, long abertos, long emAnalise, long novos7Dias) {
    }

    public record Ciclo(long id, String tipo, String tipoRotulo, String disparo, String status, String statusRotulo, Instant iniciadoEm, Instant coletaConcluidaEm, Instant finalizadoEm, Integer fontesAvaliadas, Integer fontesDisparadas, Integer fontesConcluidas, Integer fontesComFalha, Long registrosLidos, Long registrosGravados, Long registrosSemAlteracao, Integer regrasAvaliadas, Integer alertasNovos, String resumo) {
    }

    public record Integracao(String codigo, String nome, String orgao, String status, String frequencia, boolean requerCredencial, Instant ultimaSincronizacao, String ultimaExecucaoStatus, Instant ultimaExecucaoFim, String ultimoErro, int falhasSeguidas, Instant proximaPrevista, String criterioProxima, String urlOrigem) {
    }

    public record ExecucaoAtiva(long id, String fonteCodigo, String fonteNome, String status, String disparo, Instant iniciadoEm) {
    }
}

