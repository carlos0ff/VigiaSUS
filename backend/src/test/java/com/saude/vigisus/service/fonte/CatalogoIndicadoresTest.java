package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.indicador.NivelTerritorial;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifica a integridade de {@code catalogo/indicadores.csv} sem subir o contexto Spring.
 *
 * <p>Dois erros são fáceis de cometer editando o arquivo à mão e difíceis de
 * notar: usar ponto e vírgula dentro de um campo, o que desloca todas as colunas
 * seguintes, e apontar para uma fonte que não existe, o que faz o seeder recusar
 * o indicador silenciosamente na inicialização. Estes testes transformam os dois
 * em falha de build.</p>
 */
class CatalogoIndicadoresTest {

    private static final String INDICADORES = "catalogo/indicadores.csv";
    private static final String FONTES = "catalogo/fontes.csv";
    private static final int COLUNAS = 11;

    @Test
    @DisplayName("toda linha tem as onze colunas esperadas")
    void todasAsLinhasTemONumeroDeColunas() {
        for (String linha : linhas(INDICADORES)) {
            assertEquals(COLUNAS, linha.split(";", -1).length,
                    "Número de colunas incorreto — algum campo contém ponto e vírgula: " + linha);
        }
    }

    @Test
    @DisplayName("códigos de indicador são únicos")
    void codigosSaoUnicos() {
        Set<String> vistos = new HashSet<>();
        for (String linha : linhas(INDICADORES)) {
            String codigo = linha.split(";", -1)[0].trim();
            assertFalse(codigo.isEmpty(), "Código vazio na linha: " + linha);
            assertTrue(vistos.add(codigo), "Código duplicado no catálogo: " + codigo);
        }
    }

    @Test
    @DisplayName("toda fonte referenciada existe no catálogo de fontes")
    void fontesReferenciadasExistem() {
        Set<String> fontes = new HashSet<>();
        for (String linha : linhas(FONTES)) {
            fontes.add(linha.split(";", -1)[0].trim());
        }

        for (String linha : linhas(INDICADORES)) {
            String[] c = linha.split(";", -1);
            assertTrue(fontes.contains(c[2].trim()),
                    "Indicador " + c[0] + " aponta para a fonte inexistente " + c[2]);
        }
    }

    @Test
    @DisplayName("níveis territoriais correspondem a enums existentes")
    void niveisSaoValidos() {
        for (String linha : linhas(INDICADORES)) {
            String[] c = linha.split(";", -1);
            assertDoesNotThrow(() -> NivelTerritorial.valueOf(c[4].trim()),
                    "Nível territorial inválido no indicador " + c[0]);
        }
    }

    @Test
    @DisplayName("todo indicador declara unidade e metodologia")
    void unidadeEMetodologiaEstaoPreenchidas() {
        for (String linha : linhas(INDICADORES)) {
            String[] c = linha.split(";", -1);
            assertFalse(c[3].trim().isEmpty(), "Indicador " + c[0] + " sem unidade");
            assertFalse(c[9].trim().isEmpty(), "Indicador " + c[0] + " sem metodologia declarada");
        }
    }

    @Test
    @DisplayName("parâmetros de origem das séries do IBGE declaram agregado e variável")
    void parametrosDeOrigemSaoCompletos() {
        for (String linha : linhas(INDICADORES)) {
            String[] c = linha.split(";", -1);
            String parametro = c[7].trim();
            if (parametro.isEmpty() || !c[2].trim().startsWith("ibge-")) continue;

            assertTrue(parametro.contains("agregado=") && parametro.contains("variavel="),
                    "Indicador " + c[0] + " tem parâmetro de origem incompleto: " + parametro);
        }
    }

    @Test
    @DisplayName("o fator da taxa é 1, mil, cem mil ou um milhão")
    void fatorPerCapitaEhUmaConvencaoReconhecida() {
        // Fatores arbitrários produziriam taxas que ninguém compara com
        // referência externa — as estatísticas de saúde usam estas quatro.
        Set<String> validos = Set.of("1", "1000", "100000", "1000000");
        for (String linha : linhas(INDICADORES)) {
            String[] c = linha.split(";", -1);
            assertTrue(validos.contains(c[10].trim()),
                    "Indicador " + c[0] + " com fator per capita fora da convenção: " + c[10]);
        }
    }

    @Test
    @DisplayName("parâmetros de origem do CNES declaram os tipos de unidade")
    void parametrosDoCnesDeclaramTipos() {
        for (String linha : linhas(INDICADORES)) {
            String[] c = linha.split(";", -1);
            if (!c[2].trim().equals("cnes")) continue;

            String parametro = c[7].trim();
            assertTrue(parametro.matches("tipos=\\d+(\\|\\d+)*"),
                    "Indicador " + c[0] + " do CNES com parâmetro inválido: " + parametro);
        }
    }

    @Test
    @DisplayName("parâmetros de origem do SICONFI declaram a coluna da DCA")
    void parametrosDoSiconfiDeclaramColuna() {
        for (String linha : linhas(INDICADORES)) {
            String[] c = linha.split(";", -1);
            if (!c[2].trim().equals("siconfi")) continue;
            assertTrue(c[7].trim().matches("(anexo=DCA-Anexo I-[CE]\\|)?(conta=[^|=;]+\\|)?coluna=(Despesas (Empenhadas|Liquidadas|Pagas)|Receitas Brutas Realizadas)"),
                    "Indicador " + c[0] + " do SICONFI com coluna inválida: " + c[7]);
        }
    }

    /** Lê um catálogo do classpath ignorando comentários, linhas vazias e o cabeçalho. */
    private List<String> linhas(String arquivo) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                getClass().getClassLoader().getResourceAsStream(arquivo), StandardCharsets.UTF_8))) {

            List<String> linhas = new ArrayList<>();
            String linha;
            while ((linha = reader.readLine()) != null) {
                String limpa = linha.trim();
                if (!limpa.isEmpty() && !limpa.startsWith("#") && !limpa.startsWith("codigo;")) {
                    linhas.add(limpa);
                }
            }
            assertFalse(linhas.isEmpty(), "Catálogo vazio: " + arquivo);
            return linhas;

        } catch (Exception e) {
            throw new IllegalStateException("Não foi possível ler " + arquivo, e);
        }
    }
}
