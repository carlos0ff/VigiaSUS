"""API WSGI do núcleo investigativo, servida pelo proxy de mesma origem."""
import base64
import hashlib
import hmac
import json
import logging
import os
import re
import secrets
import time
from http.cookies import SimpleCookie
from urllib.parse import parse_qs

import requests

from connectors import CLIENTS, SourceError
from investigations import collect, dashboard, synthesis
from storage import Conflict, Store, encode
from public_queries import public_api
from registros import FonteIndisponivel

ROLES=("leitor","analista","revisor")
PREFIX="/api/intelligence"
MAX_BODY=4_000_000

class HTTP(Exception):
    def __init__(self,status,message):
        self.status=status
        super().__init__(message)

def body(env):
    size=int(env.get("CONTENT_LENGTH") or 0)
    if not 0<size<=MAX_BODY:
        raise HTTP("400 Bad Request","Corpo vazio ou acima de 4 MB")
    if env.get("CONTENT_TYPE","").split(";")[0]!="application/json":
        raise HTTP("415 Unsupported Media Type","Use application/json")
    data=json.loads(env["wsgi.input"].read(size))
    if not isinstance(data,dict):
        raise ValueError("Esperado objeto JSON")
    return data

def users():
    return json.loads(os.getenv("INTELLIGENCE_USERS") or "{}")

def cookie(env,token,ttl):
    secure="" if os.getenv("INTELLIGENCE_LOCAL_HTTP")=="1" else "; Secure"
    return ("Set-Cookie",f"vigiasus_session={token}; HttpOnly; SameSite=Strict; Path={PREFIX}; Max-Age={ttl}{secure}")

def authenticate(env,key):
    jar=SimpleCookie()
    jar.load(env.get("HTTP_COOKIE",""))
    token=jar.get("vigiasus_session")
    if token:
        try:
            payload,sign=token.value.split(".")
            if hmac.compare_digest(hmac.digest(key,payload.encode(),"sha256").hex(),sign):
                name,expiry,identity=json.loads(base64.urlsafe_b64decode(payload))
                u=users().get(name,{})
                if expiry>time.time() and u.get("role") in ROLES and identity==hashlib.sha256(u["hash"].encode()).hexdigest():
                    return name,u["role"]
        except (ValueError,KeyError,TypeError):
            pass
    raise HTTP("401 Unauthorized","Entre para acessar a investigação")

def require(role,*allowed):
    if role not in allowed:
        raise HTTP("403 Forbidden","Perfil sem acesso a esta operação")

def visible_report(state,role):
    if role!="leitor":
        return state
    # O leitor vê os indicadores e as referências. Campos livres e originais ficam na equipe de análise.
    from copy import deepcopy
    report=deepcopy(state)
    report["registros"]=[{k:r[k] for k in ("id","tipo","data","valor","fonte","evidencia") if k in r} for r in state["registros"]]
    for alert in report["alertas"]:
        alert["entidades"]=[]
    for ref in report["evidencias"]:
        ref["origem"]="Referência "+ref["id"][:12]
    report["grafo"]=[]
    report["concentracao"]=[]
    report["sincronizacoes"]=[{"fonte":s["fonte"],"quantidade":s["quantidade"]} for s in report["sincronizacoes"]]
    for section in report["relatorio"]:
        if section["secao"] in ("Fontes consultadas","Evidências documentais"):
            section["conteudo"]=report["evidencias"]
        if section["secao"] in ("Análise de receitas e despesas","Análise de fornecedores","Relacionamentos empresariais"):
            section["conteudo"]="Detalhamento disponível aos perfis de análise e revisão."
    return report

def dispatch(env,db,key,headers):
    method=env["REQUEST_METHOD"]
    path=env["PATH_INFO"].removeprefix(PREFIX)
    if method=="POST" and env.get("HTTP_X_REQUESTED_WITH")!="VigiaSUS":
        raise HTTP("403 Forbidden","Cabeçalho de origem ausente")
    if path.startswith("/public/"):
        params={k:v[-1] for k,v in parse_qs(env.get("QUERY_STRING","")).items()}
        try:
            return public_api(path[7:],method,db,lambda:body(env),params)
        except KeyError as err:
            raise HTTP("404 Not Found","Consulta ou recurso indisponível") from err
    if path=="/login" and method=="POST":
        d=body(env)
        name=str(d.get("usuario",""))
        # Limita tentativas por endereço, incluindo usuários inexistentes.
        addr=hashlib.sha256(env.get("REMOTE_ADDR","local").encode()).hexdigest()[:24]
        with db.transaction():
            attempts=db.db.execute("SELECT COUNT(*) FROM audit WHERE actor=? AND event='tentativa' AND ts>unixepoch()-60",(addr,)).fetchone()[0]
            if attempts>=20:
                raise HTTP("429 Too Many Requests","Aguarde um minuto")
            db.log(addr,"tentativa","")
        u=users().get(name,{})
        salt=bytes.fromhex(u.get("salt","00"*16))
        digest=hashlib.pbkdf2_hmac("sha256",str(d.get("senha","")).encode(),salt,600000).hex()
        if not hmac.compare_digest(digest,u.get("hash","")) or u.get("role") not in ROLES:
            raise HTTP("401 Unauthorized","Credenciais inválidas")
        ttl=3600
        payload=base64.urlsafe_b64encode(encode([name,int(time.time())+ttl,hashlib.sha256(u["hash"].encode()).hexdigest()])).decode()
        sig=hmac.digest(key,payload.encode(),"sha256").hex()
        headers.append(cookie(env,payload+"."+sig,ttl))
        with db.transaction():
            db.log(name,"login","")
        return {"usuario":name,"perfil":u["role"]}
    name,role=authenticate(env,key)
    case=""
    match=re.fullmatch(r"/cases/([A-Za-z0-9_-]{1,64})(?:/(versions/[1-9][0-9]{0,8}|evidence/[a-f0-9]{64}|review|synthesis))?",path)
    if match:
        case,action=match.groups()
    with db.transaction():
        db.log(name,method+" "+(path if not match else "/cases/"+(action or "atual").split("/")[0]),case)
    if path=="/logout" and method=="POST":
        headers.append(cookie(env,"",0))
        return {}
    if path=="/session" and method=="GET":
        return dict(usuario=name,perfil=role)
    if path in ("/sancoes","/pep") and method=="GET":
        # Pessoa física: só perfis que trabalham os casos. O documento vai ao
        # log como hash, para a auditoria saber quem consultou quem sem guardar o CPF.
        require(role,"analista","revisor")
        params={k:v[-1] for k,v in parse_qs(env.get("QUERY_STRING","")).items()}
        from public_queries import registros_abertos
        reg=registros_abertos()
        try:
            alvo=params.get("cpf") or params.get("cnpj") or params.get("nome","")
            with db.transaction():
                db.log(name,"consulta "+path.strip("/")+" "+reg.chave_documento(alvo.strip().upper())[:16],"")
            if path=="/pep":
                if set(params)-{"nome","cpf"} or not params:
                    raise ValueError("Informe nome ou cpf")
                return reg.pep(nome=params.get("nome"),cpf=params.get("cpf"))
            if set(params)-{"cpf","cnpj","nome"} or len(params)!=1:
                raise ValueError("Informe cpf, cnpj ou nome")
            if "cpf" in params:
                return reg.sancoes_por_cpf(params["cpf"])
            if "cnpj" in params:
                return reg.sancoes_por_cnpj(params["cnpj"])
            return reg.sancoes_por_nome(params["nome"],pessoas_fisicas=True)
        finally:
            reg.close()
    if path=="/registros/importar" and method=="POST":
        require(role,"revisor")
        from registros import atualizar_tudo, caminho_padrao
        with db.transaction():
            db.log(name,"importar registros","")
        return atualizar_tudo(caminho_padrao(),os.environ["INTELLIGENCE_KEY"])
    if path=="/sources" and method=="GET":
        times=dict(db.db.execute("SELECT source,MAX(ts) FROM response_history WHERE status IN (200,204) GROUP BY source"))
        return [dict(fonte=k,filtros=v.filters,ultimaRespostaEm=times.get(k)) for k,v in CLIENTS.items()]
    if path=="/history" and method=="GET":
        require(role,"analista","revisor")
        return [dict(data=ts,fonte=src,consulta=scope,status=status) for ts,src,scope,status in db.db.execute(
            "SELECT ts,source,scope,status FROM response_history ORDER BY id DESC LIMIT 500")]
    if path in ("/cases","/dashboard") and method=="GET":
        states=[db.version(i) for i, in db.db.execute("SELECT id FROM cases ORDER BY created DESC")]
        if path=="/cases":
            return [{k:s[k] for k in ("id","objeto","versao","atualizadoEm","situacao")} for s in states]
        filters={k:v[-1] for k,v in parse_qs(env.get("QUERY_STRING","")).items()}
        if set(filters)-set("municipio uf orgao inicio fim cpf cnpj contrato fornecedor programa".split()):
            raise ValueError("Filtro desconhecido")
        from analysis import identifier
        for key_id in ("cpf","cnpj","fornecedor"):
            if key_id in filters:
                filters[key_id]=identifier(filters[key_id])
        return dashboard(states,filters)
    if path=="/analyze" and method=="POST":
        require(role,"analista","revisor")
        d=body(env)
        case=d.get("investigacao","")
        if not re.fullmatch(r"[A-Za-z0-9_-]{1,64}",case):
            raise ValueError("Identificador da investigação inválido")
        return collect(db,case,d,name)
    if match:
        if method=="GET" and not action:
            return visible_report(db.version(case),role)
        if method=="GET" and action and action.startswith("versions/"):
            return visible_report(db.version(case,int(action.split("/")[1])),role)
        if method=="GET" and action and action.startswith("evidence/"):
            require(role,"analista","revisor")
            raw=db.read_evidence(case,action.split("/")[1])
            return dict(sha256=hashlib.sha256(raw).hexdigest(),base64=base64.b64encode(raw).decode())
        if method=="POST" and action in ("review","synthesis"):
            d=body(env)
            expected=d.get("versaoBase")
            state=db.version(case)
            if expected!=state["versao"]:
                raise Conflict("Recarregue a versão atual")
            if action=="review":
                require(role,"revisor")
                aid=d["alerta"]
                if aid not in {a["id"] for a in state["alertas"]} or d["decisao"] not in ("diligenciar","arquivar","confirmar inconsistência") or not str(d.get("justificativa","")).strip():
                    raise ValueError("Informe alerta, decisão e justificativa")
                state["revisoes"][aid]=dict(decisao=d["decisao"],justificativa=d["justificativa"],revisor=name,data=int(time.time()))
                if len(state["revisoes"])==len(state["alertas"]) and all(r["decisao"]!="diligenciar" for r in state["revisoes"].values()):
                    state["situacao"]="revisada"
                else:
                    state["situacao"]="em andamento"
            else:
                require(role,"analista","revisor")
                state["sinteseIA"]=synthesis(state)
            with db.transaction():
                db.save(case,state,expected)
                db.log(name,action,case)
            return state
    raise HTTP("404 Not Found","Recurso inexistente")

def application(env,start_response):
    from registros import iniciar_atualizacao_periodica
    iniciar_atualizacao_periodica()
    from nacional import iniciar
    iniciar()
    headers=[("Content-Type","application/json; charset=utf-8"),("Cache-Control","no-store"),("X-Content-Type-Options","nosniff")]
    status="200 OK"
    db=None
    try:
        secret=os.getenv("INTELLIGENCE_KEY")
        if not secret:
            raise HTTP("503 Service Unavailable","Configure a chave de criptografia no servidor")
        key=base64.b64decode(secret,validate=True)
        if len(key)!=32:
            raise HTTP("503 Service Unavailable","A chave deve conter 32 bytes")
        path=os.getenv("INTELLIGENCE_DB","intelligence.sqlite")
        if env["PATH_INFO"].startswith(PREFIX+"/public/"):
            path+=".public"
        db=Store(path,secret)
        days=int(os.getenv("INTELLIGENCE_RETENTION_DAYS","365"))
        if days<1:
            raise HTTP("503 Service Unavailable","Retenção inválida")
        db.purge(days)
        data=dispatch(env,db,hmac.digest(key,b"sessao-v1","sha256"),headers)
    except HTTP as e:
        status,data=e.status,{"erro":str(e)}
    except Conflict as e:
        status,data="409 Conflict",{"erro":str(e)}
    except FonteIndisponivel as e:
        status,data="502 Bad Gateway",{"erro":str(e)}
    except (SourceError,requests.RequestException) as e:
        status,data="502 Bad Gateway",{"erro":str(e) if isinstance(e,SourceError) else "Falha de comunicação com a fonte"}
    except (ValueError,TypeError,KeyError,IndexError) as e:
        status,data="400 Bad Request",{"erro":str(e)[:240]}
    except Exception:
        logging.exception("Falha no núcleo de inteligência")
        status,data="500 Internal Server Error",{"erro":"Falha interna na investigação"}
    finally:
        if db:
            db.close()
    start_response(status,headers)
    return [encode(data)]
