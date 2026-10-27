package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.fonte.CategoriaFonte;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.MetodoIntegracao;
import com.saude.vigisus.domain.fonte.StatusFonte;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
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
import java.util.Set;

/**
 * Carrega o catálogo de bases públicas a partir de {@code catalogo/fontes.csv}.
 *
 * <p>Roda a cada inicialização e é idempotente: fontes novas são inseridas e as
 * existentes têm apenas os campos descritivos atualizados. Status, contagens e
 * datas de sincronização nunca são sobrescritos aqui — esses valores pertencem
 * à execução real dos adaptadores, e reescrevê-los faria a interface exibir
 * como importado algo que nunca foi.</p>
 *
 * <p>Uma fonte só nasce com status {@link StatusFonte#PENDENTE}. Ela passa a
 * {@code ATIVA} quando existe um {@link FonteAdapter} registrado para o seu
 * código e a primeira sincronização conclui.</p>
 */
@Component
@Order(10)
public class CatalogoFontesSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CatalogoFontesSeeder.class);
    private static final String ARQUIVO_CATALOGO = "catalogo/fontes.csv";
    private static final int COLUNAS = 9;

    private final FonteDadosRepository repository;
    private final SincronizacaoService sincronizacaoService;

    /**
     * @param repository           catálogo persistido
     * @param sincronizacaoService usado apenas para saber quais fontes têm adaptador
     */
    public CatalogoFontesSeeder(FonteDadosRepository repository, SincronizacaoService sincronizacaoService) {
        this.repository = repository;
        this.sincronizacaoService = sincronizacaoService;
    }

    /**
     * Sincroniza o catálogo do CSV com a tabela {@code fontes_dados}.
     *
     * @param args argumentos da aplicação, não utilizados
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) throws Exception {
        Set<String> comAdaptador = Set.copyOf(sincronizacaoService.codigosIntegrados());
        int inseridas = 0;
        int atualizadas = 0;

        for (String linha : lerLinhas()) {
            String[] c = linha.split(";", -1);
            if (c.length < COLUNAS) {
                log.warn("Linha ignorada no catálogo (esperadas {} colunas, vieram {}): {}",
                        COLUNAS, c.length, linha);
                continue;
            }

            String codigo = c[0].trim();
            FonteDados fonte = repository.findByCodigo(codigo).orElse(null);
            boolean nova = fonte == null;

            if (nova) {
                fonte = FonteDados.builder()
                        .codigo(codigo)
                        .status(StatusFonte.PENDENTE)
                        .criadoEm(Instant.now())
                        .build();
            }

            fonte.setNome(c[1].trim());
            fonte.setOrgao(c[2].trim());
            fonte.setCategoria(categoria(c[3].trim(), codigo));
            fonte.setMetodoIntegracao(metodo(c[4].trim(), codigo));
            fonte.setFrequenciaAtualizacao(vazioParaNulo(c[5]));
            fonte.setRequerCredencial(Boolean.parseBoolean(c[6].trim()));
            fonte.setUrlOrigem(vazioParaNulo(c[7]));
            fonte.setDescricao(vazioParaNulo(c[8]));
            fonte.setAtualizadoEm(Instant.now());

            // Uma fonte sem adaptador volta a PENDENTE mesmo que já tenha sido
            // integrada antes: o código em produção é a única fonte de verdade
            // sobre o que a plataforma realmente consegue importar.
            if (!comAdaptador.contains(codigo) && fonte.getStatus() != StatusFonte.DESATIVADA) {
                fonte.setStatus(StatusFonte.PENDENTE);
            }

            repository.save(fonte);
            if (nova) inseridas++; else atualizadas++;
        }

        log.info("Catálogo de fontes carregado: {} novas, {} atualizadas, {} com adaptador implementado",
                inseridas, atualizadas, comAdaptador.size());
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

    /** Converte o rótulo do CSV em categoria, caindo em {@code OUTROS} quando desconhecido. */
    private CategoriaFonte categoria(String valor, String codigo) {
        try {
            return CategoriaFonte.valueOf(valor);
        } catch (IllegalArgumentException e) {
            log.warn("Categoria desconhecida '{}' na fonte {}; usando OUTROS", valor, codigo);
            return CategoriaFonte.OUTROS;
        }
    }

    /** Converte o rótulo do CSV em método, caindo em {@code NAO_DEFINIDO} quando desconhecido. */
    private MetodoIntegracao metodo(String valor, String codigo) {
        try {
            return MetodoIntegracao.valueOf(valor);
        } catch (IllegalArgumentException e) {
            log.warn("Método de integração desconhecido '{}' na fonte {}; usando NAO_DEFINIDO", valor, codigo);
            return MetodoIntegracao.NAO_DEFINIDO;
        }
    }

    private String vazioParaNulo(String valor) {
        String limpo = valor.trim();
        return limpo.isEmpty() ? null : limpo;
    }
}
