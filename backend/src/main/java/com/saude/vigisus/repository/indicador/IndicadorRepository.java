package com.saude.vigisus.repository.indicador;

import com.saude.vigisus.domain.indicador.Indicador;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IndicadorRepository
extends JpaRepository<Indicador, Long> {
    @EntityGraph(attributePaths={"fonte"})
    public Optional<Indicador> findByCodigo(String var1);

    @EntityGraph(attributePaths={"fonte"})
    public List<Indicador> findAllByOrderByNomeAsc();
}

