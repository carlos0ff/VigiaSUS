package com.saude.vigisus.service.mapa;

import com.saude.vigisus.client.ibge.IbgeClient;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class MalhaGeografica {
    private static final Logger log = LoggerFactory.getLogger(MalhaGeografica.class);
    private static final Map<String, String> NIVEIS = Map.of("municipios", "municipio", "ufs", "UF");
    private final IbgeClient ibge;
    private final Path diretorio;
    private final Map<String, Malha> memoria = new ConcurrentHashMap<String, Malha>();

    public MalhaGeografica(IbgeClient ibge, @Value(value="${vigisus.cache.dir:${java.io.tmpdir}/vigisus-cache}") String diretorio) {
        this.ibge = ibge;
        this.diretorio = Path.of(diretorio, new String[0]);
    }

    public Malha obter(String nivel) {
        String intrarregiao = NIVEIS.get(nivel);
        if (intrarregiao == null) {
            throw new IllegalArgumentException("N\u00edvel de malha desconhecido: " + nivel);
        }
        return this.memoria.computeIfAbsent(nivel, n -> this.carregar((String)n, intrarregiao));
    }

    static boolean ehGeojson(byte[] conteudo) {
        int limite = Math.min(conteudo.length, 200);
        String inicio = new String(conteudo, 0, limite, StandardCharsets.UTF_8).stripLeading();
        return inicio.startsWith("{") && inicio.contains("FeatureCollection");
    }

    private Malha carregar(String nivel, String intrarregiao) {
        Path arquivo = this.diretorio.resolve("malha-" + nivel + ".geojson");
        try {
            if (Files.isRegularFile(arquivo, new LinkOption[0]) && Files.size(arquivo) > 0L) {
                byte[] emCache = Files.readAllBytes(arquivo);
                if (MalhaGeografica.ehGeojson(emCache)) {
                    return new Malha(emCache, Files.getLastModifiedTime(arquivo, new LinkOption[0]).toInstant());
                }
                log.warn("Cache da malha {} n\u00e3o \u00e9 GeoJSON; descartando e baixando de novo do IBGE", (Object)nivel);
                Files.deleteIfExists(arquivo);
            }
        }
        catch (IOException e) {
            log.warn("Cache da malha {} ileg\u00edvel ({}); baixando de novo do IBGE", (Object)nivel, (Object)e.getMessage());
        }
        byte[] conteudo = this.ibge.malhaDoBrasil(intrarregiao);
        if (conteudo == null || conteudo.length == 0) {
            throw new IllegalStateException("A API de malhas do IBGE devolveu resposta vazia para " + nivel);
        }
        if (!MalhaGeografica.ehGeojson(conteudo)) {
            throw new IllegalStateException("A API de malhas do IBGE n\u00e3o devolveu GeoJSON para " + nivel);
        }
        try {
            Files.createDirectories(this.diretorio, new FileAttribute[0]);
            Files.write(arquivo, conteudo, new OpenOption[0]);
        }
        catch (IOException e) {
            log.warn("N\u00e3o foi poss\u00edvel gravar o cache da malha {}: {}", (Object)nivel, (Object)e.getMessage());
        }
        log.info("Malha {} obtida do IBGE: {} KB", (Object)nivel, (Object)(conteudo.length / 1024));
        return new Malha(conteudo, Instant.now());
    }

    public record Malha(byte[] conteudo, Instant obtidaEm) {
        public String etag() {
            try {
                byte[] hash = MessageDigest.getInstance("SHA-256").digest(this.conteudo);
                return "\"" + HexFormat.of().formatHex(hash, 0, 12) + "\"";
            }
            catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}

