package com.saude.vigisus.service.relatorio;

import com.saude.vigisus.api.dto.indicador.ValorResponse;
import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.fonte.StatusFonte;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.SituacaoValor;
import com.saude.vigisus.domain.indicador.ValorIndicador;
import com.saude.vigisus.domain.relatorio.Relatorio;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.ValorIndicadorRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MontadorRelatorio {
    public static final int MAX_LINHAS = 50000;
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy '\u00e0s' HH:mm").withZone(ZoneId.of("America/Sao_Paulo"));
    private final ValorIndicadorRepository valorRepository;
    private final LocalidadeRepository localidadeRepository;

    public MontadorRelatorio(ValorIndicadorRepository valorRepository, LocalidadeRepository localidadeRepository) {
        this.valorRepository = valorRepository;
        this.localidadeRepository = localidadeRepository;
    }

    @Transactional(readOnly=true)
    public RelatorioGerado montar(Relatorio relatorio) {
        Indicador indicador = relatorio.getIndicador();
        FonteDados fonte = indicador.getFonte();
        boolean perCapita = relatorio.isUsarPerCapita() && indicador.isAdmitePerCapita();
        Page<ValorIndicador> pagina = this.valorRepository.buscar(indicador, relatorio.getSiglaUf(), relatorio.getCodigoMunicipio(), relatorio.getPeriodoInicio(), relatorio.getPeriodoFim(), PageRequest.of(0, 50000, Sort.by(Sort.Order.desc("periodo"), Sort.Order.desc("valor"))));
        List<ValorIndicador> valores = pagina.getContent();
        Map<Integer, Localidade> localidades = this.localidadesDe(valores);
        List<ValorResponse> linhas = valores.stream().map(v -> ValorResponse.de(v, (Localidade)localidades.get(v.getCodigoLocalidade()), indicador.getFatorEfetivo())).toList();
        String unidade = perCapita ? indicador.getUnidadePerCapita() : indicador.getUnidade();
        return new RelatorioGerado(relatorio.getCodigo(), relatorio.getTitulo(), relatorio.getDescricao(), this.procedencia(indicador, fonte), this.recorte(relatorio, perCapita), this.estatisticas(linhas, perCapita), this.limitacoes(relatorio, indicador, fonte, valores, perCapita, pagina.getTotalElements()), relatorio.getObservacoes(), unidade, perCapita, Instant.now(), linhas, pagina.getTotalElements() > (long)linhas.size(), pagina.getTotalElements());
    }

    public static BigDecimal valorApresentado(ValorResponse linha, boolean perCapita) {
        return perCapita ? linha.valorPorHabitante() : linha.valor();
    }

    private RelatorioGerado.Procedencia procedencia(Indicador indicador, FonteDados fonte) {
        List<String> periodos = this.valorRepository.periodosDisponiveis(indicador);
        String cobertos = periodos.isEmpty() ? "nenhum per\u00edodo importado" : (periodos.size() == 1 ? periodos.get(0) : periodos.get(0) + " a " + periodos.get(periodos.size() - 1));
        return new RelatorioGerado.Procedencia(indicador.getCodigo(), indicador.getNome(), indicador.getMetodologia(), fonte.getNome(), fonte.getOrgao(), fonte.getUrlOrigem(), indicador.getPeriodicidade(), fonte.getUltimaSincronizacao(), cobertos);
    }

    private RelatorioGerado.Recorte recorte(Relatorio relatorio, boolean perCapita) {
        String territorio = relatorio.getCodigoMunicipio() != null ? this.localidadeRepository.findById(relatorio.getCodigoMunicipio()).map(l -> l.getNome() + (String)(l.getSiglaUf() != null ? " / " + l.getSiglaUf() : "")).orElse("Munic\u00edpio " + relatorio.getCodigoMunicipio()) : (relatorio.getSiglaUf() != null ? this.localidadeRepository.findByTipoOrderByNomeAsc("UF").stream().filter(l -> relatorio.getSiglaUf().equals(l.getSiglaUf())).map(l -> l.getNome() + " (" + l.getSiglaUf() + ")").findFirst().orElse("Unidade federativa " + relatorio.getSiglaUf()) : "Todo o territ\u00f3rio nacional");
        String inicio = relatorio.getPeriodoInicio();
        String fim = relatorio.getPeriodoFim();
        Object periodo = inicio != null && fim != null ? (inicio.equals(fim) ? inicio : inicio + " a " + fim) : (inicio != null ? "a partir de " + inicio : (fim != null ? "at\u00e9 " + fim : "Toda a s\u00e9rie dispon\u00edvel"));
        return new RelatorioGerado.Recorte(territorio, (String)periodo, perCapita ? "Por habitante" : "Valor bruto");
    }

    private RelatorioGerado.Estatisticas estatisticas(List<ValorResponse> linhas, boolean perCapita) {
        List<BigDecimal> valores = linhas.stream().map(l -> MontadorRelatorio.valorApresentado(l, perCapita)).filter(Objects::nonNull).toList();
        BigDecimal menor = valores.stream().min(BigDecimal::compareTo).orElse(null);
        BigDecimal maior = valores.stream().max(BigDecimal::compareTo).orElse(null);
        BigDecimal media = valores.isEmpty() ? null : valores.stream().reduce(BigDecimal.ZERO, BigDecimal::add).divide(BigDecimal.valueOf(valores.size()), 4, RoundingMode.HALF_UP);
        return new RelatorioGerado.Estatisticas(linhas.size(), linhas.stream().map(ValorResponse::codigoLocalidade).distinct().count(), linhas.stream().map(ValorResponse::periodo).distinct().count(), menor, maior, media, "M\u00e9dia simples entre as linhas, sem pondera\u00e7\u00e3o por popula\u00e7\u00e3o");
    }

    private List<String> limitacoes(Relatorio relatorio, Indicador indicador, FonteDados fonte, List<ValorIndicador> valores, boolean perCapita, long totalDisponivel) {
        List<String> disponiveis;
        long preliminares;
        ArrayList<String> limitacoes = new ArrayList<String>();
        if (valores.isEmpty()) {
            limitacoes.add("O recorte selecionado n\u00e3o retornou nenhum valor. Verifique se a fonte j\u00e1 foi sincronizada e se o per\u00edodo pedido est\u00e1 dentro da s\u00e9rie dispon\u00edvel.");
            return limitacoes;
        }
        if (fonte.getStatus() == StatusFonte.COM_FALHA) {
            limitacoes.add(String.format("A \u00faltima tentativa de ingest\u00e3o de %s falhou. Os valores abaixo v\u00eam da importa\u00e7\u00e3o bem-sucedida anterior e podem n\u00e3o refletir a publica\u00e7\u00e3o mais recente da fonte.", fonte.getNome()));
        }
        if ((preliminares = valores.stream().filter(v -> v.getSituacao() == SituacaoValor.PRELIMINAR).count()) > 0L) {
            limitacoes.add(String.format("%d dos %d valores s\u00e3o preliminares e podem ser revisados pela fonte. S\u00e9ries recentes costumam subir incompletas, e a varia\u00e7\u00e3o que mostram pode refletir atraso de registro em vez de mudan\u00e7a real.", preliminares, valores.size()));
        }
        if (relatorio.isUsarPerCapita() && !indicador.isAdmitePerCapita()) {
            limitacoes.add(String.format("O relat\u00f3rio pediu leitura por habitante, mas o indicador %s n\u00e3o admite a divis\u00e3o pela popula\u00e7\u00e3o. Os valores apresentados s\u00e3o brutos.", indicador.getNome()));
        }
        if (perCapita) {
            long semDenominador = valores.stream().filter(v -> v.getDenominadorPopulacional() == null || v.getDenominadorPopulacional() <= 0L).count();
            if (semDenominador > 0L) {
                limitacoes.add(String.format("%d das %d linhas ficaram sem taxa por n\u00e3o haver popula\u00e7\u00e3o gravada para a localidade no momento da ingest\u00e3o.", semDenominador, valores.size()));
            }
            limitacoes.add("As taxas usam a popula\u00e7\u00e3o capturada na ingest\u00e3o de cada valor, n\u00e3o a estimativa mais recente \u2014 recalcular s\u00e9ries antigas com o denominador de hoje alteraria n\u00fameros j\u00e1 publicados.");
        }
        if (!(disponiveis = this.valorRepository.periodosDisponiveis(indicador)).isEmpty()) {
            String primeiro = disponiveis.get(0);
            String ultimo = disponiveis.get(disponiveis.size() - 1);
            if (relatorio.getPeriodoInicio() != null && relatorio.getPeriodoInicio().compareTo(primeiro) < 0) {
                limitacoes.add(String.format("O recorte come\u00e7a em %s, mas a s\u00e9rie importada come\u00e7a em %s.", relatorio.getPeriodoInicio(), primeiro));
            }
            if (relatorio.getPeriodoFim() != null && relatorio.getPeriodoFim().compareTo(ultimo) > 0) {
                limitacoes.add(String.format("O recorte vai at\u00e9 %s, mas a s\u00e9rie importada termina em %s.", relatorio.getPeriodoFim(), ultimo));
            }
        }
        if (totalDisponivel > (long)valores.size()) {
            limitacoes.add(String.format("O recorte atende a %d linhas, das quais %d foram inclu\u00eddas. Restrinja o territ\u00f3rio ou o per\u00edodo para um relat\u00f3rio completo.", totalDisponivel, valores.size()));
        }
        if (fonte.getUltimaSincronizacao() != null) {
            limitacoes.add("Os dados refletem a \u00faltima sincroniza\u00e7\u00e3o da fonte, em " + DATA_HORA.format(fonte.getUltimaSincronizacao()) + ".");
        }
        return limitacoes;
    }

    private Map<Integer, Localidade> localidadesDe(List<ValorIndicador> valores) {
        List<Integer> codigos = valores.stream().map(ValorIndicador::getCodigoLocalidade).distinct().toList();
        return this.localidadeRepository.findAllById(codigos).stream().collect(Collectors.toMap(Localidade::getCodigoIbge, Function.identity()));
    }
}

