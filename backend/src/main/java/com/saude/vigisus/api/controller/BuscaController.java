package com.saude.vigisus.api.controller;

import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import java.text.Normalizer;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(value={"/api/busca"})
public class BuscaController {
    private static final int LIMITE_POR_GRUPO = 8;
    private static final int TAMANHO_MINIMO = 2;
    private final LocalidadeRepository localidadeRepository;
    private final FonteDadosRepository fonteRepository;
    private final IndicadorRepository indicadorRepository;

    public BuscaController(LocalidadeRepository localidadeRepository, FonteDadosRepository fonteRepository, IndicadorRepository indicadorRepository) {
        this.localidadeRepository = localidadeRepository;
        this.fonteRepository = fonteRepository;
        this.indicadorRepository = indicadorRepository;
    }

    @GetMapping
    @Transactional(readOnly=true)
    public Resultado buscar(@RequestParam(defaultValue="") String q) {
        String termo = BuscaController.normalizar(q);
        if (termo.length() < 2) {
            return new Resultado(q, List.of(), List.of(), List.of());
        }
        List<MunicipioEncontrado> municipios = this.filtrar(this.localidadeRepository.findByTipoOrderByNomeAsc("MUNICIPIO"), Localidade::getNome, termo).stream().sorted(Comparator.comparing((Localidade l) -> !BuscaController.normalizar(l.getNome()).startsWith(termo)).thenComparing(l -> -(l.getPopulacao() != null ? l.getPopulacao() : 0L))).limit(8L).map(l -> new MunicipioEncontrado(l.getCodigoIbge(), l.getNome(), l.getSiglaUf(), l.getPopulacao(), l.getAnoPopulacao())).toList();
        List<FonteEncontrada> fontes = this.filtrar(this.fonteRepository.findAllByOrderByCategoriaAscNomeAsc(), f -> f.getNome() + " " + f.getOrgao() + " " + (f.getDescricao() != null ? f.getDescricao() : ""), termo).stream().limit(8L).map(f -> new FonteEncontrada(f.getCodigo(), f.getNome(), f.getOrgao(), f.getStatus().name(), f.getStatus().getRotulo())).toList();
        List<IndicadorEncontrado> indicadores = this.filtrar(this.indicadorRepository.findAllByOrderByNomeAsc(), i -> i.getNome() + " " + (i.getDescricao() != null ? i.getDescricao() : ""), termo).stream().limit(8L).map(i -> new IndicadorEncontrado(i.getCodigo(), i.getNome(), i.getFonte().getNome())).toList();
        return new Resultado(q, municipios, fontes, indicadores);
    }

    private <T> List<T> filtrar(List<T> itens, Function<T, String> texto, String termo) {
        return itens.stream().filter(item -> BuscaController.normalizar((String)texto.apply(item)).contains(termo)).toList();
    }

    static String normalizar(String texto) {
        if (texto == null) {
            return "";
        }
        return Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase().trim();
    }

    public record Resultado(String termo, List<MunicipioEncontrado> municipios, List<FonteEncontrada> fontes, List<IndicadorEncontrado> indicadores) {
    }

    public record IndicadorEncontrado(String codigo, String nome, String fonteNome) {
    }

    public record FonteEncontrada(String codigo, String nome, String orgao, String status, String statusRotulo) {
    }

    public record MunicipioEncontrado(Integer codigoIbge, String nome, String siglaUf, Long populacao, Integer anoPopulacao) {
    }
}

