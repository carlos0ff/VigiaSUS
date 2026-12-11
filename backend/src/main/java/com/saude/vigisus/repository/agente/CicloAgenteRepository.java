package com.saude.vigisus.repository.agente;

import com.saude.vigisus.domain.agente.CicloAgente;
import com.saude.vigisus.domain.agente.StatusCiclo;
import com.saude.vigisus.domain.agente.TipoCiclo;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CicloAgenteRepository
extends JpaRepository<CicloAgente, Long> {
    public List<CicloAgente> findByStatusIn(Collection<StatusCiclo> var1);

    public List<CicloAgente> findAllByOrderByIniciadoEmDesc(Pageable var1);

    public Optional<CicloAgente> findFirstByTipoAndStatusInAndIdNotOrderByIniciadoEmDesc(TipoCiclo var1, Collection<StatusCiclo> var2, Long var3);

    public boolean existsByTipoAndStatusIn(TipoCiclo var1, Collection<StatusCiclo> var2);
}

