import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, of, catchError } from 'rxjs';
import {
  Alerta,
  PaginaAlertas,
  PainelAlertas,
  RegraAlerta,
  ResultadoAvaliacao,
  SituacaoAlerta,
} from '../models';

export type {
  Alerta,
  PaginaAlertas,
  PainelAlertas,
  RegraAlerta,
  ResultadoAvaliacao,
  SeveridadeAlerta,
  SituacaoAlerta,
} from '../models';

/** Filtros aceitos pela consulta de alertas. */
export interface FiltrosAlerta {
  situacao?: string;
  severidade?: string;
  uf?: string;
  regra?: string;
  pagina?: number;
  tamanho?: number;
}

/**
 * Acesso ao monitoramento: regras configuradas e sinais gerados.
 *
 * As leituras degradam para valor vazio quando o backend está fora do ar. As
 * escritas — avaliar regras, mudar a situação de um alerta — propagam o erro,
 * porque o usuário precisa saber que a ação não teve efeito.
 */
@Injectable({ providedIn: 'root' })
export class AlertaService {
  private http = inject(HttpClient);

  /** Regras configuradas, habilitadas ou não. */
  regras(): Observable<RegraAlerta[]> {
    return this.http
      .get<RegraAlerta[]>('/api/monitoramento/regras')
      .pipe(catchError(() => of([])));
  }

  /** Consolidado por situação e severidade. */
  painel(): Observable<PainelAlertas | null> {
    return this.http
      .get<PainelAlertas>('/api/monitoramento/painel')
      .pipe(catchError(() => of(null)));
  }

  /** Consulta paginada de alertas. */
  alertas(filtros: FiltrosAlerta = {}): Observable<PaginaAlertas | null> {
    let params = new HttpParams();
    if (filtros.situacao) params = params.set('situacao', filtros.situacao);
    if (filtros.severidade) params = params.set('severidade', filtros.severidade);
    if (filtros.uf) params = params.set('uf', filtros.uf);
    if (filtros.regra) params = params.set('regra', filtros.regra);
    if (filtros.pagina !== undefined) params = params.set('pagina', filtros.pagina);
    if (filtros.tamanho !== undefined) params = params.set('tamanho', filtros.tamanho);

    return this.http
      .get<PaginaAlertas>('/api/monitoramento/alertas', { params })
      .pipe(catchError(() => of(null)));
  }

  /** Dispara a avaliação de todas as regras habilitadas. */
  avaliar(): Observable<ResultadoAvaliacao> {
    return this.http.post<ResultadoAvaliacao>('/api/monitoramento/avaliar', {});
  }

  /** Registra o desfecho da investigação de um alerta. */
  atualizarSituacao(
    id: number,
    situacao: SituacaoAlerta,
    observacao?: string,
  ): Observable<Alerta> {
    return this.http.patch<Alerta>(`/api/monitoramento/alertas/${id}`, {
      situacao,
      observacao: observacao ?? null,
    });
  }
}
