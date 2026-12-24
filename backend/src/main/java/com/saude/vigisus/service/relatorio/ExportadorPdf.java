package com.saude.vigisus.service.relatorio;

import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.saude.vigisus.api.dto.indicador.ValorResponse;
import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;
import com.saude.vigisus.domain.relatorio.FormatoExportacao;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Exportação em PDF, para o relatório que circula como documento.
 *
 * <p>A ordem das seções é deliberada: procedência e limitações vêm
 * <strong>antes</strong> da tabela. Num documento que será lido em sequência,
 * ressalva colocada no rodapé é ressalva que não se lê — e quem recebe o
 * arquivo precisa saber de onde vem o número antes de olhar para ele.</p>
 *
 * <p>A tabela é truncada em {@value #MAX_LINHAS_PDF} linhas. Um PDF com
 * dezenas de milhares de linhas não é documento, é despejo de dados; quem
 * precisa da série completa exporta em CSV ou XLSX, e o documento diz isso.</p>
 */
@Component
public class ExportadorPdf implements ExportadorRelatorio {

    /** Linhas impressas antes de o documento remeter aos formatos tabulares. */
    public static final int MAX_LINHAS_PDF = 1_000;

    private static final DateTimeFormatter DATA_HORA =
            DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm").withZone(ZoneId.of("America/Sao_Paulo"));

    private static final Color VERDE = new Color(22, 101, 52);
    private static final Color CINZA = new Color(90, 90, 90);
    private static final Color FUNDO_CABECALHO = new Color(240, 244, 241);

    private static final Font TITULO = new Font(Font.HELVETICA, 17, Font.BOLD, VERDE);
    private static final Font SUBTITULO = new Font(Font.HELVETICA, 10, Font.NORMAL, CINZA);
    private static final Font SECAO = new Font(Font.HELVETICA, 11, Font.BOLD, VERDE);
    private static final Font ROTULO = new Font(Font.HELVETICA, 8, Font.BOLD, Color.BLACK);
    private static final Font CORPO = new Font(Font.HELVETICA, 8, Font.NORMAL, Color.BLACK);
    private static final Font RESSALVA = new Font(Font.HELVETICA, 8, Font.NORMAL, CINZA);

    @Override
    public FormatoExportacao formato() {
        return FormatoExportacao.PDF;
    }

    @Override
    public byte[] exportar(RelatorioGerado relatorio) throws Exception {
        try (ByteArrayOutputStream saida = new ByteArrayOutputStream()) {
            Document documento = new Document(PageSize.A4, 42, 42, 46, 46);
            PdfWriter.getInstance(documento, saida);

            documento.addTitle(relatorio.titulo());
            documento.addCreator("VigiaSUS");
            documento.open();

            cabecalho(documento, relatorio);
            procedencia(documento, relatorio);
            recorteEEstatisticas(documento, relatorio);
            metodologiaELimitacoes(documento, relatorio);
            tabela(documento, relatorio);
            rodape(documento, relatorio);

            documento.close();
            return saida.toByteArray();
        }
    }

    private void cabecalho(Document documento, RelatorioGerado relatorio) throws DocumentException {
        documento.add(new Paragraph(relatorio.titulo(), TITULO));

        if (relatorio.descricao() != null) {
            Paragraph descricao = new Paragraph(relatorio.descricao(), SUBTITULO);
            descricao.setSpacingBefore(4);
            documento.add(descricao);
        }

        Paragraph geracao = new Paragraph(
                "VigiaSUS · relatório gerado em " + DATA_HORA.format(relatorio.geradoEm()), SUBTITULO);
        geracao.setSpacingBefore(4);
        geracao.setSpacingAfter(14);
        documento.add(geracao);
    }

    private void procedencia(Document documento, RelatorioGerado relatorio) throws DocumentException {
        RelatorioGerado.Procedencia p = relatorio.procedencia();
        documento.add(secao("Procedência dos dados"));

        PdfPTable tabela = tabelaDePares();
        par(tabela, "Indicador", p.indicadorNome());
        par(tabela, "Fonte", p.fonteNome() + " (" + p.fonteOrgao() + ")");
        if (p.fonteUrl() != null) par(tabela, "Origem oficial", p.fonteUrl());
        par(tabela, "Periodicidade", p.periodicidade());
        par(tabela, "Períodos cobertos pela série", p.periodosCobertos());
        par(tabela, "Última sincronização da fonte",
                p.ultimaAtualizacao() != null ? DATA_HORA.format(p.ultimaAtualizacao()) : "nunca sincronizada");
        documento.add(tabela);
    }

    private void recorteEEstatisticas(Document documento, RelatorioGerado relatorio)
            throws DocumentException {

        documento.add(secao("Recorte analisado"));
        PdfPTable recorte = tabelaDePares();
        par(recorte, "Território", relatorio.recorte().territorio());
        par(recorte, "Período", relatorio.recorte().periodo());
        par(recorte, "Base de cálculo", relatorio.recorte().baseDeCalculo());
        par(recorte, "Unidade", relatorio.unidade());
        documento.add(recorte);

        RelatorioGerado.Estatisticas e = relatorio.estatisticas();
        documento.add(secao("Resumo"));
        PdfPTable resumo = tabelaDePares();
        par(resumo, "Linhas", String.valueOf(e.linhas()));
        par(resumo, "Localidades", String.valueOf(e.localidades()));
        par(resumo, "Períodos", String.valueOf(e.periodos()));
        par(resumo, "Menor valor", texto(e.menorValor()));
        par(resumo, "Maior valor", texto(e.maiorValor()));
        par(resumo, "Média", texto(e.mediaSimples()) + " — " + e.rotuloDaMedia().toLowerCase());
        documento.add(resumo);
    }

    private void metodologiaELimitacoes(Document documento, RelatorioGerado relatorio)
            throws DocumentException {

        String metodologia = relatorio.procedencia().metodologia();
        if (metodologia != null) {
            documento.add(secao("Metodologia de cálculo"));
            Paragraph texto = new Paragraph(metodologia, CORPO);
            texto.setSpacingAfter(10);
            documento.add(texto);
        }

        if (!relatorio.limitacoes().isEmpty()) {
            documento.add(secao("Limitações dos dados"));
            com.lowagie.text.List lista = new com.lowagie.text.List(false, 10);
            for (String limitacao : relatorio.limitacoes()) {
                lista.add(new ListItem(limitacao, RESSALVA));
            }
            documento.add(lista);
            documento.add(new Paragraph(" ", RESSALVA));
        }

        if (relatorio.observacoes() != null) {
            documento.add(secao("Observações do autor"));
            Paragraph texto = new Paragraph(relatorio.observacoes(), CORPO);
            texto.setSpacingAfter(10);
            documento.add(texto);
        }
    }

    private void tabela(Document documento, RelatorioGerado relatorio) throws DocumentException {
        documento.add(secao("Dados"));

        List<ValorResponse> linhas = relatorio.linhas();
        boolean truncadoNoPdf = linhas.size() > MAX_LINHAS_PDF;
        List<ValorResponse> impressas = truncadoNoPdf
                ? linhas.subList(0, MAX_LINHAS_PDF)
                : linhas;

        if (linhas.isEmpty()) {
            documento.add(new Paragraph(
                    "O recorte selecionado não retornou nenhum valor.", RESSALVA));
            return;
        }

        PdfPTable tabela = new PdfPTable(new float[]{1.4f, 3.2f, 0.7f, 1f, 1.8f, 1.4f, 1.4f});
        tabela.setWidthPercentage(100);
        tabela.setHeaderRows(1);

        for (String coluna : new String[]{"Código IBGE", "Localidade", "UF", "Período",
                relatorio.unidade(), "População", "Situação"}) {
            PdfPCell celula = new PdfPCell(new Phrase(coluna, ROTULO));
            celula.setBackgroundColor(FUNDO_CABECALHO);
            celula.setPadding(4);
            tabela.addCell(celula);
        }

        for (ValorResponse linha : impressas) {
            celula(tabela, String.valueOf(linha.codigoLocalidade()), Element.ALIGN_LEFT);
            celula(tabela, linha.nomeLocalidade(), Element.ALIGN_LEFT);
            celula(tabela, linha.siglaUf() != null ? linha.siglaUf() : "—", Element.ALIGN_CENTER);
            celula(tabela, linha.periodo(), Element.ALIGN_CENTER);
            celula(tabela, texto(MontadorRelatorio.valorApresentado(linha, relatorio.perCapita())),
                    Element.ALIGN_RIGHT);
            celula(tabela, linha.denominador() != null ? linha.denominador().toString() : "—",
                    Element.ALIGN_RIGHT);
            celula(tabela, linha.situacaoRotulo(), Element.ALIGN_LEFT);
        }

        documento.add(tabela);

        if (truncadoNoPdf) {
            Paragraph aviso = new Paragraph(String.format(
                    "Exibidas as primeiras %d de %d linhas. Para a série completa, exporte o "
                    + "mesmo relatório em CSV ou XLSX.", MAX_LINHAS_PDF, linhas.size()), RESSALVA);
            aviso.setSpacingBefore(8);
            documento.add(aviso);
        }
    }

    private void rodape(Document documento, RelatorioGerado relatorio) throws DocumentException {
        Paragraph nota = new Paragraph(
                "Os valores acima reproduzem o que a fonte oficial publicou até a data de "
                + "sincronização indicada. Revisões posteriores da fonte não se refletem neste "
                + "arquivo: gere o relatório novamente para obter a versão corrente.", RESSALVA);
        nota.setSpacingBefore(16);
        documento.add(nota);
    }

    private Paragraph secao(String titulo) {
        Paragraph paragrafo = new Paragraph(titulo, SECAO);
        paragrafo.setSpacingBefore(12);
        paragrafo.setSpacingAfter(6);
        return paragrafo;
    }

    private PdfPTable tabelaDePares() {
        PdfPTable tabela = new PdfPTable(new float[]{1.3f, 3f});
        tabela.setWidthPercentage(100);
        tabela.getDefaultCell().setBorder(Rectangle.NO_BORDER);
        tabela.setSpacingAfter(6);
        return tabela;
    }

    private void par(PdfPTable tabela, String rotulo, String valor) {
        PdfPCell celulaRotulo = new PdfPCell(new Phrase(rotulo, ROTULO));
        celulaRotulo.setBorder(Rectangle.NO_BORDER);
        celulaRotulo.setPadding(3);
        tabela.addCell(celulaRotulo);

        PdfPCell celulaValor = new PdfPCell(new Phrase(valor != null ? valor : "—", CORPO));
        celulaValor.setBorder(Rectangle.NO_BORDER);
        celulaValor.setPadding(3);
        tabela.addCell(celulaValor);
    }

    private void celula(PdfPTable tabela, String texto, int alinhamento) {
        PdfPCell celula = new PdfPCell(new Phrase(texto, CORPO));
        celula.setPadding(3);
        celula.setHorizontalAlignment(alinhamento);
        tabela.addCell(celula);
    }

    private String texto(BigDecimal valor) {
        if (valor == null) return "—";
        BigDecimal limpo = valor.stripTrailingZeros();
        return limpo.scale() > 2
                ? limpo.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
                : limpo.toPlainString();
    }
}
