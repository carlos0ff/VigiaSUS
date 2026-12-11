package com.saude.vigisus.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping(value={"/api/monitoramento/cobertura"})
public class CoberturaMonitoramentoController {
    private static final Set<String> UFS = Set.of("AC", "AL", "AM", "AP", "BA", "CE", "DF", "ES", "GO", "MA", "MG", "MS", "MT", "PA", "PB", "PE", "PI", "PR", "RJ", "RN", "RO", "RR", "RS", "SC", "SE", "SP", "TO");
    private static final String POR_MUNICIPIO = "select l.codigo_ibge, l.nome, l.sigla_uf,\n       exists (select 1 from valores_indicador v where v.codigo_localidade = l.codigo_ibge) as coletado,\n       (select count(*) from alertas_monitoramento a\n         where a.codigo_localidade = l.codigo_ibge and a.situacao <> 'DESCARTADO') as alertas\n  from localidades l\n where l.tipo = 'MUNICIPIO'\n";
    private final JdbcTemplate jdbc;

    public CoberturaMonitoramentoController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public Cobertura cobertura() {
        List<PorUf> porUf = this.jdbc.query("select sigla_uf, count(*) total, count(*) filter (where coletado) coletados,\n       count(*) filter (where coletado and alertas > 0) com_alertas\n  from (select l.codigo_ibge, l.nome, l.sigla_uf,\n       exists (select 1 from valores_indicador v where v.codigo_localidade = l.codigo_ibge) as coletado,\n       (select count(*) from alertas_monitoramento a\n         where a.codigo_localidade = l.codigo_ibge and a.situacao <> 'DESCARTADO') as alertas\n  from localidades l\n where l.tipo = 'MUNICIPIO'\n) m group by sigla_uf order by sigla_uf", (rs, i) -> {
            long total = rs.getLong("total");
            long coletados = rs.getLong("coletados");
            return new PorUf(rs.getString("sigla_uf"), total, coletados, rs.getLong("com_alertas"), total == 0L ? 0.0 : (double)Math.round(1000.0 * (double)coletados / (double)total) / 10.0);
        });
        Instant localidades = this.jdbc.query("select ultima_sincronizacao from fontes_dados where codigo = 'ibge-localidades'", rs -> rs.next() && rs.getTimestamp(1) != null ? rs.getTimestamp(1).toInstant() : null);
        long total = porUf.stream().mapToLong(PorUf::total).sum();
        long coletados = porUf.stream().mapToLong(PorUf::coletados).sum();
        long comAlertas = porUf.stream().mapToLong(PorUf::comAlertas).sum();
        long ufs = porUf.stream().filter(u -> u.coletados() > 0L).count();
        return new Cobertura(total, coletados, comAlertas, ufs, porUf.size(), localidades, "Coletado = munic\u00edpio com ao menos um indicador importado (CNES, SICONFI ou IBGE). Com alertas = ao menos um alerta n\u00e3o descartado.", porUf);
    }

    @GetMapping(value={"/municipios"})
    public List<Municipio> municipios(@RequestParam(required=false) String uf) {
        Object[] objectArray;
        String sigla;
        String string = sigla = uf == null || uf.isBlank() ? null : uf.trim().toUpperCase();
        if (sigla != null && !UFS.contains(sigla)) {
            throw new ResponseStatusException((HttpStatusCode)HttpStatus.BAD_REQUEST, "UF desconhecida: " + uf);
        }
        String sql = POR_MUNICIPIO + (sigla == null ? "" : " and l.sigla_uf = ?") + " order by l.sigla_uf, l.nome";
        if (sigla == null) {
            objectArray = new Object[]{};
        } else {
            Object[] objectArray2 = new Object[1];
            objectArray = objectArray2;
            objectArray2[0] = sigla;
        }
        Object[] args = objectArray;
        return this.jdbc.query(sql, (rs, i) -> {
            boolean coletado = rs.getBoolean("coletado");
            long alertas = rs.getLong("alertas");
            return new Municipio(rs.getInt("codigo_ibge"), rs.getString("nome"), rs.getString("sigla_uf"), !coletado ? "sem-coleta" : (alertas > 0L ? "com-alertas" : "sem-alertas"), alertas);
        }, args);
    }

    @GetMapping(value={"/municipios/{codigo}"})
    public Municipio municipio(@PathVariable int codigo) {
        List<Municipio> um = this.jdbc.query("select l.codigo_ibge, l.nome, l.sigla_uf,\n       exists (select 1 from valores_indicador v where v.codigo_localidade = l.codigo_ibge) as coletado,\n       (select count(*) from alertas_monitoramento a\n         where a.codigo_localidade = l.codigo_ibge and a.situacao <> 'DESCARTADO') as alertas\n  from localidades l\n where l.tipo = 'MUNICIPIO'\n and l.codigo_ibge = ?", (rs, i) -> {
            boolean coletado = rs.getBoolean("coletado");
            long alertas = rs.getLong("alertas");
            return new Municipio(rs.getInt("codigo_ibge"), rs.getString("nome"), rs.getString("sigla_uf"), !coletado ? "sem-coleta" : (alertas > 0L ? "com-alertas" : "sem-alertas"), alertas);
        }, codigo);
        if (um.isEmpty()) {
            throw new ResponseStatusException((HttpStatusCode)HttpStatus.NOT_FOUND, "Munic\u00edpio fora da tabela do IBGE");
        }
        return um.get(0);
    }

    public record Cobertura(long municipiosTotal, long municipiosColetados, long municipiosComAlertas, long ufsComColeta, long ufsTotal, Instant localidadesAtualizadasEm, String criterio, List<PorUf> porUf) {
    }

    public record Municipio(int codigo, String nome, String uf, String situacao, long alertas) {
    }

    public record PorUf(String uf, long total, long coletados, long comAlertas, double percentual) {
    }
}

