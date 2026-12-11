package com.saude.vigisus.service.relatorio;

import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;
import com.saude.vigisus.domain.relatorio.FormatoExportacao;
import com.saude.vigisus.domain.relatorio.Relatorio;
import com.saude.vigisus.repository.relatorio.RelatorioRepository;
import com.saude.vigisus.service.relatorio.ExportadorRelatorio;
import com.saude.vigisus.service.relatorio.MontadorRelatorio;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RelatorioService {
    private final RelatorioRepository repository;
    private final MontadorRelatorio montador;
    private final Map<FormatoExportacao, ExportadorRelatorio> exportadores;

    public RelatorioService(RelatorioRepository repository, MontadorRelatorio montador, List<ExportadorRelatorio> exportadores) {
        this.repository = repository;
        this.montador = montador;
        this.exportadores = exportadores.stream().collect(Collectors.toMap(ExportadorRelatorio::formato, Function.identity()));
    }

    @Transactional(readOnly=true)
    public Optional<RelatorioGerado> gerar(String codigo) {
        return this.repository.findByCodigo(codigo).map(this.montador::montar);
    }

    @Transactional(readOnly=true)
    public Optional<Arquivo> exportar(String codigo, FormatoExportacao formato) throws Exception {
        Optional<Relatorio> encontrado = this.repository.findByCodigo(codigo);
        if (encontrado.isEmpty()) {
            return Optional.empty();
        }
        Relatorio relatorio = encontrado.get();
        RelatorioGerado gerado = this.montador.montar(relatorio);
        ExportadorRelatorio exportador = this.exportadores.get((Object)formato);
        if (exportador == null) {
            throw new IllegalStateException("Nenhum exportador registrado para " + String.valueOf((Object)formato));
        }
        return Optional.of(new Arquivo(this.nomeDoArquivo(relatorio, formato), formato.getTipoConteudo(), exportador.exportar(gerado)));
    }

    public List<FormatoExportacao> formatosDisponiveis() {
        return this.exportadores.keySet().stream().sorted().toList();
    }

    private String nomeDoArquivo(Relatorio relatorio, FormatoExportacao formato) {
        String base = Normalizer.normalize(relatorio.getCodigo(), Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^A-Za-z0-9-]", "-").replaceAll("-{2,}", "-").toLowerCase();
        return "vigiasus-" + base + "-" + String.valueOf(LocalDate.now()) + "." + formato.getExtensao();
    }

    public record Arquivo(String nome, String tipoConteudo, byte[] conteudo) {
    }
}

