package com.saude.vigisus.service.indicador;

import com.saude.vigisus.api.dto.indicador.ConsultaResponse;
import com.saude.vigisus.api.dto.indicador.IndicadorResponse;
import com.saude.vigisus.api.dto.indicador.SerieResponse;
import com.saude.vigisus.api.dto.indicador.ValorResponse;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.SituacaoValor;
import com.saude.vigisus.domain.indicador.ValorIndicador;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import com.saude.vigisus.repository.indicador.ValorIndicadorRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExploradorService {
    private static final int TAMANHO_MAXIMO_PAGINA = 500;
    private final IndicadorRepository indicadorRepository;
    private final ValorIndicadorRepository valorRepository;
    private final LocalidadeRepository localidadeRepository;

    public ExploradorService(IndicadorRepository indicadorRepository, ValorIndicadorRepository valorRepository, LocalidadeRepository localidadeRepository) {
        this.indicadorRepository = indicadorRepository;
        this.valorRepository = valorRepository;
        this.localidadeRepository = localidadeRepository;
    }

    @Transactional(readOnly=true)
    public List<IndicadorResponse> listar() {
        return this.indicadorRepository.findAllByOrderByNomeAsc().stream().map(this::comCobertura).toList();
    }

    @Transactional(readOnly=true)
    public Optional<IndicadorResponse> detalhar(String codigo) {
        return this.indicadorRepository.findByCodigo(codigo).map(this::comCobertura);
    }

    @Transactional(readOnly=true)
    public Optional<ConsultaResponse> consultar(String codigo, String uf, Integer codigoMunicipio, String periodoInicio, String periodoFim, int pagina, int tamanho) {
        Optional<Indicador> encontrado = this.indicadorRepository.findByCodigo(codigo);
        if (encontrado.isEmpty()) {
            return Optional.empty();
        }
        Indicador indicador = encontrado.get();
        String siglaUf = this.normalizarUf(uf);
        Page<ValorIndicador> pagina1 = this.valorRepository.buscar(indicador, siglaUf, codigoMunicipio, this.vazioParaNulo(periodoInicio), this.vazioParaNulo(periodoFim), PageRequest.of(Math.max(pagina, 0), Math.min(Math.max(tamanho, 1), 500), Sort.by(Sort.Order.desc("periodo"), Sort.Order.desc("valor"))));
        Map<Integer, Localidade> localidades = this.localidadesDe(pagina1.getContent());
        List<ValorResponse> valores = pagina1.getContent().stream().map(v -> ValorResponse.de(v, (Localidade)localidades.get(v.getCodigoLocalidade()), indicador.getFatorEfetivo())).toList();
        return Optional.of(new ConsultaResponse(this.comCobertura(indicador), new ConsultaResponse.FiltrosAplicados(siglaUf, codigoMunicipio, this.vazioParaNulo(periodoInicio), this.vazioParaNulo(periodoFim), Instant.now()), pagina1.getNumber(), pagina1.getSize(), pagina1.getTotalElements(), pagina1.getTotalPages(), valores));
    }

    @Transactional(readOnly=true)
    public Optional<SerieResponse> serie(String codigo, Integer codigoLocalidade) {
        Optional<Indicador> encontrado = this.indicadorRepository.findByCodigo(codigo);
        if (encontrado.isEmpty()) {
            return Optional.empty();
        }
        Indicador indicador = encontrado.get();
        Localidade localidade = this.localidadeRepository.findById(codigoLocalidade).orElse(null);
        List<SerieResponse.Ponto> pontos = this.valorRepository.findByIndicadorAndCodigoLocalidadeOrderByPeriodoAsc(indicador, codigoLocalidade).stream().map(v -> {
            ValorResponse projecao = ValorResponse.de(v, localidade, indicador.getFatorEfetivo());
            return new SerieResponse.Ponto(projecao.periodo(), projecao.valor(), projecao.valorPorHabitante(), projecao.situacao());
        }).toList();
        return Optional.of(new SerieResponse(this.comCobertura(indicador), codigoLocalidade, localidade != null ? localidade.getNome() : String.valueOf(codigoLocalidade), localidade != null ? localidade.getSiglaUf() : null, pontos));
    }

    private IndicadorResponse comCobertura(Indicador indicador) {
        List<String> periodos = this.valorRepository.periodosDisponiveis(indicador);
        String ultimo = periodos.isEmpty() ? null : periodos.get(periodos.size() - 1);
        return IndicadorResponse.de(indicador, this.valorRepository.countByIndicador(indicador), this.valorRepository.contarLocalidades(indicador), periodos, ultimo != null ? this.valorRepository.somaNoPeriodo(indicador, ultimo) : null, ultimo != null && this.valorRepository.existsByIndicadorAndPeriodoAndSituacao(indicador, ultimo, SituacaoValor.PRELIMINAR));
    }

    private Map<Integer, Localidade> localidadesDe(List<ValorIndicador> valores) {
        List<Integer> codigos = valores.stream().map(ValorIndicador::getCodigoLocalidade).distinct().toList();
        return this.localidadeRepository.findAllById(codigos).stream().collect(Collectors.toMap(Localidade::getCodigoIbge, Function.identity()));
    }

    private String normalizarUf(String uf) {
        if (uf == null || uf.isBlank()) {
            return null;
        }
        return uf.trim().toUpperCase();
    }

    private String vazioParaNulo(String valor) {
        if (valor == null) {
            return null;
        }
        String limpo = valor.trim();
        return limpo.isEmpty() ? null : limpo;
    }
}

