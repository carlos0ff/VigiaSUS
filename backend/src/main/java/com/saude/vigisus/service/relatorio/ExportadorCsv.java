package com.saude.vigisus.service.relatorio;

import com.saude.vigisus.api.dto.indicador.ValorResponse;
import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;
import com.saude.vigisus.domain.relatorio.FormatoExportacao;
import com.saude.vigisus.service.relatorio.ExportadorRelatorio;
import com.saude.vigisus.service.relatorio.MontadorRelatorio;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ExportadorCsv
implements ExportadorRelatorio {
    private static final String SEPARADOR = ";";
    private static final String BOM = "\ufeff";
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("America/Sao_Paulo"));

    @Override
    public FormatoExportacao formato() {
        return FormatoExportacao.CSV;
    }

    @Override
    public byte[] exportar(RelatorioGerado relatorio) {
        StringBuilder csv = new StringBuilder(BOM);
        this.comentario(csv, relatorio.titulo());
        if (relatorio.descricao() != null) {
            this.comentario(csv, relatorio.descricao());
        }
        this.comentario(csv, "");
        RelatorioGerado.Procedencia p = relatorio.procedencia();
        this.comentario(csv, "Indicador: " + p.indicadorNome());
        this.comentario(csv, "Fonte: " + p.fonteNome() + " (" + p.fonteOrgao() + ")");
        if (p.fonteUrl() != null) {
            this.comentario(csv, "Origem: " + p.fonteUrl());
        }
        this.comentario(csv, "Periodicidade: " + p.periodicidade());
        this.comentario(csv, "Per\u00edodos cobertos pela s\u00e9rie: " + p.periodosCobertos());
        this.comentario(csv, "\u00daltima sincroniza\u00e7\u00e3o da fonte: " + (p.ultimaAtualizacao() != null ? DATA_HORA.format(p.ultimaAtualizacao()) : "nunca"));
        this.comentario(csv, "Relat\u00f3rio gerado em: " + DATA_HORA.format(relatorio.geradoEm()));
        this.comentario(csv, "");
        this.comentario(csv, "Recorte territorial: " + relatorio.recorte().territorio());
        this.comentario(csv, "Recorte temporal: " + relatorio.recorte().periodo());
        this.comentario(csv, "Base de c\u00e1lculo: " + relatorio.recorte().baseDeCalculo());
        this.comentario(csv, "Unidade: " + relatorio.unidade());
        this.comentario(csv, "");
        if (p.metodologia() != null) {
            this.comentario(csv, "Metodologia: " + p.metodologia());
            this.comentario(csv, "");
        }
        if (!relatorio.limitacoes().isEmpty()) {
            this.comentario(csv, "Limita\u00e7\u00f5es dos dados:");
            for (String limitacao : relatorio.limitacoes()) {
                this.comentario(csv, "  - " + limitacao);
            }
            this.comentario(csv, "");
        }
        if (relatorio.observacoes() != null) {
            this.comentario(csv, "Observa\u00e7\u00f5es do autor: " + relatorio.observacoes());
            this.comentario(csv, "");
        }
        List<String> cabecalho = List.of("codigo_ibge", "localidade", "uf", "periodo", relatorio.perCapita() ? "valor_por_habitante" : "valor", "populacao", "situacao");
        csv.append(String.join((CharSequence)SEPARADOR, cabecalho)).append("\r\n");
        for (ValorResponse linha : relatorio.linhas()) {
            csv.append(this.celula(String.valueOf(linha.codigoLocalidade()))).append(SEPARADOR).append(this.celula(linha.nomeLocalidade())).append(SEPARADOR).append(this.celula(linha.siglaUf())).append(SEPARADOR).append(this.celula(linha.periodo())).append(SEPARADOR).append(this.numero(MontadorRelatorio.valorApresentado(linha, relatorio.perCapita()))).append(SEPARADOR).append(linha.denominador() != null ? linha.denominador().toString() : "").append(SEPARADOR).append(this.celula(linha.situacaoRotulo())).append("\r\n");
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private void comentario(StringBuilder csv, String texto) {
        csv.append("# ").append(texto.replace("\r", " ").replace("\n", " ")).append("\r\n");
    }

    private String celula(String valor) {
        boolean precisaAspas;
        if (valor == null) {
            return "";
        }
        boolean bl = precisaAspas = valor.contains(SEPARADOR) || valor.contains("\"") || valor.contains("\n") || valor.contains("\r");
        if (!precisaAspas) {
            return valor;
        }
        return "\"" + valor.replace("\"", "\"\"") + "\"";
    }

    private String numero(BigDecimal valor) {
        if (valor == null) {
            return "";
        }
        return valor.stripTrailingZeros().toPlainString().replace('.', ',');
    }
}

