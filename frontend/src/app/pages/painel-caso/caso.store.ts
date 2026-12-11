import { Injectable, computed, inject, signal } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
import { CasoMontado, RelatorioCaso, ResumoCaso, montarCaso } from './caso-dados';

/** Sanção encontrada nos cadastros oficiais (CEIS, CNEP, CEPIM, leniência). */
export interface Sancao {
  cadastro: string;
  codigo: string;
  categoria: string;
  inicio: string | null;
  fim: string | null;
  situacao: 'vigente' | 'encerrada' | 'futura';
  orgaoSancionador: string;
  fundamentacao: string | null;
  processo: string | null;
  correspondencia: string;
  confianca: string;
  fonte: { referencia: string; url: string; sha256: string } | null;
}

/**
 * Estado compartilhado entre o cabeçalho, o grafo e a linha do tempo do painel.
 *
 * Lê só a API pública do serviço de inteligência: a lista de investigações, a
 * investigação escolhida e, sob demanda, as sanções de um CNPJ.
 */
@Injectable()
export class CasoStore {
  private http = inject(HttpClient);
  private base = '/api/intelligence/public';

  casos = signal<ResumoCaso[]>([]);
  relatorio = signal<RelatorioCaso | null>(null);
  carregando = signal(false);
  erro = signal<string | null>(null);

  caso = computed<CasoMontado | null>(() => {
    const r = this.relatorio();
    return r ? montarCaso(r) : null;
  });

  /** Carrega a lista e a investigação pedida (ou a mais recente com registros). */
  async abrir(id: string | null): Promise<string | null> {
    this.carregando.set(true);
    this.erro.set(null);
    try {
      if (!this.casos().length) {
        this.casos.set(await firstValueFrom(this.http.get<ResumoCaso[]>(this.base + '/cases')));
      }
      const alvo = id ?? this.casos()[0]?.id ?? null;
      if (!alvo) {
        this.relatorio.set(null);
        return null;
      }
      if (this.relatorio()?.id !== alvo) {
        this.relatorio.set(await firstValueFrom(
          this.http.get<RelatorioCaso>(this.base + '/cases/' + encodeURIComponent(alvo))));
      }
      return alvo;
    } catch (e) {
      this.relatorio.set(null);
      this.erro.set(e instanceof HttpErrorResponse && e.status === 404
        ? 'Investigação não encontrada no acervo.'
        : 'O serviço de inteligência não respondeu.');
      return null;
    } finally {
      this.carregando.set(false);
    }
  }

  /** Sanções do CNPJ nos cadastros oficiais. Devolve null se a consulta falhar. */
  async sancoes(cnpj: string): Promise<Sancao[] | null> {
    try {
      return await firstValueFrom(this.http.get<Sancao[]>(this.base + '/sancoes', { params: { cnpj } }));
    } catch {
      return null;
    }
  }
}
