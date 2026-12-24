import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, of, catchError } from 'rxjs';
import {
  FormatoExportacao,
  PedidoRelatorio,
  Relatorio,
  RelatorioGerado,
} from '../models';

export type {
  EstatisticasRelatorio,
  FormatoExportacao,
  LinhaRelatorio,
  PedidoRelatorio,
  ProcedenciaRelatorio,
  RecorteRelatorio,
  Relatorio,
  RelatorioGerado,
} from '../models';

/**
 * Acesso aos relatórios analíticos.
 *
 * A exportação devolve o arquivo como `Blob` e o download é disparado aqui, em
 * vez de abrir a URL numa aba. Abrir a rota diretamente perderia o cabeçalho
 * `Content-Disposition` em alguns navegadores, e o arquivo chegaria sem nome.
 */
@Injectable({ providedIn: 'root' })
export class RelatorioService {
  private http = inject(HttpClient);

  /** Relatórios salvos, do mais recente para o mais antigo. */
  listar(): Observable<Relatorio[]> {
    return this.http.get<Relatorio[]>('/api/relatorios').pipe(catchError(() => of([])));
  }

  /** Formatos com exportador implementado no servidor. */
  formatos(): Observable<FormatoExportacao[]> {
    return this.http
      .get<FormatoExportacao[]>('/api/relatorios/formatos')
      .pipe(catchError(() => of([])));
  }

  /** Monta o relatório sobre os valores correntes, sem gerar arquivo. */
  previa(codigo: string): Observable<RelatorioGerado | null> {
    return this.http
      .get<RelatorioGerado>(`/api/relatorios/${codigo}/previa`)
      .pipe(catchError(() => of(null)));
  }

  /** Cria uma definição de relatório. */
  criar(pedido: PedidoRelatorio): Observable<Relatorio> {
    return this.http.post<Relatorio>('/api/relatorios', pedido);
  }

  /** Remove uma definição de relatório. */
  remover(codigo: string): Observable<void> {
    return this.http.delete<void>(`/api/relatorios/${codigo}`);
  }

  /** Baixa o arquivo exportado, preservando o nome sugerido pelo servidor. */
  exportar(codigo: string, formato: FormatoExportacao): Observable<Blob> {
    return this.http.get(`/api/relatorios/${codigo}/exportar`, {
      params: { formato },
      responseType: 'blob',
    });
  }
}
