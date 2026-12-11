import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError, map, of } from 'rxjs';
import { Alerta, Evidencia, Registro } from '../inteligencia/investigacao-dados';
import { NivelRisco, Risco } from './risco';

/** Serviço de consultas públicas (intelligence/nacional.py), rotas em /api/intelligence/public/nacional. */
export const API_NACIONAL = '/api/intelligence/public/nacional';
export const API_CASOS = '/api/intelligence/public/cases';
export const API_IA_PUBLICA = '/api/intelligence/ia/publico/analises';

export type RegistroContrato = Registro & { valorSuspeito?: string };

/** Um contrato da coleta nacional, já no formato de registro das investigações. */
export interface ContratoNacional {
  registro: RegistroContrato;
  evidencia: Evidencia;
  alertas: Alerta[];
  unidade?: string;
  esfera?: string;
  processo?: string;
  valorInicial?: string | null;
  risco?: Risco;
}

export interface RespostaNacional {
  total: number;
  totalRecorte: number;
  comAlertas: number;
  valorTotal: string | null;
  valoresSuspeitos?: number;
  pagina: number;
  tamanho: number;
  itens: ContratoNacional[];
}

export interface CoberturaUf {
  uf: string;
  total: number;
  coletados: number;
  comAlertas: number;
  erros: number;
  contratos: number;
  percentual: number;
}

export interface CoberturaNacional {
  municipiosTotal: number;
  municipiosColetados: number;
  municipiosComAlertas: number;
  ufsComColeta: number;
  ufsTotal: number;
  contratos: number;
  contratosSemMunicipio: number;
  periodo: { inicio: string; coletadoDe: string | null; coletadoAte: string | null; continuoDesde: string | null };
  dias: { total: number; ok: number; pendentes: number; coletando: number; erro: number };
  execucao: {
    estado: 'parado' | 'executando' | 'pausado' | 'cancelado' | 'concluido';
    prioridadeUf: string | null;
    diaAtual: string | null;
    progresso: number;
    ultimaAtividade: number | null;
    concluidoEm: number | null;
    proximaIncremental: number | null;
    ritmo: { diasRestantes: number; segundosPorDia: number } | null;
  };
  municipiosAtualizadosEm: number | null;
  porUf: CoberturaUf[];
  falhas: { dias: { dia: string; erro: string; tentativas: number }[]; municipios: { codigo: number; nome: string; uf: string; erro: string }[] };
}

export interface SituacaoMunicipio {
  codigo: number;
  nome: string;
  uf: string;
  situacao: 'sem-coleta' | 'sem-alertas' | 'com-alertas' | 'erro';
  contratos: number;
  alertas: Alerta[];
  ultimaColeta: number | null;
}

export interface Agregado {
  nome: string;
  contratos: number;
  valor: number;
}

/** Agregados do recorte filtrado (GET /nacional/resumo). */
export interface ResumoContratos {
  estado: 'pronto' | 'calculando' | 'erro';
  desatualizado?: boolean;
  calculadoEm?: number;
  mensagem?: string;
  totais?: {
    contratos: number;
    valor: number;
    valorInicial: number;
    acrescimo: number;
    valoresSuspeitos: number;
    comAlertas: number;
    indicios: number;
    riscoElevado: number;
    sobrepreco: number | null;
  };
  porMes?: { mes: string; contratos: number; valor: number; valorInicial: number }[];
  porModalidade?: Agregado[];
  porInstrumento?: Agregado[];
  porUf?: { uf: string; contratos: number; valor: number }[];
  fornecedores?: { documento: string; nome: string; contratos: number; valor: number }[];
  risco?: { nivel: NivelRisco; contratos: number }[];
  indicios?: { tipo: string; categoria: string; alertas: number; contratos: number }[];
}

/** Análise publicada pela equipe de agentes de IA (versão pública, pseudonimizada). */
export interface AnalisePublica {
  id: string;
  status: string;
  etapa: string;
  progresso: number;
  criadoEm: number;
  finalizadoEm: number | null;
  modelo: string;
  objeto: string;
  foco: { tipo: string; valor?: string; rotulo?: string };
  porClasse: Record<string, number> | null;
}

@Injectable({ providedIn: 'root' })
export class ContratosDados {
  private http = inject(HttpClient);

  contratos(params: Record<string, string>): Observable<RespostaNacional> {
    return this.http.get<RespostaNacional>(API_NACIONAL + '/contratos', { params });
  }

  resumo(params: Record<string, string>): Observable<ResumoContratos> {
    return this.http.get<ResumoContratos>(API_NACIONAL + '/resumo', { params }).pipe(
      catchError(() => of<ResumoContratos>({ estado: 'erro', mensagem: 'O serviço de contratos não respondeu.' })),
    );
  }

  cobertura(): Observable<CoberturaNacional> {
    return this.http.get<CoberturaNacional>(API_NACIONAL + '/cobertura');
  }

  municipio(codigo: string): Observable<SituacaoMunicipio | null> {
    return this.http.get<SituacaoMunicipio>(API_NACIONAL + '/municipios/' + codigo).pipe(catchError(() => of(null)));
  }

  comandar(acao: 'coletar' | 'pausar' | 'cancelar', uf?: string): Observable<CoberturaNacional> {
    return this.http.post<CoberturaNacional>(API_NACIONAL + '/' + acao, acao === 'coletar' ? { uf: uf || null } : {},
      { headers: { 'X-Requested-With': 'VigiaSUS' } });
  }

  /** Análises públicas com foco num contrato; lista vazia se o serviço de IA não responder. */
  analisesDoContrato(controle: string): Observable<AnalisePublica[]> {
    return this.http.get<AnalisePublica[]>(API_IA_PUBLICA).pipe(
      map((lista) => lista.filter((a) => a.foco?.tipo === 'contrato' && a.foco.valor === controle)),
      catchError(() => of([])),
    );
  }

  /** Todas as análises públicas, concluídas primeiro e mais recentes antes. */
  analisesPublicas(): Observable<AnalisePublica[]> {
    const concluida = (a: AnalisePublica) => (a.status.startsWith('concluida') ? 0 : 1);
    return this.http.get<AnalisePublica[]>(API_IA_PUBLICA).pipe(
      map((lista) => [...lista].sort((a, b) => concluida(a) - concluida(b) || (b.finalizadoEm || b.criadoEm) - (a.finalizadoEm || a.criadoEm))),
    );
  }

  urlPdfAnalise(id: string) {
    return API_IA_PUBLICA + '/' + id + '/pdf';
  }
}
