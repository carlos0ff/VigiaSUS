"""Fila de análises da equipe de agentes (agentes.py): pedido, processamento em segundo plano, status e histórico.

Cada pedido fixa a investigação, a versão e o alvo (pessoa, empresa, órgão,
contrato ou a investigação inteira). Um worker por processo pega o pedido mais
antigo; só um pedido roda por vez no servidor (o modelo local é um recurso
único). O resultado é guardado cifrado, com o mapa de pseudônimos e o que foi
enviado ao modelo, para auditoria.
"""
import hashlib
import json
import logging
import os
import re
import threading
import time
from copy import deepcopy

from storage import Store, encode

ALVOS = ("investigacao", "pessoa", "empresa", "orgao", "contrato")
ATIVOS = ("na_fila", "processando")
PRAZO_SEM_SINAL = 300  # pedido "processando" sem sinal por 5 min volta à fila (ou falha na 2ª vez)
SINAL = 60  # enquanto processa, o worker renova o sinal a cada minuto, mesmo no meio de uma chamada longa ao modelo
log = logging.getLogger("analises-ia")


def _linha(r):
    (ident, caso, versao, foco, status, etapa, progresso, criado, iniciado, finalizado, erro, ator, modelo,
     tentativas) = r
    return dict(id=ident, investigacao=caso, versao=versao, foco=json.loads(foco), status=status, etapa=etapa,
                progresso=progresso, criadoEm=criado, iniciadoEm=iniciado, finalizadoEm=finalizado, erro=erro,
                solicitante=ator, modelo=modelo, tentativas=tentativas)


COLUNAS = "id,case_id,versao,foco,status,etapa,progresso,criado,iniciado,finalizado,erro,ator,modelo,tentativas"


def alvos(state, exibicao=None):
    """Pessoas, empresas, órgãos e contratos que podem ser escolhidos como alvo de uma análise."""
    from dossie import CAMPOS_ENTIDADE, formatar_documento, natureza
    nomes, contagem = {}, {}
    for r in state["registros"]:
        for k in CAMPOS_ENTIDADE:
            if r.get(k):
                contagem[("ent", r[k])] = contagem.get(("ent", r[k]), 0) + 1
                if r.get("nome") and k in ("fornecedor", "socio", "agente", "raiz", "beneficiario", "cpf", "cnpj"):
                    nomes.setdefault(r[k], r["nome"])
        for k in ("orgao", "contrato"):
            if r.get(k):
                contagem[(k, r[k])] = contagem.get((k, r[k]), 0) + 1
                if k == "orgao" and r.get("nomeOrgao"):
                    nomes.setdefault(r[k], r["nomeOrgao"])
    saida = []
    for (campo, valor), n in sorted(contagem.items(), key=lambda kv: -kv[1]):
        if campo == "ent":
            nat = natureza(valor)
            tipo = "empresa" if nat == "empresa" else "pessoa"
            rotulo = " ".join(x for x in (nomes.get(valor, ""), f"({formatar_documento(valor)})") if x.strip("() "))
        else:
            tipo, rotulo = campo, (nomes.get(valor) or valor) if campo == "orgao" else valor
        saida.append(dict(tipo=tipo, valor=valor, rotulo=rotulo, registros=n))
    return saida[:500]


def solicitar(store, case, foco, ator):
    state = store.version(case)
    foco = foco or dict(tipo="investigacao")
    if not isinstance(foco, dict) or foco.get("tipo") not in ALVOS:
        raise ValueError("Alvo inválido: use investigacao, pessoa, empresa, orgao ou contrato")
    if foco["tipo"] != "investigacao":
        valor = str(foco.get("valor", "")).strip()
        if not valor or len(valor) > 200:
            raise ValueError("Informe o valor do alvo")
        from analysis import identifier
        foco = dict(tipo=foco["tipo"], valor=identifier(valor) if foco["tipo"] in ("pessoa", "empresa") else
                    re.sub(r"\s+", " ", valor.upper()))
        from dossie import recortar
        recortar(state, foco)  # recusa já no pedido um alvo que não aparece na investigação
    else:
        foco = dict(tipo="investigacao")
    with store.transaction():
        repetido = store.db.execute(
            f"SELECT {COLUNAS} FROM ia_analises WHERE case_id=? AND versao=? AND foco=? AND status IN ('na_fila','processando')",
            (case, state["versao"], encode(foco).decode())).fetchone()
        if repetido:
            return _linha(repetido)  # idempotente: o mesmo pedido em andamento não é duplicado
        ident = hashlib.sha256(encode([case, state["versao"], foco, time.time_ns(), os.urandom(8).hex()])).hexdigest()[:24]
        store.db.execute(
            "INSERT INTO ia_analises(id,case_id,versao,foco,status,etapa,progresso,criado,ator,tentativas) "
            "VALUES(?,?,?,?,'na_fila','Aguardando na fila',0,unixepoch(),?,0)",
            (ident, case, state["versao"], encode(foco).decode(), ator))
        store.log(ator, "analise ia solicitada", case)
    return obter(store, ident)


def listar(store, case=None):
    sql = f"SELECT {COLUNAS} FROM ia_analises" + (" WHERE case_id=?" if case else "") + " ORDER BY criado DESC LIMIT 200"
    return [_linha(r) for r in store.db.execute(sql, (case,) if case else ())]


def obter(store, ident):
    r = store.db.execute(f"SELECT {COLUNAS} FROM ia_analises WHERE id=?", (ident,)).fetchone()
    if not r:
        raise KeyError("Análise inexistente")
    return _linha(r)


def resultado(store, ident):
    row = store.db.execute("SELECT resultado FROM ia_analises WHERE id=?", (ident,)).fetchone()
    if not row or row[0] is None:
        raise KeyError("Análise sem resultado")
    return json.loads(store.open("ia/" + ident, row[0]))


def visao(dados, perfil):
    """Relatório para o perfil. Analista e revisor: identidades restauradas. Leitor: pseudônimos e sem origens."""
    from dossie import CAMPOS_ENTIDADE, ROTULO, reidentificar
    rel = deepcopy(dados["relatorio"])
    if perfil != "leitor":
        return reidentificar(rel, dados["exibicao"])

    mapa = dados.get("mapa", {})

    def ocultar(obj):
        # Identificadores crus (CPF/CNPJ) só aparecem como rótulo para o leitor.
        if isinstance(obj, list):
            return [ocultar(x) for x in obj]
        if isinstance(obj, dict):
            return {k: (v if not isinstance(v, str) or ROTULO.fullmatch(v) else mapa.get(v, "[oculto]"))
                    if k in CAMPOS_ENTIDADE else ocultar(v) for k, v in obj.items()}
        return obj

    # O título da investigação é texto livre do analista: o leitor vê a versão mascarada.
    rel["objeto"] = rel.get("objetoPseudonimizado") or "Investigação"

    def foco_leitor(f):
        # Alvo pessoa/empresa: só o rótulo (EMPRESA_001...), nunca o documento.
        f = dict(f or {})
        if f.get("tipo") in ("pessoa", "empresa"):
            rotulo = mapa.get(f.get("valor", ""))
            f.pop("valor", None)
            if rotulo:
                f["valor"] = rotulo
        return f

    rel["foco"] = foco_leitor(rel.get("foco"))

    rel["secoes"] = ocultar(rel["secoes"])
    for s in rel["secoes"]:
        d = s.get("dados") or {}
        if s["numero"] == 3:
            d["objeto"] = rel["objeto"]
            d["foco"] = foco_leitor(d.get("foco"))
        if s["numero"] == 4:
            d["consultas"] = [dict(fonte=c["fonte"], quantidade=c.get("quantidade")) for c in d.get("consultas", [])]
            d["evidencias"] = [dict(id=e["id"], origem="Referência " + e["id"][:12], sha256=e.get("sha256"))
                               for e in d.get("evidencias", [])]
        if s["numero"] == 6:
            d["registros"] = [{k: v for k, v in r.items() if k not in ("fornecedor", "descricao")}
                              for r in d.get("registros", [])]
        if s["numero"] == 12:
            for a in d.get("porAchado", []):
                for e in a["evidencias"]:
                    e.pop("origem", None)
    rel["descartes"] = [dict(agente=x.get("agente"), motivo=x.get("motivo")) for x in rel.get("descartes", [])]
    return rel


# ─── Visão pública (sem login) ─────────────────────────────────────────────
# Mostra só o que o perfil leitor vê: pseudônimos, sem documentos, sem origem das
# evidências, sem quem pediu e sem o valor do alvo quando ele é pessoa ou empresa.

def _foco_publico(foco):
    if foco.get("tipo") in ("orgao", "contrato"):
        return foco
    return dict(tipo=foco.get("tipo", "investigacao"))


def publico_listar(store, limite=50):
    saida = []
    for p in listar(store)[:limite]:
        item = dict(id=p["id"], status=p["status"], etapa=p["etapa"], progresso=p["progresso"], criadoEm=p["criadoEm"],
                    finalizadoEm=p["finalizadoEm"], modelo=p["modelo"], foco=_foco_publico(p["foco"]),
                    objeto="Análise em andamento", porClasse=None)
        if p["status"] in ("concluida", "concluida_com_falhas"):
            try:
                rel = resultado(store, p["id"])["relatorio"]
                item["objeto"] = rel.get("objetoPseudonimizado") or "Investigação"
                item["porClasse"] = {c: sum(a["classe"] == c for a in rel["achados"])
                                     for c in ("fato", "indicio", "hipotese", "inconclusivo")}
            except KeyError:
                pass
        elif p["status"] == "falhou":
            item["objeto"] = "Análise não concluída"
        saida.append(item)
    return saida


def publico_obter(store, ident):
    p = obter(store, ident)
    if p["status"] not in ("concluida", "concluida_com_falhas"):
        raise KeyError("Relatório ainda não disponível")
    pedido = dict(id=p["id"], status=p["status"], criadoEm=p["criadoEm"], finalizadoEm=p["finalizadoEm"],
                  modelo=p["modelo"], foco=_foco_publico(p["foco"]), solicitante=None, investigacao=None)
    rel = visao(resultado(store, ident), "leitor")
    rel["investigacao"] = "—"
    return pedido, rel


def publico_fontes_usadas(store, limite=50):
    """Quais fontes da plataforma os agentes cruzaram nas análises concluídas (sem entidades)."""
    fontes, analises, ultima, com_dados = {}, 0, None, None
    for p in listar(store)[:limite]:
        if p["status"] not in ("concluida", "concluida_com_falhas"):
            continue
        try:
            plat = resultado(store, p["id"])["relatorio"].get("fontesPlataforma") or {}
        except KeyError:
            continue
        if not plat.get("consultada"):
            continue
        analises += 1
        ultima = max(ultima or 0, p["finalizadoEm"] or 0)
        com_dados = com_dados if com_dados is not None else plat.get("fontesComDados")
        for f in plat.get("porFonte", []):
            item = fontes.setdefault(f["fonte"], dict(fonte=f["fonte"], nome=f["nome"], categoria=f.get("categoria"),
                                                      registros=0, analises=0, ultimaAnalise=None))
            item["registros"] += f["registros"]
            item["analises"] += 1
            item["ultimaAnalise"] = max(item["ultimaAnalise"] or 0, p["finalizadoEm"] or 0)
    if com_dados is None and os.getenv("INTELLIGENCE_PG_DSN"):
        # Antes da primeira análise com cruzamento, o número vem direto do banco das fontes.
        try:
            from fontes_plataforma import conectar
            conexao = conectar()
            try:
                cur = conexao.cursor()
                cur.execute("SELECT count(DISTINCT fonte) FROM fonte_registros")
                com_dados = cur.fetchone()[0]
            finally:
                conexao.close()
        except Exception:
            com_dados = None
    return dict(analisesComCruzamento=analises, ultimaAnalise=ultima, fontesComDados=com_dados,
                fontes=sorted(fontes.values(), key=lambda f: -f["registros"]))


# ─── Processamento ──────────────────────────────────────────────────────────

def _reivindicar(store):
    """Pega o pedido mais antigo da fila, se nenhum outro estiver rodando. Recupera pedidos abandonados."""
    with store.transaction():
        limite = int(time.time()) - PRAZO_SEM_SINAL
        for ident, tentativas in store.db.execute(
                "SELECT id,tentativas FROM ia_analises WHERE status='processando' AND heartbeat<?", (limite,)).fetchall():
            if tentativas >= 2:
                store.db.execute("UPDATE ia_analises SET status='falhou',erro=?,finalizado=unixepoch() WHERE id=?",
                                 ("O processamento foi interrompido duas vezes", ident))
            else:
                store.db.execute("UPDATE ia_analises SET status='na_fila',etapa='Reenfileirada após interrupção' WHERE id=?",
                                 (ident,))
        if store.db.execute("SELECT 1 FROM ia_analises WHERE status='processando'").fetchone():
            return None
        row = store.db.execute("SELECT id FROM ia_analises WHERE status='na_fila' ORDER BY criado,id LIMIT 1").fetchone()
        if not row:
            return None
        store.db.execute("UPDATE ia_analises SET status='processando',etapa='Consolidando o dossiê',progresso=2,"
                         "iniciado=unixepoch(),heartbeat=unixepoch(),tentativas=tentativas+1 WHERE id=?", (row[0],))
        return row[0]


def _abrir_cadastros():
    """Sanções e PEP, se a base local existir; senão o dossiê registra a lacuna."""
    from registros import caminho_padrao
    if not os.path.exists(caminho_padrao()):
        return None
    from public_queries import registros_abertos
    return registros_abertos()


def processar_proximo(path, key, chamar=None):
    """Processa um pedido. Devolve o id processado ou None se a fila estava vazia."""
    from agentes import com_falhas, executar
    from dossie import consolidar
    store = Store(path, key)
    try:
        ident = _reivindicar(store)
        if not ident:
            return None
        pedido = obter(store, ident)

        def progresso(etapa, pct):
            with store.transaction():
                store.db.execute("UPDATE ia_analises SET etapa=?,progresso=?,heartbeat=unixepoch() WHERE id=?",
                                 (etapa, pct, ident))

        cadastros = None
        parar = threading.Event()

        def sinal_de_vida():
            # Conexão própria: o SQLite não compartilha conexão entre threads.
            s = Store(path, key)
            try:
                while not parar.wait(SINAL):
                    with s.transaction():
                        s.db.execute("UPDATE ia_analises SET heartbeat=unixepoch() WHERE id=? AND status='processando'",
                                     (ident,))
            finally:
                s.close()

        vida = threading.Thread(target=sinal_de_vida, name="analises-ia-sinal", daemon=True)
        vida.start()
        try:
            state = store.version(pedido["investigacao"], pedido["versao"])
            cadastros = _abrir_cadastros()
            progresso("Cruzando com as fontes da plataforma", 5)
            from fontes_plataforma import consultar
            dossie, ps = consolidar(state, pedido["foco"], cadastros,
                                    plataforma=consultar if os.getenv("INTELLIGENCE_PG_DSN") else None)
            relatorio, envio = executar(dossie, ps, chamar=chamar, progresso=progresso)
            dados = dict(relatorio=relatorio, exibicao=ps.exibicao(), envio=envio, mapa=ps.mapa)
            status = "concluida_com_falhas" if com_falhas(relatorio) else "concluida"
            with store.transaction():
                store.db.execute("UPDATE ia_analises SET status=?,etapa='Concluída',progresso=100,finalizado=unixepoch(),"
                                 "modelo=?,resultado=? WHERE id=?",
                                 (status, relatorio["modelo"], store.seal("ia/" + ident, encode(dados)), ident))
                store.log("agentes-ia", "analise ia " + status, pedido["investigacao"])
        except Exception as e:
            esperado = isinstance(e, (ValueError, KeyError)) or e.__class__.__name__ == "SourceError"
            if esperado:
                log.warning("Análise %s falhou: %s", ident, e)
            else:
                log.exception("Análise %s falhou", ident)
            mensagem = str(e)[:500] if esperado else "Falha interna no processamento"
            with store.transaction():
                store.db.execute("UPDATE ia_analises SET status='falhou',erro=?,finalizado=unixepoch() WHERE id=?",
                                 (mensagem, ident))
        finally:
            parar.set()
            vida.join(timeout=5)
            if cadastros:
                cadastros.close()
        return ident
    finally:
        store.close()


_iniciado = threading.Lock()
_rodando = False


def iniciar_worker(intervalo=5):
    """Um worker por processo, ligado por INTELLIGENCE_IA_WORKER=1 (Dockerfile)."""
    global _rodando
    if os.getenv("INTELLIGENCE_IA_WORKER", "0") != "1" or not os.getenv("INTELLIGENCE_KEY"):
        return
    with _iniciado:
        if _rodando:
            return
        _rodando = True

    def laco():
        path = os.getenv("INTELLIGENCE_DB", "intelligence.sqlite")
        while True:
            try:
                if processar_proximo(path, os.environ["INTELLIGENCE_KEY"]) is None:
                    time.sleep(intervalo)
            except Exception:
                log.exception("Falha no worker de análises")
                time.sleep(30)

    threading.Thread(target=laco, name="analises-ia", daemon=True).start()
