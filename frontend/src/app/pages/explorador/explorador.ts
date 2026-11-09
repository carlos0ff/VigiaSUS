import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  Consulta,
  Indicador,
  IndicadorService,
  Localidade,
  Serie,
} from '../../services/indicador.service';

/** Ponto já projetado em coordenadas do gráfico. */
interface PontoGrafico {
  x: number;
  y: number;
  periodo: string;
  rotulo: string;
}

/**
 * Explorador de Dados: consulta os valores dos indicadores com filtros
 * territoriais e temporais combináveis.
 *
 * Cada consulta vai ao servidor com os filtros aplicados — as séries municipais
 * têm dezenas de milhares de linhas, inviáveis de filtrar no cliente. A
 * procedência devolvida com a página é exibida junto da tabela, para que um
 * resultado copiado da tela continue verificável.
 */
@Component({
  selector: 'app-explorador',
  imports: [FormsModule],
  templateUrl: './explorador.html',
})
export class ExploradorComponent implements OnInit {
  private service = inject(IndicadorService);

  indicadores = signal<Indicador[]>([]);
  ufs = signal<Localidade[]>([]);
  municipios = signal<Localidade[]>([]);

  codigoIndicador = signal('');
  uf = signal('');
  municipio = signal<number | null>(null);
  periodoInicio = signal('');
  periodoFim = signal('');
  pagina = signal(0);

  consulta = signal<Consulta | null>(null);
  serie = signal<Serie | null>(null);
  carregando = signal(false);
  backendOffline = signal(false);

  /** Alterna entre valor bruto e valor por habitante na tabela e no gráfico. */
  perCapita = signal(false);

  indicadorAtual = computed(() =>
    this.indicadores().find(i => i.codigo === this.codigoIndicador()) ?? null,
  );

  /** Períodos disponíveis no indicador escolhido, para os seletores de recorte. */
  periodos = computed(() => this.indicadorAtual()?.periodos ?? []);

  /** Primeiro e último período cobertos, já formatados para a procedência. */
  faixaPeriodos = computed(() => {
    const periodos = this.periodos();
    if (periodos.length === 0) return '—';
    return periodos.length === 1
      ? periodos[0]
      : `${periodos[0]} a ${periodos[periodos.length - 1]}`;
  });

  /**
   * Rótulo curto do botão de taxa.
   *
   * Vem do fator do indicador: "por habitante" serve ao PIB, mas para hospitais
   * a taxa é por 100 mil — o botão não pode prometer uma base e a tabela
   * mostrar outra.
   */
  rotuloTaxa = computed(() => {
    const fator = this.indicadorAtual()?.fatorPerCapita ?? 1;
    if (fator <= 1) return 'Por habitante';
    if (fator === 1_000) return 'Por mil habitantes';
    if (fator === 1_000_000) return 'Por milhão de habitantes';
    if (fator % 1_000 === 0) return `Por ${fator / 1_000} mil habitantes`;
    return `Por ${fator} habitantes`;
  });

  /** Só oferece a taxa por habitante quando o indicador a admite. */
  podePerCapita = computed(() => this.indicadorAtual()?.admitePerCapita ?? false);

  ngOnInit(): void {
    this.service.ufs().subscribe(ufs => this.ufs.set(ufs));

    this.service.listar().subscribe(indicadores => {
      this.indicadores.set(indicadores);
      this.backendOffline.set(indicadores.length === 0);

      const comDados = indicadores.find(i => i.totalValores > 0) ?? indicadores[0];
      if (comDados) {
        this.codigoIndicador.set(comDados.codigo);
        this.consultar();
      }
    });
  }

  /** Executa a consulta com os filtros atuais, voltando à primeira página. */
  consultar(): void {
    const codigo = this.codigoIndicador();
    if (!codigo) return;

    this.carregando.set(true);
    this.serie.set(null);

    this.service
      .consultar(codigo, {
        uf: this.uf() || undefined,
        municipio: this.municipio() ?? undefined,
        periodoInicio: this.periodoInicio() || undefined,
        periodoFim: this.periodoFim() || undefined,
        pagina: this.pagina(),
        tamanho: 25,
      })
      .subscribe(resultado => {
        this.consulta.set(resultado);
        this.backendOffline.set(resultado === null);
        this.carregando.set(false);
      });
  }

  /** Reinicia a paginação e consulta de novo; usado por toda mudança de filtro. */
  aplicarFiltros(): void {
    this.pagina.set(0);
    this.consultar();
  }

  aoTrocarIndicador(codigo: string): void {
    this.codigoIndicador.set(codigo);
    this.periodoInicio.set('');
    this.periodoFim.set('');
    this.perCapita.set(false);
    this.aplicarFiltros();
  }

  aoTrocarUf(sigla: string): void {
    this.uf.set(sigla);
    this.municipio.set(null);
    this.municipios.set([]);

    if (sigla) {
      this.service.municipios(sigla).subscribe(lista => this.municipios.set(lista));
    }
    this.aplicarFiltros();
  }

  aoTrocarMunicipio(codigo: string): void {
    this.municipio.set(codigo ? Number(codigo) : null);
    this.aplicarFiltros();
  }

  irPara(pagina: number): void {
    const total = this.consulta()?.totalPaginas ?? 0;
    if (pagina < 0 || pagina >= total) return;
    this.pagina.set(pagina);
    this.consultar();
  }

  limparFiltros(): void {
    this.uf.set('');
    this.municipio.set(null);
    this.municipios.set([]);
    this.periodoInicio.set('');
    this.periodoFim.set('');
    this.aplicarFiltros();
  }

  /** Abre a série histórica de uma localidade da tabela. */
  verSerie(codigoLocalidade: number): void {
    const codigo = this.codigoIndicador();
    if (!codigo) return;

    this.service.serie(codigo, codigoLocalidade).subscribe(serie => this.serie.set(serie));
  }

  fecharSerie(): void {
    this.serie.set(null);
  }

  // ─── Gráfico ────────────────────────────────────────────────────────────
  // Linha desenhada em SVG a partir da série carregada. A escala vertical
  // começa no mínimo da própria série, não em zero: para valores nominais de
  // PIB, um eixo ancorado em zero achataria toda a variação do período.

  private readonly larguraGrafico = 640;
  private readonly alturaGrafico = 180;
  private readonly margem = 28;

  pontosGrafico = computed<PontoGrafico[]>(() => {
    const serie = this.serie();
    if (!serie || serie.pontos.length === 0) return [];

    const valores = serie.pontos.map(p => this.valorDoPonto(p.valor, p.valorPorHabitante));
    const minimo = Math.min(...valores);
    const maximo = Math.max(...valores);
    const amplitude = maximo - minimo || 1;

    const passo =
      serie.pontos.length > 1
        ? (this.larguraGrafico - this.margem * 2) / (serie.pontos.length - 1)
        : 0;

    return serie.pontos.map((ponto, indice) => {
      const valor = valores[indice];
      return {
        x: this.margem + passo * indice,
        y:
          this.alturaGrafico -
          this.margem -
          ((valor - minimo) / amplitude) * (this.alturaGrafico - this.margem * 2),
        periodo: ponto.periodo,
        rotulo: this.formatarValor(valor),
      };
    });
  });

  caminhoGrafico = computed(() =>
    this.pontosGrafico()
      .map((p, i) => `${i === 0 ? 'M' : 'L'} ${p.x.toFixed(1)} ${p.y.toFixed(1)}`)
      .join(' '),
  );

  viewBoxGrafico = `0 0 ${this.larguraGrafico} ${this.alturaGrafico}`;

  /** Escolhe entre valor bruto e por habitante conforme o modo ativo. */
  valorDoPonto(valor: number, porHabitante: number | null): number {
    return this.perCapita() && porHabitante !== null ? porHabitante : valor;
  }

  /** Rótulo da unidade conforme o modo ativo. */
  unidadeAtual(): string {
    const indicador = this.indicadorAtual();
    if (!indicador) return '';
    return this.perCapita() ? indicador.unidadePerCapita : indicador.unidade;
  }

  alternarPerCapita(): void {
    if (!this.podePerCapita()) return;
    this.perCapita.update(v => !v);
  }

  formatarValor(valor: number | null): string {
    if (valor === null || valor === undefined) return '—';
    const casas = Math.abs(valor) < 100 ? 2 : 0;
    return valor.toLocaleString('pt-BR', {
      minimumFractionDigits: casas,
      maximumFractionDigits: casas,
    });
  }

  formatarData(iso: string | null): string {
    if (!iso) return '—';
    return new Date(iso).toLocaleString('pt-BR', {
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
    });
  }

  /** Cor do chip de maturidade; dado preliminar precisa se distinguir à vista. */
  corSituacao(situacao: string): string {
    switch (situacao) {
      case 'PRELIMINAR':
        return '#facc15';
      case 'REVISADO':
        return '#a78bfa';
      default:
        return '#8a9e91';
    }
  }
}
