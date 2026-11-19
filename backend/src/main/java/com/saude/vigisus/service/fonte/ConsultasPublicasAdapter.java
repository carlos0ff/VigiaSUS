package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Supplier;

/**
 * Várias consultas JSON oficiais numa única execução de ingestão.
 *
 * <p>Existe porque algumas fontes não cabem numa só chamada: a base monetária
 * são cinco séries do SGS, o PIX são duas consultas da API Olinda, e na Olinda
 * o período mais recente publicado varia (o IFData sai trimestralmente, com
 * atraso). Cada consulta tem uma lista de endereços candidatos, do período mais
 * recente para o mais antigo; vale o primeiro que devolver dados.</p>
 *
 * <p>Como no {@link JsonPublicoAdapter}, nada é transformado: cada linha é
 * guardada como veio, acrescida só de rótulos (consulta, código e nome da série,
 * unidade). O original de cada resposta fica num envelope com o endereço e o
 * SHA-256 de cada uma, ligado à execução.</p>
 *
 * <p>Linhas com o mesmo identificador na mesma resposta (o PIX publica algumas
 * combinações de dimensões em duplicidade) não são somadas nem descartadas:
 * recebem um número de ocorrência na chave, para o dado continuar igual ao
 * publicado.</p>
 */
public class ConsultasPublicasAdapter implements FonteAdapter {

    private static final int LIMITE = 24_000_000;

    /**
     * Uma consulta da fonte.
     *
     * @param rotulo          nome curto da consulta, gravado em cada linha
     * @param candidatas      endereços a tentar, do período mais recente para o mais antigo
     * @param lista           campo que contém a lista ({@code "value"} na Olinda), ou vazio se a lista é a raiz
     * @param identificadores campos que identificam a linha dentro da consulta
     * @param obrigatorios    campos que toda linha precisa ter
     * @param complementos    rótulos acrescentados a cada linha (série, nome, unidade)
     * @param segundos        prazo da resposta; a Olinda chega a levar mais de um minuto
     */
    public record Consulta(String rotulo, Supplier<List<URI>> candidatas, String lista, List<String> identificadores,
                           List<String> obrigatorios, Map<String, String> complementos, int segundos) {
    }

    /** Resposta crua, para os testes não dependerem da rede. */
    record Resposta(int status, byte[] corpo) {
    }

    /** Busca de uma resposta; a padrão usa {@link HttpPublico}. */
    interface Buscador {
        Resposta buscar(URI uri, int segundos) throws Exception;
    }

    private final String codigo;
    private final List<Consulta> consultas;
    private final Supplier<String> periodo;
    private final RegistroFonteStore store;
    private final ObjectMapper mapper;
    private final Buscador buscador;

    public ConsultasPublicasAdapter(String codigo, List<Consulta> consultas, Supplier<String> periodo,
                                    RegistroFonteStore store, ObjectMapper mapper) {
        this(codigo, consultas, periodo, store, mapper, (uri, segundos) -> {
            var r = HttpPublico.get(uri, LIMITE, segundos);
            return new Resposta(r.statusCode(), r.body());
        });
    }

    ConsultasPublicasAdapter(String codigo, List<Consulta> consultas, Supplier<String> periodo,
                             RegistroFonteStore store, ObjectMapper mapper, Buscador buscador) {
        this.codigo = codigo;
        this.consultas = List.copyOf(consultas);
        this.periodo = periodo;
        this.store = store;
        this.mapper = mapper;
        this.buscador = buscador;
    }

    @Override
    public String codigo() {
        return codigo;
    }

    @Override
    public boolean testarConexao() {
        try {
            coletar(consultas.get(0));
            return true;
        } catch (Exception e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    @Override
    public ResultadoSincronizacao sincronizar(ContextoIngestao contexto) throws Exception {
        ArrayNode envelope = mapper.createArrayNode();
        List<JsonNode> linhas = new ArrayList<>();
        List<String> chaves = new ArrayList<>();
        String primeiraOrigem = null;
        for (Consulta consulta : consultas) {
            Coletada c = coletar(consulta);
            if (primeiraOrigem == null) primeiraOrigem = c.uri().toString();
            envelope.addObject()
                    .put("consulta", consulta.rotulo())
                    .put("url", c.uri().toString())
                    .put("sha256", JsonPublicoAdapter.hash(c.corpo()))
                    .put("registros", c.linhas().size())
                    .put("corpo", new String(c.corpo(), StandardCharsets.UTF_8));
            Map<String, Integer> ocorrencias = new HashMap<>();
            for (JsonNode original : c.linhas()) {
                ObjectNode linha = original.deepCopy();
                linha.put("_consulta", consulta.rotulo());
                consulta.complementos().forEach(linha::put);
                var partes = mapper.createArrayNode().add(codigo).add(consulta.rotulo());
                consulta.complementos().values().forEach(partes::add);
                for (String campo : consulta.identificadores()) partes.add(original.path(campo).asText());
                String base = JsonPublicoAdapter.hash(mapper.writeValueAsBytes(partes));
                int n = ocorrencias.merge(base, 1, Integer::sum);
                if (n > 1) {
                    linha.put("_ocorrencia", n);
                    partes.add("#" + n);
                }
                linhas.add(linha);
                chaves.add(n > 1 ? JsonPublicoAdapter.hash(mapper.writeValueAsBytes(partes)) : base);
            }
        }
        byte[] original = mapper.writeValueAsBytes(envelope);
        String ano = periodo.get();
        long gravados = store.salvar(codigo, ano, contexto.execucao().getId(), primeiraOrigem,
                JsonPublicoAdapter.hash(original), original, linhas, chaves);
        return new ResultadoSincronizacao(linhas.size(), gravados, linhas.size() - gravados, ano);
    }

    /** Resposta usada de uma consulta. */
    record Coletada(URI uri, byte[] corpo, List<JsonNode> linhas) {
    }

    /** Tenta os candidatos em ordem; vale o primeiro com dados. Erro de servidor interrompe. */
    Coletada coletar(Consulta consulta) throws Exception {
        List<URI> candidatas = consulta.candidatas().get();
        for (URI uri : candidatas) {
            Resposta r = buscador.buscar(uri, consulta.segundos());
            if (r.status() == 204 || r.status() == 404) continue;
            if (r.status() != 200) throw new IllegalStateException(consulta.rotulo() + ": origem retornou HTTP " + r.status());
            List<JsonNode> linhas = validar(consulta, r.corpo());
            if (!linhas.isEmpty()) return new Coletada(uri, r.corpo(), linhas);
        }
        throw new IllegalStateException(consulta.rotulo() + ": nenhum dos " + candidatas.size()
                + " períodos consultados tem dados publicados. Nada foi gravado.");
    }

    List<JsonNode> validar(Consulta consulta, byte[] corpo) throws Exception {
        JsonNode raiz = mapper.readTree(corpo);
        JsonNode lista = consulta.lista().isEmpty() ? raiz : raiz == null ? null : raiz.path(consulta.lista());
        if (lista == null || !lista.isArray()) {
            throw new IllegalStateException(consulta.rotulo() + ": a origem não devolveu uma lista JSON");
        }
        List<JsonNode> linhas = new ArrayList<>();
        for (JsonNode linha : lista) {
            if (!linha.isObject()) throw new IllegalStateException(consulta.rotulo() + ": registro JSON incompatível");
            for (String campo : consulta.obrigatorios()) {
                if (!linha.hasNonNull(campo) || linha.get(campo).asText().isBlank()) {
                    throw new IllegalStateException(consulta.rotulo() + ": campo obrigatório ausente: " + campo);
                }
            }
            linhas.add(linha);
        }
        return linhas;
    }
}
