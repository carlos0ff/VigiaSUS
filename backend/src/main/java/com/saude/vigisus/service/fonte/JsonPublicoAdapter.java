package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/** Importa apenas listas JSON validadas; o original e seu hash ficam ligados à execução. */
public class JsonPublicoAdapter implements FonteAdapter {
    private static final int LIMITE = 24_000_000;
    private final String codigo;
    private final Supplier<URI> uri;
    private final Supplier<String> periodo;
    private final List<String> identificadores;
    private final List<String> obrigatorios;
    private final RegistroFonteStore store;
    private final ObjectMapper mapper;
    public JsonPublicoAdapter(String codigo, Supplier<URI> uri, Supplier<String> periodo,
            List<String> identificadores, List<String> obrigatorios, RegistroFonteStore store, ObjectMapper mapper) {
        this.codigo=codigo; this.uri=uri; this.periodo=periodo; this.identificadores=identificadores;
        this.obrigatorios=obrigatorios; this.store=store; this.mapper=mapper;
    }
    @Override public String codigo() { return codigo; }
    private byte[] consultar(URI origem) throws Exception {
        var response=HttpPublico.get(origem,LIMITE,45);
        if(response.statusCode()!=200) throw new IllegalStateException("Origem retornou HTTP "+response.statusCode());
        return response.body();
    }
    static String hash(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
    List<JsonNode> validar(byte[] raw) throws Exception {
        JsonNode data=mapper.readTree(raw);
        if (data==null || !data.isArray()) throw new IllegalStateException("A origem não devolveu uma lista JSON");
        List<JsonNode> rows=new ArrayList<>();
        for (JsonNode row:data) {
            if (!row.isObject()) throw new IllegalStateException("Registro JSON incompatível");
            for (String campo:obrigatorios) {
                if (!row.hasNonNull(campo) || row.get(campo).asText().isBlank())
                    throw new IllegalStateException("Campo obrigatório ausente: "+campo);
            }
            rows.add(row);
        }
        return rows;
    }
    List<String> chaves(List<JsonNode> rows, String ano) throws Exception {
        List<String> keys=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for (JsonNode row:rows) {
            var parts=mapper.createArrayNode().add(codigo).add(ano);
            for (String campo:identificadores) parts.add(row.path(campo).asText());
            String key=hash(mapper.writeValueAsBytes(parts));
            if (!seen.add(key)) throw new IllegalStateException("Identificador repetido na origem; coleta cancelada");
            keys.add(key);
        }
        return keys;
    }
    @Override public boolean testarConexao() {
        try { var rows=validar(consultar(uri.get())); chaves(rows,periodo.get()); return true; }
        catch (Exception e) { throw new IllegalStateException(e.getMessage(),e); }
    }
    @Override public ResultadoSincronizacao sincronizar(ContextoIngestao contexto) throws Exception {
        URI origem=uri.get(); String ano=periodo.get();
        byte[] raw=consultar(origem);
        var rows=validar(raw);
        var keys=chaves(rows,ano);
        long changed=store.salvar(codigo,ano,contexto.execucao().getId(),origem.toString(),hash(raw),raw,rows,keys);
        return new ResultadoSincronizacao(rows.size(),changed,rows.size()-changed,ano);
    }
}
