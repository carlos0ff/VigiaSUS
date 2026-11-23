package com.saude.vigisus.repository.agente;

import com.saude.vigisus.domain.agente.EstadoAgente;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EstadoAgenteRepository
extends JpaRepository<EstadoAgente, Long> {
}

