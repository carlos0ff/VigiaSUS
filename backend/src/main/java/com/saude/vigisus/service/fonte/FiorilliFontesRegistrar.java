package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saude.vigisus.service.fonte.FiorilliPortais;
import com.saude.vigisus.service.fonte.JsonPublicoAdapter;
import com.saude.vigisus.service.fonte.RegistroFonteStore;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class FiorilliFontesRegistrar
implements BeanDefinitionRegistryPostProcessor {
    private ConfigurableListableBeanFactory factory;

    @Override
    public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) throws BeansException {
        for (FiorilliPortais.Portal portal : FiorilliPortais.carregar()) {
            for (String tipo : List.of("contratos", "licitacoes")) {
                RootBeanDefinition definition = new RootBeanDefinition(JsonPublicoAdapter.class);
                definition.setInstanceSupplier(() -> this.criar(portal, tipo));
                registry.registerBeanDefinition("fonte-" + portal.codigo(tipo), definition);
            }
        }
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory factory) {
        this.factory = factory;
    }

    private JsonPublicoAdapter criar(FiorilliPortais.Portal portal, String tipo) {
        Environment env = this.factory.getBean(Environment.class);
        int exercicio = env.getProperty("cegep.exercicio", Integer.class, 0);
        String id = tipo.equals("contratos") ? "CODIGO" : "NLICITACAO";
        return new JsonPublicoAdapter(portal.codigo(tipo), () -> portal.consulta(tipo, exercicio), () -> String.valueOf(exercicio == 0 ? LocalDate.now(ZoneId.of("America/Sao_Paulo")).getYear() - 1 : exercicio), List.of("EMPRESA", id), List.of("EMPRESA", id), this.factory.getBean(RegistroFonteStore.class), this.factory.getBean(ObjectMapper.class));
    }
}

