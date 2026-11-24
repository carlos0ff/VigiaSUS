# Inteligência investigativa do VigiaSUS

O menu **Inteligência** abre `/app/inteligencia`. O Angular usa a mesma origem para consultar o serviço de investigação. O Spring continua atendendo as demais rotas da plataforma. O serviço persiste versões, originais e cache em um volume SQLite separado, com conteúdo cifrado em AES-GCM. Cada relatório cita a página ou documento por hash e preserva a versão anterior.

## Consulta pública

Abra `/app/inteligencia` para consultar uma fonte oficial ou explorar uma consulta salva em um grafo e uma linha do tempo. O visitante não precisa de conta. A API `/api/intelligence/public` aceita somente consultas aos conectores do servidor. A aba Insights identifica as fontes, o horário de gravação e os hashes das evidências. As consultas são identificadas pelos filtros e reutilizadas por até 15 minutos. O banco público fica no mesmo volume protegido em um arquivo separado dos documentos de trabalho da equipe. O campo `INTELLIGENCE_KEY` é necessário no servidor. `INTELLIGENCE_USERS` é opcional e só é usado pelas operações internas. A rota `/app/exemplos/investigacao` abre o grafo da investigação pública selecionada pelo parâmetro `caso` ou da consulta mais recente disponível.

## Configuração interna opcional

No Ubuntu, execute na raiz do repositório:

```sh
python3 intelligence/credentials.py auditor revisor --gerar-chave
```

No arquivo local `.env` usado pelo Compose, defina `INTELLIGENCE_KEY` com a chave gerada e `INTELLIGENCE_USERS` com o objeto JSON emitido, entre aspas simples. Gere entradas adicionais sem `--gerar-chave` e reúna-as no mesmo objeto. Guarde a chave junto aos backups protegidos. A troca da chave exige recifrar o banco. Use um identificador opaco para o caso. Os identificadores e os eventos de acesso ficam em metadados consultáveis. Os perfis leitor, analista e revisor dão acesso às investigações da mesma equipe. Leitores acessam relatórios. Apenas analistas e revisores acessam originais e somente revisores registram decisões.

Em desenvolvimento local via HTTP defina `INTELLIGENCE_LOCAL_HTTP=1`. Em um servidor use HTTPS e o padrão de cookie Secure. Em seguida:

```sh
docker compose up -d --build intelligence frontend
```

Abra o frontend na porta 4200. Para usar o Angular em desenvolvimento, execute `docker compose up -d --build intelligence` e inicie o frontend normalmente. As credenciais da CGU e do CNJ são variáveis exclusivas do servidor. Para sínteses opcionais configure `INTELLIGENCE_AI_URL` com o endereço de um servidor Ollama da equipe e `INTELLIGENCE_AI_MODEL` com um modelo instalado. A síntese (`ia.py`) roda em etapas: contexto da investigação sem dados pessoais, grupos de até 40 itens da mesma categoria e consolidação de 8 em 8. A resposta segue um esquema JSON em que cada achado é fato documentado, indício, hipótese ou inconclusivo e cita as referências que o sustentam. Referência que não estava no lote é removida; fato ou indício sem referência válida vira inconclusivo; texto que imputa crime ou culpa é bloqueado. Tudo o que foi removido fica em `descartes` para o revisor. O relatório mantém o texto gerado como rascunho.

## Evidências e escopo de coleta

| Fonte | Recorte |
|---|---|
| [PNCP](https://pncp.gov.br/api/consulta/swagger-ui/index.html) | Contratos publicados por CNPJ do órgão e intervalo de datas. A retomada lê de novo o último dia para incorporar revisões. |
| [SICONFI](https://apidatalake.tesouro.gov.br/docs/siconfi/) | Função saúde da DCA, anexo I-E, por município IBGE e exercício. |
| [Transparência](https://api.portaldatransparencia.gov.br/swagger-ui/index.html) | Contratos por órgão e período. Requer TRANSPARENCIA_API_KEY. |
| [Transferegov](https://api-publica.transferegov.gestao.gov.br/especiais/docs) | Plano de ação de transferência especial. Valor previsto no plano e transferência recebida são eventos distintos. |
| [Obrasgov](https://api-publica.obrasgov.gestao.gov.br/obras/docs) | Projeto de investimento por identificador oficial. |
| [TCU](https://certidoes-apf.apps.tcu.gov.br/) | Certidões públicas por CNPJ. O registro preserva a situação declarada pelo emissor. |
| [DataJud](https://datajud-wiki.cnj.jus.br/api-publica/) | Metadados por tribunal e número CNJ. Requer DATAJUD_API_KEY. |
| [Auditorias CGU](https://www.gov.br/cgu/pt-br/acesso-a-informacao/dados-abertos/arquivos/auditorias) | Metadados de auditoria pelo IdTarefa. O original é o CSV baixado. |
| [Receita Federal](https://arquivos.receitafederal.gov.br/index.php/s/YggdBLfdninEJX9) | Por competência, raiz, família e partição (0–9). Cada consulta cobre um ZIP. Guarda linhas originais em latin-1 com número, nome de arquivo e hash do ZIP. |

As coletas por chave revisitam o registro quando o cache expira. Documentos com o mesmo identificador de origem substituem sua representação na próxima versão. Um registro repetido por duas fontes pode representar o mesmo fato e requer conciliação documental. As versões acumulam evidências. A ausência posterior de um registro em uma consulta não revoga a evidência histórica. Consultas que falham não publicam versão parcial. O banco elimina investigações após INTELLIGENCE_RETENTION_DAYS (365 por padrão), contados da criação. A limpeza ocorre durante o uso do serviço. A política de backups precisa cobrir a expiração das cópias.

## Documentos e API

O formulário aceita um arquivo JSON com uma lista como a seguinte. Exemplo fictício para exercitar o fluxo. Em investigações reais, use identificadores e valores da documentação oficial.

```json
[{"origem":"Demonstrativo fictício A, linha 1","original":{"rubrica":"dotação atualizada","valor":"120.00"},"registro":{"tipo":"ORCAMENTO_ATUALIZADO","registro":"dot-1","orgao":"ORGAO-A","data":"2025-12-31","valor":"120.00"}},
 {"origem":"Demonstrativo fictício A, linha 2","original":{"rubrica":"empenho","valor":"50.00"},"registro":{"tipo":"EMPENHO","registro":"emp-1","orgao":"ORGAO-A","data":"2025-12-31","valor":"50.00"}}]
```

Cada registro declara tipo, id na fonte e sua referência. Valores usam reais e ponto decimal, datas usam AAAA-MM-DD. Inclua programa, município, exercício e órgão para delimitar as comparações. Use prefixo TOTAL_ em demonstrativos agregados. Restos a pagar exigem registro de inscrição próprio. Tipos e campos de vínculo estão em analysis.py. Registro documental é interpretado conforme a classificação fornecida pelo analista. A autenticidade da referência deve ser conferida pelo revisor.

Após login, POST /api/intelligence/analyze recebe investigacao, objeto, versaoBase, documentos e consultas (fonte, filtros e incremental opcional). Cada escrita exige X-Requested-With igual a VigiaSUS. O servidor rejeita edições baseadas em versão antiga com 409. GET /api/intelligence/cases/{id}/versions/{n} recupera a versão e /evidence/{hash} recupera o original para perfis autorizados. POST /cases/{id}/review e /synthesis usam o mesmo prefixo e versionamento. O painel aceita filtros de órgão, território, período e entidade.

Valor questionável corresponde ao apontamento individual. A mesma base pode sustentar vários alertas. Concentração, compras no mesmo dia e endereço coincidente orientam diligências. Para investigar dano efetivo, lavagem ou enriquecimento é necessário documentar entrega, pagamento, origem, beneficiário e período. As fontes públicas podem omitir partes, vínculos vigentes ou documentos de suporte.

Para executar a suíte local, com requests e cryptography instalados: `cd intelligence && python3 -m unittest -v`.
