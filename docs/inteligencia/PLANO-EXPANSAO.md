# Expansão da inteligência investigativa — plano de implementação

Fase 1 do pedido "Expansão da plataforma de inteligência anticorrupção". Este
documento registra o que já existe, o que falta e como cada fase será feita.
Nada aqui foi implementado ainda.

## 1. O que já existe (auditoria de 16/11/2026)

A "Ferramenta Anticorrupção" é o serviço `intelligence/` do VigiaSUS mais as
telas Angular `/app/inteligencia` e `/app/contratos`. O backend Spring continua
responsável pelos dados territoriais agregados (CNES, SICONFI, IBGE, mapa,
monitoramento).

| Peça | Situação |
|---|---|
| Serviço `intelligence/` | Python (WSGI + gunicorn), container `vigiasus-intelligence-1` no ar, 8 testes passando |
| Armazenamento | SQLite em volume próprio, conteúdo cifrado (AES-GCM), versões de caso, evidências por hash, cache, auditoria |
| Acesso | Perfis leitor, analista e revisor por equipe; cookie de sessão; escrita exige `X-Requested-With`; conflito de versão devolve 409 |
| Consulta pública | `/api/intelligence/public` — `sources`, `analyze`, `cases`, `dashboard` |
| Retenção | `INTELLIGENCE_RETENTION_DAYS` (365) |
| Motor de análise | `analysis.py` com 20 regras, todas classificadas como "indício" com diligência sugerida |
| Telas | grafo, linha do tempo, insights, ficha de contrato |

### Conectores existentes

| Conector | Fonte | Credencial | Testado hoje |
|---|---|---|---|
| `pncp` | Contratos do PNCP por órgão e período | não | HTTP 200 |
| `transparencia` | Contratos do Portal da Transparência | `TRANSPARENCIA_API_KEY` | **chave não configurada** (401 sem chave) |
| `datajud` | Processos por tribunal e número CNJ | `DATAJUD_API_KEY` | **chave não configurada** (401 sem chave) |
| `tcu` | Certidões por CNPJ | não | HTTP 200 |
| `cgu-auditorias` | Auditorias da CGU (CSV) | não | — |
| `receita-cnpj` | Arquivos de CNPJ da Receita, por partição | não | HTTP 200 |
| `siconfi` | DCA, função saúde | não | — |
| `transferegov`, `obrasgov`, `ibge-distritos` | Transferências, obras, distritos | não | — |

### Regras já existentes x indicadores pedidos

| Indicador pedido | Regra atual |
|---|---|
| 1. Empresa sancionada contratando | **falta** (não há fonte de sanções) |
| 2. Sócios compartilhados entre concorrentes | parcial: `VINCULO_*` depende de vínculo informado pelo analista |
| 3. Alteração societária próxima da licitação | parcial: `CONSTITUICAO_RECENTE` |
| 4. Concentração em um fornecedor | `CONCENTRACAO` |
| 5. Valores atípicos | `PRECO_ATIPICO`, `PRECO_ACIMA_REFERENCIA` |
| 6. Empresa recém-criada com contrato relevante | `EMPRESA_RECENTE` |
| 7. Agente público e fornecedor | `POSSIVEL_CONFLITO` (com vínculo informado) |
| 8. Participações cruzadas | **falta** cruzamento automático |
| 9. Reincidência em irregularidade comprovada | **falta** |
| 10. Divergência cadastral | `DIVERGENCIA_BENEFICIARIO`, `CONCILIACAO_DIVERGENTE` |
| 11. Fracionamento | `POSSIVEL_FRACIONAMENTO` |
| 12. Conflito de interesses | `POSSIVEL_CONFLITO` |

O que falta de fato: **fonte de sanções**, **fonte de PEP**, **quadro societário
indexado** (para achar sócios em comum sem o analista informar), **resolução de
identidade**, **níveis de risco em cinco graus**, **dossiê em PDF** e
**finalidade/base legal por consulta**.

## 2. Fontes: o que é aberto, o que exige credencial, o que fica de fora

| Fonte | Acesso | Uso no plano |
|---|---|---|
| CEIS, CNEP, CEPIM, acordos de leniência | Arquivos CSV abertos no Portal da Transparência (download sem chave, HTTP 200) | Fase 2 — importação diária |
| PEP (`AAAAMM_Dirigentes.csv`) | Arquivo aberto no Portal da Transparência | Fase 2 — importação periódica |
| Quadro societário (QSA) | Arquivos abertos da Receita; CPF de sócio vem **mascarado** | Fase 3 — índice de sócios e empresas |
| PNCP | API aberta | já integrado; Fase 6 amplia filtros |
| DataJud | Chave pública do CNJ, configurada no servidor | Fase 4 — falta configurar `DATAJUD_API_KEY` |
| Portal da Transparência API | Cadastro gratuito de chave | Fase 6 — falta `TRANSPARENCIA_API_KEY` |
| TCU, CGU auditorias, Diários oficiais | Abertos | já integrado / Fase 6 |
| **API Brasil** | Serviço privado e pago; o site respondeu 429 e não pude ler a documentação | **fora até haver contrato** — ver seção 5 |

## 3. Fases

### Fase 2 — Provedores e fontes de sanção e PEP
**Concluída em 16/11/2026.** Importação automática a cada 20 h dentro do container;
na primeira carga entraram 23.642 registros do CEIS, 1.847 do CNEP, 3.515 do CEPIM,
152 de acordos de leniência e 133.875 da lista de PEP. Rotas:
`GET /public/providers`, `GET /public/registros`, `GET /public/sancoes?cnpj=|nome=`
(só empresas), e, autenticadas (analista ou revisor), `GET /sancoes?cpf=|cnpj=|nome=`,
`GET /pep?nome=&cpf=` e `POST /registros/importar` (revisor).
- `intelligence/providers.py`: registro de provedores com URL oficial, documentação, autenticação, campos, custo, limite, base legal, disponibilidade e política de atualização. Endpoint `GET /api/intelligence/providers`.
- `intelligence/sancoes.py`: importa CEIS, CNEP, CEPIM e acordos de leniência; guarda arquivo original com hash.
- `intelligence/pep.py`: importa a lista de PEP; cargo, órgão, início, fim e fim da carência.
- Testes com arquivos de amostra reduzidos.

### Fase 3 — Pessoas e empresas
**Levantamento feito em 16/11/2026 (implementação ainda não iniciada).**
- Competência mais recente da Receita: `2026-11`. Tamanhos compactados: Empresas 1,5 GB
  (10 arquivos), Estabelecimentos 5,4 GB (10), Sócios 0,7 GB (10), Simples 0,3 GB, mais
  as tabelas de domínio (Cnaes, Motivos, Municipios, Naturezas, Paises, Qualificacoes).
- Disco livre: 904 GB. Estimativa no PostgreSQL: 20 a 30 GB.
- Destino: schema `receita` no PostgreSQL `vigisus-postgres` (host `postgres` na rede do
  Compose). O serviço `intelligence` precisará de `psycopg[binary]` e de uma URL de banco
  com as mesmas variáveis `PG_DB`, `PG_USER`, `PG_PASSWORD` do backend.
- Carga: baixa cada ZIP para o volume `/data`, lê em fluxo, grava com `COPY` em tabelas
  `*_novo` e troca pelas atuais numa transação (o retrato anterior vale até a troca).
- Tabelas: `carga`, `empresa` (raiz), `estabelecimento` (CNPJ, endereço normalizado com
  chave para coincidência), `socio` (CPF mascarado, seis dígitos visíveis, nome
  normalizado, chave de pessoa), `dominio`.
- Identidade: sócio PJ por CNPJ → alta; sócio PF por dígitos visíveis + nome idêntico →
  alta; só nome → baixa (não gera alerta).
- Acesso: quadro societário por CNPJ aberto; busca de pessoa por nome só autenticada.
- `intelligence/receita_indice.py`: índice de empresas e sócios a partir dos arquivos da Receita (CNPJ, razão social, CNAE, abertura, capital, situação, sócios com CPF mascarado, administradores).
- `intelligence/identidade.py`: resolução de identidade com grau de confiança. CPF completo → confiança alta; CPF mascarado + nome exato → média; só nome → baixa e **nunca** usada sozinha para gerar alerta.
- Endpoints `GET /entidades/cnpj/{cnpj}` e `GET /entidades/pessoa?nome=&cpf_parcial=` (CPF só nas consultas autorizadas).

### Fase 4 — Processos e registros administrativos
- DataJud por número CNJ e por tribunal; classificação explícita: em andamento, arquivado, decisão definitiva, trânsito em julgado, procedimento administrativo, sem confirmação.
- A interface nunca usa "condenado" sem trânsito em julgado registrado na fonte.

### Fase 5 — Vínculos
- `intelligence/vinculos.py`: sócios e administradores em comum, endereço empresarial coincidente, participação cruzada, alteração societária próxima à data da licitação.
- Cada aresta guarda fonte, data de identificação, validade e confiança.

### Fase 6 — Contratos e licitações
- PNCP por fornecedor e por órgão; Portal da Transparência (com chave) para empenhos e pagamentos; ligação contrato ↔ empresa ↔ órgão.

### Fase 7 — Motor de risco
- Os 12 indicadores com identificador, critério, dados usados, fonte, confiança, gravidade, data, evidências e situação da análise.
- Níveis: informativo, baixo, médio, alto, crítico — sempre com a lista de motivos.
- Regras novas: empresa sancionada contratando, sócio compartilhado entre concorrentes, participação cruzada, reincidência comprovada (só com decisão administrativa ou judicial definitiva).

### Fase 8 — Grafo e dossiê
- Grafo com as novas arestas; filtro por confiança.
- Dossiê em PDF com as 17 seções pedidas, incluindo metodologia, limitações e conclusão técnica sem imputação.

### Fase 9 — Segurança, LGPD e testes
- Finalidade e base legal obrigatórias por consulta de pessoa; limite de consultas por usuário; controle de exportação; contestação e retificação; RIPD resumido.

## 4. Banco de dados

O SQLite cifrado atual funciona para casos e evidências. O índice societário da
Receita tem dezenas de milhões de linhas e precisa de busca por sócio, por
endereço e por CNPJ; isso não cabe bem em blobs cifrados. Proposta: um schema
`inteligencia` no PostgreSQL que já está no ar, com identificadores pessoais
guardados como hash (busca) + valor cifrado (exibição autorizada).

## 5. O que este plano não faz

- **Não consulta dados privados de CPF** (endereço, telefone, renda, parentes,
  benefícios). O próprio pedido proíbe exibi-los sem fundamento legal específico.
- **API Brasil** entra apenas como provedor desativado, com a interface pronta,
  até existir contrato, documentação dos endpoints e base legal registrada.
- **Nenhuma conclusão automática**: todo alerta é "indício" e exige revisão humana.
