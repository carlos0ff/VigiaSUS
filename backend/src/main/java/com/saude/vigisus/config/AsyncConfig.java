package com.saude.vigisus.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * Pool de threads dedicado às ingestões de dados.
 *
 * <p>As importações das bases públicas podem levar minutos e não devem
 * competir com as threads que atendem a navegação do usuário. A fila limitada
 * evita que um acúmulo de disparos manuais consuma memória sem controle.</p>
 */
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig {

    /**
     * @return executor usado pelas sincronizações de fontes
     */
    @Bean("ingestaoExecutor")
    public Executor ingestaoExecutor() 
    {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("ingestao-");
        executor.initialize();

        return executor;
    }
}
