import { Component, computed, inject, signal } from '@angular/core';
import { CasoStore } from './caso.store';

/** Cor de cada tipo de registro na linha do tempo. */
const COR_TIPO: Record<string, string> = {
  CONTRATO: '#818cf8', EMPENHO: '#5b6bff', PAGAMENTO: '#5b6bff', LIQUIDACAO: '#8b97ff',
  PROCESSO: '#facc15', CERTIDAO: '#bfdbfe', AUDITORIA: '#facc15', DISTRITO: '#a3a3a3',
};

/**
 * Linha do tempo da investigação aberta: um evento por registro oficial com
 * data, em ordem cronológica, com a fonte e o link para a consulta original.
 */
@Component({
  selector: 'app-painel-caso-tempo',
  template: `
  <div class="h-full overflow-y-auto px-4 sm:px-8 py-6">
    <div class="max-w-3xl mx-auto">
      <h1 class="text-xs tracking-[0.3em] mb-4" style="color: var(--accent);">LINHA DO TEMPO — EVENTOS CRONOLÓGICOS</h1>

      @if (tipos().length > 1) {
        <div class="flex flex-wrap gap-1.5 mb-6">
          <button type="button" class="filtro" [class.filtro-ativo]="filtro() === null" (click)="filtro.set(null)">Todos</button>
          @for (t of tipos(); track t) {
            <button type="button" class="filtro" [class.filtro-ativo]="filtro() === t" (click)="filtro.set(t)">{{ rotulo(t) }}</button>
          }
        </div>
      }

      <ol class="relative">
        @if (eventos().length) {
          <span class="absolute top-2 bottom-2 w-px" style="left: 9px; background: var(--border-2);"></span>
        }
        @for (e of eventos(); track $index) {
          <li class="relative flex gap-4 sm:gap-6 mb-3">
            <span class="relative z-10 mt-5 w-[19px] h-[19px] rounded-full shrink-0"
                  [style.border]="'2px solid ' + cor(e.tipo)" style="background: var(--bg);"></span>
            <div class="flex-1 min-w-0 rounded-lg px-4 py-3"
                 style="background: var(--surface);" [style.border-left]="'2px solid ' + cor(e.tipo) + '66'">
              <div class="flex items-center gap-3 flex-wrap">
                <span class="text-sm" style="color: var(--text-dim);">{{ data(e.data) }}</span>
                <span class="text-[11px] tracking-[0.2em] px-2 py-0.5 rounded uppercase"
                      [style.color]="cor(e.tipo)" [style.background]="cor(e.tipo) + '1a'"
                      [style.border]="'1px solid ' + cor(e.tipo) + '55'">{{ rotulo(e.tipo) }}</span>
                @if (e.valor !== null) {
                  <span class="text-xs mono" style="color: var(--text);">{{ reais(e.valor) }}</span>
                }
                <span class="ml-auto text-xs" style="color: var(--text-muted);">{{ e.fonte }}</span>
              </div>
              <p class="text-sm mt-2" style="color: var(--text);">{{ e.titulo }}</p>
              @if (e.detalhe && e.detalhe !== e.titulo) {
                <p class="text-xs mt-1 leading-relaxed" style="color: var(--text-dim);">{{ resumo(e.detalhe) }}</p>
              }
              @if (origem(e.evidencia); as url) {
                <a [href]="url" target="_blank" rel="noopener noreferrer" class="text-[11px] inline-block mt-2" style="color: var(--accent);">
                  ver na fonte oficial ↗
                </a>
              }
            </div>
          </li>
        } @empty {
          <p class="text-sm" style="color: var(--text-muted);">
            @if (store.carregando()) { Carregando… } @else { Nenhum registro com data nesta investigação. }
          </p>
        }
      </ol>
    </div>
  </div>

  <style>
    .filtro { font-size: 11px; padding: 4px 10px; border-radius: 6px; background: var(--surface-2); color: var(--text-dim); border: 1px solid var(--border); }
    .filtro-ativo { background: var(--accent-glow); color: var(--accent); border-color: var(--accent-borda); }
  </style>
  `,
})
export class PainelCasoTempoComponent {
  store = inject(CasoStore);
  filtro = signal<string | null>(null);

  tipos = computed(() => [...new Set((this.store.caso()?.eventos ?? []).map(e => e.tipo))]);

  eventos = computed(() => {
    const f = this.filtro();
    return (this.store.caso()?.eventos ?? []).filter(e => f === null || e.tipo === f);
  });

  cor(tipo: string): string {
    return COR_TIPO[tipo] ?? '#a3a3a3';
  }

  rotulo(tipo: string): string {
    const t = tipo.replace(/^TOTAL_/, '').toLowerCase().replace(/_/g, ' ');
    return t.charAt(0).toUpperCase() + t.slice(1);
  }

  origem(evidencia?: string): string | undefined {
    return evidencia ? this.store.caso()?.evidencias.get(evidencia)?.origem : undefined;
  }

  data(iso: string): string {
    const [a, m, d] = iso.slice(0, 10).split('-');
    return d ? `${d}/${m}/${a}` : iso;
  }

  reais(v: number): string {
    return v.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' });
  }

  resumo(texto: string): string {
    const limpo = texto.replace(/\s+/g, ' ').trim();
    return limpo.length > 220 ? limpo.slice(0, 219) + '…' : limpo;
  }
}
