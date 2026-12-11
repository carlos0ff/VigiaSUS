package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.fonte.CategoriaFonte;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.MetodoIntegracao;
import com.saude.vigisus.domain.fonte.StatusFonte;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.service.fonte.SincronizacaoService;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(value=10)
public class CatalogoFontesSeeder
implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(CatalogoFontesSeeder.class);
    private static final String ARQUIVO_CATALOGO = "catalogo/fontes.csv";
    private static final int COLUNAS = 9;
    private final FonteDadosRepository repository;
    private final SincronizacaoService sincronizacaoService;

    public CatalogoFontesSeeder(FonteDadosRepository repository, SincronizacaoService sincronizacaoService) {
        this.repository = repository;
        this.sincronizacaoService = sincronizacaoService;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws Exception {
        Set<String> comAdaptador = Set.copyOf(this.sincronizacaoService.codigosIntegrados());
        int inseridas = 0;
        int atualizadas = 0;
        for (String linha : this.lerLinhas()) {
            boolean nova;
            String[] c = linha.split(";", -1);
            if (c.length < 9) {
                log.warn("Linha ignorada no cat\u00e1logo (esperadas {} colunas, vieram {}): {}", 9, c.length, linha);
                continue;
            }
            String codigo = c[0].trim();
            FonteDados fonte = this.repository.findByCodigo(codigo).orElse(null);
            boolean bl = nova = fonte == null;
            if (nova) {
                fonte = FonteDados.builder().codigo(codigo).status(StatusFonte.PENDENTE).criadoEm(Instant.now()).build();
            }
            fonte.setNome(c[1].trim());
            fonte.setOrgao(c[2].trim());
            fonte.setCategoria(this.categoria(c[3].trim(), codigo));
            fonte.setMetodoIntegracao(this.metodo(c[4].trim(), codigo));
            fonte.setFrequenciaAtualizacao(this.vazioParaNulo(c[5]));
            fonte.setRequerCredencial(Boolean.parseBoolean(c[6].trim()));
            fonte.setUrlOrigem(this.vazioParaNulo(c[7]));
            fonte.setDescricao(this.vazioParaNulo(c[8]));
            fonte.setAtualizadoEm(Instant.now());
            if (!comAdaptador.contains(codigo) && fonte.getStatus() != StatusFonte.DESATIVADA) {
                fonte.setStatus(StatusFonte.PENDENTE);
            }
            this.repository.save(fonte);
            if (nova) {
                ++inseridas;
                continue;
            }
            ++atualizadas;
        }
        log.info("Cat\u00e1logo de fontes carregado: {} novas, {} atualizadas, {} com adaptador implementado", inseridas, atualizadas, comAdaptador.size());
    }

    private List<String> lerLinhas() throws Exception {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new ClassPathResource(ARQUIVO_CATALOGO).getInputStream(), StandardCharsets.UTF_8));){
            List<String> list = reader.lines().map(String::trim).filter(l -> !l.isEmpty() && !l.startsWith("#") && !l.startsWith("codigo;")).toList();
            return list;
        }
    }

    private CategoriaFonte categoria(String valor, String codigo) {
        try {
            return CategoriaFonte.valueOf(valor);
        }
        catch (IllegalArgumentException e) {
            log.warn("Categoria desconhecida '{}' na fonte {}; usando OUTROS", (Object)valor, (Object)codigo);
            return CategoriaFonte.OUTROS;
        }
    }

    private MetodoIntegracao metodo(String valor, String codigo) {
        try {
            return MetodoIntegracao.valueOf(valor);
        }
        catch (IllegalArgumentException e) {
            log.warn("M\u00e9todo de integra\u00e7\u00e3o desconhecido '{}' na fonte {}; usando NAO_DEFINIDO", (Object)valor, (Object)codigo);
            return MetodoIntegracao.NAO_DEFINIDO;
        }
    }

    private String vazioParaNulo(String valor) {
        String limpo = valor.trim();
        return limpo.isEmpty() ? null : limpo;
    }
}

