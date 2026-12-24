package com.saude.vigisus.service.indicador;

import com.saude.vigisus.api.dto.indicador.ConsultaResponse;
import com.saude.vigisus.api.dto.indicador.IndicadorResponse;
import com.saude.vigisus.api.dto.indicador.SerieResponse;
import com.saude.vigisus.api.dto.indicador.ValorResponse;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.ValorIndicador;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import com.saude.vigisus.repository.indicador.ValorIndicadorRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Consultas do Explorador de Dados sobre os valores de indicadores.
 *
 * <p>Resolve os filtros territoriais e temporais no banco, resolve os nomes das
 * localidades em um único acesso e devolve sempre, junto do resultado, a
 * procedência: fonte, órgão, período coberto, data da última atualização e
 * metodologia de cálculo.</p>
 */
@Service
public class ExploradorService {

    /** Teto de itens por página, para que um filtro largo não derrube o servidor. */
    private static final int TAMANHO_MAXIMO_PAGINA = 500;

    private final IndicadorRepository indicadorRepository;
    private final ValorIndicadorRepository valorRepository;
    private final LocalidadeRepository localidadeRepository;

    /**
     * @param indicadorRepository  definições de indicadores
     * @param valorRepository      valores agregados
     * @param localidadeRepository base territorial
     */
    public ExploradorService(IndicadorRepository indicadorRepository,
                             ValorIndicadorRepository valorRepository,
                             LocalidadeRepository localidadeRepository) {
        this.indicadorRepository = indicadorRepository;
        this.valorRepository = valorRepository;
        this.localidadeRepository = localidadeRepository;
    }

    /**
     * @return todos os indicadores com a cobertura efetivamente importada
     */
    @Transactional(readOnly = true)
    public List<IndicadorResponse> listar() {
        return indicadorRepository.findAllByOrderByNomeAsc().stream()
                .map(this::comCobertura)
                .toList();
    }

    /**
     * @param codigo código do indicador
     * @return o indicador com sua cobertura, ou vazio se não existir
     */
    @Transactional(readOnly = true)
    public Optional<IndicadorResponse> detalhar(String codigo) {
        return indicadorRepository.findByCodigo(codigo).map(this::comCobertura);
    }

    /**
     * Consulta paginada de valores com filtros combináveis.
     *
     * @param codigo          código do indicador
     * @param uf              sigla da unidade federativa, ou nulo
     * @param codigoMunicipio código IBGE do município, ou nulo
     * @param periodoInicio   período inicial inclusivo, ou nulo
     * @param periodoFim      período final inclusivo, ou nulo
     * @param pagina          índice da página, começando em zero
     * @param tamanho         itens por página, limitado a {@value #TAMANHO_MAXIMO_PAGINA}
     * @return a página de resultados, ou vazio se o indicador não existir
     */
    @Transactional(readOnly = true)
    public Optional<ConsultaResponse> consultar(String codigo, String uf, Integer codigoMunicipio,
                                                String periodoInicio, String periodoFim,
                                                int pagina, int tamanho) {

        Optional<Indicador> encontrado = indicadorRepository.findByCodigo(codigo);
        if (encontrado.isEmpty()) return Optional.empty();

        Indicador indicador = encontrado.get();
        String siglaUf = normalizarUf(uf);

        Page<ValorIndicador> pagina1 = valorRepository.buscar(
                indicador,
                siglaUf,
                codigoMunicipio,
                vazioParaNulo(periodoInicio),
                vazioParaNulo(periodoFim),
                PageRequest.of(
                        Math.max(pagina, 0),
                        Math.min(Math.max(tamanho, 1), TAMANHO_MAXIMO_PAGINA),
                        Sort.by(Sort.Order.desc("periodo"), Sort.Order.desc("valor"))));

        Map<Integer, Localidade> localidades = localidadesDe(pagina1.getContent());

        List<ValorResponse> valores = pagina1.getContent().stream()
                .map(v -> ValorResponse.de(v, localidades.get(v.getCodigoLocalidade()), indicador.getFatorEfetivo()))
                .toList();

        return Optional.of(new ConsultaResponse(
                comCobertura(indicador),
                new ConsultaResponse.FiltrosAplicados(
                        siglaUf, codigoMunicipio,
                        vazioParaNulo(periodoInicio), vazioParaNulo(periodoFim),
                        Instant.now()),
                pagina1.getNumber(),
                pagina1.getSize(),
                pagina1.getTotalElements(),
                pagina1.getTotalPages(),
                valores));
    }

    /**
     * Série temporal completa de uma localidade.
     *
     * @param codigo           código do indicador
     * @param codigoLocalidade código IBGE da localidade
     * @return a série em ordem cronológica, ou vazio se o indicador não existir
     */
    @Transactional(readOnly = true)
    public Optional<SerieResponse> serie(String codigo, Integer codigoLocalidade) {
        Optional<Indicador> encontrado = indicadorRepository.findByCodigo(codigo);
        if (encontrado.isEmpty()) return Optional.empty();

        Indicador indicador = encontrado.get();
        Localidade localidade = localidadeRepository.findById(codigoLocalidade).orElse(null);

        List<SerieResponse.Ponto> pontos = valorRepository
                .findByIndicadorAndCodigoLocalidadeOrderByPeriodoAsc(indicador, codigoLocalidade)
                .stream()
                .map(v -> {
                    ValorResponse projecao = ValorResponse.de(v, localidade, indicador.getFatorEfetivo());
                    return new SerieResponse.Ponto(
                            projecao.periodo(),
                            projecao.valor(),
                            projecao.valorPorHabitante(),
                            projecao.situacao());
                })
                .toList();

        return Optional.of(new SerieResponse(
                comCobertura(indicador),
                codigoLocalidade,
                localidade != null ? localidade.getNome() : String.valueOf(codigoLocalidade),
                localidade != null ? localidade.getSiglaUf() : null,
                pontos));
    }

    /** Acrescenta à definição a cobertura medida sobre os valores já gravados. */
    private IndicadorResponse comCobertura(Indicador indicador) {
        List<String> periodos = valorRepository.periodosDisponiveis(indicador);
        String ultimo = periodos.isEmpty() ? null : periodos.get(periodos.size() - 1);

        return IndicadorResponse.de(
                indicador,
                valorRepository.countByIndicador(indicador),
                valorRepository.contarLocalidades(indicador),
                periodos,
                ultimo != null ? valorRepository.somaNoPeriodo(indicador, ultimo) : null,
                ultimo != null && valorRepository.existsByIndicadorAndPeriodoAndSituacao(
                        indicador, ultimo, com.saude.vigisus.domain.indicador.SituacaoValor.PRELIMINAR));
    }

    /**
     * Resolve os nomes das localidades de uma página em um só acesso ao banco,
     * em vez de uma consulta por linha.
     */
    private Map<Integer, Localidade> localidadesDe(List<ValorIndicador> valores) {
        List<Integer> codigos = valores.stream()
                .map(ValorIndicador::getCodigoLocalidade)
                .distinct()
                .toList();

        return localidadeRepository.findAllById(codigos).stream()
                .collect(Collectors.toMap(Localidade::getCodigoIbge, Function.identity()));
    }

    private String normalizarUf(String uf) {
        if (uf == null || uf.isBlank()) return null;
        return uf.trim().toUpperCase();
    }

    private String vazioParaNulo(String valor) {
        if (valor == null) return null;
        String limpo = valor.trim();
        return limpo.isEmpty() ? null : limpo;
    }
}
