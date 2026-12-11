# Redesign — Investigação › Contratos (Inteligência Contratual)

Data: 26/11/2026 · Rota: `/app/investigacao/contratos`

## Ponto de partida

A tela publicada em `localhost:4200` vem do build copiado do VPS (`frontend/build-vps/`), sem código-fonte.
O código-fonte da plataforma está no ramo `origin/feat/plataforma-vigisus` (19/11/2026). Ele foi trazido
para `frontend/` neste ramo (`src/`, `package.json`, `package-lock.json`, `proxy.conf.json`, `angular.json`).

O ramo é **anterior** ao build publicado em três pontos, recuperados do JavaScript compilado do build:

- tokens globais (preto, azul institucional `#0014c8`, destaque `#5b6bff`, títulos em Bai Jamjuree) → `src/styles.css`, `src/index.html`;
- barra superior (busca central, links diretos, menu “Monitoramento e dados”) → `components/app-shell/`;
- avisos de novas irregularidades (`/api/monitoramento/alertas/novos`) → `components/app-shell/aviso-irregularidade.ts`.

**Falta no código-fonte:** a tela “VigiaSUS Intelligence” (`/app/agente`, `AgenteComponent` no build). O link
ficou fora do menu até a tela ser recuperada, para não apontar para uma rota inexistente. Outras telas também
podem diferir do build publicado; só a casca e esta tela foram conferidas.

## O que mudou na tela

| Área | Entrega |
|---|---|
| Cabeçalho | Trilha Investigação / Contratos, título, subtítulo, indicador de atualização (abre o painel da coleta nacional), tema claro/escuro, **Atualizar dados**, **Exportar relatório** (contratos do recorte, selecionados, resumo analítico), **Nova investigação** (`/app/inteligencia`). |
| Indicadores | Contratos monitorados, volume contratado, acréscimo sobre o valor inicial, indícios, contratos de alto risco, possível sobrepreço; variação do último mês completo quando há série. Uma linha a partir de 1180 px. |
| Filtros | Busca, período, estado, município (autocomplete), órgão, modalidade, instrumento, nível de risco e avançados (fornecedor, valores, só com indícios). Chips removíveis. Filtros e aba ficam na URL e sobrevivem à troca de aba e ao recarregar. |
| Abas | Visão geral, Contratos, Irregularidades, Análise financeira, Fornecedores, Rede de vínculos (teclado: setas, Home, End). |
| Gráficos | Evolução mensal (cruz de leitura, tooltip, setas), distribuição por risco, fornecedores, modalidade, **mapa por UF no MapLibre com a malha do IBGE** (mesma escala do mapa nacional), categorias de indícios. Clicar filtra o recorte. |
| Tabela | Cabeçalho fixo, ordenação no servidor, colunas redimensionáveis (mouse e teclado) e personalizáveis (salvas no navegador), seleção múltipla, densidade compacta/confortável, destaque de risco elevado+, menu de ações por linha, tooltips, paginação; vira cartões abaixo de 768 px. |
| Painel lateral | Risco (medidor e fórmula), resumo, fornecedor, valores, indícios com diligência, evidências (SHA-256 e consulta original), linha do tempo, análises públicas da equipe de IA para o contrato, documentos; foco preso no diálogo, Esc fecha. |
| Estados | Esqueletos, erro com nova tentativa, vazio com ação, resumo “calculando” e “desatualizado”. |

### O que não existe na fonte e como foi tratado

- **Valor pago**: o PNCP não publica pagamentos. A coluna e o indicador usam o **valor inicial** e o **acréscimo** (global − inicial), com aviso na tela.
- **Risk Score**: não há pontuação na fonte. É calculada a partir dos alertas vinculados ao contrato:
  confiança alta 45, moderada 30, baixa 15, +10 por categoria distinta além da primeira, limitada a 100;
  níveis baixo (1–24), moderado (25–49), elevado (50–69), alto (70–89), crítico (90–100). Indica prioridade de análise, não irregularidade.
  Mesma fórmula em `intelligence/nacional.py` e `frontend/src/app/pages/contratos/risco.ts` (testes nos dois lados).
- **Sobrepreço**: soma do valor estimado dos alertas de preço e pagamento (`PRECO_*`, `PAGO_ACIMA_*`, `PAGAMENTO_ACIMA_MEDICAO`); “—” quando não há.

## Backend (`intelligence/nacional.py`)

Endpoints existentes preservados; mudanças aditivas:

- `GET /nacional/contratos`: contagem “com alertas” e filtro `alertas` partem da tabela pequena `contrato_alerta` (`json_each` + chave primária) em vez de `EXISTS` sobre o acervo. No acervo local (5,1 mi de contratos): consulta padrão **57 s → 0,7 s**; “com alertas” **16 s → 0,14 s**. Novos parâmetros opcionais `situacao` e `risco`, novas ordens `vigencia`, `situacao`, `risco`; cada item traz `risco: {pontuacao, nivel}`.
- `GET /nacional/resumo` (novo): agregados do recorte (totais, série mensal, modalidade, instrumento, UF, 10 maiores fornecedores, risco, indícios). Calculado em segundo plano e guardado na tabela `controle` por recorte e versão dos dados; responde `{"estado":"calculando"}` até ficar pronto e devolve o último resumo como `desatualizado` enquanto recalcula (no máximo a cada 30 min durante a coleta).

Limite conhecido: recortes filtrados por UF grande ainda levam 20–30 s na lista, pela soma de valores do recorte (comportamento anterior). Um índice cobrindo `(uf, dia, valor)` resolveria, mas exige migração de um banco de 3,6 GB.

## Outras correções

- `frontend/proxy.conf.json`: `"/api/intelligence/**"` não funciona no servidor de desenvolvimento (Vite); trocado por `"/api/intelligence"`.

## Validação

- Testes: frontend 90/90 (85 existentes + 5 de `risco.spec.ts`); intelligence 59/59 no ambiente do serviço (no host, dois testes de PDF falham por falta do pacote `fpdf`, sem relação com a mudança).
- Visual (dados reais, `ng serve` na porta 4300 com um intelligence de teste na 8092): 1920, 1440, 1280, 768 e 390 px; tema escuro e claro; painel lateral; mapa.

## Publicação em `localhost:4200` (feita)

A 4200 passou a ser construída a partir do código-fonte: em `docker-compose.estado-vps.yml`, o serviço
`frontend` usa `build: ./frontend` (antes `./frontend/build-vps`). O build copiado do VPS continua em
`frontend/build-vps/`, só como referência. O `intelligence` foi reconstruído com `/nacional/resumo`.

Para que a 4200 não perdesse nada do que o build do VPS tinha, foram recuperados do JavaScript compilado:

- **VigiaSUS Intelligence** (`/app/agente`, `pages/agente/`): estado do agente, atividade ao vivo (SSE), indicadores, cobertura, integrações e ciclos;
- **interceptor de base href** (`api-base.ts`): as chamadas a `/api` seguem o `<base href>` (a demo do VPS roda em `/demo/vigiasus/`);
- **cores da identidade** em todas as telas: `#60a5fa`/`#3b82f6` → `#5b6bff`, cinzas “stone” → neutros, `#0f0e0d` → preto.
  A escala do mapa ganhou uma rampa índigo de cinco tons (no build do VPS três classes tinham a mesma cor).

O painel “Investigação com a equipe de agentes de IA”, que o nginx injetava logo abaixo do cabeçalho, agora abre pelo botão
**Agentes de IA** da própria tela (mesmo painel e investigação); o script injetado (`intelligence/static/agentes-widget.js`)
não o duplica quando a tela redesenhada está presente.

Para voltar ao build do VPS: `build: ./frontend/build-vps` no compose e `docker compose -f docker-compose.estado-vps.yml up -d --build frontend`.
