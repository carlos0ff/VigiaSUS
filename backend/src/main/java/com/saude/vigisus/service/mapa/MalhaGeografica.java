package com.saude.vigisus.service.mapa;

import com.saude.vigisus.client.ibge.IbgeClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Malha geográfica oficial do IBGE, servida ao mapa a partir de cache.
 *
 * <p>Os limites de 5.570 municípios somam 3,6 MB na qualidade mínima da API de
 * malhas do IBGE. Buscá-los a cada visita ao mapa sobrecarregaria uma API
 * pública e deixaria a tela refém da latência dela; a malha muda raramente
 * — com a criação de um município —, então é baixada uma vez e guardada em
 * disco e em memória.</p>
 *
 * <p>O cache em disco sobrevive a reinícios do servidor. Se o arquivo não
 * existir e o IBGE estiver fora do ar, a requisição falha: o mapa mostra que
 * não conseguiu carregar a malha, em vez de desenhar um contorno aproximado.</p>
 */
@Service
public class MalhaGeografica {

    private static final Logger log = LoggerFactory.getLogger(MalhaGeografica.class);

    /** Níveis aceitos pela API de malhas, e o nome do arquivo de cache de cada um. */
    private static final Map<String, String> NIVEIS = Map.of(
            "municipios", "municipio",
            "ufs", "UF");

    private final IbgeClient ibge;
    private final Path diretorio;
    private final Map<String, Malha> memoria = new ConcurrentHashMap<>();

    /**
     * @param ibge      cliente da API do IBGE
     * @param diretorio onde guardar os arquivos baixados
     */
    public MalhaGeografica(IbgeClient ibge,
                           @Value("${vigisus.cache.dir:${java.io.tmpdir}/vigisus-cache}") String diretorio) {
        this.ibge = ibge;
        this.diretorio = Path.of(diretorio);
    }

    /**
     * GeoJSON e data de obtenção.
     *
     * @param conteudo bytes do GeoJSON
     * @param obtidaEm quando a malha foi baixada do IBGE
     */
    public record Malha(byte[] conteudo, Instant obtidaEm) {

        /** Identificador do conteúdo, para o navegador revalidar sem baixar de novo. */
        public String etag() {
            try {
                byte[] hash = java.security.MessageDigest.getInstance("SHA-256").digest(conteudo);
                return "\"" + java.util.HexFormat.of().formatHex(hash, 0, 12) + "\"";
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /**
     * Devolve a malha do nível pedido, baixando-a do IBGE se ainda não estiver em cache.
     *
     * @param nivel {@code municipios} ou {@code ufs}
     * @return a malha
     * @throws IllegalArgumentException se o nível for desconhecido
     */
    public Malha obter(String nivel) {
        String intrarregiao = NIVEIS.get(nivel);
        if (intrarregiao == null) {
            throw new IllegalArgumentException("Nível de malha desconhecido: " + nivel);
        }
        return memoria.computeIfAbsent(nivel, n -> carregar(n, intrarregiao));
    }

    /** Confere o início do arquivo: GeoJSON do IBGE começa com o objeto FeatureCollection. */
    static boolean ehGeojson(byte[] conteudo) {
        int limite = Math.min(conteudo.length, 200);
        String inicio = new String(conteudo, 0, limite, java.nio.charset.StandardCharsets.UTF_8).stripLeading();
        return inicio.startsWith("{") && inicio.contains("FeatureCollection");
    }

    private Malha carregar(String nivel, String intrarregiao) {
        Path arquivo = diretorio.resolve("malha-" + nivel + ".geojson");

        try {
            if (Files.isRegularFile(arquivo) && Files.size(arquivo) > 0) {
                byte[] emCache = Files.readAllBytes(arquivo);
                if (ehGeojson(emCache)) {
                    return new Malha(emCache, Files.getLastModifiedTime(arquivo).toInstant());
                }
                log.warn("Cache da malha {} não é GeoJSON; descartando e baixando de novo do IBGE", nivel);
                Files.deleteIfExists(arquivo);
            }
        } catch (IOException e) {
            log.warn("Cache da malha {} ilegível ({}); baixando de novo do IBGE", nivel, e.getMessage());
        }

        byte[] conteudo = ibge.malhaDoBrasil(intrarregiao);
        if (conteudo == null || conteudo.length == 0) {
            throw new IllegalStateException("A API de malhas do IBGE devolveu resposta vazia para " + nivel);
        }
        if (!ehGeojson(conteudo)) {
            // Já aconteceu: com o parâmetro de formato mal codificado, o IBGE
            // devolve SVG com status 200. Guardar isso em cache quebraria o mapa
            // até alguém apagar o arquivo à mão.
            throw new IllegalStateException("A API de malhas do IBGE não devolveu GeoJSON para " + nivel);
        }

        try {
            Files.createDirectories(diretorio);
            Files.write(arquivo, conteudo);
        } catch (IOException e) {
            // Sem disco, segue só com a memória: a malha é servida igual,
            // apenas será baixada de novo no próximo reinício.
            log.warn("Não foi possível gravar o cache da malha {}: {}", nivel, e.getMessage());
        }

        log.info("Malha {} obtida do IBGE: {} KB", nivel, conteudo.length / 1024);
        return new Malha(conteudo, Instant.now());
    }
}
