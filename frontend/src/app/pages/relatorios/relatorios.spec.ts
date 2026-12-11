import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';

import { RelatoriosComponent } from './relatorios';
import {
  FormatoExportacao,
  Relatorio,
  RelatorioGerado,
  RelatorioService,
} from '../../services/relatorio.service';
import { Indicador, IndicadorService, Localidade } from '../../services/indicador.service';

/**
 * Verifica a tela de relatórios contra serviços dublês.
 *
 * O comportamento que mais importa é a prévia mostrar procedência, metodologia
 * e limitações antes da tabela: é o que faz quem confere na tela ver o mesmo
 * documento que vai circular depois de exportado.
 */

const RELATORIO: Relatorio = {
  codigo: 'pib-sergipe-2021-2023',
  titulo: 'PIB per capita dos municípios de Sergipe',
  descricao: 'Série 2021-2023 do PIB municipal por habitante.',
  indicadorCodigo: 'pib-municipal',
  indicadorNome: 'PIB municipal a preços correntes',
  fonteNome: 'PIB Municipal',
  siglaUf: 'SE',
  codigoMunicipio: null,
  periodoInicio: '2021',
  periodoFim: '2023',
  usarPerCapita: true,
  observacoes: 'Valores nominais.',
  criadoEm: '2026-10-27T21:56:26Z',
  atualizadoEm: '2026-10-27T21:56:26Z',
};

const PREVIA: RelatorioGerado = {
  codigo: RELATORIO.codigo,
  titulo: RELATORIO.titulo,
  descricao: RELATORIO.descricao,
  procedencia: {
    indicadorCodigo: 'pib-municipal',
    indicadorNome: 'PIB municipal a preços correntes',
    metodologia: 'Sistema de Contas Regionais do IBGE, agregado 5938, variável 37.',
    fonteNome: 'PIB Municipal',
    fonteOrgao: 'IBGE',
    fonteUrl: 'https://servicodados.ibge.gov.br/api/docs',
    periodicidade: 'Anual',
    ultimaAtualizacao: '2026-10-26T16:41:00Z',
    periodosCobertos: '2018 a 2023',
  },
  recorte: { territorio: 'Sergipe (SE)', periodo: '2021 a 2023', baseDeCalculo: 'Por habitante' },
  estatisticas: {
    linhas: 225,
    localidades: 75,
    periodos: 3,
    menorValor: 9.247717,
    maiorValor: 87.856166,
    mediaSimples: 21.2062,
    rotuloDaMedia: 'Média simples entre as linhas, sem ponderação por população',
  },
  limitacoes: [
    'As taxas usam a população capturada na ingestão de cada valor.',
    'Os dados refletem a última sincronização da fonte.',
  ],
  observacoes: 'Valores nominais.',
  unidade: 'Mil Reais por habitante',
  perCapita: true,
  geradoEm: '2026-10-27T21:56:00Z',
  linhas: [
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
  ],
  truncado: false,
  totalDisponivel: 225,
};

const INDICADORES: Indicador[] = [
  {
    codigo: 'pib-municipal',
    nome: 'PIB municipal a preços correntes',
    descricao: null,
    unidade: 'Mil Reais',
    nivelTerritorial: 'MUNICIPIO',
    nivelRotulo: 'Município',
    periodicidade: 'Anual',
    metodologia: null,
    admitePerCapita: true,
    fatorPerCapita: 1,
    unidadePerCapita: 'Mil Reais por habitante',
    fonteCodigo: 'ibge-pib-municipal',
    fonteNome: 'PIB Municipal',
    fonteOrgao: 'IBGE',
    ultimaAtualizacao: null,
    totalValores: 33420,
    totalLocalidades: 5570,
    periodos: ['2021', '2022', '2023'],
    ultimoPeriodo: null,
    totalUltimoPeriodo: null,
    ultimoPeriodoPreliminar: false,
  },
  {
    codigo: 'indicador-absoluto',
    nome: 'Indicador sem per capita',
    descricao: null,
    unidade: 'Casos',
    nivelTerritorial: 'MUNICIPIO',
    nivelRotulo: 'Município',
    periodicidade: 'Anual',
    metodologia: null,
    admitePerCapita: false,
    fatorPerCapita: 1,
    unidadePerCapita: 'Casos por habitante',
    fonteCodigo: 'outra',
    fonteNome: 'Outra',
    fonteOrgao: 'MS',
    ultimaAtualizacao: null,
    totalValores: 10,
    totalLocalidades: 5,
    periodos: ['2023'],
    ultimoPeriodo: null,
    totalUltimoPeriodo: null,
    ultimoPeriodoPreliminar: false,
  },
];

const UFS: Localidade[] = [
  { codigoIbge: 28, nome: 'Sergipe', tipo: 'UF', siglaUf: 'SE', codigoUf: null, regiao: 'Nordeste', populacao: null, anoPopulacao: null },
];

class RelatorioServiceDuble {
  relatorios: Relatorio[] = [RELATORIO];
  previaRetornada: RelatorioGerado | null = PREVIA;
  criados: unknown[] = [];
  exportacoes: { codigo: string; formato: FormatoExportacao }[] = [];
  removidos: string[] = [];
  falharEscrita = false;

  listar() {
    return of(this.relatorios);
  }

  formatos() {
    return of(['CSV', 'XLSX', 'PDF'] as FormatoExportacao[]);
  }

  previa() {
    return of(this.previaRetornada);
  }

  criar(pedido: unknown) {
    this.criados.push(pedido);
    return this.falharEscrita ? throwError(() => new Error('duplicado')) : of(RELATORIO);
  }

  remover(codigo: string) {
    this.removidos.push(codigo);
    return this.falharEscrita ? throwError(() => new Error('rede')) : of(undefined as void);
  }

  exportar(codigo: string, formato: FormatoExportacao) {
    this.exportacoes.push({ codigo, formato });
    return this.falharEscrita
      ? throwError(() => new Error('rede'))
      : of(new Blob(['dados'], { type: 'text/csv' }));
  }
}

class IndicadorServiceDuble {
  listar() {
    return of(INDICADORES);
  }
  ufs() {
    return of(UFS);
  }
}

describe('RelatoriosComponent', () => {
  let duble: RelatorioServiceDuble;

  async function montar() {
    duble = new RelatorioServiceDuble();

    await TestBed.configureTestingModule({
      imports: [RelatoriosComponent],
      providers: [
        { provide: RelatorioService, useValue: duble },
        { provide: IndicadorService, useValue: new IndicadorServiceDuble() },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(RelatoriosComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('lista os relatórios salvos com um botão por formato', async () => {
    const fixture = await montar();
    const texto = fixture.nativeElement.textContent as string;

    expect(fixture.componentInstance.relatorios().length).toBe(1);
    expect(texto).toContain('PIB per capita dos municípios de Sergipe');
    expect(texto).toContain('CSV');
    expect(texto).toContain('XLSX');
    expect(texto).toContain('PDF');
  });

  it('mostra procedência, metodologia e limitações antes da tabela', async () => {
    const fixture = await montar();

    fixture.componentInstance.alternarPrevia(RELATORIO);
    fixture.detectChanges();

    const texto = fixture.nativeElement.textContent as string;
    const posicaoProcedencia = texto.indexOf('Procedência');
    const posicaoLimitacoes = texto.indexOf('Limitações dos dados');
    const posicaoTabela = texto.indexOf('Localidade');

    expect(posicaoProcedencia).toBeGreaterThan(-1);
    expect(posicaoLimitacoes).toBeGreaterThan(-1);
    // No documento exportado a ressalva vem antes dos números; a tela segue a
    // mesma ordem para que a conferência veja o que vai circular.
    expect(posicaoLimitacoes).toBeLessThan(posicaoTabela);
    expect(texto).toContain('Sistema de Contas Regionais');
    expect(texto).toContain('2018 a 2023');
  });

  it('diz que a média não é ponderada por população', async () => {
    const fixture = await montar();

    fixture.componentInstance.alternarPrevia(RELATORIO);
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('sem ponderação por população');
  });

  it('apresenta o valor na base do relatório', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.alternarPrevia(RELATORIO);
    fixture.detectChanges();

    expect(componente.valorDaLinha(22291877, 35.762676)).toBe(35.762676);
    expect(fixture.nativeElement.textContent).toContain('35,76');
    expect(fixture.nativeElement.textContent).toContain('Mil Reais por habitante');
  });

  it('fecha a prévia ao clicar no mesmo relatório', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.alternarPrevia(RELATORIO);
    componente.alternarPrevia(RELATORIO);
    fixture.detectChanges();

    expect(componente.relatorioAberto()).toBeNull();
    expect(componente.previa()).toBeNull();
  });

  it('exporta no formato pedido', async () => {
    const fixture = await montar();

    fixture.componentInstance.exportar(RELATORIO, 'PDF', new Event('click'));
    fixture.detectChanges();

    expect(duble.exportacoes).toEqual([{ codigo: RELATORIO.codigo, formato: 'PDF' }]);
    expect(fixture.componentInstance.exportando()).toBeNull();
  });

  it('avisa quando a exportação falha', async () => {
    const fixture = await montar();
    duble.falharEscrita = true;

    fixture.componentInstance.exportar(RELATORIO, 'CSV', new Event('click'));
    fixture.detectChanges();

    expect(fixture.componentInstance.mensagem()?.ok).toBe(false);
    expect(fixture.nativeElement.textContent).toContain('Não foi possível gerar o arquivo');
  });

  it('exige código, título e indicador antes de salvar', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.abrirFormulario();
    componente.salvar();
    fixture.detectChanges();

    expect(duble.criados.length).toBe(0);
    expect(componente.mensagem()?.texto).toContain('obrigatórios');
  });

  it('cria o relatório com os campos preenchidos', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.abrirFormulario();
    componente.atualizarCampo('codigo', 'novo-relatorio');
    componente.atualizarCampo('titulo', 'Novo relatório');
    componente.atualizarCampo('indicadorCodigo', 'pib-municipal');
    componente.atualizarCampo('siglaUf', 'SE');
    componente.atualizarCampo('usarPerCapita', true);
    componente.salvar();
    fixture.detectChanges();

    expect(duble.criados.length).toBe(1);
    expect(duble.criados[0]).toMatchObject({
      codigo: 'novo-relatorio',
      indicadorCodigo: 'pib-municipal',
      siglaUf: 'SE',
      usarPerCapita: true,
    });
    expect(componente.mostrarFormulario()).toBe(false);
  });

  it('não pede taxa para indicador que não a admite', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.abrirFormulario();
    componente.atualizarCampo('codigo', 'absoluto');
    componente.atualizarCampo('titulo', 'Absoluto');
    componente.atualizarCampo('indicadorCodigo', 'indicador-absoluto');
    componente.atualizarCampo('usarPerCapita', true);
    fixture.detectChanges();

    expect(componente.indicadorAdmitePerCapita()).toBe(false);
    expect(fixture.nativeElement.textContent).toContain('não admite leitura por habitante');

    componente.salvar();
    expect(duble.criados[0]).toMatchObject({ usarPerCapita: false });
  });

  it('oferece só os períodos do indicador escolhido', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.abrirFormulario();
    componente.atualizarCampo('indicadorCodigo', 'pib-municipal');
    expect(componente.periodosDoIndicador()).toEqual(['2021', '2022', '2023']);

    componente.atualizarCampo('indicadorCodigo', 'indicador-absoluto');
    expect(componente.periodosDoIndicador()).toEqual(['2023']);
  });

  it('remove uma definição salva', async () => {
    const fixture = await montar();

    fixture.componentInstance.remover(RELATORIO, new Event('click'));
    fixture.detectChanges();

    expect(duble.removidos).toEqual([RELATORIO.codigo]);
  });

  it('avisa quando a prévia não pôde ser montada', async () => {
    duble = new RelatorioServiceDuble();
    const fixture = await montar();

    duble.previaRetornada = null;
    fixture.componentInstance.alternarPrevia(RELATORIO);
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Não foi possível montar a prévia');
  });

  it('mostra estado vazio quando não há relatório salvo', async () => {
    duble = new RelatorioServiceDuble();
    duble.relatorios = [];

    await TestBed.configureTestingModule({
      imports: [RelatoriosComponent],
      providers: [
        { provide: RelatorioService, useValue: duble },
        { provide: IndicadorService, useValue: new IndicadorServiceDuble() },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(RelatoriosComponent);
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Nenhum relatório salvo');
  });
});
