"""Consultas públicas. O acervo só recebe registros dos conectores oficiais."""
import hashlib
import re
import time

from connectors import CLIENTS
from investigations import collect, dashboard
from storage import Conflict, encode

NAMES = {
    "pncp": "Contratos do PNCP", "siconfi": "Despesa em saúde · SICONFI",
    "obrasgov": "Projetos do Obrasgov", "transferegov": "Planos do Transferegov",
    "tcu": "Certidões do TCU", "cgu-auditorias": "Auditorias da CGU",
    "datajud": "Processos do DataJud", "transparencia": "Contratos da Transparência",
    "receita-cnpj": "Cadastro da Receita Federal",
    "ibge-distritos": "Distritos municipais · IBGE",
    "pncp-territorio": "Contratos do PNCP por território",
}

def query(store, data):
    if set(data) != {"fonte", "filtros"}:
        raise ValueError("Selecione uma fonte oficial e preencha os filtros.")
    source = data["fonte"]
    filters = data["filtros"]
    if source not in CLIENTS or not isinstance(filters, dict) or set(filters) != set(CLIENTS[source].filters):
        raise ValueError("Filtros incompatíveis com a fonte.")
    if any(not isinstance(v,str) or not v.strip() or len(v)>64 for v in filters.values()):
        raise ValueError("Valor de filtro inválido.")
    filters = {k: v.strip() for k,v in filters.items()}
    if source=="pncp":
        filters["cnpjOrgao"]=re.sub(r"[./-]", "", filters["cnpjOrgao"]).upper()
    case = hashlib.sha256(encode([source,filters])).hexdigest()[:32]
    prior = store.db.execute("SELECT id FROM cases WHERE id=?", (case,)).fetchone()
    if prior:
        saved = store.version(case)
        if saved["atualizadoEm"] >= time.time()-900:
            return saved
    version = saved["versao"] if prior else 0
    title = NAMES[source]+" · "+" · ".join(filters[k] for k in CLIENTS[source].filters)
    try:
        return collect(store,case,dict(objeto=title,versaoBase=version,consultas=[dict(fonte=source,filtros=filters)]),
                       "consulta-publica", snapshot=True)
    except Conflict:
        return store.version(case)

def registros_abertos():
    """Cadastros oficiais (sanções e PEP), num arquivo próprio."""
    import os
    from registros import Registros, caminho_padrao
    return Registros(caminho_padrao(), os.environ["INTELLIGENCE_KEY"])

def public_api(path, method, store, read_body, params):
    if path.startswith("/nacional/"):
        # Coleta nacional do PNCP: banco próprio, ver nacional.py.
        from nacional import api
        return api(path[9:], method, read_body, params)
    if path=="/providers" and method=="GET":
        from providers import listar
        reg = registros_abertos()
        try:
            situacao = reg.situacao()
        finally:
            reg.close()
        ultimas = dict(store.db.execute(
            "SELECT source,MAX(ts) FROM response_history WHERE status IN (200,204) GROUP BY source"))
        return listar(ultimas, situacao)
    if path=="/registros" and method=="GET":
        reg = registros_abertos()
        try:
            return reg.situacao()
        finally:
            reg.close()
    if path=="/sancoes" and method=="GET":
        # Consulta aberta só para empresas e entidades. Pessoas físicas exigem login.
        if set(params)-{"cnpj","nome"} or len(params)!=1:
            raise ValueError("Informe cnpj ou nome")
        reg = registros_abertos()
        try:
            if "cnpj" in params:
                return reg.sancoes_por_cnpj(params["cnpj"])
            return reg.sancoes_por_nome(params["nome"], pessoas_fisicas=False)
        finally:
            reg.close()
    if path=="/sources" and method=="GET":
        return [dict(fonte=k,nome=NAMES[k],filtros=c.filters) for k,c in CLIENTS.items()]
    if path=="/analyze" and method=="POST":
        return query(store,read_body())
    if path=="/cases" and method=="GET":
        states=(store.version(k) for k, in store.db.execute("SELECT id FROM cases ORDER BY created DESC, id"))
        return [{k:s[k] for k in ("id","objeto","versao","atualizadoEm","situacao")} for s in states]
    if path=="/dashboard" and method=="GET":
        if set(params)-set("municipio uf orgao inicio fim cpf cnpj contrato fornecedor programa".split()):
            raise ValueError("Filtro desconhecido")
        from analysis import identifier
        for k in ("cpf","cnpj","fornecedor"):
            if k in params:
                params[k]=identifier(params[k])
        return dashboard((store.version(k) for k, in store.db.execute("SELECT id FROM cases ORDER BY created")),params)
    match=re.fullmatch(r"/cases/([a-f0-9]{32})(?:/versions/([1-9][0-9]{0,8}))?",path)
    if match and method=="GET":
        return store.version(match[1],int(match[2]) if match[2] else None)
    raise KeyError("Consulta pública inexistente")
