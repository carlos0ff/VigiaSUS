package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.saude.vigisus.service.fonte.ContextoIngestao;
import com.saude.vigisus.service.fonte.FonteAdapter;
import com.saude.vigisus.service.fonte.HttpPublico;
import com.saude.vigisus.service.fonte.JsonPublicoAdapter;
import com.saude.vigisus.service.fonte.RegistroFonteStore;
import com.saude.vigisus.service.fonte.ResultadoSincronizacao;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class FiorilliPncpAdapter
implements FonteAdapter {
    private static final Logger log = LoggerFactory.getLogger(FiorilliPncpAdapter.class);
    public static final String CODIGO = "fiorilli-pncp-brasil";
    private final RegistroFonteStore store;
    private final ObjectMapper mapper;
    private final int dias;

    public FiorilliPncpAdapter(RegistroFonteStore store, ObjectMapper mapper, @Value(value="${fiorilli.pncp.dias:7}") int dias) {
        if (dias < 1 || dias > 31) {
            throw new IllegalArgumentException("Use entre 1 e 31 dias por coleta nacional");
        }
        this.store = store;
        this.mapper = mapper;
        this.dias = dias;
    }

    @Override
    public String codigo() {
        return CODIGO;
    }

    URI uri(LocalDate inicio, LocalDate fim, int pagina) {
        DateTimeFormatter format = DateTimeFormatter.BASIC_ISO_DATE;
        return URI.create("https://pncp.gov.br/api/consulta/v1/contratos?dataInicial=" + inicio.format(format) + "&dataFinal=" + fim.format(format) + "&pagina=" + pagina + "&tamanhoPagina=500");
    }

    byte[] consultar(URI uri) throws Exception {
        Exception ultima = null;
        for (int tentativa = 0; tentativa < 3; ++tentativa) {
            try {
                HttpResponse<byte[]> response = HttpPublico.get(uri, 12000000, 45);
                if (response.statusCode() == 204) {
                    return "{\"data\":[],\"totalPaginas\":0}".getBytes(StandardCharsets.UTF_8);
                }
                if (List.of(Integer.valueOf(429), Integer.valueOf(502), Integer.valueOf(503), Integer.valueOf(504)).contains(response.statusCode())) {
                    throw new IllegalStateException("PNCP temporariamente indispon\u00edvel: HTTP " + response.statusCode());
                }
                if (response.statusCode() != 200) {
                    throw new IllegalArgumentException("PNCP retornou HTTP " + response.statusCode());
                }
                return response.body();
            }
            catch (IllegalArgumentException e) {
                throw e;
            }
            catch (Exception e) {
                if (e instanceof InterruptedException) {
                    throw e;
                }
                ultima = e;
                if (tentativa >= 2) continue;
                Thread.sleep(1000L * (long)(tentativa + 1));
                continue;
            }
        }
        throw ultima;
    }

    List<JsonNode> selecionar(JsonNode page) {
        if (!page.path("data").isArray() || !page.path("totalPaginas").canConvertToInt()) {
            throw new IllegalStateException("Pagina\u00e7\u00e3o PNCP incompat\u00edvel");
        }
        ArrayList<JsonNode> rows = new ArrayList<JsonNode>();
        for (JsonNode row : page.path("data")) {
            if (!row.isObject() || !row.hasNonNull("usuarioNome")) {
                throw new IllegalStateException("Publicador PNCP ausente");
            }
            if (!row.path("usuarioNome").asText().strip().equalsIgnoreCase("Fiorilli Software")) continue;
            if (row.path("numeroControlePNCP").asText().isBlank()) {
                throw new IllegalStateException("Identificador PNCP ausente");
            }
            rows.add(row);
        }
        return rows;
    }

    @Override
    public boolean testarConexao() {
        try {
            LocalDate hoje = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
            this.selecionar(this.mapper.readTree(this.consultar(this.uri(hoje.minusDays(this.dias - 1), hoje, 1))));
            return true;
        }
        catch (Exception e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    @Override
    public ResultadoSincronizacao sincronizar(ContextoIngestao contexto) throws Exception {
        LocalDate fim = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        LocalDate inicio = fim.minusDays(this.dias - 1);
        LinkedHashMap<String, JsonNode> docs = new LinkedHashMap<String, JsonNode>();
        ArrayNode evidencias = this.mapper.createArrayNode();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        HashMap<Integer, Future> tarefas = new HashMap<Integer, Future>();
        ExecutorService executor = Executors.newFixedThreadPool(4, runnable -> {
            Thread thread = new Thread(runnable, "fiorilli-pncp-pagina");
            thread.setDaemon(true);
            return thread;
        });
        try (ZipOutputStream zip = new ZipOutputStream(bytes);){
            int pagina = 1;
            while (true) {
                if (pagina > 2000) {
                    throw new IllegalStateException("Mais de 2000 p\u00e1ginas PNCP, reduza fiorilli.pncp.dias");
                }
                URI origem = this.uri(inicio, fim, pagina);
                Future tarefa2 = (Future)tarefas.remove(pagina);
                byte[] raw = tarefa2 == null ? this.consultar(origem) : (byte[])tarefa2.get(150L, TimeUnit.SECONDS);
                JsonNode page = this.mapper.readTree(raw);
                for (JsonNode row : this.selecionar(page)) {
                    docs.put(row.path("numeroControlePNCP").asText(), row);
                }
                zip.putNextEntry(new ZipEntry("pagina-" + pagina + ".json"));
                zip.write(raw);
                zip.closeEntry();
                evidencias.add(this.mapper.createObjectNode().put("origem", origem.toString()).put("sha256", JsonPublicoAdapter.hash(raw)));
                if (bytes.size() > 96000000 || docs.size() > 200000) {
                    throw new IllegalStateException("Coleta PNCP excedeu o limite, reduza o per\u00edodo");
                }
                int total = page.path("totalPaginas").intValue();
                if (pagina == 1 || pagina % 10 == 0 || pagina >= total) {
                    log.info("Fiorilli Brasil / PNCP: p\u00e1gina {}/{}, {} contratos da plataforma", pagina, total, docs.size());
                }
                if (total < 0) {
                    throw new IllegalStateException("N\u00famero de p\u00e1ginas PNCP inv\u00e1lido");
                }
                if (pagina >= total) break;
                if (page.path("data").isEmpty()) {
                    throw new IllegalStateException("P\u00e1gina PNCP vazia antes do fim");
                }
                for (int proxima = pagina + 1; proxima <= Math.min(total, pagina + 4); ++proxima) {
                    tarefas.computeIfAbsent(proxima, indice -> executor.submit(() -> this.consultar(this.uri(inicio, fim, (int)indice))));
                }
                Thread.sleep(150L);
                ++pagina;
            }
            zip.putNextEntry(new ZipEntry("manifesto.json"));
            zip.write(this.mapper.writeValueAsBytes(evidencias));
            zip.closeEntry();
        }
        finally {
            tarefas.values().forEach(tarefa -> tarefa.cancel(true));
            executor.shutdownNow();
        }
        ArrayList<JsonNode> rows = new ArrayList<JsonNode>(docs.values());
        ArrayList<String> keys = new ArrayList<String>();
        for (String id : docs.keySet()) {
            keys.add(JsonPublicoAdapter.hash(("fiorilli-pncp-brasil/" + id).getBytes(StandardCharsets.UTF_8)));
        }
        byte[] original = bytes.toByteArray();
        long gravados = this.store.salvar(CODIGO, String.valueOf(fim.getYear()), contexto.execucao().getId(), this.uri(inicio, fim, 1).toString(), JsonPublicoAdapter.hash(original), original, rows, keys);
        return new ResultadoSincronizacao(rows.size(), gravados, 0L, String.valueOf(inicio) + " a " + String.valueOf(fim) + " \u00b7 Brasil / PNCP");
    }
}

