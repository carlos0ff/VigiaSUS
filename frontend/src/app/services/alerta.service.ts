import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, of, catchError } from 'rxjs';
import {
  Alerta,
  DetalheAlerta,
  Localidade,
  PaginaAlertas,
  PainelAlertas,
  RegraAlerta,
  ResultadoAvaliacao,
  ResumoAlertas,
  SituacaoAlerta,
} from '../models';

export type {
  Alerta,
  Classificacao,
  Contagem,
  DetalheAlerta,
  Evidencia,
  Procedencia,
  ResumoAlertas,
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
  /** Código IBGE de 7 dígitos. */
  municipio?: number;
  regra?: string;
  periodo?: string;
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
    let params = this.parametros(filtros);
    if (filtros.pagina !== undefined) params = params.set('pagina', filtros.pagina);
    if (filtros.tamanho !== undefined) params = params.set('tamanho', filtros.tamanho);

    return this.http
      .get<PaginaAlertas>('/api/monitoramento/alertas', { params })
      .pipe(catchError(() => of(null)));
  }

  /**
   * Números do painel para o mesmo recorte da listagem.
   *
   * Propaga o erro: um filtro territorial recusado (HTTP 400) traz a explicação
   * na resposta, e a tela precisa mostrá-la em vez de fingir que não há sinais.
   */
  resumo(filtros: FiltrosAlerta = {}): Observable<ResumoAlertas> {
    return this.http.get<ResumoAlertas>('/api/monitoramento/resumo', { params: this.parametros(filtros) });
  }

  /** Um sinal com a procedência e os valores importados que o geraram. */
  detalhe(id: number): Observable<DetalheAlerta | null> {
    return this.http
      .get<DetalheAlerta>(`/api/monitoramento/alertas/${id}`)
      .pipe(catchError(() => of(null)));
  }

  /** Estados, para o seletor de UF. */
  ufs(): Observable<Localidade[]> {
    return this.http.get<Localidade[]>('/api/localidades/ufs').pipe(catchError(() => of([])));
  }

  /** Municípios de um estado, em ordem alfabética. */
  municipiosDaUf(uf: string): Observable<Localidade[]> {
    return this.http
      .get<Localidade[]>('/api/localidades/municipios', { params: new HttpParams().set('uf', uf) })
      .pipe(catchError(() => of([])));
  }

  /** Busca de municípios por nome (com ou sem acento) ou código IBGE, feita no servidor. */
  buscarMunicipios(termo: string, uf?: string): Observable<Localidade[]> {
    let params = new HttpParams().set('q', termo);
    if (uf) params = params.set('uf', uf);
    return this.http
      .get<Localidade[]>('/api/localidades/municipios/busca', { params })
      .pipe(catchError(() => of([])));
  }

  private parametros(filtros: FiltrosAlerta): HttpParams {
    let params = new HttpParams();
    if (filtros.situacao) params = params.set('situacao', filtros.situacao);
    if (filtros.severidade) params = params.set('severidade', filtros.severidade);
    if (filtros.uf) params = params.set('uf', filtros.uf);
    if (filtros.municipio) params = params.set('municipio', filtros.municipio);
    if (filtros.regra) params = params.set('regra', filtros.regra);
    if (filtros.periodo) params = params.set('periodo', filtros.periodo);
    return params;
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
