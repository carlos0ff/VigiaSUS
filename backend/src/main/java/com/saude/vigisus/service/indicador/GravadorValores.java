package com.saude.vigisus.service.indicador;

import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.SituacaoValor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Grava valores de indicador em lote, com upsert resolvido pelo banco.
 *
 * <p>Substitui a gravação entidade a entidade pelo JPA, que custava um
 * {@code INSERT} por linha: com a chave {@code IDENTITY}, o Hibernate precisa
 * do id gerado antes de seguir e não consegue agrupar. A ingestão do PIB
 * municipal levava 64 segundos para gravar 55.700 valores.</p>
 *
 * <p>Duas camadas evitam trabalho inútil. Primeiro, uma leitura leve — três
 * colunas, sem montar entidades — descarta em memória as linhas que voltaram
 * idênticas. Sem ela, a reexecução sem mudanças, que é o caso comum de uma
 * ingestão agendada, mandava todas as linhas ao banco só para descobrir que
 * nada mudou, e ficou mais lenta que a versão anterior. Depois, o restante vai
 * em lote, e a restrição única {@code uk_valor_indicador} com
 * {@code ON CONFLICT} garante a idempotência mesmo que duas execuções corram
 * em paralelo.</p>
 *
 * <p>Usa JDBC direto por escolha, não por atalho: as entidades gravadas aqui
 * não são relidas na mesma transação, então o cache do Hibernate não fica
 * inconsistente.</p>
 */
@Component
public class GravadorValores {

    /** Linhas por ida ao banco. */
    private static final int TAMANHO_LOTE = 1_000;

    /*
     * A situação só vira REVISADO quando o chamador pede e o valor anterior já
     * estava fechado: atualizar um mês ainda preliminar é a série evoluindo,
     * não a fonte corrigindo um número publicado.
     */
    private static final String UPSERT = """
            insert into valores_indicador
                (indicador_id, codigo_localidade, periodo, valor,
                 denominador_populacional, situacao, sincronizacao_id, atualizado_em)
            values (?, ?, ?, ?, ?, ?, ?, ?)
            on conflict (indicador_id, codigo_localidade, periodo) do update set
                valor = excluded.valor,
                denominador_populacional = excluded.denominador_populacional,
                situacao = case
                    when ? and valores_indicador.situacao <> 'PRELIMINAR' then 'REVISADO'
                    else excluded.situacao
                end,
                sincronizacao_id = excluded.sincronizacao_id,
                atualizado_em = excluded.atualizado_em
            where valores_indicador.valor is distinct from excluded.valor
            """;

    private static final String VALORES_EXISTENTES = """
            select codigo_localidade, periodo, valor
              from valores_indicador
             where indicador_id = ?
            """;

    private static final String CONSOLIDAR_ANTERIORES = """
            update valores_indicador
               set situacao = 'CONSOLIDADO', atualizado_em = ?
             where indicador_id = ?
               and periodo < ?
               and situacao = 'PRELIMINAR'
            """;

    private final JdbcTemplate jdbc;

    /**
     * @param jdbc acesso JDBC, participando da transação corrente
     */
    public GravadorValores(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Valor a gravar.
     *
     * @param codigoLocalidade código IBGE de 7 dígitos
     * @param periodo          período normalizado ({@code 2023} ou {@code 2026-11})
     * @param valor            valor bruto
     * @param denominador      população de referência, ou {@code null}
     * @param situacao         maturidade do dado na fonte
     */
    public record Linha(int codigoLocalidade, String periodo, BigDecimal valor,
                        Long denominador, SituacaoValor situacao) {
    }

    /**
     * Totais da gravação.
     *
     * @param gravados  linhas inseridas ou com valor alterado
     * @param ignorados linhas que voltaram idênticas às já gravadas
     */
    public record Totais(long gravados, long ignorados) {
    }

    /**
     * Grava as linhas de um indicador.
     *
     * @param indicador       indicador dono dos valores
     * @param linhas          valores a gravar
     * @param sincronizacaoId execução que os trouxe, para a rastreabilidade
     * @param marcarRevisao   {@code true} quando valor fechado que muda é correção da fonte
     * @return quantas linhas mudaram e quantas voltaram iguais
     */
    public Totais gravar(Indicador indicador, List<Linha> linhas,
                         Long sincronizacaoId, boolean marcarRevisao) {
        Timestamp agora = Timestamp.from(Instant.now());

        Map<String, BigDecimal> existentes = new HashMap<>();
        jdbc.query(VALORES_EXISTENTES, rs -> {
            existentes.put(chave(rs.getInt(1), rs.getString(2)), rs.getBigDecimal(3));
        }, indicador.getId());

        // compareTo, e não equals: 1.0 e 1.00 são o mesmo valor para quem lê,
        // mas o BigDecimal os considera diferentes pela escala.
        List<Linha> mudaram = linhas.stream()
                .filter(l -> {
                    BigDecimal atual = existentes.get(chave(l.codigoLocalidade(), l.periodo()));
                    return atual == null || atual.compareTo(l.valor()) != 0;
                })
                .toList();

        if (mudaram.isEmpty()) return new Totais(0, linhas.size());

        int[][] resultados = jdbc.batchUpdate(UPSERT, mudaram, TAMANHO_LOTE, (ps, linha) -> {
            ps.setLong(1, indicador.getId());
            ps.setInt(2, linha.codigoLocalidade());
            ps.setString(3, linha.periodo());
            ps.setBigDecimal(4, linha.valor());
            if (linha.denominador() != null) ps.setLong(5, linha.denominador());
            else ps.setNull(5, Types.BIGINT);
            ps.setString(6, linha.situacao().name());
            if (sincronizacaoId != null) ps.setLong(7, sincronizacaoId);
            else ps.setNull(7, Types.BIGINT);
            ps.setTimestamp(8, agora);
            ps.setBoolean(9, marcarRevisao);
        });

        long gravados = 0;
        for (int[] lote : resultados) {
            for (int afetadas : lote) {
                if (afetadas > 0) gravados += afetadas;
            }
        }
        return new Totais(gravados, linhas.size() - gravados);
    }

    private static String chave(int codigoLocalidade, String periodo) {
        return codigoLocalidade + "|" + periodo;
    }

    /**
     * Fecha os períodos anteriores ao corrente que ainda estavam preliminares.
     *
     * <p>Serve às fontes que só publicam o retrato atual, como o CNES: depois
     * que a competência vira, o mês passado não será mais atualizado por esta
     * fonte, e continuar marcando-o como preliminar seria afirmar uma revisão
     * que nunca virá.</p>
     *
     * @param indicador      indicador alvo
     * @param periodoCorrente período em aberto, que permanece preliminar
     * @return quantos valores foram consolidados
     */
    public int consolidarAnteriores(Indicador indicador, String periodoCorrente) {
        return jdbc.update(CONSOLIDAR_ANTERIORES,
                Timestamp.from(Instant.now()), indicador.getId(), periodoCorrente);
    }
}
