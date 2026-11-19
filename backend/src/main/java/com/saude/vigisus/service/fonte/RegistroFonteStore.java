package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Map;

/** Acervo de respostas oficiais, separado dos indicadores e sem inferir despesas de contratos. */
@Component
@Order(5)
public class RegistroFonteStore implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    public RegistroFonteStore(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }
    @Override public void run(ApplicationArguments args) {
        jdbc.execute("""
            create table if not exists fonte_respostas (
                execucao_id bigint primary key references sincronizacoes_fonte(id),
                fonte varchar(100) not null, origem text not null,
                sha256 varchar(64) not null, original bytea not null,
                coletado_em timestamptz not null default now()
            )
            """);
        jdbc.execute("""
            create table if not exists fonte_registros (
                fonte varchar(100) not null, chave varchar(64) not null,
                periodo varchar(4) not null, dados jsonb not null,
                execucao_id bigint not null references fonte_respostas(execucao_id),
                primary key (fonte, chave)
            )
            """);
    }
    public long salvar(String fonte, String periodo, long execucao, String origem, String hash,
                       byte[] original, List<JsonNode> rows, List<String> keys) {
        jdbc.update("insert into fonte_respostas(execucao_id,fonte,origem,sha256,original) values (?,?,?,?,?)",
                execucao, fonte, origem, hash, original);
        long changed = 0;
        for (int i=0; i<rows.size(); i++) {
            changed += jdbc.update("""
                insert into fonte_registros(fonte,chave,periodo,dados,execucao_id) values (?,?,?,?::jsonb,?)
                on conflict (fonte,chave) do update set dados=excluded.dados,execucao_id=excluded.execucao_id
                """, fonte, keys.get(i), periodo, rows.get(i).toString(), execucao);
        }
        return changed;
    }
    public Map<String,Object> listar(String fonte, int pagina) {
        var rows = jdbc.query("""
            select r.chave,r.dados::text,s.origem,s.sha256,s.coletado_em
            from fonte_registros r join fonte_respostas s on s.execucao_id=r.execucao_id
            where r.fonte=? order by r.chave limit 20 offset ?
            """, (rs,n) -> {
                try {
                    return Map.of("chave",rs.getString(1),"dados",mapper.readTree(rs.getString(2)),
                        "origem",rs.getString(3),"sha256",rs.getString(4),
                        "coletadoEm",rs.getTimestamp(5).toInstant().toString());
                } catch (java.io.IOException e) { throw new IllegalStateException(e); }
            }, fonte, (pagina-1)*20);
        return Map.of("pagina",pagina,"total",jdbc.queryForObject(
                "select count(*) from fonte_registros where fonte=?",Long.class,fonte),"registros",rows);
    }
}
