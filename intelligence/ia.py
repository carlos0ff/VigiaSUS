"""Síntese investigativa assistida por IA, em etapas e com referências verificadas.

A IA não calcula nem decide nada: os indicadores, alertas e valores já vêm
prontos do motor de análise (analysis.py). O papel dela é redigir uma leitura
preliminar para o revisor humano, separando:

- fato documentado: o que um registro ou evidência mostra diretamente;
- indício: o que um alerta calculado aponta e ainda precisa ser confirmado;
- hipótese: uma explicação possível, que ainda não foi testada;
- inconclusivo: o que os dados não permitem afirmar.

Processamento por etapas:
1. contexto da investigação (objeto, contagens, fontes, alertas por categoria),
   montado sem nomes, documentos ou identificadores pessoais;
2. síntese por grupo de até 40 itens da mesma categoria;
3. sínteses intermediárias reunidas de 8 em 8 até restar uma.

Cada achado precisa citar referências que existiam no lote enviado. Um achado
sem referência válida não vira "fato" nem "indício": é rebaixado a
inconclusivo e registrado em "descartes", para o revisor ver o que a IA
afirmou sem lastro. Textos que imputam crime ou culpa são bloqueados da mesma
forma — a classificação de pessoas e empresas cabe ao revisor, não ao modelo.
"""
import json
import os
import re
import unicodedata

import requests

from connectors import SourceError

CLASSES = ("fato", "indicio", "hipotese", "inconclusivo")
LOTE = 40
AGRUPAMENTO = 8

# Formato exigido da resposta. O Ollama aceita um JSON Schema em "format".
ESQUEMA = {
    "type": "object",
    "properties": {
        "achados": {
            "type": "array",
            "items": {
                "type": "object",
                "properties": {
                    "classe": {"type": "string", "enum": list(CLASSES)},
                    "texto": {"type": "string"},
                    "referencias": {"type": "array", "items": {"type": "string"}},
                },
                "required": ["classe", "texto", "referencias"],
            },
        },
        "diligencias": {"type": "array", "items": {"type": "string"}},
    },
    "required": ["achados", "diligencias"],
}

PAPEL = (
    "Você atua como analista de auditoria financeira e inteligência investigativa de um órgão de controle "
    "brasileiro. Escreva em português, de forma técnica e sóbria. Regras obrigatórias: "
    "(1) use apenas os dados fornecidos; "
    "(2) classifique cada achado como 'fato' (mostrado diretamente por um registro), 'indicio' (apontado por um "
    "alerta calculado e ainda não confirmado), 'hipotese' (explicação possível não testada) ou 'inconclusivo'; "
    "(3) cada achado cita em 'referencias' os identificadores exatos dos itens que o sustentam; "
    "(4) nunca afirme crime, culpa, fraude ou desvio, nem chame pessoas ou empresas de criminosas; "
    "(5) não estime prejuízo além dos valores informados; "
    "(6) orçamento não executado não é dinheiro desviado; "
    "(7) proponha diligências concretas para confirmar ou afastar cada indício. "
    "Responda somente com o JSON pedido."
)

# Termos que imputam conduta. Aparecendo num achado, ele vai para revisão em vez de ser exibido.
IMPUTACOES = re.compile(
    r"\b(crime|criminos[oa]s?|culpad[oa]s?|corrupt[oa]s?|fraudador(es|as?)?|desviou|desviaram|"
    r"lavou|lavaram|fraude comprovada|desvio comprovado|superfaturou|superfaturaram|propina)\b",
    re.IGNORECASE,
)


def _sem_acento(texto):
    return "".join(c for c in unicodedata.normalize("NFD", texto) if unicodedata.category(c) != "Mn")


def contexto(state):
    """Resumo da investigação sem dados pessoais: só categorias, contagens, fontes e valores calculados."""
    tipos = {}
    for r in state.get("registros", []):
        tipos[r["tipo"]] = tipos.get(r["tipo"], 0) + 1
    alertas = {}
    for a in state.get("alertas", []):
        chave = (a.get("categoria") or "outros", a["tipo"])
        alertas[chave] = alertas.get(chave, 0) + 1
    orcamento = [
        {k: v for k, v in (b.get("indicadores") or {}).items() if v is not None}
        for b in state.get("orcamento", [])[:10]
    ]
    return {
        "objeto": state.get("objeto", ""),
        "registrosPorTipo": dict(sorted(tipos.items())),
        "fontes": sorted({s.get("fonte") for s in state.get("sincronizacoes", []) if s.get("fonte")}),
        "alertasPorCategoria": [{"categoria": c, "tipo": t, "quantidade": n} for (c, t), n in sorted(alertas.items())],
        "indicadoresOrcamentarios": orcamento,
    }


def _itens(state):
    """Itens enviados à IA: referência opaca, categoria e, para alertas, valor e confiança."""
    itens = [dict(referencia=r["id"], categoria=r["tipo"], evidencia=r["evidencia"]) for r in state.get("registros", [])]
    itens += [
        dict(referencia=a["id"], categoria=a["tipo"], natureza="alerta calculado", classificacao=a.get("classificacao"),
             descricao=a.get("descricao"), valor=a.get("valor"), confianca=a.get("confianca"),
             diligenciaSugerida=a.get("diligencia"), sustentadoPor=a.get("documentos", [])[:20])
        for a in state.get("alertas", [])
    ]
    return itens


def _chamar(url, modelo, prompt, limite):
    resposta = requests.post(
        url.rstrip("/") + "/api/generate",
        json=dict(model=modelo, prompt=prompt, stream=False, format=ESQUEMA,
                  options=dict(temperature=0, num_predict=limite)),
        timeout=(5, 120), allow_redirects=False,
    )
    resposta.raise_for_status()
    return resposta.json().get("response", "")


def validar(bruto, permitidas):
    """Interpreta a resposta e confere cada referência contra as que foram enviadas.

    Devolve (achados, diligencias, descartes). Resposta fora do formato não é
    descartada: vira um único achado inconclusivo com o texto original, para
    o revisor ler.
    """
    try:
        dados = json.loads(bruto)
        achados_brutos = dados["achados"]
        diligencias = [str(d).strip() for d in dados.get("diligencias", []) if str(d).strip()]
        if not isinstance(achados_brutos, list):
            raise ValueError
    except (ValueError, KeyError, TypeError):
        texto = str(bruto).strip()
        return ([dict(classe="inconclusivo", texto=texto, referencias=[])] if texto else []), [], [
            dict(motivo="resposta fora do formato estruturado", texto=texto[:500])]

    achados, descartes = [], []
    for a in achados_brutos:
        if not isinstance(a, dict):
            continue
        texto = str(a.get("texto", "")).strip()
        classe = _sem_acento(str(a.get("classe", ""))).lower().strip()
        refs = [str(r) for r in a.get("referencias", []) if isinstance(r, (str, int))]
        validas = [r for r in refs if r in permitidas]
        invalidas = [r for r in refs if r not in permitidas]
        if not texto:
            continue
        if IMPUTACOES.search(_sem_acento(texto)) or IMPUTACOES.search(texto):
            descartes.append(dict(motivo="texto imputa conduta; cabe ao revisor", texto=texto, referencias=validas))
            continue
        if invalidas:
            descartes.append(dict(motivo="referências inexistentes no lote", texto=texto, referencias=invalidas))
        if classe not in CLASSES:
            classe = "inconclusivo"
        if classe in ("fato", "indicio") and not validas:
            descartes.append(dict(motivo=classe + " sem referência válida; rebaixado a inconclusivo", texto=texto))
            classe = "inconclusivo"
        achados.append(dict(classe=classe, texto=texto, referencias=validas))
    return achados, diligencias, descartes


def _texto(achados, diligencias):
    rotulos = dict(fato="Fato documentado", indicio="Indício", hipotese="Hipótese", inconclusivo="Inconclusivo")
    linhas = [f"{rotulos[a['classe']]}: {a['texto']}" for a in achados]
    linhas += [f"Diligência: {d}" for d in diligencias]
    return "\n".join(linhas)


def sintetizar(state):
    url = os.getenv("INTELLIGENCE_AI_URL")
    modelo = os.getenv("INTELLIGENCE_AI_MODEL")
    if not url or not modelo:
        raise SourceError("Configure o serviço de IA e o modelo no servidor")

    ctx = contexto(state)
    cabecalho = PAPEL + "\n\nContexto da investigação: " + json.dumps(ctx, ensure_ascii=False)

    por_categoria = {}
    for item in _itens(state):
        por_categoria.setdefault(item["categoria"], []).append(item)
    lotes = [itens[i:i + LOTE] for itens in por_categoria.values() for i in range(0, len(itens), LOTE)]

    grupos, descartes = [], []
    for numero, lote in enumerate(lotes, 1):
        refs = [x["referencia"] for x in lote]
        # Os registros de suporte de um alerta também podem ser citados.
        permitidas = set(refs) | {d for x in lote for d in x.get("sustentadoPor", [])}
        prompt = (cabecalho + f"\n\nEtapa 1, grupo {numero} de {len(lotes)} (categoria {lote[0]['categoria']}). "
                  "Produza até 5 achados e até 3 diligências, em no máximo 150 palavras no total. Itens: "
                  + json.dumps(lote, ensure_ascii=False))
        achados, diligencias, perdidos = validar(_chamar(url, modelo, prompt, 600), permitidas)
        descartes += [dict(d, etapa=1, grupo=numero) for d in perdidos]
        grupos.append(dict(grupo=numero, categoria=lote[0]["categoria"], referencias=refs, achados=achados,
                           diligencias=diligencias, texto=_texto(achados, diligencias)))

    # Etapas seguintes: reúne as notas preservando o caminho até os grupos e as referências de origem.
    nivel = [dict(grupos=[g["grupo"]], referencias=set(g["referencias"]) | {r for a in g["achados"] for r in a["referencias"]},
                  achados=g["achados"], diligencias=g["diligencias"], texto=g["texto"]) for g in grupos]
    etapa = 1
    while len(nivel) > 1:
        etapa += 1
        proximo = []
        for i in range(0, len(nivel), AGRUPAMENTO):
            bloco = nivel[i:i + AGRUPAMENTO]
            permitidas = set().union(*(b["referencias"] for b in bloco))
            notas = [dict(grupos=b["grupos"], achados=b["achados"], diligencias=b["diligencias"]) for b in bloco]
            prompt = (cabecalho + f"\n\nEtapa {etapa}: consolide as notas de auditoria abaixo. Mantenha a classe de "
                      "cada achado (não promova hipótese a indício nem indício a fato), preserve as ressalvas e cite "
                      "as mesmas referências. Até 8 achados e 5 diligências. Notas: " + json.dumps(notas, ensure_ascii=False))
            achados, diligencias, perdidos = validar(_chamar(url, modelo, prompt, 900), permitidas)
            descartes += [dict(d, etapa=etapa) for d in perdidos]
            proximo.append(dict(grupos=[n for b in bloco for n in b["grupos"]], referencias=permitidas,
                                achados=achados, diligencias=diligencias, texto=_texto(achados, diligencias)))
        nivel = proximo

    final = None
    if nivel:
        final = {k: v for k, v in nivel[0].items() if k != "referencias"}
    return dict(modelo=modelo, situacao="rascunho para revisão", etapas=etapa if lotes else 0, contexto=ctx,
                grupos=grupos, sinteseFinal=final, descartes=descartes,
                aviso="Texto gerado por IA a partir de dados já calculados. Não substitui a análise do revisor "
                      "e não classifica pessoas ou empresas.")
