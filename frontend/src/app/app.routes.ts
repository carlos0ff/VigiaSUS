import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: '',
    loadComponent: () =>
      import('./pages/landing/landing').then(m => m.LandingComponent)
  },
  {
    path: 'app',
    loadComponent: () =>
      import('./components/app-shell/app-shell').then(m => m.AppShellComponent),
    children: [
      { path: '', redirectTo: 'dashboard', pathMatch: 'full' },
      {
        path: 'dashboard',
        loadComponent: () =>
          import('./pages/dashboard/dashboard').then(m => m.DashboardComponent)
      },
      {
        path: 'search',
        loadComponent: () =>
          import('./pages/search/search').then(m => m.SearchComponent)
      },
      {
        path: 'mapa',
        loadComponent: () =>
          import('./pages/mapa/mapa').then(m => m.MapaComponent)
      },
      {
        path: 'orcamento/:codigo',
        loadComponent: () =>
          import('./pages/orcamento/orcamento').then(m => m.OrcamentoComponent)
      },
      {
        path: 'relatorios',
        loadComponent: () =>
          import('./pages/relatorios/relatorios').then(m => m.RelatoriosComponent)
      },
      {
        path: 'alertas',
        loadComponent: () =>
          import('./pages/alertas/alertas').then(m => m.AlertasComponent)
      },
      {
        path: 'sincronizacoes',
        loadComponent: () =>
          import('./pages/sincronizacoes/sincronizacoes').then(m => m.SincronizacoesComponent)
      },
      {
        path: 'explorador',
        loadComponent: () =>
          import('./pages/explorador/explorador').then(m => m.ExploradorComponent)
      },
      {
        path: 'fontes',
        loadComponent: () =>
          import('./pages/fontes/fontes').then(m => m.FontesComponent)
      },
      {
        path: 'analysis/:id',
        loadComponent: () =>
          import('./pages/analysis/analysis').then(m => m.AnalysisComponent)
      }
    ]
  },
  { path: '**', redirectTo: '' }
];
