import { Routes } from '@angular/router';

/**
 * Telas com dados fictícios, separadas das telas que leem o backend.
 *
 * É a versão de exemplo da investigação (Hospital Regional Exemplo). A
 * investigação com dados oficiais fica em /app/investigacao e não depende
 * destas rotas.
 */
export const EXEMPLOS_ROUTES: Routes = [
  {
    path: '',
    loadComponent: () => import('./exemplos-layout').then(m => m.ExemplosLayoutComponent),
    children: [
      { path: '', redirectTo: 'investigacao', pathMatch: 'full' },
      {
        path: 'investigacao',
        loadComponent: () => import('./investigacao/investigacao').then(m => m.ExemploInvestigacaoComponent),
      },
      {
        path: 'linha-do-tempo',
        loadComponent: () => import('./linha-do-tempo/linha-do-tempo').then(m => m.ExemploLinhaDoTempoComponent),
      },
    ],
  },
];
