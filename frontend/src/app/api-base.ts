import { HttpInterceptorFn } from '@angular/common/http';

/**
 * Caminho base da aplicação (o <base href>): "/" localmente, "/demo/vigiasus/" no VPS.
 * Recuperado do build publicado (build-vps/), onde as rotas /api seguem o base href.
 */
function base(): string {
  if (typeof document === 'undefined') return '/';
  const caminho = new URL(document.baseURI).pathname;
  return caminho.endsWith('/') ? caminho : caminho + '/';
}

/** Prefixa com o base href as URLs absolutas da API ("/api/..."); as demais ficam como estão. */
export function urlApi(url: string, raiz = base()): string {
  if (raiz === '/' || !(url === '/api' || url.startsWith('/api/') || url.startsWith('/api?'))) return url;
  return raiz + url.slice(1);
}

/** Interceptor do HttpClient: toda chamada a /api respeita o base href. */
export const apiBaseInterceptor: HttpInterceptorFn = (req, next) => {
  const url = urlApi(req.url);
  return next(url === req.url ? req : req.clone({ url }));
};
