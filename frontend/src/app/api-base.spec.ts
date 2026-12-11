import { urlApi } from './api-base';

describe('urlApi', () => {
  it('mantém as URLs na raiz', () => {
    expect(urlApi('/api/agente/painel', '/')).toBe('/api/agente/painel');
  });
  it('prefixa /api com o base href da demo', () => {
    expect(urlApi('/api/agente/painel', '/demo/vigiasus/')).toBe('/demo/vigiasus/api/agente/painel');
    expect(urlApi('/api?x=1', '/demo/vigiasus/')).toBe('/demo/vigiasus/api?x=1');
  });
  it('não mexe em outras URLs', () => {
    expect(urlApi('/apis/x', '/demo/vigiasus/')).toBe('/apis/x');
    expect(urlApi('https://pncp.gov.br/api/x', '/demo/vigiasus/')).toBe('https://pncp.gov.br/api/x');
  });
});
