package com.saude.vigisus.service.fonte;

import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.util.Map;

/** Fila persistida: a abrangência nacional não ocupa nem excede a fila de threads do servidor. */
@Component
@Order(6)
public class FiorilliFila implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final SincronizacaoService sincronizacao;
    private final FonteDadosRepository fontes;
    private volatile boolean pronta;
    public FiorilliFila(JdbcTemplate jdbc,SincronizacaoService sincronizacao,FonteDadosRepository fontes) {
        this.jdbc=jdbc; this.sincronizacao=sincronizacao; this.fontes=fontes;
    }
    @Override public void run(ApplicationArguments args) {
        jdbc.execute("""
            create table if not exists fiorilli_fila (
                codigo varchar(60) primary key references fontes_dados(codigo),
                solicitada_em timestamptz not null default now(),
                prioridade integer not null default 0,
                execucao_id bigint references sincronizacoes_fonte(id)
            )
            """);
        pronta=true;
    }
    public synchronized int enfileirar() {
        int total=adicionar(FiorilliPncpAdapter.CODIGO,2);
        for(var portal:FiorilliPortais.carregar()) {
            for(String tipo:java.util.List.of("contratos","licitacoes")) {
                total+=adicionar(portal.codigo(tipo),portal.compativel()?1:0);
            }
        }
        return total;
    }
    private int adicionar(String codigo,int prioridade) {
        return jdbc.update("""
                    insert into fiorilli_fila(codigo,prioridade) values (?,?)
                    on conflict(codigo) do update set solicitada_em=now(),execucao_id=null,prioridade=excluded.prioridade
                    where fiorilli_fila.execucao_id in (
                      select id from sincronizacoes_fonte where status in ('CONCLUIDA','FALHA','IGNORADA'))
                    """,codigo,prioridade);
    }
    public Map<String,Object> resumo() {
        var row=jdbc.queryForMap("""
            select count(*) filter(where q.execucao_id is null) as aguardando,
                   count(*) filter(where s.status in ('AGENDADA','EM_EXECUCAO')) as em_execucao,
                   count(*) filter(where s.status='CONCLUIDA') as concluidas,
                   count(*) filter(where s.status in ('FALHA','IGNORADA')) as falhas
            from fiorilli_fila q left join sincronizacoes_fonte s on s.id=q.execucao_id
            """);
        return row;
    }
    @Scheduled(fixedDelay=3000) public synchronized void processar() {
        if(!pronta) return;
        long ativas=jdbc.queryForObject("select count(*) from sincronizacoes_fonte where status in ('AGENDADA','EM_EXECUCAO')",Long.class);
        if(ativas>=2) return;
        var codigos=jdbc.queryForList("select codigo from fiorilli_fila where execucao_id is null order by prioridade desc,codigo limit ?",String.class,2-ativas);
        for(String codigo:codigos) {
            fontes.findByCodigo(codigo).ifPresent(fonte->{
                var execucao=sincronizacao.disparar(fonte,"REDE_FIORILLI");
                jdbc.update("update fiorilli_fila set execucao_id=? where codigo=? and execucao_id is null",execucao.getId(),codigo);
            });
        }
    }
}
