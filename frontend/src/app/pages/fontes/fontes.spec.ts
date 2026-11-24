import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';

import { FontesComponent } from './fontes';
import {
  CatalogoResumo,
  Fonte,
  FonteService,
  Sincronizacao,
  TesteConexao,
} from '../../services/fonte.service';

/**
 * Verifica a renderização da Central de Fontes contra um serviço dublê.
 *
 * O caso mais importante aqui é o da fonte apenas catalogada: a tela não pode
 * apresentá-la como integrada nem oferecer a ação como se fosse funcionar. Os
 * dublês reproduzem as respostas reais da API, inclusive a recusa de
 * sincronização por falta de adaptador.
 */

const FONTE_ATIVA: Fonte = {
  codigo: 'ibge-localidades',
  nome: 'Localidades (UFs e Municípios)',
  orgao: 'IBGE',
  categoria: 'IBGE',
  categoriaRotulo: 'IBGE — estatísticas nacionais',
  descricao: 'Malha político-administrativa: regiões, UFs e municípios com código IBGE',
  metodoIntegracao: 'API_REST',
  metodoRotulo: 'API REST',
  status: 'ATIVA',
  statusRotulo: 'Ativa',
  frequenciaAtualizacao: 'Anual',
  requerCredencial: false,
  urlOrigem: 'https://servicodados.ibge.gov.br/api/docs/localidades',
  ultimaSincronizacao: '2026-10-26T16:25:55.112096Z',
  registrosProcessados: 5598,
  ultimaMensagemErro: null,
};

const FONTE_PENDENTE: Fonte = {
  codigo: 'sim',
  nome: 'SIM (Mortalidade)',
  orgao: 'DATASUS / MS',
  categoriaRotulo: 'Saúde — DATASUS',
  categoria: 'SAUDE_DATASUS',
  descricao: 'Registro de óbitos com causa, local e dados demográficos',
  metodoIntegracao: 'ARQUIVO_PUBLICO',
  metodoRotulo: 'Arquivo público (CSV/ZIP/DBC)',
  status: 'PENDENTE',
  statusRotulo: 'Pendente de integração',
  frequenciaAtualizacao: 'Anual',
  requerCredencial: false,
  urlOrigem: 'https://datasus.saude.gov.br',
  ultimaSincronizacao: null,
  registrosProcessados: null,
  ultimaMensagemErro: null,
};

const FONTE_COM_FALHA: Fonte = {
  ...FONTE_ATIVA,
  codigo: 'ibge-pib-municipal',
  nome: 'PIB Municipal',
  status: 'COM_FALHA',
  statusRotulo: 'Com falha',
  ultimaMensagemErro: 'InternalServerError: 500 Internal Server Error',
};

const RESUMO: CatalogoResumo = {
  totalFontes: 98,
  fontesAtivas: 1,
  fontesComFalha: 1,
  fontesPendentes: 96,
  fontesDesativadas: 0,
  registrosTotais: 5598,
  categorias: [
    { categoria: 'IBGE', rotulo: 'IBGE — estatísticas nacionais', total: 6 },
    { categoria: 'SAUDE_DATASUS', rotulo: 'Saúde — DATASUS', total: 9 },
  ],
};

const HISTORICO: Sincronizacao[] = [
  {
    id: 1,
    fonteCodigo: 'ibge-localidades',
    fonteNome: 'Localidades (UFs e Municípios)',
    status: 'CONCLUIDA',
    disparo: 'MANUAL',
    iniciadoEm: '2026-10-26T16:25:40.122362Z',
    finalizadoEm: '2026-10-26T16:25:55.112096Z',
    duracaoSegundos: 14,
    registrosLidos: 5598,
    registrosPersistidos: 5598,
    registrosIgnorados: 0,
    periodoReferencia: 'População de 2026',
    mensagemErro: null,
  },
];

/** Recusa registrada quando a fonte não tem adaptador implementado. */
const RECUSA: Sincronizacao = {
  ...HISTORICO[0],
  id: 2,
  fonteCodigo: 'sim',
  fonteNome: 'SIM (Mortalidade)',
  status: 'IGNORADA',
  mensagemErro: 'Fonte catalogada, sem adaptador de ingestão implementado.',
};

class FonteServiceDuble {
  fontes: Fonte[] = [FONTE_ATIVA, FONTE_COM_FALHA, FONTE_PENDENTE];
  resposta: Sincronizacao = { ...HISTORICO[0], status: 'AGENDADA' };
  teste: TesteConexao = { conectado: true, mensagem: 'Origem respondeu normalmente.' };
  falharEscrita = false;

  coberturaFiorilli() { return of(null); }

  listar() {
    return of(this.fontes);
  }

  resumo() {
    return of(RESUMO);
  }

  sincronizacoes() {
    return of(HISTORICO);
  }

  sincronizacoesRecentes() {
    return of(HISTORICO);
  }

  sincronizar() {
    return this.falharEscrita
      ? throwError(() => new Error('rede'))
      : of(this.resposta);
  }

  testarConexao() {
    return of(this.teste);
  }

  resumoTerritorial() {
    return of({ ufs: 27, municipios: 5571 });
  }
}

describe('FontesComponent', () => {
  let duble: FonteServiceDuble;

  async function montar() {
    duble = new FonteServiceDuble();

    await TestBed.configureTestingModule({
      imports: [FontesComponent],
      providers: [{ provide: FonteService, useValue: duble }],
    }).compileComponents();

    const fixture = TestBed.createComponent(FontesComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('lista as fontes do catálogo com os cards de resumo', async () => {
    const fixture = await montar();
    const texto = fixture.nativeElement.textContent as string;

    expect(fixture.componentInstance.fontesFiltradas().length).toBe(3);
    expect(texto).toContain('Localidades (UFs e Municípios)');
    expect(texto).toContain('SIM (Mortalidade)');
    expect(texto).toContain('98');
  });

  it('distingue fonte integrada de fonte apenas catalogada', async () => {
    const fixture = await montar();
    const texto = fixture.nativeElement.textContent as string;

    expect(texto).toContain('Ativa');
    expect(texto).toContain('Pendente de integração');
    expect(fixture.componentInstance.corStatus('ATIVA'))
      .not.toBe(fixture.componentInstance.corStatus('PENDENTE'));
  });

  it('filtra por status', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.statusAtivo.set('PENDENTE');
    fixture.detectChanges();

    expect(componente.fontesFiltradas().map(f => f.codigo)).toEqual(['sim']);
  });

  it('filtra por categoria', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.categoriaAtiva.set('SAUDE_DATASUS');
    fixture.detectChanges();

    expect(componente.fontesFiltradas().map(f => f.codigo)).toEqual(['sim']);
  });

  it('busca por nome, órgão e descrição', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.busca.set('datasus');
    expect(componente.fontesFiltradas().map(f => f.codigo)).toEqual(['sim']);

    componente.busca.set('óbitos');
    expect(componente.fontesFiltradas().map(f => f.codigo)).toEqual(['sim']);

    componente.busca.set('nada que exista');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Nenhuma fonte encontrada');
  });

  it('abre o detalhe com o histórico de sincronizações', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.alternarDetalhe(FONTE_ATIVA);
    fixture.detectChanges();

    const texto = fixture.nativeElement.textContent as string;
    expect(componente.historico().length).toBe(1);
    expect(texto).toContain('Histórico de sincronizações');
    expect(texto).toContain('API REST');
    expect(texto).toContain('População de 2026');
  });

  it('fecha o detalhe ao clicar na mesma fonte', async () => {
    const fixture = await montar();
    const componente = fixture.componentInstance;

    componente.alternarDetalhe(FONTE_ATIVA);
    componente.alternarDetalhe(FONTE_ATIVA);
    fixture.detectChanges();

    expect(componente.fonteAberta()).toBeNull();
    expect(componente.historico().length).toBe(0);
  });

  it('mostra a última mensagem de erro de uma fonte com falha', async () => {
    const fixture = await montar();

    fixture.componentInstance.alternarDetalhe(FONTE_COM_FALHA);
    fixture.detectChanges();

    const texto = fixture.nativeElement.textContent as string;
    expect(texto).toContain('Última falha');
    expect(texto).toContain('500 Internal Server Error');
  });

  it('informa quando a sincronização é recusada por falta de adaptador', async () => {
    const fixture = await montar();
    duble.resposta = RECUSA;

    fixture.componentInstance.sincronizar(FONTE_PENDENTE, new Event('click'));
    fixture.detectChanges();

    const mensagem = fixture.componentInstance.mensagemAcao();
    expect(mensagem?.ok).toBe(false);
    expect(mensagem?.texto).toContain('sem adaptador de ingestão implementado');
  });

  it('confirma o agendamento quando a sincronização é aceita', async () => {
    const fixture = await montar();

    fixture.componentInstance.sincronizar(FONTE_ATIVA, new Event('click'));
    fixture.detectChanges();

    const mensagem = fixture.componentInstance.mensagemAcao();
    expect(mensagem?.ok).toBe(true);
    expect(mensagem?.texto).toContain('agendada');
  });

  it('avisa quando o backend não responde ao disparo', async () => {
    const fixture = await montar();
    duble.falharEscrita = true;

    fixture.componentInstance.sincronizar(FONTE_ATIVA, new Event('click'));
    fixture.detectChanges();

    const mensagem = fixture.componentInstance.mensagemAcao();
    expect(mensagem?.ok).toBe(false);
    expect(fixture.componentInstance.acaoEmCurso()).toBeNull();
  });

  it('reporta o resultado do teste de conexão no detalhe aberto', async () => {
    const fixture = await montar();
    duble.teste = { conectado: false, mensagem: 'Origem não respondeu como esperado.' };

    // As ações só existem dentro do detalhe expandido, e é lá que a mensagem
    // aparece — testar com a linha fechada verificaria um estado inalcançável.
    fixture.componentInstance.alternarDetalhe(FONTE_ATIVA);
    fixture.componentInstance.testarConexao(FONTE_ATIVA, new Event('click'));
    fixture.detectChanges();

    expect(fixture.componentInstance.mensagemAcao()?.ok).toBe(false);
    expect(fixture.nativeElement.textContent).toContain('Origem não respondeu');
  });
});
