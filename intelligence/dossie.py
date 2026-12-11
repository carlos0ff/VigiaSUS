"""Consolidação de uma investigação num dossiê estruturado para o motor de IA.

O dossiê reúne, a partir da versão salva de uma investigação (investigations.py):

- entidades (pessoas físicas, empresas e órgãos) extraídas dos registros,
  com os nomes encontrados em cada fonte;
- vínculos (o grafo calculado em analysis.py, mais raiz -> estabelecimento);
- registros financeiros, contratuais, societários, processuais e documentais;
- sanções (CEIS/CNEP/CEPIM/CEAF) e PEP dos cadastros oficiais importados;
- histórico de consultas e metadados de cada fonte (origem, data, SHA-256);
- cálculos demonstráveis (totais, concentração, comparativos), linha do tempo
  e indicadores de risco determinísticos.

Pseudonimização: tudo o que vai ao modelo passa por `Pseudonimos`. CPF, CNPJ,
nomes e endereços de pessoas e empresas viram rótulos estáveis (PESSOA_001,
EMPRESA_002, EMPRESA_002.E1 para um estabelecimento da empresa 002,
ENDERECO_001). Órgãos públicos ficam identificados. O mapa rótulo -> identidade
fica só no servidor, cifrado, e é usado para reidentificar o relatório para os
perfis de análise e revisão.
"""
import hashlib
import re
from collections import Counter, defaultdict
from datetime import date
from decimal import Decimal

from analysis import amount, money, norm

# Campos de registro que identificam pessoas ou empresas.
CAMPOS_ENTIDADE = ("cpf", "cnpj", "fornecedor", "socio", "administrador", "agente", "beneficiario",
                   "pagador", "raiz", "pessoa", "beneficiarioDeclarado", "beneficiarioEfetivo")
# Campos livres que podem conter nomes ou documentos: vão ao modelo só depois de higienizados.
CAMPOS_TEXTO = ("descricao", "objeto", "qualificacao", "modalidade", "situacao", "destinoPrevisto",
                "destinoDocumentado", "origemRecurso", "programa", "item", "unidade", "categoria", "funcao")
# Campos que nunca vão ao modelo (identidade direta).
CAMPOS_IDENTIDADE = ("nome", "nomeFantasia", "razaoSocial", "endereco", "email", "telefone")
# Campos estruturados que podem ir como estão.
CAMPOS_LIVRES = ("id", "tipo", "registro", "fonte", "evidencia", "data", "dataAbertura", "dataVinculo", "exercicio",
                 "valor", "precoUnitario", "precoReferencia", "quantidade", "quantidadeRecebida", "quantidadePaga",
                 "patrimonioInicial", "patrimonioFinal", "ingressosLiquidos", "outrosAjustes", "orgao", "nomeOrgao",
                 "contrato", "licitacao", "processo", "transferencia", "documento", "municipio", "uf",
                 "propostasValidas", "medicaoDefinitiva", "referenciaComparavel", "periodoConciliado",
                 "chaveConciliacao")

FINANCEIROS = ("ORCAMENTO_INICIAL", "ORCAMENTO_ATUALIZADO", "RECEITA_PREVISTA", "RECEITA_ARRECADADA",
               "RECURSO_RECEBIDO", "EMPENHO", "LIQUIDACAO", "PAGAMENTO", "RESTOS_A_PAGAR")

# Como o valor de cada alerta foi calculado (analysis.py), para o relatório mostrar a conta.
FORMULAS = {
    "PAGO_ACIMA_CONTRATO": "soma dos pagamentos do contrato − valor do contrato",
    "PAGO_ACIMA_LIQUIDACAO": "soma dos pagamentos do contrato − soma das liquidações do contrato",
    "PRECO_ACIMA_REFERENCIA": "(preço unitário − preço de referência) × quantidade",
    "PAGAMENTO_ACIMA_MEDICAO": "(quantidade paga − quantidade recebida) × preço unitário",
    "VARIACAO_PATRIMONIAL_A_CONCILIAR": "patrimônio final − patrimônio inicial − ingressos líquidos − outros ajustes",
}

PESOS_CONFIANCA = {"baixo": 1, "moderado": 2, "alto": 3}

ROTULO = re.compile(r"\b(?:PESSOA|EMPRESA|ENDERECO)_\d{3}(?:\.E\d+)?\b")
_DOC_SOLTO = re.compile(r"\d{2}\.?\d{3}\.?\d{3}/?\d{4}-?\d{2}|\d{3}\.?\d{3}\.?\d{3}-?\d{2}|\*{3}\.?\d{3}\.?\d{3}-?\*{2}")


def digitos(v):
    return re.sub(r"\D", "", str(v or ""))


def natureza(ident):
    """Classifica um identificador normalizado (analysis.identifier)."""
    d = digitos(ident)
    if re.fullmatch(r"\*{3}\d{6}\*{2}", str(ident)) or len(d) == 11 and d == str(ident):
        return "pessoa"
    if len(d) == 14 and d == str(ident) or len(d) == 8 and d == str(ident):
        return "empresa"
    return "pessoa" if not d else "indeterminado"


def formatar_documento(ident):
    d = str(ident)
    if d.startswith(("NOME:", "END:")):
        return ""
    if re.fullmatch(r"\d{14}", d):
        return f"{d[:2]}.{d[2:5]}.{d[5:8]}/{d[8:12]}-{d[12:]}"
    if re.fullmatch(r"\d{8}", d):
        return f"{d[:2]}.{d[2:5]}.{d[5:8]} (raiz CNPJ)"
    if re.fullmatch(r"\d{11}", d):
        return f"***.{d[3:6]}.{d[6:9]}-**"  # CPF sempre mascarado na exibição
    if re.fullmatch(r"\*{3}\d{6}\*{2}", d):
        return f"***.{d[3:6]}.{d[6:9]}-**"
    return d


class Pseudonimos:
    """Rótulos estáveis por investigação: o mesmo identificador sempre recebe o mesmo rótulo."""

    def __init__(self):
        self.mapa = {}       # identificador -> rótulo
        self.identidade = {}  # rótulo -> {documento, nomes, natureza}
        self._cont = Counter()
        self._estab = Counter()
        self._nomes = {}     # nome normalizado -> rótulo (para higienizar textos livres)

    def rotulo(self, ident, nat=None):
        ident = str(ident)
        if ident in self.mapa:
            return self.mapa[ident]
        nat = nat or natureza(ident)
        d = digitos(ident)
        if nat == "empresa" and len(d) == 14 and d == ident:
            raiz = self.rotulo(d[:8], "empresa")
            self._estab[raiz] += 1
            r = f"{raiz}.E{self._estab[raiz]}"
        else:
            prefixo = {"empresa": "EMPRESA", "endereco": "ENDERECO"}.get(nat, "PESSOA")
            self._cont[prefixo] += 1
            r = f"{prefixo}_{self._cont[prefixo]:03d}"
        self.mapa[ident] = r
        self.identidade[r] = dict(documento=formatar_documento(ident) if nat != "endereco" else "",
                                  natureza=nat, nomes=[], chave=ident)
        return r

    def nomear(self, rot, nome):
        nome = norm(nome)
        if nome and nome not in self.identidade[rot]["nomes"]:
            self.identidade[rot]["nomes"].append(nome)
        if len(nome) >= 5:
            self._nomes.setdefault(nome, rot)

    def higienizar(self, texto, soltos=True):
        """Troca nomes e documentos conhecidos por rótulos e, se `soltos`, apaga documentos não mapeados."""
        t = norm(texto)
        for nome in sorted(self._nomes, key=len, reverse=True):
            if nome in t:
                t = t.replace(nome, self._nomes[nome])
        for ident, rot in sorted(self.mapa.items(), key=lambda kv: len(kv[0]), reverse=True):
            if len(ident) >= 8 and ident in t:
                t = t.replace(ident, rot)
        return _DOC_SOLTO.sub("[DOCUMENTO]", t) if soltos else t

    def substituir(self, texto):
        """Como higienizar, mas preserva a grafia do texto (para títulos exibidos ao público)."""
        t = str(texto or "")
        for nome in sorted(self._nomes, key=len, reverse=True):
            t = re.sub(re.escape(nome), self._nomes[nome], t, flags=re.IGNORECASE)
        for ident, rot in sorted(self.mapa.items(), key=lambda kv: len(kv[0]), reverse=True):
            if len(ident) >= 8 and ident in t:
                t = t.replace(ident, rot)
        return _DOC_SOLTO.sub("[DOCUMENTO]", t)

    def exibicao(self):
        """rótulo -> texto para o relatório reidentificado."""
        out = {}
        for rot, info in self.identidade.items():
            nome = info["nomes"][0] if info["nomes"] else ""
            if info["natureza"] == "endereco":
                out[rot] = nome or rot
            else:
                doc = info["documento"]
                out[rot] = (f"{nome} ({doc})" if nome and doc else nome or doc) or rot
        return out


def reidentificar(obj, exibicao):
    """Substitui rótulos por nomes e documentos em toda a estrutura (strings)."""
    if isinstance(obj, str):
        return ROTULO.sub(lambda m: exibicao.get(m.group(0), m.group(0)), obj)
    if isinstance(obj, list):
        return [reidentificar(x, exibicao) for x in obj]
    if isinstance(obj, dict):
        return {k: (v if k == "pseudonimo" else reidentificar(v, exibicao)) for k, v in obj.items()}
    return obj


# ─── Recorte por foco ───────────────────────────────────────────────────────

def _chaves(r):
    ks = {("ent", r[k]) for k in CAMPOS_ENTIDADE if r.get(k)}
    ks |= {(k, r[k]) for k in ("orgao", "contrato", "licitacao", "processo", "transferencia") if r.get(k)}
    if r.get("fornecedor") and len(r["fornecedor"]) == 14:
        ks.add(("ent", r["fornecedor"][:8]))
    return ks


def recortar(state, foco):
    """Registros ligados ao alvo em até dois saltos (alvo -> contratos/empresas -> pagamentos/sócios)."""
    if not foco or foco.get("tipo") == "investigacao":
        return state["registros"]
    tipo, valor = foco["tipo"], str(foco["valor"])
    campo = {"pessoa": "ent", "empresa": "ent", "orgao": "orgao", "contrato": "contrato"}[tipo]
    alvo = {(campo, valor)}
    if campo == "ent" and len(valor) == 14:
        alvo.add(("ent", valor[:8]))
    indice = defaultdict(list)
    for r in state["registros"]:
        for k in _chaves(r):
            indice[k].append(r)
    selecionados, fronteira = {}, set(alvo)
    for _ in range(2):
        novas = set()
        for k in fronteira:
            for r in indice.get(k, []):
                if r["id"] not in selecionados:
                    selecionados[r["id"]] = r
                    novas |= _chaves(r)
        # Não expande por órgão: um órgão liga quase tudo do recorte.
        fronteira = {k for k in novas - fronteira if k[0] != "orgao" or k in alvo}
        if len(selecionados) > 3000:
            break
    if not selecionados:
        raise ValueError("Nenhum registro da investigação menciona o alvo selecionado")
    return list(selecionados.values())[:3000]


# ─── Consolidação ───────────────────────────────────────────────────────────

def _nome_do_registro(r):
    """Qual campo de entidade o 'nome' do registro descreve."""
    t = r["tipo"]
    alvo = {"SOCIO": "socio", "ADMINISTRADOR": "administrador", "AGENTE_PUBLICO": "agente",
            "BENEFICIARIO": "beneficiario", "EMPRESA": "raiz"}.get(t)
    if t in ("CONTRATO", "LICITACAO", "ADITIVO", "ESTABELECIMENTO", "CERTIDAO", "PAGAMENTO", "EMPENHO", "LIQUIDACAO"):
        alvo = "fornecedor"
    if alvo and r.get(alvo):
        return alvo
    for k in ("cpf", "cnpj"):
        if r.get(k):
            return k
    return None


def _entidades(registros, ps):
    ent = {}

    def tocar(ident, papel, r):
        rot = ps.rotulo(ident)
        e = ent.setdefault(rot, dict(pseudonimo=rot, natureza=ps.identidade[rot]["natureza"], papeis=Counter(),
                                     registros=set(), fontes=set(), valor=Decimal(0)))
        e["papeis"][papel] += 1
        e["registros"].add(r["id"])
        e["fontes"].add(r["fonte"])
        return rot

    for r in registros:
        alvo_nome = _nome_do_registro(r)
        for k in CAMPOS_ENTIDADE:
            if r.get(k):
                rot = tocar(r[k], k, r)
                if k == alvo_nome:
                    for campo in ("nome", "razaoSocial", "nomeFantasia"):
                        if r.get(campo):
                            ps.nomear(rot, r[campo])
                if k == "fornecedor" and r["tipo"] in ("PAGAMENTO", "CONTRATO") and r.get("valor"):
                    ent[rot]["valor"] += amount(r["valor"])
        if r["tipo"] == "SOCIO" and not r.get("socio") and r.get("nome"):
            # Sócio pessoa física sem CPF utilizável: identificado só pelo nome, dentro desta empresa.
            rot = tocar("NOME:" + norm(r["nome"]) + "@" + r.get("raiz", ""), "socio", r)
            ps.nomear(rot, r["nome"])
        if r.get("endereco"):
            rot = ps.rotulo("END:" + norm(r["endereco"]), "endereco")
            ps.nomear(rot, r["endereco"])
    return ent


def _orgaos(registros):
    org = {}
    for r in registros:
        if r.get("orgao"):
            o = org.setdefault(r["orgao"], dict(orgao=r["orgao"], nome="", registros=0, valor=Decimal(0)))
            o["registros"] += 1
            if r.get("nomeOrgao"):
                o["nome"] = norm(r["nomeOrgao"])
            if r["tipo"] in ("PAGAMENTO", "CONTRATO") and r.get("valor"):
                o["valor"] += amount(r["valor"])
    return org


def _cadastros(entidades, ps, registros_abertos):
    """Sanções e PEP por documento completo. Correspondência só por nome não entra (confiança baixa)."""
    extras, lacunas = [], []
    if registros_abertos is None:
        return extras, ["Cadastros de sanções e PEP indisponíveis neste servidor: cruzamento não realizado."]
    try:
        situacao = registros_abertos.situacao()
    except Exception:
        situacao = None
    if not situacao or not any(isinstance(s, dict) and s.get("registros") for s in situacao):
        lacunas.append("Cadastros de sanções (CEIS/CNEP/CEPIM/CEAF) e PEP podem não ter sido importados; "
                       "a ausência de sanção não está confirmada.")
    consultados = 0
    for rot, e in sorted(entidades.items()):
        chave = ps.identidade[rot]["chave"]
        if consultados >= 200:
            lacunas.append("Mais de 200 entidades: sanções e PEP consultados apenas para as 200 primeiras.")
            break
        try:
            if re.fullmatch(r"\d{14}", chave):
                achados = [("SANCAO", s) for s in registros_abertos.sancoes_por_cnpj(chave)]
            elif re.fullmatch(r"\d{11}", chave):
                nome = ps.identidade[rot]["nomes"][0] if ps.identidade[rot]["nomes"] else None
                achados = [("SANCAO", s) for s in registros_abertos.sancoes_por_cpf(chave)]
                achados += [("PEP", p) for p in registros_abertos.pep(nome=nome, cpf=chave) if p["confianca"] == "alta"]
            else:
                continue
        except ValueError:
            continue  # documento com dígito verificador inválido
        consultados += 1
        for tipo, s in achados:
            fonte = s.get("fonte") or {}
            ident = hashlib.sha256(repr((rot, tipo, sorted(s.items(), key=str))).encode()).hexdigest()[:24]
            extras.append(dict(id=ident, tipo=tipo, entidade=rot, fonte=(s.get("cadastro") or "pep").lower(),
                               cadastro=s.get("cadastro", "PEP"), categoria=s.get("categoria") or s.get("funcao"),
                               orgao=s.get("orgaoSancionador") or s.get("orgao"), inicio=s.get("inicio"),
                               fim=s.get("fim"), situacao=s.get("situacao"), processo=s.get("processo"),
                               fundamentacao=s.get("fundamentacao"), correspondencia=s.get("correspondencia"),
                               confianca=s.get("confianca"), valorMulta=s.get("valorMulta"),
                               origem=fonte.get("url"), sha256=fonte.get("sha256"),
                               coletadoEm=fonte.get("importadoEm"), referencia=fonte.get("referencia")))
    if any(re.fullmatch(r"\*{3}\d{6}\*{2}", ps.identidade[r]["chave"]) or ps.identidade[r]["chave"].startswith("NOME:")
           for r in entidades):
        lacunas.append("Há pessoas com CPF descaracterizado (RFB) ou só com nome: sanções e PEP não foram cruzados "
                       "para elas. Confirmar identidade por documento completo.")
    return extras, lacunas


def _financeiro(registros):
    por_tipo = defaultdict(list)
    for r in registros:
        if r["tipo"].removeprefix("TOTAL_") in FINANCEIROS and r.get("valor"):
            por_tipo[r["tipo"]].append(r)
    totais = []
    for tipo, rs in sorted(por_tipo.items()):
        soma = sum((amount(r["valor"]) for r in rs), Decimal(0))
        totais.append(dict(tipo=tipo, quantidade=len(rs), total=money(soma),
                           calculo=f"soma de {len(rs)} registro(s) {tipo} = R$ {money(soma)}",
                           referencias=[r["id"] for r in rs][:50]))
    # Contrato x pagamentos, por contrato.
    # Mesma base de analysis.py (alerta PAGO_ACIMA_CONTRATO): contratado = só CONTRATO.
    # Aditivos aparecem à parte, porque o registro não diz se o valor é o acréscimo ou o novo total.
    contratos = defaultdict(lambda: dict(contratado=Decimal(0), aditivos=Decimal(0), empenhado=Decimal(0),
                                         liquidado=Decimal(0), pago=Decimal(0), referencias=[]))
    for r in registros:
        if r.get("contrato") and r.get("valor") and r["tipo"] in ("CONTRATO", "ADITIVO", "EMPENHO", "LIQUIDACAO", "PAGAMENTO"):
            c = contratos[(r.get("orgao", ""), r["contrato"])]
            campo = {"CONTRATO": "contratado", "ADITIVO": "aditivos", "EMPENHO": "empenhado",
                     "LIQUIDACAO": "liquidado", "PAGAMENTO": "pago"}[r["tipo"]]
            c[campo] += amount(r["valor"])
            c["referencias"].append(r["id"])
            for k in ("fornecedor", "data"):
                if r.get(k) and k not in c:
                    c[k] = r[k]
    comparativo = []
    for (orgao, contrato), c in contratos.items():
        # Sem pagamento no recorte, "pago - contratado" daria um negativo enganoso: fica sem diferença.
        dif = c["pago"] - c["contratado"] if c["contratado"] and c["pago"] else None
        comparativo.append(dict(orgao=orgao, contrato=contrato, fornecedor=c.get("fornecedor"), data=c.get("data"),
                                contratado=money(c["contratado"]), aditivos=money(c["aditivos"]),
                                empenhado=money(c["empenhado"]),
                                liquidado=money(c["liquidado"]), pago=money(c["pago"]),
                                diferencaPagoContratado=money(dif) if dif is not None else None,
                                calculo=("pago − contratado = " + money(c["pago"]) + " − " + money(c["contratado"])
                                         + " = " + money(dif)
                                         + (f" (há R$ {money(c['aditivos'])} em aditivos, não somados: confirmar se o valor "
                                            "do aditivo é acréscimo ou novo total)" if c["aditivos"] else ""))
                                if dif is not None else ("sem pagamentos no recorte" if c["contratado"]
                                                         else "sem valor contratado no recorte"),
                                referencias=c["referencias"][:50]))
    comparativo.sort(key=lambda x: Decimal(x["contratado"] or 0) + Decimal(x["pago"] or 0), reverse=True)
    mensal = defaultdict(lambda: defaultdict(Decimal))
    for r in registros:
        if r["tipo"] in ("EMPENHO", "LIQUIDACAO", "PAGAMENTO", "CONTRATO", "RECURSO_RECEBIDO") and r.get("data") and r.get("valor"):
            mensal[r["data"][:7]][r["tipo"]] += amount(r["valor"])
    serie = [dict(mes=m, **{k: money(v) for k, v in vals.items()}) for m, vals in sorted(mensal.items())]
    return dict(totais=totais, contratos=comparativo[:200], serieMensal=serie)


def data_iso(valor):
    """AAAA-MM-DD a partir dos formatos das fontes (ISO, AAAAMMDD da RFB, DD/MM/AAAA)."""
    v = str(valor or "").strip()[:10]
    for padrao, ordem in ((r"(\d{4})-(\d{2})-(\d{2})", (1, 2, 3)), (r"(\d{4})(\d{2})(\d{2})", (1, 2, 3)),
                          (r"(\d{2})/(\d{2})/(\d{4})", (3, 2, 1))):
        m = re.fullmatch(padrao, v if "-" in padrao or "/" in padrao else v[:8])
        if m:
            a, mes, d = (m.group(i) for i in ordem)
            try:
                return date(int(a), int(mes), int(d)).isoformat()
            except ValueError:
                return None
    return None


def _linha_do_tempo(registros, extras):
    eventos = []
    for r in registros:
        for campo, rotulo in (("data", None), ("dataAbertura", "abertura do estabelecimento"),
                              ("dataVinculo", "início do vínculo societário")):
            if r.get(campo):
                eventos.append(dict(data=data_iso(r[campo]), tipo=r["tipo"], evento=rotulo or r["tipo"].replace("_", " ").lower(),
                                    valor=r.get("valor") if campo == "data" else None, fonte=r["fonte"],
                                    referencia=r["id"], evidencia=r["evidencia"],
                                    contrato=r.get("contrato"), orgao=r.get("orgao")))
    for x in extras:
        if x.get("inicio") and x["tipo"] == "FONTE_PLATAFORMA":
            if not x.get("mesmoContrato"):
                eventos.append(dict(data=data_iso(x["inicio"]), tipo=x["tipo"], fonte=x["fonte"], referencia=x["id"],
                                    entidade=x["entidade"], valor=x.get("valor"),
                                    evento=f"Em outra fonte: {x.get('orgao') or x['cadastro']}"))
        elif x.get("inicio"):
            eventos.append(dict(data=data_iso(x["inicio"]), tipo=x["tipo"], evento=f"{x['cadastro']}: início ({x.get('categoria') or ''})",
                                fonte=x["fonte"], referencia=x["id"], entidade=x["entidade"]))
    eventos = [e for e in eventos if e["data"]]
    eventos.sort(key=lambda e: e["data"])
    return eventos


def _rede(state, registros, ps, orgaos):
    ids = {r["id"] for r in registros}
    nos, arestas = {}, []

    def no(valor):
        if valor in orgaos:
            nos.setdefault(valor, dict(id=valor, rotulo=orgaos[valor]["nome"] or valor, tipo="orgao"))
            return valor
        if valor in ps.mapa:
            rot = ps.mapa[valor]
            nos.setdefault(rot, dict(id=rot, rotulo=rot, tipo=ps.identidade[rot]["natureza"]))
            return rot
        end = "END:" + norm(valor)
        if end in ps.mapa:
            rot = ps.mapa[end]
            nos.setdefault(rot, dict(id=rot, rotulo=rot, tipo="endereco"))
            return rot
        nos.setdefault(valor, dict(id=valor, rotulo=valor, tipo="contrato"))
        return valor

    vistos = set()
    for a in state.get("grafo", []):
        if a.get("registro") not in ids:
            continue
        de, para = no(a["de"]), no(a["para"])
        chave = (de, para, a["tipo"])
        if chave not in vistos:
            vistos.add(chave)
            arestas.append(dict(de=de, para=para, tipo=a["tipo"], data=a.get("data"), fonte=a.get("fonte"),
                                referencia=a.get("registro")))
    for ident, rot in list(ps.mapa.items()):
        if re.fullmatch(r"\d{14}", ident) and ident[:8] in ps.mapa:
            de, para = ps.mapa[ident[:8]], rot
            nos.setdefault(de, dict(id=de, rotulo=de, tipo="empresa"))
            nos.setdefault(para, dict(id=para, rotulo=para, tipo="empresa"))
            if (de, para, "estabelecimento") not in vistos:
                vistos.add((de, para, "estabelecimento"))
                arestas.append(dict(de=de, para=para, tipo="estabelecimento"))
    grau = Counter()
    for a in arestas:
        grau[a["de"]] += 1
        grau[a["para"]] += 1
    manter = {n for n, _ in grau.most_common(150)}
    for n in nos.values():
        n["grau"] = grau[n["id"]]
    return dict(nos=[n for n in nos.values() if n["id"] in manter],
                arestas=[a for a in arestas if a["de"] in manter and a["para"] in manter][:600],
                totalNos=len(nos), totalArestas=len(arestas))


def _riscos(entidades, alertas, registros_por_id, extras, ps):
    """Indicador determinístico por entidade. Mede concentração de sinais, não culpa."""
    pontos = defaultdict(lambda: dict(pontos=0, sinais=[]))
    for a in alertas:
        envolvidos = set()
        for rid in a["documentos"]:
            r = registros_por_id.get(rid)
            if r:
                envolvidos |= {ps.mapa[r[k]] for k in CAMPOS_ENTIDADE if r.get(k) and r[k] in ps.mapa}
        for rot in envolvidos:
            p = pontos[rot]
            p["pontos"] += PESOS_CONFIANCA.get(a.get("confianca"), 1) * 6
            p["sinais"].append(dict(sinal=a["tipo"], referencia=a["id"], peso=PESOS_CONFIANCA.get(a.get("confianca"), 1) * 6))
    for x in extras:
        if x["tipo"] not in ("SANCAO", "PEP"):
            continue  # ocorrência em outra fonte é contexto, não sinal de risco
        p = pontos[x["entidade"]]
        if x["tipo"] == "SANCAO":
            peso = 25 if x.get("situacao") in ("vigente", True, "Vigente") else 10
            if x.get("confianca") != "alta":
                peso //= 2
        else:
            peso = 8  # PEP: exposição, não irregularidade
        p["pontos"] += peso
        p["sinais"].append(dict(sinal=x["tipo"] + " " + str(x.get("cadastro") or ""), referencia=x["id"], peso=peso))
    saida = []
    for rot in entidades:
        p = pontos.get(rot, dict(pontos=0, sinais=[]))
        score = min(100, p["pontos"])
        nivel = ("sem indicadores" if score == 0 else "baixo" if score < 20 else "médio" if score < 45
                 else "alto" if score < 70 else "crítico")
        saida.append(dict(pseudonimo=rot, entidade=rot, pontuacao=score, nivel=nivel, sinais=p["sinais"][:30]))
    saida.sort(key=lambda x: -x["pontuacao"])
    return saida


def _alertas_sancao(registros, extras, ps):
    """Contrato com fornecedor que tem sanção (CEIS/CNEP/CEPIM/CEAF) cruzada por documento.

    Determinístico: não depende do modelo. Compara o período da sanção com a data do contrato.
    A sanção pode ter abrangência que não impede contratar com este órgão; isso fica para a diligência.
    """
    sancoes = defaultdict(list)
    for x in extras:
        if x["tipo"] == "SANCAO" and x.get("confianca") in ("alta", "média"):
            sancoes[x["entidade"]].append(x)
    alertas = []
    for r in registros:
        if r["tipo"] not in ("CONTRATO", "ADITIVO", "PAGAMENTO") or not r.get("fornecedor"):
            continue
        rot = ps.mapa.get(r["fornecedor"])
        ligadas = sancoes.get(rot, []) + (sancoes.get(ps.mapa.get(r["fornecedor"][:8]), []) if len(r["fornecedor"]) == 14 else [])
        if not ligadas:
            continue
        data = data_iso(r.get("data"))
        na_data = [x for x in ligadas if data and (data_iso(x.get("inicio")) or "") <= data
                   and (not data_iso(x.get("fim")) or data <= data_iso(x.get("fim")))]
        alvo = na_data or ligadas
        exata = any(x.get("confianca") == "alta" for x in alvo)
        cadastros = ", ".join(sorted({x["cadastro"] for x in alvo}))
        descricao = (f"Fornecedor com {len(alvo)} registro(s) de sanção ({cadastros}) "
                     + ("vigente(s) na data do registro." if na_data else "fora do período do registro ou sem datas comparáveis.")
                     + (" Correspondência por CNPJ idêntico." if exata else " Correspondência pela raiz do CNPJ (outro estabelecimento)."))
        outros = {norm(x["orgao"]) for x in extras if x["tipo"] == "FONTE_PLATAFORMA" and x["entidade"] == rot
                  and x.get("orgao") and not x.get("mesmoContrato")}
        if outros:
            descricao += f" O fornecedor também aparece em registros de {len(outros)} outro(s) ente(s) nas fontes da plataforma."
        ident = hashlib.sha256(repr(("FORNECEDOR_SANCIONADO", r["id"], sorted(x["id"] for x in alvo))).encode()).hexdigest()[:24]
        alertas.append(dict(
            id=ident, tipo="FORNECEDOR_SANCIONADO", categoria="societário", classificacao="indício",
            descricao=descricao, confianca="alto" if na_data and exata else "moderado" if na_data else "baixo",
            diligencia="Confirmar a abrangência e a vigência da sanção na data do contrato e se ela impedia contratar "
                       "com este órgão; verificar a consulta prévia ao CEIS/CNEP no processo de contratação.",
            valor=r.get("valor") if na_data else None, calculo=None, documentos=[r["id"]] + [x["id"] for x in alvo][:10],
            evidencias=[r["evidencia"]], fontes=sorted({r["fonte"]} | {x["fonte"] for x in alvo}),
            entidades=[r["fornecedor"]]))
    return alertas


def _plataforma(entidades, ps, plataforma, registros):
    """Ocorrências dos CNPJs da investigação nos registros coletados pelas fontes da plataforma (/app/fontes).

    As ocorrências que são os próprios registros da investigação (mesmo contrato) também aparecem:
    o que interessa aos agentes é onde mais o fornecedor está, e em quantos entes.
    """
    vazio = dict(consultada=False, fontesComDados=0, fontesComOcorrencia=0, registrosEncontrados=0,
                 porFonte=[], porEntidade={}, erro=None)
    if plataforma is None:
        return [], vazio, ["Fontes da plataforma (/app/fontes) não consultadas neste servidor."]
    cnpjs = [ps.identidade[r]["chave"] for r in entidades if re.fullmatch(r"\d{14}", ps.identidade[r]["chave"])]
    resultado = plataforma(cnpjs)
    if resultado.get("erro"):
        return [], dict(vazio, erro=resultado["erro"]), [resultado["erro"] + " Cruzamento com as fontes da plataforma não realizado."]
    extras, por_fonte, por_entidade = [], {}, {}
    proprios = {str(r.get("contrato") or "") for r in registros if r.get("contrato")}
    for o in resultado["ocorrencias"]:
        rot = ps.mapa.get(o["cnpj"])
        if not rot:
            continue
        ident = hashlib.sha256(repr(("PLAT", o["fonte"], o["chave"], o["cnpj"])).encode()).hexdigest()[:24]
        extras.append(dict(id=ident, tipo="FONTE_PLATAFORMA", entidade=rot, fonte=o["fonte"], cadastro=o["nomeFonte"],
                           categoria=o.get("categoria"), orgao=o.get("ente"), uf=o.get("uf"), data=o.get("data"),
                           inicio=o.get("data"), valor=o.get("valor"), objeto=o.get("objeto"),
                           modalidade=o.get("modalidade"), origem=o.get("origem"), sha256=o.get("sha256"),
                           coletadoEm=o.get("coletadoEm"), confianca="alta",
                           mesmoContrato=bool(o["chave"] in proprios)))
        f = por_fonte.setdefault(o["fonte"], dict(fonte=o["fonte"], nome=o["nomeFonte"], categoria=o.get("categoria"),
                                                  registros=0, entidades=set()))
        f["registros"] += 1
        f["entidades"].add(rot)
        e = por_entidade.setdefault(rot, dict(registros=0, fontes=set(), entes=set(), valor=Decimal(0)))
        e["registros"] += 1
        e["fontes"].add(o["fonte"])
        if o.get("ente"):
            e["entes"].add(norm(o["ente"]))
        if o.get("valor"):
            e["valor"] += amount(o["valor"])
    resumo = dict(consultada=True, fontesComDados=resultado.get("fontesComDados", 0),
                  fontesComOcorrencia=len(por_fonte), registrosEncontrados=len(extras),
                  porFonte=sorted(({**f, "entidades": len(f["entidades"])} for f in por_fonte.values()),
                                  key=lambda f: -f["registros"]),
                  porEntidade={r: dict(registros=e["registros"], fontes=len(e["fontes"]), entes=len(e["entes"]),
                                       valor=money(e["valor"])) for r, e in por_entidade.items()},
                  cnpjsConsultados=len(cnpjs), truncado=bool(resultado.get("truncado")), erro=None)
    lacunas = []
    if resultado.get("truncado"):
        lacunas.append("Muitas ocorrências nas fontes da plataforma: só as primeiras foram cruzadas.")
    return extras, resumo, lacunas


def consolidar(state, foco=None, registros_abertos=None, plataforma=None):
    """Monta o dossiê (com identidades) e o pseudonimizador da investigação."""
    registros = recortar(state, foco)
    ids = {r["id"] for r in registros}
    por_id = {r["id"]: r for r in registros}
    alertas = [a for a in state.get("alertas", []) if ids.intersection(a["documentos"])]
    ps = Pseudonimos()
    entidades = _entidades(registros, ps)
    orgaos = _orgaos(registros)
    extras, lacunas = _cadastros(entidades, ps, registros_abertos)
    extras_plat, resumo_plat, lacunas_plat = _plataforma(entidades, ps, plataforma, registros)
    extras += extras_plat
    lacunas += lacunas_plat
    evid_usadas = {r["evidencia"] for r in registros}
    evidencias = [e for e in state.get("evidencias", []) if e["id"] in evid_usadas]
    fontes = Counter(r["fonte"] for r in registros)
    tipos = Counter(r["tipo"] for r in registros)

    for rot, e in entidades.items():
        e["papeis"] = dict(e["papeis"])
        e["quantidadeRegistros"] = len(e.pop("registros"))
        e["fontes"] = sorted(e["fontes"])
        e["valor"] = money(e["valor"])
        e["sancoes"] = sum(x["tipo"] == "SANCAO" and x["entidade"] == rot for x in extras)
        e["pep"] = any(x["tipo"] == "PEP" and x["entidade"] == rot for x in extras)
        e["outrasFontes"] = resumo_plat["porEntidade"].get(rot)
        e["documento"] = rot  # reidentificado na exibição
    for o in orgaos.values():
        o["valor"] = money(o["valor"])

    alertas_calc = []
    for a in alertas:
        alertas_calc.append(dict(a, calculo=FORMULAS.get(a["tipo"]) if a.get("valor") else None))
    alertas_calc += _alertas_sancao(registros, extras, ps)
    if not any(r["tipo"] in ("LICITACAO",) for r in registros):
        lacunas.append("Sem registros de licitação no recorte: fracionamento e competição restrita não puderam ser avaliados.")
    if not any(r["tipo"] in ("SOCIO", "ADMINISTRADOR", "EMPRESA") for r in registros):
        lacunas.append("Sem quadro societário (RFB) no recorte: redes societárias, empresas de fachada e ocultação "
                       "de beneficiários não puderam ser avaliadas.")
    if not any("patrimonioFinal" in r for r in registros):
        lacunas.append("Sem dados patrimoniais conciliados: evolução patrimonial não avaliada.")
    if not any(r["tipo"] == "PAGAMENTO" for r in registros):
        lacunas.append("Sem pagamentos no recorte: duplicidade, pagamento acima do contratado e fluxos financeiros não avaliados.")
    if not any(r["tipo"] == "AGENTE_PUBLICO" for r in registros):
        lacunas.append("Sem registros de agentes públicos: conflito de interesses e nepotismo só podem ser avaliados "
                       "por PEP e vínculos societários.")
    if not any(r["tipo"] == "PROCESSO" for r in registros):
        lacunas.append("Sem processos judiciais (DataJud) no recorte.")
    sem_data = sum(1 for r in registros if not r.get("data"))
    if sem_data:
        lacunas.append(f"{sem_data} registro(s) sem data: fora da linha do tempo.")

    return dict(
        investigacao=state["id"], versao=state["versao"], objeto=state.get("objeto", ""), foco=foco or dict(tipo="investigacao"),
        quantidades=dict(registros=len(registros), alertas=len(alertas_calc), entidades=len(entidades), orgaos=len(orgaos),
                         evidencias=len(evidencias), cadastros=len(extras), porTipo=dict(sorted(tipos.items())),
                         porFonte=dict(sorted(fontes.items()))),
        registros=registros, alertas=alertas_calc, entidades=entidades, orgaos=orgaos, cadastros=extras,
        evidencias=evidencias, consultas=state.get("sincronizacoes", []),
        orcamento=state.get("orcamento", []), concentracao=[c for c in state.get("concentracao", [])
                                                             if c.get("orgao") in orgaos],
        financeiro=_financeiro(registros), linhaDoTempo=_linha_do_tempo(registros, extras),
        rede=_rede(state, registros, ps, orgaos), riscos=_riscos(entidades, alertas, por_id, extras, ps),
        lacunas=lacunas, revisoes=state.get("revisoes", {}), plataforma=resumo_plat,
    ), ps


# ─── Versão para o modelo ───────────────────────────────────────────────────

def registro_para_ia(r, ps):
    out = {}
    for k, v in r.items():
        if k in CAMPOS_IDENTIDADE:
            continue
        if k in CAMPOS_ENTIDADE:
            out[k] = ps.mapa.get(v, "[IDENTIFICADOR]")
        elif k in CAMPOS_LIVRES:
            out[k] = ps.higienizar(v, soltos=False) if k in ("documento", "registro", "contrato", "licitacao") else v
        elif k in CAMPOS_TEXTO:
            out[k] = ps.higienizar(v)[:300]
    if r.get("endereco"):
        out["endereco"] = ps.mapa.get("END:" + norm(r["endereco"]), "[ENDERECO]")
    if r["tipo"] == "SOCIO" and not r.get("socio") and r.get("nome"):
        out["socio"] = ps.mapa.get("NOME:" + norm(r["nome"]) + "@" + r.get("raiz", ""), "[PESSOA]")
    return out


# Chaves cujos valores são referências, códigos ou já pseudonimizados: passam intactos.
SEGURAS = {"id", "evidencia", "evidencias", "referencia", "referencias", "documentos", "registro", "sha256",
           "tipo", "categoria", "classificacao", "confianca", "data", "valor", "fonte", "fontes", "pseudonimo",
           "entidade", "de", "para", "orgao", "contrato", "escopo"}


def higienizar_estrutura(obj, ps, chave=None):
    if chave in SEGURAS:
        return obj
    if isinstance(obj, str):
        return ps.higienizar(obj) if len(obj) > 3 and (_DOC_SOLTO.search(obj) or any(c.isalpha() for c in obj)) else obj
    if isinstance(obj, list):
        return [higienizar_estrutura(x, ps, chave) for x in obj]
    if isinstance(obj, dict):
        return {k: (ps.mapa.get(v, v) if k in CAMPOS_ENTIDADE and isinstance(v, str) else higienizar_estrutura(v, ps, k))
                for k, v in obj.items() if k not in CAMPOS_IDENTIDADE}
    return obj
