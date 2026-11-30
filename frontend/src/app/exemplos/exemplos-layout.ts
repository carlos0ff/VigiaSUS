import { Component } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { ALVO_EXEMPLO } from './dados-exemplo';
import { RESUMO_EXEMPLO } from './apresentacao';

/**
 * Moldura das telas de exemplo: faixa de aviso e cabeçalho do alvo com os
 * totais e as abas que trocam entre investigação e linha do tempo. Sem barra
 * lateral, para o grafo usar a largura toda.
 */
@Component({
  selector: 'app-exemplos-layout',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  template: `
  <div class="flex flex-col h-full mono" style="min-height: 100%;">
    <div class="px-4 py-1.5 text-[11px] tracking-wide text-center shrink-0"
         style="background: rgba(234,179,8,0.10); color: #eab308; border-bottom: 1px solid rgba(234,179,8,0.3);">
      DADOS FICTÍCIOS · tela de exemplo para mostrar como a investigação vai funcionar.
      Nenhuma pessoa, empresa, CPF ou CNPJ daqui existe, e nada aqui vem do backend.
    </div>

    <header class="flex items-center gap-4 px-4 py-2.5 shrink-0 flex-wrap"
            style="background: var(--surface); border-bottom: 1px solid var(--border);">
      <div class="min-w-0">
        <div class="text-sm font-semibold" style="color: var(--text);">
          {{ alvo.cargo }} {{ alvo.nome }}
          <span class="ml-2 text-xs font-normal" style="color: var(--text-muted);">{{ alvo.detalhe }}</span>
        </div>
        <div class="text-[10px] tracking-[0.2em] uppercase" style="color: var(--text-muted);">investigação de exemplo · saúde (SUS)</div>
      </div>

      <nav class="flex items-center gap-1" aria-label="Vistas da investigação">
        @for (v of vistas; track v.path) {
          <a [routerLink]="v.path" routerLinkActive="vista-ativa"
             class="vista flex items-center gap-1.5 px-2.5 py-1.5 rounded-md text-xs">
            <svg class="w-3.5 h-3.5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path stroke-linecap="round" stroke-linejoin="round" stroke-width="1.6" [attr.d]="v.icone"/>
            </svg>
            {{ v.rotulo }}
          </a>
        }
      </nav>

      <div class="flex items-center gap-5 ml-auto">
        <span class="flex items-center gap-1.5 text-[11px] tracking-widest" style="color: #eab308;">
          <span class="w-2 h-2 rounded-full" style="background: #eab308;"></span> EXEMPLO
        </span>
        @for (t of totais; track t.rotulo) {
          <div class="text-center pl-4" style="border-left: 1px solid var(--border);">
            <div class="text-xl leading-none font-semibold" [style.color]="t.cor">{{ t.valor }}</div>
            <div class="text-[10px] tracking-[0.15em] mt-1" style="color: var(--text-muted);">{{ t.rotulo }}</div>
          </div>
        }
      </div>
    </header>

    <div class="flex-1 min-h-0">
      <router-outlet />
    </div>
  </div>

  <style>
    .vista { color: var(--text-muted); text-decoration: none; transition: background .15s, color .15s; }
    .vista:hover { background: var(--surface-3); color: var(--text); }
    .vista-ativa { background: var(--accent-glow) !important; color: var(--accent) !important; }
  </style>
  `,
})
export class ExemplosLayoutComponent {
  alvo = ALVO_EXEMPLO;

  totais = [
    { rotulo: 'ENTIDADES', valor: RESUMO_EXEMPLO.entidades, cor: 'var(--accent)' },
    { rotulo: 'CONEXÕES', valor: RESUMO_EXEMPLO.conexoes, cor: '#a78bfa' },
    { rotulo: 'FONTES', valor: RESUMO_EXEMPLO.fontes, cor: 'var(--text-dim)' },
    { rotulo: 'ALERTAS', valor: RESUMO_EXEMPLO.alertas, cor: '#facc15' },
  ];

  vistas = [
    { path: 'investigacao', rotulo: 'Grafo e insights', icone: 'M13 10V3L4 14h7v7l9-11h-7z' },
    { path: 'linha-do-tempo', rotulo: 'Linha do tempo', icone: 'M4 6h16M4 10h16M4 14h16M4 18h16' },
  ];
}
