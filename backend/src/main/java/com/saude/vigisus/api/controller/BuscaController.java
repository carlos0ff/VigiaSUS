package com.saude.vigisus.api.controller;

import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/**
 * Busca textual sobre o que a plataforma realmente tem: municípios da base
 * territorial, fontes do catálogo e indicadores.
 *
 * <p>Substitui uma tela que exibia resultados fixos no código. Aqui todo item
 * devolvido existe no banco, e a ausência de resultado é dita como tal.</p>
 *
 * <p>A comparação ignora acento e caixa: quem digita "sao paulo" procura
 * "São Paulo". Os 5.570 municípios cabem em memória com folga, então a
 * normalização é feita aqui em vez de exigir a extensão {@code unaccent} no
 * banco.</p>
 */
@RestController
@RequestMapping("/api/busca")
public class BuscaController {

    private static final int LIMITE_POR_GRUPO = 8;
    private static final int TAMANHO_MINIMO = 2;

    private final LocalidadeRepository localidadeRepository;
    private final FonteDadosRepository fonteRepository;
    private final IndicadorRepository indicadorRepository;

    /**
     * @param localidadeRepository base territorial
     * @param fonteRepository      catálogo de fontes
     * @param indicadorRepository  catálogo de indicadores
     */
    public BuscaController(LocalidadeRepository localidadeRepository,
                           FonteDadosRepository fonteRepository,
                           IndicadorRepository indicadorRepository) {
        this.localidadeRepository = localidadeRepository;
        this.fonteRepository = fonteRepository;
        this.indicadorRepository = indicadorRepository;
    }

    /**
     * Busca em municípios, fontes e indicadores.
     *
     * @param q termo, com ao menos dois caracteres
     * @return resultados agrupados, no máximo oito por grupo
     */
    @GetMapping
    @Transactional(readOnly = true)
    public Resultado buscar(@RequestParam(defaultValue = "") String q) 
    {
        String termo = normalizar(q);

        if (termo.length() < TAMANHO_MINIMO) {
            return new Resultado(q, List.of(), List.of(), List.of());
        }

        List<MunicipioEncontrado> municipios = filtrar(
                localidadeRepository.findByTipoOrderByNomeAsc("MUNICIPIO"),

                Localidade::getNome, termo).stream()
                // Entre homônimos, o mais populoso primeiro: é o mais provável.
                .sorted(Comparator.comparing((Localidade l) -> !normalizar(l.getNome()).startsWith(termo))
                        .thenComparing(l -> -(l.getPopulacao() != null ? l.getPopulacao() : 0L)))
                .limit(LIMITE_POR_GRUPO)
                .map(l -> new MunicipioEncontrado(l.getCodigoIbge(), l.getNome(), l.getSiglaUf(),
                        l.getPopulacao(), l.getAnoPopulacao())).toList();

        List<FonteEncontrada> fontes = filtrar(fonteRepository.findAllByOrderByCategoriaAscNomeAsc(),
                f -> f.getNome() + " " + f.getOrgao() + " " + (f.getDescricao() != null ? f.getDescricao() : ""),
                termo).stream()
                .limit(LIMITE_POR_GRUPO)
                .map(f -> new FonteEncontrada(f.getCodigo(), f.getNome(), f.getOrgao(),
                        f.getStatus().name(), f.getStatus().getRotulo()))
                .toList();

        List<IndicadorEncontrado> indicadores = filtrar(indicadorRepository.findAllByOrderByNomeAsc(),
                i -> i.getNome() + " " + (i.getDescricao() != null ? i.getDescricao() : ""),
                termo).stream()
                .limit(LIMITE_POR_GRUPO)
                .map(i -> new IndicadorEncontrado(i.getCodigo(), i.getNome(), i.getFonte().getNome()))
                .toList();

        return new Resultado(q, municipios, fontes, indicadores);
    }

    private <T> List<T> filtrar(List<T> itens, Function<T, String> texto, String termo) {
        return itens.stream()
                .filter(item -> normalizar(texto.apply(item)).contains(termo))
                .toList();
    }

    /**
     *  Remove acentos e caixa, para "São Paulo" e "sao paulo" casarem. 
     *  @param texto 
    */
    static String normalizar(String texto) 
    {
        if (texto == null) return "";
        return Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase()
                .trim();
    }

    /**
     * Resultados agrupados.
     *
     * @param termo       termo pesquisado, como recebido
     * @param municipios  municípios da base territorial
     * @param fontes      fontes do catálogo
     * @param indicadores indicadores do catálogo
     */
    public record Resultado(String termo,
                            List<MunicipioEncontrado> municipios,
                            List<FonteEncontrada> fontes,
                            List<IndicadorEncontrado> indicadores) {
    }

    /**
     * @param codigoIbge   código IBGE de 7 dígitos
     * @param nome         nome do município
     * @param siglaUf      unidade federativa
     * @param populacao    população estimada, quando importada
     * @param anoPopulacao ano da estimativa
     */
    public record MunicipioEncontrado(Integer codigoIbge, String nome, String siglaUf,
                                      Long populacao, Integer anoPopulacao) {
    }

    /**
     * @param codigo       código da fonte
     * @param nome         nome da fonte
     * @param orgao        órgão responsável
     * @param status       chave do status de integração
     * @param statusRotulo nome legível do status
     */
    public record FonteEncontrada(String codigo, String nome, String orgao,
                                  String status, String statusRotulo) {
    }

    /**
     * @param codigo    código do indicador
     * @param nome      nome do indicador
     * @param fonteNome base de origem
     */
    public record IndicadorEncontrado(String codigo, String nome, String fonteNome) 
    {
        
    }
}
