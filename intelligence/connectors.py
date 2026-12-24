"""Consultas oficiais delimitadas pelos filtros de cada serviço."""
import csv
import hashlib
import io
import json
import os
import re
import time
from datetime import date
from decimal import Decimal

import requests

from storage import encode

class SourceError(Exception):
    pass

def checked(query, key, pattern):
    value = str(query.get(key, ""))
    if not re.fullmatch(pattern, value):
        raise ValueError(f"Filtro inválido: {key}")
    return value

def doc(tipo, ident, **fields):
    return {"tipo": tipo, "registro": str(ident), **{k: v for k,v in fields.items() if v is not None}}

def br_money(value):
    if isinstance(value, str) and "," in value:
        return value.replace(".", "").replace(",", ".")
    return str(value) if value is not None else None

class Client:
    interval = 1.0
    def __init__(self, store):
        self.store = store
        self.http = requests.Session()

    def fetch(self, url, params=None, body=None, headers=None):
        method = "POST" if body is not None else "GET"
        scope = hashlib.sha256(encode([self.name,url,params,body])).hexdigest()
        cached = self.store.cached(scope, 900)
        origin = requests.Request(method,url,params=params).prepare().url
        if cached is not None:
            return origin,cached
        for attempt in range(3):
            self.store.wait_turn(self.name,self.interval)
            with self.http.request(method,url,params=params,json=body,headers=headers,timeout=(5,25),
                                   stream=True,allow_redirects=False) as response:
                self.store.response(self.name,scope,response.status_code)
                if response.status_code in (429,502,503,504) and attempt < 2:
                    delay = response.headers.get("Retry-After", str(2**attempt))
                    if not delay.isdigit() or int(delay)>20:
                        raise SourceError("A fonte solicitou uma pausa. Tente mais tarde.")
                    time.sleep(int(delay))
                    continue
                if response.status_code not in (200,204):
                    raise SourceError(f"Fonte retornou HTTP {response.status_code}")
                raw = bytearray()
                for chunk in response.iter_content(65536):
                    raw.extend(chunk)
                    if len(raw)>12_000_000:
                        raise SourceError("Resposta excedeu o limite por página")
            break
        self.store.remember(scope,bytes(raw))
        return origin,bytes(raw)

    def pages(self, url, params, page_key, items_key, total_key, normalize):
        for page in range(1,101):
            origin, raw = self.fetch(url,dict(params,**{page_key:page}))
            if not raw:
                yield origin,raw,[]
                return
            data = json.loads(raw,parse_float=Decimal)
            rows = data[items_key]
            if not isinstance(rows,list) or data[total_key] < 0:
                raise SourceError("Paginação incompatível")
            yield origin,raw,[normalize(row) for row in rows]
            if page >= data[total_key]:
                return
        raise SourceError("Mais de 100 páginas. Reduza o período ou o escopo.")

class IBGEDistritos(Client):
    name = "ibge-distritos"
    filters = ["municipio"]

    def read(self, q):
        municipio = checked(q, "municipio", r"[0-9]{7}")
        url = f"https://servicodados.ibge.gov.br/api/v1/localidades/municipios/{municipio}/distritos"
        origin, raw = self.fetch(url)
        rows = json.loads(raw)
        if not isinstance(rows, list):
            raise SourceError("Resposta de distritos do IBGE incompatível")
        yield origin, raw, [
            doc("DISTRITO", row["id"], nome=row["nome"], municipio=municipio,
                descricao=f"Distrito {row['nome']}")
            for row in rows
        ]

class PNCPTerritorio(Client):
    name = "pncp-territorio"
    filters = ["territorio", "pagina"]

    def read(self, q):
        territorio = checked(q, "territorio", r"(?:[0-9]{7}|[A-Z]{2})")
        pagina = int(checked(q, "pagina", r"[1-9][0-9]{0,2}"))
        params = dict(q="", tipos_documento="contrato", status="todos",
                      pagina=pagina, tam_pagina=50)
        params["municipios" if territorio.isdigit() else "ufs"] = territorio
        origin, raw = self.fetch("https://pncp.gov.br/api/search/", params)
        data = json.loads(raw)
        rows = data.get("items")
        if not isinstance(rows, list):
            raise SourceError("Resposta de busca do PNCP incompatível")
        total = data.get("total")
        # Total informado pelo PNCP para o território, usado na paginação completa.
        self.total = total if isinstance(total, int) and total >= 0 else None
        docs = []
        for row in rows:
            local = str(row.get("codigo_ibge") or "")
            uf = str(row.get("uf") or "").upper()
            if (territorio.isdigit() and local != territorio) or (not territorio.isdigit() and uf != territorio):
                continue
            ident = row.get("numero_controle_pncp")
            if not ident:
                continue
            docs.append(doc("CONTRATO", ident, contrato=ident,
                licitacao=row.get("numero_contratacao"), fornecedor=row.get("fornecedor_ni"),
                nome=row.get("fornecedor_nome"), orgao=row.get("orgao_cnpj"),
                nomeOrgao=row.get("orgao_nome"), descricao=row.get("description"),
                municipio=local, uf=uf, data=(row.get("data_publicacao_pncp") or "")[:10],
                valor=br_money(row.get("valor_global")), modalidade=row.get("modalidade_licitacao_nome")))
        yield origin, raw, docs

class PNCP(Client):
    name = "pncp"
    filters = ["inicio","fim","cnpjOrgao"]
    def read(self,q):
        a,b = (date.fromisoformat(q[k]) for k in ("inicio","fim"))
        if not 0 <= (b-a).days <= 31:
            raise ValueError("Use até 32 dias por coleta PNCP")
        params = dict(dataInicial=a.strftime("%Y%m%d"),dataFinal=b.strftime("%Y%m%d"),cnpjOrgao=checked(q,"cnpjOrgao",r"[A-Z0-9]{12}[0-9]{2}"))
        def normalize(r):
            return doc("CONTRATO",r["numeroControlePNCP"],contrato=r["numeroControlePNCP"],
                       licitacao=r.get("numeroControlePncpCompra"),fornecedor=r.get("niFornecedor"),
                       nome=r.get("nomeRazaoSocialFornecedor"),orgao=r["orgaoEntidade"]["cnpj"],
                       nomeOrgao=r["orgaoEntidade"].get("razaoSocial"),descricao=r.get("objetoContrato"),
                       municipio=r["unidadeOrgao"].get("codigoIbge"),uf=r["unidadeOrgao"].get("ufSigla"),
                       data=r.get("dataPublicacaoPncp","")[:10],valor=br_money(r.get("valorGlobal")))
        yield from self.pages("https://pncp.gov.br/api/consulta/v1/contratos",params,"pagina","data","totalPaginas",normalize)

class Obras(Client):
    name = "obrasgov"
    filters = ["projeto"]
    def read(self,q):
        params = {"id_projeto_investimento":checked(q,"projeto",r"[\w.-]{1,40}")}
        def normalize(r):
            return doc("OBRA",r["id_projeto_investimento"],orgao=r.get("cnpj_organizacao_resp"),
                       uf=r.get("uf_principal"),data=r.get("dt_cadastro"),descricao=r.get("desc_nome"))
        yield from self.pages("https://api-publica.obrasgov.gestao.gov.br/obras/projeto-investimento",params,"pagina","data","total_pages",normalize)

class Transferencias(Client):
    name = "transferegov"
    filters = ["plano"]
    def read(self,q):
        params = {"id_plano_acao":checked(q,"plano","[0-9]{1,12}")}
        def normalize(r):
            return doc("PLANO_TRANSFERENCIA",r["id_plano_acao"],transferencia=r.get("codigo_plano_acao"),
                       programa=r.get("id_programa"),beneficiario=r.get("id_beneficiario"),data=r.get("data_aceite_plano_acao"))
        yield from self.pages("https://api-publica.transferegov.gestao.gov.br/especiais/planos-acao-especiais",params,"pagina","data","total_pages",normalize)

class Transparencia(Client):
    name = "transparencia"
    filters = ["orgao","inicio","fim"]
    interval = 1.5
    def read(self,q):
        key = secret("TRANSPARENCIA_API_KEY")
        start,end = (date.fromisoformat(q[k]) for k in ("inicio","fim"))
        if not 0 <= (end-start).days <= 31:
            raise ValueError("Selecione até 32 dias")
        params = dict(codigoOrgao=checked(q,"orgao","[0-9]{5}"),dataInicial=start.strftime("%d/%m/%Y"),dataFinal=end.strftime("%d/%m/%Y"))
        for page in range(1,101):
            origin,raw = self.fetch("https://api.portaldatransparencia.gov.br/api-de-dados/contratos",dict(params,pagina=page),headers={"chave-api-dados":key})
            rows=json.loads(raw,parse_float=Decimal)
            if not isinstance(rows,list):
                raise SourceError("Formato inesperado no Portal da Transparência")
            yield origin,raw,[doc("CONTRATO",r["id"],contrato=str(r["id"]),orgao=params["codigoOrgao"],
                                  valor=br_money(r.get("valorFinalCompra"))) for r in rows]
            if not rows:
                return
        raise SourceError("Reduza o período de contratos")

def secret(name):
    value=os.getenv(name)
    if not value:
        raise SourceError(f"Configure {name} no servidor")
    return value

class Datajud(Client):
    name="datajud"
    filters=["tribunal","processo"]
    def read(self,q):
        court=checked(q,"tribunal","[a-z0-9]{2,12}")
        number=checked(q,"processo",r"[0-9]{20}")
        body={"query":{"match":{"numeroProcesso":number}},"size":100,"sort":[{"@timestamp":"asc"}]}
        for page in range(100):
            origin,raw=self.fetch(f"https://api-publica.datajud.cnj.jus.br/api_publica_{court}/_search",body=body,headers={"Authorization":"APIKey "+secret("DATAJUD_API_KEY")})
            hits=json.loads(raw)["hits"]["hits"]
            yield origin,raw,[doc("PROCESSO",r["_id"],processo=number,orgao=court) for r in hits if r["_source"]["numeroProcesso"]==number]
            if len(hits)<100:
                return
            cursor=hits[-1]["sort"]
            if cursor==body.get("search_after"):
                raise SourceError("Cursor sem avanço no DataJud")
            body["search_after"]=cursor
        raise SourceError("Limite de páginas do DataJud")

class TCU(Client):
    name="tcu"
    filters=["cnpj"]
    def read(self,q):
        cnpj=checked(q,"cnpj",r"[A-Z0-9]{12}[0-9]{2}")
        origin,raw=self.fetch("https://certidoes-apf.apps.tcu.gov.br/api/rest/publico/certidoes/"+cnpj)
        data=json.loads(raw)
        yield origin,raw,[doc("CERTIDAO",cnpj+"/"+r["tipo"],fornecedor=cnpj,descricao=r["situacao"]) for r in data["certidoes"]]

class Auditorias(Client):
    name="cgu-auditorias"
    filters=["tarefa"]
    def read(self,q):
        task=checked(q,"tarefa","[0-9]{1,12}")
        origin,raw=self.fetch("https://dadosabertos-download.cgu.gov.br/Auditorias/Auditorias.csv")
        try:
            content=raw.decode("utf-8-sig")
        except UnicodeDecodeError:
            content=raw.decode("cp1252")
        reader=csv.DictReader(io.StringIO(content),delimiter=";")
        if "IdTarefa" not in (reader.fieldnames or []):
            raise SourceError("Cabeçalho de auditorias incompatível")
        yield origin,raw,[doc("AUDITORIA",task,descricao=r["Titulo"],orgao=r["SiglasOrgaos"]) for r in reader if r["IdTarefa"]==task]

class Siconfi(Client):
    name="siconfi"
    filters=["municipio","ano"]
    def read(self,q):
        cod=checked(q,"municipio","[0-9]{7}")
        year=checked(q,"ano","20[0-9]{2}")
        offset=0
        for page in range(100):
            origin,raw=self.fetch("https://apidatalake.tesouro.gov.br/ords/siconfi/tt/dca",
                    dict(an_exercicio=year,id_ente=cod,no_anexo="DCA-Anexo I-E",offset=offset))
            data=json.loads(raw,parse_float=Decimal)
            rows=data["items"]
            records=[]
            for r in rows:
                if r.get("conta")!="10 - Saúde":
                    continue
                kind={"Despesas Empenhadas":"EMPENHO","Despesas Liquidadas":"LIQUIDACAO","Despesas Pagas":"PAGAMENTO"}.get(r["coluna"])
                if kind:
                    records.append(doc("TOTAL_"+kind,f"{cod}/{year}/{kind}",municipio=cod,exercicio=year,
                                    orgao=cod,data=year+"-12-31",valor=br_money(r["valor"])))
            yield origin,raw,records
            if not data["hasMore"]:
                return
            if not rows:
                raise SourceError("Página vazia antes do fim da DCA")
            offset+=len(rows)
        raise SourceError("Paginação incompleta da DCA")

CLIENTS={c.name:c for c in (PNCP,PNCPTerritorio,Obras,Transferencias,Transparencia,Datajud,TCU,Auditorias,Siconfi,IBGEDistritos)}
