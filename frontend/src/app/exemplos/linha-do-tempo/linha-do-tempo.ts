import { Component, computed, signal } from '@angular/core';
import { NgStyle } from '@angular/common';
import { CategoriaEvento, EVENTOS_EXEMPLO } from '../dados-exemplo';
import { CATEGORIA, selo } from '../apresentacao';

/** Linha do tempo de exemplo: eventos fictícios em ordem cronológica, com a fonte prevista de cada um. */
@Component({
  selector: 'app-exemplo-linha-do-tempo',
  imports: [NgStyle],
  template: `
  <div class="h-full overflow-y-auto px-4 sm:px-8 py-6">
    <div class="max-w-3xl mx-auto">
      <h1 class="text-xs tracking-[0.3em] mb-4" style="color: var(--accent);">LINHA DO TEMPO — EVENTOS CRONOLÓGICOS</h1>

      <div class="flex flex-wrap gap-1.5 mb-6">
        <button type="button" class="filtro" [class.filtro-ativo]="filtro() === null" (click)="filtro.set(null)">Todos</button>
        @for (c of categorias; track c) {
          <button type="button" class="filtro" [class.filtro-ativo]="filtro() === c" (click)="filtro.set(c)">
            {{ categoria[c].rotulo }}
          </button>
        }
      </div>

      <ol class="relative">
        <span class="absolute top-2 bottom-2 w-px" style="left: 9px; background: var(--border-2);"></span>
        @for (e of eventos(); track e.data + e.titulo) {
          <li class="relative flex gap-4 sm:gap-6 mb-3">
            <span class="relative z-10 mt-5 w-[19px] h-[19px] rounded-full shrink-0"
                  [style.border]="'2px solid ' + categoria[e.categoria].cor" style="background: var(--bg);"></span>
            <div class="flex-1 min-w-0 rounded-lg px-4 py-3"
                 style="background: var(--surface);" [style.border-left]="'2px solid ' + categoria[e.categoria].cor + '66'">
              <div class="flex items-center gap-3 flex-wrap">
                <span class="text-sm" style="color: var(--text-dim);">{{ e.data }}</span>
                <span class="text-[11px] tracking-[0.2em] px-2 py-0.5 rounded uppercase"
                      [ngStyle]="selo(categoria[e.categoria].cor)">{{ categoria[e.categoria].rotulo }}</span>
                <span class="ml-auto text-xs" style="color: var(--text-muted);">{{ e.fonte }}</span>
              </div>
              <p class="text-sm mt-2" style="color: var(--text);">{{ e.titulo }}</p>
            </div>
          </li>
        }
      </ol>
    </div>
  </div>

  <style>
    .filtro {
      font-size: 11px; padding: 4px 10px; border-radius: 6px;
      background: var(--surface-2); color: var(--text-dim); border: 1px solid var(--border);
    }
    .filtro-ativo { background: var(--accent-glow); color: var(--accent); border-color: var(--accent-borda); }
  </style>
  `,
})
export class ExemploLinhaDoTempoComponent {
  readonly categoria = CATEGORIA;
  readonly selo = selo;
  readonly categorias = Object.keys(CATEGORIA) as CategoriaEvento[];

  filtro = signal<CategoriaEvento | null>(null);

  eventos = computed(() => {
    const f = this.filtro();
    return [...EVENTOS_EXEMPLO]
      .filter(e => f === null || e.categoria === f)
      .sort((a, b) => a.data.localeCompare(b.data));
  });
}
