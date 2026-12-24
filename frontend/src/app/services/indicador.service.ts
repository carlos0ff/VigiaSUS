import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, of, catchError } from 'rxjs';
import { Consulta, Indicador, Localidade, Serie } from '../models';

export type {
  Consulta,
  Indicador,
  Localidade,
  PontoSerie,
  Serie,
  SituacaoValor,
  ValorIndicador,
} from '../models';

/** Resultado da busca textual sobre municípios, fontes e indicadores. */
export interface ResultadoBusca {
  termo: string;
  municipios: { codigoIbge: number; nome: string; siglaUf: string | null; populacao: number | null; anoPopulacao: number | null }[];
  fontes: { codigo: string; nome: string; orgao: string; status: string; statusRotulo: string }[];
  indicadores: { codigo: string; nome: string; fonteNome: string }[];
}

/** Filtros territoriais e temporais aceitos pelo Explorador. */
export interface FiltrosConsulta {
  uf?: string;
  municipio?: number;
  periodoInicio?: string;
  periodoFim?: string;
  pagina?: number;
  tamanho?: number;
}

/**
 * Acesso ao Explorador de Dados e à base territorial.
 *
 * As leituras degradam para valor vazio quando o backend está fora do ar, para
 * que a tela mostre o estado "sem conexão" em vez de quebrar.
 */
@Injectable({ providedIn: 'root' })
export class IndicadorService {
  private http = inject(HttpClient);

  /** Indicadores cadastrados, com a cobertura já importada. */
  listar(): Observable<Indicador[]> {
    return this.http.get<Indicador[]>('/api/indicadores').pipe(catchError(() => of([])));
  }

  /** Consulta paginada de valores com filtros combináveis. */
  consultar(codigo: string, filtros: FiltrosConsulta = {}): Observable<Consulta | null> {
    let params = new HttpParams();
    if (filtros.uf) params = params.set('uf', filtros.uf);
    if (filtros.municipio) params = params.set('municipio', filtros.municipio);
    if (filtros.periodoInicio) params = params.set('periodoInicio', filtros.periodoInicio);
    if (filtros.periodoFim) params = params.set('periodoFim', filtros.periodoFim);
    if (filtros.pagina !== undefined) params = params.set('pagina', filtros.pagina);
    if (filtros.tamanho !== undefined) params = params.set('tamanho', filtros.tamanho);

    return this.http
      .get<Consulta>(`/api/indicadores/${codigo}/valores`, { params })
      .pipe(catchError(() => of(null)));
  }

  /** Série temporal de uma localidade. */
  serie(codigo: string, codigoLocalidade: number): Observable<Serie | null> {
    return this.http
      .get<Serie>(`/api/indicadores/${codigo}/serie`, {
        params: new HttpParams().set('localidade', codigoLocalidade),
      })
      .pipe(catchError(() => of(null)));
  }

  /** Busca textual no que a plataforma tem de fato; nulo quando o backend não responde. */
  buscar(termo: string): Observable<ResultadoBusca | null> {
    return this.http
      .get<ResultadoBusca>('/api/busca', { params: new HttpParams().set('q', termo) })
      .pipe(catchError(() => of(null)));
  }

  /** Unidades federativas cadastradas. */
  ufs(): Observable<Localidade[]> {
    return this.http.get<Localidade[]>('/api/localidades/ufs').pipe(catchError(() => of([])));
  }

  /** Municípios de uma UF. */
  municipios(uf: string): Observable<Localidade[]> {
    return this.http
      .get<Localidade[]>('/api/localidades/municipios', {
        params: new HttpParams().set('uf', uf),
      })
      .pipe(catchError(() => of([])));
  }
}
