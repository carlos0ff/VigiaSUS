package com.saude.vigisus.service.fonte;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.springframework.core.io.ClassPathResource;

public final class FiorilliPortais {
    public static final String DIRETORIO = "https://fiorilli.com.br/representantes";

    public static List<Portal> carregar() {
        try (InputStream in = new ClassPathResource("catalogo/fiorilli-portais.json").getInputStream()) {
            JsonNode manifest = new ObjectMapper().readTree(in);
            ArrayList<Portal> result = new ArrayList<Portal>();
            HashSet<String> ids = new HashSet<String>();
            HashSet<String> bases = new HashSet<String>();
            for (JsonNode p : manifest.path("portais")) {
                String id = p.path("id").asText();
                String base = p.path("base").asText();
                URI uri = URI.create(base);
                if (!(id.matches("[a-z0-9-]{1,38}") && ids.add(id) && bases.add(base) && List.of("http", "https").contains(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null && uri.getQuery() == null && uri.getPath().matches("(?i).*/transparencia[a-z0-9_-]*"))) {
                    throw new IllegalStateException("Instala\u00e7\u00e3o Fiorilli inv\u00e1lida ou duplicada: " + id);
                }
                ArrayList<String> entidades = new ArrayList<String>();
                for (JsonNode e : p.path("entidades")) {
                    entidades.add(e.asText());
                }
                result.add(new Portal(id, p.path("nome").asText(), base, List.copyOf(entidades), p.path("provedor").asText("Fiorilli"), p.path("uf").asText(), p.path("diretorio").asText(), p.path("compativel").asBoolean()));
            }
            if (result.isEmpty()) {
                throw new IllegalStateException("Diret\u00f3rio Fiorilli vazio");
            }
            return List.copyOf(result);
        }
        catch (Exception e) {
            throw new IllegalStateException("N\u00e3o foi poss\u00edvel ler o cat\u00e1logo de portais Fiorilli", e);
        }
    }

    private FiorilliPortais() {
    }

    public record Portal(String id, String nome, String base, List<String> entidades, String provedor, String uf, String diretorio, boolean compativel) {
        public String codigo(String tipo) {
            return this.id.equals("goiana") ? "cegep-" + tipo : (this.provedor.equals("CEGEP") ? "cegep-" : "fiorilli-") + this.id + "-" + tipo;
        }

        public URI consulta(String tipo, int exercicio) {
            int ano;
            int n = ano = exercicio == 0 ? LocalDate.now(ZoneId.of("America/Sao_Paulo")).getYear() - 1 : exercicio;
            if (ano < 2000 || ano > 2100) {
                throw new IllegalArgumentException("Exerc\u00edcio Fiorilli inv\u00e1lido");
            }
            String listagem = switch (tipo) {
                case "contratos" -> "Contratos";
                case "licitacoes" -> "Licitacoes";
                default -> throw new IllegalArgumentException("Listagem Fiorilli inv\u00e1lida");
            };
            return URI.create(this.base + "/VersaoJson/LicitacoesEContratos/?ConectarExercicio=" + ano + "&Listagem=" + listagem + "&Ano=" + ano + "&Empresa=1&MostraDadosConsolidado=True&ContratosApenasPublicados=False");
        }
    }
}

