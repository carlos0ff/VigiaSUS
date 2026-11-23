package com.saude.vigisus.repository.orcamento;

import com.saude.vigisus.domain.orcamento.DemonstrativoFiscal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DemonstrativoFiscalRepository
extends JpaRepository<DemonstrativoFiscal, Long> {
    public Optional<DemonstrativoFiscal> findFirstByCodigoIbgeAndExercicioAndPeriodoAndAnexoOrderByVerificadoEmDesc(Integer var1, Integer var2, Integer var3, String var4);

    public Optional<DemonstrativoFiscal> findByCodigoIbgeAndExercicioAndPeriodoAndAnexoAndSha256(Integer var1, Integer var2, Integer var3, String var4, String var5);

    public List<DemonstrativoFiscal> findByCodigoIbgeAndExercicioAndPeriodoAndAnexoOrderByVerificadoEmDesc(Integer var1, Integer var2, Integer var3, String var4);
}

