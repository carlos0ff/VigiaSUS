import hashlib
from datetime import date


from analysis import analyze, normalize
from connectors import CLIENTS, SourceError
from receita import Receita
from storage import encode

CLIENTS[Receita.name]=Receita

def fetch_source(store, request, previous):
    source=request["fonte"]
    if source not in CLIENTS:
        raise ValueError("Fonte desconhecida")
    filters=request.get("filtros",{})
    if not isinstance(filters,dict) or set(filters)!=set(CLIENTS[source].filters):
        raise ValueError("Filtros obrigatórios: "+", ".join(CLIENTS[source].filters))
    scope=hashlib.sha256(encode([source,filters])).hexdigest()
    # Um período PNCP pode avançar por dia sem perder publicações do último dia coletado.
    query=filters.copy()
    if source=="pncp" and request.get("incremental"):
        cursors=[s for s in previous if s["fonte"]==source and s["filtros"].get("cnpjOrgao")==filters["cnpjOrgao"]
                 and s["filtros"]["inicio"]<=filters["inicio"]<=s["filtros"]["fim"]<=filters["fim"]]
        if cursors:
            query["inicio"]=max(s["filtros"]["fim"] for s in cursors)
    client=CLIENTS[source](store)
    pages=[]
    size=count=0
    try:
        for origin,raw,documents in client.read(query):
            size+=len(raw)
            count+=len(documents)
            if size>32_000_000 or count>5000:
                raise ValueError("Consulta acima do limite. Restrinja os filtros.")
            scope_url=origin
            pages.append(("pncp" if source == "pncp-territorio" else source,scope_url,raw,[normalize(r) for r in documents]))
    finally:
        client.http.close()
    summary=dict(fonte=source,filtros=filters,consultaEfetiva=query,escopo=scope,quantidade=count)
    if getattr(client,"total",None) is not None:
        summary["total"]=client.total
    return pages,summary

def collect(store,case,request,actor,*,snapshot=False):
    expected=request.get("versaoBase",0)
    if type(expected)!=int or expected<0:
        raise ValueError("Versão inválida")
    prev=store.version(case) if expected else {}
    if prev.get("versao",0)!=expected:
        from storage import Conflict
        raise Conflict("Versão desatualizada")
    if snapshot:
        prev={}
    obj=request.get("objeto",prev.get("objeto",""))
    if not isinstance(obj,str) or not 1<=len(obj.strip())<=500:
        raise ValueError("Descreva o objeto da investigação")
    pages=[]
    sync=list(prev.get("sincronizacoes",[]))
    records={r["id"]:r for r in prev.get("registros",[])}
    evidence={r["id"]:r for r in prev.get("evidencias",[])}
    requested=request.get("consultas",[])
    if not isinstance(requested,list) or len(requested)>9:
        raise ValueError("Use até nove consultas por versão")
    for item in requested:
        lot,summary=fetch_source(store,item,sync)
        pages.extend(lot)
        sync.append(summary)
    submitted=request.get("documentos",[])
    if not isinstance(submitted,list) or len(submitted)>2000:
        raise ValueError("Use até 2.000 documentos por versão")
    for d in submitted:
        if not isinstance(d,dict) or not isinstance(d.get("origem"),str) or not d["origem"].strip():
            raise ValueError("Documento exige referência à origem")
        source="documental"
        raw=encode(d["original"])
        r=normalize(d["registro"])
        pages.append((source,d["origem"],raw,[r]))
    if not pages and not requested:
        raise ValueError("Selecione uma fonte ou inclua documentos")
    with store.transaction():
        store.db.execute("INSERT OR IGNORE INTO cases(id,created,updated) VALUES(?,unixepoch(),unixepoch())",(case,))
        for source,origin,raw,rows in pages:
            ref=store.evidence(case,origin,raw)
            evidence.setdefault(ref["id"],ref)
            for r in rows:
                rid=hashlib.sha256(encode([source,origin if source=="documental" else "",r["tipo"],r["registro"]])).hexdigest()[:28]
                records[rid]=dict(r,id=rid,fonte=source,evidencia=ref["id"])
        if len(records)>10000 or len(evidence)>3000:
            raise ValueError("Limite por investigação excedido. Restrinja o recorte.")
        result=analyze(obj,list(records.values()),list(evidence.values()))
        previous_alerts={a["id"]:a for a in prev.get("alertas",[])}
        reviews={a["id"]:prev["revisoes"][a["id"]] for a in result["alertas"]
                 if a["id"] in prev.get("revisoes",{}) and a==previous_alerts.get(a["id"])}
        state=dict(id=case,objeto=obj,registros=list(records.values()),evidencias=list(evidence.values()),
                   sincronizacoes=sync,revisoes=reviews,situacao="em andamento",**result)
        state=store.save(case,state,expected)
        store.log(actor,"analise",case)
    return state

def synthesis(state):
    # Síntese em etapas, com referências verificadas: ver ia.py.
    from ia import sintetizar
    return sintetizar(state)

def dashboard(states,filters):
    rows=[]
    alerts=[]
    cases=0
    def matches(r):
        for k,v in filters.items():
            if k=="inicio" and r.get("data","")<v or k=="fim" and (not r.get("data") or r["data"]>v):
                return False
            if k in ("cpf","cnpj") and v not in [r.get(x) for x in (k,"fornecedor","socio","administrador","agente","beneficiario","orgao")]:
                return False
            if k not in ("inicio","fim","cpf","cnpj") and str(r.get(k,"")).casefold()!=v.casefold():
                return False
        return True
    for state in states:
        selected=[r for r in state["registros"] if matches(r)]
        if not filters or selected:
            cases+=state["situacao"]=="em andamento"
        ids={r["id"] for r in selected}
        alerts.extend(a for a in state["alertas"] if ids.intersection(a["documentos"]))
        rows.extend(selected)
    unique={r["id"]:r for r in rows}
    unique_alerts={a["id"]:a for a in alerts}
    from analysis import amount,money
    def total(kind):
        vals=[amount(r["valor"]) for r in unique.values() if r["tipo"]==kind]
        return money(sum(vals)) if vals else None
    trend={}
    for r in unique.values():
        if r["tipo"]=="PAGAMENTO" and r.get("data"):
            month=r["data"][:7]
            trend[month]=trend.get(month,0)+amount(r["valor"])
    territory={}
    for a in unique_alerts.values():
        for loc in {unique[i].get("municipio") or unique[i].get("uf") or "Sem localidade" for i in a["documentos"] if i in unique}:
            territory[loc]=territory.get(loc,0)+1
    return dict(investigacoes=cases,contratos=sum(r["tipo"]=="CONTRATO" for r in unique.values()),
                fornecedores=len({r["fornecedor"] for r in unique.values() if r.get("fornecedor")}),
                recursos=total("RECURSO_RECEBIDO"),despesas=total("PAGAMENTO"),
                alertasFinanceiros=sum(a["categoria"]=="financeiro" for a in unique_alerts.values()),
                alertasSocietarios=sum(a["categoria"]=="societário" for a in unique_alerts.values()),
                valoresQuestionaveis=[{"alerta":a["id"],"valor":a["valor"]} for a in unique_alerts.values() if a["valor"]],
                territorial=territory,evolucao={k:money(v) for k,v in sorted(trend.items())})
