package com.saude.vigisus.service.alerta;

import com.saude.vigisus.domain.alerta.ComparadorRegra;
import com.saude.vigisus.domain.alerta.RegraAlerta;
import com.saude.vigisus.domain.alerta.SeveridadeAlerta;
import com.saude.vigisus.domain.alerta.TipoRegra;
import com.saude.vigisus.repository.alerta.RegraAlertaRepository;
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
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

/**
 * Carrega as regras de monitoramento a partir de {@code catalogo/regras-alerta.csv}.
 *
 * <p>Roda depois dos catálogos de fontes e de indicadores: toda regra aponta
 * para um deles, e uma linha cujo alvo não exista é recusada com aviso em vez de
 * criar uma regra que falharia silenciosamente na avaliação.</p>
 *
 * <p>Como os demais seeders, atualiza apenas os campos de configuração. O
 * estado operacional — os alertas já gerados — nunca é tocado aqui.</p>
 */
@Component
@Order(30)
public class CatalogoRegrasSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CatalogoRegrasSeeder.class);
    private static final String ARQUIVO_CATALOGO = "catalogo/regras-alerta.csv";
    private static final int COLUNAS = 13;

    private final RegraAlertaRepository regraRepository;
    private final IndicadorRepository indicadorRepository;
    private final FonteDadosRepository fonteRepository;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    /**
     * @param regraRepository     regras persistidas
     * @param indicadorRepository catálogo de indicadores, para resolver o alvo
     * @param fonteRepository     catálogo de fontes, para resolver o alvo
     * @param jdbc                para ajustar a restrição de tipos da tabela
     */
    public CatalogoRegrasSeeder(RegraAlertaRepository regraRepository,
                                IndicadorRepository indicadorRepository,
                                FonteDadosRepository fonteRepository,
                                org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.regraRepository = regraRepository;
        this.indicadorRepository = indicadorRepository;
        this.fonteRepository = fonteRepository;
    }

    /**
     * Sincroniza o catálogo do CSV com a tabela {@code regras_alerta}.
     *
     * @param args argumentos da aplicação, não utilizados
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) throws Exception {
        int inseridas = 0;
        int atualizadas = 0;
        int recusadas = 0;

        // O Hibernate cria uma restrição com os valores do enum na primeira vez
        // e não a atualiza depois. Sem removê-la, um tipo de regra novo é
        // recusado pelo banco. A validação continua na aplicação, pelo enum.
        jdbc.execute("alter table regras_alerta drop constraint if exists regras_alerta_tipo_check");

        for (String linha : lerLinhas()) {
            String[] c = linha.split(";", -1);
            if (c.length < COLUNAS) {
                log.warn("Linha ignorada no catálogo de regras (esperadas {} colunas, vieram {}): {}",
                        COLUNAS, c.length, linha);
                recusadas++;
                continue;
            }

            String codigo = c[0].trim();
            TipoRegra tipo = tipo(c[2].trim(), codigo);
            if (tipo == null) {
                recusadas++;
                continue;
            }

            RegraAlerta regra = regraRepository.findByCodigo(codigo).orElse(null);
            boolean nova = regra == null;

            if (nova) {
                regra = RegraAlerta.builder()
                        .codigo(codigo)
                        .criadoEm(Instant.now())
                        .build();
            }

            if (!vincularAlvo(regra, tipo, c[3].trim(), codigo)) {
                recusadas++;
                continue;
            }

            regra.setNome(c[1].trim());
            regra.setTipo(tipo);
            regra.setComparador(comparador(c[4].trim(), codigo));
            regra.setLimiar(new BigDecimal(c[5].trim()));
            regra.setSeveridade(severidade(c[6].trim(), codigo));
            regra.setSiglaUf(vazioParaNulo(c[7]));
            regra.setUsarPerCapita(Boolean.parseBoolean(c[8].trim()));
            regra.setPopulacaoMinima(numeroOuNulo(c[9]));
            regra.setIncluirPreliminares(Boolean.parseBoolean(c[10].trim()));
            regra.setAtiva(Boolean.parseBoolean(c[11].trim()));
            regra.setDescricao(vazioParaNulo(c[12]));
            regra.setAtualizadoEm(Instant.now());

            regraRepository.save(regra);
            if (nova) inseridas++; else atualizadas++;
        }

        log.info("Catálogo de regras carregado: {} novas, {} atualizadas, {} recusadas",
                inseridas, atualizadas, recusadas);
    }

    /**
     * Liga a regra ao indicador ou à fonte, conforme o tipo.
     *
     * @return {@code false} quando o alvo declarado não existe
     */
    private boolean vincularAlvo(RegraAlerta regra, TipoRegra tipo, String alvo, String codigo) {
        regra.setIndicadorComparacao(null);
        if (tipo == TipoRegra.RAZAO_ENTRE_INDICADORES) {
            // Alvo no formato numerador/denominador.
            String[] partes = alvo.split("/", 2);
            var numerador = indicadorRepository.findByCodigo(partes[0].trim()).orElse(null);
            var denominador = partes.length == 2
                    ? indicadorRepository.findByCodigo(partes[1].trim()).orElse(null) : null;
            if (numerador == null || denominador == null) {
                log.warn("Regra {} recusada: a razão '{}' precisa de dois indicadores do catálogo, "
                        + "no formato numerador/denominador.", codigo, alvo);
                return false;
            }
            regra.setIndicador(numerador);
            regra.setIndicadorComparacao(denominador);
            regra.setFonte(null);
            return true;
        }
        if (tipo.avaliaIndicador()) {
            var indicador = indicadorRepository.findByCodigo(alvo).orElse(null);
            if (indicador == null) {
                log.warn("Regra {} recusada: indicador '{}' não existe no catálogo.", codigo, alvo);
                return false;
            }
            regra.setIndicador(indicador);
            regra.setFonte(null);
            return true;
        }

        var fonte = fonteRepository.findByCodigo(alvo).orElse(null);
        if (fonte == null) {
            log.warn("Regra {} recusada: fonte '{}' não existe no catálogo.", codigo, alvo);
            return false;
        }
        regra.setFonte(fonte);
        regra.setIndicador(null);
        return true;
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

    /** @return o tipo declarado, ou {@code null} se for desconhecido */
    private TipoRegra tipo(String valor, String codigo) {
        try {
            return TipoRegra.valueOf(valor);
        } catch (IllegalArgumentException e) {
            log.warn("Regra {} recusada: tipo desconhecido '{}'.", codigo, valor);
            return null;
        }
    }

    private ComparadorRegra comparador(String valor, String codigo) {
        try {
            return ComparadorRegra.valueOf(valor);
        } catch (IllegalArgumentException e) {
            log.warn("Comparador desconhecido '{}' na regra {}; usando ACIMA_DE", valor, codigo);
            return ComparadorRegra.ACIMA_DE;
        }
    }

    private SeveridadeAlerta severidade(String valor, String codigo) {
        try {
            return SeveridadeAlerta.valueOf(valor);
        } catch (IllegalArgumentException e) {
            log.warn("Severidade desconhecida '{}' na regra {}; usando MEDIA", valor, codigo);
            return SeveridadeAlerta.MEDIA;
        }
    }

    private Long numeroOuNulo(String valor) {
        String limpo = valor.trim();
        return limpo.isEmpty() ? null : Long.parseLong(limpo);
    }

    private String vazioParaNulo(String valor) {
        String limpo = valor.trim();
        return limpo.isEmpty() ? null : limpo;
    }
}
