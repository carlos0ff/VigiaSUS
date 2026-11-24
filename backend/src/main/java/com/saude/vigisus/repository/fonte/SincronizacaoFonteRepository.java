package com.saude.vigisus.repository.fonte;

import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.SincronizacaoFonte;
import com.saude.vigisus.domain.fonte.StatusSincronizacao;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

/**
 * Repositório JPA do histórico de sincronizações.
 *
 * <p>A contagem por status em execução é consultada antes de cada disparo
 * manual, para não enfileirar duas ingestões simultâneas da mesma fonte.</p>
 *
 * <p>As consultas de histórico trazem a fonte no mesmo {@code select}: com
 * {@code open-in-view} desligado, a sessão já está fechada quando o DTO lê o
 * código da fonte, e um proxy preguiçoso falharia na serialização.</p>
 */
public interface SincronizacaoFonteRepository extends JpaRepository<SincronizacaoFonte, Long> {

    /**
     * Histórico de uma fonte, da execução mais recente para a mais antiga.
     *
     * @param fonte    fonte alvo
     * @param pageable limite de registros retornados
     * @return execuções registradas
     */
    @EntityGraph(attributePaths = "fonte")
    List<SincronizacaoFonte> findByFonteOrderByIniciadoEmDesc(FonteDados fonte, Pageable pageable);

    /**
     * @return execuções mais recentes de todas as fontes, para a tela de histórico
     */
    @EntityGraph(attributePaths = "fonte")
    List<SincronizacaoFonte> findAllByOrderByIniciadoEmDesc(Pageable pageable);

    /**
     * Verifica se a fonte já possui uma execução pendente ou em andamento.
     *
     * @param fonte  fonte alvo
     * @param status status procurado
     * @return {@code true} se houver execução nesse status
     */
    boolean existsByFonteAndStatus(FonteDados fonte, StatusSincronizacao status);

    /**
     * Execuções em algum dos status informados, com a fonte carregada.
     *
     * @param status status procurados
     * @return execuções encontradas
     */
    @EntityGraph(attributePaths = "fonte")
    List<SincronizacaoFonte> findByStatusIn(java.util.Collection<StatusSincronizacao> status);
}
