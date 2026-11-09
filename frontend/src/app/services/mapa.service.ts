import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError, of } from 'rxjs';
import { Localidade } from '../models';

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

  camadas(): Observable<CamadaMapa[]> {
    return this.http.get<CamadaMapa[]>('/api/mapa/camadas').pipe(catchError(() => of([])));
  }

  dados(codigo: string): Observable<DadosCamada | null> {
    return this.http.get<DadosCamada>(`/api/mapa/camadas/${codigo}`).pipe(catchError(() => of(null)));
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
}
