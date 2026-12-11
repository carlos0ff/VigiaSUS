package com.saude.vigisus.repository.indicador;

import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.SituacaoValor;
import com.saude.vigisus.domain.indicador.ValorIndicador;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ValorIndicadorRepository
extends JpaRepository<ValorIndicador, Long> {
    @Query(value="select v from ValorIndicador v\nwhere v.indicador = :indicador\n  and (:codigoMunicipio is null or v.codigoLocalidade = :codigoMunicipio)\n  and (:periodoInicio is null or v.periodo >= :periodoInicio)\n  and (:periodoFim is null or v.periodo <= :periodoFim)\n  and (:siglaUf is null or v.codigoLocalidade in\n       (select l.codigoIbge from Localidade l where l.siglaUf = :siglaUf))\n")
    public Page<ValorIndicador> buscar(@Param(value="indicador") Indicador var1, @Param(value="siglaUf") String var2, @Param(value="codigoMunicipio") Integer var3, @Param(value="periodoInicio") String var4, @Param(value="periodoFim") String var5, Pageable var6);

    public List<ValorIndicador> findByIndicadorAndCodigoLocalidadeOrderByPeriodoAsc(Indicador var1, Integer var2);

    public List<ValorIndicador> findByIndicadorAndPeriodo(Indicador var1, String var2);

    public List<ValorIndicador> findByIndicador(Indicador var1);

    public long countByIndicador(Indicador var1);

    @Query(value="select distinct v.periodo from ValorIndicador v where v.indicador = :indicador order by v.periodo")
    public List<String> periodosDisponiveis(@Param(value="indicador") Indicador var1);

    @Query(value="select sum(v.valor) from ValorIndicador v where v.indicador = :indicador and v.periodo = :periodo")
    public BigDecimal somaNoPeriodo(@Param(value="indicador") Indicador var1, @Param(value="periodo") String var2);

    public boolean existsByIndicadorAndPeriodoAndSituacao(Indicador var1, String var2, SituacaoValor var3);

    @Query(value="select count(distinct v.codigoLocalidade) from ValorIndicador v where v.indicador = :indicador")
    public long contarLocalidades(@Param(value="indicador") Indicador var1);

    @Query(value="select v from ValorIndicador v join fetch v.indicador\nwhere v.indicador in :indicadores and v.codigoLocalidade in :codigos\n")
    public List<ValorIndicador> deIndicadoresELocalidades(@Param(value="indicadores") Collection<Indicador> var1, @Param(value="codigos") Collection<Integer> var2);
}

