import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError, forkJoin, map, of } from 'rxjs';
import { Localidade } from '../models';

const API_FISCALIZACAO = '/api/intelligence/public/nacional/fiscalizacao';
/** Camadas que o serviço de inteligência calcula; o backend só as lista como planejadas. */
export const CAMADAS_FISCALIZACAO = new Set(['contratos', 'sancoes', 'fornecedores']);

/** Um valor de fiscalização num município (serviço de inteligência). */
export interface ItemFiscalizacao {
  codigo: string;
  nome: string;
  disponivel: boolean;
  valor: number;
  taxa: number | null;
  unidade: string;
  fonte: string;
  periodo: string | null;
}

/** Uma camada selecionável no mapa, disponível ou ainda sem fonte. */
export interface CamadaMapa {
  codigo: string;
  nome: string;
  categoria: string;
  disponivel: boolean;
  motivo: string | null;
  statusFonte: string | null;
  unidade: string | null;
  unidadeCor: string | null;
  usaTaxa: boolean;
  leitura: string | null;
  fonte: string | null;
  orgao: string | null;
  periodo: string | null;
  preliminar: boolean;
  ultimaAtualizacao: string | null;
  municipiosComDado: number;
}

/** Valor de uma localidade numa camada. */
export interface PontoMapa {
  valor: number;
  taxa: number | null;
  populacao: number | null;
}

/** Valores de uma camada, por município e por UF. */
export interface DadosCamada {
  camada: CamadaMapa;
  municipios: Record<string, PontoMapa>;
  ufs: Record<string, PontoMapa>;
}

export interface ItemPainel {
  codigo: string;
  nome: string;
  valor: number;
  unidade: string;
  taxa: number | null;
  unidadeTaxa: string;
  periodo: string;
  preliminar: boolean;
  fonte: string;
  ultimaAtualizacao: string | null;
}

export interface CamadaPlanejada {
  codigo: string;
  nome: string;
  categoria: string;
  codigoFonte: string;
  motivo: string;
}

/** Tudo que a plataforma tem sobre um município. */
export interface PainelMunicipio {
  codigoIbge: number;
  nome: string;
  siglaUf: string;
  regiao: string;
  populacao: number | null;
  anoPopulacao: number | null;
  saude: ItemPainel[];
  financeiro: ItemPainel[];
  economia: ItemPainel[];
  sinais: { titulo: string; severidade: string; situacao: string; regra: string; criadoEm: string }[];
  indisponiveis: CamadaPlanejada[];
  financas: Financas;
}

/** Onde o dinheiro da saúde foi aplicado (subfunção da DCA). */
export interface ParcelaSaude {
  codigo: string;
  nome: string;
  valor: number;
  percentual: number | null;
}

/** Um exercício da Declaração de Contas Anuais. */
export interface ExercicioFinancas {
  exercicio: string;
  despesaTotal: number | null;
  saudeEmpenhada: number | null;
  saudeLiquidada: number | null;
  saudePaga: number | null;
  percentualSaude: number | null;
  saudePorHabitante: number | null;
  populacao: number | null;
  municipiosComDado: number;
  municipiosTotal: number;
  subfuncoes: ParcelaSaude[];
  receitaTotal: number | null;
  /** Transferências do SUS recebidas, por esfera (União, estado). */
  origem?: ParcelaSaude[];
  transferenciasSus: number | null;
  /** Transferências do SUS / saúde paga, em %. */
  coberturaSus: number | null;
  /** Repasse federal de custeio por bloco. */
  blocosUniao?: ParcelaSaude[];
}

/** Despesa total e em saúde declaradas ao SICONFI. */
export interface Financas {
  disponivel: boolean;
  motivo: string | null;
  exercicios: ExercicioFinancas[];
  fonte: string;
  ultimaAtualizacao: string | null;
  observacao: string;
}

/** Estado: soma dos municípios dele. */
export interface PainelUf {
  codigoIbge: number;
  nome: string;
  siglaUf: string;
  regiao: string;
  populacao: number | null;
  municipios: number;
  financas: Financas;
  saude: ItemPainel[];
  sinaisAbertos: number;
}

/** Totais nacionais; nulo onde não há fonte importada. */
export interface ResumoNacional {
  municipios: number;
  estabelecimentosMonitorados: number | null;
  periodoCnes: string | null;
  sinaisAbertos: number;
  recursosSaude: number | null;
  exercicioRecursos: string | null;
  transferencias: number | null;
  contratosMonitorados: number | null;
}

/** Área, densidade, porte e região de saúde, consultados nas fontes oficiais. */
export interface PerfilTerritorial {
  codigoIbge: number;
  nivel: 'MUNICIPIO' | 'UF';
  populacao: number | null;
  anoPopulacao: number | null;
  areaKm2: number | null;
  densidade: number | null;
  porte: string | null;
  criterioPorte: string | null;
  regiaoSaude: string | null;
  codigoRegiaoSaude: string | null;
  macrorregiaoSaude: string | null;
  fonteArea: string;
  fonteRegiao: string | null;
  avisos: string[];
}

/** Ficha de um estabelecimento no CNES (sem telefone nem e-mail). */
export interface FichaEstabelecimento {
  codigoCnes: string;
  nomeFantasia: string | null;
  razaoSocial: string | null;
  bairro: string | null;
  endereco: string | null;
  cep: string | null;
  esfera: string | null;
  atendeSus: string | null;
  turno: string | null;
  codigoTipoUnidade: number;
  desabilitado: boolean;
  dataAtualizacao: string | null;
}

/** Estabelecimentos ativos de um indicador do CNES num município. */
export interface ListaEstabelecimentos {
  indicador: string;
  nome: string;
  codigoIbge: number;
  tipos: number[];
  itens: FichaEstabelecimento[];
  desabilitados: number;
  truncado: boolean;
  consultadoEm: string;
  fonte: string;
}

/** Resposta da lista: os dados ou o erro que a tela deve mostrar. */
export type ResultadoLista = { ok: true; lista: ListaEstabelecimentos } | { ok: false; erro: string };

/** GeoJSON mínimo devolvido pela malha do IBGE. */
export interface MalhaGeojson {
  type: 'FeatureCollection';
  features: { type: 'Feature'; properties: { codarea: string }; geometry: { type: string; coordinates: unknown } }[];
}

/**
 * Acesso às rotas do mapa nacional.
 *
 * Leituras degradam para vazio quando o backend não responde; a tela mostra a
 * indisponibilidade em vez de desenhar um mapa com dados de exemplo.
 */
@Injectable({ providedIn: 'root' })
export class MapaService {
  private http = inject(HttpClient);

  /**
   * A versão no endereço cria uma chave de cache nova. A primeira versão da
   * rota chegou a servir SVG no lugar de GeoJSON, e navegadores que
   * guardaram essa resposta continuariam recebendo-a pelo endereço antigo.
   */
  malha(nivel: 'municipios' | 'ufs'): Observable<MalhaGeojson | null> {
    return this.http
      .get<MalhaGeojson>(`/api/mapa/malha/${nivel}`, { params: { v: 'geojson-2' } })
      .pipe(catchError(() => of(null)));
  }

  /**
   * Camadas do backend, com as de fiscalização (contratos, sanções, fornecedores)
   * trocadas pelas calculadas no serviço de inteligência a partir do PNCP e do CEIS/CNEP.
   */
  camadas(): Observable<CamadaMapa[]> {
    return forkJoin({
      backend: this.http.get<CamadaMapa[]>('/api/mapa/camadas').pipe(catchError(() => of([] as CamadaMapa[]))),
      fiscal: this.http.get<CamadaMapa[]>(API_FISCALIZACAO + '/camadas').pipe(catchError(() => of([] as CamadaMapa[]))),
    }).pipe(map(({ backend, fiscal }) => {
      const porCodigo = new Map(fiscal.map(c => [c.codigo, c]));
      const lista = backend.map(c => porCodigo.get(c.codigo) ?? c);
      for (const c of fiscal) if (!backend.some(b => b.codigo === c.codigo)) lista.push(c);
      return lista;
    }));
  }

  dados(codigo: string): Observable<DadosCamada | null> {
    const url = CAMADAS_FISCALIZACAO.has(codigo) ? `${API_FISCALIZACAO}/camadas/${codigo}` : `/api/mapa/camadas/${codigo}`;
    return this.http.get<DadosCamada>(url).pipe(catchError(() => of(null)));
  }

  /** Contratos coletados do PNCP pelo serviço de inteligência; nulo se ele não responder. */
  contratosMonitorados(): Observable<number | null> {
    return this.http.get<{ contratos: number }>('/api/intelligence/public/nacional/cobertura').pipe(
      map(c => (typeof c?.contratos === 'number' ? c.contratos : null)),
      catchError(() => of(null)),
    );
  }

  /** Valores de fiscalização de um município, para o painel lateral. */
  fiscalizacaoMunicipio(codigo: number): Observable<ItemFiscalizacao[]> {
    return this.http.get<ItemFiscalizacao[]>(`${API_FISCALIZACAO}/municipios/${codigo}`).pipe(catchError(() => of([])));
  }

  uf(codigo: number): Observable<PainelUf | null> {
    return this.http.get<PainelUf>(`/api/mapa/ufs/${codigo}`).pipe(catchError(() => of(null)));
  }

  municipio(codigo: number): Observable<PainelMunicipio | null> {
    return this.http.get<PainelMunicipio>(`/api/mapa/municipios/${codigo}`).pipe(catchError(() => of(null)));
  }

  resumo(): Observable<ResumoNacional | null> {
    return this.http.get<ResumoNacional>('/api/mapa/resumo').pipe(catchError(() => of(null)));
  }

  /** Todas as localidades, para nome, UF e região de cada polígono da malha. */
  municipiosBase(): Observable<Localidade[]> {
    return this.http.get<Localidade[]>('/api/localidades/municipios').pipe(catchError(() => of([])));
  }

  ufsBase(): Observable<Localidade[]> {
    return this.http.get<Localidade[]>('/api/localidades/ufs').pipe(catchError(() => of([])));
  }

  /** Contexto territorial; nulo se o backend não responder. */
  perfil(codigo: number): Observable<PerfilTerritorial | null> {
    return this.http.get<PerfilTerritorial>(`/api/mapa/perfil/${codigo}`).pipe(catchError(() => of(null)));
  }

  /** Lista lida agora da API do CNES; o erro vem descrito, sem lista substituta. */
  estabelecimentos(codigo: number, indicador: string): Observable<ResultadoLista> {
    return this.http
      .get<ListaEstabelecimentos>(`/api/mapa/municipios/${codigo}/estabelecimentos`, { params: { indicador } })
      .pipe(
        map(lista => ({ ok: true as const, lista })),
        catchError(e => of({
          ok: false as const,
          erro: e?.status === 404 ? 'Indicador ou município fora do catálogo.'
              : e?.error?.erro ?? 'O backend não respondeu à consulta ao CNES.',
        })),
      );
  }
}
