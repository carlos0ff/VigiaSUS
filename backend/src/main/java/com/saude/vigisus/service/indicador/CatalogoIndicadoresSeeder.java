package com.saude.vigisus.service.indicador;

import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.NivelTerritorial;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(value=20)
public class CatalogoIndicadoresSeeder
implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(CatalogoIndicadoresSeeder.class);
    private static final String ARQUIVO_CATALOGO = "catalogo/indicadores.csv";
    private static final int COLUNAS = 11;
    private final IndicadorRepository indicadorRepository;
    private final FonteDadosRepository fonteRepository;

    public CatalogoIndicadoresSeeder(IndicadorRepository indicadorRepository, FonteDadosRepository fonteRepository) {
        this.indicadorRepository = indicadorRepository;
        this.fonteRepository = fonteRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws Exception {
        int inseridos = 0;
        int atualizados = 0;
        int recusados = 0;
        for (String linha : this.lerLinhas()) {
            boolean novo;
            String[] c = linha.split(";", -1);
            if (c.length < 11) {
                log.warn("Linha ignorada no cat\u00e1logo de indicadores (esperadas {} colunas, vieram {}): {}", 11, c.length, linha);
                ++recusados;
                continue;
            }
            String codigo = c[0].trim();
            String codigoFonte = c[2].trim();
            FonteDados fonte = this.fonteRepository.findByCodigo(codigoFonte).orElse(null);
            if (fonte == null) {
                log.warn("Indicador {} recusado: fonte '{}' n\u00e3o existe no cat\u00e1logo de fontes.", (Object)codigo, (Object)codigoFonte);
                ++recusados;
                continue;
            }
            Indicador indicador = this.indicadorRepository.findByCodigo(codigo).orElse(null);
            boolean bl = novo = indicador == null;
            if (novo) {
                indicador = Indicador.builder().codigo(codigo).criadoEm(Instant.now()).build();
            }
            indicador.setNome(c[1].trim());
            indicador.setFonte(fonte);
            indicador.setUnidade(c[3].trim());
            indicador.setNivelTerritorial(this.nivel(c[4].trim(), codigo));
            indicador.setPeriodicidade(c[5].trim());
            indicador.setAdmitePerCapita(Boolean.parseBoolean(c[6].trim()));
            indicador.setDescricao(this.vazioParaNulo(c[8]));
            indicador.setMetodologia(this.vazioParaNulo(c[9]));
            indicador.setFatorPerCapita(this.fator(c[10].trim(), codigo));
            indicador.setAtualizadoEm(Instant.now());
            this.indicadorRepository.save(indicador);
            if (novo) {
                ++inseridos;
                continue;
            }
            ++atualizados;
        }
        log.info("Cat\u00e1logo de indicadores carregado: {} novos, {} atualizados, {} recusados", inseridos, atualizados, recusados);
    }

    public String parametroOrigem(String codigoIndicador) {
        try {
            return this.lerLinhas().stream().map(l -> l.split(";", -1)).filter(c -> ((String[])c).length >= 11 && c[0].trim().equals(codigoIndicador)).map(c -> c[7].trim()).findFirst().orElse(null);
        }
        catch (Exception e) {
            log.warn("N\u00e3o foi poss\u00edvel ler o par\u00e2metro de origem de {}: {}", (Object)codigoIndicador, (Object)e.getMessage());
            return null;
        }
    }

    private List<String> lerLinhas() throws Exception {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new ClassPathResource(ARQUIVO_CATALOGO).getInputStream(), StandardCharsets.UTF_8));){
            List<String> list = reader.lines().map(String::trim).filter(l -> !l.isEmpty() && !l.startsWith("#") && !l.startsWith("codigo;")).toList();
            return list;
        }
    }

    private Integer fator(String valor, String codigo) {
        if (valor.isEmpty()) {
            return 1;
        }
        try {
            int fator = Integer.parseInt(valor);
            if (fator >= 1) {
                return fator;
            }
        }
        catch (NumberFormatException numberFormatException) {
            // empty catch block
        }
        log.warn("Fator per capita inv\u00e1lido '{}' no indicador {}; usando 1", (Object)valor, (Object)codigo);
        return 1;
    }

    private NivelTerritorial nivel(String valor, String codigo) {
        try {
            return NivelTerritorial.valueOf(valor);
        }
        catch (IllegalArgumentException e) {
            log.warn("N\u00edvel territorial desconhecido '{}' no indicador {}; usando MUNICIPIO", (Object)valor, (Object)codigo);
            return NivelTerritorial.MUNICIPIO;
        }
    }

    private String vazioParaNulo(String valor) {
        String limpo = valor.trim();
        return limpo.isEmpty() ? null : limpo;
    }
}

