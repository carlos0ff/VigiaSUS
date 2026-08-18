package com.saude.vigisus;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Ponto de entrada da aplicação VigiaSUS.
 *
 * <p>Sistema de detecção de irregularidades em estabelecimentos de saúde do SUS,
 * integrando dados do CNES, BNAFAR/HORUS, Portal da Transparência e TCU.</p>
 */
@SpringBootApplication
public class Application {

    /**
     * Inicializa o contexto Spring e sobe o servidor embutido.
     *
     * @param args argumentos de linha de comando repassados ao Spring Boot
     */
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
