package com.saude.vigisus.repository.alerta;

import com.saude.vigisus.domain.alerta.RegraAlerta;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RegraAlertaRepository
extends JpaRepository<RegraAlerta, Long> {
    @EntityGraph(attributePaths={"indicador", "fonte"})
    public Optional<RegraAlerta> findByCodigo(String var1);

    @EntityGraph(attributePaths={"indicador", "fonte"})
    public List<RegraAlerta> findAllByOrderByNomeAsc();

    @EntityGraph(attributePaths={"indicador", "fonte"})
    public List<RegraAlerta> findByAtivaTrueOrderByNomeAsc();

    public long countByAtivaTrue();
}

