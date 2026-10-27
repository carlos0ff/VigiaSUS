package com.saude.vigisus.service.fonte;

import com.saude.vigisus.domain.fonte.CategoriaFonte;
import com.saude.vigisus.domain.fonte.MetodoIntegracao;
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
 * Verifica a integridade de {@code catalogo/fontes.csv} sem subir o contexto Spring.
 *
 * <p>O catálogo é editado à mão sempre que uma base pública é acrescentada, e um
 * rótulo de categoria ou método digitado errado só apareceria como aviso no log
 * da inicialização — com a fonte silenciosamente classificada como
 * {@code OUTROS}. Estes testes transformam esse deslize em falha de build.</p>
 */
class CatalogoFontesTest {

    private static final String ARQUIVO = "catalogo/fontes.csv";
    private static final int COLUNAS = 9;

    @Test
    @DisplayName("toda linha tem as nove colunas esperadas")
    void todasAsLinhasTemONumeroDeColunas() {
        for (String linha : linhas()) {
            assertEquals(COLUNAS, linha.split(";", -1).length,
                    "Número de colunas incorreto na linha: " + linha);
        }
    }

    @Test
    @DisplayName("códigos de fonte são únicos")
    void codigosSaoUnicos() {
        Set<String> vistos = new HashSet<>();
        for (String linha : linhas()) {
            String codigo = linha.split(";", -1)[0].trim();
            assertFalse(codigo.isEmpty(), "Código vazio na linha: " + linha);
            assertTrue(vistos.add(codigo), "Código duplicado no catálogo: " + codigo);
        }
    }

    @Test
    @DisplayName("categorias e métodos correspondem a enums existentes")
    void categoriasEMetodosSaoValidos() {
        for (String linha : linhas()) {
            String[] c = linha.split(";", -1);
            assertDoesNotThrow(() -> CategoriaFonte.valueOf(c[3].trim()),
                    "Categoria inválida na fonte " + c[0]);
            assertDoesNotThrow(() -> MetodoIntegracao.valueOf(c[4].trim()),
                    "Método de integração inválido na fonte " + c[0]);
        }
    }

    @Test
    @DisplayName("fontes que exigem chave estão marcadas como tal")
    void fontesComChaveEstaoMarcadas() {
        for (String linha : linhas()) {
            String[] c = linha.split(";", -1);
            if (MetodoIntegracao.valueOf(c[4].trim()) == MetodoIntegracao.API_REST_COM_CHAVE) {
                assertEquals("true", c[6].trim(),
                        "Fonte " + c[0] + " usa API com chave mas não está marcada como requer_credencial");
            }
        }
    }

    @Test
    @DisplayName("o adaptador do IBGE aponta para uma fonte existente no catálogo")
    void adaptadorDoIbgeTemFonteCorrespondente() {
        boolean existe = linhas().stream()
                .anyMatch(l -> l.split(";", -1)[0].trim().equals(LocalidadesIbgeAdapter.CODIGO));
        assertTrue(existe, "Nenhuma fonte com o código " + LocalidadesIbgeAdapter.CODIGO);
    }

    /** Lê o CSV do classpath ignorando comentários, linhas vazias e o cabeçalho. */
    private List<String> linhas() {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                getClass().getClassLoader().getResourceAsStream(ARQUIVO), StandardCharsets.UTF_8))) {

            List<String> linhas = new ArrayList<>();
            String linha;
            while ((linha = reader.readLine()) != null) {
                String limpa = linha.trim();
                if (!limpa.isEmpty() && !limpa.startsWith("#") && !limpa.startsWith("codigo;")) {
                    linhas.add(limpa);
                }
            }
            assertFalse(linhas.isEmpty(), "Catálogo de fontes vazio");
            return linhas;

        } catch (Exception e) {
            throw new IllegalStateException("Não foi possível ler " + ARQUIVO, e);
        }
    }
}
