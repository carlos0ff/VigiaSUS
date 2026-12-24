# Backend — Spring Boot 3.4.1

**Localização:** `backend/`  
**Linguagem:** Java 17  
**Build:** Maven 3.9+ (`./mvnw`)  
**Porta padrão:** `8080`

---

## Estrutura de Pacotes

```
com.saude.vigisus/
├── Application.java              ← entry point (@SpringBootApplication)
├── api/
│   ├── controller/
│   │   ├── EstabelecimentoController.java
│   │   └── DashboardController.java
│   └── dto/
│       └── AnaliseResponse.java
├── config/
│   └── AppConfig.java
├── domain/                       ← entidades JPA (PostgreSQL)
│   ├── Estabelecimento.java
│   ├── Alerta.java
│   └── ItemEstoque.java
├── repository/                   ← Spring Data JPA
│   ├── EstabelecimentoRepository.java
│   ├── AlertaRepository.java
│   └── ItemEstoqueRepository.java
├── neo4j/                        ← entidades + repos Spring Data Neo4j
│   ├── EstabelecimentoNode.java
│   └── EstabelecimentoNodeRepository.java
├── service/
│   ├── EstabelecimentoService.java
│   └── AlertaDetector.java
└── client/                       ← clientes HTTP para APIs externas
    ├── cnes/
    │   ├── DatasusClient.java
    │   ├── CnesResponse.java
    │   └── BnafarResponse.java
    ├── transparencia/
    │   ├── TransparenciaClient.java
    │   └── TransparenciaItem.java
    ├── tcu/
    │   ├── TcuClient.java
    │   └── TcuResponse.java
    └── dadosabertos/
        ├── DadosAbertosClient.java
        ├── SiopsClient.java
        ├── DadosAbertosResponse.java
        └── SiopsResponse.java
```

---

## Controllers

### `EstabelecimentoController`
**Rota base:** `/api/estabelecimentos`

| Método | Caminho | Descrição |
|--------|---------|-----------|
| `GET` | `/{codigoCnes}` | Análise completa de um estabelecimento |

**Resposta:** `AnaliseResponse` (ver [API](../api/README.md))

### `DashboardController`
**Rota base:** `/api/dashboard`

| Método | Caminho | Descrição |
|--------|---------|-----------|
| `GET` | `/stats` | KPIs agregados do banco local |

**Resposta:**
```json
{
  "totalEstabelecimentos": 150,
  "totalAlertas": 42,
  "alertasAlto": 8,
  "alertasMedio": 20,
  "alertasBaixo": 14,
  "estabelecimentosComAlerta": 18
}
```

---

## Configuração (`AppConfig.java`)

Registra 4 beans `RestClient` para comunicação com APIs externas:

| Bean | URL Base | Uso |
|------|----------|-----|
| `datasusRestClient` | `https://apidadosabertos.saude.gov.br` | CNES + BNAFAR |
| `transparenciaRestClient` | `https://portaldatransparencia.gov.br/api-de-dados` | Despesas |
| `tcuRestClient` | `https://certidoes.tcu.gov.br` | Sanções |
| `dadosAbertosRestClient` | `https://opendatasus.saude.gov.br` | Dados abertos |

**CORS:** Permite qualquer origem para `/api/**` (configurar para produção).

---

## Entidades JPA (PostgreSQL)

### `Estabelecimento`

Representa um estabelecimento de saúde cadastrado no CNES. Funciona como cache dos dados da API.

| Campo | Tipo | Descrição |
|-------|------|-----------|
| `id` | `Long` (PK, auto) | Chave interna |
| `codigoCnes` | `String` | Código CNES único (índice) |
| `nomeFantasia` | `String` | Nome comercial |
| `nomeRazaoSocial` | `String` | Razão social |
| `numeroCnpj` | `String` | CNPJ para cruzamento com Transparência/TCU |
| `tipoGestao` | `String` | M=Municipal, E=Estadual, D=Dupla, S=Sem Gestão |
| `codigoTipoUnidade` | `Integer` | Tipo (hospital, UBS, UPA, lab…) |
| `codigoUf` | `Integer` | Código IBGE do estado |
| `codigoMunicipio` | `Integer` | Código IBGE do município |
| `atendimentoSus` | `String` | `"Sim"` ou `"Não"` |
| `sincronizadoEm` | `LocalDateTime` | Timestamp do último fetch (TTL 6h) |

### `Alerta`

Irregularidade detectada pelo `AlertaDetector`.

| Campo | Tipo | Descrição |
|-------|------|-----------|
| `id` | `Long` | PK |
| `estabelecimento` | `Estabelecimento` | FK |
| `severidade` | `String` | `"alto"`, `"medio"`, `"baixo"` |
| `tipo` | `String` | Tipo da regra que gerou o alerta |
| `titulo` | `String` | Resumo legível |
| `detalhe` | `String` | Explicação detalhada |
| `valorEstimado` | `String` | Valor financeiro impactado (quando aplicável) |
| `criadoEm` | `LocalDateTime` | Criação |

### `ItemEstoque`

Medicamento do inventário BNAFAR-HORUS associado ao estabelecimento.

| Campo | Tipo | Descrição |
|-------|------|-----------|
| `codigoCatmat` | `String` | Código CATMAT do produto |
| `descricaoProduto` | `String` | Nome do medicamento |
| `quantidadeEstoque` | `Integer` | Unidades em estoque |
| `siglaProgramaSaude` | `String` | Programa de saúde (ex: HIV, TB) |
| `siglaSistemaOrigem` | `String` | Sistema de origem do dado |
| `dataPosicaoEstoque` | `String` | Data do inventário |
| `dataValidade` | `String` | Vencimento do lote |

---

## Nó Neo4j (`EstabelecimentoNode`)

Representa o mesmo estabelecimento no grafo. Propriedades sincronizadas com o PostgreSQL após análise.

```
(:Estabelecimento {
  codigoCnes: "2078015",
  nome: "Hospital Municipal X",
  tipoUnidade: "05",
  uf: "SP",
  municipio: "São Paulo",
  cnpj: "12.345.678/0001-99",
  atendimentoSus: "Sim",
  totalAlertas: 3
})
```

Relacionamentos planejados (extensíveis via Cypher):
- `[:LOCALIZADO_EM]` → município/estado
- `[:MESMO_CNPJ]` → outros estabelecimentos com CNPJ igual
- `[:RECEBE_MEDICAMENTO]` → programa de saúde

---

## Serviços

### `EstabelecimentoService`

Orquestrador principal. Método `analisar(codigoCnes)`:

```
analisar(cnes)
  └─ findByCodigoCnes(cnes) em PostgreSQL
      ├─ Cache válido (< 6h) → retorna DTO diretamente
      └─ Cache inválido ou ausente:
          ├─ DatasusClient.buscarEstabelecimento(cnes)
          ├─ DatasusClient.buscarEstoque(cnes)
          ├─ TransparenciaClient.buscarDespesas(cnpj)
          ├─ TcuClient.verificarCnpj(cnpj)
          ├─ Persiste Estabelecimento + ItemEstoque no PostgreSQL
          ├─ AlertaDetector.detectar(estab, estoque, despesas, tcu)
          ├─ Persiste Alertas no PostgreSQL
          ├─ EstabelecimentoNodeRepository.save(node) no Neo4j
          └─ Retorna AnaliseResponse
```

**Mapa de estados** (`UF_MAP`): converte `codigoUf` (inteiro IBGE) para sigla (ex: `35 → "SP"`).

### `AlertaDetector`

Analisa dados de um estabelecimento e retorna lista de `Alerta`. Implementa 7 regras:

| # | Regra | Severidade | Condição |
|---|-------|-----------|---------|
| 1 | `detectarSancoesTcu` | **alto** | CNPJ marcado como inidoneo no TCU |
| 2 | `detectarGastosPublicosElevados` | **medio** | Total de despesas > limite por tipo de unidade |
| 3 | `detectarTipoIncompativelComEstoque` | **alto** | Tipo de unidade incompatível com medicamentos em estoque (ex: UBS com antirretrovirais hospitalares) |
| 4 | `detectarSusInativoComEstoqueSus` | **alto** | `atendimentoSus = "Não"` mas possui medicamentos SUS |
| 5 | `detectarDadosDesatualizados` | **medio** | `dataAtualizacaoCnes` com mais de 1 ano |
| 6 | `detectarEstoqueSemPrograma` | **baixo** | 3+ medicamentos sem `siglaProgramaSaude` |
| 7 | `detectarEstoqueExcessivo` | **medio** | Total de itens > limite por tipo de unidade |

**Tabelas de limiares** (exemplos):

```java
// limiteGastoPorTipo (tipo → valor em R$)
"05" → 50_000_000  // Hospital Geral
"01" → 2_000_000   // UBS

// limiteEstoquePorTipo (tipo → quantidade de itens)
"05" → 10_000      // Hospital Geral
"01" → 500         // UBS
```

---

## Clientes HTTP Externos

### `DatasusClient`

```java
// Busca dados cadastrais
Optional<CnesResponse> buscarEstabelecimento(String codigoCnes)
// GET /cnes/estabelecimentos/{cnes}

// Busca inventário de medicamentos
List<BnafarItem> buscarEstoque(String codigoCnes)
// GET /daf/estoque-medicamentos-bnafar-horus?codigoCnes={cnes}&...
```

**`CnesResponse`** (record): 25 campos — `codigo_cnes`, `nome_fantasia`, `numero_cnpj`, `tipo_gestao`, `endereco`, `telefone`, `atendimento_sus`, `natureza_juridica`, `data_atualizacao_cnes`, etc.

**`BnafarItem`** (record): `codigo_cnes`, `codigo_catmat`, `descricao_produto`, `quantidade_estoque`, `sigla_programa_saude`, `data_posicao_estoque`, `data_validade`, etc.

### `TransparenciaClient`

```java
List<TransparenciaItem> buscarDespesas(String cnpj)
// GET /despesas/por-favorecido?cnpjCpf={cnpj}&pagina=1&quantidade=10
// Requer header: chave-api: ${TRANSPARENCIA_API_KEY}
```

**`TransparenciaItem`** (record): `ano`, `mes`, `tipoDocumento`, `valorPago`, `funcao`, `subfuncao`, `programa`, `acao`, `elementoDespesa`, `orgaoSuperior`.  
Campos aninhados do tipo `Codificado(codigo, descricao)`.

### `TcuClient`

```java
Optional<TcuResponse> verificarCnpj(String cnpj)
// GET /api/v1/fornecedor/pesquisar?cnpj={cnpj}
```

**`TcuResponse`** (record): `cnpj`, `inidoneidade` (boolean), `ocorrencias` (lista com `tipo`, `descricao`, `dataInicio`, `dataFim`, `processo`).

### `DadosAbertosClient` / `SiopsClient`

Clientes para dados abertos de saúde pública (SIOPS, SINAN, SIM, SINASC, SIH-SUS). Usados para enriquecer análises futuras.

---

## DTOs de Resposta

### `AnaliseResponse` (record)

```java
record AnaliseResponse(
    String cnes,
    List<BnafarItem> estoque,
    List<AlertaDto> alertas,
    List<DespesaDto> despesas,
    TcuDto tcu,
    String fonte,       // "live" | "cache"
    String sincronizado // ISO timestamp
)
```

**`AlertaDto`:** `id`, `severidade`, `titulo`, `detalhe`, `valor`  
**`DespesaDto`:** `ano`, `mes`, `tipoDocumento`, `valorPago`, `funcao`, `orgao`  
**`TcuDto`:** `status` (`"limpo"` | `"sancionado"` | `"indisponivel"`), `sancionado`, `totalOcorrencias`

---

## Dependências Principais (pom.xml)

| Dependência | Versão | Uso |
|-------------|--------|-----|
| `spring-boot-starter-web` | 3.4.1 | REST API, RestClient |
| `spring-boot-starter-data-jpa` | 3.4.1 | ORM PostgreSQL |
| `spring-boot-starter-data-neo4j` | 3.4.1 | ORM Neo4j |
| `postgresql` | runtime | Driver JDBC |
| `lombok` | provided | Redução de boilerplate |
| `spring-boot-devtools` | dev | Hot reload |
| `spring-boot-starter-test` | test | JUnit 5, Mockito |

---

## Variáveis de Ambiente

| Variável | Padrão (application.properties) | Descrição |
|----------|----------------------------------|-----------|
| `NEO4J_URI` | `bolt://localhost:7687` | URI do Neo4j |
| `NEO4J_USER` | `neo4j` | Usuário Neo4j |
| `NEO4J_PASSWORD` | `vigisus123` | Senha Neo4j |
| `PG_URL` | `jdbc:postgresql://localhost:5432/vigisus` | URL PostgreSQL |
| `PG_USER` | `vigisus` | Usuário PostgreSQL |
| `PG_PASSWORD` | `vigisus123` | Senha PostgreSQL |
| `TRANSPARENCIA_API_KEY` | *(obrigatório)* | Chave do Portal da Transparência |
| `DATASUS_BASE_URL` | `https://apidadosabertos.saude.gov.br` | URL base DATASUS |
| `TCU_BASE_URL` | `https://certidoes.tcu.gov.br` | URL base TCU |
