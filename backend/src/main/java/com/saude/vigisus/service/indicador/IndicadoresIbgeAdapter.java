package com.saude.vigisus.service.indicador;

import com.fasterxml.jackson.databind.JsonNode;
import com.saude.vigisus.client.ibge.IbgeClient;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.SituacaoValor;
import com.saude.vigisus.domain.indicador.ValorIndicador;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import com.saude.vigisus.repository.indicador.ValorIndicadorRepository;
import com.saude.vigisus.service.fonte.ContextoIngestao;
import com.saude.vigisus.service.fonte.FonteAdapter;
import com.saude.vigisus.service.fonte.ResultadoSincronizacao;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Ingestão das séries municipais do IBGE publicadas na API de agregados.
 *
 * <p>Atende a fonte {@code ibge-pib-municipal} e importa todos os indicadores
 * do catálogo que apontam para ela, com uma requisição por variável. Embora a
 * API aceite várias variáveis na mesma chamada, pedir duas séries municipais de
 * seis anos ultrapassa o limite de volume do servidor do IBGE e devolve
 * {@code 500} — o que falharia a execução inteira.</p>
 *
 * <p>A ingestão é idempotente pela restrição única de indicador, localidade e
 * período: os valores já gravados são carregados antes da escrita, atualizados
 * quando o IBGE revisou o número e contabilizados como ignorados quando não
 * mudaram.</p>
 *
 * <p>Períodos sem apuração aparecem no retorno do IBGE como {@code "-"} ou
 * {@code "..."}. Essas células são descartadas em vez de gravadas como zero:
 * ausência de medida não é medida igual a zero, e tratá-las assim deformaria
 * qualquer série e qualquer média.</p>
 */
@Component
public class IndicadoresIbgeAdapter implements FonteAdapter {

    private static final Logger log = LoggerFactory.getLogger(IndicadoresIbgeAdapter.class);

    /** Código da fonte correspondente no catálogo {@code catalogo/fontes.csv}. */
    public static final String CODIGO = "ibge-pib-municipal";

    /** Últimos períodos buscados a cada execução. */
    private static final String PERIODOS = "-6";

    /** Nível territorial de municípios na API de agregados. */
    private static final String NIVEL_MUNICIPIO = "N6";

    private final IbgeClient client;
    private final IndicadorRepository indicadorRepository;
    private final ValorIndicadorRepository valorRepository;
    private final LocalidadeRepository localidadeRepository;
    private final CatalogoIndicadoresSeeder catalogo;

    /**
     * @param client               cliente HTTP do IBGE
     * @param indicadorRepository  definições de indicadores
     * @param valorRepository      valores agregados
     * @param localidadeRepository localidades, usadas como denominador populacional
     * @param catalogo             catálogo que declara o agregado e a variável de cada indicador
     */
    public IndicadoresIbgeAdapter(IbgeClient client,
                                  IndicadorRepository indicadorRepository,
                                  ValorIndicadorRepository valorRepository,
                                  LocalidadeRepository localidadeRepository,
                                  CatalogoIndicadoresSeeder catalogo) {
        this.client = client;
        this.indicadorRepository = indicadorRepository;
        this.valorRepository = valorRepository;
        this.localidadeRepository = localidadeRepository;
        this.catalogo = catalogo;
    }

    @Override
    public String codigo() {
        return CODIGO;
    }

    @Override
    public boolean testarConexao() {
        return client.disponivel();
    }

    @Override
    public ResultadoSincronizacao sincronizar(ContextoIngestao contexto) {
        List<Indicador> indicadores = indicadorRepository.findAllByOrderByNomeAsc().stream()
                .filter(i -> CODIGO.equals(i.getFonte().getCodigo()))
                .toList();

        if (indicadores.isEmpty()) {
            throw new IllegalStateException(
                    "Nenhum indicador do catálogo aponta para a fonte " + CODIGO + ".");
        }

        // Um indicador por variável do agregado; a chamada pede todas de uma vez.
        Map<String, Indicador> porVariavel = new HashMap<>();
        String agregado = null;

        for (Indicador indicador : indicadores) {
            Map<String, String> parametros = parametros(indicador.getCodigo());
            String variavel = parametros.get("variavel");
            String agregadoIndicador = parametros.get("agregado");

            if (variavel == null || agregadoIndicador == null) {
                log.warn("Indicador {} ignorado: parâmetro de origem incompleto ({}).",
                        indicador.getCodigo(), parametros);
                continue;
            }
            if (agregado != null && !agregado.equals(agregadoIndicador)) {
                log.warn("Indicador {} ignorado: agregado {} difere de {} já em uso nesta fonte.",
                        indicador.getCodigo(), agregadoIndicador, agregado);
                continue;
            }
            agregado = agregadoIndicador;
            porVariavel.put(variavel, indicador);
        }

        if (porVariavel.isEmpty()) {
            throw new IllegalStateException(
                    "Nenhum indicador da fonte " + CODIGO + " declara agregado e variável utilizáveis.");
        }

        Map<Integer, Long> populacoes = populacoes();
        TreeSet<String> periodos = new TreeSet<>();
        long lidos = 0;
        long persistidos = 0;
        long ignorados = 0;

        for (Map.Entry<String, Indicador> entrada : porVariavel.entrySet()) {
            JsonNode resposta = client.agregado(
                    agregado, PERIODOS, entrada.getKey(), NIVEL_MUNICIPIO);

            if (resposta == null || !resposta.isArray() || resposta.isEmpty()) {
                throw new IllegalStateException(
                        "A API de agregados do IBGE não retornou dados para o agregado "
                                + agregado + ", variável " + entrada.getKey() + ".");
            }

            for (JsonNode bloco : resposta) {
                Totais totais = gravar(entrada.getValue(), bloco, populacoes, periodos, contexto);
                lidos += totais.lidos();
                persistidos += totais.persistidos();
                ignorados += totais.ignorados();
            }
        }

        String referencia = periodos.isEmpty() ? null
                : periodos.first() + " a " + periodos.last();

        return new ResultadoSincronizacao(lidos, persistidos, ignorados, referencia);
    }

    /** Totais parciais de uma variável, somados ao resultado da execução. */
    private record Totais(long lidos, long persistidos, long ignorados) {
    }

    /**
     * Converte um bloco de variável da resposta do IBGE em valores persistidos.
     *
     * <p>Carrega de uma vez os valores já existentes do indicador: decidir entre
     * inserir e atualizar com uma consulta por célula geraria dezenas de
     * milhares de idas ao banco em cada execução.</p>
     */
    private Totais gravar(Indicador indicador, JsonNode bloco, Map<Integer, Long> populacoes,
                          TreeSet<String> periodos, ContextoIngestao contexto) {

        Map<String, ValorIndicador> existentes = new HashMap<>();
        for (ValorIndicador valor : valorRepository.findByIndicador(indicador)) {
            existentes.put(chave(valor.getCodigoLocalidade(), valor.getPeriodo()), valor);
        }

        List<ValorIndicador> paraSalvar = new ArrayList<>();
        long lidos = 0;
        long ignorados = 0;

        for (JsonNode resultado : bloco.path("resultados")) {
            for (JsonNode serie : resultado.path("series")) {
                int codigoLocalidade = serie.path("localidade").path("id").asInt();
                JsonNode valores = serie.path("serie");

                Iterator<String> campos = valores.fieldNames();
                while (campos.hasNext()) {
                    String periodo = campos.next();
                    BigDecimal numero = numero(valores.path(periodo).asText());
                    lidos++;

                    if (numero == null) continue;
                    periodos.add(periodo);

                    ValorIndicador existente = existentes.get(chave(codigoLocalidade, periodo));

                    if (existente != null) {
                        if (existente.getValor().compareTo(numero) == 0) {
                            ignorados++;
                            continue;
                        }
                        existente.setValor(numero);
                        existente.setDenominadorPopulacional(
                                indicador.isAdmitePerCapita() ? populacoes.get(codigoLocalidade) : null);
                        existente.setSituacao(SituacaoValor.REVISADO);
                        existente.setSincronizacao(contexto.execucao());
                        existente.setAtualizadoEm(Instant.now());
                        paraSalvar.add(existente);
                    } else {
                        paraSalvar.add(ValorIndicador.builder()
                                .indicador(indicador)
                                .codigoLocalidade(codigoLocalidade)
                                .periodo(periodo)
                                .valor(numero)
                                .denominadorPopulacional(
                                        indicador.isAdmitePerCapita() ? populacoes.get(codigoLocalidade) : null)
                                .situacao(SituacaoValor.CONSOLIDADO)
                                .sincronizacao(contexto.execucao())
                                .atualizadoEm(Instant.now())
                                .build());
                    }
                }
            }
        }

        valorRepository.saveAll(paraSalvar);
        log.info("Indicador {}: {} valores lidos, {} gravados, {} sem alteração",
                indicador.getCodigo(), lidos, paraSalvar.size(), ignorados);

        return new Totais(lidos, paraSalvar.size(), ignorados);
    }

    /** População por código IBGE, usada como denominador dos indicadores per capita. */
    private Map<Integer, Long> populacoes() {
        Map<Integer, Long> populacoes = new HashMap<>();
        for (Localidade localidade : localidadeRepository.findByTipoOrderByNomeAsc("MUNICIPIO")) {
            if (localidade.getPopulacao() != null) {
                populacoes.put(localidade.getCodigoIbge(), localidade.getPopulacao());
            }
        }
        if (populacoes.isEmpty()) {
            log.warn("Base territorial sem população: valores serão gravados sem denominador. "
                    + "Sincronize a fonte ibge-localidades antes desta.");
        }
        return populacoes;
    }

    /** Lê {@code agregado=5938,variavel=37} como mapa. */
    private Map<String, String> parametros(String codigoIndicador) {
        Map<String, String> parametros = new HashMap<>();
        String bruto = catalogo.parametroOrigem(codigoIndicador);
        if (bruto == null || bruto.isBlank()) return parametros;

        for (String par : bruto.split(",")) {
            String[] partes = par.split("=", 2);
            if (partes.length == 2) {
                parametros.put(partes[0].trim(), partes[1].trim());
            }
        }
        return parametros;
    }

    /**
     * Converte o texto do IBGE em número.
     *
     * @param texto célula da série
     * @return o número, ou {@code null} quando a célula indica ausência de apuração
     */
    private BigDecimal numero(String texto) {
        if (texto == null) return null;
        String limpo = texto.trim();
        if (limpo.isEmpty() || limpo.equals("-") || limpo.equals("...") || limpo.equals("..")) {
            return null;
        }
        try {
            return new BigDecimal(limpo);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String chave(Integer codigoLocalidade, String periodo) {
        return codigoLocalidade + "|" + periodo;
    }
}
