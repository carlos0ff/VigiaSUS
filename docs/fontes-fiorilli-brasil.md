# Fiorilli no Brasil, incluindo CEGEP

Escopo solicitado: todos os portais Fiorilli do Brasil. A implementação usa um manifesto de instalações com endereço, fornecedor, entidades, UF quando comprovada, referência pública e resultado da descoberta. Não existe filtro fixo de município ou UF. A CEGEP é um dos fornecedores, não uma base nacional unificada.

O manifesto `backend/src/main/resources/catalogo/fiorilli-portais.json` é produzido pela descoberta em diretórios de representantes publicados em https://fiorilli.com.br/representantes e por páginas oficiais municipais. Os relatórios dos diretórios inacessíveis ficam no próprio manifesto. Cobertura nacional é o objetivo, não uma alegação de que todos os clientes ou municípios já foram encontrados. Portais sem endereço público, privados, incompatíveis ou indisponíveis ficam explícitos. Não há varredura de portas nem acesso a SCPI autenticado.

Cada instalação tem dois adaptadores, para contratos e licitações. As chaves têm namespace por instalação, exercício e entidade. AMESG e Prefeitura de Goiana compartilham uma instalação e são consolidadas sem duplicação. A origem e o hash são preservados individualmente. Falhas de um portal não cancelam os outros.

`GET /api/fontes/fiorilli/cobertura` informa catálogo, fontes, dados coletados e fila persistida. `POST /api/fontes/fiorilli/sincronizar` enfileira toda a rede. O servidor libera até duas coletas por vez, sem exceder o pool de ingestão. A fila resiste a reinicializações e mantém o histórico de falhas. Um novo disparo não duplica trabalho pendente. Coleta padrão: último exercício encerrado, configurável por `cegep.exercicio`. Isso não é todo o histórico nem todos os dados administrativos de cada portal.

Na Central de Fontes, use Sincronizar rede Fiorilli, Atualizar cobertura e Ver cobertura por portal e estado. Cadastrados e coletados são contagens distintas. Ver registros importados exibe os campos originais, com paginação. Esses registros não são somados automaticamente às despesas de saúde e contratos não equivalem a pagamentos.

## Consulta nacional complementar

O adaptador `fiorilli-pncp-brasil` lê todas as páginas da API oficial de contratos PNCP, sem filtro de UF, município ou órgão, e conserva somente `usuarioNome = Fiorilli Software`. A consulta padrão cobre os últimos 7 dias de publicação (configurável entre 1 e 31 por `fiorilli.pncp.dias`). Não pesquisa a palavra Fiorilli no objeto do contrato e não mistura registros publicados por outros sistemas.

O original desta coleta é um ZIP com as respostas JSON exatas de todas as páginas e um manifesto contendo URL e SHA-256 de cada página. O hash exibido no acervo é o do ZIP. Os demais conectores preservam a resposta JSON direta. O período da sincronização é explícito no histórico. Falhas de página ou paginação incompleta cancelam esta coleta nacional inteira. O acervo mantém os registros coletados anteriormente.
