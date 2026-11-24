package com.saude.vigisus.api.controller;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Cobertura territorial do monitoramento: quais municípios têm dados importados e quais têm alertas.
 *
 * <p>Separa três estados que a tela não pode confundir: <b>sem coleta</b> (nenhum indicador
 * importado para o município), <b>coletado sem alertas</b> e <b>com alertas</b>. "Zero alertas"
 * só é verdade para quem foi coletado.</p>
 *
 * <p>O total vem da tabela de localidades, carregada da API de localidades do IBGE pela fonte
 * {@code ibge-localidades}; nada aqui fixa o número de municípios. Alertas descartados na revisão
 * não contam.</p>
 */
@RestController
@RequestMapping("/api/monitoramento/cobertura")
public class CoberturaMonitoramentoController {

    private static final Set<String> UFS = Set.of("AC", "AL", "AM", "AP", "BA", "CE", "DF", "ES", "GO", "MA", "MG",
            "MS", "MT", "PA", "PB", "PE", "PI", "PR", "RJ", "RN", "RO", "RR", "RS", "SC", "SE", "SP", "TO");

    /** Situação de cada município, calculada uma vez por consulta. */
    private static final String POR_MUNICIPIO = """
            select l.codigo_ibge, l.nome, l.sigla_uf,
                   exists (select 1 from valores_indicador v where v.codigo_localidade = l.codigo_ibge) as coletado,
                   (select count(*) from alertas_monitoramento a
                     where a.codigo_localidade = l.codigo_ibge and a.situacao <> 'DESCARTADO') as alertas
              from localidades l
             where l.tipo = 'MUNICIPIO'
            """;

    private final JdbcTemplate jdbc;

    public CoberturaMonitoramentoController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Totais nacionais e por UF.
     *
     * @return municípios totais, coletados e com alertas, e a data da última importação de localidades
     */
    @GetMapping
    public Cobertura cobertura() {
        List<PorUf> porUf = jdbc.query("""
                select sigla_uf, count(*) total, count(*) filter (where coletado) coletados,
                       count(*) filter (where coletado and alertas > 0) com_alertas
                  from (""" + POR_MUNICIPIO + """
                       ) m group by sigla_uf order by sigla_uf""",
                (rs, i) -> {
                    long total = rs.getLong("total");
                    long coletados = rs.getLong("coletados");
                    return new PorUf(rs.getString("sigla_uf"), total, coletados, rs.getLong("com_alertas"),
                            total == 0 ? 0 : Math.round(1000.0 * coletados / total) / 10.0);
                });
        Instant localidades = jdbc.query(
                "select ultima_sincronizacao from fontes_dados where codigo = 'ibge-localidades'",
                rs -> rs.next() && rs.getTimestamp(1) != null ? rs.getTimestamp(1).toInstant() : null);
        long total = porUf.stream().mapToLong(PorUf::total).sum();
        long coletados = porUf.stream().mapToLong(PorUf::coletados).sum();
        long comAlertas = porUf.stream().mapToLong(PorUf::comAlertas).sum();
        long ufs = porUf.stream().filter(u -> u.coletados() > 0).count();
        return new Cobertura(total, coletados, comAlertas, ufs, porUf.size(), localidades,
                "Coletado = município com ao menos um indicador importado (CNES, SICONFI ou IBGE). "
                        + "Com alertas = ao menos um alerta não descartado.", porUf);
    }

    /**
     * Situação de cada município de uma UF, ou de todos.
     *
     * @param uf sigla da UF; ausente devolve o país inteiro
     * @return código, nome, UF, situação ({@code sem-coleta}, {@code sem-alertas}, {@code com-alertas}) e alertas
     */
    @GetMapping("/municipios")
    public List<Municipio> municipios(@RequestParam(required = false) String uf) {
        String sigla = uf == null || uf.isBlank() ? null : uf.trim().toUpperCase();
        if (sigla != null && !UFS.contains(sigla)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "UF desconhecida: " + uf);
        }
        String sql = POR_MUNICIPIO + (sigla == null ? "" : " and l.sigla_uf = ?") + " order by l.sigla_uf, l.nome";
        Object[] args = sigla == null ? new Object[0] : new Object[]{sigla};
        return jdbc.query(sql, (rs, i) -> {
            boolean coletado = rs.getBoolean("coletado");
            long alertas = rs.getLong("alertas");
            return new Municipio(rs.getInt("codigo_ibge"), rs.getString("nome"), rs.getString("sigla_uf"),
                    !coletado ? "sem-coleta" : alertas > 0 ? "com-alertas" : "sem-alertas", alertas);
        }, args);
    }

    /** Situação de um município. */
    @GetMapping("/municipios/{codigo}")
    public Municipio municipio(@PathVariable int codigo) {
        List<Municipio> um = jdbc.query(POR_MUNICIPIO + " and l.codigo_ibge = ?", (rs, i) -> {
            boolean coletado = rs.getBoolean("coletado");
            long alertas = rs.getLong("alertas");
            return new Municipio(rs.getInt("codigo_ibge"), rs.getString("nome"), rs.getString("sigla_uf"),
                    !coletado ? "sem-coleta" : alertas > 0 ? "com-alertas" : "sem-alertas", alertas);
        }, codigo);
        if (um.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Município fora da tabela do IBGE");
        return um.get(0);
    }

    public record PorUf(String uf, long total, long coletados, long comAlertas, double percentual) {
    }

    public record Cobertura(long municipiosTotal, long municipiosColetados, long municipiosComAlertas,
                            long ufsComColeta, long ufsTotal, Instant localidadesAtualizadasEm, String criterio,
                            List<PorUf> porUf) {
    }

    public record Municipio(int codigo, String nome, String uf, String situacao, long alertas) {
    }
}
