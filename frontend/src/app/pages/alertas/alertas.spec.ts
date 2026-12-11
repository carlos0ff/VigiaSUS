import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Observable, of, throwError } from 'rxjs';

import { AlertasComponent } from './alertas';
import {
  Alerta,
  AlertaService,
  DetalheAlerta,
  FiltrosAlerta,
  PaginaAlertas,
  Procedencia,
  RegraAlerta,
  ResumoAlertas,
} from '../../services/alerta.service';
import { Localidade } from '../../models';

/**
 * Verifica o monitoramento contra um serviço dublê.
 *
 * O que mais importa, e por isso tem teste próprio: os filtros identificam
 * estado e município pelo IBGE; lista e indicadores saem do mesmo recorte; a
 * origem de cada sinal aparece; e a tela nunca apresenta um sinal como
 * irregularidade comprovada.
 */

const PROCEDENCIA_OFICIAL: Procedencia = {
  classificacao: 'OFICIAL',
  classificacaoRotulo: 'Dado oficial',
  classificacaoMotivo: 'Calculado sobre valor consolidado, importado de fonte governamental identificada.',
  fonteCodigo: 'ibge-pib-municipal',
  fonteNome: 'PIB Municipal',
  orgao: 'IBGE',
  urlOrigem: 'https://www.ibge.gov.br/',
  coletadoEm: '2026-11-09T17:45:35Z',
  periodoReferencia: '2023',
  identificadorOriginal: 'indicador pib-municipal · IBGE 1301209 · 2023',
  situacaoValidacao: 'Consolidado na fonte',
};

const ALERTA_VARIACAO: Alerta = {
  id: 1,
  regraCodigo: 'queda-abrupta-pib',
  regraNome: 'Queda abrupta do PIB municipal',
  severidade: 'ALTA',
  severidadeRotulo: 'Alta',
  situacao: 'ABERTO',
  situacaoRotulo: 'Aberto',
  titulo: 'Coari: -19.91% em PIB municipal a preços correntes',
  detalhe: 'PIB municipal passou de 66.24 para 53.05 entre 2022 e 2023. Este é um sinal para investigação, não a confirmação de um evento.',
  codigoIndicador: 'pib-municipal',
  codigoFonte: 'ibge-pib-municipal',
  codigoLocalidade: 1301209,
  nomeLocalidade: 'Coari',
  siglaUf: 'AM',
  periodo: '2023',
  periodoComparacao: '2022',
  valorObservado: 53.05,
  valorComparacao: 66.24,
  variacaoPercentual: -19.91,
  baseadoEmPreliminar: false,
  observacao: null,
  criadoEm: '2026-10-26T23:35:00Z',
  atualizadoEm: '2026-10-26T23:35:00Z',
  regraTipo: 'VARIACAO_PERCENTUAL',
  regraTipoRotulo: 'Variação percentual entre períodos',
  procedencia: PROCEDENCIA_OFICIAL,
};

/** Sinal sobre a importação: sem município, dado integrado. */
const ALERTA_INGESTAO: Alerta = {
  ...ALERTA_VARIACAO,
  id: 2,
  regraCodigo: 'falha-ingestao-siconfi',
  regraNome: 'Falha na ingestão do SICONFI',
  titulo: 'Falha na atualização de SICONFI',
  detalhe: 'A última tentativa de ingestão terminou em erro.',
  codigoIndicador: null,
  codigoLocalidade: null,
  nomeLocalidade: null,
  siglaUf: null,
  periodo: null,
  periodoComparacao: null,
  valorObservado: null,
  valorComparacao: null,
  variacaoPercentual: null,
  regraTipo: 'FALHA_INGESTAO',
  regraTipoRotulo: 'Falha na atualização da fonte',
  procedencia: {
    ...PROCEDENCIA_OFICIAL,
    classificacao: 'INTEGRADO',
    classificacaoRotulo: 'Dado integrado',
    identificadorOriginal: null,
    situacaoValidacao: 'Não se aplica',
  },
};

/** Sinal apoiado em valor ainda preliminar na fonte. */
const ALERTA_PRELIMINAR: Alerta = {
  ...ALERTA_VARIACAO,
  id: 3,
  severidade: 'MEDIA',
  severidadeRotulo: 'Média',
  titulo: 'Itabaiana: +45.00% em PIB municipal',
  variacaoPercentual: 45,
  baseadoEmPreliminar: true,
  procedencia: { ...PROCEDENCIA_OFICIAL, classificacao: 'EM_VALIDACAO', classificacaoRotulo: 'Dado em validação' },
};

const RESUMO: ResumoAlertas = {
  total: 3,
  abrangencia: 'Brasil',
  porSituacao: [{ codigo: 'ABERTO', nome: 'Aberto', complemento: null, quantidade: 3 }],
  porSeveridade: [
    { codigo: 'ALTA', nome: 'Alta', complemento: null, quantidade: 2 },
    { codigo: 'MEDIA', nome: 'Média', complemento: null, quantidade: 1 },
  ],
  porUf: [{ codigo: 'AM', nome: 'AM', complemento: null, quantidade: 2 }],
  porMunicipio: [{ codigo: '1301209', nome: 'Coari', complemento: 'AM', quantidade: 2 }],
  porRegra: [{ codigo: 'queda-abrupta-pib', nome: 'Queda abrupta do PIB municipal', complemento: null, quantidade: 2 }],
  porPeriodo: [{ codigo: '2023', nome: '2023', complemento: null, quantidade: 2 }],
  porFonte: [{ codigo: 'ibge-pib-municipal', nome: 'PIB Municipal', complemento: 'IBGE', quantidade: 2 }],
  porConfiabilidade: [
    { codigo: 'OFICIAL', nome: 'Dado oficial', complemento: null, quantidade: 1 },
    { codigo: 'INTEGRADO', nome: 'Dado integrado', complemento: null, quantidade: 1 },
    { codigo: 'EM_VALIDACAO', nome: 'Dado em validação', complemento: null, quantidade: 1 },
    { codigo: 'DEMONSTRATIVO', nome: 'Dado demonstrativo', complemento: null, quantidade: 0 },
  ],
};

const REGRAS: RegraAlerta[] = [{
  codigo: 'queda-abrupta-pib', nome: 'Queda abrupta do PIB municipal', descricao: null,
  tipo: 'VARIACAO_PERCENTUAL', tipoRotulo: 'Variação percentual entre períodos',
  alvo: 'pib-municipal', alvoNome: 'PIB municipal', comparador: 'ABAIXO_DE', comparadorRotulo: 'abaixo de',
  limiar: -15, severidade: 'ALTA', severidadeRotulo: 'Alta', siglaUf: null, usarPerCapita: true,
  populacaoMinima: 50000, incluirPreliminares: false, ativa: true,
}];

function localidade(codigoIbge: number, nome: string, siglaUf: string, tipo = 'MUNICIPIO'): Localidade {
  return { codigoIbge, nome, tipo, siglaUf, codigoUf: Math.floor(codigoIbge / 100000), regiao: null, populacao: null, anoPopulacao: null };
}

const UFS: Localidade[] = [localidade(13, 'Amazonas', 'AM', 'UF'), localidade(22, 'Piauí', 'PI', 'UF'), localidade(29, 'Bahia', 'BA', 'UF')];
const COARI = localidade(1301209, 'Coari', 'AM');
// Dois municípios com o mesmo nome em estados diferentes.
const BOM_JESUS_PI = localidade(2201903, 'Bom Jesus', 'PI');
const BOM_JESUS_BA = localidade(2904050, 'Bom Jesus da Lapa', 'BA');

class AlertaServiceDuble {
  consultas: FiltrosAlerta[] = [];
  resumos: FiltrosAlerta[] = [];
  patches: { id: number; situacao: string; observacao?: string }[] = [];
  pagina: PaginaAlertas = {
    pagina: 0, tamanhoPagina: 20, totalElementos: 3, totalPaginas: 1,
    alertas: [ALERTA_VARIACAO, ALERTA_INGESTAO, ALERTA_PRELIMINAR],
  };
  resumoErro: { status: number; error: { message: string } } | null = null;
  falharEscrita = false;

  regras() { return of(REGRAS); }
  ufs() { return of(UFS); }
  municipiosDaUf(uf: string) { return of([COARI, BOM_JESUS_PI, BOM_JESUS_BA].filter(m => m.siglaUf === uf)); }
  buscarMunicipios(termo: string) {
    return of([COARI, BOM_JESUS_PI, BOM_JESUS_BA].filter(m =>
      m.nome.toLowerCase().includes(termo.toLowerCase()) || String(m.codigoIbge) === termo));
  }
  alertas(filtros: FiltrosAlerta) { this.consultas.push(filtros); return of(this.pagina); }
  resumo(filtros: FiltrosAlerta): Observable<ResumoAlertas> {
    this.resumos.push(filtros);
    return this.resumoErro ? throwError(() => this.resumoErro) : of(RESUMO);
  }
  detalhe(id: number): Observable<DetalheAlerta | null> {
    const alerta = [ALERTA_VARIACAO, ALERTA_INGESTAO, ALERTA_PRELIMINAR].find(a => a.id === id)!;
    return of({
      alerta,
      evidencias: alerta.codigoIndicador ? [{
        indicadorCodigo: 'pib-municipal', indicadorNome: 'PIB municipal', unidade: 'Mil Reais', periodo: '2023',
        valor: 53.05, populacao: 1000, situacao: 'CONSOLIDADO', coletadoEm: '2026-11-09T17:45:35Z', sincronizacaoId: 12,
      }] : [],
    });
  }
  avaliar() {
    return this.falharEscrita ? throwError(() => new Error('offline'))
      : of({ regrasAvaliadas: 12, alertasNovos: 16, alertasRepetidos: 4, localidadesAvaliadas: 1712 });
  }
  atualizarSituacao(id: number, situacao: string, observacao?: string) {
    if (this.falharEscrita) return throwError(() => new Error('offline'));
    this.patches.push({ id, situacao, observacao });
    return of(ALERTA_VARIACAO);
  }
}

describe('AlertasComponent', () => {
  let duble: AlertaServiceDuble;

  async function montar() {
    duble = duble ?? new AlertaServiceDuble();
    await TestBed.configureTestingModule({
      imports: [AlertasComponent],
      providers: [provideRouter([]), { provide: AlertaService, useValue: duble }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AlertasComponent);
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    duble = new AlertaServiceDuble();
  });

  it('abre filtrando pelos sinais ainda não analisados', async () => {
    const fixture = await montar();

    expect(fixture.componentInstance.aplicado().situacao).toBe('ABERTO');
    expect(duble.consultas[0].situacao).toBe('ABERTO');
  });

  it('pede lista e indicadores com o mesmo recorte', async () => {
    const fixture = await montar();
    const c = fixture.componentInstance;

    c.escolherUf('AM');
    c.aplicarFiltros();

    const lista = duble.consultas[duble.consultas.length - 1];
    const resumo = duble.resumos[duble.resumos.length - 1];
    expect(lista.uf).toBe('AM');
    expect(resumo.uf).toBe('AM');
    expect({ ...lista, pagina: undefined, tamanho: undefined }).toEqual({ ...resumo, pagina: undefined, tamanho: undefined });
  });

  it('não consulta nada até "Aplicar filtros"', async () => {
    const fixture = await montar();
    const c = fixture.componentInstance;
    const antes = duble.consultas.length;

    c.escolherUf('PI');
    c.alterar('severidade', 'ALTA');

    expect(duble.consultas.length).toBe(antes);
    expect(c.haPendencia()).toBe(true);
  });

  it('carrega os municípios do estado escolhido', async () => {
    const fixture = await montar();
    const c = fixture.componentInstance;

    c.escolherUf('PI');

    expect(c.municipiosDaUf().map(m => m.codigoIbge)).toEqual([2201903]);
  });

  it('preenche o estado ao escolher um município e filtra pelo código IBGE', async () => {
    const fixture = await montar();
    const c = fixture.componentInstance;

    c.escolherMunicipio(BOM_JESUS_PI);
    c.aplicarFiltros();

    expect(c.aplicado().uf).toBe('PI');
    const ultima = duble.consultas[duble.consultas.length - 1];
    expect(ultima.municipio).toBe(2201903);
    expect(ultima.uf).toBe('PI');
  });

  it('descarta o município ao trocar para outro estado', async () => {
    const fixture = await montar();
    const c = fixture.componentInstance;

    c.escolherMunicipio(COARI);
    c.escolherUf('BA');

    expect(c.rascunho().municipio).toBeNull();
    expect(c.textoMunicipio()).toBe('');
  });

  it('mantém o município ao reescolher o próprio estado dele', async () => {
    const fixture = await montar();
    const c = fixture.componentInstance;

    c.escolherMunicipio(COARI);
    c.escolherUf('AM');

    expect(c.rascunho().municipio?.codigoIbge).toBe(1301209);
  });

  it('mostra o estado junto do nome, para distinguir homônimos', async () => {
    const fixture = await montar();

    expect(fixture.componentInstance.rotuloMunicipio(BOM_JESUS_PI)).toBe('Bom Jesus (PI)');
  });

  it('volta ao padrão e reinicia a página ao limpar os filtros', async () => {
    const fixture = await montar();
    const c = fixture.componentInstance;

    c.escolherMunicipio(COARI);
    c.alterar('regra', 'queda-abrupta-pib');
    c.aplicarFiltros();
    c.paginaAtual.set(2);
    c.limparFiltros();

    const ultima = duble.consultas[duble.consultas.length - 1];
    expect(ultima.uf).toBeUndefined();
    expect(ultima.municipio).toBeUndefined();
    expect(ultima.regra).toBeUndefined();
    expect(ultima.situacao).toBe('ABERTO');
    expect(c.paginaAtual()).toBe(0);
  });

  it('mostra a explicação quando o servidor recusa um filtro', async () => {
    duble.resumoErro = { status: 400, error: { message: 'Aracaju pertence a SE, não a SP.' } };
    const fixture = await montar();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Aracaju pertence a SE, não a SP.');
    expect(fixture.componentInstance.backendOffline()).toBe(false);
  });

  it('deixa explícito que nenhum sinal é irregularidade comprovada', async () => {
    const fixture = await montar();
    const texto = fixture.nativeElement.textContent as string;

    expect(texto).toContain('Nenhum é irregularidade comprovada');
  });

  it('mostra a classificação de confiabilidade de cada sinal', async () => {
    const fixture = await montar();
    const texto = fixture.nativeElement.textContent as string;

    expect(texto).toContain('Dado oficial');
    expect(texto).toContain('Dado integrado');
    expect(texto).toContain('Dado em validação');
    expect(texto).toContain('dado preliminar');
  });

  it('abre o detalhe com a origem e os valores que geraram o sinal', async () => {
    const fixture = await montar();

    fixture.componentInstance.alternarDetalhe(ALERTA_VARIACAO);
    fixture.detectChanges();

    const texto = fixture.nativeElement.textContent as string;
    expect(texto).toContain('IBGE 1301209');
    expect(texto).toContain('Órgão responsável');
    expect(texto).toContain('Consolidado na fonte');
    expect(texto).toContain('importação nº 12');
    expect(texto).toContain('não a confirmação de um evento');
  });

  it('explica o sinal de ingestão, que não tem município nem valores', async () => {
    const fixture = await montar();

    fixture.componentInstance.alternarDetalhe(ALERTA_INGESTAO);
    fixture.detectChanges();

    const texto = fixture.nativeElement.textContent as string;
    expect(texto).toContain('Sinal sobre a importação da fonte');
    expect(texto).toContain('registra o estado da importação');
  });

  it('mostra a variação com sinal explícito nas duas direções', async () => {
    const fixture = await montar();
    const c = fixture.componentInstance;

    expect(c.formatarVariacao(-19.91)).toBe('-19,91%');
    expect(c.formatarVariacao(45)).toBe('+45,00%');
    expect(c.formatarVariacao(null)).toBe('—');
  });

  it('relata o resultado da avaliação de regras', async () => {
    const fixture = await montar();

    fixture.componentInstance.avaliar();

    expect(fixture.componentInstance.mensagemAvaliacao()).toContain('16 sinais novos');
    expect(fixture.componentInstance.avaliando()).toBe(false);
  });

  it('avisa quando a avaliação não alcança o backend', async () => {
    const fixture = await montar();
    duble.falharEscrita = true;

    fixture.componentInstance.avaliar();

    expect(fixture.componentInstance.mensagemAvaliacao()).toContain('Não foi possível');
  });

  it('registra o descarte com a anotação da equipe', async () => {
    const fixture = await montar();
    const c = fixture.componentInstance;

    c.alternarDetalhe(ALERTA_VARIACAO);
    c.observacao.set('Economia dependente de petróleo.');
    c.registrarDesfecho(ALERTA_VARIACAO, 'DESCARTADO');

    expect(duble.patches).toEqual([{ id: 1, situacao: 'DESCARTADO', observacao: 'Economia dependente de petróleo.' }]);
    expect(c.detalhe()).toBeNull();
  });

  it('oferece descartar com o mesmo peso de confirmar', async () => {
    const fixture = await montar();
    const desfechos = fixture.componentInstance.desfechos.map(d => d.situacao);

    expect(desfechos).toContain('CONFIRMADO');
    expect(desfechos).toContain('DESCARTADO');
  });

  it('diz que ausência de sinal não é ausência de problema', async () => {
    duble.pagina = { pagina: 0, tamanhoPagina: 20, totalElementos: 0, totalPaginas: 0, alertas: [] };
    const fixture = await montar();
    fixture.detectChanges();

    const texto = fixture.nativeElement.textContent as string;
    expect(texto).toContain('Nenhum alerta para estes filtros');
    expect(texto).toContain('não que não haja o que investigar');
  });
});
