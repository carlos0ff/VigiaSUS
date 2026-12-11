package com.saude.vigisus.service.relatorio;

import com.saude.vigisus.api.dto.indicador.ValorResponse;
import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;
import com.saude.vigisus.domain.relatorio.FormatoExportacao;
import com.saude.vigisus.service.relatorio.ExportadorRelatorio;
import com.saude.vigisus.service.relatorio.MontadorRelatorio;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Component;

@Component
public class ExportadorXlsx
implements ExportadorRelatorio {
    private static final int LINHAS_EM_MEMORIA = 200;
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("America/Sao_Paulo"));

    @Override
    public FormatoExportacao formato() {
        return FormatoExportacao.XLSX;
    }

    @Override
    public byte[] exportar(RelatorioGerado relatorio) throws Exception {
        try (SXSSFWorkbook planilha = new SXSSFWorkbook(200);){
            byte[] byArray;
            try (ByteArrayOutputStream saida = new ByteArrayOutputStream();){
                planilha.setCompressTempFiles(true);
                this.escreverDados(planilha, relatorio);
                this.escreverProcedencia(planilha, relatorio);
                planilha.write(saida);
                planilha.dispose();
                byArray = saida.toByteArray();
            }
            return byArray;
        }
    }

    private void escreverDados(Workbook planilha, RelatorioGerado relatorio) {
        Sheet aba = planilha.createSheet("Dados");
        CellStyle estiloCabecalho = this.estiloCabecalho(planilha);
        CellStyle estiloNumero = this.estiloNumero(planilha);
        List<String> colunas = List.of("C\u00f3digo IBGE", "Localidade", "UF", "Per\u00edodo", relatorio.unidade(), "Popula\u00e7\u00e3o", "Situa\u00e7\u00e3o");
        Row cabecalho = aba.createRow(0);
        for (int i = 0; i < colunas.size(); ++i) {
            Cell celula = cabecalho.createCell(i);
            celula.setCellValue(colunas.get(i));
            celula.setCellStyle(estiloCabecalho);
        }
        int linha = 1;
        for (ValorResponse valor : relatorio.linhas()) {
            Row atual = aba.createRow(linha++);
            atual.createCell(0).setCellValue(valor.codigoLocalidade().intValue());
            atual.createCell(1).setCellValue(valor.nomeLocalidade());
            atual.createCell(2).setCellValue(valor.siglaUf() != null ? valor.siglaUf() : "");
            atual.createCell(3).setCellValue(valor.periodo());
            BigDecimal apresentado = MontadorRelatorio.valorApresentado(valor, relatorio.perCapita());
            Cell celulaValor = atual.createCell(4);
            if (apresentado != null) {
                celulaValor.setCellValue(apresentado.doubleValue());
                celulaValor.setCellStyle(estiloNumero);
            }
            if (valor.denominador() != null) {
                atual.createCell(5).setCellValue(valor.denominador().longValue());
            }
            atual.createCell(6).setCellValue(valor.situacaoRotulo());
        }
        aba.createFreezePane(0, 1);
        if (linha > 1) {
            aba.setAutoFilter(new CellRangeAddress(0, linha - 1, 0, colunas.size() - 1));
        }
        for (int i = 0; i < colunas.size(); ++i) {
            aba.setColumnWidth(i, i == 1 ? 9000 : 4500);
        }
    }

    private void escreverProcedencia(Workbook planilha, RelatorioGerado relatorio) {
        Sheet aba = planilha.createSheet("Proced\u00eancia");
        CellStyle estiloRotulo = this.estiloCabecalho(planilha);
        int linha = 0;
        linha = this.par(aba, linha, estiloRotulo, "T\u00edtulo", relatorio.titulo());
        if (relatorio.descricao() != null) {
            linha = this.par(aba, linha, estiloRotulo, "Descri\u00e7\u00e3o", relatorio.descricao());
        }
        ++linha;
        RelatorioGerado.Procedencia p = relatorio.procedencia();
        linha = this.par(aba, linha, estiloRotulo, "Indicador", p.indicadorNome());
        linha = this.par(aba, linha, estiloRotulo, "Fonte", p.fonteNome());
        linha = this.par(aba, linha, estiloRotulo, "\u00d3rg\u00e3o respons\u00e1vel", p.fonteOrgao());
        if (p.fonteUrl() != null) {
            linha = this.par(aba, linha, estiloRotulo, "Origem oficial", p.fonteUrl());
        }
        linha = this.par(aba, linha, estiloRotulo, "Periodicidade", p.periodicidade());
        linha = this.par(aba, linha, estiloRotulo, "Per\u00edodos cobertos", p.periodosCobertos());
        linha = this.par(aba, linha, estiloRotulo, "\u00daltima sincroniza\u00e7\u00e3o", p.ultimaAtualizacao() != null ? DATA_HORA.format(p.ultimaAtualizacao()) : "nunca");
        linha = this.par(aba, linha, estiloRotulo, "Gerado em", DATA_HORA.format(relatorio.geradoEm()));
        ++linha;
        linha = this.par(aba, linha, estiloRotulo, "Recorte territorial", relatorio.recorte().territorio());
        linha = this.par(aba, linha, estiloRotulo, "Recorte temporal", relatorio.recorte().periodo());
        linha = this.par(aba, linha, estiloRotulo, "Base de c\u00e1lculo", relatorio.recorte().baseDeCalculo());
        linha = this.par(aba, linha, estiloRotulo, "Unidade", relatorio.unidade());
        ++linha;
        RelatorioGerado.Estatisticas e = relatorio.estatisticas();
        linha = this.par(aba, linha, estiloRotulo, "Linhas", String.valueOf(e.linhas()));
        linha = this.par(aba, linha, estiloRotulo, "Localidades", String.valueOf(e.localidades()));
        linha = this.par(aba, linha, estiloRotulo, "Per\u00edodos", String.valueOf(e.periodos()));
        linha = this.par(aba, linha, estiloRotulo, "Menor valor", this.texto(e.menorValor()));
        linha = this.par(aba, linha, estiloRotulo, "Maior valor", this.texto(e.maiorValor()));
        linha = this.par(aba, linha, estiloRotulo, "M\u00e9dia", this.texto(e.mediaSimples()));
        linha = this.par(aba, linha, estiloRotulo, "Como ler a m\u00e9dia", e.rotuloDaMedia());
        ++linha;
        if (p.metodologia() != null) {
            linha = this.par(aba, linha, estiloRotulo, "Metodologia", p.metodologia());
            ++linha;
        }
        if (!relatorio.limitacoes().isEmpty()) {
            Row titulo = aba.createRow(linha++);
            Cell celula = titulo.createCell(0);
            celula.setCellValue("Limita\u00e7\u00f5es dos dados");
            celula.setCellStyle(estiloRotulo);
            for (String limitacao : relatorio.limitacoes()) {
                aba.createRow(linha++).createCell(1).setCellValue(limitacao);
            }
            ++linha;
        }
        if (relatorio.observacoes() != null) {
            this.par(aba, linha, estiloRotulo, "Observa\u00e7\u00f5es do autor", relatorio.observacoes());
        }
        aba.setColumnWidth(0, 7000);
        aba.setColumnWidth(1, 22000);
    }

    private int par(Sheet aba, int linha, CellStyle estiloRotulo, String rotulo, String valor) {
        Row atual = aba.createRow(linha);
        Cell celulaRotulo = atual.createCell(0);
        celulaRotulo.setCellValue(rotulo);
        celulaRotulo.setCellStyle(estiloRotulo);
        atual.createCell(1).setCellValue(valor != null ? valor : "\u2014");
        return linha + 1;
    }

    private CellStyle estiloCabecalho(Workbook planilha) {
        CellStyle estilo = planilha.createCellStyle();
        Font fonte = planilha.createFont();
        fonte.setBold(true);
        estilo.setFont(fonte);
        return estilo;
    }

    private CellStyle estiloNumero(Workbook planilha) {
        CellStyle estilo = planilha.createCellStyle();
        estilo.setDataFormat(planilha.createDataFormat().getFormat("#,##0.00"));
        return estilo;
    }

    private String texto(BigDecimal valor) {
        return valor != null ? valor.stripTrailingZeros().toPlainString() : "\u2014";
    }
}

