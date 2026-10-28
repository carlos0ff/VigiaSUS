# API REST — Referência

**Base URL (dev):** `http://localhost:8080`  
**Base URL (prod via Nginx):** `/api/` (proxiado para o backend)  
**Formato:** JSON  
**CORS:** Habilitado para todas as origens (desenvolvimento)

---

## `GET /api/estabelecimentos/{codigoCnes}`

Retorna análise completa de um estabelecimento de saúde.

### Parâmetros de caminho

| Parâmetro | Tipo | Descrição | Exemplo |
|-----------|------|-----------|---------|
| `codigoCnes` | string | Código CNES do estabelecimento (5–7 dígitos) | `2078015` |

### Fluxo interno

1. Verifica cache PostgreSQL (TTL 6h)
2. Se expirado: busca CNES + BNAFAR no DATASUS
3. Consulta despesas no Portal da Transparência
4. Consulta situação TCU
5. Executa `AlertaDetector` (7 regras)
6. Persiste no PostgreSQL e Neo4j
7. Retorna `AnaliseResponse`

### Resposta — 200 OK

```json
{
  "cnes": "2078015",
  "fonte": "live",
  "sincronizado": "2025-08-15T14:30:00",
  "estoque": [
    {
      "codigo_cnes": "2078015",
      "codigo_catmat": "397456",
      "descricao_produto": "METFORMINA 500MG",
      "quantidade_estoque": 1200,
      "sigla_programa_saude": "DIABETES",
      "descricao_programa_saude": "Programa Nacional de Diabetes",
      "sigla_sistema_origem": "BNAFAR",
      "data_posicao_estoque": "2025-07-31",
      "data_validade": "2026-03-01"
    }
  ],
  "alertas": [
    {
      "id": 1,
      "severidade": "alto",
      "titulo": "CNPJ sancionado pelo TCU",
      "detalhe": "O CNPJ 12.345.678/0001-99 consta na lista de inidôneos do TCU com 2 ocorrência(s).",
      "valor": null
    },
    {
      "id": 2,
      "severidade": "medio",
      "titulo": "Gastos públicos acima do esperado",
      "detalhe": "Total de R$ 8.500.000 recebido, acima do limite de R$ 2.000.000 para o tipo de unidade.",
      "valor": "R$ 8.500.000"
    }
  ],
  "despesas": [
    {
      "ano": 2024,
      "mes": 6,
      "tipoDocumento": "NE",
      "valorPago": 150000.00,
      "funcao": "Saúde",
      "orgao": "Ministério da Saúde"
    }
  ],
  "tcu": {
    "status": "sancionado",
    "sancionado": true,
    "totalOcorrencias": 2
  }
}
```

### Campos da resposta

| Campo | Tipo | Descrição |
|-------|------|-----------|
| `cnes` | string | Código CNES consultado |
| `fonte` | `"live"` \| `"cache"` | Origem dos dados |
| `sincronizado` | string (ISO 8601) | Timestamp da última sincronização |
| `estoque` | array | Medicamentos BNAFAR-HORUS |
| `alertas` | array | Irregularidades detectadas |
| `despesas` | array | Despesas federais por período |
| `tcu.status` | `"limpo"` \| `"sancionado"` \| `"indisponivel"` | Situação no TCU |
| `tcu.sancionado` | boolean | `true` se consta como inidôneo |
| `tcu.totalOcorrencias` | integer | Número de registros TCU |

### Resposta — 404 Not Found

```json
{
  "error": "Estabelecimento não encontrado",
  "codigoCnes": "9999999"
}
```

Retornado quando o DATASUS não encontra o código CNES informado.

---

## `GET /api/dashboard/stats`

Retorna KPIs agregados de todos os estabelecimentos analisados no banco local.

### Resposta — 200 OK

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

| Campo | Tipo | Descrição |
|-------|------|-----------|
| `totalEstabelecimentos` | integer | Estabelecimentos no banco local |
| `totalAlertas` | integer | Total de alertas gerados |
| `alertasAlto` | integer | Alertas de severidade alta |
| `alertasMedio` | integer | Alertas de severidade média |
| `alertasBaixo` | integer | Alertas de severidade baixa |
| `estabelecimentosComAlerta` | integer | Estabelecimentos com ao menos 1 alerta |

---

## APIs Externas Consumidas pelo Backend

### DATASUS — CNES

```
GET https://apidadosabertos.saude.gov.br/cnes/estabelecimentos/{codigoCnes}
```

Documentação oficial: https://apidadosabertos.saude.gov.br/swagger-ui/index.html

### DATASUS — BNAFAR-HORUS

```
GET https://apidadosabertos.saude.gov.br/daf/estoque-medicamentos-bnafar-horus
  ?codigoCnes={cnes}
  &pagina=1
  &quantidade=100
```

### Portal da Transparência

```
GET https://portaldatransparencia.gov.br/api-de-dados/despesas/por-favorecido
  ?cnpjCpf={cnpj}
  &pagina=1
  &quantidade=10

Header: chave-api: {TRANSPARENCIA_API_KEY}
```

Obtenha a chave em: https://portaldatransparencia.gov.br/api-de-dados/cadastrar-email

### TCU — Certidões APF

```
GET https://certidoes.tcu.gov.br/api/v1/fornecedor/pesquisar
  ?cnpj={cnpj}
```

Documentação: https://certidoes.tcu.gov.br/api/swagger-ui/index.html

---

## Códigos de Status HTTP Utilizados

| Código | Significado |
|--------|-------------|
| `200` | Sucesso |
| `404` | Estabelecimento não encontrado no CNES |
| `500` | Erro interno (log disponível no backend) |
| `503` | API externa indisponível (DATASUS, Transparência, TCU) |

---

## Exemplos de Uso

### cURL

```bash
# Análise de estabelecimento
curl http://localhost:8080/api/estabelecimentos/2078015

# KPIs do dashboard
curl http://localhost:8080/api/dashboard/stats
```

### Angular (TypeScript)

```typescript
// Via ApiService
this.apiService.getAnalise('2078015').subscribe(data => {
  if (data) {
    console.log(data.alertas);
  }
});
```

### HTTPie

```bash
http GET localhost:8080/api/estabelecimentos/2078015
http GET localhost:8080/api/dashboard/stats
```


## Central de Fontes

| Método | Rota | Descrição |
|--------|------|-----------|
| `GET` | `/api/fontes` | Lista o catálogo; filtros `categoria`, `status`, `busca` |
| `GET` | `/api/fontes/resumo` | Totais por status, soma de registros e contagem por categoria |
| `GET` | `/api/fontes/{codigo}` | Detalha uma fonte |
| `GET` | `/api/fontes/{codigo}/sincronizacoes` | Histórico de execuções da fonte |
| `POST` | `/api/fontes/{codigo}/sincronizar` | Dispara ingestão assíncrona |
| `POST` | `/api/fontes/{codigo}/testar-conexao` | Testa a origem sem gravar nada |
| `GET` | `/api/fontes/sincronizacoes/recentes` | Histórico consolidado de todas as fontes |

## Localidades

| Método | Rota | Descrição |
|--------|------|-----------|
| `GET` | `/api/localidades/ufs` | Unidades federativas |
| `GET` | `/api/localidades/municipios` | Municípios; filtro opcional `uf` |
| `GET` | `/api/localidades/resumo` | Totais da base territorial |

Detalhes em [Fontes de dados](../fontes/README.md).

## Explorador de Dados

| Método | Rota | Descrição |
|--------|------|-----------|
| `GET` | `/api/indicadores` | Indicadores com a cobertura efetivamente importada |
| `GET` | `/api/indicadores/{codigo}` | Detalha um indicador |
| `GET` | `/api/indicadores/{codigo}/valores` | Consulta paginada; filtros `uf`, `municipio`, `periodoInicio`, `periodoFim`, `pagina`, `tamanho` |
| `GET` | `/api/indicadores/{codigo}/serie` | Série temporal; parâmetro `localidade` com o código IBGE |

Detalhes em [Indicadores](../indicadores/README.md).

## Monitoramento

| Método | Rota | Descrição |
|--------|------|-----------|
| `GET` | `/api/monitoramento/regras` | Regras de alerta configuradas |
| `GET` | `/api/monitoramento/painel` | Totais por situação e severidade |
| `GET` | `/api/monitoramento/alertas` | Consulta paginada; filtros `situacao`, `severidade`, `uf`, `regra` |
| `POST` | `/api/monitoramento/avaliar` | Avalia todas as regras habilitadas |
| `POST` | `/api/monitoramento/regras/{codigo}/avaliar` | Avalia uma regra |
| `PATCH` | `/api/monitoramento/alertas/{id}` | Registra o desfecho da investigação |

Detalhes em [Monitoramento](../monitoramento/README.md).

## Relatórios

| Método | Rota | Descrição |
|--------|------|-----------|
| `GET` | `/api/relatorios` | Definições salvas |
| `GET` | `/api/relatorios/formatos` | Formatos com exportador implementado |
| `GET` | `/api/relatorios/{codigo}` | Detalha uma definição |
| `GET` | `/api/relatorios/{codigo}/previa` | Monta o relatório sem gerar arquivo |
| `GET` | `/api/relatorios/{codigo}/exportar?formato=` | Baixa `CSV`, `XLSX` ou `PDF` |
| `POST` | `/api/relatorios` | Cria uma definição |
| `DELETE` | `/api/relatorios/{codigo}` | Remove uma definição |

Detalhes em [Relatórios](../relatorios/README.md).
