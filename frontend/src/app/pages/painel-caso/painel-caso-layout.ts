import { Component, OnDestroy, OnInit, computed, inject } from '@angular/core';
import { ActivatedRoute, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Subscription } from 'rxjs';
import { CasoStore } from './caso.store';

/**
 * Moldura do painel de investigação com dados oficiais: escolha da
 * investigação, cabeçalho com totais e abas entre grafo e linha do tempo.
 *
 * Mesmo desenho da antiga tela de exemplo, agora alimentado pelo acervo do
 * serviço de inteligência. A investigação fica no parâmetro ?caso= do endereço.
 */
@Component({
  selector: 'app-painel-caso-layout',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  providers: [CasoStore],
  template: `
  <div class="flex flex-col h-full mono" style="min-height: 100%;">
    <div class="flex items-center gap-3 px-4 py-2 shrink-0 flex-wrap"
         style="background: var(--bg); border-bottom: 1px solid var(--border);">
      <span class="text-[11px] tracking-wide" style="color: var(--text-muted);">
        Dados oficiais · cada registro aponta para a fonte e para o arquivo coletado
      </span>
      <select class="ml-auto text-xs rounded-lg px-3 py-2 max-w-full"
              style="background: var(--surface); color: var(--text); border: 1px solid var(--border-2); min-width: 320px;"
              [value]="store.relatorio()?.id ?? ''" (change)="escolher($any($event.target).value)"
              aria-label="Investigação">
        @for (c of store.casos(); track c.id) {
          <option [value]="c.id">{{ c.objeto }}</option>
        }
      </select>
    </div>

    <header class="flex items-center gap-4 px-4 py-2.5 shrink-0 flex-wrap"
            style="background: var(--surface); border-bottom: 1px solid var(--border);">
      <div class="min-w-0">
        <div class="text-sm font-semibold" style="color: var(--text);">
          {{ store.caso()?.alvo?.nome ?? (store.carregando() ? 'Carregando…' : '—') }}
          <span class="ml-2 text-xs font-normal" style="color: var(--text-muted);">{{ store.caso()?.alvo?.detalhe }}</span>
        </div>
        <div class="text-[10px] tracking-[0.2em] uppercase" style="color: var(--text-muted);">
          investigação · {{ store.relatorio()?.situacao ?? '' }} · versão {{ store.relatorio()?.versao ?? '—' }}
        </div>
      </div>

      <nav class="flex items-center gap-1" aria-label="Vistas da investigação">
        @for (v of vistas; track v.path) {
          <a [routerLink]="v.path" [queryParams]="{ caso: store.relatorio()?.id }" queryParamsHandling="merge"
             routerLinkActive="vista-ativa" [routerLinkActiveOptions]="{ paths: 'exact', queryParams: 'ignored', matrixParams: 'ignored', fragment: 'ignored' }"
             class="vista flex items-center gap-1.5 px-2.5 py-1.5 rounded-md text-xs">
            <svg class="w-3.5 h-3.5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path stroke-linecap="round" stroke-linejoin="round" stroke-width="1.6" [attr.d]="v.icone"/>
            </svg>
            {{ v.rotulo }}
          </a>
        }
      </nav>

      <div class="flex items-center gap-5 ml-auto">
        @for (t of totais(); track t.rotulo) {
          <div class="text-center pl-4" style="border-left: 1px solid var(--border);">
            <div class="text-xl leading-none font-semibold" [style.color]="t.cor">{{ t.valor }}</div>
            <div class="text-[10px] tracking-[0.15em] mt-1" style="color: var(--text-muted);">{{ t.rotulo }}</div>
          </div>
        }
      </div>
    </header>

    @if (store.erro(); as erro) {
      <div class="m-4 p-3 rounded-lg text-sm" style="background: rgba(248,113,113,0.08); border: 1px solid rgba(248,113,113,0.3); color: var(--text);">
        {{ erro }}
      </div>
    } @else if (!store.carregando() && !store.casos().length) {
      <div class="m-4 p-6 rounded-lg text-sm text-center" style="background: var(--surface); border: 1px solid var(--border); color: var(--text-dim);">
        Nenhuma investigação no acervo ainda.
        <a routerLink="/app/investigacao/contratos" style="color: var(--accent);">Consultar uma fonte oficial →</a>
      </div>
    }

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
export class PainelCasoLayoutComponent implements OnInit, OnDestroy {
  store = inject(CasoStore);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private assinatura?: Subscription;

  totais = computed(() => {
    const c = this.store.caso();
    return [
      { rotulo: 'ENTIDADES', valor: c ? c.entidades.length : '—', cor: 'var(--accent)' },
      { rotulo: 'CONEXÕES', valor: c ? c.conexoes.length : '—', cor: '#a78bfa' },
      { rotulo: 'FONTES', valor: c ? c.fontes.length : '—', cor: 'var(--text-dim)' },
      { rotulo: 'INDÍCIOS', valor: c ? c.indicios.length : '—', cor: '#facc15' },
    ];
  });

  vistas = [
    { path: '/app/painel', rotulo: 'Grafo e insights', icone: 'M13 10V3L4 14h7v7l9-11h-7z' },
    { path: '/app/painel/linha-do-tempo', rotulo: 'Linha do tempo', icone: 'M4 6h16M4 10h16M4 14h16M4 18h16' },
  ];

  ngOnInit(): void {
    this.assinatura = this.route.queryParamMap.subscribe(async q => {
      const pedido = q.get('caso');
      const aberto = await this.store.abrir(pedido);
      // Sem ?caso=, grava o caso aberto no endereço para o link poder ser compartilhado.
      if (aberto && aberto !== pedido) {
        this.router.navigate([this.caminhoAtual()], { queryParams: { caso: aberto },
          queryParamsHandling: 'merge', replaceUrl: true });
      }
    });
  }

  ngOnDestroy(): void {
    this.assinatura?.unsubscribe();
  }

  escolher(id: string): void {
    this.router.navigate([this.caminhoAtual()], { queryParams: { caso: id }, queryParamsHandling: 'merge' });
  }

  /** Caminho da vista aberta (grafo ou linha do tempo), sem a consulta. */
  private caminhoAtual(): string {
    return this.router.url.split('?')[0].split('#')[0];
  }
}
