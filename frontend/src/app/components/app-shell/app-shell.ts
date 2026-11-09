import { Component, signal, inject, OnInit } from '@angular/core';
import { RouterOutlet, RouterLink, RouterLinkActive } from '@angular/router';
import { ApiService } from '../../services/api.service';

interface NavItem {
  path: string;
  label: string;
  iconPath: string;
  exact?: boolean;
}

/**
 * Estrutura das telas internas: barra superior com a navegação e o conteúdo
 * em largura total.
 *
 * A navegação fica no topo, e não numa barra lateral, para que o mapa
 * nacional e as tabelas largas aproveitem a largura da tela inteira.
 */
@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app-shell.html'
})
export class AppShellComponent implements OnInit {
  private apiService = inject(ApiService);

  backendOnline = signal<boolean | null>(null);

  navItems: NavItem[] = [
    {
      path: '/app/dashboard',
      label: 'Dashboard',
      exact: true,
      iconPath: 'M3 12l2-2m0 0l7-7 7 7M5 10v10a1 1 0 001 1h3m10-11l2 2m-2-2v10a1 1 0 01-1 1h-3m-6 0a1 1 0 001-1v-4a1 1 0 011-1h2a1 1 0 011 1v4a1 1 0 001 1m-6 0h6',
    },
    {
      path: '/app/mapa',
      label: 'Mapa nacional',
      iconPath: 'M9 20l-5.447-2.724A1 1 0 013 16.382V5.618a1 1 0 011.447-.894L9 7m0 13l6-3m-6 3V7m6 10l4.553 2.276A1 1 0 0021 18.382V7.618a1 1 0 00-.553-.894L15 4m0 13V4m0 0L9 7',
    },
    {
      path: '/app/search',
      label: 'Busca',
      iconPath: 'M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z',
    },
    {
      path: '/app/alertas',
      label: 'Monitoramento',
      iconPath: 'M15 17h5l-1.405-1.405A2.032 2.032 0 0118 14.158V11a6.002 6.002 0 00-4-5.659V5a2 2 0 10-4 0v.341C7.67 6.165 6 8.388 6 11v3.159c0 .538-.214 1.055-.595 1.436L4 17h5m6 0v1a3 3 0 11-6 0v-1m6 0H9',
    },
    {
      path: '/app/explorador',
      label: 'Explorador de dados',
      iconPath: 'M9 17V7m4 10V11m4 6V9M5 21h14a2 2 0 002-2V5a2 2 0 00-2-2H5a2 2 0 00-2 2v14a2 2 0 002 2z',
    },
    {
      path: '/app/relatorios',
      label: 'Relatórios',
      iconPath: 'M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z',
    },
    {
      path: '/app/sincronizacoes',
      label: 'Sincronizações',
      iconPath: 'M4 4v5h.582m15.356 2A8.001 8.001 0 004.582 9m0 0H9m11 11v-5h-.581m0 0a8.003 8.003 0 01-15.357-2m15.357 2H15',
    },
    {
      path: '/app/fontes',
      label: 'Fontes de dados',
      iconPath: 'M4 7v10c0 2.21 3.582 4 8 4s8-1.79 8-4V7M4 7c0 2.21 3.582 4 8 4s8-1.79 8-4M4 7c0-2.21 3.582-4 8-4s8 1.79 8 4',
    },
  ];


  ngOnInit(): void {
    this.apiService.getDashboardStats().subscribe(stats => {
      this.backendOnline.set(stats !== null);
    });
  }

}
