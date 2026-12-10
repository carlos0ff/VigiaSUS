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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Monta um {@link RelatorioGerado} a partir da definição salva e dos valores correntes.
 *
 * <p>É o único ponto que lê dados para relatórios: os três exportadores
 * consomem o resultado desta classe e não consultam o banco, de modo que o
 * PDF, o CSV e o XLSX de uma mesma requisição não possam divergir.</p>
 *
 * <p>As limitações não são texto fixo. São apuradas sobre os próprios valores
 * desta consulta — quantos são preliminares, quantos ficaram sem denominador,
 * se a fonte está com a ingestão quebrada, se o recorte pedido extrapola a
 * série disponível. Uma ressalva genérica que aparece em todo relatório deixa
 * de ser lida; uma que só aparece quando se aplica, não.</p>
 */
@Service
public class MontadorRelatorio {

    /**
     * Teto de linhas em uma exportação.
     *
     * <p>Um relatório sem recorte sobre dados municipais chega a dezenas de
     * milhares de linhas. O teto evita montar tudo em memória; quando ele
     * atua, o relatório declara que foi truncado em vez de parecer completo.</p>
     */
    public static final int MAX_LINHAS = 50_000;

    private static final DateTimeFormatter DATA_HORA =
            DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm").withZone(ZoneId.of("America/Sao_Paulo"));

    private final ValorIndicadorRepository valorRepository;
    private final LocalidadeRepository localidadeRepository;

    /**
     * @param valorRepository      valores dos indicadores
     * @param localidadeRepository base territorial, para nomes e recorte
     */
    public MontadorRelatorio(ValorIndicadorRepository valorRepository,
                             LocalidadeRepository localidadeRepository) {
        this.valorRepository = valorRepository;
        this.localidadeRepository = localidadeRepository;
    }

    /**
     * Monta o relatório sobre os valores atualmente gravados.
     *
     * @param relatorio definição salva
     * @return relatório pronto para exibição ou exportação
     */
    @Transactional(readOnly = true)
    public RelatorioGerado montar(Relatorio relatorio) {
        Indicador indicador = relatorio.getIndicador();
        FonteDados fonte = indicador.getFonte();

        // Pedir taxa para indicador que não a admite produziria um número sem
        // significado; o relatório cai para o valor bruto e registra a ressalva.
        boolean perCapita = relatorio.isUsarPerCapita() && indicador.isAdmitePerCapita();

        Page<ValorIndicador> pagina = valorRepository.buscar(
                indicador,
                relatorio.getSiglaUf(),
                relatorio.getCodigoMunicipio(),
                relatorio.getPeriodoInicio(),
                relatorio.getPeriodoFim(),
                PageRequest.of(0, MAX_LINHAS,
                        Sort.by(Sort.Order.desc("periodo"), Sort.Order.desc("valor"))));

        List<ValorIndicador> valores = pagina.getContent();
        Map<Integer, Localidade> localidades = localidadesDe(valores);

        List<ValorResponse> linhas = valores.stream()
                .map(v -> ValorResponse.de(v, localidades.get(v.getCodigoLocalidade()), indicador.getFatorEfetivo()))
                .toList();

        String unidade = perCapita
                ? indicador.getUnidadePerCapita()
                : indicador.getUnidade();

        return new RelatorioGerado(
                relatorio.getCodigo(),
                relatorio.getTitulo(),
                relatorio.getDescricao(),
                procedencia(indicador, fonte),
                recorte(relatorio, perCapita),
                estatisticas(linhas, perCapita),
                limitacoes(relatorio, indicador, fonte, valores, perCapita,
                        pagina.getTotalElements()),
                relatorio.getObservacoes(),
                unidade,
                perCapita,
                Instant.now(),
                linhas,
                pagina.getTotalElements() > linhas.size(),
                pagina.getTotalElements());
    }

    /**
     * Valor a apresentar em uma linha, conforme a base escolhida.
     *
     * <p>Compartilhado com os exportadores para que a coluna impressa e as
     * estatísticas do cabeçalho descrevam sempre o mesmo número.</p>
     *
     * @param linha      linha do relatório
     * @param perCapita  se a apresentação é por habitante
     * @return o valor, ou {@code null} quando falta o denominador
     */
    public static BigDecimal valorApresentado(ValorResponse linha, boolean perCapita) {
        return perCapita ? linha.valorPorHabitante() : linha.valor();
    }

    /** Procedência do número, reproduzida em todo arquivo exportado. */
    private RelatorioGerado.Procedencia procedencia(Indicador indicador, FonteDados fonte) {
        List<String> periodos = valorRepository.periodosDisponiveis(indicador);
        String cobertos = periodos.isEmpty()
                ? "nenhum período importado"
                : periodos.size() == 1
                        ? periodos.get(0)
                        : periodos.get(0) + " a " + periodos.get(periodos.size() - 1);

        return new RelatorioGerado.Procedencia(
                indicador.getCodigo(),
                indicador.getNome(),
                indicador.getMetodologia(),
                fonte.getNome(),
                fonte.getOrgao(),
                fonte.getUrlOrigem(),
                indicador.getPeriodicidade(),
                fonte.getUltimaSincronizacao(),
                cobertos);
    }

    /** Filtros aplicados, em texto legível. */
    private RelatorioGerado.Recorte recorte(Relatorio relatorio, boolean perCapita) {
        String territorio;
        if (relatorio.getCodigoMunicipio() != null) {
            territorio = localidadeRepository.findById(relatorio.getCodigoMunicipio())
                    .map(l -> l.getNome() + (l.getSiglaUf() != null ? " / " + l.getSiglaUf() : ""))
                    .orElse("Município " + relatorio.getCodigoMunicipio());
        } else if (relatorio.getSiglaUf() != null) {
            // Num documento que circula, "Sergipe" comunica melhor que "SE".
            territorio = localidadeRepository.findByTipoOrderByNomeAsc("UF").stream()
                    .filter(l -> relatorio.getSiglaUf().equals(l.getSiglaUf()))
                    .map(l -> l.getNome() + " (" + l.getSiglaUf() + ")")
                    .findFirst()
                    .orElse("Unidade federativa " + relatorio.getSiglaUf());
        } else {
            territorio = "Todo o território nacional";
        }

        String periodo;
        String inicio = relatorio.getPeriodoInicio();
        String fim = relatorio.getPeriodoFim();
        if (inicio != null && fim != null) {
            periodo = inicio.equals(fim) ? inicio : inicio + " a " + fim;
        } else if (inicio != null) {
            periodo = "a partir de " + inicio;
        } else if (fim != null) {
            periodo = "até " + fim;
        } else {
            periodo = "Toda a série disponível";
        }

        return new RelatorioGerado.Recorte(territorio, periodo,
                perCapita ? "Por habitante" : "Valor bruto");
    }

    /** Resumo numérico sobre os valores efetivamente apresentados. */
    private RelatorioGerado.Estatisticas estatisticas(List<ValorResponse> linhas, boolean perCapita) {
        List<BigDecimal> valores = linhas.stream()
                .map(l -> valorApresentado(l, perCapita))
                .filter(java.util.Objects::nonNull)
                .toList();

        BigDecimal menor = valores.stream().min(BigDecimal::compareTo).orElse(null);
        BigDecimal maior = valores.stream().max(BigDecimal::compareTo).orElse(null);
        BigDecimal media = valores.isEmpty() ? null
                : valores.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                        .divide(BigDecimal.valueOf(valores.size()), 4, RoundingMode.HALF_UP);

        return new RelatorioGerado.Estatisticas(
                linhas.size(),
                linhas.stream().map(ValorResponse::codigoLocalidade).distinct().count(),
                linhas.stream().map(ValorResponse::periodo).distinct().count(),
                menor,
                maior,
                media,
                "Média simples entre as linhas, sem ponderação por população");
    }

    /**
     * Ressalvas apuradas sobre os valores desta consulta.
     *
     * <p>Devolve apenas o que se aplica. O relatório sem nenhuma ressalva é
     * informação legítima: significa que a série está consolidada, a ingestão
     * em dia e o recorte dentro da cobertura.</p>
     */
    private List<String> limitacoes(Relatorio relatorio, Indicador indicador, FonteDados fonte,
                                    List<ValorIndicador> valores, boolean perCapita,
                                    long totalDisponivel) {
        List<String> limitacoes = new ArrayList<>();

        if (valores.isEmpty()) {
            limitacoes.add("O recorte selecionado não retornou nenhum valor. "
                    + "Verifique se a fonte já foi sincronizada e se o período pedido "
                    + "está dentro da série disponível.");
            return limitacoes;
        }

        if (fonte.getStatus() == StatusFonte.COM_FALHA) {
            limitacoes.add(String.format(
                    "A última tentativa de ingestão de %s falhou. Os valores abaixo vêm da "
                    + "importação bem-sucedida anterior e podem não refletir a publicação mais "
                    + "recente da fonte.", fonte.getNome()));
        }

        long preliminares = valores.stream()
                .filter(v -> v.getSituacao() == SituacaoValor.PRELIMINAR)
                .count();
        if (preliminares > 0) {
            limitacoes.add(String.format(
                    "%d dos %d valores são preliminares e podem ser revisados pela fonte. "
                    + "Séries recentes costumam subir incompletas, e a variação que mostram "
                    + "pode refletir atraso de registro em vez de mudança real.",
                    preliminares, valores.size()));
        }

        if (relatorio.isUsarPerCapita() && !indicador.isAdmitePerCapita()) {
            limitacoes.add(String.format(
                    "O relatório pediu leitura por habitante, mas o indicador %s não admite a "
                    + "divisão pela população. Os valores apresentados são brutos.",
                    indicador.getNome()));
        }

        if (perCapita) {
            long semDenominador = valores.stream()
                    .filter(v -> v.getDenominadorPopulacional() == null
                            || v.getDenominadorPopulacional() <= 0)
                    .count();
            if (semDenominador > 0) {
                limitacoes.add(String.format(
                        "%d das %d linhas ficaram sem taxa por não haver população gravada para "
                        + "a localidade no momento da ingestão.", semDenominador, valores.size()));
            }
            limitacoes.add("As taxas usam a população capturada na ingestão de cada valor, não a "
                    + "estimativa mais recente — recalcular séries antigas com o denominador de "
                    + "hoje alteraria números já publicados.");
        }

        List<String> disponiveis = valorRepository.periodosDisponiveis(indicador);
        if (!disponiveis.isEmpty()) {
            String primeiro = disponiveis.get(0);
            String ultimo = disponiveis.get(disponiveis.size() - 1);
            if (relatorio.getPeriodoInicio() != null
                    && relatorio.getPeriodoInicio().compareTo(primeiro) < 0) {
                limitacoes.add(String.format(
                        "O recorte começa em %s, mas a série importada começa em %s.",
                        relatorio.getPeriodoInicio(), primeiro));
            }
            if (relatorio.getPeriodoFim() != null
                    && relatorio.getPeriodoFim().compareTo(ultimo) > 0) {
                limitacoes.add(String.format(
                        "O recorte vai até %s, mas a série importada termina em %s.",
                        relatorio.getPeriodoFim(), ultimo));
            }
        }

        if (totalDisponivel > valores.size()) {
            limitacoes.add(String.format(
                    "O recorte atende a %d linhas, das quais %d foram incluídas. "
                    + "Restrinja o território ou o período para um relatório completo.",
                    totalDisponivel, valores.size()));
        }

        if (fonte.getUltimaSincronizacao() != null) {
            limitacoes.add("Os dados refletem a última sincronização da fonte, em "
                    + DATA_HORA.format(fonte.getUltimaSincronizacao()) + ".");
        }

        return limitacoes;
    }

    /** Resolve os nomes das localidades em um só acesso ao banco. */
    private Map<Integer, Localidade> localidadesDe(List<ValorIndicador> valores) {
        List<Integer> codigos = valores.stream()
                .map(ValorIndicador::getCodigoLocalidade)
                .distinct()
                .toList();

        return localidadeRepository.findAllById(codigos).stream()
                .collect(Collectors.toMap(Localidade::getCodigoIbge, Function.identity()));
    }
}
