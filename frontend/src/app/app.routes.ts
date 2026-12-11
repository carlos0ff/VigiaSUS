import { inject } from '@angular/core';
import { RedirectCommand, Router, Routes, RedirectFunction } from '@angular/router';
import { rotaInvestigacao } from './pages/inteligencia/pesquisa-caso';

const contratos = () => import('./pages/contratos/contratos').then(m => m.ContratosComponent);

const investigar = () => import('./pages/inteligencia/inteligencia').then(m => m.InteligenciaComponent);
const territorio = () => import('./pages/mapa/territorio').then(m => m.TerritorioComponent);
function legado(destino: string, campos: string[] = []): RedirectFunction {
  return ({params, queryParams, fragment}) => inject(Router).createUrlTree(
    [destino, ...campos.map(c => params[c])], {queryParams, fragment: fragment ?? undefined});
}

export const routes: Routes = [
  {
    path: '', pathMatch: 'full', redirectTo: '/app'
  },
  {
    path: 'app',
    loadComponent: () =>
      import('./components/app-shell/app-shell').then(m => m.AppShellComponent),
    children: [
      { path: 'investigacao/contratos', loadComponent: contratos },
      { path: 'investigacao/contratos/registro/:fonte/:id', loadComponent: contratos },
      { path: 'investigacao/contratos/:cnpj/:ano/:sequencial', loadComponent: contratos },
      { path: 'investigacao/linha-do-tempo', loadComponent: investigar, data: { vista: 'tempo' } },
      { path: 'investigacao', loadComponent: investigar, data: { vista: 'grafo' },
        runGuardsAndResolvers: 'paramsOrQueryParamsChange',
        canActivate: [route => route.queryParamMap.has('caso') || new RedirectCommand(
          inject(Router).createUrlTree(['/app/investigacao/contratos'], {queryParams:route.queryParams}), {replaceUrl:true})] },
      { path: 'mapa/municipios/:codigo', loadComponent: territorio, data: {municipal: true} },
      { path: 'mapa/estados/:codigo', loadComponent: territorio, data: {municipal: false} },
      { path: 'orcamento/:codigo', loadComponent: () => import('./pages/orcamento/orcamento').then(m => m.OrcamentoComponent) },
      // O mapa nacional é a tela inicial, em /app; o endereço antigo continua valendo.
      { path: 'mapa', pathMatch: 'full', redirectTo: legado('/app') },
      { path: 'contratos', pathMatch:'full', redirectTo: legado('/app/investigacao/contratos') },
      { path: 'contratos/registro/:fonte/:id', redirectTo: legado('/app/investigacao/contratos/registro', ['fonte','id']) },
      { path: 'contratos/:cnpj/:ano/:sequencial', redirectTo: legado('/app/investigacao/contratos', ['cnpj','ano','sequencial']) },
      {
        // Painel de investigação com dados oficiais, no desenho da antiga tela de exemplo.
        path: 'painel',
        loadComponent: () => import('./pages/painel-caso/painel-caso-layout').then(m => m.PainelCasoLayoutComponent),
        children: [
          { path: '', loadComponent: () => import('./pages/painel-caso/painel-caso-grafo').then(m => m.PainelCasoGrafoComponent) },
          { path: 'linha-do-tempo', loadComponent: () => import('./pages/painel-caso/painel-caso-tempo').then(m => m.PainelCasoTempoComponent) },
        ],
      },
      // A tela de exemplo virou o painel com dados reais; links antigos continuam funcionando.
      { path: 'exemplos', pathMatch: 'full', redirectTo: legado('/app/painel') },
      { path: 'exemplos/investigacao', redirectTo: legado('/app/painel') },
      { path: 'exemplos/linha-do-tempo', redirectTo: legado('/app/painel/linha-do-tempo') },
      {
        path: '',
        pathMatch: 'full',
        loadComponent: () =>
          import('./pages/mapa/mapa').then(m => m.MapaComponent)
      },
      {
        path: 'inteligencia',
        runGuardsAndResolvers: 'paramsOrQueryParamsChange',
        canActivate: [(route) => {
          const caso = route.queryParamMap.get('caso');
          if (!caso) return true;
          const destino = inject(Router).createUrlTree([rotaInvestigacao], { queryParams: { caso } });
          return new RedirectCommand(destino, { replaceUrl: true });
        }],
        loadComponent: () =>
          import('./pages/inteligencia/inteligencia').then(m => m.InteligenciaComponent)
      },
      {
        // Chat com a equipe de agentes de IA em tela cheia; o mini chat usa o mesmo estado.
        path: 'intelligence/chat',
        loadComponent: () => import('./chat/chat-tela-cheia').then(m => m.ChatTelaCheia)
      },
      {
        // VigiaSUS Intelligence: agente autônomo de coleta e monitoramento (recuperado do build publicado).
        path: 'agente',
        loadComponent: () => import('./pages/agente/agente').then(m => m.AgenteComponent)
      },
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
        path: 'metodos',
        loadComponent: () =>
          import('./pages/metodos/metodos').then(m => m.MetodosComponent)
      },
      {
        path: 'analysis/:id',
        loadComponent: () =>
          import('./pages/analysis/analysis').then(m => m.AnalysisComponent)
      }
    ]
  },
  // Direto para /app: redirecionar para '' não encadeia com o redirecionamento
  // da raiz, e o endereço desconhecido terminava numa página em branco.
  { path: '**', redirectTo: '/app' }
];
