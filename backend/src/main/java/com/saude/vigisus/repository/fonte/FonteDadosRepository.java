package com.saude.vigisus.repository.fonte;

import com.saude.vigisus.domain.fonte.CategoriaFonte;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.StatusFonte;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FonteDadosRepository
extends JpaRepository<FonteDados, Long> {
    public Optional<FonteDados> findByCodigo(String var1);

    public List<FonteDados> findByCategoriaOrderByNomeAsc(CategoriaFonte var1);

    public List<FonteDados> findByStatusOrderByNomeAsc(StatusFonte var1);

    public long countByStatus(StatusFonte var1);

    public List<FonteDados> findAllByOrderByCategoriaAscNomeAsc();
}

