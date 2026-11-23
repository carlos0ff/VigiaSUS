package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saude.vigisus.service.fonte.ConsultasPublicasAdapter;
import com.saude.vigisus.service.fonte.FonteAdapter;
import com.saude.vigisus.service.fonte.RegistroFonteStore;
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
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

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
        return () -> String.valueOf(FontesBcbConfig.hoje().getYear());
    }

    static ConsultasPublicasAdapter.Consulta serie(int codigo, String nome, String unidade, String periodicidade) {
        LinkedHashMap<String, String> rotulos = new LinkedHashMap<String, String>();
        rotulos.put("serie", String.valueOf(codigo));
        rotulos.put("nome", nome);
        rotulos.put("unidade", unidade);
        rotulos.put("periodicidade", periodicidade);
        return new ConsultasPublicasAdapter.Consulta("sgs-" + codigo, () -> List.of(URI.create(SGS + codigo + "/dados?formato=json&dataInicial=01/01/" + (FontesBcbConfig.hoje().getYear() - 1) + "&dataFinal=" + FontesBcbConfig.hoje().format(DATA_SGS))), "", List.of("data"), List.of("data", "valor"), rotulos, 60);
    }

    static URI olinda(String servico, String funcao, String parametro, String valor, boolean texto) {
        Object v = texto ? "'" + valor + "'" : valor;
        return URI.create(OLINDA + servico + "/versao/v1/odata/" + funcao + "(" + parametro + "=@" + parametro + ")?@" + parametro + "=" + URLEncoder.encode((String)v, StandardCharsets.UTF_8) + "&$format=json&$top=200000");
    }

    static List<YearMonth> mesesRecentes(int quantidade) {
        ArrayList<YearMonth> meses = new ArrayList<YearMonth>();
        YearMonth m = YearMonth.from(FontesBcbConfig.hoje()).minusMonths(1L);
        for (int i = 0; i < quantidade; ++i) {
            meses.add(m.minusMonths(i));
        }
        return meses;
    }

    static List<YearMonth> trimestresRecentes(int quantidade) {
        ArrayList<YearMonth> trimestres = new ArrayList<YearMonth>();
        YearMonth m = YearMonth.from(FontesBcbConfig.hoje()).minusMonths(1L);
        while (m.getMonthValue() % 3 != 0) {
            m = m.minusMonths(1L);
        }
        for (int i = 0; i < quantidade; ++i) {
            trimestres.add(m.minusMonths(3L * (long)i));
        }
        return trimestres;
    }

    @Bean
    public FonteAdapter bcbBaseMonetaria() {
        String unidade = "R$ mil (milhares de unidades monet\u00e1rias correntes)";
        return new ConsultasPublicasAdapter("bcb-base-monetaria", List.of(FontesBcbConfig.serie(1788, "BM - Base monet\u00e1ria restrita (saldo em final de per\u00edodo)", unidade, "Mensal"), FontesBcbConfig.serie(27791, "Meios de pagamento - M1 (saldo em final de per\u00edodo)", unidade, "Mensal"), FontesBcbConfig.serie(27810, "Meios de pagamento amplos - M2 (saldo em final de per\u00edodo)", unidade, "Mensal"), FontesBcbConfig.serie(27813, "Meios de pagamento amplos - M3 (saldo em final de per\u00edodo)", unidade, "Mensal"), FontesBcbConfig.serie(27815, "Meios de pagamento amplos - M4 (saldo em final de per\u00edodo)", unidade, "Mensal")), FontesBcbConfig.anoCorrente(), this.store, this.mapper);
    }

    @Bean
    public FonteAdapter bcbCredito() {
        return new ConsultasPublicasAdapter("bcb-credito", List.of(FontesBcbConfig.serie(20539, "Saldo da carteira de cr\u00e9dito - Total", "R$ milh\u00f5es", "Mensal"), FontesBcbConfig.serie(21082, "Inadimpl\u00eancia da carteira de cr\u00e9dito - Total", "% da carteira com atraso acima de 90 dias", "Mensal"), FontesBcbConfig.serie(20786, "Spread m\u00e9dio das opera\u00e7\u00f5es de cr\u00e9dito com recursos livres - Total", "pontos percentuais ao ano", "Mensal")), FontesBcbConfig.anoCorrente(), this.store, this.mapper);
    }

    @Bean
    public FonteAdapter bcbReservas() {
        return new ConsultasPublicasAdapter("bcb-reservas", List.of(FontesBcbConfig.serie(13621, "Reservas internacionais - conceito caixa", "US$ milh\u00f5es", "Di\u00e1ria"), FontesBcbConfig.serie(3546, "Reservas internacionais - conceito liquidez - Total", "US$ milh\u00f5es", "Mensal")), FontesBcbConfig.anoCorrente(), this.store, this.mapper);
    }

    @Bean
    public FonteAdapter bcbPix() {
        ConsultasPublicasAdapter.Consulta transacoes = new ConsultasPublicasAdapter.Consulta("pix-transacoes", () -> FontesBcbConfig.mesesRecentes(4).stream().map(m -> FontesBcbConfig.olinda("Pix_DadosAbertos", "EstatisticasTransacoesPix", "Database", m.format(DateTimeFormatter.ofPattern("yyyyMM")), true)).toList(), "value", List.of("AnoMes", "PAG_PFPJ", "REC_PFPJ", "PAG_REGIAO", "REC_REGIAO", "PAG_IDADE", "REC_IDADE", "FORMAINICIACAO", "NATUREZA", "FINALIDADE"), List.of("AnoMes", "VALOR", "QUANTIDADE"), Map.of("conjunto", "Estat\u00edsticas de transa\u00e7\u00f5es PIX (valor em R$)"), 180);
        ConsultasPublicasAdapter.Consulta chaves = new ConsultasPublicasAdapter.Consulta("pix-chaves", () -> FontesBcbConfig.mesesRecentes(4).stream().map(m -> FontesBcbConfig.olinda("Pix_DadosAbertos", "ChavesPix", "Data", m.atEndOfMonth().toString(), true)).toList(), "value", List.of("Data", "ISPB", "NaturezaUsuario", "TipoChave"), List.of("Data", "ISPB", "TipoChave", "qtdChaves"), Map.of("conjunto", "Chaves PIX cadastradas no DICT, por participante"), 180);
        return new ConsultasPublicasAdapter("bcb-pix", List.of(transacoes, chaves), FontesBcbConfig.anoCorrente(), this.store, this.mapper);
    }

    @Bean
    public FonteAdapter bcbMeiosPagamento() {
        ConsultasPublicasAdapter.Consulta trimestral = new ConsultasPublicasAdapter.Consulta("meios-pagamento-trimestral", () -> List.of(FontesBcbConfig.olinda("MPV_DadosAbertos", "MeiosdePagamentosTrimestralDA", "trimestre", FontesBcbConfig.hoje().getYear() - 2 + "1", true)), "value", List.of("datatrimestre"), List.of("datatrimestre"), Map.of("conjunto", "Meios de pagamento por trimestre: cart\u00f5es de cr\u00e9dito, d\u00e9bito e pr\u00e9-pago, cheques, boletos, TED, PIX e saques (valores em R$ milh\u00f5es, quantidades em milhares)"), 180);
        ConsultasPublicasAdapter.Consulta mensal = new ConsultasPublicasAdapter.Consulta("meios-pagamento-mensal", () -> List.of(FontesBcbConfig.olinda("MPV_DadosAbertos", "MeiosdePagamentosMensalDA", "AnoMes", FontesBcbConfig.hoje().getYear() - 1 + "01", true)), "value", List.of("AnoMes"), List.of("AnoMes"), Map.of("conjunto", "Meios de pagamento por m\u00eas: PIX, TED, cheques e boletos"), 180);
        return new ConsultasPublicasAdapter("bcb-meios-pagamento", List.of(trimestral, mensal), FontesBcbConfig.anoCorrente(), this.store, this.mapper);
    }

    @Bean
    public FonteAdapter bcbIfdata() {
        ConsultasPublicasAdapter.Consulta cadastro = new ConsultasPublicasAdapter.Consulta("ifdata-cadastro", () -> FontesBcbConfig.trimestresRecentes(5).stream().map(t -> FontesBcbConfig.olinda("IFDATA", "IfDataCadastro", "AnoMes", t.format(DateTimeFormatter.ofPattern("yyyyMM")), false)).toList(), "value", List.of("CodInst", "Data"), List.of("CodInst", "Data", "NomeInstituicao"), Map.of("conjunto", "IF.data - cadastro das institui\u00e7\u00f5es financeiras e conglomerados"), 180);
        return new ConsultasPublicasAdapter("bcb-ifdata", List.of(cadastro), FontesBcbConfig.anoCorrente(), this.store, this.mapper);
    }
}

