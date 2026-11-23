package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.saude.vigisus.service.fonte.ContextoIngestao;
import com.saude.vigisus.service.fonte.FonteAdapter;
import com.saude.vigisus.service.fonte.HttpPublico;
import com.saude.vigisus.service.fonte.RegistroFonteStore;
import com.saude.vigisus.service.fonte.ResultadoSincronizacao;
import java.net.URI;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Supplier;

public class JsonPublicoAdapter
implements FonteAdapter {
    private static final int LIMITE = 24000000;
    private final String codigo;
    private final Supplier<URI> uri;
    private final Supplier<String> periodo;
    private final List<String> identificadores;
    private final List<String> obrigatorios;
    private final RegistroFonteStore store;
    private final ObjectMapper mapper;

    public JsonPublicoAdapter(String codigo, Supplier<URI> uri, Supplier<String> periodo, List<String> identificadores, List<String> obrigatorios, RegistroFonteStore store, ObjectMapper mapper) {
        this.codigo = codigo;
        this.uri = uri;
        this.periodo = periodo;
        this.identificadores = identificadores;
        this.obrigatorios = obrigatorios;
        this.store = store;
        this.mapper = mapper;
    }

    @Override
    public String codigo() {
        return this.codigo;
    }

    private byte[] consultar(URI origem) throws Exception {
        HttpResponse<byte[]> response = HttpPublico.get(origem, 24000000, 45);
        if (response.statusCode() != 200) {
            throw new IllegalStateException("Origem retornou HTTP " + response.statusCode());
        }
        return response.body();
    }

    static String hash(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    List<JsonNode> validar(byte[] raw) throws Exception {
        JsonNode data = this.mapper.readTree(raw);
        if (data == null || !data.isArray()) {
            throw new IllegalStateException("A origem n\u00e3o devolveu uma lista JSON");
        }
        ArrayList<JsonNode> rows = new ArrayList<JsonNode>();
        for (JsonNode row : data) {
            if (!row.isObject()) {
                throw new IllegalStateException("Registro JSON incompat\u00edvel");
            }
            for (String campo : this.obrigatorios) {
                if (row.hasNonNull(campo) && !row.get(campo).asText().isBlank()) continue;
                throw new IllegalStateException("Campo obrigat\u00f3rio ausente: " + campo);
            }
            rows.add(row);
        }
        return rows;
    }

    List<String> chaves(List<JsonNode> rows, String ano) throws Exception {
        ArrayList<String> keys = new ArrayList<String>();
        HashSet<String> seen = new HashSet<String>();
        for (JsonNode row : rows) {
            ArrayNode parts = this.mapper.createArrayNode().add(this.codigo).add(ano);
            for (String campo : this.identificadores) {
                parts.add(row.path(campo).asText());
            }
            String key = JsonPublicoAdapter.hash(this.mapper.writeValueAsBytes(parts));
            if (!seen.add(key)) {
                throw new IllegalStateException("Identificador repetido na origem; coleta cancelada");
            }
            keys.add(key);
        }
        return keys;
    }

    @Override
    public boolean testarConexao() {
        try {
            List<JsonNode> rows = this.validar(this.consultar(this.uri.get()));
            this.chaves(rows, this.periodo.get());
            return true;
        }
        catch (Exception e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    @Override
    public ResultadoSincronizacao sincronizar(ContextoIngestao contexto) throws Exception {
        URI origem = this.uri.get();
        String ano = this.periodo.get();
        byte[] raw = this.consultar(origem);
        List<JsonNode> rows = this.validar(raw);
        List<String> keys = this.chaves(rows, ano);
        long changed = this.store.salvar(this.codigo, ano, contexto.execucao().getId(), origem.toString(), JsonPublicoAdapter.hash(raw), raw, rows, keys);
        return new ResultadoSincronizacao(rows.size(), changed, (long)rows.size() - changed, ano);
    }
}

