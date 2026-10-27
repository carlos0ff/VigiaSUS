package com.saude.vigisus.repository.fonte;

import com.saude.vigisus.domain.fonte.Localidade;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

/**
 * Repositório JPA das localidades territoriais (UFs e municípios do IBGE).
 */
public interface LocalidadeRepository extends JpaRepository<Localidade, Integer> {

    /**
     * @param tipo {@code UF} ou {@code MUNICIPIO}
     * @return localidades do tipo informado, em ordem alfabética
     */
    List<Localidade> findByTipoOrderByNomeAsc(String tipo);

    /**
     * @param siglaUf sigla da unidade federativa (ex.: {@code SP})
     * @return municípios da UF, em ordem alfabética
     */
    List<Localidade> findByTipoAndSiglaUfOrderByNomeAsc(String tipo, String siglaUf);

    /**
     * @param tipo tipo de localidade
     * @return quantidade cadastrada do tipo informado
     */
    long countByTipo(String tipo);
}
