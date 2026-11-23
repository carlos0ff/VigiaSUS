package com.saude.vigisus.service.relatorio;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Font;
import com.lowagie.text.ListItem;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.saude.vigisus.api.dto.indicador.ValorResponse;
import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;
import com.saude.vigisus.domain.relatorio.FormatoExportacao;
import com.saude.vigisus.service.relatorio.ExportadorRelatorio;
import com.saude.vigisus.service.relatorio.MontadorRelatorio;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ExportadorPdf
implements ExportadorRelatorio {
    public static final int MAX_LINHAS_PDF = 1000;
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy '\u00e0s' HH:mm").withZone(ZoneId.of("America/Sao_Paulo"));
    private static final Color VERDE = new Color(22, 101, 52);
    private static final Color CINZA = new Color(90, 90, 90);
    private static final Color FUNDO_CABECALHO = new Color(240, 244, 241);
    private static final Font TITULO = new Font(1, 17.0f, 1, VERDE);
    private static final Font SUBTITULO = new Font(1, 10.0f, 0, CINZA);
    private static final Font SECAO = new Font(1, 11.0f, 1, VERDE);
    private static final Font ROTULO = new Font(1, 8.0f, 1, Color.BLACK);
    private static final Font CORPO = new Font(1, 8.0f, 0, Color.BLACK);
    private static final Font RESSALVA = new Font(1, 8.0f, 0, CINZA);

    @Override
    public FormatoExportacao formato() {
        return FormatoExportacao.PDF;
    }

    @Override
    public byte[] exportar(RelatorioGerado relatorio) throws Exception {
        try (ByteArrayOutputStream saida = new ByteArrayOutputStream();){
            Document documento = new Document(PageSize.A4, 42.0f, 42.0f, 46.0f, 46.0f);
            PdfWriter.getInstance(documento, saida);
            documento.addTitle(relatorio.titulo());
            documento.addCreator("VigiaSUS");
            documento.open();
            this.cabecalho(documento, relatorio);
            this.procedencia(documento, relatorio);
            this.recorteEEstatisticas(documento, relatorio);
            this.metodologiaELimitacoes(documento, relatorio);
            this.tabela(documento, relatorio);
            this.rodape(documento, relatorio);
            documento.close();
            byte[] byArray = saida.toByteArray();
            return byArray;
        }
    }

    private void cabecalho(Document documento, RelatorioGerado relatorio) throws DocumentException {
        documento.add(new Paragraph(relatorio.titulo(), TITULO));
        if (relatorio.descricao() != null) {
            Paragraph descricao = new Paragraph(relatorio.descricao(), SUBTITULO);
            descricao.setSpacingBefore(4.0f);
            documento.add(descricao);
        }
        Paragraph geracao = new Paragraph("VigiaSUS \u00b7 relat\u00f3rio gerado em " + DATA_HORA.format(relatorio.geradoEm()), SUBTITULO);
        geracao.setSpacingBefore(4.0f);
        geracao.setSpacingAfter(14.0f);
        documento.add(geracao);
    }

    private void procedencia(Document documento, RelatorioGerado relatorio) throws DocumentException {
        RelatorioGerado.Procedencia p = relatorio.procedencia();
        documento.add(this.secao("Proced\u00eancia dos dados"));
        PdfPTable tabela = this.tabelaDePares();
        this.par(tabela, "Indicador", p.indicadorNome());
        this.par(tabela, "Fonte", p.fonteNome() + " (" + p.fonteOrgao() + ")");
        if (p.fonteUrl() != null) {
            this.par(tabela, "Origem oficial", p.fonteUrl());
        }
        this.par(tabela, "Periodicidade", p.periodicidade());
        this.par(tabela, "Per\u00edodos cobertos pela s\u00e9rie", p.periodosCobertos());
        this.par(tabela, "\u00daltima sincroniza\u00e7\u00e3o da fonte", p.ultimaAtualizacao() != null ? DATA_HORA.format(p.ultimaAtualizacao()) : "nunca sincronizada");
        documento.add(tabela);
    }

    private void recorteEEstatisticas(Document documento, RelatorioGerado relatorio) throws DocumentException {
        documento.add(this.secao("Recorte analisado"));
        PdfPTable recorte = this.tabelaDePares();
        this.par(recorte, "Territ\u00f3rio", relatorio.recorte().territorio());
        this.par(recorte, "Per\u00edodo", relatorio.recorte().periodo());
        this.par(recorte, "Base de c\u00e1lculo", relatorio.recorte().baseDeCalculo());
        this.par(recorte, "Unidade", relatorio.unidade());
        documento.add(recorte);
        RelatorioGerado.Estatisticas e = relatorio.estatisticas();
        documento.add(this.secao("Resumo"));
        PdfPTable resumo = this.tabelaDePares();
        this.par(resumo, "Linhas", String.valueOf(e.linhas()));
        this.par(resumo, "Localidades", String.valueOf(e.localidades()));
        this.par(resumo, "Per\u00edodos", String.valueOf(e.periodos()));
        this.par(resumo, "Menor valor", this.texto(e.menorValor()));
        this.par(resumo, "Maior valor", this.texto(e.maiorValor()));
        this.par(resumo, "M\u00e9dia", this.texto(e.mediaSimples()) + " \u2014 " + e.rotuloDaMedia().toLowerCase());
        documento.add(resumo);
    }

    private void metodologiaELimitacoes(Document documento, RelatorioGerado relatorio) throws DocumentException {
        Paragraph texto;
        String metodologia = relatorio.procedencia().metodologia();
        if (metodologia != null) {
            documento.add(this.secao("Metodologia de c\u00e1lculo"));
            texto = new Paragraph(metodologia, CORPO);
            texto.setSpacingAfter(10.0f);
            documento.add(texto);
        }
        if (!relatorio.limitacoes().isEmpty()) {
            documento.add(this.secao("Limita\u00e7\u00f5es dos dados"));
            com.lowagie.text.List lista = new com.lowagie.text.List(false, 10.0f);
            for (String limitacao : relatorio.limitacoes()) {
                lista.add(new ListItem(limitacao, RESSALVA));
            }
            documento.add(lista);
            documento.add(new Paragraph(" ", RESSALVA));
        }
        if (relatorio.observacoes() != null) {
            documento.add(this.secao("Observa\u00e7\u00f5es do autor"));
            texto = new Paragraph(relatorio.observacoes(), CORPO);
            texto.setSpacingAfter(10.0f);
            documento.add(texto);
        }
    }

    private void tabela(Document documento, RelatorioGerado relatorio) throws DocumentException {
        List<ValorResponse> impressas;
        documento.add(this.secao("Dados"));
        List<ValorResponse> linhas = relatorio.linhas();
        boolean truncadoNoPdf = linhas.size() > 1000;
        List<ValorResponse> list = impressas = truncadoNoPdf ? linhas.subList(0, 1000) : linhas;
        if (linhas.isEmpty()) {
            documento.add(new Paragraph("O recorte selecionado n\u00e3o retornou nenhum valor.", RESSALVA));
            return;
        }
        PdfPTable tabela = new PdfPTable(new float[]{1.4f, 3.2f, 0.7f, 1.0f, 1.8f, 1.4f, 1.4f});
        tabela.setWidthPercentage(100.0f);
        tabela.setHeaderRows(1);
        for (String coluna : new String[]{"C\u00f3digo IBGE", "Localidade", "UF", "Per\u00edodo", relatorio.unidade(), "Popula\u00e7\u00e3o", "Situa\u00e7\u00e3o"}) {
            PdfPCell celula = new PdfPCell(new Phrase(coluna, ROTULO));
            celula.setBackgroundColor(FUNDO_CABECALHO);
            celula.setPadding(4.0f);
            tabela.addCell(celula);
        }
        for (ValorResponse linha : impressas) {
            this.celula(tabela, String.valueOf(linha.codigoLocalidade()), 0);
            this.celula(tabela, linha.nomeLocalidade(), 0);
            this.celula(tabela, linha.siglaUf() != null ? linha.siglaUf() : "\u2014", 1);
            this.celula(tabela, linha.periodo(), 1);
            this.celula(tabela, this.texto(MontadorRelatorio.valorApresentado(linha, relatorio.perCapita())), 2);
            this.celula(tabela, linha.denominador() != null ? linha.denominador().toString() : "\u2014", 2);
            this.celula(tabela, linha.situacaoRotulo(), 0);
        }
        documento.add(tabela);
        if (truncadoNoPdf) {
            Paragraph aviso = new Paragraph(String.format("Exibidas as primeiras %d de %d linhas. Para a s\u00e9rie completa, exporte o mesmo relat\u00f3rio em CSV ou XLSX.", 1000, linhas.size()), RESSALVA);
            aviso.setSpacingBefore(8.0f);
            documento.add(aviso);
        }
    }

    private void rodape(Document documento, RelatorioGerado relatorio) throws DocumentException {
        Paragraph nota = new Paragraph("Os valores acima reproduzem o que a fonte oficial publicou at\u00e9 a data de sincroniza\u00e7\u00e3o indicada. Revis\u00f5es posteriores da fonte n\u00e3o se refletem neste arquivo: gere o relat\u00f3rio novamente para obter a vers\u00e3o corrente.", RESSALVA);
        nota.setSpacingBefore(16.0f);
        documento.add(nota);
    }

    private Paragraph secao(String titulo) {
        Paragraph paragrafo = new Paragraph(titulo, SECAO);
        paragrafo.setSpacingBefore(12.0f);
        paragrafo.setSpacingAfter(6.0f);
        return paragrafo;
    }

    private PdfPTable tabelaDePares() {
        PdfPTable tabela = new PdfPTable(new float[]{1.3f, 3.0f});
        tabela.setWidthPercentage(100.0f);
        tabela.getDefaultCell().setBorder(0);
        tabela.setSpacingAfter(6.0f);
        return tabela;
    }

    private void par(PdfPTable tabela, String rotulo, String valor) {
        PdfPCell celulaRotulo = new PdfPCell(new Phrase(rotulo, ROTULO));
        celulaRotulo.setBorder(0);
        celulaRotulo.setPadding(3.0f);
        tabela.addCell(celulaRotulo);
        PdfPCell celulaValor = new PdfPCell(new Phrase(valor != null ? valor : "\u2014", CORPO));
        celulaValor.setBorder(0);
        celulaValor.setPadding(3.0f);
        tabela.addCell(celulaValor);
    }

    private void celula(PdfPTable tabela, String texto, int alinhamento) {
        PdfPCell celula = new PdfPCell(new Phrase(texto, CORPO));
        celula.setPadding(3.0f);
        celula.setHorizontalAlignment(alinhamento);
        tabela.addCell(celula);
    }

    private String texto(BigDecimal valor) {
        if (valor == null) {
            return "\u2014";
        }
        BigDecimal limpo = valor.stripTrailingZeros();
        return limpo.scale() > 2 ? limpo.setScale(2, RoundingMode.HALF_UP).toPlainString() : limpo.toPlainString();
    }
}

