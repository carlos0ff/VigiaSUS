package com.saude.vigisus.repository.alerta;

import com.saude.vigisus.domain.alerta.AlertaMonitoramento;
import com.saude.vigisus.domain.alerta.SeveridadeAlerta;
import com.saude.vigisus.domain.alerta.SituacaoAlerta;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AlertaMonitoramentoRepository
extends JpaRepository<AlertaMonitoramento, Long> {
    public static final String FILTRO = " where (:situacao is null or a.situacao = :situacao)\n   and (:severidade is null or a.severidade = :severidade)\n   and (:siglaUf is null or a.siglaUf = :siglaUf)\n   and (:codigoLocalidade is null or a.codigoLocalidade = :codigoLocalidade)\n   and (:codigoRegra is null or a.regra.codigo = :codigoRegra)\n   and (:periodo is null or a.periodo = :periodo)\n";

    @Query(value="select a from AlertaMonitoramento a where (:situacao is null or a.situacao = :situacao)\n   and (:severidade is null or a.severidade = :severidade)\n   and (:siglaUf is null or a.siglaUf = :siglaUf)\n   and (:codigoLocalidade is null or a.codigoLocalidade = :codigoLocalidade)\n   and (:codigoRegra is null or a.regra.codigo = :codigoRegra)\n   and (:periodo is null or a.periodo = :periodo)\n")
    @EntityGraph(attributePaths={"regra", "regra.indicadorComparacao"})
    public Page<AlertaMonitoramento> buscar(@Param(value="situacao") SituacaoAlerta var1, @Param(value="severidade") SeveridadeAlerta var2, @Param(value="siglaUf") String var3, @Param(value="codigoLocalidade") Integer var4, @Param(value="codigoRegra") String var5, @Param(value="periodo") String var6, Pageable var7);

    @Query(value="select a.situacao, count(a) from AlertaMonitoramento a where (:situacao is null or a.situacao = :situacao)\n   and (:severidade is null or a.severidade = :severidade)\n   and (:siglaUf is null or a.siglaUf = :siglaUf)\n   and (:codigoLocalidade is null or a.codigoLocalidade = :codigoLocalidade)\n   and (:codigoRegra is null or a.regra.codigo = :codigoRegra)\n   and (:periodo is null or a.periodo = :periodo)\n group by a.situacao")
    public List<Object[]> contarPorSituacao(@Param(value="situacao") SituacaoAlerta var1, @Param(value="severidade") SeveridadeAlerta var2, @Param(value="siglaUf") String var3, @Param(value="codigoLocalidade") Integer var4, @Param(value="codigoRegra") String var5, @Param(value="periodo") String var6);

    @Query(value="select a.severidade, count(a) from AlertaMonitoramento a where (:situacao is null or a.situacao = :situacao)\n   and (:severidade is null or a.severidade = :severidade)\n   and (:siglaUf is null or a.siglaUf = :siglaUf)\n   and (:codigoLocalidade is null or a.codigoLocalidade = :codigoLocalidade)\n   and (:codigoRegra is null or a.regra.codigo = :codigoRegra)\n   and (:periodo is null or a.periodo = :periodo)\n group by a.severidade")
    public List<Object[]> contarPorSeveridade(@Param(value="situacao") SituacaoAlerta var1, @Param(value="severidade") SeveridadeAlerta var2, @Param(value="siglaUf") String var3, @Param(value="codigoLocalidade") Integer var4, @Param(value="codigoRegra") String var5, @Param(value="periodo") String var6);

    @Query(value="select a.siglaUf, count(a) from AlertaMonitoramento a where (:situacao is null or a.situacao = :situacao)\n   and (:severidade is null or a.severidade = :severidade)\n   and (:siglaUf is null or a.siglaUf = :siglaUf)\n   and (:codigoLocalidade is null or a.codigoLocalidade = :codigoLocalidade)\n   and (:codigoRegra is null or a.regra.codigo = :codigoRegra)\n   and (:periodo is null or a.periodo = :periodo)\n and a.siglaUf is not null group by a.siglaUf order by count(a) desc")
    public List<Object[]> contarPorUf(@Param(value="situacao") SituacaoAlerta var1, @Param(value="severidade") SeveridadeAlerta var2, @Param(value="siglaUf") String var3, @Param(value="codigoLocalidade") Integer var4, @Param(value="codigoRegra") String var5, @Param(value="periodo") String var6);

    @Query(value="select a.codigoLocalidade, a.nomeLocalidade, a.siglaUf, count(a) from AlertaMonitoramento a where (:situacao is null or a.situacao = :situacao)\n   and (:severidade is null or a.severidade = :severidade)\n   and (:siglaUf is null or a.siglaUf = :siglaUf)\n   and (:codigoLocalidade is null or a.codigoLocalidade = :codigoLocalidade)\n   and (:codigoRegra is null or a.regra.codigo = :codigoRegra)\n   and (:periodo is null or a.periodo = :periodo)\n and a.codigoLocalidade is not null group by a.codigoLocalidade, a.nomeLocalidade, a.siglaUf order by count(a) desc, a.nomeLocalidade asc")
    public List<Object[]> contarPorMunicipio(@Param(value="situacao") SituacaoAlerta var1, @Param(value="severidade") SeveridadeAlerta var2, @Param(value="siglaUf") String var3, @Param(value="codigoLocalidade") Integer var4, @Param(value="codigoRegra") String var5, @Param(value="periodo") String var6, Pageable var7);

    @Query(value="select a.regra.codigo, a.regra.nome, a.regra.tipo, count(a) from AlertaMonitoramento a where (:situacao is null or a.situacao = :situacao)\n   and (:severidade is null or a.severidade = :severidade)\n   and (:siglaUf is null or a.siglaUf = :siglaUf)\n   and (:codigoLocalidade is null or a.codigoLocalidade = :codigoLocalidade)\n   and (:codigoRegra is null or a.regra.codigo = :codigoRegra)\n   and (:periodo is null or a.periodo = :periodo)\n group by a.regra.codigo, a.regra.nome, a.regra.tipo order by count(a) desc")
    public List<Object[]> contarPorRegra(@Param(value="situacao") SituacaoAlerta var1, @Param(value="severidade") SeveridadeAlerta var2, @Param(value="siglaUf") String var3, @Param(value="codigoLocalidade") Integer var4, @Param(value="codigoRegra") String var5, @Param(value="periodo") String var6);

    @Query(value="select a.periodo, count(a) from AlertaMonitoramento a where (:situacao is null or a.situacao = :situacao)\n   and (:severidade is null or a.severidade = :severidade)\n   and (:siglaUf is null or a.siglaUf = :siglaUf)\n   and (:codigoLocalidade is null or a.codigoLocalidade = :codigoLocalidade)\n   and (:codigoRegra is null or a.regra.codigo = :codigoRegra)\n   and (:periodo is null or a.periodo = :periodo)\n and a.periodo is not null group by a.periodo order by a.periodo desc")
    public List<Object[]> contarPorPeriodo(@Param(value="situacao") SituacaoAlerta var1, @Param(value="severidade") SeveridadeAlerta var2, @Param(value="siglaUf") String var3, @Param(value="codigoLocalidade") Integer var4, @Param(value="codigoRegra") String var5, @Param(value="periodo") String var6);

    @Query(value="select a.codigoFonte, count(a) from AlertaMonitoramento a where (:situacao is null or a.situacao = :situacao)\n   and (:severidade is null or a.severidade = :severidade)\n   and (:siglaUf is null or a.siglaUf = :siglaUf)\n   and (:codigoLocalidade is null or a.codigoLocalidade = :codigoLocalidade)\n   and (:codigoRegra is null or a.regra.codigo = :codigoRegra)\n   and (:periodo is null or a.periodo = :periodo)\n and a.codigoFonte is not null group by a.codigoFonte order by count(a) desc")
    public List<Object[]> contarPorFonte(@Param(value="situacao") SituacaoAlerta var1, @Param(value="severidade") SeveridadeAlerta var2, @Param(value="siglaUf") String var3, @Param(value="codigoLocalidade") Integer var4, @Param(value="codigoRegra") String var5, @Param(value="periodo") String var6);

    @Query(value="select count(a) from AlertaMonitoramento a where (:situacao is null or a.situacao = :situacao)\n   and (:severidade is null or a.severidade = :severidade)\n   and (:siglaUf is null or a.siglaUf = :siglaUf)\n   and (:codigoLocalidade is null or a.codigoLocalidade = :codigoLocalidade)\n   and (:codigoRegra is null or a.regra.codigo = :codigoRegra)\n   and (:periodo is null or a.periodo = :periodo)\n and a.baseadoEmPreliminar = true")
    public long contarPreliminares(@Param(value="situacao") SituacaoAlerta var1, @Param(value="severidade") SeveridadeAlerta var2, @Param(value="siglaUf") String var3, @Param(value="codigoLocalidade") Integer var4, @Param(value="codigoRegra") String var5, @Param(value="periodo") String var6);

    @Query(value="select a.chaveDeduplicacao from AlertaMonitoramento a")
    public Set<String> chavesExistentes();

    @EntityGraph(attributePaths={"regra"})
    public List<AlertaMonitoramento> findByCodigoLocalidadeOrderByCriadoEmDesc(Integer var1);

    public long countBySituacao(SituacaoAlerta var1);

    public long countBySeveridadeAndSituacao(SeveridadeAlerta var1, SituacaoAlerta var2);

    @EntityGraph(attributePaths={"regra", "regra.indicadorComparacao"})
    public List<AlertaMonitoramento> findTop20ByIdGreaterThanOrderByIdAsc(Long var1);

    public Optional<AlertaMonitoramento> findTopByOrderByIdDesc();
}

