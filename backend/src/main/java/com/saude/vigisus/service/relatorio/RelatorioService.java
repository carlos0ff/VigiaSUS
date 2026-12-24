package com.saude.vigisus.service.relatorio;

import com.saude.vigisus.api.dto.relatorio.RelatorioGerado;
import com.saude.vigisus.domain.relatorio.FormatoExportacao;
import com.saude.vigisus.domain.relatorio.Relatorio;
import com.saude.vigisus.repository.relatorio.RelatorioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Operações sobre relatórios salvos: montagem, exportação e nomeação de arquivo.
 *
 * <p>Centraliza a escolha do exportador para que acrescentar um formato seja
 * publicar um novo {@link ExportadorRelatorio} — nenhum componente central
 * precisa mudar, do mesmo modo que ocorre com os adaptadores de fonte.</p>
 */
@Service
public class RelatorioService {

    private final RelatorioRepository repository;
    private final MontadorRelatorio montador;
    private final Map<FormatoExportacao, ExportadorRelatorio> exportadores;

    /**
     * @param repository   definições salvas
     * @param montador     montagem do relatório sobre os valores correntes
     * @param exportadores exportadores publicados como bean, indexados pelo formato
     */
    public RelatorioService(RelatorioRepository repository,
                            MontadorRelatorio montador,
                            List<ExportadorRelatorio> exportadores) {
        this.repository = repository;
        this.montador = montador;
        this.exportadores = exportadores.stream()
                .collect(Collectors.toMap(ExportadorRelatorio::formato, Function.identity()));
    }

    /**
     * Monta um relatório salvo sobre os valores atualmente gravados.
     *
     * @param codigo código do relatório
     * @return o relatório montado, ou vazio se o código não existir
     */
    @Transactional(readOnly = true)
    public Optional<RelatorioGerado> gerar(String codigo) {
        return repository.findByCodigo(codigo).map(montador::montar);
    }

    /**
     * Exporta um relatório salvo no formato pedido.
     *
     * @param codigo  código do relatório
     * @param formato formato de saída
     * @return o arquivo gerado, ou vazio se o código não existir
     * @throws Exception falha de serialização do formato
     */
    @Transactional(readOnly = true)
    public Optional<Arquivo> exportar(String codigo, FormatoExportacao formato) throws Exception {
        Optional<Relatorio> encontrado = repository.findByCodigo(codigo);
        if (encontrado.isEmpty()) return Optional.empty();

        Relatorio relatorio = encontrado.get();
        RelatorioGerado gerado = montador.montar(relatorio);

        ExportadorRelatorio exportador = exportadores.get(formato);
        if (exportador == null) {
            throw new IllegalStateException("Nenhum exportador registrado para " + formato);
        }

        return Optional.of(new Arquivo(
                nomeDoArquivo(relatorio, formato),
                formato.getTipoConteudo(),
                exportador.exportar(gerado)));
    }

    /**
     * @return formatos com exportador implementado
     */
    public List<FormatoExportacao> formatosDisponiveis() {
        return exportadores.keySet().stream()
                .sorted()
                .toList();
    }

    /**
     * Nome do arquivo baixado.
     *
     * <p>Leva o código do relatório e a data: quem exporta o mesmo relatório em
     * semanas diferentes precisa distinguir os arquivos na pasta de downloads,
     * já que o conteúdo muda conforme a fonte é ressincronizada.</p>
     *
     * @param relatorio definição salva
     * @param formato   formato de saída
     * @return nome com extensão, sem acentos nem espaços
     */
    private String nomeDoArquivo(Relatorio relatorio, FormatoExportacao formato) {
        String base = Normalizer.normalize(relatorio.getCodigo(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^A-Za-z0-9-]", "-")
                .replaceAll("-{2,}", "-")
                .toLowerCase();

        return "vigiasus-" + base + "-" + LocalDate.now() + "." + formato.getExtensao();
    }

    /**
     * Arquivo pronto para download.
     *
     * @param nome         nome sugerido ao navegador
     * @param tipoConteudo tipo de conteúdo HTTP
     * @param conteudo     bytes do arquivo
     */
    public record Arquivo(String nome, String tipoConteudo, byte[] conteudo) {
    }
}
