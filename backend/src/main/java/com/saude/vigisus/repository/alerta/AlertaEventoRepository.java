package com.saude.vigisus.repository.alerta;

import com.saude.vigisus.domain.alerta.AlertaEvento;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlertaEventoRepository
extends JpaRepository<AlertaEvento, Long> {
    public List<AlertaEvento> findByAlertaIdOrderByRegistradoEmAsc(Long var1);
}

