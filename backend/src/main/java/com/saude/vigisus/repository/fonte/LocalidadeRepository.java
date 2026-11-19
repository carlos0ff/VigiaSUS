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

    /**
     * Busca municípios pelo nome, sem diferenciar acentos nem maiúsculas, ou pelo código IBGE.
     *
     * <p>A busca roda no banco, com parâmetros, e devolve poucos resultados:
     * a tela não precisa carregar os 5.571 municípios para filtrar.</p>
     *
     * @param termo   trecho do nome já sem acentos e em minúsculas, entre {@code %}
     * @param codigo  código IBGE exato, ou nulo
     * @param siglaUf restringe a uma UF, ou nulo
     * @param limite  máximo de resultados
     */
    @org.springframework.data.jpa.repository.Query(value = """
            select * from localidades l
             where l.tipo = 'MUNICIPIO'
               and (cast(:siglaUf as varchar) is null or l.sigla_uf = :siglaUf)
               and (translate(lower(l.nome), 'áàâãäéèêëíìîïóòôõöúùûüç', 'aaaaaeeeeiiiiooooouuuuc') like :termo
                    or l.codigo_ibge = cast(:codigo as integer))
             order by case when translate(lower(l.nome), 'áàâãäéèêëíìîïóòôõöúùûüç', 'aaaaaeeeeiiiiooooouuuuc')
                               like substring(:termo from 2) then 0 else 1 end,
                      l.populacao desc nulls last, l.nome
             limit :limite
            """, nativeQuery = true)
    List<Localidade> buscarMunicipios(@org.springframework.data.repository.query.Param("termo") String termo,
                                      @org.springframework.data.repository.query.Param("codigo") Integer codigo,
                                      @org.springframework.data.repository.query.Param("siglaUf") String siglaUf,
                                      @org.springframework.data.repository.query.Param("limite") int limite);
}
