package com.saude.vigisus.repository.orcamento;

import com.saude.vigisus.domain.orcamento.DemonstrativoFiscal;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Repositório dos anexos do RREO guardados como original.
 */
public interface DemonstrativoFiscalRepository extends JpaRepository<DemonstrativoFiscal, Long> {

    /** @return a versão confirmada mais recentemente de um anexo, se já foi coletado */
    Optional<DemonstrativoFiscal> findFirstByCodigoIbgeAndExercicioAndPeriodoAndAnexoOrderByVerificadoEmDesc(
            Integer codigoIbge, Integer exercicio, Integer periodo, String anexo);

    /** @return o registro com este conteúdo exato, para só renovar a data de confirmação */
    Optional<DemonstrativoFiscal> findByCodigoIbgeAndExercicioAndPeriodoAndAnexoAndSha256(
            Integer codigoIbge, Integer exercicio, Integer periodo, String anexo, String sha256);

    /** @return todas as versões de um anexo, da mais recente para a mais antiga */
    List<DemonstrativoFiscal> findByCodigoIbgeAndExercicioAndPeriodoAndAnexoOrderByVerificadoEmDesc(
            Integer codigoIbge, Integer exercicio, Integer periodo, String anexo);
}
