package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.service.fonte.FiorilliPortais;
import com.saude.vigisus.service.fonte.SincronizacaoService;
import java.util.List;
import java.util.Map;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Order(value=6)
public class FiorilliFila
implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final SincronizacaoService sincronizacao;
    private final FonteDadosRepository fontes;
    private volatile boolean pronta;

    public FiorilliFila(JdbcTemplate jdbc, SincronizacaoService sincronizacao, FonteDadosRepository fontes) {
        this.jdbc = jdbc;
        this.sincronizacao = sincronizacao;
        this.fontes = fontes;
    }

    @Override
    public void run(ApplicationArguments args) {
        this.jdbc.execute("create table if not exists fiorilli_fila (\n    codigo varchar(60) primary key references fontes_dados(codigo),\n    solicitada_em timestamptz not null default now(),\n    prioridade integer not null default 0,\n    execucao_id bigint references sincronizacoes_fonte(id)\n)\n");
        this.pronta = true;
    }

    public synchronized int enfileirar() {
        int total = this.adicionar("fiorilli-pncp-brasil", 2);
        for (FiorilliPortais.Portal portal : FiorilliPortais.carregar()) {
            for (String tipo : List.of("contratos", "licitacoes")) {
                total += this.adicionar(portal.codigo(tipo), portal.compativel() ? 1 : 0);
            }
        }
        return total;
    }

    private int adicionar(String codigo, int prioridade) {
        return this.jdbc.update("insert into fiorilli_fila(codigo,prioridade) values (?,?)\non conflict(codigo) do update set solicitada_em=now(),execucao_id=null,prioridade=excluded.prioridade\nwhere fiorilli_fila.execucao_id in (\n  select id from sincronizacoes_fonte where status in ('CONCLUIDA','FALHA','IGNORADA'))\n", codigo, prioridade);
    }

    public Map<String, Object> resumo() {
        Map<String, Object> row = this.jdbc.queryForMap("select count(*) filter(where q.execucao_id is null) as aguardando,\n       count(*) filter(where s.status in ('AGENDADA','EM_EXECUCAO')) as em_execucao,\n       count(*) filter(where s.status='CONCLUIDA') as concluidas,\n       count(*) filter(where s.status in ('FALHA','IGNORADA')) as falhas\nfrom fiorilli_fila q left join sincronizacoes_fonte s on s.id=q.execucao_id\n");
        return row;
    }

    @Scheduled(fixedDelay=3000L)
    public synchronized void processar() {
        if (!this.pronta) {
            return;
        }
        long ativas = this.jdbc.queryForObject("select count(*) from sincronizacoes_fonte where status in ('AGENDADA','EM_EXECUCAO')", Long.class);
        if (ativas >= 2L) {
            return;
        }
        List<String> codigos = this.jdbc.queryForList("select codigo from fiorilli_fila where execucao_id is null order by prioridade desc,codigo limit ?", String.class, 2L - ativas);
        for (String codigo : codigos) {
            this.fontes.findByCodigo(codigo).ifPresent(fonte -> {
                SincronizacaoFonte execucao = this.sincronizacao.disparar((FonteDados)fonte, "REDE_FIORILLI");
                this.jdbc.update("update fiorilli_fila set execucao_id=? where codigo=? and execucao_id is null", execucao.getId(), codigo);
            });
        }
    }
}

