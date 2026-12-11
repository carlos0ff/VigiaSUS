import { Component, ElementRef, HostListener, OnInit, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { ApiService } from '../../services/api.service';
import { AvisoIrregularidadeComponent } from './aviso-irregularidade';
import { MiniChat } from '../../chat/mini-chat';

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
  /** Rotas que acendem o menu, inclusive telas fora dele. */
  prefixos: string[];
  itens: NavItem[];
}

interface NavLink {
  path: string;
  label: string;
  exact: boolean;
  /** Outras rotas que acendem o link (fichas territoriais e orçamento acendem o Dashboard). */
  prefixos: string[];
}

/**
 * Estrutura das telas internas, no desenho da demo publicada (build-vps/):
 * marca, busca central e situação do backend na primeira linha; links diretos
 * e o menu "Monitoramento e dados" na segunda; conteúdo em largura total.
 */
@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, AvisoIrregularidadeComponent, MiniChat],
  templateUrl: './app-shell.html',
  styleUrl: './app-shell.css',
})
export class AppShellComponent implements OnInit {
  private apiService = inject(ApiService);
  private router = inject(Router);
  private host: ElementRef<HTMLElement> = inject(ElementRef);

  backendOnline = signal<boolean | null>(null);
  /** Menu aberto ("menu") ou nulo. */
  aberto = signal<string | null>(null);
  termo = signal('');

  private url = toSignal(
    this.router.events.pipe(filter(e => e instanceof NavigationEnd), map(() => this.router.url)),
    { initialValue: this.router.url },
  );

  links: NavLink[] = [
    { path: '/app', label: 'Dashboard', exact: true, prefixos: ['/app/mapa', '/app/orcamento'] },
    { path: '/app/dashboard', label: 'Informações por fonte', exact: false, prefixos: [] },
    { path: '/app/alertas', label: 'Alertas', exact: false, prefixos: [] },
    { path: '/app/agente', label: 'VigiaSUS Intelligence', exact: false, prefixos: [] },
    { path: '/app/relatorios', label: 'Relatórios', exact: false, prefixos: [] },
    { path: '/app/fontes', label: 'Fontes de dados', exact: false, prefixos: [] },
  ];

  grupos: NavGrupo[] = [
    {
      id: 'monitoramento',
      label: 'Monitoramento',
      prefixos: ['/app/investigacao', '/app/inteligencia', '/app/painel', '/app/intelligence'],
      itens: [
        {
          path: '/app/intelligence/chat', label: 'Chat com os agentes',
          descricao: 'Pergunte à equipe de IA sobre uma análise',
          iconPath: 'M8 10h8M8 14h5m-9 7 3.6-3H19a2 2 0 0 0 2-2V5a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v11a2 2 0 0 0 1 1.73z',
        },
        {
          path: '/app/investigacao', label: 'Investigação',
          descricao: 'Contratos, fornecedores e vínculos',
          iconPath: 'M9.75 17L9 20l-1 1h8l-1-1-.75-3M3 13h18M5 17h14a2 2 0 002-2V5a2 2 0 00-2-2H5a2 2 0 00-2 2v10a2 2 0 002 2z',
        },
        {
          path: '/app/painel', label: 'Painel do caso',
          descricao: 'Grafo e linha do tempo de um caso',
          iconPath: 'M13 10V3L4 14h7v7l9-11h-7z',
        },
      ],
    },
    {
      id: 'dados',
      label: 'Dados',
      prefixos: ['/app/explorador', '/app/sincronizacoes', '/app/metodos'],
      itens: [
        {
          path: '/app/explorador', label: 'Explorador de dados',
          descricao: 'Séries dos indicadores por localidade',
          iconPath: 'M9 17V7m4 10V11m4 6V9M5 21h14a2 2 0 002-2V5a2 2 0 00-2-2H5a2 2 0 00-2 2v14a2 2 0 002 2z',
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

  /** Busca da barra superior: leva à tela de busca com o termo. */
  buscar(evento: Event): void {
    evento.preventDefault();
    const q = this.termo().trim();
    void this.router.navigate(['/app/search'], { queryParams: q ? { q } : {} });
  }

  private caminho(): string {
    return this.url().split(/[?#]/)[0].replace(/\/$/, '');
  }

  linkAtivo(link: NavLink): boolean {
    const url = this.caminho();
    return url === link.path
      || (link.path !== '/app' && url.startsWith(link.path + '/'))
      || link.prefixos.some(p => url === p || url.startsWith(p + '/'));
  }

  /** Menu que contém a tela atual. */
  grupoAtivo = computed(() => {
    const url = this.caminho();
    return this.grupos.find(g => g.prefixos.some(p => url === p || url.startsWith(p + '/')))?.id ?? null;
  });

  ngOnInit(): void {
    this.apiService.getDashboardStats().subscribe(stats => this.backendOnline.set(stats !== null));
    this.router.events.pipe(filter(e => e instanceof NavigationEnd)).subscribe(() => this.aberto.set(null));
  }

  alternar(id: string): void {
    this.aberto.update(atual => (atual === id ? null : id));
  }

  /** Fecha o menu ao clicar fora da navegação. */
  @HostListener('click', ['$event'])
  fecharFora(evento: MouseEvent): void {
    const menus = this.host.nativeElement.querySelector('.menus');
    if (this.aberto() && menus && !menus.contains(evento.target as Node)) this.aberto.set(null);
  }

  @HostListener('keydown.escape')
  fecharEsc(): void {
    this.aberto.set(null);
  }
}
