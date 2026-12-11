import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';

import { SincronizacoesComponent } from './sincronizacoes';
import { FonteService, Sincronizacao } from '../../services/fonte.service';

/**
 * Verifica a renderização do histórico de sincronizações.
 *
 * Os dublês reproduzem execuções reais: a primeira ingestão do PIB, a
 * reexecução idempotente que não gravou nada, a falha com 500 do IBGE e a
 * recusa por falta de adaptador. São exatamente os quatro desfechos que a tela
 * precisa distinguir.
 */

const CONCLUIDA: Sincronizacao = {
  id: 3,
  fonteCodigo: 'ibge-pib-municipal',
  fonteNome: 'PIB Municipal',
  status: 'CONCLUIDA',
  disparo: 'MANUAL',
  iniciadoEm: '2026-10-26T23:34:20Z',
  finalizadoEm: '2026-10-26T23:35:30Z',
  duracaoSegundos: 70,
  registrosLidos: 66840,
  registrosPersistidos: 55700,
  registrosIgnorados: 0,
  periodoReferencia: '2018 a 2023',
  mensagemErro: null,
};

const IDEMPOTENTE: Sincronizacao = {
  ...CONCLUIDA,
  id: 4,
  duracaoSegundos: 45,
  registrosPersistidos: 0,
  registrosIgnorados: 55700,
};

const FALHA: Sincronizacao = {
  ...CONCLUIDA,
  id: 2,
  status: 'FALHA',
  duracaoSegundos: 0,
  registrosLidos: null,
  registrosPersistidos: null,
  registrosIgnorados: null,
  periodoReferencia: null,
  mensagemErro: 'InternalServerError: 500 Internal Server Error',
};

const RECUSADA: Sincronizacao = {
  ...FALHA,
  id: 1,
  fonteCodigo: 'sim',
  fonteNome: 'SIM (Mortalidade)',
  status: 'IGNORADA',
  mensagemErro: 'Fonte catalogada, sem adaptador de ingestão implementado.',
};

class FonteServiceDuble {
  execucoes: Sincronizacao[] = [IDEMPOTENTE, CONCLUIDA, FALHA, RECUSADA];
  chamadas = 0;

  sincronizacoesRecentes() {
    this.chamadas++;
    return of(this.execucoes);
  }
}

describe('SincronizacoesComponent', () => {
  let duble: FonteServiceDuble;

  async function montar() {
    duble = new FonteServiceDuble();

    await TestBed.configureTestingModule({
      imports: [SincronizacoesComponent],
      providers: [{ provide: FonteService, useValue: duble }],
    }).compileComponents();

    const fixture = TestBed.createComponent(SincronizacoesComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('lista todas as execuções com os totais consolidados', async () => {
    const fixture = await montar();
    const totais = fixture.componentInstance.totais();

    expect(fixture.nativeElement.querySelectorAll('tbody tr').length).toBe(4);
    expect(totais.total).toBe(4);
    expect(totais.concluidas).toBe(2);
    expect(totais.falhas).toBe(1);
    expect(totais.registros).toBe(55700);
  });

  it('filtra por desfecho', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.statusAtivo.set('FALHA');
    fixture.detectChanges();

    expect(componente.execucoesFiltradas().map(e => e.id)).toEqual([2]);

    componente.statusAtivo.set('IGNORADA');
    fixture.detectChanges();
    expect(componente.execucoesFiltradas().map(e => e.id)).toEqual([1]);
  });

  it('distingue falha de recusa por falta de adaptador', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;
    const texto = fixture.nativeElement.textContent as string;

    expect(componente.corStatus('FALHA')).not.toBe(componente.corStatus('IGNORADA'));
    expect(texto).toContain('500 Internal Server Error');
    expect(texto).toContain('sem adaptador de ingestão implementado');
  });

  it('mostra a reexecução idempotente como zero gravados', async () => {
    const fixture = await montar();
    const linha = fixture.nativeElement.querySelectorAll('tbody tr')[0];
    const celulas = [...linha.querySelectorAll('td')].map((td: Element) => td.textContent!.trim());

    expect(celulas[5]).toBe('0');
    expect(celulas[6].replace(/ /g, ' ')).toBe('55.700');
  });

  it('explica o que a coluna de registros sem mudança significa', async () => {
    const fixture = await montar();

    expect(fixture.nativeElement.textContent).toContain('idempotente');
  });

  it('formata durações longas em minutos', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    expect(componente.formatarDuracao(45)).toBe('45s');
    expect(componente.formatarDuracao(70)).toBe('1min 10s');
    expect(componente.formatarDuracao(120)).toBe('2min');
    expect(componente.formatarDuracao(null)).toBe('—');
  });

  it('recarrega sob demanda', async () => {
    const fixture = await montar();

    fixture.componentInstance.carregar();
    expect(duble.chamadas).toBe(2);
  });

  it('avisa quando não há execução registrada', async () => {
    duble = new FonteServiceDuble();
    duble.execucoes = [];

    await TestBed.configureTestingModule({
      imports: [SincronizacoesComponent],
      providers: [{ provide: FonteService, useValue: duble }],
    }).compileComponents();

    const fixture = TestBed.createComponent(SincronizacoesComponent);
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Nenhuma execução registrada');
  });
});
