package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.io.ByteArrayOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Todas as publicações de contratos da Fiorilli no PNCP dentro do período, sem recorte territorial. */
@Component
public class FiorilliPncpAdapter implements FonteAdapter {
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(FiorilliPncpAdapter.class);
    public static final String CODIGO="fiorilli-pncp-brasil";
    private final RegistroFonteStore store;
    private final ObjectMapper mapper;
    private final int dias;
    public FiorilliPncpAdapter(RegistroFonteStore store,ObjectMapper mapper,@Value("${fiorilli.pncp.dias:7}") int dias) {
        if(dias<1 || dias>31) throw new IllegalArgumentException("Use entre 1 e 31 dias por coleta nacional");
        this.store=store;this.mapper=mapper;this.dias=dias;
    }
    @Override public String codigo() { return CODIGO; }
    URI uri(LocalDate inicio,LocalDate fim,int pagina) {
        var format=DateTimeFormatter.BASIC_ISO_DATE;
        return URI.create("https://pncp.gov.br/api/consulta/v1/contratos?dataInicial="+inicio.format(format)
            +"&dataFinal="+fim.format(format)+"&pagina="+pagina+"&tamanhoPagina=500");
    }
    byte[] consultar(URI uri) throws Exception {
        Exception ultima=null;
        for(int tentativa=0;tentativa<3;tentativa++) {
            try {
                var response=HttpPublico.get(uri,12_000_000,45);
                if(response.statusCode()==204) return "{\"data\":[],\"totalPaginas\":0}".getBytes(StandardCharsets.UTF_8);
                if(List.of(429,502,503,504).contains(response.statusCode())) {
                    throw new IllegalStateException("PNCP temporariamente indisponível: HTTP "+response.statusCode());
                }
                if(response.statusCode()!=200) throw new IllegalArgumentException("PNCP retornou HTTP "+response.statusCode());
                return response.body();
            } catch(IllegalArgumentException e) { throw e; }
            catch(Exception e) {
                if(e instanceof InterruptedException) throw e;
                ultima=e;
                if(tentativa<2) Thread.sleep(1000L*(tentativa+1));
            }
        }
        throw ultima;
    }
    List<JsonNode> selecionar(JsonNode page) {
        if(!page.path("data").isArray() || !page.path("totalPaginas").canConvertToInt())
            throw new IllegalStateException("Paginação PNCP incompatível");
        var rows=new ArrayList<JsonNode>();
        for(var row:page.path("data")) {
            if(!row.isObject() || !row.hasNonNull("usuarioNome")) throw new IllegalStateException("Publicador PNCP ausente");
            if(!row.path("usuarioNome").asText().strip().equalsIgnoreCase("Fiorilli Software")) continue;
            if(row.path("numeroControlePNCP").asText().isBlank()) throw new IllegalStateException("Identificador PNCP ausente");
            rows.add(row);
        }
        return rows;
    }
    @Override public boolean testarConexao() {
        try { LocalDate hoje=LocalDate.now(ZoneId.of("America/Sao_Paulo"));selecionar(mapper.readTree(consultar(uri(hoje.minusDays(dias-1),hoje,1))));return true; }
        catch(Exception e) { throw new IllegalStateException(e.getMessage(),e); }
    }
    @Override public ResultadoSincronizacao sincronizar(ContextoIngestao contexto) throws Exception {
        LocalDate fim=LocalDate.now(ZoneId.of("America/Sao_Paulo")),inicio=fim.minusDays(dias-1);
        var docs=new LinkedHashMap<String,JsonNode>();
        var evidencias=mapper.createArrayNode();
        var bytes=new ByteArrayOutputStream();
        var tarefas=new HashMap<Integer,java.util.concurrent.Future<byte[]>>();
        var executor=java.util.concurrent.Executors.newFixedThreadPool(4,runnable->{
            var thread=new Thread(runnable,"fiorilli-pncp-pagina");thread.setDaemon(true);return thread;
        });
        try(var zip=new ZipOutputStream(bytes)) {
            for(int pagina=1; ;pagina++) {
                if(pagina>2000) throw new IllegalStateException("Mais de 2000 páginas PNCP, reduza fiorilli.pncp.dias");
                URI origem=uri(inicio,fim,pagina);
                var tarefa=tarefas.remove(pagina);
                byte[] raw=tarefa==null ? consultar(origem) : tarefa.get(150,java.util.concurrent.TimeUnit.SECONDS);
                JsonNode page=mapper.readTree(raw);
                for(var row:selecionar(page)) docs.put(row.path("numeroControlePNCP").asText(),row);
                zip.putNextEntry(new ZipEntry("pagina-"+pagina+".json"));zip.write(raw);zip.closeEntry();
                evidencias.add(mapper.createObjectNode().put("origem",origem.toString()).put("sha256",JsonPublicoAdapter.hash(raw)));
                if(bytes.size()>96_000_000 || docs.size()>200_000) throw new IllegalStateException("Coleta PNCP excedeu o limite, reduza o período");
                int total=page.path("totalPaginas").intValue();
                if(pagina==1 || pagina%10==0 || pagina>=total)
                    log.info("Fiorilli Brasil / PNCP: página {}/{}, {} contratos da plataforma",pagina,total,docs.size());
                if(total<0) throw new IllegalStateException("Número de páginas PNCP inválido");
                if(pagina>=total) break;
                if(page.path("data").isEmpty()) throw new IllegalStateException("Página PNCP vazia antes do fim");
                for(int proxima=pagina+1;proxima<=Math.min(total,pagina+4);proxima++) {
                    tarefas.computeIfAbsent(proxima,indice->executor.submit(()->consultar(uri(inicio,fim,indice))));
                }
                Thread.sleep(150);
            }
            zip.putNextEntry(new ZipEntry("manifesto.json"));zip.write(mapper.writeValueAsBytes(evidencias));zip.closeEntry();
        } finally {
            tarefas.values().forEach(tarefa->tarefa.cancel(true));
            executor.shutdownNow();
        }
        var rows=new ArrayList<>(docs.values());
        var keys=new ArrayList<String>();
        for(String id:docs.keySet()) keys.add(JsonPublicoAdapter.hash((CODIGO+"/"+id).getBytes(StandardCharsets.UTF_8)));
        byte[] original=bytes.toByteArray();
        long gravados=store.salvar(CODIGO,String.valueOf(fim.getYear()),contexto.execucao().getId(),uri(inicio,fim,1).toString(),
            JsonPublicoAdapter.hash(original),original,rows,keys);
        return new ResultadoSincronizacao(rows.size(),gravados,0,inicio+" a "+fim+" · Brasil / PNCP");
    }
}
