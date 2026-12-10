package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.alerta.ComparadorRegra;
import com.saude.vigisus.domain.alerta.SeveridadeAlerta;
import com.saude.vigisus.domain.alerta.TipoRegra;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifica a integridade de {@code catalogo/regras-alerta.csv} sem subir o contexto Spring.
 *
 * <p>Uma regra cujo alvo não existe é recusada em silêncio na inicialização, e
 * uma regra que nunca dispara não dá nenhum sinal de que está errada. Os testes
 * abaixo transformam os dois casos em falha de build.</p>
 */
class CatalogoRegrasTest {

    private static final String REGRAS = "catalogo/regras-alerta.csv";
    private static final String FONTES = "catalogo/fontes.csv";
    private static final String INDICADORES = "catalogo/indicadores.csv";
    private static final int COLUNAS = 13;

    @Test
    @DisplayName("toda linha tem as treze colunas esperadas")
    void todasAsLinhasTemONumeroDeColunas() {
        for (String linha : linhas(REGRAS)) {
            assertEquals(COLUNAS, linha.split(";", -1).length,
                    "Número de colunas incorreto — algum campo contém ponto e vírgula: " + linha);
        }
    }

    @Test
    @DisplayName("códigos de regra são únicos")
    void codigosSaoUnicos() {
        Set<String> vistos = new HashSet<>();
        for (String linha : linhas(REGRAS)) {
            String codigo = linha.split(";", -1)[0].trim();
            assertTrue(vistos.add(codigo), "Código duplicado no catálogo: " + codigo);
        }
    }

    @Test
    @DisplayName("tipos, comparadores e severidades correspondem a enums existentes")
    void enumsSaoValidos() {
        for (String linha : linhas(REGRAS)) {
            String[] c = linha.split(";", -1);
            assertDoesNotThrow(() -> TipoRegra.valueOf(c[2].trim()), "Tipo inválido na regra " + c[0]);
            assertDoesNotThrow(() -> ComparadorRegra.valueOf(c[4].trim()), "Comparador inválido na regra " + c[0]);
            assertDoesNotThrow(() -> SeveridadeAlerta.valueOf(c[6].trim()), "Severidade inválida na regra " + c[0]);
        }
    }

    @Test
    @DisplayName("o alvo de cada regra existe no catálogo correspondente")
    void alvosExistem() {
        Set<String> fontes = codigos(FONTES);
        Set<String> indicadores = codigos(INDICADORES);

        for (String linha : linhas(REGRAS)) {
            String[] c = linha.split(";", -1);
            TipoRegra tipo = TipoRegra.valueOf(c[2].trim());
            String alvo = c[3].trim();

            if (tipo == TipoRegra.RAZAO_ENTRE_INDICADORES) {
                String[] partes = alvo.split("/", 2);
                assertEquals(2, partes.length, "Regra " + c[0] + " de razão sem numerador/denominador: " + alvo);
                for (String parte : partes) {
                    assertTrue(indicadores.contains(parte.trim()),
                            "Regra " + c[0] + " aponta para o indicador inexistente " + parte);
                }
            } else if (tipo.avaliaIndicador()) {
                assertTrue(indicadores.contains(alvo),
                        "Regra " + c[0] + " aponta para o indicador inexistente " + alvo);
            } else {
                assertTrue(fontes.contains(alvo),
                        "Regra " + c[0] + " aponta para a fonte inexistente " + alvo);
            }
        }
    }

    @Test
    @DisplayName("o limiar tem o sinal coerente com o comparador")
    void limiarTemSinalCoerente() {
        for (String linha : linhas(REGRAS)) {
            String[] c = linha.split(";", -1);
            TipoRegra tipo = TipoRegra.valueOf(c[2].trim());
            if (tipo != TipoRegra.VARIACAO_PERCENTUAL) continue;

            ComparadorRegra comparador = ComparadorRegra.valueOf(c[4].trim());
            BigDecimal limiar = new BigDecimal(c[5].trim());

            // Uma regra de queda com limiar positivo dispararia em toda alta, e
            // uma regra de alta com limiar negativo dispararia em quase tudo.
            if (comparador == ComparadorRegra.ABAIXO_DE) {
                assertTrue(limiar.signum() < 0,
                        "Regra de queda " + c[0] + " deveria ter limiar negativo, tem " + limiar);
            }
            if (comparador == ComparadorRegra.ACIMA_DE) {
                assertTrue(limiar.signum() > 0,
                        "Regra de alta " + c[0] + " deveria ter limiar positivo, tem " + limiar);
            }
        }
    }

    @Test
    @DisplayName("regras per capita só valem para indicadores que o admitem")
    void regraPerCapitaExigeIndicadorCompativel() {
        Set<String> admitemPerCapita = new HashSet<>();
        for (String linha : linhas(INDICADORES)) {
            String[] c = linha.split(";", -1);
            if (Boolean.parseBoolean(c[6].trim())) admitemPerCapita.add(c[0].trim());
        }

        for (String linha : linhas(REGRAS)) {
            String[] c = linha.split(";", -1);
            if (!Boolean.parseBoolean(c[8].trim())) continue;

            TipoRegra tipo = TipoRegra.valueOf(c[2].trim());
            if (!tipo.avaliaIndicador()) continue;

            assertTrue(admitemPerCapita.contains(c[3].trim()),
                    "Regra " + c[0] + " compara por habitante, mas o indicador "
                            + c[3] + " não admite per capita");
        }
    }

    @Test
    @DisplayName("toda regra declara descrição")
    void descricaoEstaPreenchida() {
        for (String linha : linhas(REGRAS)) {
            String[] c = linha.split(";", -1);
            assertFalse(c[12].trim().isEmpty(), "Regra " + c[0] + " sem descrição");
        }
    }

    /** Códigos da primeira coluna de um catálogo. */
    private Set<String> codigos(String arquivo) {
        Set<String> codigos = new HashSet<>();
        for (String linha : linhas(arquivo)) {
            codigos.add(linha.split(";", -1)[0].trim());
        }
        return codigos;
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
