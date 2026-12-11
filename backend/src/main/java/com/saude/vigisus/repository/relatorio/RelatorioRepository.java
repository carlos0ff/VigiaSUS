package com.saude.vigisus.repository.relatorio;

import com.saude.vigisus.domain.relatorio.Relatorio;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RelatorioRepository
extends JpaRepository<Relatorio, Long> {
    @EntityGraph(attributePaths={"indicador", "indicador.fonte"})
    public Optional<Relatorio> findByCodigo(String var1);

    @EntityGraph(attributePaths={"indicador", "indicador.fonte"})
    public List<Relatorio> findAllByOrderByAtualizadoEmDesc();

    public boolean existsByCodigo(String var1);
}

