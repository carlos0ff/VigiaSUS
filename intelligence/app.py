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
ESTATICOS={"/ia/painel":("painel-ia.html","text/html; charset=utf-8"),
           "/ia/publico/agentes.js":("agentes-widget.js","text/javascript; charset=utf-8"),
           "/ia/chat":("chat-ia.html","text/html; charset=utf-8"),
           "/ia/chat.js":("chat.js","text/javascript; charset=utf-8"),
           "/ia/chat.css":("chat.css","text/css; charset=utf-8"),
           "/ia/painel.js":("painel.js","text/javascript; charset=utf-8"),
           "/ia/painel.css":("painel.css","text/css; charset=utf-8")}
PURGE_INTERVAL=3600
_last_purge={}
PREFIX="/api/intelligence"
MAX_BODY=4_000_000

class Arquivo:
    """Resposta que não é JSON: o PDF do relatório e a página da equipe de agentes."""
    # A página só carrega o próprio script e estilo; nada de fora, nada embutido executável.
    CSP="default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' data:; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'self'"
    def __init__(self,corpo,tipo,nome=None,cache="no-store"):
        self.corpo,self.tipo,self.nome,self.cache=corpo,tipo,nome,cache
    def cabecalhos(self):
        h=[("Content-Type",self.tipo),("Cache-Control",self.cache),("X-Content-Type-Options","nosniff"),
           ("Content-Security-Policy",self.CSP),("Referrer-Policy","no-referrer")]
        if self.nome:
            h.append(("Content-Disposition",f'attachment; filename="{self.nome}"'))
        return h

class Fluxo:
    """Resposta em linhas JSON (NDJSON) enviadas à medida que o servidor trabalha: as etapas do
    chat com os agentes. Sem buffer no nginx, para os eventos chegarem na hora."""
    def __init__(self,eventos):
        self.eventos=eventos
    def cabecalhos(self):
        return [("Content-Type","application/x-ndjson; charset=utf-8"),("Cache-Control","no-store"),
                ("X-Content-Type-Options","nosniff"),("X-Accel-Buffering","no")]
    def __iter__(self):
        try:
            for evento in self.eventos:
                yield encode(evento)+b"\n"
        except GeneratorExit:
            raise
        except Exception as e:
            logging.exception("Falha no chat em etapas")
            erro="O modelo de IA não respondeu agora. Tente de novo em instantes." if isinstance(e,requests.RequestException) \
                else (str(e)[:240] if isinstance(e,SourceError) else "Falha interna ao gerar a resposta.")
            yield encode(dict(erro=erro))+b"\n"
    def close(self):
        # O cliente cancelou ou saiu: fecha o gerador, que fecha a conexão com o modelo.
        close=getattr(self.eventos,"close",None)
        if close:
            close()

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

def conversa(db,d,perfil,ator):
    """Pergunta a um dos seis agentes sobre uma análise concluída (chat_ia.py)."""
    import analises_ia as ia
    from chat_ia import JANELA, LIMITE_EQUIPE, LIMITE_PUBLICO, responder, validar_pedido
    agente,analise,mensagens=validar_pedido(d)
    limite=LIMITE_PUBLICO if perfil=="publico" else LIMITE_EQUIPE
    with db.transaction():
        usados=db.db.execute("SELECT COUNT(*) FROM audit WHERE actor=? AND event='chat ia' AND ts>unixepoch()-?",
                             (ator,JANELA)).fetchone()[0]
        if usados>=limite:
            raise HTTP("429 Too Many Requests","Limite de perguntas atingido. Tente de novo em alguns minutos.")
        db.log(ator,"chat ia","")
    rel=exibicao=None
    if analise:
        try:
            if perfil=="publico":
                _,rel=ia.publico_obter(db,analise)
            else:
                pedido=ia.obter(db,analise)
                if pedido["status"] not in ("concluida","concluida_com_falhas"):
                    raise KeyError("Relatório ainda não disponível")
                dados=ia.resultado(db,analise)
                rel=ia.visao(dados,"leitor")  # o modelo só vê a versão pseudonimizada
                if perfil!="leitor":
                    exibicao=dados["exibicao"]
        except KeyError as e:
            raise HTTP("404 Not Found",str(e)) from e
    if d.get("progresso") is True:
        # Etapas reais (contexto, geração no modelo, verificação) e a resposta verificada no fim.
        from chat_ia import responder_em_etapas
        def eventos():
            for ev in responder_em_etapas(rel,agente,mensagens):
                if exibicao and "resposta" in ev:
                    from dossie import reidentificar
                    ev["resposta"]["texto"]=reidentificar(ev["resposta"]["texto"],exibicao)
                yield ev
        return Fluxo(eventos())
    resposta=responder(rel,agente,mensagens)
    if exibicao:
        from dossie import reidentificar
        resposta["texto"]=reidentificar(resposta["texto"],exibicao)
    return resposta

def equipe_ia_publica(db,path):
    """Análises da equipe de agentes sem login, só na versão pseudonimizada (perfil leitor)."""
    import analises_ia as ia
    if path=="/agentes.js":
        arquivo,tipo=ESTATICOS["/ia/publico/agentes.js"]
        with open(os.path.join(os.path.dirname(os.path.abspath(__file__)),"static",arquivo),"rb") as f:
            return Arquivo(f.read(),tipo,cache="no-cache")
    if path=="/analises":
        return ia.publico_listar(db)
    if path=="/fontes-usadas":
        return ia.publico_fontes_usadas(db)
    if path=="/estado":
        # Situação real do modelo de IA, para o status dos agentes no chat.
        from chat_ia import estado_modelo
        return estado_modelo()
    match=re.fullmatch(r"/analises/([a-f0-9]{24})(/pdf)?",path)
    if not match:
        raise HTTP("404 Not Found","Recurso inexistente")
    try:
        pedido,rel=ia.publico_obter(db,match[1])
    except KeyError as e:
        raise HTTP("404 Not Found",str(e)) from e
    if match[2]:
        from relatorio_pdf import gerar
        return Arquivo(gerar(pedido,rel),"application/pdf",f"vigiasus-analise-{match[1][:12]}.pdf")
    return dict(pedido,relatorio=rel)

def equipe_ia(env,db,path,method,name,role):
    """Equipe de agentes investigativos (agentes.py), processada em fila (analises_ia.py)."""
    import analises_ia as ia
    params={k:v[-1] for k,v in parse_qs(env.get("QUERY_STRING","")).items()}
    if path=="/analises" and method=="POST":
        require(role,"analista","revisor")
        d=body(env)
        case=d.get("investigacao","")
        if not isinstance(case,str) or not re.fullmatch(r"[A-Za-z0-9_-]{1,64}",case):
            raise ValueError("Identificador da investigação inválido")
        return ia.solicitar(db,case,d.get("foco"),name)
    if path=="/analises" and method=="GET":
        case=params.get("investigacao")
        if case is not None and not re.fullmatch(r"[A-Za-z0-9_-]{1,64}",case):
            raise ValueError("Identificador da investigação inválido")
        return ia.listar(db,case)
    if path=="/chat" and method=="POST":
        return conversa(db,body(env),role,name)
    if path=="/alvos" and method=="GET":
        # Lista documentos de pessoas e empresas: só perfis que trabalham os casos.
        require(role,"analista","revisor")
        return ia.alvos(db.version(params.get("investigacao","")))
    match=re.fullmatch(r"/analises/([a-f0-9]{24})(/envio|/pdf)?",path)
    if match and method=="GET":
        pedido=ia.obter(db,match[1])
        if match[2]=="/pdf":
            if pedido["status"] not in ("concluida","concluida_com_falhas"):
                raise HTTP("409 Conflict","A análise ainda não terminou")
            from relatorio_pdf import gerar
            with db.transaction():
                db.log(name,"pdf analise ia",pedido["investigacao"])
            return Arquivo(gerar(pedido,ia.visao(ia.resultado(db,match[1]),role)),"application/pdf",
                           f"vigiasus-analise-{match[1][:12]}.pdf")
        if match[2]:
            # O que foi enviado ao modelo (pseudonimizado), para auditoria do prompt.
            require(role,"analista","revisor")
            return dict(pedido,envio=ia.resultado(db,match[1])["envio"])
        if pedido["status"] in ("concluida","concluida_com_falhas"):
            pedido["relatorio"]=ia.visao(ia.resultado(db,match[1]),role)
        return pedido
    raise HTTP("404 Not Found","Recurso inexistente")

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
    if path=="/ia/publico/chat" and method=="POST":
        # Chat sem login: só o relatório pseudonimizado, com limite por cliente.
        client=env.get("HTTP_X_REAL_IP") or env.get("REMOTE_ADDR","local")
        return conversa(db,body(env),"publico","chat:"+hashlib.sha256(client.encode()).hexdigest()[:24])
    if path.startswith("/ia/publico/") and method=="GET":
        return equipe_ia_publica(db,path[len("/ia/publico"):])
    if path in ESTATICOS and method=="GET":
        # Página da equipe de agentes: arquivos fixos; os dados vêm das rotas autenticadas.
        arquivo,tipo=ESTATICOS[path]
        with open(os.path.join(os.path.dirname(os.path.abspath(__file__)),"static",arquivo),"rb") as f:
            return Arquivo(f.read(),tipo,cache="no-cache")
    if path=="/login" and method=="POST":
        d=body(env)
        name=str(d.get("usuario",""))
        # Limita falhas por endereço do cliente, incluindo usuários inexistentes.
        # Atrás do nginx, REMOTE_ADDR é o do proxy (igual para todos); o nginx
        # repassa o IP do cliente em X-Real-IP e sobrescreve o que vier de fora.
        # O serviço só escuta na rede interna, então o cabeçalho é confiável.
        client=env.get("HTTP_X_REAL_IP") or env.get("REMOTE_ADDR","local")
        addr=hashlib.sha256(client.encode()).hexdigest()[:24]
        with db.transaction():
            failures=db.db.execute("SELECT COUNT(*) FROM audit WHERE actor=? AND event='falha login' AND ts>unixepoch()-60",(addr,)).fetchone()[0]
            if failures>=20:
                raise HTTP("429 Too Many Requests","Aguarde um minuto")
        u=users().get(name,{})
        salt=bytes.fromhex(u.get("salt","00"*16))
        digest=hashlib.pbkdf2_hmac("sha256",str(d.get("senha","")).encode(),salt,600000).hex()
        if not hmac.compare_digest(digest,u.get("hash","")) or u.get("role") not in ROLES:
            # Só falhas contam: logins bem-sucedidos não consomem o limite.
            with db.transaction():
                db.log(addr,"falha login","")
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
    if path.startswith("/ia/"):
        return equipe_ia(env,db,path[3:],method,name,role)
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
    from analises_ia import iniciar_worker
    iniciar_worker()
    from coletores_plataforma import iniciar as iniciar_coletores
    iniciar_coletores()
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
        # Expurgo no máximo uma vez por hora por banco e processo, não a cada requisição.
        if time.time()-_last_purge.get(path,0)>=PURGE_INTERVAL:
            db.purge(days)
            _last_purge[path]=time.time()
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
    if isinstance(data,Arquivo):
        headers=[h for h in headers if h[0]=="Set-Cookie"]+data.cabecalhos()
        start_response(status,headers)
        return [data.corpo]
    if isinstance(data,Fluxo):
        headers=[h for h in headers if h[0]=="Set-Cookie"]+data.cabecalhos()
        start_response(status,headers)
        return data
    start_response(status,headers)
    return [encode(data)]
