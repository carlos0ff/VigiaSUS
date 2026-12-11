"""Equipe de agentes investigativos sobre o dossiê de uma investigação (dossie.py).

Cadeia de execução:

  1. Auditor financeiro      ┐
  2. Auditor de contratos    ├─ cada um sobre a sua fatia do dossiê
  3. Analista societário     ┘
  4. Analista de lavagem     ← recebe também os achados validados de 1 a 3
  5. Analista de evidências  ← confronta todos os achados, aponta contradições e lacunas
  6. Relator investigativo   ← redige o relatório final a partir do que sobrou da validação

Princípios (os mesmos de ia.py):

- Todo cálculo é feito em código (analysis.py e dossie.py). O modelo interpreta,
  não calcula: valores no relatório vêm do dossiê, com a conta exposta.
- Cada agente recebe um prompt montado a partir dos dados efetivamente
  encontrados: as tipologias sem dados no recorte são declaradas como lacuna,
  e um agente sem nenhum dado na sua área não chama o modelo.
- O modelo só vê dados pseudonimizados (PESSOA_001, EMPRESA_002...).
- Cada achado precisa citar referências que existiam no lote enviado. Achado
  sem lastro é rebaixado; texto que imputa crime ou culpa é descartado.
  Nenhuma pessoa ou empresa é classificada como criminosa.
- O analista de evidências só pode manter ou rebaixar a classe de um achado,
  nunca promovê-la.
"""
import hashlib
import json
import os

import requests

from analysis import amount, money
from connectors import SourceError
from dossie import higienizar_estrutura, registro_para_ia
from ia import IMPUTACOES, _sem_acento
from storage import encode

CLASSES = ("fato", "indicio", "hipotese", "inconclusivo")
ORDEM_CLASSE = {c: i for i, c in enumerate(CLASSES)}  # menor = mais forte
CRITICIDADES = ("baixa", "media", "alta", "critica")
ROTULOS_CLASSE = dict(fato="Fato documentado", indicio="Indício", hipotese="Hipótese", inconclusivo="Inconclusivo")

REGRAS = (
    "Regras obrigatórias: "
    "(1) use somente os dados deste lote; não presuma registros que não foram enviados; "
    "(2) classifique cada achado como 'fato' (mostrado diretamente por um registro), 'indicio' (apontado por um "
    "alerta calculado ou por cruzamento de registros, ainda não confirmado), 'hipotese' (explicação possível, não "
    "testada) ou 'inconclusivo'; "
    "(3) cite em 'referencias' os identificadores exatos ('id') dos registros, alertas ou cadastros que sustentam o "
    "achado; em 'entidades', os rótulos (PESSOA_..., EMPRESA_..., ENDERECO_...) ou códigos de órgão envolvidos; "
    "(4) na 'justificativa', explique tecnicamente o raciocínio: que dado, comparado com o quê, permite a conclusão; "
    "(5) nunca afirme crime, culpa, fraude, desvio ou lavagem como ocorridos, nem chame pessoas ou empresas de "
    "criminosas: descreva o padrão observado e o que falta para confirmá-lo ou afastá-lo; "
    "(6) não invente valores: cite os valores e cálculos já informados; "
    "(7) orçamento não executado não é dinheiro desviado; indicador de risco não é prova; "
    "(8) proponha diligências concretas (documento a obter, órgão a consultar, cruzamento a fazer). "
    "Responda somente com o JSON pedido, em português."
)

ESQUEMA_ACHADOS = {
    "type": "object",
    "properties": {
        "achados": {"type": "array", "items": {
            "type": "object",
            "properties": {
                "classe": {"type": "string", "enum": list(CLASSES)},
                "tipologia": {"type": "string"},
                "titulo": {"type": "string"},
                "texto": {"type": "string"},
                "justificativa": {"type": "string"},
                "criticidade": {"type": "string", "enum": list(CRITICIDADES)},
                "referencias": {"type": "array", "items": {"type": "string"}},
                "entidades": {"type": "array", "items": {"type": "string"}},
            },
            "required": ["classe", "tipologia", "titulo", "texto", "justificativa", "criticidade", "referencias"],
        }},
        "lacunas": {"type": "array", "items": {"type": "string"}},
        "diligencias": {"type": "array", "items": {"type": "string"}},
    },
    "required": ["achados", "lacunas", "diligencias"],
}

ESQUEMA_EVIDENCIAS = {
    "type": "object",
    "properties": {
        "avaliacoes": {"type": "array", "items": {
            "type": "object",
            "properties": {
                "achado": {"type": "string"},
                "parecer": {"type": "string", "enum": ["mantido", "rebaixado", "contraditorio", "insuficiente"]},
                "classeSugerida": {"type": "string", "enum": list(CLASSES)},
                "motivo": {"type": "string"},
            },
            "required": ["achado", "parecer", "classeSugerida", "motivo"],
        }},
        "contradicoes": {"type": "array", "items": {
            "type": "object",
            "properties": {"achados": {"type": "array", "items": {"type": "string"}}, "descricao": {"type": "string"}},
            "required": ["achados", "descricao"],
        }},
        "lacunas": {"type": "array", "items": {"type": "string"}},
        "diligencias": {"type": "array", "items": {"type": "string"}},
    },
    "required": ["avaliacoes", "contradicoes", "lacunas", "diligencias"],
}

ESQUEMA_RELATOR = {
    "type": "object",
    "properties": {
        "resumoExecutivo": {"type": "string"},
        "contextualizacao": {"type": "string"},
        "analiseFinanceira": {"type": "string"},
        "analiseContratos": {"type": "string"},
        "analiseRelacionamentos": {"type": "string"},
        "padroesSuspeitos": {"type": "array", "items": {
            "type": "object",
            "properties": {"titulo": {"type": "string"}, "descricao": {"type": "string"},
                           "achados": {"type": "array", "items": {"type": "string"}}},
            "required": ["titulo", "descricao", "achados"],
        }},
        "conclusaoTecnica": {"type": "string"},
        "recomendacoes": {"type": "array", "items": {"type": "string"}},
    },
    "required": ["resumoExecutivo", "contextualizacao", "analiseFinanceira", "analiseContratos",
                 "analiseRelacionamentos", "padroesSuspeitos", "conclusaoTecnica", "recomendacoes"],
}


# ─── Modelo (Ollama local) ──────────────────────────────────────────────────

def configuracao():
    url, modelo = os.getenv("INTELLIGENCE_AI_URL"), os.getenv("INTELLIGENCE_AI_MODEL")
    if not url or not modelo:
        raise SourceError("Configure o serviço de IA (INTELLIGENCE_AI_URL) e o modelo (INTELLIGENCE_AI_MODEL)")
    return dict(url=url.rstrip("/"), modelo=modelo, contexto=int(os.getenv("INTELLIGENCE_AI_CTX", "16384")),
                timeout=int(os.getenv("INTELLIGENCE_AI_TIMEOUT", "600")),
                caracteres=int(os.getenv("INTELLIGENCE_AI_CHARS", "36000")))


def chamar_ollama(sistema, usuario, esquema, limite, cfg):
    resposta = requests.post(
        cfg["url"] + "/api/chat",
        json=dict(model=cfg["modelo"], stream=False, format=esquema,
                  messages=[dict(role="system", content=sistema), dict(role="user", content=usuario)],
                  options=dict(temperature=0, num_predict=limite, num_ctx=cfg["contexto"])),
        timeout=(5, cfg["timeout"]), allow_redirects=False,
    )
    resposta.raise_for_status()
    return resposta.json()["message"]["content"]


# ─── Definição dos agentes 1 a 4 ────────────────────────────────────────────

# Cada tipologia declara de que tipos de registro ou alerta depende; sem eles, vira lacuna no prompt.
AGENTES = [
    dict(
        id="financeiro", numero=1, nome="Auditor financeiro", apelido="Lisbeth",
        papel="auditor financeiro de um órgão de controle externo, especialista em execução orçamentária e "
              "contabilidade pública (Lei 4.320/64, LRF, MCASP)",
        missao="Analise orçamento, despesas, empenhos, liquidações, pagamentos e diferenças contábeis.",
        registros={"ORCAMENTO_INICIAL", "ORCAMENTO_ATUALIZADO", "RECEITA_PREVISTA", "RECEITA_ARRECADADA",
                   "RECURSO_RECEBIDO", "EMPENHO", "LIQUIDACAO", "PAGAMENTO", "RESTOS_A_PAGAR",
                   "TOTAL_EMPENHO", "TOTAL_LIQUIDACAO", "TOTAL_PAGAMENTO", "TOTAL_ORCAMENTO_ATUALIZADO",
                   "TOTAL_RECEITA_ARRECADADA", "TOTAL_RECURSO_RECEBIDO"},
        alertas={"POSSIVEL_DUPLICIDADE", "DOCUMENTACAO_INCOMPLETA", "PAGO_ACIMA_LIQUIDACAO", "PAGO_ACIMA_CONTRATO",
                 "TOTAIS_CONCORRENTES", "CONCILIACAO_DIVERGENTE", "DIVERGENCIA_DESTINACAO"},
        tipologias={
            "pagamento_duplicado": ({"PAGAMENTO"}, "pagamentos repetidos ou incompatíveis"),
            "pagamento_sem_liquidacao": ({"PAGAMENTO", "LIQUIDACAO"}, "pagamento acima do liquidado ou sem liquidação"),
            "pagamento_acima_contratado": ({"PAGAMENTO", "CONTRATO"}, "pago além do valor contratado"),
            "execucao_orcamentaria_atipica": ({"ORCAMENTO_ATUALIZADO", "EMPENHO", "TOTAL_EMPENHO"},
                                              "execução, saldo de dotação ou restos a pagar incomuns"),
            "inconsistencia_contabil": ({"EMPENHO", "LIQUIDACAO", "PAGAMENTO", "TOTAL_PAGAMENTO"},
                                        "totais concorrentes, conciliação divergente, estágios fora de ordem"),
            "desvio_de_finalidade": ({"RECURSO_RECEBIDO", "PAGAMENTO"}, "destinação documentada diferente da prevista"),
        },
        limite=1800,
    ),
    dict(
        id="contratos", numero=2, nome="Auditor de contratos", apelido="Monk",
        papel="auditor de licitações e contratos públicos (Lei 14.133/2021 e Lei 8.666/93), com experiência em "
              "análise de preços e execução contratual",
        missao="Analise licitações, propostas, contratos, aditivos, preços e execução dos serviços.",
        registros={"CONTRATO", "LICITACAO", "ADITIVO", "ITEM", "OBRA", "FONTE_PLATAFORMA"},
        alertas={"PRECO_ATIPICO", "PRECO_ACIMA_REFERENCIA", "PAGAMENTO_ACIMA_MEDICAO", "POSSIVEL_FRACIONAMENTO",
                 "COMPETICAO_RESTRITA_RECORRENTE", "ADITIVOS_RECORRENTES", "CONCENTRACAO", "PAGO_ACIMA_CONTRATO",
                 "FORNECEDOR_SANCIONADO"},
        tipologias={
            "fracionamento": ({"CONTRATO", "LICITACAO"}, "contratações do mesmo objeto divididas para fugir da modalidade"),
            "sobrepreco": ({"CONTRATO", "ITEM"}, "preço unitário acima da referência ou da mediana do grupo"),
            "superfaturamento_quantitativo": ({"ITEM"}, "quantidade paga acima da medida ou recebida"),
            "direcionamento": ({"LICITACAO"}, "competição restrita, proposta única recorrente, vencedor constante"),
            "aditivos_excessivos": ({"ADITIVO"}, "aditivos recorrentes ou que alteram o objeto"),
            "concentracao_fornecedor": ({"CONTRATO", "PAGAMENTO"}, "concentração de contratos ou pagamentos"),
            "execucao_incompativel": ({"OBRA", "ITEM", "CONTRATO"}, "execução física ou entrega incompatível com o pago"),
            "fornecedor_sancionado": ({"SANCAO"}, "contrato com fornecedor que tinha sanção (CEIS/CNEP) vigente na data"),
            "fornecedor_em_outros_entes": ({"FONTE_PLATAFORMA"}, "o mesmo fornecedor em contratos e licitações de outros "
                                           "órgãos e municípios, coletados pelas fontes da plataforma"),
        },
        limite=1800,
    ),
    dict(
        id="societario", numero=3, nome="Analista societário", apelido="Mulder",
        papel="analista de inteligência especializado em estruturas societárias, beneficiário final e vínculos entre "
              "agentes públicos e fornecedores",
        missao="Construa a rede de empresas, sócios, administradores e relacionamentos documentados e identifique "
               "vínculos relevantes para a investigação.",
        registros={"EMPRESA", "ESTABELECIMENTO", "SOCIO", "ADMINISTRADOR", "AGENTE_PUBLICO", "CERTIDAO",
                   "SANCAO", "PEP", "FONTE_PLATAFORMA"},
        alertas={"VINCULO_SOCIO", "VINCULO_ADMINISTRADOR", "VINCULO_ENDERECO", "CONSTITUICAO_RECENTE",
                 "EMPRESA_RECENTE", "POSSIVEL_CONFLITO", "DIVERGENCIA_BENEFICIARIO", "FORNECEDOR_SANCIONADO"},
        tipologias={
            "rede_societaria": ({"SOCIO", "ADMINISTRADOR", "ESTABELECIMENTO"}, "empresas que compartilham sócios, "
                                "administradores ou endereço e disputam ou dividem contratos"),
            "empresa_de_fachada": ({"ESTABELECIMENTO", "EMPRESA"}, "constituição recente, endereço compartilhado, "
                                   "objeto incompatível, ausência de estrutura"),
            "conflito_de_interesses": ({"AGENTE_PUBLICO", "PEP"}, "agente público ou PEP com vínculo em fornecedor"),
            "nepotismo_favorecimento": ({"AGENTE_PUBLICO", "SOCIO"}, "vínculos familiares ou pessoais documentados "
                                        "entre contratante e contratado"),
            "fornecedor_sancionado": ({"SANCAO", "CERTIDAO"}, "fornecedor com sanção vigente ou certidão negativa"),
            "ocultacao_de_beneficiario": ({"SOCIO", "EMPRESA"}, "cadeias societárias que afastam o beneficiário final"),
            "presenca_em_outros_entes": ({"FONTE_PLATAFORMA"}, "empresa presente em vários entes públicos ou com "
                                         "sanção e contratos em outros municípios (fontes da plataforma)"),
        },
        limite=1800,
    ),
    dict(
        id="lavagem", numero=4, nome="Analista de lavagem", apelido="Conan",
        papel="analista de inteligência financeira com experiência nas tipologias de lavagem de dinheiro do COAF e do "
              "GAFI aplicadas a recursos públicos",
        missao="Procure padrões compatíveis com tipologias de lavagem, ocultação patrimonial e interposição de "
               "empresas, usando também os achados dos agentes anteriores.",
        registros={"PAGAMENTO", "PLANO_TRANSFERENCIA", "BENEFICIARIO", "RECURSO_RECEBIDO", "SOCIO", "EMPRESA"},
        alertas={"FLUXO_FINANCEIRO_CIRCULAR", "VARIACAO_PATRIMONIAL_A_CONCILIAR", "DIVERGENCIA_BENEFICIARIO",
                 "DIVERGENCIA_DESTINACAO", "CONCENTRACAO", "VINCULO_SOCIO", "VINCULO_ENDERECO"},
        tipologias={
            "interposicao_de_empresas": ({"SOCIO", "PAGAMENTO"}, "empresas intermediárias entre o recurso público e o "
                                         "beneficiário"),
            "fluxo_circular": ({"PAGAMENTO"}, "valores que vão e voltam entre as mesmas partes"),
            "fracionamento_de_pagamentos": ({"PAGAMENTO"}, "pagamentos repartidos em valores menores e próximos"),
            "incompatibilidade_patrimonial": ({"PATRIMONIO"}, "variação patrimonial superior aos ingressos declarados"),
            "ocultacao_de_beneficiario_final": ({"BENEFICIARIO", "SOCIO"}, "destinatário efetivo diferente do declarado"),
            "transferencia_sem_destinacao": ({"PLANO_TRANSFERENCIA", "RECURSO_RECEBIDO"}, "transferências sem destinação "
                                             "documentada"),
        },
        limite=1800,
    ),
]


# Nomes da equipe: detetives da ficção, cada um no papel que combina com ele, sempre ao lado do papel real.
#   Lisbeth (Millennium) segue o dinheiro nos extratos; Monk (Monk) não deixa passar uma cláusula;
#   Mulder (Arquivo X) vê as conexões escondidas; Conan (Detetive Conan) segue cada pista;
#   L (Death Note) só aceita o que se prova; Sherlock (Sherlock Holmes) junta tudo na conclusão.
EQUIPE = {
    "financeiro": ("Lisbeth", "Auditora financeira"),
    "contratos": ("Monk", "Auditor de contratos"),
    "societario": ("Mulder", "Analista societário"),
    "lavagem": ("Conan", "Analista de lavagem"),
    "evidencias": ("L", "Analista de evidências"),
    "relator": ("Sherlock", "Relator investigativo"),
}


def assinatura(agente_id):
    """'Lisbeth · Auditora financeira'."""
    apelido, papel = EQUIPE[agente_id]
    return f"{apelido} · {papel}"


def _tipos_presentes(dossie):
    tipos = set(dossie["quantidades"]["porTipo"])
    tipos |= {x["tipo"] for x in dossie["cadastros"]}
    if any("patrimonioFinal" in r for r in dossie["registros"]):
        tipos.add("PATRIMONIO")
    return tipos


def _presenca(dossie, limite=25):
    """Empresas da investigação que aparecem em outras fontes da plataforma: em quantas fontes, entes e com que valor."""
    plat = dossie.get("plataforma") or {}
    linhas = [dict(entidade=r, **v) for r, v in (plat.get("porEntidade") or {}).items()]
    linhas.sort(key=lambda x: (-x["entes"], -float(x["valor"] or 0)))
    return dict(fontesComDados=plat.get("fontesComDados"), fontesComOcorrencia=plat.get("fontesComOcorrencia"),
                empresas=linhas[:limite])


def _fatia(agente, dossie, ps, cfg, anteriores):
    """Dados do agente, pseudonimizados e dentro do orçamento de caracteres."""
    registros = [r for r in dossie["registros"] if r["tipo"] in agente["registros"]]
    # Os maiores valores primeiro: quando o lote não cabe, ficam de fora os registros menores.
    registros.sort(key=lambda r: -abs(amount(r["valor"])) if r.get("valor") else 0)
    # Os alertas mais fortes primeiro (confiança, depois valor): se o lote não couber, saem os fracos.
    peso = {"alto": 0, "moderado": 1, "baixo": 2}
    alertas = sorted((a for a in dossie["alertas"] if a["tipo"] in agente["alertas"]),
                     key=lambda a: (peso.get(a.get("confianca"), 3), -abs(amount(a["valor"])) if a.get("valor") else 0))
    # Ocorrências em outras fontes: primeiro as de outros contratos (não o próprio), e as de maior valor.
    cadastros = sorted((x for x in dossie["cadastros"] if x["tipo"] in agente["registros"]),
                       key=lambda x: (x["tipo"] == "FONTE_PLATAFORMA", bool(x.get("mesmoContrato")),
                                      -float(x.get("valor") or 0) if x["tipo"] == "FONTE_PLATAFORMA" else 0))
    contexto = {}
    if agente["id"] == "financeiro":
        contexto = dict(orcamento=dossie["orcamento"], totais=dossie["financeiro"]["totais"],
                        serieMensal=dossie["financeiro"]["serieMensal"][-36:],
                        contratoVersusPago=dossie["financeiro"]["contratos"][:30])
    elif agente["id"] == "contratos":
        contexto = dict(concentracao=sorted(dossie["concentracao"], key=lambda c: -float(c["percentual"]))[:30],
                        presencaEmOutrasFontes=_presenca(dossie),
                        contratoVersusPago=dossie["financeiro"]["contratos"][:40])
    elif agente["id"] == "societario":
        contexto = dict(presencaEmOutrasFontes=_presenca(dossie),
                        entidades=sorted(dossie["entidades"].values(), key=lambda e: -e["quantidadeRegistros"])[:80],
                        vinculos=[a for a in dossie["rede"]["arestas"] if a["tipo"] != "contratou"][:200],
                        indicadoresDeRisco=[r for r in dossie["riscos"] if r["pontuacao"]][:30])
    elif agente["id"] == "lavagem":
        multipapel = [e for e in dossie["entidades"].values() if len(e["papeis"]) > 1]
        contexto = dict(entidadesComMaisDeUmPapel=multipapel[:60],
                        vinculos=dossie["rede"]["arestas"][:200],
                        achadosDosAgentesAnteriores=[{k: a[k] for k in ("id", "agente", "classe", "tipologia", "titulo",
                                                                         "referencias", "entidades")}
                                                     for a in anteriores][:60])
    lote = dict(contexto=higienizar_estrutura(contexto, ps),
                alertasCalculados=higienizar_estrutura(alertas, ps),
                cadastrosOficiais=higienizar_estrutura(cadastros, ps),
                registros=[registro_para_ia(r, ps) for r in registros])
    _caber(lote, cfg["caracteres"])
    total = len(registros)
    omitidos = total - len(lote["registros"])
    permitidas = {r["id"] for r in lote["registros"]} | {a["id"] for a in lote["alertasCalculados"]}
    permitidas |= {x["id"] for x in lote["cadastrosOficiais"]}
    # Alertas citam registros de suporte que também podem ser referenciados.
    permitidas |= {d for a in lote["alertasCalculados"] for d in a.get("documentos", [])}
    permitidas |= {r for a in anteriores for r in a["referencias"]}
    return lote, permitidas, omitidos, len(alertas) - len(lote["alertasCalculados"])


MINIMO_REGISTROS = 12
MINIMO_ALERTAS = 8


def _tam(x):
    return len(json.dumps(x, ensure_ascii=False))


def _enxugar(obj):
    """Listas de referências viram as três primeiras: o modelo precisa do exemplo, não de todas."""
    if isinstance(obj, list):
        return [_enxugar(x) for x in obj]
    if isinstance(obj, dict):
        return {k: (v[:3] if k in ("referencias", "documentos", "evidencias", "sinais", "registros") and isinstance(v, list)
                    else _enxugar(v)) for k, v in obj.items()}
    return obj


def _caber(lote, orcamento):
    """Divide o orçamento: contexto até 40%, alertas até 25%, o resto para registros (com um mínimo garantido).

    Sem isso, um contexto grande (tabela de contratos, rede) consumia o orçamento inteiro e o agente
    recebia zero registros, como aconteceu com o modelo pequeno em CPU.
    """
    lote["contexto"] = _enxugar(lote["contexto"])
    while _tam(lote["contexto"]) > orcamento * 0.4:
        listas = [(k, v) for k, v in lote["contexto"].items() if isinstance(v, list) and len(v) > 1]
        if not listas:
            break
        k, v = max(listas, key=lambda kv: _tam(kv[1]))
        lote["contexto"][k] = v[:max(1, int(len(v) * 0.7))]
    while _tam(lote["alertasCalculados"]) > orcamento * 0.25 and len(lote["alertasCalculados"]) > MINIMO_ALERTAS:
        lote["alertasCalculados"] = lote["alertasCalculados"][:max(MINIMO_ALERTAS, int(len(lote["alertasCalculados"]) * 0.7))]
    while _tam(lote) > orcamento and len(lote["registros"]) > MINIMO_REGISTROS:
        lote["registros"] = lote["registros"][:max(MINIMO_REGISTROS, int(len(lote["registros"]) * 0.7))]
    while _tam(lote) > orcamento and len(lote["cadastrosOficiais"]) > MINIMO_ALERTAS:
        lote["cadastrosOficiais"] = lote["cadastrosOficiais"][:max(MINIMO_ALERTAS, int(len(lote["cadastrosOficiais"]) * 0.7))]


def montar_prompt(agente, dossie, lote, omitidos):
    """Prompt específico da investigação: objeto, recorte, dados encontrados e tipologias avaliáveis."""
    presentes = _tipos_presentes(dossie)
    avaliaveis, sem_dados = [], []
    for nome, (necessarios, descricao) in agente["tipologias"].items():
        (avaliaveis if necessarios & presentes else sem_dados).append(f"- {nome}: {descricao}")
    foco = dossie["foco"]
    recorte = ("toda a investigação" if foco.get("tipo") == "investigacao"
               else f"o alvo selecionado ({foco['tipo']}) e os registros ligados a ele em até dois saltos")
    q = dossie["quantidades"]
    sistema = (f"Você é {agente['apelido']}, o Agente {agente['numero']} — {agente['nome']}: {agente['papel']}. "
               f"{agente['missao']} "
               + REGRAS)
    usuario = "\n".join([
        f"Investigação: {dossie['objeto']}",
        f"Recorte analisado: {recorte}.",
        f"Base do recorte: {q['registros']} registros de {len(q['porFonte'])} fonte(s) "
        f"({', '.join(f'{k}: {v}' for k, v in q['porFonte'].items())}); {q['alertas']} alertas calculados; "
        f"{q['entidades']} pessoas e empresas; {q['orgaos']} órgãos; {q['cadastros']} registros de sanção/PEP.",
        f"Neste lote para você: {len(lote['registros'])} registros"
        + (f" (outros {omitidos} de menor valor ficaram de fora por limite de contexto)" if omitidos else "")
        + f", {len(lote['alertasCalculados'])} alertas calculados e {len(lote['cadastrosOficiais'])} cadastros oficiais.",
        "",
        "Tipologias que os dados permitem avaliar:",
        *(avaliaveis or ["- nenhuma"]),
        "",
        "Tipologias SEM dados neste recorte (não conclua nada sobre elas; registre-as em 'lacunas' se forem "
        "relevantes ao objeto):",
        *(sem_dados or ["- nenhuma"]),
        "",
        "Use em 'tipologia' um dos nomes acima. Produza até 8 achados, do mais grave ao menos grave. "
        "Valores monetários estão em reais nominais, como texto decimal.",
        "",
        "Dados (JSON): " + json.dumps(lote, ensure_ascii=False),
    ])
    return sistema, usuario


# ─── Validação ──────────────────────────────────────────────────────────────

def _imputa(*textos):
    return any(IMPUTACOES.search(_sem_acento(t)) or IMPUTACOES.search(t) for t in textos if t)


def validar_achados(bruto, agente, permitidas, ids_registros, entidades_validas):
    """Confere formato, referências, entidades, classe e linguagem. Devolve (achados, lacunas, diligencias, descartes)."""
    try:
        dados = json.loads(bruto)
        itens = dados["achados"]
        if not isinstance(itens, list):
            raise ValueError
    except (ValueError, KeyError, TypeError):
        texto = str(bruto).strip()[:2000]
        return [], [], [], [dict(agente=agente["id"], motivo="resposta fora do formato estruturado", texto=texto)]
    lacunas = [str(x).strip() for x in dados.get("lacunas", []) if str(x).strip()][:15]
    diligencias = [str(x).strip() for x in dados.get("diligencias", []) if str(x).strip()][:15]
    achados, descartes, vistos = [], [], set()
    for a in itens[:12]:
        if not isinstance(a, dict):
            continue
        titulo, texto = str(a.get("titulo", "")).strip()[:200], str(a.get("texto", "")).strip()[:2000]
        justificativa = str(a.get("justificativa", "")).strip()[:2000]
        if not (titulo or texto):
            continue
        if _imputa(titulo, texto, justificativa):
            descartes.append(dict(agente=agente["id"], motivo="texto imputa conduta; a qualificação cabe ao revisor",
                                  texto=titulo + " — " + texto))
            continue
        refs = [str(r) for r in a.get("referencias", []) if isinstance(r, (str, int))]
        validas = list(dict.fromkeys(r for r in refs if r in permitidas))
        invalidas = [r for r in refs if r not in permitidas]
        if invalidas:
            descartes.append(dict(agente=agente["id"], motivo="referências inexistentes no lote foram removidas",
                                  texto=titulo, referencias=invalidas[:20]))
        entidades = [str(e) for e in a.get("entidades", []) if str(e) in entidades_validas]
        classe = _sem_acento(str(a.get("classe", ""))).lower().strip()
        classe = classe if classe in CLASSES else "inconclusivo"
        original = classe
        if classe == "fato" and not any(r in ids_registros for r in validas):
            # Fato precisa de registro direto; alerta calculado sustenta no máximo um indício.
            classe = "indicio" if validas else "inconclusivo"
        if classe == "indicio" and not validas:
            classe = "inconclusivo"
        if classe != original:
            descartes.append(dict(agente=agente["id"], motivo=f"{original} sem lastro suficiente; rebaixado a {classe}",
                                  texto=titulo))
        criticidade = str(a.get("criticidade", "")).lower().replace("é", "e")
        criticidade = criticidade if criticidade in CRITICIDADES else "media"
        if classe in ("hipotese", "inconclusivo") and criticidade in ("alta", "critica"):
            criticidade = "media"  # sem lastro, não se sustenta criticidade alta
        tipologia = str(a.get("tipologia", "")).strip()
        tipologia = tipologia if tipologia in agente.get("tipologias", {}) else "outra"
        chave = (_sem_acento(titulo).lower(), tuple(sorted(validas)))
        if chave in vistos:
            continue  # o mesmo achado repetido pelo modelo
        vistos.add(chave)
        ident = hashlib.sha256(encode([agente["id"], titulo, texto, validas])).hexdigest()[:16]
        achados.append(dict(id=f"{agente['id'][:3].upper()}-{ident}", agente=agente["id"], agenteNome=assinatura(agente["id"]),
                            classe=classe, classeOriginal=original, tipologia=tipologia, titulo=titulo, texto=texto,
                            justificativa=justificativa, criticidade=criticidade, referencias=validas,
                            entidades=entidades))
    return achados, lacunas, diligencias, descartes


# ─── Agente 5: evidências ───────────────────────────────────────────────────

NOMES_ALERTA = {
    "FORNECEDOR_SANCIONADO": "Contrato com fornecedor sancionado",
    "PAGO_ACIMA_CONTRATO": "Pagamento acima do valor contratado",
    "PAGO_ACIMA_LIQUIDACAO": "Pagamento acima do liquidado",
    "POSSIVEL_DUPLICIDADE": "Possível pagamento duplicado",
    "PRECO_ACIMA_REFERENCIA": "Preço acima da referência",
    "PAGAMENTO_ACIMA_MEDICAO": "Pagamento acima da medição",
    "VARIACAO_PATRIMONIAL_A_CONCILIAR": "Variação patrimonial a conciliar",
    "DIVERGENCIA_BENEFICIARIO": "Beneficiário efetivo diferente do declarado",
}


def achados_do_sistema(dossie, ps, achados, limite=10):
    """Alertas calculados com confiança alta viram achados (indício) das regras automáticas."""
    ja_citados = {r for a in achados for r in a["referencias"]}
    saida = []
    fortes = sorted((a for a in dossie["alertas"] if a.get("confianca") == "alto"),
                    key=lambda a: -abs(amount(a["valor"])) if a.get("valor") else 0)
    for al in fortes[:limite]:
        nome = NOMES_ALERTA.get(al["tipo"], al["tipo"].replace("_", " ").capitalize())
        valor = ""
        if al.get("valor"):
            inteiro, _, cent = f"{abs(amount(al['valor'])):.2f}".partition(".")
            valor = f" (R$ {int(inteiro):,}".replace(",", ".") + f",{cent})"
        entidades = [ps.mapa[e] for e in al.get("entidades", []) if e in ps.mapa]
        saida.append(dict(
            id="SIS-" + al["id"][:16], agente="sistema", agenteNome="Regras automáticas", classe="indicio",
            classeOriginal="indicio", tipologia=al["tipo"].lower(), titulo=nome + valor,
            texto=al["descricao"] + (" Já apontado por um agente." if al["id"] in ja_citados else ""),
            justificativa=("Alerta calculado pelo sistema (" + al["tipo"] + ") a partir dos registros citados; "
                           "não depende do modelo de IA. " + (al.get("calculo") or "")).strip(),
            criticidade="alta", referencias=[al["id"]] + [d for d in al["documentos"] if d in
                                                          {r["id"] for r in dossie["registros"]} | {x["id"] for x in dossie["cadastros"]}][:10],
            entidades=entidades, diligencia=al.get("diligencia")))
    return saida


def _checagens(achados, dossie):
    """Confronto determinístico: lastro, fontes, divergências de conciliação e classes conflitantes."""
    por_id = {r["id"]: r for r in dossie["registros"]}
    alertas = {a["id"]: a for a in dossie["alertas"]}
    cadastros = {x["id"]: x for x in dossie["cadastros"]}
    divergentes = {d for a in dossie["alertas"] if a["tipo"] == "CONCILIACAO_DIVERGENTE" for d in a["documentos"]}
    saida, contradicoes = {}, []
    for a in achados:
        registros = {r for r in a["referencias"] if r in por_id}
        registros |= {d for r in a["referencias"] if r in alertas for d in alertas[r]["documentos"]}
        fontes = {por_id[r]["fonte"] for r in registros if r in por_id} | {
            cadastros[r]["fonte"] for r in a["referencias"] if r in cadastros}
        evidencias = {por_id[r]["evidencia"] for r in registros if r in por_id}
        notas = []
        if not a["referencias"]:
            notas.append("sem referência verificável")
        if fontes == {"documental"}:
            notas.append("sustentado só por documento enviado manualmente, sem fonte oficial")
        if len(fontes) == 1 and a["criticidade"] in ("alta", "critica"):
            notas.append("criticidade alta com uma única fonte: corroborar em fonte independente")
        if registros & divergentes:
            notas.append("usa registros cujas fontes divergem entre si (CONCILIACAO_DIVERGENTE)")
        saida[a["id"]] = dict(fontes=sorted(fontes), evidencias=len(evidencias), registros=len(registros), notas=notas)
    vistos = {}
    for a in achados:
        for r in a["referencias"]:
            vistos.setdefault(r, []).append(a)
    for r, lista in vistos.items():
        classes = {x["classe"] for x in lista}
        if "fato" in classes and "inconclusivo" in classes:
            contradicoes.append(dict(achados=sorted({x["id"] for x in lista}), origem="checagem automática",
                                     descricao=f"O registro {r} sustenta um fato para um agente e é inconclusivo para outro."))
    return saida, contradicoes


def agente_evidencias(achados, dossie, lacunas, cfg, chamar):
    checagens, contradicoes = _checagens(achados, dossie)
    resultado = dict(checagens=checagens, contradicoes=contradicoes, avaliacoes=[], lacunas=[], diligencias=[],
                     descartes=[], situacao="sem achados" if not achados else "concluido")
    if not achados:
        return resultado, None
    resumo = [dict(id=a["id"], agente=a["agenteNome"], classe=a["classe"], tipologia=a["tipologia"],
                   criticidade=a["criticidade"], titulo=a["titulo"], texto=a["texto"][:600],
                   justificativa=a["justificativa"][:600], referencias=len(a["referencias"]),
                   **checagens[a["id"]]) for a in achados]
    sistema = ("Você é L, o Agente 5 — Analista de evidências de um órgão de controle. Verifique a consistência dos "
               "achados dos agentes 1 a 4, procure contradições entre eles e identifique lacunas. Para cada achado, "
               "diga se a classe se sustenta ('mantido'), se deve ser rebaixada ('rebaixado'), se conflita com outro "
               "('contraditorio') ou se o lastro é insuficiente ('insuficiente'). Você pode manter ou rebaixar a "
               "classe, nunca promovê-la. Considere as checagens automáticas (fontes, evidências, notas). " + REGRAS)
    usuario = ("Investigação: " + dossie["objeto"] + "\nLacunas já conhecidas: " + json.dumps(lacunas, ensure_ascii=False)
               + "\nContradições já detectadas: " + json.dumps(contradicoes, ensure_ascii=False)
               + "\nAchados (JSON): " + json.dumps(resumo, ensure_ascii=False))
    bruto = chamar(sistema, usuario, ESQUEMA_EVIDENCIAS, 2000, cfg)
    try:
        dados = json.loads(bruto)
    except ValueError:
        resultado["situacao"] = "resposta fora do formato"
        resultado["descartes"].append(dict(agente="evidencias", motivo="resposta fora do formato estruturado",
                                           texto=str(bruto)[:2000]))
        return resultado, dict(sistema=sistema, usuario=usuario)
    ids = {a["id"]: a for a in achados}
    for av in dados.get("avaliacoes", []) if isinstance(dados.get("avaliacoes"), list) else []:
        if not isinstance(av, dict) or av.get("achado") not in ids:
            continue
        motivo = str(av.get("motivo", "")).strip()[:1000]
        if _imputa(motivo):
            continue
        alvo = ids[av["achado"]]
        sugerida = av.get("classeSugerida") if av.get("classeSugerida") in CLASSES else alvo["classe"]
        if ORDEM_CLASSE[sugerida] < ORDEM_CLASSE[alvo["classe"]]:
            sugerida = alvo["classe"]  # não promove
        parecer = av.get("parecer") if av.get("parecer") in ("mantido", "rebaixado", "contraditorio", "insuficiente") else "mantido"
        resultado["avaliacoes"].append(dict(achado=alvo["id"], parecer=parecer, classeAnterior=alvo["classe"],
                                            classeFinal=sugerida, motivo=motivo))
    for c in dados.get("contradicoes", []) if isinstance(dados.get("contradicoes"), list) else []:
        if isinstance(c, dict):
            envolvidos = [x for x in c.get("achados", []) if x in ids]
            descricao = str(c.get("descricao", "")).strip()[:1000]
            if envolvidos and descricao and not _imputa(descricao):
                resultado["contradicoes"].append(dict(achados=envolvidos, descricao=descricao, origem="agente 5"))
    resultado["lacunas"] = [str(x).strip()[:500] for x in dados.get("lacunas", []) if str(x).strip()][:15]
    resultado["diligencias"] = [str(x).strip()[:500] for x in dados.get("diligencias", []) if str(x).strip()][:15]
    return resultado, dict(sistema=sistema, usuario=usuario)


def aplicar_avaliacoes(achados, evidencias):
    """Aplica os rebaixamentos do agente 5 e anexa o parecer a cada achado."""
    por_achado = {av["achado"]: av for av in evidencias["avaliacoes"]}
    for a in achados:
        av = por_achado.get(a["id"])
        a["checagem"] = evidencias["checagens"].get(a["id"])
        if av:
            a["parecerEvidencias"] = dict(parecer=av["parecer"], motivo=av["motivo"])
            if ORDEM_CLASSE[av["classeFinal"]] > ORDEM_CLASSE[a["classe"]]:
                a["classe"] = av["classeFinal"]
                if a["criticidade"] in ("alta", "critica") and a["classe"] in ("hipotese", "inconclusivo"):
                    a["criticidade"] = "media"
    return achados


# ─── Agente 6: relator ──────────────────────────────────────────────────────

def agente_relator(achados, evidencias, dossie, lacunas, cfg, chamar):
    q = dossie["quantidades"]
    resumo = [dict(id=a["id"], agente=a["agenteNome"], classe=a["classe"], tipologia=a["tipologia"],
                   criticidade=a["criticidade"], titulo=a["titulo"], texto=a["texto"][:500],
                   parecer=(a.get("parecerEvidencias") or {}).get("parecer"))
              for a in sorted(achados, key=lambda x: (ORDEM_CLASSE[x["classe"]], -CRITICIDADES.index(x["criticidade"])))]
    numeros = dict(quantidades=q, totais=dossie["financeiro"]["totais"],
                   maioresRiscos=[{k: r[k] for k in ("entidade", "pontuacao", "nivel")} for r in dossie["riscos"][:10]
                                  if r["pontuacao"]])
    sistema = ("Você é Sherlock, o Agente 6 — Relator investigativo de um órgão de controle. Consolide os resultados da equipe "
               "num relatório técnico, sóbrio e verificável. Use apenas os achados listados, preserve a classe de cada "
               "um (fato, indício, hipótese, inconclusivo) e cite os identificadores dos achados entre colchetes, como "
               "[FIN-abc123]. Diferencie explicitamente fatos comprovados de indícios e hipóteses. " + REGRAS)
    usuario = ("Investigação: " + dossie["objeto"] + "\nNúmeros calculados: " + json.dumps(numeros, ensure_ascii=False)
               + "\nContradições: " + json.dumps(evidencias["contradicoes"], ensure_ascii=False)
               + "\nLacunas: " + json.dumps(lacunas, ensure_ascii=False)
               + "\nAchados validados (JSON): " + json.dumps(resumo, ensure_ascii=False))
    bruto = chamar(sistema, usuario, ESQUEMA_RELATOR, 3000, cfg)
    descartes = []
    try:
        dados = json.loads(bruto)
        if not isinstance(dados, dict):
            raise ValueError
    except ValueError:
        return dict(situacao="resposta fora do formato"), [dict(agente="relator", motivo="resposta fora do formato",
                                                                texto=str(bruto)[:2000])], dict(sistema=sistema, usuario=usuario)
    ids = {a["id"] for a in achados}
    texto = {}
    for campo in ("resumoExecutivo", "contextualizacao", "analiseFinanceira", "analiseContratos",
                  "analiseRelacionamentos", "conclusaoTecnica"):
        valor = str(dados.get(campo, "")).strip()[:6000]
        if _imputa(valor):
            descartes.append(dict(agente="relator", motivo=f"'{campo}' imputava conduta e foi omitido", texto=valor))
            valor = "Trecho omitido na validação: o texto gerado imputava conduta. Ver descartes."
        texto[campo] = valor
    padroes = []
    for p in dados.get("padroesSuspeitos", []) if isinstance(dados.get("padroesSuspeitos"), list) else []:
        if not isinstance(p, dict):
            continue
        titulo, descricao = str(p.get("titulo", "")).strip()[:200], str(p.get("descricao", "")).strip()[:2000]
        vinculados = [x for x in p.get("achados", []) if x in ids]
        if not vinculados:
            descartes.append(dict(agente="relator", motivo="padrão sem achado validado que o sustente", texto=titulo))
            continue
        if _imputa(titulo, descricao):
            descartes.append(dict(agente="relator", motivo="padrão imputava conduta", texto=titulo))
            continue
        padroes.append(dict(titulo=titulo, descricao=descricao, achados=vinculados))
    recomendacoes = [str(r).strip()[:600] for r in dados.get("recomendacoes", []) if str(r).strip() and not _imputa(str(r))][:20]
    return dict(situacao="concluido", padroesSuspeitos=padroes, recomendacoes=recomendacoes, **texto), descartes, \
        dict(sistema=sistema, usuario=usuario)


# ─── Relatório final (15 seções) ────────────────────────────────────────────

AVISO = ("Relatório gerado por agentes de IA a partir de dados públicos e documentos da investigação, com cálculos "
         "feitos pelo sistema. Indicadores de risco e indícios não são prova de irregularidade e nenhuma pessoa ou "
         "empresa é aqui qualificada como autora de crime. Fatos, indícios, hipóteses e pontos inconclusivos estão "
         "separados; todo apontamento depende de validação por revisor humano e das diligências indicadas.")


def _evidencias_por_achado(achados, dossie):
    por_id = {r["id"]: r for r in dossie["registros"]}
    alertas = {a["id"]: a for a in dossie["alertas"]}
    cadastros = {x["id"]: x for x in dossie["cadastros"]}
    evid = {e["id"]: e for e in dossie["evidencias"]}
    saida = []
    for a in achados:
        itens = []
        for ref in a["referencias"]:
            if ref in por_id:
                r = por_id[ref]
                e = evid.get(r["evidencia"], {})
                itens.append(dict(referencia=ref, natureza="registro", tipo=r["tipo"], fonte=r["fonte"],
                                  data=r.get("data"), valor=r.get("valor"), origem=e.get("origem"),
                                  sha256=e.get("sha256"), coletadoEm=e.get("coletadoEm"), evidencia=r["evidencia"]))
            elif ref in alertas:
                al = alertas[ref]
                itens.append(dict(referencia=ref, natureza="alerta calculado", tipo=al["tipo"], fontes=al["fontes"],
                                  valor=al.get("valor"), calculo=al.get("calculo"), registros=al["documentos"][:20]))
            elif ref in cadastros:
                c = cadastros[ref]
                itens.append(dict(referencia=ref, natureza="registro de fonte da plataforma" if c["tipo"] == "FONTE_PLATAFORMA"
                                  else "cadastro oficial", tipo=c["tipo"], fonte=c["fonte"],
                                  origem=c.get("origem"), sha256=c.get("sha256"), coletadoEm=c.get("coletadoEm")))
        saida.append(dict(achado=a["id"], titulo=a["titulo"], classe=a["classe"], evidencias=itens))
    return saida


def montar_relatorio(dossie, achados, evidencias, relator, lacunas, diligencias, agentes_execucao):
    """As 15 seções: o texto vem dos agentes; tabelas, valores e evidências vêm do dossiê."""
    q = dossie["quantidades"]
    por_classe = {c: [a["id"] for a in achados if a["classe"] == c] for c in CLASSES}
    contratos = [r for r in dossie["registros"] if r["tipo"] in ("CONTRATO", "LICITACAO", "ADITIVO",
                                                                  "PLANO_TRANSFERENCIA", "OBRA")]
    alertas_valor = [dict(alerta=a["id"], tipo=a["tipo"], valor=a["valor"], calculo=a.get("calculo"),
                          registros=a["documentos"][:20]) for a in dossie["alertas"] if a.get("valor")]
    total_alertas = money(sum((amount(x["valor"]) for x in alertas_valor), start=amount("0"))) if alertas_valor else None
    fontes = []
    for s in dossie["consultas"]:
        fontes.append(dict(fonte=s["fonte"], filtros=s.get("filtros"), quantidade=s.get("quantidade"),
                           consultaEfetiva=s.get("consultaEfetiva")))
    rel = relator or {}
    secoes = [
        dict(numero=1, titulo="Resumo executivo", texto=rel.get("resumoExecutivo", ""),
             dados=dict(registros=q["registros"], alertas=q["alertas"], achados=len(achados),
                        porClasse={c: len(v) for c, v in por_classe.items()})),
        dict(numero=2, titulo="Identificação dos envolvidos e entidades relacionadas",
             dados=dict(entidades=sorted(dossie["entidades"].values(), key=lambda e: -e["quantidadeRegistros"]),
                        orgaos=list(dossie["orgaos"].values()))),
        dict(numero=3, titulo="Contextualização dos fatos", texto=rel.get("contextualizacao", ""),
             dados=dict(objeto=dossie["objeto"], foco=dossie["foco"])),
        dict(numero=4, titulo="Fontes de dados consultadas",
             dados=dict(consultas=fontes, evidencias=dossie["evidencias"],
                        cadastros=sorted({(x["cadastro"], x.get("origem") or "", x.get("referencia") or "")
                                          for x in dossie["cadastros"] if x["tipo"] in ("SANCAO", "PEP")}),
                        plataforma=dossie.get("plataforma"), porFonte=q["porFonte"])),
        dict(numero=5, titulo="Análise financeira e patrimonial", texto=rel.get("analiseFinanceira", ""),
             dados=dict(orcamento=dossie["orcamento"], totais=dossie["financeiro"]["totais"],
                        serieMensal=dossie["financeiro"]["serieMensal"]),
             achados=[a["id"] for a in achados if a["agente"] in ("financeiro", "lavagem")]),
        dict(numero=6, titulo="Contratos e recursos públicos envolvidos", texto=rel.get("analiseContratos", ""),
             dados=dict(contratoVersusPago=dossie["financeiro"]["contratos"], concentracao=dossie["concentracao"],
                        registros=[{k: r.get(k) for k in ("id", "tipo", "contrato", "licitacao", "orgao", "fornecedor",
                                                          "data", "valor", "descricao", "modalidade")}
                                   for r in contratos][:300]),
             achados=[a["id"] for a in achados if a["agente"] == "contratos"]),
        dict(numero=7, titulo="Mapeamento de relacionamentos entre pessoas e empresas",
             texto=rel.get("analiseRelacionamentos", ""), dados=dossie["rede"],
             achados=[a["id"] for a in achados if a["agente"] == "societario"]),
        dict(numero=8, titulo="Possíveis indícios de irregularidades",
             achados=por_classe["fato"] + por_classe["indicio"],
             dados=dict(alertasCalculados=[{k: a[k] for k in ("id", "tipo", "categoria", "descricao", "confianca",
                                                              "valor", "documentos")} for a in dossie["alertas"]])),
        dict(numero=9, titulo="Padrões suspeitos identificados", dados=dict(padroes=rel.get("padroesSuspeitos", []))),
        dict(numero=10, titulo="Linha do tempo dos acontecimentos", dados=dict(eventos=dossie["linhaDoTempo"][:500])),
        dict(numero=11, titulo="Valores financeiros envolvidos e cálculos demonstráveis",
             dados=dict(totais=dossie["financeiro"]["totais"], alertasComValor=alertas_valor,
                        somaDosValoresApontados=total_alertas,
                        observacao="A soma dos valores apontados agrega alertas distintos e pode contar o mesmo "
                                   "recurso mais de uma vez; não é estimativa de prejuízo.")),
        dict(numero=12, titulo="Evidências que sustentam cada apontamento",
             dados=dict(porAchado=_evidencias_por_achado(achados, dossie))),
        dict(numero=13, titulo="Indicadores de risco e classificação de criticidade",
             dados=dict(entidades=dossie["riscos"],
                        criticidade={c: sum(a["criticidade"] == c for a in achados) for c in CRITICIDADES},
                        metodo="Pontuação 0–100 por entidade: alertas calculados que a envolvem (peso por confiança: "
                               "baixo 6, moderado 12, alto 18), sanção (25 vigente / 10 encerrada, metade se a "
                               "correspondência não for por documento) e PEP (8). Mede a concentração de sinais, não culpa.")),
        dict(numero=14, titulo="Lacunas de informação e diligências complementares",
             dados=dict(lacunas=lacunas, diligencias=diligencias, contradicoes=evidencias.get("contradicoes", []))),
        dict(numero=15, titulo="Conclusão técnica e recomendações", texto=rel.get("conclusaoTecnica", ""),
             dados=dict(recomendacoes=rel.get("recomendacoes", []))),
    ]
    return dict(aviso=AVISO, secoes=secoes, achados=achados, legenda=ROTULOS_CLASSE, agentes=agentes_execucao,
                investigacao=dossie["investigacao"], versao=dossie["versao"], objeto=dossie["objeto"],
                foco=dossie["foco"])


# ─── Orquestração ───────────────────────────────────────────────────────────

def executar(dossie, ps, chamar=None, progresso=lambda etapa, pct: None):
    """Roda a equipe e devolve (relatorio pseudonimizado, envio) — envio = o que foi mandado ao modelo."""
    cfg = configuracao()
    chamar = chamar or chamar_ollama
    # O objeto é escrito pelo analista e pode citar nomes ou documentos: vai mascarado ao modelo.
    objeto_original = dossie["objeto"]
    dossie = dict(dossie, objeto=ps.substituir(objeto_original))
    ids_registros = {r["id"] for r in dossie["registros"]} | {x["id"] for x in dossie["cadastros"]}
    entidades_validas = set(ps.identidade) | set(dossie["orgaos"])
    achados, lacunas, diligencias, descartes, envio, execucao = [], list(dossie["lacunas"]), [], [], [], []
    presentes = _tipos_presentes(dossie)

    for i, agente in enumerate(AGENTES):
        progresso(f"Agente {agente['numero']} — {assinatura(agente['id'])}", 10 + i * 18)
        relevantes = (agente["registros"] & presentes) or any(a["tipo"] in agente["alertas"] for a in dossie["alertas"])
        if not relevantes:
            lacunas.append(f"{agente['nome']}: o recorte não tem dados da área "
                           f"({', '.join(sorted(agente['registros'])[:6])}…); análise não realizada.")
            execucao.append(dict(agente=agente["id"], nome=assinatura(agente["id"]), situacao="sem dados", achados=0))
            continue
        lote, permitidas, omitidos, alertas_omitidos = _fatia(agente, dossie, ps, cfg, achados)
        if omitidos or alertas_omitidos:
            lacunas.append(f"{agente['nome']}: {omitidos} registro(s) e {alertas_omitidos} alerta(s) de menor valor "
                           "não couberam no contexto do modelo; refaça a análise com um alvo mais específico.")
        sistema, usuario = montar_prompt(agente, dossie, lote, omitidos)
        envio.append(dict(agente=agente["id"], sistema=sistema, usuario=usuario))
        try:
            bruto = chamar(sistema, usuario, ESQUEMA_ACHADOS, agente["limite"], cfg)
        except (requests.RequestException, KeyError, ValueError) as e:
            execucao.append(dict(agente=agente["id"], nome=assinatura(agente["id"]), situacao="falhou", erro=str(e)[:300],
                                 achados=0))
            lacunas.append(f"{agente['nome']}: falha na chamada ao modelo; área não analisada.")
            continue
        novos, lac, dil, desc = validar_achados(bruto, agente, permitidas, ids_registros, entidades_validas)
        achados += novos
        lacunas += [f"{agente['nome']}: {x}" for x in lac]
        diligencias += dil
        descartes += desc
        execucao.append(dict(agente=agente["id"], nome=assinatura(agente["id"]), situacao="concluido", achados=len(novos),
                             registrosEnviados=len(lote["registros"]), alertasEnviados=len(lote["alertasCalculados"])))

    # Alertas de confiança alta entram sempre como indício, mesmo que nenhum agente os tenha escolhido:
    # o achado mais importante não pode depender da escolha de um modelo pequeno.
    achados += achados_do_sistema(dossie, ps, achados)

    progresso("Agente 5 — " + assinatura("evidencias"), 82)
    try:
        evidencias, prompt5 = agente_evidencias(achados, dossie, lacunas, cfg, chamar)
        situacao5 = evidencias["situacao"]
    except (requests.RequestException, KeyError, ValueError) as e:
        evidencias, prompt5 = dict(checagens=_checagens(achados, dossie)[0], contradicoes=_checagens(achados, dossie)[1],
                                   avaliacoes=[], lacunas=[], diligencias=[], descartes=[]), None
        situacao5 = "falhou: " + str(e)[:200]
    if prompt5:
        envio.append(dict(agente="evidencias", **prompt5))
    achados = aplicar_avaliacoes(achados, evidencias)
    lacunas += evidencias["lacunas"]
    diligencias += evidencias["diligencias"]
    descartes += evidencias.get("descartes", [])
    execucao.append(dict(agente="evidencias", nome=assinatura("evidencias"), situacao=situacao5,
                         avaliacoes=len(evidencias["avaliacoes"]), contradicoes=len(evidencias["contradicoes"])))

    progresso("Agente 6 — " + assinatura("relator"), 92)
    relator = None
    try:
        relator, desc6, prompt6 = agente_relator(achados, evidencias, dossie, lacunas, cfg, chamar)
        descartes += desc6
        envio.append(dict(agente="relator", **prompt6))
        situacao6 = relator.get("situacao", "concluido")
    except (requests.RequestException, KeyError, ValueError) as e:
        situacao6 = "falhou: " + str(e)[:200]
    execucao.append(dict(agente="relator", nome=assinatura("relator"), situacao=situacao6))

    lacunas = list(dict.fromkeys(lacunas))
    diligencias = list(dict.fromkeys(diligencias))
    relatorio = montar_relatorio(dossie, achados, evidencias, relator, lacunas, diligencias, execucao)
    relatorio["descartes"] = descartes
    relatorio["modelo"] = cfg["modelo"]
    relatorio["objetoPseudonimizado"] = dossie["objeto"]
    relatorio["fontesPlataforma"] = dossie.get("plataforma")
    relatorio["objeto"] = objeto_original
    for s in relatorio["secoes"]:
        if s["numero"] == 3:
            s["dados"]["objeto"] = objeto_original
    return relatorio, envio


def com_falhas(relatorio):
    return any(str(e.get("situacao", "")).startswith(("falhou", "resposta fora")) for e in relatorio["agentes"])

