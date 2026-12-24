package com.saude.vigisus.repository.relatorio;

import com.saude.vigisus.domain.relatorio.Relatorio;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Repositório JPA das definições de relatório.
 *
 * <p>As consultas carregam o indicador no mesmo {@code select}: com
 * {@code open-in-view} desligado, a sessão já está fechada quando o montador
 * lê a fonte e a metodologia a partir dele.</p>
 */
public interface RelatorioRepository extends JpaRepository<Relatorio, Long> {

    /**
     * @param codigo código estável do relatório
     * @return o relatório, ou vazio se o código não existir
     */
    @EntityGraph(attributePaths = {"indicador", "indicador.fonte"})
    Optional<Relatorio> findByCodigo(String codigo);

    /**
     * @return relatórios do mais recente para o mais antigo
     */
    @EntityGraph(attributePaths = {"indicador", "indicador.fonte"})
    List<Relatorio> findAllByOrderByAtualizadoEmDesc();

    /**
     * @param codigo código procurado
     * @return {@code true} se já existe relatório com esse código
     */
    boolean existsByCodigo(String codigo);
}
