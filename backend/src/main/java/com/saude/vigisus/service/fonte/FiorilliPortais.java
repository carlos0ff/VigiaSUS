package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Instalações publicadas no diretório do fornecedor; nenhuma porta é enumerada. */
public final class FiorilliPortais {
    public static final String DIRETORIO="https://fiorilli.com.br/representantes";
    public record Portal(String id,String nome,String base,List<String> entidades,String provedor,String uf,String diretorio,boolean compativel) {
        public String codigo(String tipo) {
            return id.equals("goiana") ? "cegep-"+tipo : (provedor.equals("CEGEP")?"cegep-":"fiorilli-")+id+"-"+tipo;
        }
        public URI consulta(String tipo,int exercicio) {
            int ano=exercicio==0 ? LocalDate.now(ZoneId.of("America/Sao_Paulo")).getYear()-1 : exercicio;
            if (ano<2000 || ano>2100) throw new IllegalArgumentException("Exercício Fiorilli inválido");
            String listagem=switch(tipo) {
                case "contratos" -> "Contratos";
                case "licitacoes" -> "Licitacoes";
                default -> throw new IllegalArgumentException("Listagem Fiorilli inválida");
            };
            return URI.create(base+"/VersaoJson/LicitacoesEContratos/?ConectarExercicio="+ano
                +"&Listagem="+listagem+"&Ano="+ano+"&Empresa=1&MostraDadosConsolidado=True&ContratosApenasPublicados=False");
        }
    }
    public static List<Portal> carregar() {
        try(var in=new ClassPathResource("catalogo/fiorilli-portais.json").getInputStream()) {
            JsonNode manifest=new ObjectMapper().readTree(in);
            var result=new ArrayList<Portal>();
            var ids=new HashSet<String>(); var bases=new HashSet<String>();
            for(var p:manifest.path("portais")) {
                String id=p.path("id").asText(),base=p.path("base").asText();
                URI uri=URI.create(base);
                if (!id.matches("[a-z0-9-]{1,38}") || !ids.add(id) || !bases.add(base)
                    || !List.of("http","https").contains(uri.getScheme()) || uri.getHost()==null
                    || uri.getUserInfo()!=null || uri.getQuery()!=null || !uri.getPath().matches("(?i).*/transparencia[a-z0-9_-]*"))
                    throw new IllegalStateException("Instalação Fiorilli inválida ou duplicada: "+id);
                var entidades=new ArrayList<String>();
                for(var e:p.path("entidades")) entidades.add(e.asText());
                result.add(new Portal(id,p.path("nome").asText(),base,List.copyOf(entidades),p.path("provedor").asText("Fiorilli"),p.path("uf").asText(),p.path("diretorio").asText(),p.path("compativel").asBoolean()));
            }
            if(result.isEmpty()) throw new IllegalStateException("Diretório Fiorilli vazio");
            return List.copyOf(result);
        } catch(Exception e) { throw new IllegalStateException("Não foi possível ler o catálogo de portais Fiorilli",e); }
    }
    private FiorilliPortais() {}
}
