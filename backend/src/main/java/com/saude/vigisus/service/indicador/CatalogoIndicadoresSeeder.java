package com.saude.vigisus.service.indicador;

import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.NivelTerritorial;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

/**
 * Carrega as definições de indicadores a partir de {@code catalogo/indicadores.csv}.
 *
 * <p>Roda depois do catálogo de fontes — toda definição aponta para uma base de
 * origem, e uma linha cuja fonte não exista é recusada com aviso em vez de criar
 * um indicador órfão, sem procedência declarada.</p>
 *
 * <p>Como o seeder de fontes, é idempotente e atualiza apenas os campos
 * descritivos: os valores já importados nunca são tocados aqui.</p>
 */
@Component
@Order(20)
public class CatalogoIndicadoresSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CatalogoIndicadoresSeeder.class);
    private static final String ARQUIVO_CATALOGO = "catalogo/indicadores.csv";
    private static final int COLUNAS = 11;

    private final IndicadorRepository indicadorRepository;
    private final FonteDadosRepository fonteRepository;

    /**
     * @param indicadorRepository catálogo de indicadores
     * @param fonteRepository     catálogo de fontes, para resolver a procedência
     */
    public CatalogoIndicadoresSeeder(IndicadorRepository indicadorRepository,
                                     FonteDadosRepository fonteRepository) {
        this.indicadorRepository = indicadorRepository;
        this.fonteRepository = fonteRepository;
    }

    /**
     * Sincroniza o catálogo do CSV com a tabela {@code indicadores}.
     *
     * @param args argumentos da aplicação, não utilizados
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) throws Exception {
        int inseridos = 0;
        int atualizados = 0;
        int recusados = 0;

        for (String linha : lerLinhas()) {
            String[] c = linha.split(";", -1);
            if (c.length < COLUNAS) {
                log.warn("Linha ignorada no catálogo de indicadores (esperadas {} colunas, vieram {}): {}",
                        COLUNAS, c.length, linha);
                recusados++;
                continue;
            }

            String codigo = c[0].trim();
            String codigoFonte = c[2].trim();

            FonteDados fonte = fonteRepository.findByCodigo(codigoFonte).orElse(null);
            if (fonte == null) {
                log.warn("Indicador {} recusado: fonte '{}' não existe no catálogo de fontes.",
                        codigo, codigoFonte);
                recusados++;
                continue;
            }

            Indicador indicador = indicadorRepository.findByCodigo(codigo).orElse(null);
            boolean novo = indicador == null;

            if (novo) {
                indicador = Indicador.builder()
                        .codigo(codigo)
                        .criadoEm(Instant.now())
                        .build();
            }

            indicador.setNome(c[1].trim());
            indicador.setFonte(fonte);
            indicador.setUnidade(c[3].trim());
            indicador.setNivelTerritorial(nivel(c[4].trim(), codigo));
            indicador.setPeriodicidade(c[5].trim());
            indicador.setAdmitePerCapita(Boolean.parseBoolean(c[6].trim()));
            indicador.setDescricao(vazioParaNulo(c[8]));
            indicador.setMetodologia(vazioParaNulo(c[9]));
            indicador.setFatorPerCapita(fator(c[10].trim(), codigo));
            indicador.setAtualizadoEm(Instant.now());

            indicadorRepository.save(indicador);
            if (novo) inseridos++; else atualizados++;
        }

        log.info("Catálogo de indicadores carregado: {} novos, {} atualizados, {} recusados",
                inseridos, atualizados, recusados);
    }

    /**
     * Lê o parâmetro de origem de uma linha do catálogo.
     *
     * <p>Exposto para os adaptadores, que interpretam o conteúdo conforme a
     * fonte que atendem.</p>
     *
     * @param codigoIndicador código do indicador procurado
     * @return o parâmetro declarado, ou {@code null} se o indicador não estiver no arquivo
     */
    public String parametroOrigem(String codigoIndicador) {
        try {
            return lerLinhas().stream()
                    .map(l -> l.split(";", -1))
                    .filter(c -> c.length >= COLUNAS && c[0].trim().equals(codigoIndicador))
                    .map(c -> c[7].trim())
                    .findFirst()
                    .orElse(null);
        } catch (Exception e) {
            log.warn("Não foi possível ler o parâmetro de origem de {}: {}", codigoIndicador, e.getMessage());
            return null;
        }
    }

    /** Lê o CSV ignorando comentários, linhas vazias e o cabeçalho. */
    private List<String> lerLinhas() throws Exception {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource(ARQUIVO_CATALOGO).getInputStream(), StandardCharsets.UTF_8))) {
            return reader.lines()
                    .map(String::trim)
                    .filter(l -> !l.isEmpty() && !l.startsWith("#") && !l.startsWith("codigo;"))
                    .toList();
        }
    }

    /** Lê o fator da taxa, caindo em 1 quando ausente ou inválido. */
    private Integer fator(String valor, String codigo) {
        if (valor.isEmpty()) return 1;
        try {
            int fator = Integer.parseInt(valor);
            if (fator >= 1) return fator;
        } catch (NumberFormatException ignorado) {
            // registrado abaixo
        }
        log.warn("Fator per capita inválido '{}' no indicador {}; usando 1", valor, codigo);
        return 1;
    }

    /** Converte o rótulo do CSV em nível territorial, caindo em {@code MUNICIPIO} quando desconhecido. */
    private NivelTerritorial nivel(String valor, String codigo) {
        try {
            return NivelTerritorial.valueOf(valor);
        } catch (IllegalArgumentException e) {
            log.warn("Nível territorial desconhecido '{}' no indicador {}; usando MUNICIPIO", valor, codigo);
            return NivelTerritorial.MUNICIPIO;
        }
    }

    private String vazioParaNulo(String valor) {
        String limpo = valor.trim();
        return limpo.isEmpty() ? null : limpo;
    }
}
