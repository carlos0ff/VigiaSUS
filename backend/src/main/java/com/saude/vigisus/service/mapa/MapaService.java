package com.saude.vigisus.service.mapa;

import com.saude.vigisus.domain.alerta.AlertaMonitoramento;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Monta as camadas do mapa a partir dos indicadores e da base territorial.
 *
 * <p>Cada camada vem com a procedência ao lado do número: fonte, órgão,
 * período e data da última sincronização. Camadas cuja fonte ainda não tem
 * ingestão — recursos, transferências, contratos — são listadas como
 * indisponíveis, com o motivo e o status real da fonte no catálogo. O mapa as
 * mostra desabilitadas; nenhuma é preenchida com valor ilustrativo.</p>
 *
 * <p>A cor do mapa usa a taxa por habitantes sempre que o indicador a admite.
 * Pintar contagens absolutas destacaria só as capitais: São Paulo sempre terá
 * mais hospitais que Borá, e isso não diz nada sobre a oferta de cada uma.</p>
 */
@Service
public class MapaService {

    /** Camada sintética da população, que vem da base territorial e não de um indicador. */
    public static final String CAMADA_POPULACAO = "populacao";

    /**
     * Camadas pedidas para o painel de fiscalização que ainda não têm fonte
     * importada. Cada uma aponta para a fonte do catálogo que a alimentaria.
     */
    private static final List<CamadaPlanejada> PLANEJADAS = List.of(
            new CamadaPlanejada("transferencias-fundo-a-fundo", "Transferências fundo a fundo", "Financeiro", "fns",
                    "O Fundo Nacional de Saúde ainda não está no catálogo de fontes, e seus repasses não são importados."),
            new CamadaPlanejada("contratos", "Contratos e licitações", "Fiscalização", "comprasnet",
                    "As compras públicas ainda não são importadas."),
            new CamadaPlanejada("fornecedores", "Fornecedores e empresas", "Fiscalização", "rfb-cnpj",
                    "O cadastro de CNPJ da Receita Federal é distribuído em arquivos de dezenas de gigabytes e ainda não é importado."),
            new CamadaPlanejada("sancoes", "Empresas sancionadas (CEIS/CNEP)", "Fiscalização", "cgu-ceis",
                    "Exige chave de acesso ao Portal da Transparência, ainda não configurada."));

    private final IndicadorRepository indicadorRepository;
    private final ValorIndicadorRepository valorRepository;
    private final LocalidadeRepository localidadeRepository;
    private final FonteDadosRepository fonteRepository;
    private final AlertaMonitoramentoRepository alertaRepository;

    public MapaService(IndicadorRepository indicadorRepository,
                       ValorIndicadorRepository valorRepository,
                       LocalidadeRepository localidadeRepository,
                       FonteDadosRepository fonteRepository,
                       AlertaMonitoramentoRepository alertaRepository) {
        this.indicadorRepository = indicadorRepository;
        this.valorRepository = valorRepository;
        this.localidadeRepository = localidadeRepository;
        this.fonteRepository = fonteRepository;
        this.alertaRepository = alertaRepository;
    }

    // ─── Contratos da API ───────────────────────────────────────────────────

    /**
     * Uma camada selecionável.
     *
     * @param codigo             identificador da camada
     * @param nome               nome exibido
     * @param categoria          grupo no seletor de camadas
     * @param disponivel         se há dado para pintar o mapa
     * @param motivo             por que não há dado, quando indisponível
     * @param statusFonte        status da fonte no catálogo
     * @param unidade            unidade do valor bruto
     * @param unidadeCor         unidade do valor usado na cor (taxa ou bruto)
     * @param usaTaxa            se a cor usa a taxa por habitantes
     * @param leitura            como interpretar a escala de cor
     * @param fonte              nome da fonte de origem
     * @param orgao              órgão responsável
     * @param periodo            período exibido
     * @param preliminar         se o período ainda pode mudar na fonte
     * @param ultimaAtualizacao  última sincronização da fonte
     * @param municipiosComDado  municípios com valor no período
     */
    public record Camada(String codigo, String nome, String categoria, boolean disponivel, String motivo,
                         String statusFonte, String unidade, String unidadeCor, boolean usaTaxa, String leitura,
                         String fonte, String orgao, String periodo, boolean preliminar,
                         Instant ultimaAtualizacao, long municipiosComDado) {
    }

    /**
     * Valor de uma localidade numa camada.
     *
     * @param valor valor bruto
     * @param taxa  valor por {@code fator} habitantes, quando aplicável
     * @param populacao denominador usado
     */
    public record Ponto(BigDecimal valor, BigDecimal taxa, Long populacao) {
    }

    /**
     * Dados de uma camada para pintar o mapa.
     *
     * @param camada     metadados e procedência
     * @param municipios valor por código IBGE de 7 dígitos
     * @param ufs        valor agregado por código IBGE da UF
     */
    public record DadosCamada(Camada camada, Map<String, Ponto> municipios, Map<String, Ponto> ufs) {
    }

    /**
     * Painel lateral de um município.
     *
     * @param codigoIbge      código IBGE
     * @param nome            nome do município
     * @param siglaUf         unidade federativa
     * @param regiao          região
     * @param populacao       população estimada
     * @param anoPopulacao    ano da estimativa
     * @param saude           unidades de saúde por categoria
     * @param financeiro      despesa em saúde declarada ao Tesouro
     * @param economia        indicadores econômicos
     * @param sinais          alertas de monitoramento da localidade
     * @param indisponiveis   blocos pedidos que ainda não têm fonte importada
     */
    public record PainelMunicipio(Integer codigoIbge, String nome, String siglaUf, String regiao,
                                  Long populacao, Integer anoPopulacao,
                                  List<ItemPainel> saude, List<ItemPainel> financeiro, List<ItemPainel> economia,
                                  List<SinalPainel> sinais, List<CamadaPlanejada> indisponiveis,
                                  FinancasLocalidade.Financas financas) {
    }

    /**
     * Painel de um estado: soma dos municípios dele.
     *
     * @param codigoIbge     código IBGE de 2 dígitos
     * @param nome           nome do estado
     * @param siglaUf        sigla
     * @param regiao         região
     * @param populacao      soma da população dos municípios
     * @param municipios     quantos municípios o estado tem
     * @param financas       despesa total e em saúde declaradas pelos municípios
     * @param saude          unidades de saúde somadas, no período mais recente
     * @param sinaisAbertos  sinais ainda abertos em municípios do estado
     */
    public record PainelUf(Integer codigoIbge, String nome, String siglaUf, String regiao, Long populacao,
                           int municipios, FinancasLocalidade.Financas financas, List<ItemPainel> saude,
                           long sinaisAbertos) {
    }

    /**
     * @param codigo            código do indicador
     * @param nome              nome do indicador
     * @param valor             valor bruto no período
     * @param unidade           unidade do valor bruto
     * @param taxa              taxa por habitantes, quando aplicável
     * @param unidadeTaxa       unidade da taxa
     * @param periodo           período do valor
     * @param preliminar        se o valor ainda pode mudar
     * @param fonte             fonte de origem
     * @param ultimaAtualizacao última sincronização da fonte
     */
    public record ItemPainel(String codigo, String nome, BigDecimal valor, String unidade, BigDecimal taxa,
                             String unidadeTaxa, String periodo, boolean preliminar, String fonte,
                             Instant ultimaAtualizacao) {
    }

    /**
     * @param titulo     resumo do sinal
     * @param severidade prioridade sugerida
     * @param situacao   estágio da investigação
     * @param regra      regra que o gerou
     * @param criadoEm   quando foi gerado
     */
    public record SinalPainel(String titulo, String severidade, String situacao, String regra, Instant criadoEm) {
    }

    /**
     * Camada pedida que ainda não tem ingestão.
     *
     * @param codigo      identificador
     * @param nome        nome exibido
     * @param categoria   grupo no seletor
     * @param codigoFonte fonte do catálogo que a alimentaria
     * @param motivo      por que ainda não está disponível
     */
    public record CamadaPlanejada(String codigo, String nome, String categoria, String codigoFonte, String motivo)
    {

    }

    // ─── Operações ──────────────────────────────────────────────────────────

    /**
     * @return todas as camadas, disponíveis primeiro, e as planejadas com o motivo
     */
    @Transactional(readOnly = true)
    public List<Camada> camadas() {
        List<Camada> lista = new ArrayList<>();

        for (Indicador indicador : indicadorRepository.findAllByOrderByNomeAsc()) {
            if (indicador.getNivelTerritorial() == null
                    || !"MUNICIPIO".equals(indicador.getNivelTerritorial().name())) continue;
            lista.add(camadaDe(indicador));
        }

        lista.add(camadaPopulacao());

        Map<String, FonteDados> fontes = fonteRepository.findAll().stream()
                .collect(Collectors.toMap(FonteDados::getCodigo, Function.identity()));
                
        for (CamadaPlanejada p : PLANEJADAS) {
            FonteDados fonte = fontes.get(p.codigoFonte());
            lista.add(new Camada(p.codigo(), p.nome(), p.categoria(), false, p.motivo(),
                    fonte != null ? fonte.getStatus().getRotulo() : "Fora do catálogo",
                    null, null, false, null,
                    fonte != null ? fonte.getNome() : null, fonte != null ? fonte.getOrgao() : null,
                    null, false, null, 0));
        }

        lista.sort(Comparator.comparing((Camada c) -> !c.disponivel())
                .thenComparing(Camada::categoria)
                .thenComparing(Camada::nome));
        return lista;
    }

    /**
     * Valores de uma camada por município e por UF, no período mais recente.
     *
     * @param codigo código da camada
     * @return os dados, ou vazio se a camada não existir ou não tiver dado
     */
    @Transactional(readOnly = true)
    public Optional<DadosCamada> dados(String codigo) {
        List<Localidade> municipios = localidadeRepository.findByTipoOrderByNomeAsc("MUNICIPIO");
        Map<Integer, Localidade> porCodigo = municipios.stream()
                .collect(Collectors.toMap(Localidade::getCodigoIbge, Function.identity()));

        if (CAMADA_POPULACAO.equals(codigo)) {
            Map<String, Ponto> pontos = new HashMap<>();
            for (Localidade m : municipios) {
                if (m.getPopulacao() != null) {
                    pontos.put(String.valueOf(m.getCodigoIbge()),
                            new Ponto(BigDecimal.valueOf(m.getPopulacao()), null, m.getPopulacao()));
                }
            }
            return Optional.of(new DadosCamada(camadaPopulacao(), pontos, agregarPorUf(pontos, porCodigo, 1)));
        }

        Optional<Indicador> encontrado = indicadorRepository.findByCodigo(codigo);
        if (encontrado.isEmpty()) return Optional.empty();

        Indicador indicador = encontrado.get();
        Camada camada = camadaDe(indicador);
        if (!camada.disponivel()) return Optional.of(new DadosCamada(camada, Map.of(), Map.of()));

        int fator = indicador.getFatorEfetivo();
        Map<String, Ponto> pontos = new HashMap<>();
        for (ValorIndicador v : valorRepository.findByIndicadorAndPeriodo(indicador, camada.periodo())) {
            BigDecimal taxa = indicador.isAdmitePerCapita()
                    ? TaxaPerCapita.calcular(v.getValor(), v.getDenominadorPopulacional(), fator)
                    : null;
            pontos.put(String.valueOf(v.getCodigoLocalidade()),
                    new Ponto(v.getValor(), taxa, v.getDenominadorPopulacional()));
        }

        return Optional.of(new DadosCamada(camada, pontos,
                agregarPorUf(pontos, porCodigo, indicador.isAdmitePerCapita() ? fator : 0)));
    }

    /**
     * Painel de um município com tudo que a plataforma tem sobre ele.
     *
     * @param codigoIbge código IBGE de 7 dígitos
     * @return o painel, ou vazio se o município não estiver na base territorial
     */
    @Transactional(readOnly = true)
    public Optional<PainelMunicipio> municipio(Integer codigoIbge) {
        Optional<Localidade> encontrada = localidadeRepository.findById(codigoIbge);
        if (encontrada.isEmpty() || !"MUNICIPIO".equals(encontrada.get().getTipo())) return Optional.empty();
        Localidade m = encontrada.get();

        List<ItemPainel> saude = new ArrayList<>();
        List<ItemPainel> financeiro = new ArrayList<>();
        List<ItemPainel> economia = new ArrayList<>();

        for (Indicador indicador : indicadorRepository.findAllByOrderByNomeAsc()) {
            List<ValorIndicador> serie = valorRepository
                    .findByIndicadorAndCodigoLocalidadeOrderByPeriodoAsc(indicador, codigoIbge);
            if (serie.isEmpty()) continue;

            ValorIndicador ultimo = serie.get(serie.size() - 1);
            ItemPainel item = new ItemPainel(
                    indicador.getCodigo(), indicador.getNome(), ultimo.getValor(), indicador.getUnidade(),
                    indicador.isAdmitePerCapita()
                            ? TaxaPerCapita.calcular(ultimo.getValor(), ultimo.getDenominadorPopulacional(),
                                    indicador.getFatorEfetivo())
                            : null,
                    indicador.getUnidadePerCapita(), ultimo.getPeriodo(),
                    ultimo.getSituacao() == SituacaoValor.PRELIMINAR,
                    indicador.getFonte().getNome() + " (" + indicador.getFonte().getOrgao() + ")",
                    indicador.getFonte().getUltimaSincronizacao());

            // Os valores do SICONFI vão para o bloco de finanças, que os organiza por exercício.
            if (FinancasLocalidade.INDICADORES.contains(indicador.getCodigo())) continue;

            switch (categoriaDe(indicador.getFonte())) {
                case "Unidades de saúde" -> saude.add(item);
                case "Financeiro" -> financeiro.add(item);
                default -> economia.add(item);
            }
        }

        List<SinalPainel> sinais = alertaRepository.findByCodigoLocalidadeOrderByCriadoEmDesc(codigoIbge).stream()
                .map(a -> new SinalPainel(a.getTitulo(), a.getSeveridade().getRotulo(),
                        a.getSituacao().getRotulo(), a.getRegra().getNome(), a.getCriadoEm()))
                .toList();

        return Optional.of(new PainelMunicipio(m.getCodigoIbge(), m.getNome(), m.getSiglaUf(), m.getRegiao(),
                m.getPopulacao(), m.getAnoPopulacao(), saude, financeiro, economia, sinais, PLANEJADAS,
                financas(List.of(m), false)));
    }

    /**
     * Painel de um estado, somando os municípios dele.
     *
     * @param codigoUf código IBGE de 2 dígitos
     * @return o painel, ou vazio se a UF não estiver na base territorial
     */
    @Transactional(readOnly = true)
    public Optional<PainelUf> uf(Integer codigoUf) {
        Optional<Localidade> encontrada = localidadeRepository.findById(codigoUf);
        if (encontrada.isEmpty() || !"UF".equals(encontrada.get().getTipo())) return Optional.empty();
        Localidade uf = encontrada.get();

        List<Localidade> municipios = localidadeRepository
                .findByTipoAndSiglaUfOrderByNomeAsc("MUNICIPIO", uf.getSiglaUf());
        Long populacao = municipios.stream().map(Localidade::getPopulacao).filter(Objects::nonNull)
                .reduce(Long::sum).orElse(null);
        Set<Integer> codigos = municipios.stream().map(Localidade::getCodigoIbge).collect(Collectors.toSet());

        // Unidades de saúde: soma do período mais recente de cada indicador do CNES.
        List<ItemPainel> saude = new ArrayList<>();
        List<Indicador> cnes = indicadorRepository.findAllByOrderByNomeAsc().stream()
                .filter(i -> categoriaDe(i.getFonte()).equals("Unidades de saúde")).toList();
        if (!cnes.isEmpty() && !codigos.isEmpty()) {
            Map<Indicador, List<ValorIndicador>> porIndicador = valorRepository
                    .deIndicadoresELocalidades(cnes, codigos).stream()
                    .collect(Collectors.groupingBy(ValorIndicador::getIndicador));
            for (Indicador indicador : cnes) {
                List<ValorIndicador> valores = porIndicador.getOrDefault(indicador, List.of());
                if (valores.isEmpty()) continue;
                String ultimo = valores.stream().map(ValorIndicador::getPeriodo).max(String::compareTo).orElseThrow();
                List<ValorIndicador> doPeriodo = valores.stream().filter(v -> v.getPeriodo().equals(ultimo)).toList();
                BigDecimal soma = doPeriodo.stream().map(ValorIndicador::getValor).reduce(BigDecimal.ZERO, BigDecimal::add);
                Long pop = doPeriodo.stream().map(ValorIndicador::getDenominadorPopulacional).filter(Objects::nonNull)
                        .reduce(Long::sum).orElse(null);
                saude.add(new ItemPainel(indicador.getCodigo(), indicador.getNome(), soma, indicador.getUnidade(),
                        indicador.isAdmitePerCapita()
                                ? TaxaPerCapita.calcular(soma, pop, indicador.getFatorEfetivo()) : null,
                        indicador.getUnidadePerCapita(), ultimo,
                        doPeriodo.stream().anyMatch(v -> v.getSituacao() == SituacaoValor.PRELIMINAR),
                        indicador.getFonte().getNome() + " (" + indicador.getFonte().getOrgao() + ")",
                        indicador.getFonte().getUltimaSincronizacao()));
            }
        }

        long sinais = alertaRepository.buscar(SituacaoAlerta.ABERTO, null, uf.getSiglaUf(), null, null, null,
                org.springframework.data.domain.PageRequest.of(0, 1)).getTotalElements();

        return Optional.of(new PainelUf(uf.getCodigoIbge(), uf.getNome(), uf.getSiglaUf(), uf.getRegiao(),
                populacao, municipios.size(), financas(municipios, true), saude, sinais));
    }

    /** Despesa total e em saúde declaradas ao SICONFI por um conjunto de municípios. */
    private FinancasLocalidade.Financas financas(List<Localidade> municipios, boolean somaDeEstado) {
        List<Indicador> indicadores = FinancasLocalidade.INDICADORES.stream()
                .map(indicadorRepository::findByCodigo).flatMap(Optional::stream).toList();
        FonteDados fonte = fonteRepository.findByCodigo("siconfi").orElse(null);
        String nomeFonte = fonte != null ? fonte.getNome() + " (" + fonte.getOrgao() + ")" : "SICONFI";
        Instant atualizacao = fonte != null ? fonte.getUltimaSincronizacao() : null;
        String observacao = somaDeEstado
                ? "Soma do que os municípios do estado declararam ao Tesouro na DCA. Não inclui a despesa do "
                  + "governo estadual, que é declarada à parte. Valores declarados, não auditados."
                : "Valores que o próprio município declarou ao Tesouro na Declaração de Contas Anuais (DCA). "
                  + "Não auditados. Despesa total exclui operações entre órgãos do próprio município.";

        if (indicadores.isEmpty() || municipios.isEmpty()) {
            return new FinancasLocalidade.Financas(false, "Indicadores do SICONFI fora do catálogo.", List.of(),
                    nomeFonte, atualizacao, observacao);
        }

        Map<Integer, Long> populacao = new HashMap<>();
        municipios.forEach(m -> { if (m.getPopulacao() != null) populacao.put(m.getCodigoIbge(), m.getPopulacao()); });
        List<FinancasLocalidade.Linha> linhas = valorRepository.deIndicadoresELocalidades(indicadores,
                        municipios.stream().map(Localidade::getCodigoIbge).toList()).stream()
                .map(v -> new FinancasLocalidade.Linha(v.getIndicador().getCodigo(), v.getCodigoLocalidade(),
                        v.getPeriodo(), v.getValor(),
                        v.getDenominadorPopulacional() != null ? v.getDenominadorPopulacional()
                                : populacao.get(v.getCodigoLocalidade())))
                .toList();

        Map<String, String> nomes = new HashMap<>();
        for (Indicador i : indicadores) {
            nomes.put(i.getCodigo(), i.getNome().replaceFirst("^Saúde: ", "").replaceFirst(" \\(pago\\)$", "")
                    .replaceFirst("^Repasse SUS da União: ", ""));
        }

        List<FinancasLocalidade.Exercicio> exercicios = FinancasLocalidade.agregar(linhas, municipios.size(), nomes);
        String motivo = null;
        if (exercicios.isEmpty()) {
            motivo = atualizacao == null
                    ? "O SICONFI ainda não foi sincronizado com sucesso."
                    : somaDeEstado ? "Nenhum município do estado tem declaração importada."
                                   : "O município não entregou a DCA nos exercícios importados.";
        }
        return new FinancasLocalidade.Financas(!exercicios.isEmpty(), motivo, exercicios, nomeFonte, atualizacao,
                observacao);
    }

    /**
     * Números nacionais para os cards acima do mapa.
     *
     * @return totais calculados sobre os dados importados; nulos onde não há fonte
     */
    @Transactional(readOnly = true)
    public Map<String, Object> resumoNacional() {
        Map<String, Object> resumo = new LinkedHashMap<>();
        resumo.put("municipios", localidadeRepository.countByTipo("MUNICIPIO"));

        long estabelecimentos = 0;
        String periodoCnes = null;
        boolean algumCnes = false;
        for (Indicador indicador : indicadorRepository.findAllByOrderByNomeAsc()) {
            if (!"cnes".equals(indicador.getFonte().getCodigo())) continue;
            List<String> periodos = valorRepository.periodosDisponiveis(indicador);
            if (periodos.isEmpty()) continue;
            String ultimo = periodos.get(periodos.size() - 1);
            BigDecimal soma = valorRepository.somaNoPeriodo(indicador, ultimo);
            if (soma != null) {
                estabelecimentos += soma.longValue();
                periodoCnes = ultimo;
                algumCnes = true;
            }
        }
        resumo.put("estabelecimentosMonitorados", algumCnes ? estabelecimentos : null);
        resumo.put("periodoCnes", periodoCnes);
        resumo.put("sinaisAbertos", alertaRepository.countBySituacao(SituacaoAlerta.ABERTO));

        // Soma do que os municípios declararam ter pago em saúde no exercício
        // mais recente. Nulo enquanto o SICONFI não tiver sido sincronizado.
        BigDecimal pago = null;
        String exercicio = null;
        Optional<Indicador> despesaPaga = indicadorRepository.findByCodigo("despesa-saude-paga");
        if (despesaPaga.isPresent()) {
            List<String> periodos = valorRepository.periodosDisponiveis(despesaPaga.get());
            if (!periodos.isEmpty()) {
                exercicio = periodos.get(periodos.size() - 1);
                pago = valorRepository.somaNoPeriodo(despesaPaga.get(), exercicio);
            }
        }
        resumo.put("recursosSaude", pago);
        resumo.put("exercicioRecursos", exercicio);
        // Sem fonte importada, estes ficam nulos e o card diz por quê.
        resumo.put("transferencias", null);
        resumo.put("contratosMonitorados", null);
        return resumo;
    }

    // ─── Apoio ──────────────────────────────────────────────────────────────

    private Camada camadaDe(Indicador indicador) {
        List<String> periodos = valorRepository.periodosDisponiveis(indicador);
        String ultimo = periodos.isEmpty() ? null : periodos.get(periodos.size() - 1);
        FonteDados fonte = indicador.getFonte();
        String categoria = categoriaDe(fonte);

        long comDado = ultimo == null ? 0 : valorRepository.findByIndicadorAndPeriodo(indicador, ultimo).size();

        return new Camada(
                indicador.getCodigo(), indicador.getNome(), categoria,
                ultimo != null,
                ultimo == null ? "Fonte catalogada e integrada, mas ainda não sincronizada." : null,
                fonte.getStatus().getRotulo(),
                indicador.getUnidade(),
                indicador.isAdmitePerCapita() ? indicador.getUnidadePerCapita() : indicador.getUnidade(),
                indicador.isAdmitePerCapita(),
                switch (categoria) {
                    case "Unidades de saúde" -> "Mais escuro = menos unidades por habitante; mais claro = mais oferta.";
                    case "Financeiro" -> "Mais claro = mais despesa declarada por habitante. Valor declarado pelo município, não auditado.";
                    default -> "Mais claro = valor maior por habitante.";
                },
                fonte.getNome(), fonte.getOrgao(), ultimo,
                ultimo != null && valorRepository.existsByIndicadorAndPeriodoAndSituacao(
                        indicador, ultimo, SituacaoValor.PRELIMINAR),
                fonte.getUltimaSincronizacao(), comDado);
    }

    /** Grupo da camada no seletor, conforme a natureza da fonte. */
    private String categoriaDe(FonteDados fonte) {
        if (fonte.getCategoria() == CategoriaFonte.SAUDE_DATASUS) return "Unidades de saúde";
        if (fonte.getCategoria() == CategoriaFonte.TESOURO_NACIONAL) return "Financeiro";
        return "Economia";
    }

    private Camada camadaPopulacao() {
        FonteDados fonte = fonteRepository.findByCodigo("ibge-localidades").orElse(null);
        long comDado = localidadeRepository.findByTipoOrderByNomeAsc("MUNICIPIO").stream()
                .filter(l -> l.getPopulacao() != null).count();
        Integer ano = localidadeRepository.findByTipoOrderByNomeAsc("MUNICIPIO").stream()
                .map(Localidade::getAnoPopulacao).filter(Objects::nonNull).findFirst().orElse(null);

        return new Camada(CAMADA_POPULACAO, "População residente estimada", "Território", comDado > 0,
                comDado > 0 ? null : "Base territorial ainda não sincronizada.",
                fonte != null ? fonte.getStatus().getRotulo() : null,
                "Habitantes", "Habitantes", false, "Mais claro = mais habitantes.",
                fonte != null ? fonte.getNome() : "IBGE", "IBGE", ano != null ? String.valueOf(ano) : null,
                false, fonte != null ? fonte.getUltimaSincronizacao() : null, comDado);
    }

    /**
     * Soma os municípios de cada UF e recalcula a taxa sobre a população somada.
     *
     * <p>A taxa da UF não é a média das taxas municipais: isso daria a um
     * município de 800 habitantes o mesmo peso da capital. Soma-se o
     * numerador e o denominador, e divide-se uma vez.</p>
     */
    private Map<String, Ponto> agregarPorUf(Map<String, Ponto> pontos, Map<Integer, Localidade> municipios, int fator) {
        Map<Integer, BigDecimal> valor = new HashMap<>();
        Map<Integer, Long> populacao = new HashMap<>();

        for (Map.Entry<String, Ponto> e : pontos.entrySet()) {
            Localidade m = municipios.get(Integer.valueOf(e.getKey()));
            if (m == null || m.getCodigoUf() == null) continue;
            valor.merge(m.getCodigoUf(), e.getValue().valor(), BigDecimal::add);
            if (e.getValue().populacao() != null) populacao.merge(m.getCodigoUf(), e.getValue().populacao(), Long::sum);
        }

        Map<String, Ponto> ufs = new HashMap<>();
        for (Map.Entry<Integer, BigDecimal> e : valor.entrySet()) {
            Long pop = populacao.get(e.getKey());
            ufs.put(String.valueOf(e.getKey()), new Ponto(e.getValue(),
                    fator > 0 ? TaxaPerCapita.calcular(e.getValue(), pop, fator) : null, pop));
        }
        return ufs;
    }
}
