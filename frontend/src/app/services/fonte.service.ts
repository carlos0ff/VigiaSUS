import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, of, catchError } from 'rxjs';
import {
  CatalogoResumo,
  Fonte,
  ResumoTerritorial,
  Sincronizacao,
  TesteConexao,
} from '../models';

export type {
  CatalogoResumo,
  Fonte,
  Sincronizacao,
  StatusFonte,
  StatusSincronizacao,
  TesteConexao,
} from '../models';

export interface CoberturaFiorilli {
  totalPortais: number;
  portaisColetados: number;
  limite: string;
  nacional: Fonte | null;
  fila: { aguardando: number; em_execucao: number; concluidas: number; falhas: number };
  portais: { id: string; nome: string; origem: string; provedor: string; uf: string; diretorio: string; fontes: Fonte[] }[];
}

export interface PaginaRegistrosFonte {
  pagina: number;
  total: number;
  registros: { chave: string; dados: Record<string, unknown>; origem: string; sha256: string; coletadoEm: string }[];
}

/**
 * Acesso à Central de Fontes do backend.
 *
 * As leituras degradam para valor vazio quando o backend está fora do ar, para
 * que a tela mostre o estado "sem conexão" em vez de quebrar. As escritas
 * (sincronizar, testar conexão) propagam o erro, porque o usuário precisa saber
 * que a ação não teve efeito.
 */
@Injectable({ providedIn: 'root' })
export class FonteService {
  private http = inject(HttpClient);

  coberturaFiorilli(): Observable<CoberturaFiorilli | null> {
    return this.http.get<CoberturaFiorilli>('/api/fontes/fiorilli/cobertura').pipe(catchError(() => of(null)));
  }
  sincronizarFiorilli(): Observable<{ fontesEnfileiradas: number }> {
    return this.http.post<{ fontesEnfileiradas: number }>('/api/fontes/fiorilli/sincronizar', {});
  }

  registros(codigo: string, pagina = 1): Observable<PaginaRegistrosFonte> {
    return this.http.get<PaginaRegistrosFonte>(`/api/fontes/${encodeURIComponent(codigo)}/registros`, {
      params: { pagina },
    });
  }

  /** Lista as fontes catalogadas, aplicando os filtros informados. */
  listar(filtros: { categoria?: string; status?: string; busca?: string } = {}): Observable<Fonte[]> {
    let params = new HttpParams();
    if (filtros.categoria) params = params.set('categoria', filtros.categoria);
    if (filtros.status) params = params.set('status', filtros.status);
    if (filtros.busca) params = params.set('busca', filtros.busca);

    return this.http
      .get<Fonte[]>('/api/fontes', { params })
      .pipe(catchError(() => of([])));
  }

  /** Consolidado por status e categoria. */
  resumo(): Observable<CatalogoResumo | null> {
    return this.http
      .get<CatalogoResumo>('/api/fontes/resumo')
      .pipe(catchError(() => of(null)));
  }

  /** Histórico de ingestões de uma fonte. */
  sincronizacoes(codigo: string): Observable<Sincronizacao[]> {
    return this.http
      .get<Sincronizacao[]>(`/api/fontes/${codigo}/sincronizacoes`)
      .pipe(catchError(() => of([])));
  }

  /** Histórico consolidado de todas as fontes. */
  sincronizacoesRecentes(): Observable<Sincronizacao[]> {
    return this.http
      .get<Sincronizacao[]>('/api/fontes/sincronizacoes/recentes')
      .pipe(catchError(() => of([])));
  }

  /** Dispara a ingestão de uma fonte; o processamento segue em segundo plano. */
  sincronizar(codigo: string): Observable<Sincronizacao> {
    return this.http.post<Sincronizacao>(`/api/fontes/${codigo}/sincronizar`, {});
  }

  /** Verifica se a origem oficial responde, sem gravar nada. */
  testarConexao(codigo: string): Observable<TesteConexao> {
    return this.http.post<TesteConexao>(`/api/fontes/${codigo}/testar-conexao`, {});
  }

  /** Totais da base territorial já importada do IBGE. */
  resumoTerritorial(): Observable<ResumoTerritorial | null> {
    return this.http
      .get<ResumoTerritorial>('/api/localidades/resumo')
      .pipe(catchError(() => of(null)));
  }
}
