import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';

import { ExploradorComponent } from './explorador';
import {
  Consulta,
  Indicador,
  IndicadorService,
  Localidade,
  Serie,
} from '../../services/indicador.service';

/**
 * Verifica a renderização do Explorador contra um serviço dublê.
 *
 * Os dados dos dublês são cópias das respostas reais da API — PIB de Aracaju em
 * 2023, com a população de fato gravada na ingestão. Usar números verdadeiros
 * faz os testes pegarem erros de formatação e de cálculo per capita que um
 * valor inventado e redondo esconderia.
 */

const INDICADOR_PIB: Indicador = {
  codigo: 'pib-municipal',
  nome: 'PIB municipal a preços correntes',
  descricao: 'Produto Interno Bruto de cada município',
  unidade: 'Mil Reais',
  nivelTerritorial: 'MUNICIPIO',
  nivelRotulo: 'Município',
  periodicidade: 'Anual',
  metodologia: 'Sistema de Contas Regionais do IBGE, agregado 5938, variável 37.',
  admitePerCapita: true,
  fatorPerCapita: 1,
  unidadePerCapita: 'Mil Reais por habitante',
  fonteCodigo: 'ibge-pib-municipal',
  fonteNome: 'PIB Municipal',
  fonteOrgao: 'IBGE',
  ultimaAtualizacao: '2026-10-26T16:40:55.124113Z',
  totalValores: 33420,
  totalLocalidades: 5570,
  periodos: ['2018', '2019', '2020', '2021', '2022', '2023'],
  ultimoPeriodo: null,
  totalUltimoPeriodo: null,
  ultimoPeriodoPreliminar: false,
};

/** Indicador sem per capita, para checar que a alternância não é oferecida. */
const INDICADOR_SEM_PER_CAPITA: Indicador = {
  ...INDICADOR_PIB,
  codigo: 'indicador-absoluto',
  nome: 'Indicador absoluto',
  admitePerCapita: false,
  fatorPerCapita: 1,
  unidadePerCapita: 'Casos por habitante',
  totalValores: 10,
};

const CONSULTA: Consulta = {
  indicador: INDICADOR_PIB,
  filtros: {
    uf: 'SE',
    codigoMunicipio: null,
    periodoInicio: '2021',
    periodoFim: '2023',
    geradoEm: '2026-10-26T16:41:11.564396337Z',
  },
  pagina: 0,
  tamanhoPagina: 25,
  totalElementos: 225,
  totalPaginas: 9,
  valores: [
    {
      codigoLocalidade: 2800308,
      nomeLocalidade: 'Aracaju',
      siglaUf: 'SE',
      periodo: '2023',
      valor: 22291877,
      denominador: 623328,
      valorPorHabitante: 35.762676,
      situacao: 'CONSOLIDADO',
      situacaoRotulo: 'Consolidado',
    },
    {
      codigoLocalidade: 2802908,
      nomeLocalidade: 'Itabaiana',
      siglaUf: 'SE',
      periodo: '2023',
      valor: 2942686,
      denominador: 110041,
      valorPorHabitante: 26.741724,
      situacao: 'CONSOLIDADO',
      situacaoRotulo: 'Consolidado',
    },
  ],
};

const SERIE: Serie = {
  indicador: INDICADOR_PIB,
  codigoLocalidade: 2800308,
  nomeLocalidade: 'Aracaju',
  siglaUf: 'SE',
  pontos: [
    { periodo: '2018', valor: 17378213, valorPorHabitante: 27.879725, situacao: 'CONSOLIDADO' },
    { periodo: '2019', valor: 17529350, valorPorHabitante: 28.122192, situacao: 'CONSOLIDADO' },
    { periodo: '2020', valor: 16450111, valorPorHabitante: 26.390778, situacao: 'CONSOLIDADO' },
    { periodo: '2021', valor: 18405678, valorPorHabitante: 29.528078, situacao: 'CONSOLIDADO' },
    { periodo: '2022', valor: 20604498, valorPorHabitante: 33.055627, situacao: 'CONSOLIDADO' },
    { periodo: '2023', valor: 22291877, valorPorHabitante: 35.762676, situacao: 'CONSOLIDADO' },
  ],
};

const UFS: Localidade[] = [
  { codigoIbge: 28, nome: 'Sergipe', tipo: 'UF', siglaUf: 'SE', codigoUf: null, regiao: 'Nordeste', populacao: null, anoPopulacao: null },
  { codigoIbge: 35, nome: 'São Paulo', tipo: 'UF', siglaUf: 'SP', codigoUf: null, regiao: 'Sudeste', populacao: null, anoPopulacao: null },
];

const MUNICIPIOS: Localidade[] = [
  { codigoIbge: 2800308, nome: 'Aracaju', tipo: 'MUNICIPIO', siglaUf: 'SE', codigoUf: 28, regiao: 'Nordeste', populacao: 623328, anoPopulacao: 2026 },
];

/** Registra as chamadas feitas, para checar que os filtros chegam ao servidor. */
class IndicadorServiceDuble {
  consultas: { codigo: string; filtros: Record<string, unknown> }[] = [];
  indicadores: Indicador[] = [INDICADOR_PIB, INDICADOR_SEM_PER_CAPITA];
  consulta: Consulta | null = CONSULTA;

  listar() {
    return of(this.indicadores);
  }

  consultar(codigo: string, filtros: Record<string, unknown> = {}) {
    this.consultas.push({ codigo, filtros });
    return of(this.consulta);
  }

  serie() {
    return of(SERIE);
  }

  ufs() {
    return of(UFS);
  }

  municipios() {
    return of(MUNICIPIOS);
  }
}

describe('ExploradorComponent', () => {
  let duble: IndicadorServiceDuble;

  async function montar() {
    duble = new IndicadorServiceDuble();

    await TestBed.configureTestingModule({
      imports: [ExploradorComponent],
      providers: [{ provide: IndicadorService, useValue: duble }],
    }).compileComponents();

    const fixture = TestBed.createComponent(ExploradorComponent);
    fixture.detectChanges();
    return fixture;
  }

  /** Texto das células de uma linha da tabela de resultados. */
  function celulas(fixture: Awaited<ReturnType<typeof montar>>, linha: number): string[] {
    const linhas = fixture.nativeElement.querySelectorAll('tbody tr');
    return [...linhas[linha].querySelectorAll('td')].map(td =>
      (td as HTMLElement).textContent!.trim(),
    );
  }

  it('consulta o primeiro indicador com dados ao abrir', async () => {
    const fixture = await montar();

    expect(duble.consultas.length).toBe(1);
    expect(duble.consultas[0].codigo).toBe('pib-municipal');
  });

  it('renderiza os valores da consulta na tabela', async () => {
    const fixture = await montar();

    const linhas = fixture.nativeElement.querySelectorAll('tbody tr');
    expect(linhas.length).toBe(2);

    const primeira = celulas(fixture, 0);
    expect(primeira[0]).toBe('Aracaju');
    expect(primeira[1]).toBe('SE');
    expect(primeira[2]).toBe('2023');
    expect(primeira[3].replace(/ /g, ' ')).toBe('22.291.877');
    expect(primeira[5]).toBe('Consolidado');
  });

  it('alterna para valor por habitante e troca o rótulo da unidade', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    expect(componente.unidadeAtual()).toBe('Mil Reais');

    componente.alternarPerCapita();
    fixture.detectChanges();

    expect(componente.unidadeAtual()).toBe('Mil Reais por habitante');
    expect(celulas(fixture, 0)[3]).toBe('35,76');
  });

  it('não oferece per capita para indicador que não o admite', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.aoTrocarIndicador('indicador-absoluto');
    fixture.detectChanges();

    expect(componente.podePerCapita()).toBe(false);

    componente.alternarPerCapita();
    expect(componente.perCapita()).toBe(false);
  });

  it('envia o filtro territorial ao servidor e reinicia a paginação', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.irPara(3);
    componente.aoTrocarUf('SE');
    fixture.detectChanges();

    const ultima = duble.consultas[duble.consultas.length - 1];
    expect(ultima.filtros['uf']).toBe('SE');
    expect(ultima.filtros['pagina']).toBe(0);
    expect(componente.municipios().length).toBe(1);
  });

  it('envia o recorte temporal ao servidor', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.periodoInicio.set('2021');
    componente.periodoFim.set('2023');
    componente.aplicarFiltros();

    const ultima = duble.consultas[duble.consultas.length - 1];
    expect(ultima.filtros['periodoInicio']).toBe('2021');
    expect(ultima.filtros['periodoFim']).toBe('2023');
  });

  it('exibe a procedência junto do resultado', async () => {
    const fixture = await montar();
    const texto = fixture.nativeElement.textContent as string;

    expect(texto).toContain('Procedência');
    expect(texto).toContain('PIB Municipal');
    expect(texto).toContain('IBGE');
    expect(texto).toContain('2018 a 2023');
    expect(texto).toContain('agregado 5938');
  });

  it('desenha a série histórica com um ponto por período', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.verSerie(2800308);
    fixture.detectChanges();

    expect(componente.pontosGrafico().length).toBe(6);
    expect(componente.caminhoGrafico().startsWith('M ')).toBe(true);

    const circulos = fixture.nativeElement.querySelectorAll('svg circle');
    expect(circulos.length).toBe(6);

    const texto = fixture.nativeElement.textContent as string;
    expect(texto).toContain('Aracaju');
    expect(texto).toContain('não em zero');
  });

  it('mostra estado vazio quando a consulta não retorna valores', async () => {
    duble = new IndicadorServiceDuble();
    const fixture = await montar();

    duble.consulta = { ...CONSULTA, valores: [], totalElementos: 0, totalPaginas: 0 };
    fixture.componentInstance.aplicarFiltros();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Nenhum valor para estes filtros');
  });

  it('avisa quando não há indicador disponível', async () => {
    duble = new IndicadorServiceDuble();
    duble.indicadores = [];

    await TestBed.configureTestingModule({
      imports: [ExploradorComponent],
      providers: [{ provide: IndicadorService, useValue: duble }],
    }).compileComponents();

    const fixture = TestBed.createComponent(ExploradorComponent);
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Nenhum indicador disponível');
    expect(duble.consultas.length).toBe(0);
  });
});
