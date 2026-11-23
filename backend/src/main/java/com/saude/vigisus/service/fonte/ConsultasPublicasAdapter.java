package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.saude.vigisus.service.fonte.ContextoIngestao;
import com.saude.vigisus.service.fonte.FonteAdapter;
import com.saude.vigisus.service.fonte.HttpPublico;
import com.saude.vigisus.service.fonte.JsonPublicoAdapter;
import com.saude.vigisus.service.fonte.RegistroFonteStore;
import com.saude.vigisus.service.fonte.ResultadoSincronizacao;
import java.net.URI;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public class ConsultasPublicasAdapter
implements FonteAdapter {
    private static final int LIMITE = 24000000;
    private final String codigo;
    private final List<Consulta> consultas;
    private final Supplier<String> periodo;
    private final RegistroFonteStore store;
    private final ObjectMapper mapper;
    private final Buscador buscador;

    public ConsultasPublicasAdapter(String codigo, List<Consulta> consultas, Supplier<String> periodo, RegistroFonteStore store, ObjectMapper mapper) {
        this(codigo, consultas, periodo, store, mapper, (uri, segundos) -> {
            HttpResponse<byte[]> r = HttpPublico.get(uri, 24000000, segundos);
            return new Resposta(r.statusCode(), r.body());
        });
    }

    ConsultasPublicasAdapter(String codigo, List<Consulta> consultas, Supplier<String> periodo, RegistroFonteStore store, ObjectMapper mapper, Buscador buscador) {
        this.codigo = codigo;
        this.consultas = List.copyOf(consultas);
        this.periodo = periodo;
        this.store = store;
        this.mapper = mapper;
        this.buscador = buscador;
    }

    @Override
    public String codigo() {
        return this.codigo;
    }

    @Override
    public boolean testarConexao() {
        try {
            this.coletar(this.consultas.get(0));
            return true;
        }
        catch (Exception e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    @Override
    public ResultadoSincronizacao sincronizar(ContextoIngestao contexto) throws Exception {
        ArrayNode envelope = this.mapper.createArrayNode();
        ArrayList<JsonNode> linhas = new ArrayList<JsonNode>();
        ArrayList<String> chaves = new ArrayList<String>();
        String primeiraOrigem = null;
        for (Consulta consulta : this.consultas) {
            Coletada c = this.coletar(consulta);
            if (primeiraOrigem == null) {
                primeiraOrigem = c.uri().toString();
            }
            envelope.addObject().put("consulta", consulta.rotulo()).put("url", c.uri().toString()).put("sha256", JsonPublicoAdapter.hash(c.corpo())).put("registros", c.linhas().size()).put("corpo", new String(c.corpo(), StandardCharsets.UTF_8));
            HashMap<String, Integer> ocorrencias = new HashMap<String, Integer>();
            for (JsonNode original : c.linhas()) {
                ObjectNode linha = (ObjectNode)original.deepCopy();
                linha.put("_consulta", consulta.rotulo());
                consulta.complementos().forEach(linha::put);
                ArrayNode partes = this.mapper.createArrayNode().add(this.codigo).add(consulta.rotulo());
                consulta.complementos().values().forEach(partes::add);
                for (String campo : consulta.identificadores()) {
                    partes.add(original.path(campo).asText());
                }
                String base = JsonPublicoAdapter.hash(this.mapper.writeValueAsBytes(partes));
                int n = ocorrencias.merge(base, 1, Integer::sum);
                if (n > 1) {
                    linha.put("_ocorrencia", n);
                    partes.add("#" + n);
                }
                linhas.add(linha);
                chaves.add(n > 1 ? JsonPublicoAdapter.hash(this.mapper.writeValueAsBytes(partes)) : base);
            }
        }
        byte[] original = this.mapper.writeValueAsBytes(envelope);
        String ano = this.periodo.get();
        long gravados = this.store.salvar(this.codigo, ano, contexto.execucao().getId(), primeiraOrigem, JsonPublicoAdapter.hash(original), original, linhas, chaves);
        return new ResultadoSincronizacao(linhas.size(), gravados, (long)linhas.size() - gravados, ano);
    }

    Coletada coletar(Consulta consulta) throws Exception {
        List<URI> candidatas = consulta.candidatas().get();
        for (URI uri : candidatas) {
            Resposta r = this.buscador.buscar(uri, consulta.segundos());
            if (r.status() == 204 || r.status() == 404) continue;
            if (r.status() != 200) {
                throw new IllegalStateException(consulta.rotulo() + ": origem retornou HTTP " + r.status());
            }
            List<JsonNode> linhas = this.validar(consulta, r.corpo());
            if (linhas.isEmpty()) continue;
            return new Coletada(uri, r.corpo(), linhas);
        }
        throw new IllegalStateException(consulta.rotulo() + ": nenhum dos " + candidatas.size() + " per\u00edodos consultados tem dados publicados. Nada foi gravado.");
    }

    List<JsonNode> validar(Consulta consulta, byte[] corpo) throws Exception {
        JsonNode raiz = this.mapper.readTree(corpo);
        JsonNode lista = consulta.lista().isEmpty() ? raiz : (raiz == null ? null : raiz.path(consulta.lista()));
        if (lista == null || !lista.isArray()) {
            throw new IllegalStateException(consulta.rotulo() + ": a origem n\u00e3o devolveu uma lista JSON");
        }
        ArrayList<JsonNode> linhas = new ArrayList<JsonNode>();
        for (JsonNode linha : lista) {
            if (!linha.isObject()) {
                throw new IllegalStateException(consulta.rotulo() + ": registro JSON incompat\u00edvel");
            }
            for (String campo : consulta.obrigatorios()) {
                if (linha.hasNonNull(campo) && !linha.get(campo).asText().isBlank()) continue;
                throw new IllegalStateException(consulta.rotulo() + ": campo obrigat\u00f3rio ausente: " + campo);
            }
            linhas.add(linha);
        }
        return linhas;
    }

    static interface Buscador {
        public Resposta buscar(URI var1, int var2) throws Exception;
    }

    public record Consulta(String rotulo, Supplier<List<URI>> candidatas, String lista, List<String> identificadores, List<String> obrigatorios, Map<String, String> complementos, int segundos) {
    }

    record Coletada(URI uri, byte[] corpo, List<JsonNode> linhas) {
    }

    record Resposta(int status, byte[] corpo) {
    }
}

