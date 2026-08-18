package com.saude.vigisus.api.controller;

import com.saude.vigisus.repository.AlertaRepository;
import com.saude.vigisus.repository.EstabelecimentoRepository;
import org.springframework.web.bind.annotation.*;

/**
 * Endpoint de resumo estatístico para o painel principal do VigiaSUS.
 *
 * <p>Expõe contagens agregadas de estabelecimentos e alertas usadas
 * pelos cards de visão geral no frontend.</p>
 */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final EstabelecimentoRepository estRepository;
    private final AlertaRepository alertaRepository;

    /**
     * @param estRepository  repositório JPA de estabelecimentos
     * @param alertaRepository repositório JPA de alertas
     */
    public DashboardController(EstabelecimentoRepository estRepository, AlertaRepository alertaRepository)
    {
        this.estRepository = estRepository;
        this.alertaRepository = alertaRepository;
    }

    /**
     * Retorna contagens consolidadas para o painel.
     *
     * @return {@link Stats} com totais de estabelecimentos e alertas por severidade
     */
    @GetMapping("/stats")
    public Stats stats() {
        return new Stats(
                estRepository.count(),
                alertaRepository.count(),
                alertaRepository.countBySeveridade("alto"),
                alertaRepository.countBySeveridade("medio"),
                alertaRepository.countBySeveridade("baixo"),
                alertaRepository.countEstabelecimentosComAlerta()
        );
    }

    /**
     * Projeção de contagens agregadas retornada pelo endpoint {@code /api/dashboard/stats}.
     *
     * @param totalEstabelecimentos   total de estabelecimentos na base local
     * @param totalAlertas            total de alertas gerados
     * @param alertasAlto             alertas de severidade "alto"
     * @param alertasMedio            alertas de severidade "medio"
     * @param alertasBaixo            alertas de severidade "baixo"
     * @param estabelecimentosComAlerta quantidade de estabelecimentos com ao menos um alerta
     */
    public record Stats(
        long totalEstabelecimentos,
        long totalAlertas,
        long alertasAlto,
        long alertasMedio,
        long alertasBaixo,
        long estabelecimentosComAlerta
    ) {

    }
}
