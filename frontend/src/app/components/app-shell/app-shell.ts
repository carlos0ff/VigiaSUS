import { Component, ElementRef, HostListener, OnInit, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { ApiService } from '../../services/api.service';

interface NavItem {
  path: string;
  label: string;
  descricao: string;
  iconPath: string;
  exact?: boolean;
}

interface NavGrupo {
  id: string;
  label: string;
  /** Rotas que acendem o grupo, inclusive telas fora do menu (fichas territoriais, orçamento). */
  prefixos: string[];
  itens: NavItem[];
}

/**
 * Estrutura das telas internas: barra superior com a navegação e o conteúdo
 * em largura total.
 *
 * A navegação fica no topo, e não numa barra lateral, para que o mapa
 * nacional e as tabelas largas aproveitem a largura da tela inteira. Os
 * destinos ficam agrupados em três menus, para a barra caber em telas
 * estreitas sem rolagem horizontal.
 */
@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app-shell.html'
})
export class AppShellComponent implements OnInit {
  private apiService = inject(ApiService);
  private router = inject(Router);
  private host: ElementRef<HTMLElement> = inject(ElementRef);

  backendOnline = signal<boolean | null>(null);
  /** Grupo com o menu aberto, ou nulo. */
  aberto = signal<string | null>(null);

  private url = toSignal(
    this.router.events.pipe(filter(e => e instanceof NavigationEnd), map(() => this.router.url)),
    { initialValue: this.router.url },
  );

  grupos: NavGrupo[] = [
    {
      id: 'explorar',
      label: 'Explorar',
      prefixos: ['/app', '/app/mapa', '/app/orcamento', '/app/search', '/app/dashboard', '/app/analysis'],
      itens: [
        {
          // O mapa nacional é a tela inicial, em /app.
          path: '/app', label: 'Mapa nacional', exact: true,
          descricao: 'Municípios e estados com os dados importados',
          iconPath: 'M9 20l-5.447-2.724A1 1 0 013 16.382V5.618a1 1 0 011.447-.894L9 7m0 13l6-3m-6 3V7m6 10l4.553 2.276A1 1 0 0021 18.382V7.618a1 1 0 00-.553-.894L15 4m0 13V4m0 0L9 7',
        },
        {
          path: '/app/search', label: 'Busca',
          descricao: 'Estabelecimentos, municípios e fornecedores',
          iconPath: 'M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z',
        },
        {
          path: '/app/dashboard', label: 'Informações',
          descricao: 'Panorama da plataforma',
          iconPath: 'M13 16h-1v-4h-1m1-4h.01M21 12a9 9 0 11-18 0 9 9 0 0118 0z',
        },
      ],
    },
    {
      id: 'monitoramento',
      label: 'Monitoramento',
      prefixos: ['/app/alertas', '/app/investigacao', '/app/inteligencia', '/app/painel', '/app/relatorios'],
      itens: [
        {
          path: '/app/alertas', label: 'Alertas',
          descricao: 'Sinais gerados pelas regras de monitoramento',
          iconPath: 'M15 17h5l-1.405-1.405A2.032 2.032 0 0118 14.158V11a6.002 6.002 0 00-4-5.659V5a2 2 0 10-4 0v.341C7.67 6.165 6 8.388 6 11v3.159c0 .538-.214 1.055-.595 1.436L4 17h5m6 0v1a3 3 0 11-6 0v-1m6 0H9',
        },
        {
          path: '/app/investigacao', label: 'Investigação',
          descricao: 'Contratos, fornecedores e vínculos',
          iconPath: 'M9.75 17L9 20l-1 1h8l-1-1-.75-3M3 13h18M5 17h14a2 2 0 002-2V5a2 2 0 00-2-2H5a2 2 0 00-2 2v10a2 2 0 002 2z',
        },
        {
          // Painel de investigação com dados oficiais (antiga tela de exemplo).
          path: '/app/painel', label: 'Painel do caso',
          descricao: 'Grafo e linha do tempo de um caso',
          iconPath: 'M13 10V3L4 14h7v7l9-11h-7z',
        },
        {
          path: '/app/relatorios', label: 'Relatórios',
          descricao: 'Exportação em CSV, XLSX e PDF',
          iconPath: 'M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z',
        },
      ],
    },
    {
      id: 'dados',
      label: 'Dados',
      prefixos: ['/app/explorador', '/app/fontes', '/app/sincronizacoes', '/app/metodos'],
      itens: [
        {
          path: '/app/explorador', label: 'Explorador de dados',
          descricao: 'Séries dos indicadores por localidade',
          iconPath: 'M9 17V7m4 10V11m4 6V9M5 21h14a2 2 0 002-2V5a2 2 0 00-2-2H5a2 2 0 00-2 2v14a2 2 0 002 2z',
        },
        {
          path: '/app/fontes', label: 'Fontes de dados',
          descricao: 'Catálogo e situação de cada integração',
          iconPath: 'M4 7v10c0 2.21 3.582 4 8 4s8-1.79 8-4V7M4 7c0 2.21 3.582 4 8 4s8-1.79 8-4M4 7c0-2.21 3.582-4 8-4s8 1.79 8 4',
        },
        {
          path: '/app/sincronizacoes', label: 'Sincronizações',
          descricao: 'Histórico das execuções de ingestão',
          iconPath: 'M4 4v5h.582m15.356 2A8.001 8.001 0 004.582 9m0 0H9m11 11v-5h-.581m0 0a8.003 8.003 0 01-15.357-2m15.357 2H15',
        },
        {
          path: '/app/metodos', label: 'Métodos',
          descricao: 'Como cada número é calculado',
          iconPath: 'M19.428 15.428a2 2 0 00-1.022-.547l-2.387-.477a6 6 0 00-3.86.517l-.318.158a6 6 0 01-3.86.517L6.05 15.21a2 2 0 00-1.806.547M8 4h8l-1 1v5.172a2 2 0 00.586 1.414l5 5c1.26 1.26.367 3.414-1.415 3.414H4.828c-1.782 0-2.674-2.154-1.414-3.414l5-5A2 2 0 009 10.172V5L8 4z',
        },
      ],
    },
  ];

  /** Grupo que contém a tela atual; "/app" só acende com correspondência exata. */
  grupoAtivo = computed(() => {
    const url = this.url().split(/[?#]/)[0].replace(/\/$/, '');
    return this.grupos.find(g => g.prefixos.some(p =>
      url === p || (p !== '/app' && url.startsWith(p + '/'))))?.id ?? null;
  });

  ngOnInit(): void {
    this.apiService.getDashboardStats().subscribe(stats => {
      this.backendOnline.set(stats !== null);
    });
    this.router.events.pipe(filter(e => e instanceof NavigationEnd)).subscribe(() => this.aberto.set(null));
  }

  alternar(id: string): void {
    this.aberto.update(atual => (atual === id ? null : id));
  }

  @HostListener('document:click', ['$event'])
  fecharFora(evento: MouseEvent): void {
    const menus = this.host.nativeElement.querySelector('.menus');
    if (this.aberto() && menus && !menus.contains(evento.target as Node)) this.aberto.set(null);
  }

  @HostListener('document:keydown.escape')
  fecharEsc(): void {
    this.aberto.set(null);
  }
}
