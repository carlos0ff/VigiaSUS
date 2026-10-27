import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';

import { AlertasComponent } from './alertas';
import {
  Alerta,
  AlertaService,
  PaginaAlertas,
  PainelAlertas,
  RegraAlerta,
} from '../../services/alerta.service';

/**
 * Verifica a renderização do monitoramento contra um serviço dublê.
 *
 * Dois comportamentos importam mais que os outros e por isso têm teste próprio:
 * a tela precisa deixar explícito que um alerta é sinal para investigação, e
 * precisa marcar visivelmente quando o sinal se apoia em dado preliminar.
 */

const ALERTA_VARIACAO: Alerta = {
  id: 1,
  regraCodigo: 'queda-abrupta-pib',
  regraNome: 'Queda abrupta do PIB municipal',
  severidade: 'ALTA',
  severidadeRotulo: 'Alta',
  situacao: 'ABERTO',
  situacaoRotulo: 'Aberto',
  titulo: 'Coari: -19.91% em PIB municipal a preços correntes',
  detalhe:
    'PIB municipal passou de 66.24 para 53.05 (Mil Reais por habitante) entre 2022 e 2023 — '
    + 'variação de -19.91%. Este é um sinal para investigação, não a confirmação de um evento.',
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
};

/** Alerta de ingestão: sem localidade, sem variação. */
const ALERTA_INGESTAO: Alerta = {
  ...ALERTA_VARIACAO,
  id: 2,
  regraCodigo: 'falha-ingestao-pib',
  regraNome: 'Falha na ingestão do PIB municipal',
  titulo: 'Falha na atualização de PIB Municipal',
  detalhe: 'A última tentativa de ingestão terminou em erro: 500 Internal Server Error',
  codigoIndicador: null,
  codigoLocalidade: null,
  nomeLocalidade: null,
  siglaUf: null,
  periodo: null,
  periodoComparacao: null,
  valorObservado: null,
  valorComparacao: null,
  variacaoPercentual: null,
};

/** Alerta apoiado em dado ainda sujeito a revisão. */
const ALERTA_PRELIMINAR: Alerta = {
  ...ALERTA_VARIACAO,
  id: 3,
  severidade: 'MEDIA',
  severidadeRotulo: 'Média',
  titulo: 'Itabaiana: +45.00% em PIB municipal',
  variacaoPercentual: 45,
  baseadoEmPreliminar: true,
};

const PAINEL: PainelAlertas = {
  abertos: 16,
  emAnalise: 2,
  confirmados: 1,
  descartados: 3,
  altaAberta: 9,
  mediaAberta: 7,
  baixaAberta: 0,
  regrasAtivas: 7,
};

const REGRAS: RegraAlerta[] = [
  {
    codigo: 'queda-abrupta-pib',
    nome: 'Queda abrupta do PIB municipal',
    descricao: 'Sinaliza quedas acima de 15%.',
    tipo: 'VARIACAO_PERCENTUAL',
    tipoRotulo: 'Variação percentual entre períodos',
    alvo: 'pib-municipal',
    alvoNome: 'PIB municipal',
    comparador: 'ABAIXO_DE',
    comparadorRotulo: 'abaixo de',
    limiar: -15,
    severidade: 'ALTA',
    severidadeRotulo: 'Alta',
    siglaUf: null,
    usarPerCapita: true,
    populacaoMinima: 50000,
    incluirPreliminares: false,
    ativa: true,
  },
];

class AlertaServiceDuble {
  consultas: Record<string, unknown>[] = [];
  patches: { id: number; situacao: string; observacao?: string }[] = [];
  pagina: PaginaAlertas | null = {
    pagina: 0,
    tamanhoPagina: 20,
    totalElementos: 3,
    totalPaginas: 1,
    alertas: [ALERTA_VARIACAO, ALERTA_INGESTAO, ALERTA_PRELIMINAR],
  };
  falharEscrita = false;

  regras() {
    return of(REGRAS);
  }

  painel() {
    return of(PAINEL as PainelAlertas | null);
  }

  alertas(filtros: Record<string, unknown> = {}) {
    this.consultas.push(filtros);
    return of(this.pagina);
  }

  avaliar() {
    return this.falharEscrita
      ? throwError(() => new Error('rede'))
      : of({
          regrasAvaliadas: 7,
          alertasNovos: 16,
          alertasRepetidos: 0,
          localidadesAvaliadas: 1712,
        });
  }

  atualizarSituacao(id: number, situacao: string, observacao?: string) {
    this.patches.push({ id, situacao, observacao });
    return this.falharEscrita
      ? throwError(() => new Error('rede'))
      : of({ ...ALERTA_VARIACAO, situacao });
  }
}

describe('AlertasComponent', () => {
  let duble: AlertaServiceDuble;

  async function montar() {
    duble = new AlertaServiceDuble();

    await TestBed.configureTestingModule({
      imports: [AlertasComponent],
      providers: [{ provide: AlertaService, useValue: duble }],
    }).compileComponents();

    const fixture = TestBed.createComponent(AlertasComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('abre filtrando pelos alertas ainda não analisados', async () => {
    const fixture = await montar();

    expect(fixture.componentInstance.situacaoAtiva()).toBe('ABERTO');
    expect(duble.consultas[0]['situacao']).toBe('ABERTO');
  });

  it('deixa explícito que um alerta é sinal para investigação', async () => {
    const fixture = await montar();
    const texto = fixture.nativeElement.textContent as string;

    expect(texto).toContain('merece ser olhado');
    expect(texto).toContain('não que um surto, uma fraude ou uma irregularidade tenha ocorrido');
  });

  it('lista os alertas com variação e situação', async () => {
    const fixture = await montar();
    const texto = fixture.nativeElement.textContent as string;

    expect(fixture.componentInstance.alertas().length).toBe(3);
    expect(texto).toContain('Coari');
    expect(texto).toContain('-19,91%');
    expect(texto).toContain('Aberto');
  });

  it('marca visivelmente o alerta apoiado em dado preliminar', async () => {
    const fixture = await montar();

    expect(fixture.nativeElement.textContent).toContain('dado preliminar');
  });

  it('mostra a variação com sinal explícito nas duas direções', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    expect(componente.formatarVariacao(-19.91)).toBe('-19,91%');
    expect(componente.formatarVariacao(45)).toBe('+45,00%');
    expect(componente.formatarVariacao(null)).toBe('—');
  });

  it('exibe alerta de ingestão sem localidade nem variação', async () => {
    const fixture = await montar();

    fixture.componentInstance.alternarDetalhe(ALERTA_INGESTAO);
    fixture.detectChanges();

    const texto = fixture.nativeElement.textContent as string;
    expect(texto).toContain('Falha na atualização de PIB Municipal');
    expect(texto).toContain('500 Internal Server Error');
  });

  it('envia os filtros ao servidor e reinicia a paginação', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    // Parte de uma página interna: trocar o filtro mantendo a página mostraria
    // a página 3 de um resultado que pode ter só uma.
    componente.paginaAtual.set(3);
    componente.severidadeAtiva.set('ALTA');
    componente.regraAtiva.set('queda-abrupta-pib');
    componente.aplicarFiltros();

    const ultima = duble.consultas[duble.consultas.length - 1];
    expect(ultima['severidade']).toBe('ALTA');
    expect(ultima['regra']).toBe('queda-abrupta-pib');
    expect(ultima['pagina']).toBe(0);
  });

  it('relata o resultado da avaliação de regras', async () => {
    const fixture = await montar();

    fixture.componentInstance.avaliar();
    fixture.detectChanges();

    const mensagem = fixture.componentInstance.mensagemAvaliacao();
    expect(mensagem).toContain('16 sinais novos');
    expect(mensagem).toContain('1712 localidades');
    expect(fixture.componentInstance.avaliando()).toBe(false);
  });

  it('avisa quando a avaliação não alcança o backend', async () => {
    const fixture = await montar();
    duble.falharEscrita = true;

    fixture.componentInstance.avaliar();
    fixture.detectChanges();

    expect(fixture.componentInstance.mensagemAvaliacao()).toContain('Não foi possível');
    expect(fixture.componentInstance.avaliando()).toBe(false);
  });

  it('registra o descarte com a anotação da equipe', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.alternarDetalhe(ALERTA_VARIACAO);
    componente.observacao.set('Economia dependente de petróleo.');
    componente.registrarDesfecho(ALERTA_VARIACAO, 'DESCARTADO');
    fixture.detectChanges();

    expect(duble.patches).toEqual([
      { id: 1, situacao: 'DESCARTADO', observacao: 'Economia dependente de petróleo.' },
    ]);
    expect(componente.alertaAberto()).toBeNull();
  });

  it('oferece descartar com o mesmo peso de confirmar', async () => {
    const fixture = await montar();

    // Registrar que um sinal foi verificado e não tinha substância é tão útil
    // quanto confirmá-lo: evita que alguém o investigue de novo.
    const desfechos = fixture.componentInstance.desfechos.map(d => d.situacao);
    expect(desfechos).toContain('CONFIRMADO');
    expect(desfechos).toContain('DESCARTADO');
  });

  it('mostra estado vazio quando não há alertas', async () => {
    duble = new AlertaServiceDuble();
    const fixture = await montar();

    duble.pagina = { pagina: 0, tamanhoPagina: 20, totalElementos: 0, totalPaginas: 0, alertas: [] };
    fixture.componentInstance.aplicarFiltros();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Nenhum alerta para estes filtros');
  });
});
