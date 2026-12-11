package com.saude.vigisus.service.indicador;

import com.fasterxml.jackson.databind.JsonNode;
import com.saude.vigisus.client.ibge.IbgeClient;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.SituacaoValor;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import com.saude.vigisus.service.fonte.ContextoIngestao;
import com.saude.vigisus.service.fonte.FonteAdapter;
import com.saude.vigisus.service.fonte.ResultadoSincronizacao;
import com.saude.vigisus.service.indicador.CatalogoIndicadoresSeeder;
import com.saude.vigisus.service.indicador.GravadorValores;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class IndicadoresIbgeAdapter
implements FonteAdapter {
    private static final Logger log = LoggerFactory.getLogger(IndicadoresIbgeAdapter.class);
    public static final String CODIGO = "ibge-pib-municipal";
    private static final String PERIODOS = "-6";
    private static final String NIVEL_MUNICIPIO = "N6";
    private final IbgeClient client;
    private final IndicadorRepository indicadorRepository;
    private final GravadorValores gravador;
    private final LocalidadeRepository localidadeRepository;
    private final CatalogoIndicadoresSeeder catalogo;

    public IndicadoresIbgeAdapter(IbgeClient client, IndicadorRepository indicadorRepository, GravadorValores gravador, LocalidadeRepository localidadeRepository, CatalogoIndicadoresSeeder catalogo) {
        this.client = client;
        this.indicadorRepository = indicadorRepository;
        this.gravador = gravador;
        this.localidadeRepository = localidadeRepository;
        this.catalogo = catalogo;
    }

    @Override
    public String codigo() {
        return CODIGO;
    }

    @Override
    public boolean testarConexao() {
        return this.client.disponivel();
    }

    @Override
    public ResultadoSincronizacao sincronizar(ContextoIngestao contexto) {
        List<Indicador> indicadores = this.indicadorRepository.findAllByOrderByNomeAsc().stream().filter(i -> CODIGO.equals(i.getFonte().getCodigo())).toList();
        if (indicadores.isEmpty()) {
            throw new IllegalStateException("Nenhum indicador do cat\u00e1logo aponta para a fonte ibge-pib-municipal.");
        }
        HashMap<String, Indicador> porVariavel = new HashMap<String, Indicador>();
        String agregado = null;
        for (Indicador indicador : indicadores) {
            Map<String, String> parametros = this.parametros(indicador.getCodigo());
            String variavel = parametros.get("variavel");
            String agregadoIndicador = parametros.get("agregado");
            if (variavel == null || agregadoIndicador == null) {
                log.warn("Indicador {} ignorado: par\u00e2metro de origem incompleto ({}).", (Object)indicador.getCodigo(), (Object)parametros);
                continue;
            }
            if (agregado != null && !agregado.equals(agregadoIndicador)) {
                log.warn("Indicador {} ignorado: agregado {} difere de {} j\u00e1 em uso nesta fonte.", indicador.getCodigo(), agregadoIndicador, agregado);
                continue;
            }
            agregado = agregadoIndicador;
            porVariavel.put(variavel, indicador);
        }
        if (porVariavel.isEmpty()) {
            throw new IllegalStateException("Nenhum indicador da fonte ibge-pib-municipal declara agregado e vari\u00e1vel utiliz\u00e1veis.");
        }
        Map<Integer, Long> populacoes = this.populacoes();
        TreeSet<String> periodos = new TreeSet<String>();
        long lidos = 0L;
        long persistidos = 0L;
        long ignorados = 0L;
        for (Map.Entry entrada : porVariavel.entrySet()) {
            long inicioRede = System.nanoTime();
            JsonNode resposta = this.client.agregado(agregado, PERIODOS, (String)entrada.getKey(), NIVEL_MUNICIPIO);
            long msRede = (System.nanoTime() - inicioRede) / 1000000L;
            if (resposta == null || !resposta.isArray() || resposta.isEmpty()) {
                throw new IllegalStateException("A API de agregados do IBGE n\u00e3o retornou dados para o agregado " + agregado + ", vari\u00e1vel " + (String)entrada.getKey() + ".");
            }
            log.info("Indicador {}: resposta do IBGE em {} ms", (Object)((Indicador)entrada.getValue()).getCodigo(), (Object)msRede);
            for (JsonNode bloco : resposta) {
                Totais totais = this.gravar((Indicador)entrada.getValue(), bloco, populacoes, periodos, contexto);
                lidos += totais.lidos();
                persistidos += totais.persistidos();
                ignorados += totais.ignorados();
            }
        }
        String referencia = periodos.isEmpty() ? null : (String)periodos.first() + " a " + (String)periodos.last();
        return new ResultadoSincronizacao(lidos, persistidos, ignorados, referencia);
    }

    private Totais gravar(Indicador indicador, JsonNode bloco, Map<Integer, Long> populacoes, TreeSet<String> periodos, ContextoIngestao contexto) {
        ArrayList<GravadorValores.Linha> linhas = new ArrayList<GravadorValores.Linha>();
        long lidos = 0L;
        for (JsonNode resultado : bloco.path("resultados")) {
            for (JsonNode serie : resultado.path("series")) {
                int codigoLocalidade = serie.path("localidade").path("id").asInt();
                JsonNode valores = serie.path("serie");
                Iterator<String> campos = valores.fieldNames();
                while (campos.hasNext()) {
                    String periodo = campos.next();
                    BigDecimal numero = this.numero(valores.path(periodo).asText());
                    ++lidos;
                    if (numero == null) continue;
                    periodos.add(periodo);
                    linhas.add(new GravadorValores.Linha(codigoLocalidade, periodo, numero, indicador.isAdmitePerCapita() ? populacoes.get(codigoLocalidade) : null, SituacaoValor.CONSOLIDADO));
                }
            }
        }
        long inicioBanco = System.nanoTime();
        GravadorValores.Totais totais = this.gravador.gravar(indicador, linhas, contexto.execucao().getId(), true);
        long msBanco = (System.nanoTime() - inicioBanco) / 1000000L;
        log.info("Indicador {}: {} valores lidos, {} gravados, {} sem altera\u00e7\u00e3o, grava\u00e7\u00e3o em {} ms", indicador.getCodigo(), lidos, totais.gravados(), totais.ignorados(), msBanco);
        return new Totais(lidos, totais.gravados(), totais.ignorados());
    }

    private Map<Integer, Long> populacoes() {
        HashMap<Integer, Long> populacoes = new HashMap<Integer, Long>();
        for (Localidade localidade : this.localidadeRepository.findByTipoOrderByNomeAsc("MUNICIPIO")) {
            if (localidade.getPopulacao() == null) continue;
            populacoes.put(localidade.getCodigoIbge(), localidade.getPopulacao());
        }
        if (populacoes.isEmpty()) {
            log.warn("Base territorial sem popula\u00e7\u00e3o: valores ser\u00e3o gravados sem denominador. Sincronize a fonte ibge-localidades antes desta.");
        }
        return populacoes;
    }

    private Map<String, String> parametros(String codigoIndicador) {
        HashMap<String, String> parametros = new HashMap<String, String>();
        String bruto = this.catalogo.parametroOrigem(codigoIndicador);
        if (bruto == null || bruto.isBlank()) {
            return parametros;
        }
        for (String par : bruto.split(",")) {
            String[] partes = par.split("=", 2);
            if (partes.length != 2) continue;
            parametros.put(partes[0].trim(), partes[1].trim());
        }
        return parametros;
    }

    private BigDecimal numero(String texto) {
        if (texto == null) {
            return null;
        }
        String limpo = texto.trim();
        if (limpo.isEmpty() || limpo.equals("-") || limpo.equals("...") || limpo.equals("..")) {
            return null;
        }
        try {
            return new BigDecimal(limpo);
        }
        catch (NumberFormatException e) {
            return null;
        }
    }

    private record Totais(long lidos, long persistidos, long ignorados) {
    }
}

