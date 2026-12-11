package com.saude.vigisus.repository.fonte;

import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import com.saude.vigisus.domain.fonte.StatusSincronizacao;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SincronizacaoFonteRepository
extends JpaRepository<SincronizacaoFonte, Long> {
    @EntityGraph(attributePaths={"fonte"})
    public List<SincronizacaoFonte> findByFonteOrderByIniciadoEmDesc(FonteDados var1, Pageable var2);

    @EntityGraph(attributePaths={"fonte"})
    public List<SincronizacaoFonte> findAllByOrderByIniciadoEmDesc(Pageable var1);

    public boolean existsByFonteAndStatus(FonteDados var1, StatusSincronizacao var2);

    @EntityGraph(attributePaths={"fonte"})
    public List<SincronizacaoFonte> findByStatusIn(Collection<StatusSincronizacao> var1);
}

