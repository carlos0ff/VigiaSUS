package com.saude.vigisus.service.mapa;

import com.saude.vigisus.domain.alerta.SituacaoAlerta;
import com.saude.vigisus.domain.fonte.CategoriaFonte;
import com.saude.vigisus.domain.fonte.FonteDados;
import com.saude.vigisus.domain.fonte.Localidade;
import com.saude.vigisus.domain.indicador.Indicador;
import com.saude.vigisus.domain.indicador.SituacaoValor;
import com.saude.vigisus.domain.indicador.TaxaPerCapita;
import com.saude.vigisus.domain.indicador.ValorIndicador;
import com.saude.vigisus.repository.alerta.AlertaMonitoramentoRepository;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.repository.fonte.LocalidadeRepository;
import com.saude.vigisus.repository.indicador.IndicadorRepository;
import com.saude.vigisus.repository.indicador.ValorIndicadorRepository;
import com.saude.vigisus.service.mapa.FinancasLocalidade;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MapaService {
    public static final String CAMADA_POPULACAO = "populacao";
    private static final List<CamadaPlanejada> PLANEJADAS = List.of(new CamadaPlanejada("transferencias-fundo-a-fundo", "Transfer\u00eancias fundo a fundo", "Financeiro", "fns", "O Fundo Nacional de Sa\u00fade ainda n\u00e3o est\u00e1 no cat\u00e1logo de fontes, e seus repasses n\u00e3o s\u00e3o importados."), new CamadaPlanejada("contratos", "Contratos e licita\u00e7\u00f5es", "Fiscaliza\u00e7\u00e3o", "comprasnet", "As compras p\u00fablicas ainda n\u00e3o s\u00e3o importadas."), new CamadaPlanejada("fornecedores", "Fornecedores e empresas", "Fiscaliza\u00e7\u00e3o", "rfb-cnpj", "O cadastro de CNPJ da Receita Federal \u00e9 distribu\u00eddo em arquivos de dezenas de gigabytes e ainda n\u00e3o \u00e9 importado."), new CamadaPlanejada("sancoes", "Empresas sancionadas (CEIS/CNEP)", "Fiscaliza\u00e7\u00e3o", "cgu-ceis", "Exige chave de acesso ao Portal da Transpar\u00eancia, ainda n\u00e3o configurada."));
    private final IndicadorRepository indicadorRepository;
    private final ValorIndicadorRepository valorRepository;
    private final LocalidadeRepository localidadeRepository;
    private final FonteDadosRepository fonteRepository;
    private final AlertaMonitoramentoRepository alertaRepository;

    public MapaService(IndicadorRepository indicadorRepository, ValorIndicadorRepository valorRepository, LocalidadeRepository localidadeRepository, FonteDadosRepository fonteRepository, AlertaMonitoramentoRepository alertaRepository) {
        this.indicadorRepository = indicadorRepository;
        this.valorRepository = valorRepository;
        this.localidadeRepository = localidadeRepository;
        this.fonteRepository = fonteRepository;
        this.alertaRepository = alertaRepository;
    }

    @Transactional(readOnly=true)
    public List<Camada> camadas() {
        ArrayList<Camada> lista = new ArrayList<Camada>();
        for (Indicador indicador : this.indicadorRepository.findAllByOrderByNomeAsc()) {
            if (indicador.getNivelTerritorial() == null || !"MUNICIPIO".equals(indicador.getNivelTerritorial().name())) continue;
            lista.add(this.camadaDe(indicador));
        }
        lista.add(this.camadaPopulacao());
        Map<String, FonteDados> fontes = this.fonteRepository.findAll().stream().collect(Collectors.toMap(FonteDados::getCodigo, Function.identity()));
        for (CamadaPlanejada p : PLANEJADAS) {
            FonteDados fonte = fontes.get(p.codigoFonte());
            lista.add(new Camada(p.codigo(), p.nome(), p.categoria(), false, p.motivo(), fonte != null ? fonte.getStatus().getRotulo() : "Fora do cat\u00e1logo", null, null, false, null, fonte != null ? fonte.getNome() : null, fonte != null ? fonte.getOrgao() : null, null, false, null, 0L));
        }
        lista.sort(Comparator.comparing((Camada c) -> !c.disponivel()).thenComparing(Camada::categoria).thenComparing(Camada::nome));
        return lista;
    }

    @Transactional(readOnly=true)
    public Optional<DadosCamada> dados(String codigo) {
        List<Localidade> municipios = this.localidadeRepository.findByTipoOrderByNomeAsc("MUNICIPIO");
        Map<Integer, Localidade> porCodigo = municipios.stream().collect(Collectors.toMap(Localidade::getCodigoIbge, Function.identity()));
        if (CAMADA_POPULACAO.equals(codigo)) {
            HashMap<String, Ponto> pontos = new HashMap<String, Ponto>();
            for (Localidade m : municipios) {
                if (m.getPopulacao() == null) continue;
                pontos.put(String.valueOf(m.getCodigoIbge()), new Ponto(BigDecimal.valueOf(m.getPopulacao()), null, m.getPopulacao()));
            }
            return Optional.of(new DadosCamada(this.camadaPopulacao(), pontos, this.agregarPorUf(pontos, porCodigo, 1)));
        }
        Optional<Indicador> encontrado = this.indicadorRepository.findByCodigo(codigo);
        if (encontrado.isEmpty()) {
            return Optional.empty();
        }
        Indicador indicador = encontrado.get();
        Camada camada = this.camadaDe(indicador);
        if (!camada.disponivel()) {
            return Optional.of(new DadosCamada(camada, Map.of(), Map.of()));
        }
        int fator = indicador.getFatorEfetivo();
        HashMap<String, Ponto> pontos = new HashMap<String, Ponto>();
        for (ValorIndicador v : this.valorRepository.findByIndicadorAndPeriodo(indicador, camada.periodo())) {
            BigDecimal taxa = indicador.isAdmitePerCapita() ? TaxaPerCapita.calcular(v.getValor(), v.getDenominadorPopulacional(), fator) : null;
            pontos.put(String.valueOf(v.getCodigoLocalidade()), new Ponto(v.getValor(), taxa, v.getDenominadorPopulacional()));
        }
        return Optional.of(new DadosCamada(camada, pontos, this.agregarPorUf(pontos, porCodigo, indicador.isAdmitePerCapita() ? fator : 0)));
    }

    @Transactional(readOnly=true)
    public Optional<PainelMunicipio> municipio(Integer codigoIbge) {
        Optional encontrada = this.localidadeRepository.findById(codigoIbge);
        if (encontrada.isEmpty() || !"MUNICIPIO".equals(((Localidade)encontrada.get()).getTipo())) {
            return Optional.empty();
        }
        Localidade m = (Localidade)encontrada.get();
        ArrayList<ItemPainel> saude = new ArrayList<ItemPainel>();
        ArrayList<ItemPainel> financeiro = new ArrayList<ItemPainel>();
        ArrayList<ItemPainel> economia = new ArrayList<ItemPainel>();
        block8: for (Indicador indicador : this.indicadorRepository.findAllByOrderByNomeAsc()) {
            List<ValorIndicador> serie = this.valorRepository.findByIndicadorAndCodigoLocalidadeOrderByPeriodoAsc(indicador, codigoIbge);
            if (serie.isEmpty()) continue;
            ValorIndicador ultimo = serie.get(serie.size() - 1);
            ItemPainel item = new ItemPainel(indicador.getCodigo(), indicador.getNome(), ultimo.getValor(), indicador.getUnidade(), indicador.isAdmitePerCapita() ? TaxaPerCapita.calcular(ultimo.getValor(), ultimo.getDenominadorPopulacional(), indicador.getFatorEfetivo()) : null, indicador.getUnidadePerCapita(), ultimo.getPeriodo(), ultimo.getSituacao() == SituacaoValor.PRELIMINAR, indicador.getFonte().getNome() + " (" + indicador.getFonte().getOrgao() + ")", indicador.getFonte().getUltimaSincronizacao());
            if (FinancasLocalidade.INDICADORES.contains(indicador.getCodigo())) continue;
            switch (this.categoriaDe(indicador.getFonte())) {
                case "Unidades de sa\u00fade": {
                    saude.add(item);
                    continue block8;
                }
                case "Financeiro": {
                    financeiro.add(item);
                    continue block8;
                }
            }
            economia.add(item);
        }
        List<SinalPainel> sinais = this.alertaRepository.findByCodigoLocalidadeOrderByCriadoEmDesc(codigoIbge).stream().map(a -> new SinalPainel(a.getTitulo(), a.getSeveridade().getRotulo(), a.getSituacao().getRotulo(), a.getRegra().getNome(), a.getCriadoEm())).toList();
        return Optional.of(new PainelMunicipio(m.getCodigoIbge(), m.getNome(), m.getSiglaUf(), m.getRegiao(), m.getPopulacao(), m.getAnoPopulacao(), saude, financeiro, economia, sinais, PLANEJADAS, this.financas(List.of(m), false)));
    }

    @Transactional(readOnly=true)
    public Optional<PainelUf> uf(Integer codigoUf) {
        Optional encontrada = this.localidadeRepository.findById(codigoUf);
        if (encontrada.isEmpty() || !"UF".equals(((Localidade)encontrada.get()).getTipo())) {
            return Optional.empty();
        }
        Localidade uf = (Localidade)encontrada.get();
        List<Localidade> municipios = this.localidadeRepository.findByTipoAndSiglaUfOrderByNomeAsc("MUNICIPIO", uf.getSiglaUf());
        Long populacao = municipios.stream().map(Localidade::getPopulacao).filter(Objects::nonNull).reduce(Long::sum).orElse(null);
        Set<Integer> codigos = municipios.stream().map(Localidade::getCodigoIbge).collect(Collectors.toSet());
        ArrayList<ItemPainel> saude = new ArrayList<ItemPainel>();
        List<Indicador> cnes = this.indicadorRepository.findAllByOrderByNomeAsc().stream().filter(i -> this.categoriaDe(i.getFonte()).equals("Unidades de sa\u00fade")).toList();
        if (!cnes.isEmpty() && !codigos.isEmpty()) {
            Map<Indicador, List<ValorIndicador>> porIndicador = this.valorRepository.deIndicadoresELocalidades(cnes, codigos).stream().collect(Collectors.groupingBy(ValorIndicador::getIndicador));
            for (Indicador indicador : cnes) {
                List<ValorIndicador> valores = porIndicador.getOrDefault(indicador, List.of());
                if (valores.isEmpty()) continue;
                String ultimo = valores.stream().map(ValorIndicador::getPeriodo).max(String::compareTo).orElseThrow();
                List<ValorIndicador> doPeriodo = valores.stream().filter(v -> v.getPeriodo().equals(ultimo)).toList();
                BigDecimal soma = doPeriodo.stream().map(ValorIndicador::getValor).reduce(BigDecimal.ZERO, BigDecimal::add);
                Long pop = doPeriodo.stream().map(ValorIndicador::getDenominadorPopulacional).filter(Objects::nonNull).reduce(Long::sum).orElse(null);
                saude.add(new ItemPainel(indicador.getCodigo(), indicador.getNome(), soma, indicador.getUnidade(), indicador.isAdmitePerCapita() ? TaxaPerCapita.calcular(soma, pop, indicador.getFatorEfetivo()) : null, indicador.getUnidadePerCapita(), ultimo, doPeriodo.stream().anyMatch(v -> v.getSituacao() == SituacaoValor.PRELIMINAR), indicador.getFonte().getNome() + " (" + indicador.getFonte().getOrgao() + ")", indicador.getFonte().getUltimaSincronizacao()));
            }
        }
        long sinais = this.alertaRepository.buscar(SituacaoAlerta.ABERTO, null, uf.getSiglaUf(), null, null, null, PageRequest.of(0, 1)).getTotalElements();
        return Optional.of(new PainelUf(uf.getCodigoIbge(), uf.getNome(), uf.getSiglaUf(), uf.getRegiao(), populacao, municipios.size(), this.financas(municipios, true), saude, sinais));
    }

    private FinancasLocalidade.Financas financas(List<Localidade> municipios, boolean somaDeEstado) {
        String observacao;
        List<Indicador> indicadores = FinancasLocalidade.INDICADORES.stream().map(this.indicadorRepository::findByCodigo).flatMap(Optional::stream).toList();
        FonteDados fonte = this.fonteRepository.findByCodigo("siconfi").orElse(null);
        String nomeFonte = fonte != null ? fonte.getNome() + " (" + fonte.getOrgao() + ")" : "SICONFI";
        Instant atualizacao = fonte != null ? fonte.getUltimaSincronizacao() : null;
        String string = observacao = somaDeEstado ? "Soma do que os munic\u00edpios do estado declararam ao Tesouro na DCA. N\u00e3o inclui a despesa do governo estadual, que \u00e9 declarada \u00e0 parte. Valores declarados, n\u00e3o auditados." : "Valores que o pr\u00f3prio munic\u00edpio declarou ao Tesouro na Declara\u00e7\u00e3o de Contas Anuais (DCA). N\u00e3o auditados. Despesa total exclui opera\u00e7\u00f5es entre \u00f3rg\u00e3os do pr\u00f3prio munic\u00edpio.";
        if (indicadores.isEmpty() || municipios.isEmpty()) {
            return new FinancasLocalidade.Financas(false, "Indicadores do SICONFI fora do cat\u00e1logo.", List.of(), nomeFonte, atualizacao, observacao);
        }
        HashMap populacao = new HashMap();
        municipios.forEach(m -> {
            if (m.getPopulacao() != null) {
                populacao.put(m.getCodigoIbge(), m.getPopulacao());
            }
        });
        List<FinancasLocalidade.Linha> linhas = this.valorRepository.deIndicadoresELocalidades(indicadores, municipios.stream().map(Localidade::getCodigoIbge).toList()).stream().map(v -> new FinancasLocalidade.Linha(v.getIndicador().getCodigo(), v.getCodigoLocalidade(), v.getPeriodo(), v.getValor(), v.getDenominadorPopulacional() != null ? v.getDenominadorPopulacional() : (Long)populacao.get(v.getCodigoLocalidade()))).toList();
        HashMap<String, String> nomes = new HashMap<String, String>();
        for (Indicador i : indicadores) {
            nomes.put(i.getCodigo(), i.getNome().replaceFirst("^Sa\u00fade: ", "").replaceFirst(" \\(pago\\)$", "").replaceFirst("^Repasse SUS da Uni\u00e3o: ", ""));
        }
        List<FinancasLocalidade.Exercicio> exercicios = FinancasLocalidade.agregar(linhas, municipios.size(), nomes);
        String motivo = null;
        if (exercicios.isEmpty()) {
            motivo = atualizacao == null ? "O SICONFI ainda n\u00e3o foi sincronizado com sucesso." : (somaDeEstado ? "Nenhum munic\u00edpio do estado tem declara\u00e7\u00e3o importada." : "O munic\u00edpio n\u00e3o entregou a DCA nos exerc\u00edcios importados.");
        }
        return new FinancasLocalidade.Financas(!exercicios.isEmpty(), motivo, exercicios, nomeFonte, atualizacao, observacao);
    }

    @Transactional(readOnly=true)
    public Map<String, Object> resumoNacional() {
        List<String> periodos;
        LinkedHashMap<String, Object> resumo = new LinkedHashMap<String, Object>();
        resumo.put("municipios", this.localidadeRepository.countByTipo("MUNICIPIO"));
        long estabelecimentos = 0L;
        String periodoCnes = null;
        boolean algumCnes = false;
        for (Indicador indicador : this.indicadorRepository.findAllByOrderByNomeAsc()) {
            String ultimo;
            BigDecimal soma;
            List<String> periodos2;
            if (!"cnes".equals(indicador.getFonte().getCodigo()) || (periodos2 = this.valorRepository.periodosDisponiveis(indicador)).isEmpty() || (soma = this.valorRepository.somaNoPeriodo(indicador, ultimo = periodos2.get(periodos2.size() - 1))) == null) continue;
            estabelecimentos += soma.longValue();
            periodoCnes = ultimo;
            algumCnes = true;
        }
        resumo.put("estabelecimentosMonitorados", algumCnes ? Long.valueOf(estabelecimentos) : null);
        resumo.put("periodoCnes", periodoCnes);
        resumo.put("sinaisAbertos", this.alertaRepository.countBySituacao(SituacaoAlerta.ABERTO));
        BigDecimal pago = null;
        String exercicio = null;
        Optional<Indicador> despesaPaga = this.indicadorRepository.findByCodigo("despesa-saude-paga");
        if (despesaPaga.isPresent() && !(periodos = this.valorRepository.periodosDisponiveis(despesaPaga.get())).isEmpty()) {
            exercicio = periodos.get(periodos.size() - 1);
            pago = this.valorRepository.somaNoPeriodo(despesaPaga.get(), exercicio);
        }
        resumo.put("recursosSaude", pago);
        resumo.put("exercicioRecursos", exercicio);
        resumo.put("transferencias", null);
        resumo.put("contratosMonitorados", null);
        return resumo;
    }

    private Camada camadaDe(Indicador indicador) {
        List<String> periodos = this.valorRepository.periodosDisponiveis(indicador);
        String ultimo = periodos.isEmpty() ? null : periodos.get(periodos.size() - 1);
        FonteDados fonte = indicador.getFonte();
        String categoria = this.categoriaDe(fonte);
        long comDado = ultimo == null ? 0L : (long)this.valorRepository.findByIndicadorAndPeriodo(indicador, ultimo).size();
        String string = indicador.getCodigo();
        String string2 = indicador.getNome();
        boolean bl = ultimo != null;
        String string3 = ultimo == null ? "Fonte catalogada e integrada, mas ainda n\u00e3o sincronizada." : null;
        String string4 = fonte.getStatus().getRotulo();
        String string5 = indicador.getUnidade();
        String string6 = indicador.isAdmitePerCapita() ? indicador.getUnidadePerCapita() : indicador.getUnidade();
        boolean bl2 = indicador.isAdmitePerCapita();
        return new Camada(string, string2, categoria, bl, string3, string4, string5, string6, bl2, switch (categoria) {
            case "Unidades de sa\u00fade" -> "Mais escuro = menos unidades por habitante; mais claro = mais oferta.";
            case "Financeiro" -> "Mais claro = mais despesa declarada por habitante. Valor declarado pelo munic\u00edpio, n\u00e3o auditado.";
            default -> "Mais claro = valor maior por habitante.";
        }, fonte.getNome(), fonte.getOrgao(), ultimo, ultimo != null && this.valorRepository.existsByIndicadorAndPeriodoAndSituacao(indicador, ultimo, SituacaoValor.PRELIMINAR), fonte.getUltimaSincronizacao(), comDado);
    }

    private String categoriaDe(FonteDados fonte) {
        if (fonte.getCategoria() == CategoriaFonte.SAUDE_DATASUS) {
            return "Unidades de sa\u00fade";
        }
        if (fonte.getCategoria() == CategoriaFonte.TESOURO_NACIONAL) {
            return "Financeiro";
        }
        return "Economia";
    }

    private Camada camadaPopulacao() {
        FonteDados fonte = this.fonteRepository.findByCodigo("ibge-localidades").orElse(null);
        long comDado = this.localidadeRepository.findByTipoOrderByNomeAsc("MUNICIPIO").stream().filter(l -> l.getPopulacao() != null).count();
        Integer ano = this.localidadeRepository.findByTipoOrderByNomeAsc("MUNICIPIO").stream().map(Localidade::getAnoPopulacao).filter(Objects::nonNull).findFirst().orElse(null);
        return new Camada(CAMADA_POPULACAO, "Popula\u00e7\u00e3o residente estimada", "Territ\u00f3rio", comDado > 0L, comDado > 0L ? null : "Base territorial ainda n\u00e3o sincronizada.", fonte != null ? fonte.getStatus().getRotulo() : null, "Habitantes", "Habitantes", false, "Mais claro = mais habitantes.", fonte != null ? fonte.getNome() : "IBGE", "IBGE", ano != null ? String.valueOf(ano) : null, false, fonte != null ? fonte.getUltimaSincronizacao() : null, comDado);
    }

    private Map<String, Ponto> agregarPorUf(Map<String, Ponto> pontos, Map<Integer, Localidade> municipios, int fator) {
        HashMap<Integer, BigDecimal> valor = new HashMap<Integer, BigDecimal>();
        HashMap<Integer, Long> populacao = new HashMap<Integer, Long>();
        for (Map.Entry<String, Ponto> e : pontos.entrySet()) {
            Localidade m = municipios.get(Integer.valueOf(e.getKey()));
            if (m == null || m.getCodigoUf() == null) continue;
            valor.merge(m.getCodigoUf(), e.getValue().valor(), BigDecimal::add);
            if (e.getValue().populacao() == null) continue;
            populacao.merge(m.getCodigoUf(), e.getValue().populacao(), Long::sum);
        }
        HashMap<String, Ponto> ufs = new HashMap<String, Ponto>();
        for (Map.Entry e : valor.entrySet()) {
            Long pop = (Long)populacao.get(e.getKey());
            ufs.put(String.valueOf(e.getKey()), new Ponto((BigDecimal)e.getValue(), fator > 0 ? TaxaPerCapita.calcular((BigDecimal)e.getValue(), pop, fator) : null, pop));
        }
        return ufs;
    }

    public record Camada(String codigo, String nome, String categoria, boolean disponivel, String motivo, String statusFonte, String unidade, String unidadeCor, boolean usaTaxa, String leitura, String fonte, String orgao, String periodo, boolean preliminar, Instant ultimaAtualizacao, long municipiosComDado) {
    }

    public record CamadaPlanejada(String codigo, String nome, String categoria, String codigoFonte, String motivo) {
    }

    public record Ponto(BigDecimal valor, BigDecimal taxa, Long populacao) {
    }

    public record DadosCamada(Camada camada, Map<String, Ponto> municipios, Map<String, Ponto> ufs) {
    }

    public record ItemPainel(String codigo, String nome, BigDecimal valor, String unidade, BigDecimal taxa, String unidadeTaxa, String periodo, boolean preliminar, String fonte, Instant ultimaAtualizacao) {
    }

    public record PainelMunicipio(Integer codigoIbge, String nome, String siglaUf, String regiao, Long populacao, Integer anoPopulacao, List<ItemPainel> saude, List<ItemPainel> financeiro, List<ItemPainel> economia, List<SinalPainel> sinais, List<CamadaPlanejada> indisponiveis, FinancasLocalidade.Financas financas) {
    }

    public record PainelUf(Integer codigoIbge, String nome, String siglaUf, String regiao, Long populacao, int municipios, FinancasLocalidade.Financas financas, List<ItemPainel> saude, long sinaisAbertos) {
    }

    public record SinalPainel(String titulo, String severidade, String situacao, String regra, Instant criadoEm) {
    }
}

