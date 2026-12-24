package com.saude.vigisus.service.relatorio;

import com.saude.vigisus.api.dto.indicador.ValorResponse;
import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;
import com.saude.vigisus.domain.relatorio.FormatoExportacao;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Exportação em XLSX, para quem vai abrir a planilha e trabalhar nela.
 *
 * <p>Duas abas: <strong>Dados</strong>, com a tabela limpa e pronta para
 * filtro e tabela dinâmica, e <strong>Procedência</strong>, com fonte,
 * metodologia e limitações. Misturar as duas coisas numa aba só obrigaria o
 * leitor a apagar os metadados antes de usar a tabela — e quem apaga, perde a
 * procedência.</p>
 *
 * <p>Usa {@link SXSSFWorkbook}, que escreve em disco à medida que avança em
 * vez de manter a planilha inteira em memória: um relatório municipal chega a
 * dezenas de milhares de linhas.</p>
 */
@Component
public class ExportadorXlsx implements ExportadorRelatorio {

    /** Linhas mantidas em memória antes de irem para o arquivo temporário. */
    private static final int LINHAS_EM_MEMORIA = 200;

    private static final DateTimeFormatter DATA_HORA =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("America/Sao_Paulo"));

    @Override
    public FormatoExportacao formato() {
        return FormatoExportacao.XLSX;
    }

    @Override
    public byte[] exportar(RelatorioGerado relatorio) throws Exception {
        try (SXSSFWorkbook planilha = new SXSSFWorkbook(LINHAS_EM_MEMORIA);
             ByteArrayOutputStream saida = new ByteArrayOutputStream()) {

            // O arquivo temporário é apagado ao final; sem isso, cada exportação
            // deixaria resíduo no diretório de trabalho do servidor.
            planilha.setCompressTempFiles(true);

            escreverDados(planilha, relatorio);
            escreverProcedencia(planilha, relatorio);

            planilha.write(saida);
            planilha.dispose();
            return saida.toByteArray();
        }
    }

    /** Aba com a tabela, com cabeçalho congelado e autofiltro. */
    private void escreverDados(Workbook planilha, RelatorioGerado relatorio) {
        Sheet aba = planilha.createSheet("Dados");
        CellStyle estiloCabecalho = estiloCabecalho(planilha);
        CellStyle estiloNumero = estiloNumero(planilha);

        List<String> colunas = List.of(
                "Código IBGE", "Localidade", "UF", "Período",
                relatorio.unidade(), "População", "Situação");

        Row cabecalho = aba.createRow(0);
        for (int i = 0; i < colunas.size(); i++) {
            Cell celula = cabecalho.createCell(i);
            celula.setCellValue(colunas.get(i));
            celula.setCellStyle(estiloCabecalho);
        }

        int linha = 1;
        for (ValorResponse valor : relatorio.linhas()) {
            Row atual = aba.createRow(linha++);
            atual.createCell(0).setCellValue(valor.codigoLocalidade());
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
                atual.createCell(5).setCellValue(valor.denominador());
            }
            atual.createCell(6).setCellValue(valor.situacaoRotulo());
        }

        aba.createFreezePane(0, 1);
        if (linha > 1) {
            aba.setAutoFilter(new CellRangeAddress(0, linha - 1, 0, colunas.size() - 1));
        }
        for (int i = 0; i < colunas.size(); i++) {
            aba.setColumnWidth(i, i == 1 ? 9000 : 4500);
        }
    }

    /** Aba com a procedência, as estatísticas e as limitações. */
    private void escreverProcedencia(Workbook planilha, RelatorioGerado relatorio) {
        Sheet aba = planilha.createSheet("Procedência");
        CellStyle estiloRotulo = estiloCabecalho(planilha);
        int linha = 0;

        linha = par(aba, linha, estiloRotulo, "Título", relatorio.titulo());
        if (relatorio.descricao() != null) {
            linha = par(aba, linha, estiloRotulo, "Descrição", relatorio.descricao());
        }
        linha++;

        RelatorioGerado.Procedencia p = relatorio.procedencia();
        linha = par(aba, linha, estiloRotulo, "Indicador", p.indicadorNome());
        linha = par(aba, linha, estiloRotulo, "Fonte", p.fonteNome());
        linha = par(aba, linha, estiloRotulo, "Órgão responsável", p.fonteOrgao());
        if (p.fonteUrl() != null) {
            linha = par(aba, linha, estiloRotulo, "Origem oficial", p.fonteUrl());
        }
        linha = par(aba, linha, estiloRotulo, "Periodicidade", p.periodicidade());
        linha = par(aba, linha, estiloRotulo, "Períodos cobertos", p.periodosCobertos());
        linha = par(aba, linha, estiloRotulo, "Última sincronização",
                p.ultimaAtualizacao() != null ? DATA_HORA.format(p.ultimaAtualizacao()) : "nunca");
        linha = par(aba, linha, estiloRotulo, "Gerado em", DATA_HORA.format(relatorio.geradoEm()));
        linha++;

        linha = par(aba, linha, estiloRotulo, "Recorte territorial", relatorio.recorte().territorio());
        linha = par(aba, linha, estiloRotulo, "Recorte temporal", relatorio.recorte().periodo());
        linha = par(aba, linha, estiloRotulo, "Base de cálculo", relatorio.recorte().baseDeCalculo());
        linha = par(aba, linha, estiloRotulo, "Unidade", relatorio.unidade());
        linha++;

        RelatorioGerado.Estatisticas e = relatorio.estatisticas();
        linha = par(aba, linha, estiloRotulo, "Linhas", String.valueOf(e.linhas()));
        linha = par(aba, linha, estiloRotulo, "Localidades", String.valueOf(e.localidades()));
        linha = par(aba, linha, estiloRotulo, "Períodos", String.valueOf(e.periodos()));
        linha = par(aba, linha, estiloRotulo, "Menor valor", texto(e.menorValor()));
        linha = par(aba, linha, estiloRotulo, "Maior valor", texto(e.maiorValor()));
        linha = par(aba, linha, estiloRotulo, "Média", texto(e.mediaSimples()));
        linha = par(aba, linha, estiloRotulo, "Como ler a média", e.rotuloDaMedia());
        linha++;

        if (p.metodologia() != null) {
            linha = par(aba, linha, estiloRotulo, "Metodologia", p.metodologia());
            linha++;
        }

        if (!relatorio.limitacoes().isEmpty()) {
            Row titulo = aba.createRow(linha++);
            Cell celula = titulo.createCell(0);
            celula.setCellValue("Limitações dos dados");
            celula.setCellStyle(estiloRotulo);

            for (String limitacao : relatorio.limitacoes()) {
                aba.createRow(linha++).createCell(1).setCellValue(limitacao);
            }
            linha++;
        }

        if (relatorio.observacoes() != null) {
            par(aba, linha, estiloRotulo, "Observações do autor", relatorio.observacoes());
        }

        aba.setColumnWidth(0, 7000);
        aba.setColumnWidth(1, 22000);
    }

    /** Escreve um par rótulo/valor e devolve a linha seguinte. */
    private int par(Sheet aba, int linha, CellStyle estiloRotulo, String rotulo, String valor) {
        Row atual = aba.createRow(linha);
        Cell celulaRotulo = atual.createCell(0);
        celulaRotulo.setCellValue(rotulo);
        celulaRotulo.setCellStyle(estiloRotulo);
        atual.createCell(1).setCellValue(valor != null ? valor : "—");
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
        return valor != null ? valor.stripTrailingZeros().toPlainString() : "—";
    }
}
