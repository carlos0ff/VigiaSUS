# Chat com a equipe de agentes de IA

Data: 30/11/2026 · Mini chat em todas as telas do `/app` · Tela cheia em `/app/intelligence/chat`

## Equipe

Os nomes são os do serviço intelligence (`agentes.EQUIPE`), para chat, relatórios e PDFs falarem da mesma equipe.
Os papéis internos (prompts, missões) não mudaram.

| Nome | Agente no serviço | O que faz na conversa |
|---|---|---|
| Síntese | Relator investigativo (`relator`) | Responde pela equipe, consolidando os achados de todas as áreas |
| Edital | Auditor de contratos (`contratos`) | Licitações, contratos, aditivos, preços e execução |
| Cifra | Auditor financeiro (`financeiro`) | Orçamento, empenhos, liquidações e pagamentos |
| Elo | Analista societário (`societario`) | Empresas, sócios e vínculos registrados no relatório |
| Rastro | Analista de lavagem (`lavagem`) | Tipologias de lavagem, ocultação e interposição |
| Prova | Analista de evidências (`evidencias`) | Lastro, contradições e lacunas dos achados |

## O que funciona

- **Mini chat** (canto inferior direito): botão redondo que abre/fecha a janela; cabeçalho na cor da plataforma com status real do modelo;
  janela redimensionável (canto superior esquerdo, mouse ou setas); tela inteira em celular; Esc fecha.
- **Tela cheia** (`/app/intelligence/chat`, também no menu *Monitoramento e dados*): conversas, conversa e painel de contexto recolhível;
  em telas menores o contexto vira painel sobreposto e, abaixo de 760 px de largura, lista e conversa se alternam como num app de mensagens.
- **Estado compartilhado** (`chat/chat.store.ts`, Signals): a conversa aberta, o rascunho, o contexto e a resposta em andamento passam do mini chat
  para a tela cheia e de volta sem nova requisição.
- **Central de Investigação**: sem menção, Síntese responde pela equipe; `@Cifra`, `@Edital`, `@Elo`, `@Rastro`, `@Prova` (com autocompletar)
  chamam cada agente, em sequência, cada um numa chamada real ao serviço. A resposta de um agente vai ao próximo identificada pelo nome.
- **Etapas reais** (`POST /ia/publico/chat` ou `/ia/chat` com `progresso: true`, NDJSON): envio, leitura do relatório (quantos achados entraram
  no contexto), geração no modelo com contagem de tokens, verificação. O texto só aparece depois das travas (imputação de crime, documentos soltos).
- **Interromper**: cancela a requisição; o servidor fecha a conexão com o Ollama, que para de gerar.
- Gerar de novo, editar e reenviar, responder a uma mensagem, encaminhar para outro agente, copiar, fixar como evidência,
  pesquisa no histórico e dentro da conversa, exportar a conversa e um relatório investigativo (.md), conversas fixadas, favoritas e arquivadas,
  não lidas e separador de novas mensagens, rolagem que só acompanha quando o leitor está no fim.
- **Citações**: `[CON-…]`, `[FIN-…]` nas respostas abrem o achado e suas evidências (seção 12 do relatório) no painel de contexto.
- **Painel de contexto**: perfil e status do agente, investigação escolhida, achados da área, contratos, fontes, entidades, execução da análise,
  evidências fixadas e rastreabilidade (modelo, tempo e etapas da última resposta).
- Markdown seguro: convertido em árvore e desenhado pelo template (sem `innerHTML`); tabelas, listas, código e citações.
- O widget antigo injetado pelo nginx não monta mais o próprio chat quando o novo está presente; seus botões *Conversar* abrem o novo.

## Limitações reais

- **Sem streaming do texto**: a resposta aparece inteira depois de verificada. Mostrar o texto token a token exporia conteúdo antes da trava
  que bloqueia imputação de crime; o que é transmitido em tempo real são as etapas e a contagem de tokens.
- **Sem anexos**: o chat do serviço não recebe arquivos; o botão não existe.
- **Sem RAG, Redis ou Neo4j na conversa**: os agentes leem só o relatório (pseudonimizado) da análise escolhida.
- **Histórico por aba** (`sessionStorage`): as respostas da equipe logada trazem nomes reais e não ficam gravadas depois de fechar a aba.
- Limite do serviço: 20 perguntas a cada 10 minutos sem login (60 com login); cada agente mencionado conta uma.
- O modelo local (qwen2.5:3b) pode errar em números e redação; as respostas trazem a ressalva de que indícios não comprovam crimes.
