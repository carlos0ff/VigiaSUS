package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saude.vigisus.service.fonte.ConsultasPublicasAdapter.Consulta;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Fontes do Banco Central: séries do SGS e conjuntos da API Olinda.
 *
 * <p>Códigos e nomes conferidos no Portal de Dados Abertos do BCB
 * (dadosabertos.bcb.gov.br/dataset/{código}-sgs) em 19/11/2026. As séries
 * do SGS importam o ano anterior e o corrente, para haver base de comparação.
 * Na Olinda, o período mais recente é procurado de trás para a frente, porque
 * cada conjunto é publicado com atraso diferente.</p>
 */
@Configuration
public class FontesBcbConfig {

    private static final ZoneId BRASILIA = ZoneId.of("America/Sao_Paulo");
    private static final String SGS = "https://api.bcb.gov.br/dados/serie/bcdata.sgs.";
    private static final String OLINDA = "https://olinda.bcb.gov.br/olinda/servico/";
    private static final DateTimeFormatter DATA_SGS = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final RegistroFonteStore store;
    private final ObjectMapper mapper;

    public FontesBcbConfig(RegistroFonteStore store, ObjectMapper mapper) {
        this.store = store;
        this.mapper = mapper;
    }

    private static LocalDate hoje() {
        return LocalDate.now(BRASILIA);
    }

    private static Supplier<String> anoCorrente() {
        return () -> String.valueOf(hoje().getYear());
    }

    /** Série do SGS: ano anterior e corrente, com código, nome e unidade gravados em cada linha. */
    static Consulta serie(int codigo, String nome, String unidade, String periodicidade) {
        Map<String, String> rotulos = new LinkedHashMap<>();
        rotulos.put("serie", String.valueOf(codigo));
        rotulos.put("nome", nome);
        rotulos.put("unidade", unidade);
        rotulos.put("periodicidade", periodicidade);
        return new Consulta("sgs-" + codigo, () -> List.of(URI.create(SGS + codigo + "/dados?formato=json&dataInicial=01/01/"
                + (hoje().getYear() - 1) + "&dataFinal=" + hoje().format(DATA_SGS))),
                "", List.of("data"), List.of("data", "valor"), rotulos, 60);
    }

    /** Função da Olinda com um parâmetro textual; o valor vai entre aspas simples, como pede o serviço. */
    static URI olinda(String servico, String funcao, String parametro, String valor, boolean texto) {
        String v = texto ? "'" + valor + "'" : valor;
        return URI.create(OLINDA + servico + "/versao/v1/odata/" + funcao + "(" + parametro + "=@" + parametro + ")?@"
                + parametro + "=" + URLEncoder.encode(v, StandardCharsets.UTF_8) + "&$format=json&$top=200000");
    }

    /** Últimos meses, do mais recente para o mais antigo, a partir do anterior ao corrente. */
    static List<YearMonth> mesesRecentes(int quantidade) {
        List<YearMonth> meses = new ArrayList<>();
        YearMonth m = YearMonth.from(hoje()).minusMonths(1);
        for (int i = 0; i < quantidade; i++) meses.add(m.minusMonths(i));
        return meses;
    }

    /** Fins de trimestre já encerrados, do mais recente para o mais antigo. */
    static List<YearMonth> trimestresRecentes(int quantidade) {
        List<YearMonth> trimestres = new ArrayList<>();
        YearMonth m = YearMonth.from(hoje()).minusMonths(1);
        while (m.getMonthValue() % 3 != 0) m = m.minusMonths(1);
        for (int i = 0; i < quantidade; i++) trimestres.add(m.minusMonths(3L * i));
        return trimestres;
    }

    @Bean
    public FonteAdapter bcbBaseMonetaria() {
        String unidade = "R$ mil (milhares de unidades monetárias correntes)";
        return new ConsultasPublicasAdapter("bcb-base-monetaria", List.of(
                serie(1788, "BM - Base monetária restrita (saldo em final de período)", unidade, "Mensal"),
                serie(27791, "Meios de pagamento - M1 (saldo em final de período)", unidade, "Mensal"),
                serie(27810, "Meios de pagamento amplos - M2 (saldo em final de período)", unidade, "Mensal"),
                serie(27813, "Meios de pagamento amplos - M3 (saldo em final de período)", unidade, "Mensal"),
                serie(27815, "Meios de pagamento amplos - M4 (saldo em final de período)", unidade, "Mensal")),
                anoCorrente(), store, mapper);
    }

    @Bean
    public FonteAdapter bcbCredito() {
        return new ConsultasPublicasAdapter("bcb-credito", List.of(
                serie(20539, "Saldo da carteira de crédito - Total", "R$ milhões", "Mensal"),
                serie(21082, "Inadimplência da carteira de crédito - Total", "% da carteira com atraso acima de 90 dias", "Mensal"),
                serie(20786, "Spread médio das operações de crédito com recursos livres - Total", "pontos percentuais ao ano", "Mensal")),
                anoCorrente(), store, mapper);
    }

    @Bean
    public FonteAdapter bcbReservas() {
        return new ConsultasPublicasAdapter("bcb-reservas", List.of(
                serie(13621, "Reservas internacionais - conceito caixa", "US$ milhões", "Diária"),
                serie(3546, "Reservas internacionais - conceito liquidez - Total", "US$ milhões", "Mensal")),
                anoCorrente(), store, mapper);
    }

    @Bean
    public FonteAdapter bcbPix() {
        Consulta transacoes = new Consulta("pix-transacoes",
                () -> mesesRecentes(4).stream().map(m -> olinda("Pix_DadosAbertos", "EstatisticasTransacoesPix",
                        "Database", m.format(DateTimeFormatter.ofPattern("yyyyMM")), true)).toList(),
                "value",
                List.of("AnoMes", "PAG_PFPJ", "REC_PFPJ", "PAG_REGIAO", "REC_REGIAO", "PAG_IDADE", "REC_IDADE",
                        "FORMAINICIACAO", "NATUREZA", "FINALIDADE"),
                List.of("AnoMes", "VALOR", "QUANTIDADE"),
                Map.of("conjunto", "Estatísticas de transações PIX (valor em R$)"), 180);
        Consulta chaves = new Consulta("pix-chaves",
                () -> mesesRecentes(4).stream().map(m -> olinda("Pix_DadosAbertos", "ChavesPix", "Data",
                        m.atEndOfMonth().toString(), true)).toList(),
                "value", List.of("Data", "ISPB", "NaturezaUsuario", "TipoChave"),
                List.of("Data", "ISPB", "TipoChave", "qtdChaves"),
                Map.of("conjunto", "Chaves PIX cadastradas no DICT, por participante"), 180);
        return new ConsultasPublicasAdapter("bcb-pix", List.of(transacoes, chaves), anoCorrente(), store, mapper);
    }

    @Bean
    public FonteAdapter bcbMeiosPagamento() {
        Consulta trimestral = new Consulta("meios-pagamento-trimestral",
                () -> List.of(olinda("MPV_DadosAbertos", "MeiosdePagamentosTrimestralDA", "trimestre",
                        (hoje().getYear() - 2) + "1", true)),
                "value", List.of("datatrimestre"), List.of("datatrimestre"),
                Map.of("conjunto", "Meios de pagamento por trimestre: cartões de crédito, débito e pré-pago, cheques, "
                        + "boletos, TED, PIX e saques (valores em R$ milhões, quantidades em milhares)"), 180);
        Consulta mensal = new Consulta("meios-pagamento-mensal",
                () -> List.of(olinda("MPV_DadosAbertos", "MeiosdePagamentosMensalDA", "AnoMes",
                        (hoje().getYear() - 1) + "01", true)),
                "value", List.of("AnoMes"), List.of("AnoMes"),
                Map.of("conjunto", "Meios de pagamento por mês: PIX, TED, cheques e boletos"), 180);
        return new ConsultasPublicasAdapter("bcb-meios-pagamento", List.of(trimestral, mensal), anoCorrente(), store, mapper);
    }

    @Bean
    public FonteAdapter bcbIfdata() {
        Consulta cadastro = new Consulta("ifdata-cadastro",
                () -> trimestresRecentes(5).stream().map(t -> olinda("IFDATA", "IfDataCadastro", "AnoMes",
                        t.format(DateTimeFormatter.ofPattern("yyyyMM")), false)).toList(),
                "value", List.of("CodInst", "Data"), List.of("CodInst", "Data", "NomeInstituicao"),
                Map.of("conjunto", "IF.data - cadastro das instituições financeiras e conglomerados"), 180);
        return new ConsultasPublicasAdapter("bcb-ifdata", List.of(cadastro), anoCorrente(), store, mapper);
    }
}
