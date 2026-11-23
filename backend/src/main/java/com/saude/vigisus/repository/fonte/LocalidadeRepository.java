package com.saude.vigisus.repository.fonte;

import com.saude.vigisus.domain.fonte.Localidade;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LocalidadeRepository
extends JpaRepository<Localidade, Integer> {
    public List<Localidade> findByTipoOrderByNomeAsc(String var1);

    public List<Localidade> findByTipoAndSiglaUfOrderByNomeAsc(String var1, String var2);

    public long countByTipo(String var1);

    @Query(value="select * from localidades l\n where l.tipo = 'MUNICIPIO'\n   and (cast(:siglaUf as varchar) is null or l.sigla_uf = :siglaUf)\n   and (translate(lower(l.nome), '\u00e1\u00e0\u00e2\u00e3\u00e4\u00e9\u00e8\u00ea\u00eb\u00ed\u00ec\u00ee\u00ef\u00f3\u00f2\u00f4\u00f5\u00f6\u00fa\u00f9\u00fb\u00fc\u00e7', 'aaaaaeeeeiiiiooooouuuuc') like :termo\n        or l.codigo_ibge = cast(:codigo as integer))\n order by case when translate(lower(l.nome), '\u00e1\u00e0\u00e2\u00e3\u00e4\u00e9\u00e8\u00ea\u00eb\u00ed\u00ec\u00ee\u00ef\u00f3\u00f2\u00f4\u00f5\u00f6\u00fa\u00f9\u00fb\u00fc\u00e7', 'aaaaaeeeeiiiiooooouuuuc')\n                   like substring(:termo from 2) then 0 else 1 end,\n          l.populacao desc nulls last, l.nome\n limit :limite\n", nativeQuery=true)
    public List<Localidade> buscarMunicipios(@Param(value="termo") String var1, @Param(value="codigo") Integer var2, @Param(value="siglaUf") String var3, @Param(value="limite") int var4);
}

