package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Order(value=5)
public class RegistroFonteStore
implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public RegistroFonteStore(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @Override
    public void run(ApplicationArguments args) {
        this.jdbc.execute("create table if not exists fonte_respostas (\n    execucao_id bigint primary key references sincronizacoes_fonte(id),\n    fonte varchar(100) not null, origem text not null,\n    sha256 varchar(64) not null, original bytea not null,\n    coletado_em timestamptz not null default now()\n)\n");
        this.jdbc.execute("create table if not exists fonte_registros (\n    fonte varchar(100) not null, chave varchar(64) not null,\n    periodo varchar(4) not null, dados jsonb not null,\n    execucao_id bigint not null references fonte_respostas(execucao_id),\n    primary key (fonte, chave)\n)\n");
    }

    public long salvar(String fonte, String periodo, long execucao, String origem, String hash, byte[] original, List<JsonNode> rows, List<String> keys) {
        this.jdbc.update("insert into fonte_respostas(execucao_id,fonte,origem,sha256,original) values (?,?,?,?,?)", execucao, fonte, origem, hash, original);
        long changed = 0L;
        for (int i = 0; i < rows.size(); ++i) {
            changed += (long)this.jdbc.update("insert into fonte_registros(fonte,chave,periodo,dados,execucao_id) values (?,?,?,?::jsonb,?)\non conflict (fonte,chave) do update set dados=excluded.dados,execucao_id=excluded.execucao_id\n", fonte, keys.get(i), periodo, rows.get(i).toString(), execucao);
        }
        return changed;
    }

    public Map<String, Object> listar(String fonte, int pagina) {
        List<Map> rows = this.jdbc.query("select r.chave,r.dados::text,s.origem,s.sha256,s.coletado_em\nfrom fonte_registros r join fonte_respostas s on s.execucao_id=r.execucao_id\nwhere r.fonte=? order by r.chave limit 20 offset ?\n", (rs, n) -> {
            try {
                return Map.of("chave", rs.getString(1), "dados", this.mapper.readTree(rs.getString(2)), "origem", rs.getString(3), "sha256", rs.getString(4), "coletadoEm", rs.getTimestamp(5).toInstant().toString());
            }
            catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }, fonte, (pagina - 1) * 20);
        return Map.of("pagina", pagina, "total", this.jdbc.queryForObject("select count(*) from fonte_registros where fonte=?", Long.class, fonte), "registros", rows);
    }
}

