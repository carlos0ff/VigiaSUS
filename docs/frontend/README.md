# Frontend — Angular 21

**Localização:** `frontend/`  
**Framework:** Angular 21.2.0  
**Node.js:** 22+  
**Porta dev:** `4200`

---

## Estrutura de Arquivos

```
frontend/src/
├── main.ts                       ← bootstrap da aplicação standalone
├── app/
│   ├── app.config.ts             ← provideRouter, provideHttpClient
│   ├── app.routes.ts             ← definição de rotas
│   ├── components/
│   │   ├── app-shell/
│   │   │   └── app-shell.ts      ← layout: navbar + sidebar
│   │   ├── landing/
│   │   │   └── landing.ts        ← página inicial animada
│   │   ├── dashboard/
│   │   │   └── dashboard.ts      ← KPIs e resumo geral
│   │   ├── search/
│   │   │   └── search.ts         ← busca de entidades
│   │   └── analysis/
│   │       └── analysis.ts       ← análise detalhada de estabelecimento
│   ├── services/
│   │   ├── api.service.ts        ← backend VigiaSUS
│   │   ├── cnes.service.ts       ← DATASUS CNES direto
│   │   └── bnafar.service.ts     ← DATASUS BNAFAR direto
│   └── models/
│       ├── api.models.ts         ← tipos do backend VigiaSUS
│       ├── cnes.models.ts        ← tipos CNES + helpers
│       └── bnafar.models.ts      ← tipos BNAFAR
├── environments/
│   ├── environment.ts            ← dev
│   └── environment.prod.ts       ← produção
└── styles.css                    ← tema global + Tailwind
```

---

## Roteamento

```typescript
// app.routes.ts
[
  { path: '',        component: LandingComponent },
  { path: 'app',    component: AppShellComponent, children: [
    { path: 'dashboard',       component: DashboardComponent },
    { path: 'search',          component: SearchComponent },
    { path: 'analysis/:id',    component: AnalysisComponent },
  ]},
  { path: '**', redirectTo: '' }
]
```

Todas as rotas usam **lazy loading** via `loadComponent()`. O parâmetro `:id` é injetado como `@Input()` via `withComponentInputBinding()`.

---

## Componentes

### `AppShellComponent`

Layout principal com navbar e sidebar. Presente em todas as rotas `/app/*`.

**Responsabilidades:**
- Toggle da sidebar (signal `sidebarOpen`)
- Health check do backend via `/api/dashboard/stats`
- Links de navegação: Dashboard, Busca
- Quick links de entidades: Estabelecimentos, Profissionais, Medicamentos, Transferências, Epidemiologia

### `LandingComponent`

Página inicial com visualização animada em canvas.

**Elementos:**
- Canvas HTML5 com 55 nós animados (hospital, ubs, médico, laboratório, comprimido, gráfico)
- Conectividade visual entre nós (grafo animado)
- Estatísticas estáticas: R$ 244bi de orçamento, R$ 20bi+ desviados, 4.318 casos investigados, 338k+ estabelecimentos
- Cards de funcionalidades e fontes de dados

### `DashboardComponent`

KPIs em tempo real do banco local.

**Dados consumidos:** `GET /api/dashboard/stats`

```typescript
interface DashboardStats {
  totalEstabelecimentos: number;
  totalAlertas: number;
  alertasAlto: number;
  alertasMedio: number;
  alertasBaixo: number;
  estabelecimentosComAlerta: number;
}
```

**Seções:**
- Cards de KPI (alertas por severidade)
- Cards de entidades (Hospitais, UBS, Médicos, Laboratórios, Medicamentos, Agravos)
- Itens recentes (mock — 5 registros de exemplo)
- Alertas de corrupção (mock — 5 alertas com valor estimado)
- Estatísticas nacionais

### `SearchComponent`

Busca de entidades com filtro por tipo.

**Filtros de tipo:**
`todos | hospital | ubs | upa | laboratorio | medico | medicamento | agravo`

**Funcionalidades:**
- Detecção automática de código CNES (padrão 5–7 dígitos) → redireciona para `/app/analysis/{id}`
- Query params reativos (`?q=...&tipo=...`)
- Resultados filtrados client-side (dados mock — 12 registros de exemplo)
- Badges coloridos por tipo de entidade

### `AnalysisComponent`

Análise completa de um estabelecimento de saúde.

**Input:** `id` (código CNES, vindo da rota `/app/analysis/:id`)

**Estratégia de dados (fallback em cascata):**
```
1. Backend VigiaSUS (GET /api/estabelecimentos/{cnes})
   └── Se indisponível:
2. DATASUS direto (via CnesService + BnafarService)
   └── Se indisponível:
3. Dados mock para demonstração
```

**5 abas:**

| Aba | Conteúdo |
|-----|----------|
| **Grafo** | Visualização Cytoscape.js do estabelecimento e relacionamentos |
| **Info** | Dados cadastrais CNES: endereço, tipo, gestão, CNPJ |
| **Investimentos** | Despesas federais por ano (2020–2024) com orçado/executado/desviado |
| **Desvios** | Alertas detectados com severidade e valor estimado |
| **Internações** | Registros SIH-SUS (placeholder para integração futura) |

**Grafo Cytoscape.js:**

Nós gerados dinamicamente a partir dos dados do estabelecimento:

| Tipo de Nó | Cor | Representação |
|-----------|-----|---------------|
| `center` | Verde | Estabelecimento analisado |
| `info` | Azul | Estado, tipo de gestão, tipo de unidade |
| `medicine` | Ciano | Programas de saúde com medicamentos |
| `suspicious` | Laranja | Empresas intermediárias suspeitas |
| `money` | Vermelho | Entidades offshore / lavagem |

Arestas:
- **Verde sólido** — relacionamento normal
- **Laranja tracejado** — relação suspeita
- **Vermelho pontilhado** — fluxo de dinheiro irregular

---

## Serviços

### `ApiService`

Consome o backend VigiaSUS.

```typescript
getAnalise(codigoCnes: string): Observable<AnaliseBackend | null>
// GET /api/estabelecimentos/{codigoCnes}

getDashboardStats(): Observable<DashboardStats | null>
// GET /api/dashboard/stats
```

Erros retornam `of(null)` via `catchError` — nunca quebram o fluxo.

### `CnesService`

Consome DATASUS diretamente (fallback do backend).

```typescript
buscarEstabelecimento(cnesCode: string): Observable<CnesEstabelecimento | null>
// GET /api-gov/cnes/estabelecimentos/{cnesCode}
```

### `BnafarService`

Consome inventário BNAFAR diretamente.

```typescript
buscarEstoque(cnesCode: string, limit?: number): Observable<BnafarItem[]>
// GET /api-gov/daf/estoque-medicamentos-bnafar-horus?codigoCnes={cnesCode}
```

Desempacota o wrapper `BnafarResponse.parametros` antes de retornar.

---

## Modelos (TypeScript)

### `api.models.ts`

```typescript
interface AlertaBackend {
  id: number;
  severidade: 'alto' | 'medio' | 'baixo';
  titulo: string;
  detalhe: string;
  valor: string;
}

interface DespesaDto {
  ano: number;
  mes: number;
  tipoDocumento: string;
  valorPago: number;
  funcao: string;
  orgao: string;
}

interface TcuDto {
  status: 'limpo' | 'sancionado' | 'indisponivel';
  sancionado: boolean;
  totalOcorrencias: number;
}

interface AnaliseBackend {
  cnes: string;
  estoque: BnafarItem[];
  alertas: AlertaBackend[];
  despesas: DespesaDto[];
  tcu: TcuDto;
  fonte: 'live' | 'cache';
  sincronizado: string;
}

interface DashboardStats {
  totalEstabelecimentos: number;
  totalAlertas: number;
  alertasAlto: number;
  alertasMedio: number;
  alertasBaixo: number;
  estabelecimentosComAlerta: number;
}
```

### `cnes.models.ts`

```typescript
interface CnesEstabelecimento {
  codigo_cnes: string;
  nome_fantasia: string;
  nome_razao_social: string;
  numero_cnpj: string;
  tipo_gestao: string;
  codigo_tipo_unidade: number;
  codigo_uf: number;
  codigo_municipio: number;
  endereco: string;
  telefone: string;
  atendimento_sus: string;
  natureza_juridica: string;
  data_atualizacao_cnes: string;
  // + outros campos CNES
}

// Helpers
function ufFromCode(code: number): string  // 35 → "SP"
function tipoUnidade(code: number): string // 05 → "Hospital Geral"
```

### `bnafar.models.ts`

```typescript
interface BnafarItem {
  codigo_cnes: string;
  codigo_catmat: string;
  descricao_produto: string;
  quantidade_estoque: number;
  sigla_programa_saude: string;
  descricao_programa_saude: string;
  sigla_sistema_origem: string;
  data_posicao_estoque: string;
  data_validade: string;
  // + outros campos
}
```

---

## Estilo e Tema

**Tema escuro** com acento verde (`#4ade80`).

### Variáveis CSS globais (`styles.css`)

```css
:root {
  --bg: #0d100e;         /* fundo principal */
  --surface: #141a17;    /* cards/painéis */
  --border: #1e2a24;     /* bordas */
  --text: #e8f5e9;       /* texto principal */
  --text-muted: #6b7e72; /* texto secundário */
  --accent: #4ade80;     /* verde primário */
  --accent-dim: #22543d; /* verde escurecido */
  --danger: #f87171;     /* alertas críticos */
  --warning: #fbbf24;    /* alertas médios */
}
```

**Fontes:**
- UI: `Inter` (Google Fonts)
- Código: `JetBrains Mono`

**Animações:**
```css
@keyframes fadeUp   { from { opacity: 0; transform: translateY(16px) } }
@keyframes fadeIn   { from { opacity: 0 } }
```

**Tailwind CSS 4.x** via `@import 'tailwindcss'` — sem arquivo de configuração separado.

---

## Configuração de Proxy (dev)

`proxy.conf.json`:

```json
{
  "/api-gov/": {
    "target": "https://apidadosabertos.saude.gov.br",
    "changeOrigin": true,
    "pathRewrite": { "^/api-gov": "" }
  },
  "/api/": {
    "target": "http://localhost:8080",
    "changeOrigin": true
  }
}
```

Em produção, o Nginx assume esse papel (ver [Infraestrutura](../infrastructure/README.md)).

---

## Dependências Principais

| Pacote | Versão | Uso |
|--------|--------|-----|
| `@angular/core` | 21.2.0 | Framework base |
| `@angular/router` | 21.2.0 | SPA routing |
| `@angular/forms` | 21.2.0 | Formulários reativos |
| `rxjs` | 7.8.0 | Streams assíncronos |
| `cytoscape` | 3.33.1 | Visualização de grafo |
| `tailwindcss` | 4.1.12 | Utilitários CSS |
| `typescript` | 5.9.2 | Tipagem estática |

---

## Scripts npm

| Comando | Descrição |
|---------|-----------|
| `npm start` | Servidor dev em `localhost:4200` com proxy |
| `npm run build` | Build de produção em `dist/frontend/browser/` |
| `npm run watch` | Build incremental (dev) |
| `npm test` | Testes com Vitest + jsdom |
