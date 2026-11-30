import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError, map, of } from 'rxjs';
import { urlApi } from '../../api-base';
import { CoberturaNacional } from '../contratos/contratos-dados';

/** Agente autônomo de coleta (backend, AgenteController) — recuperado do build publicado. */
export interface AtividadeAgente {
  status: string;
  pausado: boolean;
  concluidasHoje: number;
  falhasHoje: number;
  execucoes: { id: number; fonteNome: string; fonteCodigo: string; status: string; disparo: string; iniciadoEm: string }[];
  ciclosAbertos: CicloAgente[];
}
export interface CicloAgente {
  id: number;
  tipoRotulo: string;
  status: string;
  statusRotulo: string;
  disparo: string;
  iniciadoEm: string;
  finalizadoEm: string | null;
  fontesDisparadas: number | null;
  fontesConcluidas: number | null;
  fontesComFalha: number | null;
  registrosGravados: number | null;
  alertasNovos: number | null;
  regrasAvaliadas: number | null;
  resumo: string | null;
}
export interface IntegracaoAgente {
  codigo: string;
  nome: string;
  orgao: string;
  status: string;
  falhasSeguidas: number;
  frequencia: string | null;
  ultimaSincronizacao: string | null;
  ultimaExecucaoStatus: string | null;
  ultimaExecucaoFim: string | null;
  ultimoErro: string | null;
  proximaPrevista: string | null;
  criterioProxima: string;
}
export interface PainelAgente {
  estado: {
    status: string;
    rotulo: string;
    habilitado: boolean;
    pausado: boolean;
    motivoPausa: string | null;
    alteradoEm: string | null;
    ultimaVerificacao: string | null;
    proximaContinua: string | null;
    proximaSemanal: string | null;
    cadenciaContinua: string;
    cadenciaSemanal: string;
  };
  atividade: AtividadeAgente;
  apisMonitoradas: number;
  fontesIntegradas: number;
  pendentesConfiguracao: number;
  basesSincronizadas: number;
  semana: { registrosGravados: number; registrosSemAlteracao: number; execucoes: number; concluidas: number; falhas: number };
  mes: { taxaSucesso: number | null; concluidas: number; falhas: number; duracaoMediaSegundos: number | null };
  alertas: { ativos: number; novos7Dias: number; pendentesRevisao: number; abertos: number; emAnalise: number };
  integracoes: IntegracaoAgente[];
  ciclos: CicloAgente[];
}
export interface CoberturaIndicadores {
  municipiosTotal: number;
  municipiosColetados: number;
  municipiosComAlertas: number;
  ufsComColeta: number;
  ufsTotal: number;
  porUf: { uf: string; total: number; coletados: number; comAlertas: number; percentual: number }[];
}
export interface ResultadoComando {
  ok: boolean;
  mensagem: string;
}

@Injectable({ providedIn: 'root' })
export class AgenteService {
  private http = inject(HttpClient);

  painel(): Observable<PainelAgente | null> {
    return this.http.get<PainelAgente>('/api/agente/painel').pipe(catchError(() => of(null)));
  }

  coberturaIndicadores(): Observable<CoberturaIndicadores | null> {
    return this.http.get<CoberturaIndicadores>('/api/monitoramento/cobertura').pipe(catchError(() => of(null)));
  }

  coberturaPncp(): Observable<CoberturaNacional | null> {
    return this.http.get<CoberturaNacional>('/api/intelligence/public/nacional/cobertura').pipe(catchError(() => of(null)));
  }

  executar(tipo: 'CONTINUO' | 'SEMANAL'): Observable<ResultadoComando> {
    return this.http.post<{ mensagem?: string }>('/api/agente/executar', null, { params: { tipo } }).pipe(
      map((r) => ({ ok: true, mensagem: r?.mensagem ?? 'Ciclo iniciado.' })),
      catchError((e) => of({ ok: false, mensagem: e?.error?.erro ?? 'O backend não respondeu.' })),
    );
  }

  pausar(motivo: string): Observable<ResultadoComando> {
    return this.http.post('/api/agente/pausar', { motivo }).pipe(
      map(() => ({ ok: true, mensagem: 'Agente pausado. Nenhuma coleta automática será disparada.' })),
      catchError(() => of({ ok: false, mensagem: 'Não foi possível pausar: o backend não respondeu.' })),
    );
  }

  retomar(): Observable<ResultadoComando> {
    return this.http.post('/api/agente/retomar', null).pipe(
      map(() => ({ ok: true, mensagem: 'Agente retomado.' })),
      catchError(() => of({ ok: false, mensagem: 'Não foi possível retomar: o backend não respondeu.' })),
    );
  }

  /** Atividade ao vivo (Server-Sent Events); emite 'erro' quando a conexão cai (o navegador reconecta). */
  atividade(): Observable<AtividadeAgente | 'erro'> {
    return new Observable((assinante) => {
      const fonte = new EventSource(urlApi('/api/agente/atividade'));
      fonte.addEventListener('atividade', (ev) => {
        try {
          assinante.next(JSON.parse((ev as MessageEvent).data));
        } catch {
          /* evento malformado: ignora */
        }
      });
      fonte.onerror = () => assinante.next('erro');
      return () => fonte.close();
    });
  }
}
