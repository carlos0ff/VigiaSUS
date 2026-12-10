# Relatórios

Recortes salvos de um indicador, exportáveis em CSV, XLSX e PDF.

## A decisão central: o relatório não congela os números

`Relatorio` guarda o **recorte** — indicador, território, período e base de
cálculo — e não os valores. O documento é remontado a cada exportação sobre os
dados correntes.

A alternativa, congelar os números na criação, parece mais segura e não é. As
fontes revisam séries: um arquivo salvo em março que continuasse afirmando o
valor de março entraria em conflito com a base da plataforma sem que ninguém
percebesse. Como cada exportação declara a data de geração e a data da última
sincronização da fonte, dois arquivos divergentes se explicam pela própria
procedência.

A consequência está dita no rodapé do PDF: *revisões posteriores da fonte não
se refletem neste arquivo; gere o relatório novamente para obter a versão
corrente.*

## Modelo de dados

| Tabela | Entidade | Papel |
|--------|----------|-------|
| `relatorios` | `Relatorio` | Recorte salvo: indicador, território, período, base de cálculo e observações do autor |

## Montagem

`MontadorRelatorio` é o único ponto que lê dados para relatórios. Os três
exportadores consomem o resultado dele e não consultam o banco — é o que
garante que o PDF, o CSV e o XLSX de uma mesma requisição descrevam exatamente
os mesmos números.

### Limitações apuradas, não boilerplate

As ressalvas são calculadas sobre os valores daquela consulta:

| Condição | Ressalva |
|----------|----------|
| Última ingestão da fonte falhou | Os valores vêm da importação anterior |
| Há valores preliminares | Quantos, de quantos, e por que isso importa |
| Pediu taxa, indicador não admite | Os valores apresentados são brutos |
| Taxa com linhas sem população | Quantas ficaram sem denominador |
| Qualquer relatório per capita | A população é a da ingestão, não a atual |
| Recorte fora da cobertura | Onde a série realmente começa e termina |
| Resultado truncado | Quantas linhas existem e quantas entraram |
| Recorte sem resultado | Explica o vazio em vez de sair em branco |

Uma ressalva genérica que aparece em todo relatório deixa de ser lida; uma que
só aparece quando se aplica, não. Um relatório com apenas a data de
sincronização na lista é informação legítima: a série está consolidada, a
ingestão em dia e o recorte dentro da cobertura.

### Média simples, declarada como tal

O resumo traz média, mínimo e máximo. A média é **simples entre as linhas, sem
ponderação por população** — num recorte municipal isso dá a cada município o
mesmo peso, independentemente do tamanho. É uma leitura legítima, mas diferente
da média nacional do indicador, e o rótulo dizendo isso acompanha os três
formatos.

### Teto de linhas

`MAX_LINHAS = 50.000`. Um relatório sem recorte sobre dados municipais chega a
dezenas de milhares de linhas; o teto evita montar tudo em memória, e quando
atua o relatório **declara que foi truncado** em vez de parecer completo.

## Formatos

Cada formato serve a um uso diferente, e isso determina onde a procedência fica.

### CSV — para reimportar em outra ferramenta

- **Ponto e vírgula** como separador e **vírgula decimal**: é o que o Excel em
  português espera. Com vírgula separadora ele joga a planilha numa coluna só.
- **BOM UTF-8** no início. Sem ele, o Excel lê como Latin-1 e todo acento vira
  caractere corrompido.
- **Escape RFC 4180**: nomes de município com vírgula ou aspas existem, e sem o
  escape deslocariam todas as colunas seguintes.
- **Procedência em linhas `#`**. Um arquivo de dados sem fonte nem metodologia
  deixa de ser verificável, mas intercalar metadados na tabela quebraria
  qualquer leitor. O prefixo é a convenção que os dois lados entendem:

```python
pandas.read_csv("relatorio.csv", sep=";", comment="#", encoding="utf-8-sig")
```

```r
read.csv2("relatorio.csv", comment.char = "#", fileEncoding = "UTF-8-BOM")
```

### XLSX — para quem vai abrir e trabalhar na planilha

Duas abas: **Dados**, com a tabela limpa, cabeçalho congelado e autofiltro,
pronta para tabela dinâmica; e **Procedência**, com fonte, metodologia,
estatísticas e limitações. Misturar as duas coisas obrigaria o leitor a apagar
os metadados antes de usar a tabela — e quem apaga, perde a procedência.

Escrito com `SXSSFWorkbook`, que grava em disco à medida que avança em vez de
manter a planilha inteira em memória.

### PDF — para o documento que circula

Procedência e limitações vêm **antes** da tabela. Num documento lido em
sequência, ressalva no rodapé é ressalva que não se lê, e quem recebe o arquivo
precisa saber de onde vem o número antes de olhar para ele.

A tabela é truncada em 1.000 linhas: um PDF com dezenas de milhares de linhas
não é documento, é despejo de dados. O documento diz isso e remete ao CSV ou
XLSX.

## API REST

| Método | Rota | Descrição |
|--------|------|-----------|
| `GET` | `/api/relatorios` | Definições salvas |
| `GET` | `/api/relatorios/formatos` | Formatos com exportador implementado |
| `GET` | `/api/relatorios/{codigo}` | Detalha uma definição |
| `GET` | `/api/relatorios/{codigo}/previa` | Monta o relatório sem gerar arquivo |
| `GET` | `/api/relatorios/{codigo}/exportar?formato=` | Baixa `CSV`, `XLSX` ou `PDF` |
| `POST` | `/api/relatorios` | Cria uma definição |
| `DELETE` | `/api/relatorios/{codigo}` | Remove uma definição |

Acrescentar um formato é publicar um novo `ExportadorRelatorio` — nenhum
componente central muda, como ocorre com os adaptadores de fonte.

O nome do arquivo leva o código e a data (`vigiasus-pib-sergipe-2021-2023-2026-10-27.pdf`):
quem exporta o mesmo relatório em semanas diferentes precisa distinguir os
arquivos, já que o conteúdo muda conforme a fonte é ressincronizada.

## Interface

`/app/relatorios` — criação com seletores de indicador, estado e período;
lista com um botão por formato; e prévia que mostra procedência, metodologia e
limitações **na mesma ordem do PDF**, para que a conferência na tela mostre o
documento que vai circular.

A prévia exibe 50 linhas; os arquivos trazem o conjunto completo.

## Verificação feita

Exportação real do relatório `pib-sergipe-2021-2023` (225 linhas, 75
municípios, 2021–2023):

```
GET /api/relatorios/pib-sergipe-2021-2023/exportar?formato=csv
  → 14.537 bytes · UTF-8 com BOM · CRLF · 225 linhas de dado em 7 colunas
GET ...?formato=xlsx
  → 15.203 bytes · Microsoft Excel 2007+ · abas "Dados" e "Procedência"
GET ...?formato=pdf
  → 36.728 bytes · PDF 1.5 · 6 páginas · acentuação preservada

?formato=docx                        → 400
relatório inexistente                → 404
```

O CSV foi relido com `csv.DictReader` ignorando as linhas `#`: 225 registros,
7 colunas, `35,762676` para Aracaju em 2023.

### Testes

| Suíte | Casos | Cobre |
|-------|-------|-------|
| `MontadorRelatorioTest` | 11 | Cada ressalva apurada, fallback de per capita, truncamento, recorte vazio, estatísticas seguindo a base |
| `ExportadoresTest` | 18 | BOM, separador, vírgula decimal, escape RFC 4180, comentários skippable, abas do XLSX, PDF válido e truncado |
| `relatorios.spec.ts` | 14 | Ordem procedência→tabela, rótulo da média, base do valor, criação, remoção, exportação, estados de erro |

Checados por mutação: inverter a escolha da base, desativar o fallback de per
capita, remover a contagem de preliminares e tirar o escape do CSV derrubam os
testes correspondentes nas três suítes.

**Não houve verificação visual no navegador** — ver o
[guia de desenvolvimento](../development/README.md).

## Fora do escopo desta fase

Gráficos embutidos no PDF, agendamento de envio por e-mail, relatórios com mais
de um indicador, edição de definição salva (hoje é criar e remover) e
autenticação — sem ela, não há autor registrado nem controle de acesso às
exportações.
