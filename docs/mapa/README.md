# Mapa nacional

Mapa interativo do Brasil com os 5.570 municípios da malha oficial do IBGE e
camadas de dados por município. Rota `/app`, a tela inicial; o endereço antigo
`/app/mapa` redireciona para ela.

## Decisões

**Malha oficial, sem mapa de fundo de terceiros.** A geometria vem da API de
malhas do IBGE (qualidade mínima, 3,6 MB; 586 KB comprimida) e é desenhada sobre
fundo escuro com MapLibre GL, em WebGL. O backend baixa a malha uma vez e a
guarda em disco e em memória.

**A cor usa a taxa, não a contagem.** Pintar hospitais em número absoluto
destacaria só as capitais. Sempre que o indicador admite, a cor é por 100 mil
habitantes (ou por habitante, nos valores monetários).

**UF não é média de municípios.** A taxa do estado soma numerador e denominador
dos municípios e divide uma vez; a média das taxas daria a um município de 800
habitantes o peso da capital.

**Quantis com o zero separado.** Valores de saúde e renda por município são
muito assimétricos; com intervalos iguais, quase o país inteiro cairia numa cor.
O zero vira classe própria: "nenhum CAPS" não é "pouco CAPS". Sem dado no
período tem cor distinta de qualquer classe.

**Camada sem fonte aparece desabilitada, com o motivo.** Transferências do FNS,
contratos, fornecedores e sanções estão listados, com o status real da fonte no
catálogo. Nenhum é preenchido com valor ilustrativo.

## Navegação

Brasil → Região → Estado → Município. Em escala nacional, o clique leva ao
estado; dentro dele, abre o painel do município. Há trilha de navegação, botões
de região, busca por nome ou código IBGE (sem acento), dica ao passar o mouse e
siglas das UFs com o valor da camada ativa.

## Camadas

| Categoria | Camadas | Fonte |
|-----------|---------|-------|
| Unidades de saúde | UBS, hospitais, UPA, CAPS, policlínicas, unidades móveis | CNES |
| Financeiro | Despesa em saúde empenhada, liquidada e paga | SICONFI |
| Economia | PIB, VAB da administração pública | IBGE |
| Território | População estimada | IBGE |
| Indisponíveis | Transferências fundo a fundo, contratos, fornecedores, sanções | — |

## API

| Rota | Descrição |
|------|-----------|
| `GET /api/mapa/malha/{municipios\|ufs}` | GeoJSON oficial, com `ETag` e revalidação a cada hora |
| `GET /api/mapa/camadas` | Camadas disponíveis e planejadas, com procedência |
| `GET /api/mapa/camadas/{codigo}` | Valores por município e por UF |
| `GET /api/mapa/municipios/{codigo}` | Painel do município |
| `GET /api/mapa/resumo` | Totais nacionais para os cards |

## Bugs encontrados testando no navegador

1. A malha vinha em **SVG**: o formato escrito como `%2B` no modelo de URI era
   codificado de novo, e o IBGE devolvia o formato padrão com status 200. O
   serviço agora valida que recebeu GeoJSON antes de guardar em cache, inclusive
   o que já está em disco.
2. O navegador guardou o SVG por **um dia** (`max-age`). Trocado por `ETag` com
   revalidação horária, e o endereço do frontend foi versionado.
3. O container do mapa ficava com **altura zero**: o CSS do MapLibre aplica
   `position: relative`, anulando a classe `absolute` do Tailwind.

## Testes

`escala.spec.ts` (classes, zero separado, quantis, formatação, busca sem
acento, caixa de multipolígono) e `MalhaGeograficaTest` (recusa de SVG e de JSON
que não é coleção de feições). O componente do mapa em si não é testado em
jsdom, que não roda WebGL — foi verificado no navegador.
