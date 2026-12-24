package com.saude.vigisus.service.relatorio;

import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;
import com.saude.vigisus.domain.relatorio.FormatoExportacao;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Testa os três exportadores sobre relatórios já montados.
 *
 * <p>O que mais importa aqui não é o formato em si, e sim que o arquivo
 * continue verificável depois de sair da plataforma: fonte, metodologia,
 * limitações e data de sincronização precisam estar em todos os três.</p>
 */
class ExportadoresTest {

    @Nested
    @DisplayName("CSV")
    class Csv {

        private final ExportadorCsv exportador = new ExportadorCsv();

        private String texto(RelatorioGerado relatorio) {
            return new String(exportador.exportar(relatorio), StandardCharsets.UTF_8);
        }

        /** Mesmo texto sem o BOM, que de outro modo gruda na primeira linha. */
        private String semBom(RelatorioGerado relatorio) {
            return texto(relatorio).replace("\uFEFF", "");
        }

        /** Linhas de dado, já sem os comentários de procedência. */
        private List<String> dados(String csv) {
            List<String> linhas = new ArrayList<>();
            for (String linha : csv.split("\r\n")) {
                if (!linha.startsWith("#") && !linha.isBlank()) linhas.add(linha);
            }
            return linhas;
        }

        @Test
        @DisplayName("abre com BOM para o Excel não corromper os acentos")
        void comecaComBom() {
            assertTrue(texto(FabricaRelatorio.perCapita()).startsWith("﻿"));
        }

        @Test
        @DisplayName("usa ponto e vírgula e vírgula decimal")
        void usaConvencaoBrasileira() {
            List<String> linhas = dados(semBom(FabricaRelatorio.perCapita()));

            assertEquals("codigo_ibge;localidade;uf;periodo;valor_por_habitante;populacao;situacao",
                    linhas.get(0));
            assertTrue(linhas.get(1).contains("35,762676"),
                    "esperava vírgula decimal em: " + linhas.get(1));
        }

        @Test
        @DisplayName("escapa nome de município que contém o separador")
        void escapaSeparadorNoNome() {
            RelatorioGerado relatorio = FabricaRelatorio.bruto();
            RelatorioGerado comNomeDificil = new RelatorioGerado(
                    relatorio.codigo(), relatorio.titulo(), relatorio.descricao(),
                    relatorio.procedencia(), relatorio.recorte(), relatorio.estatisticas(),
                    relatorio.limitacoes(), relatorio.observacoes(), relatorio.unidade(),
                    relatorio.perCapita(), relatorio.geradoEm(),
                    List.of(FabricaRelatorio.linhaComSeparadorNoNome()),
                    false, 1);

            List<String> linhas = dados(semBom(comNomeDificil));

            // Sem o escape, o ponto e vírgula do nome deslocaria todas as
            // colunas seguintes da linha.
            assertEquals(7, contarColunas(linhas.get(1)),
                    "linha com escape incorreto: " + linhas.get(1));
            assertTrue(linhas.get(1).contains("\"Amparo; do \"\"São\"\" Francisco\""));
        }

        @Test
        @DisplayName("muda o nome da coluna conforme a base de cálculo")
        void colunaRefleteABase() {
            assertTrue(dados(semBom(FabricaRelatorio.bruto())).get(0).contains(";valor;"));
            assertTrue(dados(semBom(FabricaRelatorio.perCapita())).get(0).contains(";valor_por_habitante;"));
        }

        @Test
        @DisplayName("carrega a procedência em linhas de comentário")
        void trazProcedenciaComentada() {
            String csv = texto(FabricaRelatorio.perCapita());

            assertTrue(csv.contains("# Fonte: PIB Municipal (IBGE)"));
            assertTrue(csv.contains("# Metodologia: Sistema de Contas Regionais"));
            assertTrue(csv.contains("# Limitações dos dados:"));
            assertTrue(csv.contains("# Última sincronização da fonte: 26/10/2026 13:41"));
        }

        @Test
        @DisplayName("toda linha de metadado é comentário, para o arquivo seguir legível por máquina")
        void metadadosNaoQuebramALeitura() {
            List<String> linhas = dados(semBom(FabricaRelatorio.perCapita()));

            assertEquals(4, linhas.size(), "esperava cabeçalho e três linhas de dado");
            for (String linha : linhas) {
                assertEquals(7, contarColunas(linha), "linha fora do formato: " + linha);
            }
        }

        @Test
        @DisplayName("linha sem denominador sai com a célula de taxa vazia")
        void semDenominadorDeixaCelulaVazia() {
            List<String> linhas = dados(semBom(FabricaRelatorio.perCapita()));
            String aquidaba = linhas.stream()
                    .filter(l -> l.contains("Aquidabã"))
                    .findFirst()
                    .orElseThrow();

            assertTrue(aquidaba.contains(";;"), "esperava célula vazia em: " + aquidaba);
        }

        /** Conta colunas respeitando as aspas da RFC 4180. */
        private int contarColunas(String linha) {
            int colunas = 1;
            boolean dentroDeAspas = false;
            for (char c : linha.toCharArray()) {
                if (c == '"') dentroDeAspas = !dentroDeAspas;
                else if (c == ';' && !dentroDeAspas) colunas++;
            }
            return colunas;
        }
    }

    @Nested
    @DisplayName("XLSX")
    class Xlsx {

        private final ExportadorXlsx exportador = new ExportadorXlsx();

        @Test
        @DisplayName("gera planilha com abas de dados e de procedência")
        void temDuasAbas() throws Exception {
            List<String> entradas = entradas(exportador.exportar(FabricaRelatorio.perCapita()));

            assertTrue(entradas.contains("xl/worksheets/sheet1.xml"));
            assertTrue(entradas.contains("xl/worksheets/sheet2.xml"));
            assertTrue(entradas.contains("xl/workbook.xml"));
        }

        @Test
        @DisplayName("nomeia as abas separando dados de procedência")
        void abasTemNomesEsperados() throws Exception {
            String workbook = conteudo(exportador.exportar(FabricaRelatorio.perCapita()),
                    "xl/workbook.xml");

            assertTrue(workbook.contains("name=\"Dados\""));
            assertTrue(workbook.contains("name=\"Procedência\""));
        }

        @Test
        @DisplayName("a aba de dados traz cabeçalho e uma linha por valor")
        void abaDeDadosTemAsLinhas() throws Exception {
            String aba = conteudo(exportador.exportar(FabricaRelatorio.perCapita()),
                    "xl/worksheets/sheet1.xml");

            long linhas = Pattern.compile("<row ").matcher(aba).results().count();
            assertEquals(4, linhas, "esperava cabeçalho e três linhas de dado");
        }

        @Test
        @DisplayName("a aba de procedência carrega fonte, metodologia e limitações")
        void abaDeProcedenciaTrazOsMetadados() throws Exception {
            byte[] arquivo = exportador.exportar(FabricaRelatorio.perCapita());
            String texto = conteudo(arquivo, "xl/worksheets/sheet2.xml")
                    + conteudo(arquivo, "xl/sharedStrings.xml");

            assertTrue(texto.contains("PIB Municipal"), "faltou a fonte");
            assertTrue(texto.contains("Sistema de Contas Regionais"), "faltou a metodologia");
            assertTrue(texto.contains("Limitações dos dados"), "faltaram as limitações");
        }

        @Test
        @DisplayName("é um arquivo ZIP válido, mesmo sem nenhuma linha")
        void relatorioVazioAindaGeraPlanilha() throws Exception {
            byte[] arquivo = exportador.exportar(FabricaRelatorio.vazio());

            assertTrue(arquivo.length > 0);
            assertEquals('P', (char) arquivo[0]);
            assertEquals('K', (char) arquivo[1]);
        }

        @Test
        @DisplayName("declara o formato que atende")
        void declaraOFormato() {
            assertEquals(FormatoExportacao.XLSX, exportador.formato());
        }

        /**
         * Lê o ZIP pelo diretório central, em arquivo temporário.
         *
         * <p>O POI em modo streaming grava as entradas sem declarar o tamanho
         * no cabeçalho local, e {@code ZipInputStream}, que lê sequencialmente,
         * rejeita o arquivo. Nenhuma ferramenta real tem esse problema: Excel,
         * LibreOffice e unzip leem pelo diretório central, como aqui.</p>
         */
        private java.util.zip.ZipFile abrir(byte[] arquivo) throws Exception {
            java.nio.file.Path temporario = java.nio.file.Files.createTempFile("relatorio", ".xlsx");
            temporario.toFile().deleteOnExit();
            java.nio.file.Files.write(temporario, arquivo);
            return new java.util.zip.ZipFile(temporario.toFile());
        }

        private List<String> entradas(byte[] arquivo) throws Exception {
            try (java.util.zip.ZipFile zip = abrir(arquivo)) {
                return zip.stream().map(ZipEntry::getName).toList();
            }
        }

        private String conteudo(byte[] arquivo, String nome) throws Exception {
            try (java.util.zip.ZipFile zip = abrir(arquivo)) {
                ZipEntry entrada = zip.getEntry(nome);
                if (entrada == null) return "";
                try (var fluxo = zip.getInputStream(entrada)) {
                    return new String(fluxo.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
    }

    @Nested
    @DisplayName("PDF")
    class Pdf {

        private final ExportadorPdf exportador = new ExportadorPdf();

        @Test
        @DisplayName("gera um PDF válido")
        void geraPdfValido() throws Exception {
            byte[] arquivo = exportador.exportar(FabricaRelatorio.perCapita());

            assertTrue(arquivo.length > 1000);
            assertEquals("%PDF", new String(arquivo, 0, 4, StandardCharsets.ISO_8859_1));
        }

        @Test
        @DisplayName("relatório sem linhas ainda produz documento")
        void relatorioVazioAindaGeraDocumento() throws Exception {
            byte[] arquivo = exportador.exportar(FabricaRelatorio.vazio());

            assertEquals("%PDF", new String(arquivo, 0, 4, StandardCharsets.ISO_8859_1));
        }

        @Test
        @DisplayName("trunca a tabela e remete aos formatos tabulares")
        void truncaTabelaLonga() throws Exception {
            RelatorioGerado longo = FabricaRelatorio.comMuitasLinhas(
                    ExportadorPdf.MAX_LINHAS_PDF + 50);

            byte[] arquivo = exportador.exportar(longo);
            String texto = textoDoPdf(arquivo);

            assertTrue(texto.contains("CSV ou XLSX"),
                    "o documento deveria remeter aos formatos tabulares");
        }

        @Test
        @DisplayName("não trunca quando cabe inteiro")
        void naoTruncaTabelaCurta() throws Exception {
            String texto = textoDoPdf(exportador.exportar(FabricaRelatorio.perCapita()));

            assertFalse(texto.contains("CSV ou XLSX"));
        }

        @Test
        @DisplayName("declara o formato que atende")
        void declaraOFormato() {
            assertEquals(FormatoExportacao.PDF, exportador.formato());
        }

        /** Extrai o texto não comprimido do PDF, suficiente para localizar frases. */
        private String textoDoPdf(byte[] arquivo) {
            StringBuilder texto = new StringBuilder();
            Matcher m = Pattern.compile("\\((.*?)\\)\\s*Tj", Pattern.DOTALL)
                    .matcher(descomprimir(arquivo));
            while (m.find()) texto.append(m.group(1)).append(' ');
            return texto.toString();
        }

        /** Junta os fluxos do PDF, descomprimindo os que estiverem em deflate. */
        private String descomprimir(byte[] arquivo) {
            String bruto = new String(arquivo, StandardCharsets.ISO_8859_1);
            StringBuilder saida = new StringBuilder();
            Matcher m = Pattern.compile("stream\\r?\\n(.*?)\\r?\\nendstream", Pattern.DOTALL)
                    .matcher(bruto);

            while (m.find()) {
                byte[] bloco = m.group(1).getBytes(StandardCharsets.ISO_8859_1);
                try {
                    java.util.zip.Inflater inflater = new java.util.zip.Inflater();
                    inflater.setInput(bloco);
                    byte[] buffer = new byte[1 << 16];
                    java.io.ByteArrayOutputStream resultado = new java.io.ByteArrayOutputStream();
                    while (!inflater.finished()) {
                        int lidos = inflater.inflate(buffer);
                        if (lidos == 0) break;
                        resultado.write(buffer, 0, lidos);
                    }
                    saida.append(resultado.toString(StandardCharsets.ISO_8859_1));
                } catch (Exception e) {
                    saida.append(m.group(1));
                }
            }
            return saida.toString();
        }
    }
}
