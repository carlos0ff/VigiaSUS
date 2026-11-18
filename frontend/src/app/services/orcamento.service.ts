import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface Comparacao {
  codigo: string; titulo: string; rotuloPlanejado: string; planejado: number | null;
  rotuloExecutado: string; executado: number | null; diferenca: number | null; percentual: number | null; leitura: string;
}
export interface Grupo {
  codigo: string; nome: string; planejado: number | null; executado: number | null;
  liquidado: number | null; pago: number | null; percentual: number | null;
}
export type Natureza = 'INCONSISTENCIA' | 'PONTO_DE_ATENCAO' | 'INFORMATIVA';
export interface Constatacao {
  codigo: string; natureza: Natureza; titulo: string; descricao: string; valor: number | null;
  fundamento: string; naoSignifica: string; diligencias: string[]; referencias: string[];
}
export interface Auditoria {
  exercicio: number; periodo: number; exercicioEncerrado: boolean;
  receita: {
    previsaoInicial: number | null; previsaoAtualizada: number | null; arrecadada: number | null;
    transferenciasRecebidas: number | null; transferenciasUniao: number | null; transferenciasEstados: number | null;
    superavitAnteriorUsado: number | null; percentualArrecadado: number | null;
  };
  despesa: {
    dotacaoInicial: number | null; dotacaoAtualizada: number | null; empenhada: number | null; liquidada: number | null;
    paga: number | null; saldoDotacao: number | null; percentualEmpenhado: number | null;
    percentualLiquidado: number | null; percentualPago: number | null; execucaoFinanceira: number | null;
  };
  restosAPagar: {
    inscritosProcessados: number | null; inscritosNaoProcessados: number | null; inscritosNoExercicio: number | null;
    percentualDoEmpenhado: number | null; estoqueInicial: number | null; pagos: number | null; cancelados: number | null;
    canceladosProcessados: number | null; saldoAPagar: number | null;
  } | null;
  resultadoOrcamentario: number | null;
  planejadoExecutado: Comparacao[];
  gruposDespesa: Grupo[];
  origensReceita: Grupo[];
  saude: {
    dotacaoInicial: number | null; dotacaoAtualizada: number | null; empenhada: number | null; liquidada: number | null;
    restosNaoProcessados: number | null; saldoDotacao: number | null; percentualEmpenhado: number | null;
    participacaoNaDespesa: number | null; subfuncoes: Grupo[];
  } | null;
  constatacoes: Constatacao[];
  limitacoes: string[];
}
export interface Procedencia {
  id: number; anexo: string; periodo: number; instituicao: string | null; url: string;
  coletadoEm: string; verificadoEm: string; sha256: string; linhas: number; doBanco: boolean;
}
export interface ResultadoOrcamento {
  ente: { codigoIbge: number; nome: string; tipo: string; uf: string | null };
  exercicio: number; periodo: number | null; auditoria: Auditoria | null;
  fontes: Procedencia[]; avisos: string[]; semDados: string | null;
}

/** Auditoria orçamentária calculada pelo backend sobre o RREO do SICONFI. */
@Injectable({ providedIn: 'root' })
export class OrcamentoService {
  private http = inject(HttpClient);

  /** Propaga o erro: a tela precisa dizer que o SICONFI não respondeu, e não mostrar vazio. */
  auditar(codigo: number, exercicio: number, atualizar = false): Observable<ResultadoOrcamento> {
    const params = atualizar ? new HttpParams().set('atualizar', 'true') : undefined;
    return this.http.get<ResultadoOrcamento>(`/api/orcamento/entes/${codigo}/exercicios/${exercicio}`, { params });
  }

  /** Endereço do original guardado, para conferência. */
  urlOriginal(id: number): string {
    return `/api/orcamento/demonstrativos/${id}/original`;
  }
}
