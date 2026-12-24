package com.saude.vigisus.service.relatorio;

import com.saude.vigisus.api.dto.indicador.ValorResponse;
import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;
import com.saude.vigisus.domain.relatorio.FormatoExportacao;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Exportação em CSV, para reimportação em outra ferramenta.
 *
 * <p>Três escolhas atendem ao uso real no Brasil:</p>
 *
 * <ul>
 *   <li><strong>Ponto e vírgula como separador</strong> e vírgula decimal. É o
 *       que o Excel em português espera; com vírgula separadora ele joga a
 *       planilha inteira numa coluna só.</li>
 *   <li><strong>BOM UTF-8 no início.</strong> Sem ele, o Excel lê o arquivo
 *       como Latin-1 e todo acento vira caractere corrompido.</li>
 *   <li><strong>Procedência em linhas iniciadas por {@code #}.</strong> Um
 *       arquivo de dados sem fonte nem metodologia deixa de ser verificável,
 *       mas intercalar metadados na tabela quebraria qualquer leitor. O
 *       prefixo é a convenção que os dois lados entendem: {@code pandas}
 *       ignora as linhas com {@code comment='#'}, e o R com
 *       {@code comment.char='#'}.</li>
 * </ul>
 */
@Component
public class ExportadorCsv implements ExportadorRelatorio {

    private static final String SEPARADOR = ";";
    private static final String BOM = "﻿";

    private static final DateTimeFormatter DATA_HORA =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("America/Sao_Paulo"));

    @Override
    public FormatoExportacao formato() {
        return FormatoExportacao.CSV;
    }

    @Override
    public byte[] exportar(RelatorioGerado relatorio) {
        StringBuilder csv = new StringBuilder(BOM);

        comentario(csv, relatorio.titulo());
        if (relatorio.descricao() != null) comentario(csv, relatorio.descricao());
        comentario(csv, "");

        RelatorioGerado.Procedencia p = relatorio.procedencia();
        comentario(csv, "Indicador: " + p.indicadorNome());
        comentario(csv, "Fonte: " + p.fonteNome() + " (" + p.fonteOrgao() + ")");
        if (p.fonteUrl() != null) comentario(csv, "Origem: " + p.fonteUrl());
        comentario(csv, "Periodicidade: " + p.periodicidade());
        comentario(csv, "Períodos cobertos pela série: " + p.periodosCobertos());
        comentario(csv, "Última sincronização da fonte: "
                + (p.ultimaAtualizacao() != null ? DATA_HORA.format(p.ultimaAtualizacao()) : "nunca"));
        comentario(csv, "Relatório gerado em: " + DATA_HORA.format(relatorio.geradoEm()));
        comentario(csv, "");

        comentario(csv, "Recorte territorial: " + relatorio.recorte().territorio());
        comentario(csv, "Recorte temporal: " + relatorio.recorte().periodo());
        comentario(csv, "Base de cálculo: " + relatorio.recorte().baseDeCalculo());
        comentario(csv, "Unidade: " + relatorio.unidade());
        comentario(csv, "");

        if (p.metodologia() != null) {
            comentario(csv, "Metodologia: " + p.metodologia());
            comentario(csv, "");
        }

        if (!relatorio.limitacoes().isEmpty()) {
            comentario(csv, "Limitações dos dados:");
            for (String limitacao : relatorio.limitacoes()) {
                comentario(csv, "  - " + limitacao);
            }
            comentario(csv, "");
        }

        if (relatorio.observacoes() != null) {
            comentario(csv, "Observações do autor: " + relatorio.observacoes());
            comentario(csv, "");
        }

        List<String> cabecalho = List.of(
                "codigo_ibge", "localidade", "uf", "periodo",
                relatorio.perCapita() ? "valor_por_habitante" : "valor",
                "populacao", "situacao");
        csv.append(String.join(SEPARADOR, cabecalho)).append("\r\n");

        for (ValorResponse linha : relatorio.linhas()) {
            csv.append(celula(String.valueOf(linha.codigoLocalidade()))).append(SEPARADOR)
               .append(celula(linha.nomeLocalidade())).append(SEPARADOR)
               .append(celula(linha.siglaUf())).append(SEPARADOR)
               .append(celula(linha.periodo())).append(SEPARADOR)
               .append(numero(MontadorRelatorio.valorApresentado(linha, relatorio.perCapita()))).append(SEPARADOR)
               .append(linha.denominador() != null ? linha.denominador().toString() : "").append(SEPARADOR)
               .append(celula(linha.situacaoRotulo()))
               .append("\r\n");
        }

        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Linha de metadado, ignorada por leitores configurados para pular comentários. */
    private void comentario(StringBuilder csv, String texto) {
        csv.append("# ").append(texto.replace("\r", " ").replace("\n", " ")).append("\r\n");
    }

    /**
     * Escapa conforme a RFC 4180.
     *
     * <p>Nomes de município com vírgula ou aspas existem, e sem o escape eles
     * deslocariam todas as colunas seguintes da linha.</p>
     */
    private String celula(String valor) {
        if (valor == null) return "";
        boolean precisaAspas = valor.contains(SEPARADOR) || valor.contains("\"")
                || valor.contains("\n") || valor.contains("\r");
        if (!precisaAspas) return valor;
        return "\"" + valor.replace("\"", "\"\"") + "\"";
    }

    /** Número com vírgula decimal, como o Excel em português espera. */
    private String numero(BigDecimal valor) {
        if (valor == null) return "";
        return valor.stripTrailingZeros().toPlainString().replace('.', ',');
    }
}
