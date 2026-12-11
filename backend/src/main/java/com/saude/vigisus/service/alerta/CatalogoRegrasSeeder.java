package com.saude.vigisus.service.alerta;

import com.saude.vigisus.domain.alerta.ComparadorRegra;
import com.saude.vigisus.domain.alerta.RegraAlerta;
import com.saude.vigisus.domain.alerta.SeveridadeAlerta;
import com.saude.vigisus.domain.alerta.TipoRegra;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.repository.alerta.RegraAlertaRepository;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(value=30)
public class CatalogoRegrasSeeder
implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(CatalogoRegrasSeeder.class);
    private static final String ARQUIVO_CATALOGO = "catalogo/regras-alerta.csv";
    private static final int COLUNAS = 13;
    private final RegraAlertaRepository regraRepository;
    private final IndicadorRepository indicadorRepository;
    private final FonteDadosRepository fonteRepository;
    private final JdbcTemplate jdbc;

    public CatalogoRegrasSeeder(RegraAlertaRepository regraRepository, IndicadorRepository indicadorRepository, FonteDadosRepository fonteRepository, JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.regraRepository = regraRepository;
        this.indicadorRepository = indicadorRepository;
        this.fonteRepository = fonteRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws Exception {
        int inseridas = 0;
        int atualizadas = 0;
        int recusadas = 0;
        this.jdbc.execute("alter table regras_alerta drop constraint if exists regras_alerta_tipo_check");
        for (String linha : this.lerLinhas()) {
            boolean nova;
            String[] c = linha.split(";", -1);
            if (c.length < 13) {
                log.warn("Linha ignorada no cat\u00e1logo de regras (esperadas {} colunas, vieram {}): {}", 13, c.length, linha);
                ++recusadas;
                continue;
            }
            String codigo = c[0].trim();
            TipoRegra tipo = this.tipo(c[2].trim(), codigo);
            if (tipo == null) {
                ++recusadas;
                continue;
            }
            RegraAlerta regra = this.regraRepository.findByCodigo(codigo).orElse(null);
            boolean bl = nova = regra == null;
            if (nova) {
                regra = RegraAlerta.builder().codigo(codigo).criadoEm(Instant.now()).build();
            }
            if (!this.vincularAlvo(regra, tipo, c[3].trim(), codigo)) {
                ++recusadas;
                continue;
            }
            regra.setNome(c[1].trim());
            regra.setTipo(tipo);
            regra.setComparador(this.comparador(c[4].trim(), codigo));
            regra.setLimiar(new BigDecimal(c[5].trim()));
            regra.setSeveridade(this.severidade(c[6].trim(), codigo));
            regra.setSiglaUf(this.vazioParaNulo(c[7]));
            regra.setUsarPerCapita(Boolean.parseBoolean(c[8].trim()));
            regra.setPopulacaoMinima(this.numeroOuNulo(c[9]));
            regra.setIncluirPreliminares(Boolean.parseBoolean(c[10].trim()));
            regra.setAtiva(Boolean.parseBoolean(c[11].trim()));
            regra.setDescricao(this.vazioParaNulo(c[12]));
            regra.setAtualizadoEm(Instant.now());
            this.regraRepository.save(regra);
            if (nova) {
                ++inseridas;
                continue;
            }
            ++atualizadas;
        }
        log.info("Cat\u00e1logo de regras carregado: {} novas, {} atualizadas, {} recusadas", inseridas, atualizadas, recusadas);
    }

    private boolean vincularAlvo(RegraAlerta regra, TipoRegra tipo, String alvo, String codigo) {
        regra.setIndicadorComparacao(null);
        if (tipo == TipoRegra.RAZAO_ENTRE_INDICADORES) {
            Indicador denominador;
            String[] partes = alvo.split("/", 2);
            Indicador numerador = this.indicadorRepository.findByCodigo(partes[0].trim()).orElse(null);
            Indicador indicador = denominador = partes.length == 2 ? (Indicador)this.indicadorRepository.findByCodigo(partes[1].trim()).orElse(null) : null;
            if (numerador == null || denominador == null) {
                log.warn("Regra {} recusada: a raz\u00e3o '{}' precisa de dois indicadores do cat\u00e1logo, no formato numerador/denominador.", (Object)codigo, (Object)alvo);
                return false;
            }
            regra.setIndicador(numerador);
            regra.setIndicadorComparacao(denominador);
            regra.setFonte(null);
            return true;
        }
        if (tipo.avaliaIndicador()) {
            Indicador indicador = this.indicadorRepository.findByCodigo(alvo).orElse(null);
            if (indicador == null) {
                log.warn("Regra {} recusada: indicador '{}' n\u00e3o existe no cat\u00e1logo.", (Object)codigo, (Object)alvo);
                return false;
            }
            regra.setIndicador(indicador);
            regra.setFonte(null);
            return true;
        }
        FonteDados fonte = this.fonteRepository.findByCodigo(alvo).orElse(null);
        if (fonte == null) {
            log.warn("Regra {} recusada: fonte '{}' n\u00e3o existe no cat\u00e1logo.", (Object)codigo, (Object)alvo);
            return false;
        }
        regra.setFonte(fonte);
        regra.setIndicador(null);
        return true;
    }

    private List<String> lerLinhas() throws Exception {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new ClassPathResource(ARQUIVO_CATALOGO).getInputStream(), StandardCharsets.UTF_8));){
            List<String> list = reader.lines().map(String::trim).filter(l -> !l.isEmpty() && !l.startsWith("#") && !l.startsWith("codigo;")).toList();
            return list;
        }
    }

    private TipoRegra tipo(String valor, String codigo) {
        try {
            return TipoRegra.valueOf(valor);
        }
        catch (IllegalArgumentException e) {
            log.warn("Regra {} recusada: tipo desconhecido '{}'.", (Object)codigo, (Object)valor);
            return null;
        }
    }

    private ComparadorRegra comparador(String valor, String codigo) {
        try {
            return ComparadorRegra.valueOf(valor);
        }
        catch (IllegalArgumentException e) {
            log.warn("Comparador desconhecido '{}' na regra {}; usando ACIMA_DE", (Object)valor, (Object)codigo);
            return ComparadorRegra.ACIMA_DE;
        }
    }

    private SeveridadeAlerta severidade(String valor, String codigo) {
        try {
            return SeveridadeAlerta.valueOf(valor);
        }
        catch (IllegalArgumentException e) {
            log.warn("Severidade desconhecida '{}' na regra {}; usando MEDIA", (Object)valor, (Object)codigo);
            return SeveridadeAlerta.MEDIA;
        }
    }

    private Long numeroOuNulo(String valor) {
        String limpo = valor.trim();
        return limpo.isEmpty() ? null : Long.valueOf(Long.parseLong(limpo));
    }

    private String vazioParaNulo(String valor) {
        String limpo = valor.trim();
        return limpo.isEmpty() ? null : limpo;
    }
}

