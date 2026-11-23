package com.saude.vigisus.service.alerta;

import com.saude.vigisus.domain.alerta.AlertaMonitoramento;
import com.saude.vigisus.domain.alerta.ComparadorRegra;
import com.saude.vigisus.domain.alerta.RegraAlerta;
import com.saude.vigisus.domain.alerta.SituacaoAlerta;
import com.saude.vigisus.domain.alerta.TipoRegra;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.fonte.StatusFonte;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.SituacaoValor;
import com.saude.vigisus.domain.indicador.TaxaPerCapita;
import com.saude.vigisus.domain.indicador.ValorIndicador;
import com.saude.vigisus.repository.alerta.AlertaMonitoramentoRepository;
import com.saude.vigisus.repository.alerta.RegraAlertaRepository;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.ValorIndicadorRepository;
import com.saude.vigisus.service.alerta.AnalisePares;
import com.saude.vigisus.service.alerta.ResultadoAvaliacao;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AvaliadorRegras {
    private static final Logger log = LoggerFactory.getLogger(AvaliadorRegras.class);
    private static final int MAX_ALERTAS_POR_REGRA = 500;
    private static final int ESCALA_VARIACAO = 2;
    private final RegraAlertaRepository regraRepository;
    private final AlertaMonitoramentoRepository alertaRepository;
    private final ValorIndicadorRepository valorRepository;
    private final LocalidadeRepository localidadeRepository;

    public AvaliadorRegras(RegraAlertaRepository regraRepository, AlertaMonitoramentoRepository alertaRepository, ValorIndicadorRepository valorRepository, LocalidadeRepository localidadeRepository) {
        this.regraRepository = regraRepository;
        this.alertaRepository = alertaRepository;
        this.valorRepository = valorRepository;
        this.localidadeRepository = localidadeRepository;
    }

    @Transactional
    public ResultadoAvaliacao avaliarTodas() {
        List<RegraAlerta> regras = this.regraRepository.findByAtivaTrueOrderByNomeAsc();
        HashSet<String> existentes = new HashSet<String>(this.alertaRepository.chavesExistentes());
        Map<Integer, Localidade> localidades = this.localidades();
        ResultadoAvaliacao total = ResultadoAvaliacao.vazio();
        for (RegraAlerta regra : regras) {
            total = total.mais(this.avaliar(regra, existentes, localidades));
        }
        log.info("Avalia\u00e7\u00e3o conclu\u00edda: {} regras, {} alertas novos, {} repetidos", total.regrasAvaliadas(), total.alertasNovos(), total.alertasRepetidos());
        return total;
    }

    @Transactional
    public ResultadoAvaliacao avaliarUma(RegraAlerta regra) {
        return this.avaliar(regra, new HashSet<String>(this.alertaRepository.chavesExistentes()), this.localidades());
    }

    private ResultadoAvaliacao avaliar(RegraAlerta regra, Set<String> existentes, Map<Integer, Localidade> localidades) {
        try {
            return switch (regra.getTipo()) {
                default -> throw new IncompatibleClassChangeError();
                case VARIACAO_PERCENTUAL -> this.avaliarVariacao(regra, existentes, localidades);
                case LIMIAR_ABSOLUTO -> this.avaliarLimiar(regra, existentes, localidades);
                case RAZAO_ENTRE_INDICADORES -> this.avaliarRazao(regra, existentes, localidades);
                case DESVIO_DOS_PARES -> this.avaliarDesvioDosPares(regra, existentes, localidades);
                case FALHA_INGESTAO -> this.avaliarFalhaIngestao(regra, existentes);
                case DADOS_DESATUALIZADOS -> this.avaliarAtraso(regra, existentes);
            };
        }
        catch (Exception e) {
            log.warn("Regra {} falhou na avalia\u00e7\u00e3o: {}", (Object)regra.getCodigo(), (Object)e.toString());
            return new ResultadoAvaliacao(1, 0, 0, 0);
        }
    }

    private ResultadoAvaliacao avaliarVariacao(RegraAlerta regra, Set<String> existentes, Map<Integer, Localidade> localidades) {
        Indicador indicador = this.exigirIndicador(regra);
        Map<Integer, List<ValorIndicador>> porLocalidade = this.valoresPorLocalidade(regra, indicador);
        ArrayList<AlertaMonitoramento> novos = new ArrayList<AlertaMonitoramento>();
        int repetidos = 0;
        int avaliadas = 0;
        for (Map.Entry<Integer, List<ValorIndicador>> entrada : porLocalidade.entrySet()) {
            List<ValorIndicador> serie = entrada.getValue();
            if (serie.size() < 2) continue;
            ValorIndicador atual = serie.get(serie.size() - 1);
            ValorIndicador anterior = serie.get(serie.size() - 2);
            Localidade localidade = localidades.get(entrada.getKey());
            if (!this.passaNoCorteDePopulacao(regra, localidade)) continue;
            BigDecimal valorAtual = this.valorDeAvaliacao(regra, atual);
            BigDecimal valorAnterior = this.valorDeAvaliacao(regra, anterior);
            if (valorAtual == null || valorAnterior == null) continue;
            ++avaliadas;
            BigDecimal variacao = this.variacaoPercentual(valorAtual, valorAnterior);
            if (variacao == null || !this.dispara(regra, variacao)) continue;
            String chave = this.chave(regra, entrada.getKey(), atual.getPeriodo());
            if (!existentes.add(chave)) {
                ++repetidos;
                continue;
            }
            if (novos.size() >= 500) {
                log.warn("Regra {} atingiu o teto de {} alertas por rodada; revise o limiar.", (Object)regra.getCodigo(), (Object)500);
                break;
            }
            novos.add(this.montarAlertaDeVariacao(regra, indicador, localidade, entrada.getKey(), atual, anterior, valorAtual, valorAnterior, variacao, chave));
        }
        this.alertaRepository.saveAll(novos);
        return new ResultadoAvaliacao(1, novos.size(), repetidos, avaliadas);
    }

    private ResultadoAvaliacao avaliarLimiar(RegraAlerta regra, Set<String> existentes, Map<Integer, Localidade> localidades) {
        Indicador indicador = this.exigirIndicador(regra);
        Map<Integer, List<ValorIndicador>> porLocalidade = this.valoresPorLocalidade(regra, indicador);
        ArrayList<AlertaMonitoramento> novos = new ArrayList<AlertaMonitoramento>();
        int repetidos = 0;
        int avaliadas = 0;
        for (Map.Entry<Integer, List<ValorIndicador>> entrada : porLocalidade.entrySet()) {
            BigDecimal valor;
            List<ValorIndicador> serie = entrada.getValue();
            if (serie.isEmpty()) continue;
            ValorIndicador atual = serie.get(serie.size() - 1);
            Localidade localidade = localidades.get(entrada.getKey());
            if (!this.passaNoCorteDePopulacao(regra, localidade) || (valor = this.valorDeAvaliacao(regra, atual)) == null) continue;
            ++avaliadas;
            if (!this.dispara(regra, valor)) continue;
            String chave = this.chave(regra, entrada.getKey(), atual.getPeriodo());
            if (!existentes.add(chave)) {
                ++repetidos;
                continue;
            }
            if (novos.size() >= 500) {
                log.warn("Regra {} atingiu o teto de {} alertas por rodada; revise o limiar.", (Object)regra.getCodigo(), (Object)500);
                break;
            }
            novos.add(this.montarAlertaDeLimiar(regra, indicador, localidade, entrada.getKey(), atual, valor, chave));
        }
        this.alertaRepository.saveAll(novos);
        return new ResultadoAvaliacao(1, novos.size(), repetidos, avaliadas);
    }

    private ResultadoAvaliacao avaliarRazao(RegraAlerta regra, Set<String> existentes, Map<Integer, Localidade> localidades) {
        Indicador numerador = this.exigirIndicador(regra);
        Indicador denominador = regra.getIndicadorComparacao();
        if (denominador == null) {
            throw new IllegalStateException("Regra " + regra.getCodigo() + " de raz\u00e3o sem indicador de compara\u00e7\u00e3o.");
        }
        Map<Integer, List<ValorIndicador>> numeradores = this.valoresPorLocalidade(regra, numerador);
        Map<Integer, List<ValorIndicador>> denominadores = this.valoresPorLocalidade(regra, denominador);
        ArrayList<AlertaMonitoramento> novos = new ArrayList<AlertaMonitoramento>();
        int repetidos = 0;
        int avaliadas = 0;
        for (Map.Entry<Integer, List<ValorIndicador>> entrada : numeradores.entrySet()) {
            Localidade localidade;
            List<ValorIndicador> serie = entrada.getValue();
            if (serie.isEmpty()) continue;
            ValorIndicador atual = serie.get(serie.size() - 1);
            ValorIndicador base = denominadores.getOrDefault(entrada.getKey(), List.of()).stream().filter(v -> v.getPeriodo().equals(atual.getPeriodo())).findFirst().orElse(null);
            if (base == null || base.getValor().signum() <= 0 || !this.passaNoCorteDePopulacao(regra, localidade = localidades.get(entrada.getKey()))) continue;
            BigDecimal razao = atual.getValor().multiply(BigDecimal.valueOf(100L)).divide(base.getValor(), 2, RoundingMode.HALF_UP);
            ++avaliadas;
            if (!this.dispara(regra, razao)) continue;
            String chave = this.chave(regra, entrada.getKey(), atual.getPeriodo());
            if (!existentes.add(chave)) {
                ++repetidos;
                continue;
            }
            if (novos.size() >= 500) {
                log.warn("Regra {} atingiu o teto de {} alertas por rodada; revise o limiar.", (Object)regra.getCodigo(), (Object)500);
                break;
            }
            String nome = this.nomeDe(localidade, entrada.getKey());
            novos.add(this.montarAlertaDeAnalise(regra, numerador, localidade, entrada.getKey(), atual, razao, base.getValor(), chave, String.format("%s: %s equivale a %s%% de %s", nome, numerador.getNome(), this.formatar(razao), denominador.getNome()), String.format("Em %s, %s declarou %s em \"%s\" e %s em \"%s\": o primeiro equivale a %s%% do segundo. A regra \"%s\" sinaliza raz\u00f5es %s %s%%. Os dois valores s\u00e3o declarados pelo pr\u00f3prio munic\u00edpio. Este \u00e9 um sinal para investiga\u00e7\u00e3o, n\u00e3o a confirma\u00e7\u00e3o de um evento.", atual.getPeriodo(), nome, this.formatar(atual.getValor()), numerador.getNome(), this.formatar(base.getValor()), denominador.getNome(), this.formatar(razao), regra.getNome(), regra.getComparador().getRotulo(), this.formatarLimiar(regra.getLimiar()))));
        }
        this.alertaRepository.saveAll(novos);
        return new ResultadoAvaliacao(1, novos.size(), repetidos, avaliadas);
    }

    private ResultadoAvaliacao avaliarDesvioDosPares(RegraAlerta regra, Set<String> existentes, Map<Integer, Localidade> localidades) {
        Indicador indicador = this.exigirIndicador(regra);
        List<ValorIndicador> valores = this.valorRepository.findByIndicador(indicador).stream().filter(v -> regra.isIncluirPreliminares() || !this.ehPreliminar((ValorIndicador)v)).toList();
        String periodo = valores.stream().map(ValorIndicador::getPeriodo).max(String::compareTo).orElse(null);
        if (periodo == null) {
            return new ResultadoAvaliacao(1, 0, 0, 0);
        }
        HashMap<String, Map<ValorIndicador, BigDecimal>> porUf = new HashMap<>();
        for (ValorIndicador v2 : valores) {
            BigDecimal comparado;
            Localidade localidade;
            if (!v2.getPeriodo().equals(periodo) || (localidade = localidades.get(v2.getCodigoLocalidade())) == null || localidade.getSiglaUf() == null || regra.getSiglaUf() != null && !regra.getSiglaUf().equals(localidade.getSiglaUf()) || !this.passaNoCorteDePopulacao(regra, localidade) || (comparado = this.valorDeAvaliacao(regra, v2)) == null) continue;
            porUf.computeIfAbsent(localidade.getSiglaUf(), k -> new LinkedHashMap<>()).put(v2, comparado);
        }
        ArrayList<AlertaMonitoramento> novos = new ArrayList<AlertaMonitoramento>();
        int repetidos = 0;
        int avaliadas = 0;
        block1: for (Map.Entry<String, Map<ValorIndicador, BigDecimal>> uf : porUf.entrySet()) {
            AnalisePares.Referencia referencia = AnalisePares.referencia(uf.getValue().values());
            if (referencia == null) continue;
            for (Map.Entry<ValorIndicador, BigDecimal> e : uf.getValue().entrySet()) {
                BigDecimal desvio = AnalisePares.desvio((BigDecimal)e.getValue(), referencia);
                ++avaliadas;
                if (!this.dispara(regra, desvio)) continue;
                ValorIndicador atual = (ValorIndicador)e.getKey();
                String chave = this.chave(regra, atual.getCodigoLocalidade(), atual.getPeriodo());
                if (!existentes.add(chave)) {
                    ++repetidos;
                    continue;
                }
                if (novos.size() >= 500) {
                    log.warn("Regra {} atingiu o teto de {} alertas por rodada; revise o limiar.", (Object)regra.getCodigo(), (Object)500);
                    break block1;
                }
                Localidade localidade = localidades.get(atual.getCodigoLocalidade());
                String nome = this.nomeDe(localidade, atual.getCodigoLocalidade());
                String unidade = this.unidadeDe(regra, indicador);
                novos.add(this.montarAlertaDeAnalise(regra, indicador, localidade, atual.getCodigoLocalidade(), atual, (BigDecimal)e.getValue(), referencia.mediana(), chave, String.format("%s: %s %s da mediana de %s", nome, indicador.getNome(), desvio.signum() > 0 ? "muito acima" : "muito abaixo", uf.getKey()), String.format("Em %s, %s registrou %s (%s) em \"%s\". A mediana dos %d munic\u00edpios comparados em %s \u00e9 %s: o valor est\u00e1 a %s desvios robustos dela. A regra \"%s\" sinaliza dist\u00e2ncias %s %s desvios. Valor fora do padr\u00e3o n\u00e3o \u00e9 irregularidade por si s\u00f3 \u2014 pode ser um hospital regional, um erro de classifica\u00e7\u00e3o ou uma despesa pontual. \u00c9 um sinal para investiga\u00e7\u00e3o.", atual.getPeriodo(), nome, this.formatar((BigDecimal)e.getValue()), unidade, indicador.getNome(), referencia.tamanho(), uf.getKey(), this.formatar(referencia.mediana()), this.formatar(desvio), regra.getNome(), regra.getComparador().getRotulo(), this.formatarLimiar(regra.getLimiar()))));
            }
        }
        this.alertaRepository.saveAll(novos);
        return new ResultadoAvaliacao(1, novos.size(), repetidos, avaliadas);
    }

    private AlertaMonitoramento montarAlertaDeAnalise(RegraAlerta regra, Indicador indicador, Localidade localidade, Integer codigoLocalidade, ValorIndicador atual, BigDecimal observado, BigDecimal comparacao, String chave, String titulo, String detalhe) {
        boolean preliminar = this.ehPreliminar(atual);
        Instant agora = Instant.now();
        return AlertaMonitoramento.builder().regra(regra).chaveDeduplicacao(chave).severidade(regra.getSeveridade()).situacao(SituacaoAlerta.ABERTO).titulo(titulo.length() > 250 ? titulo.substring(0, 250) : titulo).detalhe(detalhe + (preliminar ? " Aten\u00e7\u00e3o: o valor \u00e9 preliminar e ainda pode ser revisado pela fonte." : "")).codigoIndicador(indicador.getCodigo()).codigoFonte(indicador.getFonte().getCodigo()).codigoLocalidade(codigoLocalidade).nomeLocalidade(this.nomeDe(localidade, codigoLocalidade)).siglaUf(localidade != null ? localidade.getSiglaUf() : null).periodo(atual.getPeriodo()).valorObservado(observado).valorComparacao(comparacao).baseadoEmPreliminar(preliminar).criadoEm(agora).atualizadoEm(agora).build();
    }

    private ResultadoAvaliacao avaliarFalhaIngestao(RegraAlerta regra, Set<String> existentes) {
        FonteDados fonte = this.exigirFonte(regra);
        if (fonte.getStatus() != StatusFonte.COM_FALHA) {
            return new ResultadoAvaliacao(1, 0, 0, 0);
        }
        String chave = this.chave(regra, fonte.getCodigo(), this.marcoDe(fonte.getUltimaSincronizacao()));
        if (!existentes.add(chave)) {
            return new ResultadoAvaliacao(1, 0, 1, 0);
        }
        Instant agora = Instant.now();
        this.alertaRepository.save(AlertaMonitoramento.builder().regra(regra).chaveDeduplicacao(chave).severidade(regra.getSeveridade()).situacao(SituacaoAlerta.ABERTO).titulo("Falha na atualiza\u00e7\u00e3o de " + fonte.getNome()).detalhe(String.format("A \u00faltima tentativa de ingest\u00e3o da fonte %s (%s) terminou em erro: %s Enquanto a falha persistir, os indicadores derivados desta base continuam exibindo os valores da \u00faltima importa\u00e7\u00e3o bem-sucedida.", fonte.getNome(), fonte.getOrgao(), fonte.getUltimaMensagemErro() != null ? fonte.getUltimaMensagemErro() : "sem mensagem registrada.")).codigoFonte(fonte.getCodigo()).baseadoEmPreliminar(false).criadoEm(agora).atualizadoEm(agora).build());
        return new ResultadoAvaliacao(1, 1, 0, 0);
    }

    private ResultadoAvaliacao avaliarAtraso(RegraAlerta regra, Set<String> existentes) {
        FonteDados fonte = this.exigirFonte(regra);
        long limiteDias = regra.getLimiar().longValue();
        Instant ultima = fonte.getUltimaSincronizacao();
        if (ultima == null) {
            return new ResultadoAvaliacao(1, 0, 0, 0);
        }
        long dias = Duration.between(ultima, Instant.now()).toDays();
        if (dias < limiteDias) {
            return new ResultadoAvaliacao(1, 0, 0, 0);
        }
        String chave = this.chave(regra, fonte.getCodigo(), this.marcoDe(ultima));
        if (!existentes.add(chave)) {
            return new ResultadoAvaliacao(1, 0, 1, 0);
        }
        Instant agora = Instant.now();
        this.alertaRepository.save(AlertaMonitoramento.builder().regra(regra).chaveDeduplicacao(chave).severidade(regra.getSeveridade()).situacao(SituacaoAlerta.ABERTO).titulo("Dados de " + fonte.getNome() + " sem atualiza\u00e7\u00e3o h\u00e1 " + dias + " dias").detalhe(String.format("A fonte %s (%s) declara atualiza\u00e7\u00e3o %s, mas a \u00faltima sincroniza\u00e7\u00e3o bem-sucedida foi h\u00e1 %d dias, acima do limite de %d configurado. Verifique se a origem publicou nova vers\u00e3o e se a ingest\u00e3o est\u00e1 rodando.", fonte.getNome(), fonte.getOrgao(), fonte.getFrequenciaAtualizacao() != null ? fonte.getFrequenciaAtualizacao().toLowerCase() : "sem periodicidade declarada", dias, limiteDias)).codigoFonte(fonte.getCodigo()).baseadoEmPreliminar(false).criadoEm(agora).atualizadoEm(agora).build());
        return new ResultadoAvaliacao(1, 1, 0, 0);
    }

    private AlertaMonitoramento montarAlertaDeVariacao(RegraAlerta regra, Indicador indicador, Localidade localidade, Integer codigoLocalidade, ValorIndicador atual, ValorIndicador anterior, BigDecimal valorAtual, BigDecimal valorAnterior, BigDecimal variacao, String chave) {
        String nome = this.nomeDe(localidade, codigoLocalidade);
        String unidade = this.unidadeDe(regra, indicador);
        boolean preliminar = this.ehPreliminar(atual) || this.ehPreliminar(anterior);
        Instant agora = Instant.now();
        return AlertaMonitoramento.builder().regra(regra).chaveDeduplicacao(chave).severidade(regra.getSeveridade()).situacao(SituacaoAlerta.ABERTO).titulo(String.format("%s: %s%s%% em %s", nome, variacao.signum() > 0 ? "+" : "", variacao.toPlainString(), indicador.getNome())).detalhe(String.format("%s passou de %s para %s (%s) entre %s e %s \u2014 varia\u00e7\u00e3o de %s%%. A regra \"%s\" sinaliza %s %s%%. Este \u00e9 um sinal para investiga\u00e7\u00e3o, n\u00e3o a confirma\u00e7\u00e3o de um evento: a varia\u00e7\u00e3o pode decorrer de mudan\u00e7a no crit\u00e9rio de registro, de revis\u00e3o retroativa da fonte ou de atraso de notifica\u00e7\u00e3o.%s", indicador.getNome(), this.formatar(valorAnterior), this.formatar(valorAtual), unidade, anterior.getPeriodo(), atual.getPeriodo(), variacao.toPlainString(), regra.getNome(), regra.getComparador().getRotulo(), this.formatarLimiar(regra.getLimiar()), preliminar ? " Aten\u00e7\u00e3o: ao menos um dos valores comparados \u00e9 preliminar e ainda pode ser revisado pela fonte." : "")).codigoIndicador(indicador.getCodigo()).codigoFonte(indicador.getFonte().getCodigo()).codigoLocalidade(codigoLocalidade).nomeLocalidade(nome).siglaUf(localidade != null ? localidade.getSiglaUf() : null).periodo(atual.getPeriodo()).periodoComparacao(anterior.getPeriodo()).valorObservado(valorAtual).valorComparacao(valorAnterior).variacaoPercentual(variacao).baseadoEmPreliminar(preliminar).criadoEm(agora).atualizadoEm(agora).build();
    }

    private AlertaMonitoramento montarAlertaDeLimiar(RegraAlerta regra, Indicador indicador, Localidade localidade, Integer codigoLocalidade, ValorIndicador atual, BigDecimal valor, String chave) {
        String nome = this.nomeDe(localidade, codigoLocalidade);
        String unidade = this.unidadeDe(regra, indicador);
        boolean preliminar = this.ehPreliminar(atual);
        Instant agora = Instant.now();
        return AlertaMonitoramento.builder().regra(regra).chaveDeduplicacao(chave).severidade(regra.getSeveridade()).situacao(SituacaoAlerta.ABERTO).titulo(String.format("%s: %s em %s est\u00e1 %s o limiar", nome, this.formatar(valor), indicador.getNome(), regra.getComparador() == ComparadorRegra.ABAIXO_DE ? "abaixo d" : "acima d")).detalhe(String.format("%s registrou %s (%s) em %s. A regra \"%s\" sinaliza valores %s %s. Este \u00e9 um sinal para investiga\u00e7\u00e3o, n\u00e3o a confirma\u00e7\u00e3o de um evento.%s", indicador.getNome(), this.formatar(valor), unidade, atual.getPeriodo(), regra.getNome(), regra.getComparador().getRotulo(), this.formatarLimiar(regra.getLimiar()), preliminar ? " Aten\u00e7\u00e3o: o valor \u00e9 preliminar e ainda pode ser revisado pela fonte." : "")).codigoIndicador(indicador.getCodigo()).codigoFonte(indicador.getFonte().getCodigo()).codigoLocalidade(codigoLocalidade).nomeLocalidade(nome).siglaUf(localidade != null ? localidade.getSiglaUf() : null).periodo(atual.getPeriodo()).valorObservado(valor).baseadoEmPreliminar(preliminar).criadoEm(agora).atualizadoEm(agora).build();
    }

    private Map<Integer, List<ValorIndicador>> valoresPorLocalidade(RegraAlerta regra, Indicador indicador) {
        return this.valorRepository.findByIndicador(indicador).stream().filter(v -> regra.isIncluirPreliminares() || !this.ehPreliminar((ValorIndicador)v)).collect(Collectors.groupingBy(ValorIndicador::getCodigoLocalidade, Collectors.collectingAndThen(Collectors.toList(), lista -> {
            lista.sort(Comparator.comparing(ValorIndicador::getPeriodo));
            return lista;
        })));
    }

    private Map<Integer, Localidade> localidades() {
        return this.localidadeRepository.findAll().stream().collect(Collectors.toMap(Localidade::getCodigoIbge, Function.identity()));
    }

    private BigDecimal valorDeAvaliacao(RegraAlerta regra, ValorIndicador valor) {
        if (!regra.isUsarPerCapita()) {
            return valor.getValor();
        }
        return TaxaPerCapita.calcular(valor.getValor(), valor.getDenominadorPopulacional(), regra.getIndicador().getFatorEfetivo());
    }

    private BigDecimal variacaoPercentual(BigDecimal atual, BigDecimal anterior) {
        if (anterior.signum() == 0) {
            return null;
        }
        return atual.subtract(anterior).divide(anterior.abs(), 6, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100L)).setScale(2, RoundingMode.HALF_UP);
    }

    private boolean dispara(RegraAlerta regra, BigDecimal observado) {
        BigDecimal limiar = regra.getLimiar();
        return switch (regra.getComparador()) {
            default -> throw new IncompatibleClassChangeError();
            case ACIMA_DE -> {
                if (observado.compareTo(limiar) > 0) {
                    yield true;
                }
                yield false;
            }
            case ABAIXO_DE -> {
                if (observado.compareTo(limiar) < 0) {
                    yield true;
                }
                yield false;
            }
            case VARIACAO_EM_QUALQUER_DIRECAO -> observado.abs().compareTo(limiar.abs()) > 0;
        };
    }

    private boolean passaNoCorteDePopulacao(RegraAlerta regra, Localidade localidade) {
        if (regra.getPopulacaoMinima() == null) {
            return true;
        }
        if (localidade == null || localidade.getPopulacao() == null) {
            return false;
        }
        return localidade.getPopulacao() >= regra.getPopulacaoMinima();
    }

    private boolean ehPreliminar(ValorIndicador valor) {
        return valor.getSituacao() == SituacaoValor.PRELIMINAR;
    }

    private String nomeDe(Localidade localidade, Integer codigo) {
        return localidade != null ? localidade.getNome() : String.valueOf(codigo);
    }

    private String unidadeDe(RegraAlerta regra, Indicador indicador) {
        return regra.isUsarPerCapita() ? indicador.getUnidadePerCapita() : indicador.getUnidade();
    }

    private String formatarLimiar(BigDecimal limiar) {
        return limiar.stripTrailingZeros().toPlainString();
    }

    private String formatar(BigDecimal valor) {
        return valor.setScale(valor.abs().compareTo(BigDecimal.valueOf(100L)) < 0 ? 2 : 0, RoundingMode.HALF_UP).toPlainString();
    }

    private String marcoDe(Instant ultimaSincronizacao) {
        return ultimaSincronizacao != null ? ultimaSincronizacao.toString() : "nunca";
    }

    private String chave(RegraAlerta regra, Object alvo, String periodo) {
        return regra.getCodigo() + "|" + String.valueOf(alvo) + "|" + periodo;
    }

    private Indicador exigirIndicador(RegraAlerta regra) {
        if (regra.getIndicador() == null) {
            throw new IllegalStateException("Regra " + regra.getCodigo() + " \u00e9 do tipo " + String.valueOf((Object)regra.getTipo()) + " mas n\u00e3o aponta para nenhum indicador.");
        }
        return regra.getIndicador();
    }

    private FonteDados exigirFonte(RegraAlerta regra) {
        if (regra.getFonte() == null) {
            throw new IllegalStateException("Regra " + regra.getCodigo() + " \u00e9 do tipo " + String.valueOf((Object)regra.getTipo()) + " mas n\u00e3o aponta para nenhuma fonte.");
        }
        return regra.getFonte();
    }
}

