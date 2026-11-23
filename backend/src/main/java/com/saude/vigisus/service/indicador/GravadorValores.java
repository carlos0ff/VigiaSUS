package com.saude.vigisus.service.indicador;

import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.SituacaoValor;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Component;

@Component
public class GravadorValores {
    private static final int TAMANHO_LOTE = 1000;
    private static final String UPSERT = "insert into valores_indicador\n    (indicador_id, codigo_localidade, periodo, valor,\n     denominador_populacional, situacao, sincronizacao_id, atualizado_em)\nvalues (?, ?, ?, ?, ?, ?, ?, ?)\non conflict (indicador_id, codigo_localidade, periodo) do update set\n    valor = excluded.valor,\n    denominador_populacional = excluded.denominador_populacional,\n    situacao = case\n        when ? and valores_indicador.situacao <> 'PRELIMINAR' then 'REVISADO'\n        else excluded.situacao\n    end,\n    sincronizacao_id = excluded.sincronizacao_id,\n    atualizado_em = excluded.atualizado_em\nwhere valores_indicador.valor is distinct from excluded.valor\n";
    private static final String VALORES_EXISTENTES = "select codigo_localidade, periodo, valor\n  from valores_indicador\n where indicador_id = ?\n";
    private static final String CONSOLIDAR_ANTERIORES = "update valores_indicador\n   set situacao = 'CONSOLIDADO', atualizado_em = ?\n where indicador_id = ?\n   and periodo < ?\n   and situacao = 'PRELIMINAR'\n";
    private final JdbcTemplate jdbc;

    public GravadorValores(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Totais gravar(Indicador indicador, List<Linha> linhas, Long sincronizacaoId, boolean marcarRevisao) {
        Timestamp agora = Timestamp.from(Instant.now());
        HashMap<String, BigDecimal> existentes = new HashMap<>();
        this.jdbc.query(VALORES_EXISTENTES, (RowCallbackHandler) rs -> existentes.put(GravadorValores.chave(rs.getInt(1), rs.getString(2)), rs.getBigDecimal(3)), indicador.getId());
        List<Linha> mudaram = linhas.stream().filter(l -> {
            BigDecimal atual = existentes.get(GravadorValores.chave(l.codigoLocalidade(), l.periodo()));
            return atual == null || atual.compareTo(l.valor()) != 0;
        }).toList();
        if (mudaram.isEmpty()) {
            return new Totais(0L, linhas.size());
        }
        int[][] resultados = this.jdbc.batchUpdate(UPSERT, mudaram, 1000, (ps, linha) -> {
            ps.setLong(1, indicador.getId());
            ps.setInt(2, linha.codigoLocalidade());
            ps.setString(3, linha.periodo());
            ps.setBigDecimal(4, linha.valor());
            if (linha.denominador() != null) {
                ps.setLong(5, linha.denominador());
            } else {
                ps.setNull(5, -5);
            }
            ps.setString(6, linha.situacao().name());
            if (sincronizacaoId != null) {
                ps.setLong(7, sincronizacaoId);
            } else {
                ps.setNull(7, -5);
            }
            ps.setTimestamp(8, agora);
            ps.setBoolean(9, marcarRevisao);
        });
        long gravados = 0L;
        int[][] nArray = resultados;
        int n = nArray.length;
        for (int i = 0; i < n; ++i) {
            int[] lote;
            for (int afetadas : lote = nArray[i]) {
                if (afetadas <= 0) continue;
                gravados += (long)afetadas;
            }
        }
        return new Totais(gravados, (long)linhas.size() - gravados);
    }

    private static String chave(int codigoLocalidade, String periodo) {
        return codigoLocalidade + "|" + periodo;
    }

    public int consolidarAnteriores(Indicador indicador, String periodoCorrente) {
        return this.jdbc.update(CONSOLIDAR_ANTERIORES, Timestamp.from(Instant.now()), indicador.getId(), periodoCorrente);
    }

    public record Totais(long gravados, long ignorados) {
    }

    public record Linha(int codigoLocalidade, String periodo, BigDecimal valor, Long denominador, SituacaoValor situacao) {
    }
}

