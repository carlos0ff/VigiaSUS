"""Coleta nacional de contratos do PNCP, com checkpoint, e cobertura por município.

Por que dia a dia, e não município a município
-----------------------------------------------
A busca do PNCP (``/api/search``), que filtra por município, derruba a conexão
depois de duas ou três chamadas seguidas. A API de consulta
(``/api/consulta/v1/contratos``) não filtra por município nem por UF, mas
responde de forma estável, com 500 contratos por página, e cada contrato traz
o código IBGE da unidade contratante. Um dia de publicações cobre o país
inteiro em 10 a 20 páginas, enquanto percorrer 5.570 municípios exigiria
milhares de buscas que a fonte recusa.

Por isso a fila de trabalho é de dias de publicação, do mais recente para o
mais antigo, e o checkpoint é por dia e por página. Cada contrato é gravado com
o código IBGE do município; o estado de cada município (nunca coletado,
coletando, ok, erro) é derivado da análise do que já foi coletado para ele.

Retomada: o estado vive no SQLite. Se o processo cair, o próximo laço continua
do dia e da página registrados. Dias com erro são tentados de novo ao fim de
cada passada, até cinco vezes.

A lógica de detecção de alertas não muda: cada município passa pela mesma
``analysis.analyze`` usada nas investigações.
"""
import hashlib
import json
import logging
import os
import re
import sqlite3
import threading
import time
from contextlib import contextmanager
from datetime import date, timedelta
from pathlib import Path

import requests

from analysis import analyze, normalize
from connectors import br_money, doc
from storage import encode

log = logging.getLogger("nacional")

INICIO_PADRAO = "2023-01-01"
CONSULTA = "https://pncp.gov.br/api/consulta/v1/contratos"
MUNICIPIOS_IBGE = "https://servicodados.ibge.gov.br/api/v1/localidades/municipios"
POPULACAO_IBGE = ("https://servicodados.ibge.gov.br/api/v3/agregados/6579/periodos/-1/variaveis/9324"
                  "?localidades=N6[all]")
POR_PAGINA = 500
INTERVALO = 1.0            # segundos entre requisições à fonte
TENTATIVAS = 5             # por página, com espera exponencial
MAX_ERROS_DIA = 5          # passadas em que um dia com erro é retentado
RECENTES = 7               # dias revisitados a cada carga incremental
INCREMENTAL_HORAS = 6
REANALISE_DIAS = 60        # municípios grandes são reanalisados a cada tantos dias novos
REANALISE_PEQUENO = 1000   # abaixo disso, o município é reanalisado a cada dia novo
UFS = ("AC AL AM AP BA CE DF ES GO MA MG MS MT PA PB PE PI PR RJ RN RO RR RS SC SE SP TO").split()

SCHEMA = """
PRAGMA journal_mode=WAL;
CREATE TABLE IF NOT EXISTS municipios(codigo INTEGER PRIMARY KEY, nome TEXT NOT NULL, uf TEXT NOT NULL,
  regiao TEXT, populacao INTEGER, atualizado_em INTEGER NOT NULL);
CREATE INDEX IF NOT EXISTS idx_municipio_uf ON municipios(uf);
CREATE TABLE IF NOT EXISTS dias(dia TEXT PRIMARY KEY, situacao TEXT NOT NULL DEFAULT 'pendente',
  pagina_atual INTEGER NOT NULL DEFAULT 0, paginas INTEGER, total INTEGER, registros INTEGER NOT NULL DEFAULT 0,
  tentativas INTEGER NOT NULL DEFAULT 0, erro TEXT, coletado_em INTEGER);
CREATE TABLE IF NOT EXISTS paginas(id TEXT PRIMARY KEY, dia TEXT NOT NULL, pagina INTEGER NOT NULL, url TEXT NOT NULL,
  sha256 TEXT NOT NULL, registros INTEGER NOT NULL, coletado_em INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS contratos(controle TEXT PRIMARY KEY, ibge INTEGER, uf TEXT, dia TEXT NOT NULL,
  assinatura TEXT, vigencia_fim TEXT, orgao_cnpj TEXT, orgao_nome TEXT, esfera TEXT, unidade TEXT,
  fornecedor_ni TEXT, fornecedor_nome TEXT, objeto TEXT, categoria TEXT, tipo TEXT, processo TEXT, compra TEXT,
  valor TEXT, valor_inicial TEXT, pagina_ref TEXT NOT NULL, valor_suspeito TEXT);
CREATE INDEX IF NOT EXISTS idx_contrato_ibge ON contratos(ibge, dia);
CREATE INDEX IF NOT EXISTS idx_contrato_uf ON contratos(uf, dia);
CREATE INDEX IF NOT EXISTS idx_contrato_dia ON contratos(dia);
CREATE TABLE IF NOT EXISTS municipio_status(codigo INTEGER PRIMARY KEY, situacao TEXT NOT NULL DEFAULT 'nunca',
  sujo INTEGER NOT NULL DEFAULT 0, ultima_coleta INTEGER, contratos INTEGER NOT NULL DEFAULT 0,
  alertas INTEGER NOT NULL DEFAULT 0, valor_total TEXT, alertas_json TEXT, dias_analisados INTEGER NOT NULL DEFAULT 0,
  erro TEXT);
CREATE TABLE IF NOT EXISTS controle(chave TEXT PRIMARY KEY, valor TEXT);
CREATE TABLE IF NOT EXISTS contrato_alerta(controle TEXT NOT NULL, ibge INTEGER NOT NULL, alerta TEXT NOT NULL,
  PRIMARY KEY(controle, alerta));
CREATE INDEX IF NOT EXISTS idx_contrato_alerta_ibge ON contrato_alerta(ibge);
"""


# ── Valores implausíveis publicados na fonte ──────────────────────────────────
# O PNCP aceita o valor que o órgão digita. Alguns publicam trilhões num credenciamento
# municipal ou "999.999.999.999,99" como preenchimento. O valor exibido continua o da
# fonte; só fica marcado e fora de somas, ordenação por valor e análises.
LIMITE_VALOR = 50_000_000_000      # R$ 50 bilhões num único contrato
LIMITE_POR_HABITANTE = 50_000      # contrato municipal acima de R$ 50 mil por habitante
_PREENCHIMENTO = re.compile(r"9{7,}(\.9+)?")
COLUNAS_CONTRATO = ("controle", "ibge", "uf", "dia", "assinatura", "vigencia_fim", "orgao_cnpj", "orgao_nome",
                    "esfera", "unidade", "fornecedor_ni", "fornecedor_nome", "objeto", "categoria", "tipo",
                    "processo", "compra", "valor", "valor_inicial", "pagina_ref")
SQL_MARCAR_VALORES = ("UPDATE contratos SET valor_suspeito=valor_suspeito(valor, esfera,"
                      " (SELECT populacao FROM municipios WHERE codigo=contratos.ibge))")


def valor_suspeito(valor, esfera=None, populacao=None):
    """Motivo pelo qual o valor publicado é implausível, ou None."""
    try:
        v = float(valor)
    except (TypeError, ValueError):
        return None
    texto = str(valor).strip()
    if texto.endswith(".0"):
        texto = texto[:-2]
    if _PREENCHIMENTO.fullmatch(texto):
        return "preenchimento"
    if v >= LIMITE_VALOR:
        return "acima-do-limite"
    if esfera == "M" and populacao and populacao > 0 and v / populacao > LIMITE_POR_HABITANTE:
        return "desproporcional"
    return None


class Base:
    """Uma conexão por uso. O arquivo fica no mesmo volume do serviço, separado dos casos."""

    def __init__(self, caminho=None):
        caminho = caminho or os.getenv("INTELLIGENCE_NACIONAL_DB") or (
            os.getenv("INTELLIGENCE_DB", "intelligence.sqlite") + ".nacional")
        Path(caminho).parent.mkdir(parents=True, exist_ok=True)
        self.db = sqlite3.connect(caminho, timeout=30, isolation_level=None)
        self.db.row_factory = sqlite3.Row
        self.db.executescript(SCHEMA)
        self.db.create_function("valor_suspeito", 3, valor_suspeito, deterministic=True)
        self._migrar_valores_suspeitos()

    def _migrar_valores_suspeitos(self):
        if "valor_suspeito" not in {r[1] for r in self.db.execute("PRAGMA table_info(contratos)")}:
            self.db.execute("ALTER TABLE contratos ADD COLUMN valor_suspeito TEXT")
        self.db.execute("CREATE INDEX IF NOT EXISTS idx_contrato_suspeito ON contratos(valor_suspeito)"
                        " WHERE valor_suspeito IS NOT NULL")
        if self.get("valores_suspeitos_marcados") is None:
            with self.transacao():
                self.db.execute(SQL_MARCAR_VALORES)
                self.db.execute("UPDATE municipio_status SET sujo=1 WHERE codigo IN"
                                " (SELECT DISTINCT ibge FROM contratos WHERE valor_suspeito IS NOT NULL)")
                self.set("valores_suspeitos_marcados", int(time.time()))

    def close(self):
        self.db.close()

    @contextmanager
    def transacao(self):
        self.db.execute("BEGIN IMMEDIATE")
        try:
            yield
            self.db.execute("COMMIT")
        except BaseException:
            self.db.execute("ROLLBACK")
            raise

    def get(self, chave, padrao=None):
        row = self.db.execute("SELECT valor FROM controle WHERE chave=?", (chave,)).fetchone()
        return json.loads(row[0]) if row else padrao

    def set(self, chave, valor):
        self.db.execute("INSERT OR REPLACE INTO controle VALUES(?,?)", (chave, json.dumps(valor, ensure_ascii=False)))


# ── Tabela mestra ─────────────────────────────────────────────────────────────

def _uf_regiao(m):
    for caminho in (("microrregiao", "mesorregiao"), ("regiao-imediata", "regiao-intermediaria")):
        a = m.get(caminho[0]) or {}
        b = a.get(caminho[1]) or {}
        uf = b.get("UF")
        if uf:
            return uf["sigla"], (uf.get("regiao") or {}).get("nome")
    raise ValueError("Município sem UF na resposta do IBGE: " + str(m.get("id")))


def atualizar_municipios(base, http=None, agora=None):
    """Carrega a lista oficial de municípios do IBGE. O total vem daqui, nunca de uma constante."""
    http = http or requests
    agora = int(agora or time.time())
    resposta = http.get(MUNICIPIOS_IBGE, timeout=(10, 120))
    resposta.raise_for_status()
    lista = resposta.json()
    if not isinstance(lista, list) or len(lista) < 5000:
        raise ValueError("Lista de municípios do IBGE incompleta: %s itens" % (len(lista) if isinstance(lista, list) else "?"))
    populacao = {}
    try:
        p = http.get(POPULACAO_IBGE, timeout=(10, 120))
        p.raise_for_status()
        for serie in p.json()[0]["resultados"][0]["series"]:
            valores = list(serie["serie"].values())
            if valores and str(valores[-1]).isdigit():
                populacao[int(serie["localidade"]["id"])] = int(valores[-1])
    except Exception:
        # População só serve para priorizar; sem ela a ordem é por UF e nome.
        log.warning("Estimativa de população do IBGE indisponível", exc_info=True)
    with base.transacao():
        codigos = []
        for m in lista:
            uf, regiao = _uf_regiao(m)
            codigo = int(m["id"])
            codigos.append(codigo)
            base.db.execute(
                "INSERT INTO municipios VALUES(?,?,?,?,?,?) ON CONFLICT(codigo) DO UPDATE SET nome=excluded.nome,"
                " uf=excluded.uf, regiao=excluded.regiao, populacao=COALESCE(excluded.populacao, municipios.populacao),"
                " atualizado_em=excluded.atualizado_em",
                (codigo, m["nome"], uf, regiao, populacao.get(codigo), agora))
            base.db.execute("INSERT OR IGNORE INTO municipio_status(codigo) VALUES(?)", (codigo,))
        # Município extinto deixa de contar no total; os contratos dele continuam guardados.
        base.db.execute("DELETE FROM municipios WHERE atualizado_em<?", (agora,))
        base.set("municipios_atualizados_em", agora)
    return len(codigos)


# ── Fila de dias ──────────────────────────────────────────────────────────────

def planejar(base, inicio=INICIO_PADRAO, hoje=None):
    """Garante uma linha por dia entre o início e hoje. Dias novos entram como pendentes."""
    hoje = hoje or date.today()
    d = date.fromisoformat(inicio)
    with base.transacao():
        while d <= hoje:
            base.db.execute("INSERT OR IGNORE INTO dias(dia) VALUES(?)", (d.isoformat(),))
            d += timedelta(days=1)
        base.set("inicio", inicio)


def reabrir_recentes(base, hoje=None):
    """Carga incremental: os últimos dias recebem publicações e retificações tardias."""
    hoje = hoje or date.today()
    desde = (hoje - timedelta(days=RECENTES)).isoformat()
    with base.transacao():
        base.db.execute("UPDATE dias SET situacao='pendente', pagina_atual=0, paginas=NULL, registros=0, tentativas=0,"
                        " erro=NULL WHERE dia>=?", (desde,))


def proximo_dia(base):
    """O dia em andamento primeiro (retomada), depois o pendente mais recente, depois os com erro."""
    row = base.db.execute(
        "SELECT dia FROM dias WHERE situacao='coletando' ORDER BY dia DESC LIMIT 1").fetchone() or base.db.execute(
        "SELECT dia FROM dias WHERE situacao='pendente' ORDER BY dia DESC LIMIT 1").fetchone() or base.db.execute(
        "SELECT dia FROM dias WHERE situacao='erro' AND tentativas<? ORDER BY dia DESC LIMIT 1", (MAX_ERROS_DIA,)).fetchone()
    return row[0] if row else None


def _baixar(http, url, params, dormir):
    """Uma página, com retentativa exponencial. 204 é dia sem publicações."""
    ultimo = None
    for tentativa in range(TENTATIVAS):
        if tentativa:
            dormir(min(60, 2 ** tentativa))
        try:
            r = http.get(url, params=params, timeout=(10, 120), headers={"Accept": "application/json"})
        except requests.RequestException as e:
            ultimo = f"falha de rede: {type(e).__name__}"
            continue
        if r.status_code == 204:
            return b"", r.url
        if r.status_code in (429, 500, 502, 503, 504):
            ultimo = f"HTTP {r.status_code}"
            espera = r.headers.get("Retry-After", "")
            if espera.isdigit():
                dormir(min(int(espera), 120))
            continue
        if r.status_code != 200:
            raise RuntimeError(f"PNCP respondeu HTTP {r.status_code}")
        return r.content, r.url
    raise RuntimeError(f"PNCP não respondeu após {TENTATIVAS} tentativas ({ultimo})")


def _linha(c, dia, ref):
    unidade = c.get("unidadeOrgao") or {}
    orgao = c.get("orgaoEntidade") or {}
    ibge = str(unidade.get("codigoIbge") or "").strip()
    return (
        c["numeroControlePNCP"], int(ibge) if ibge.isdigit() and len(ibge) == 7 else None,
        (unidade.get("ufSigla") or "").upper() or None, dia,
        c.get("dataAssinatura"), c.get("dataVigenciaFim"), orgao.get("cnpj"), orgao.get("razaoSocial"),
        orgao.get("esferaId"), unidade.get("nomeUnidade"), c.get("niFornecedor"), c.get("nomeRazaoSocialFornecedor"),
        c.get("objetoContrato"), (c.get("categoriaProcesso") or {}).get("nome"), (c.get("tipoContrato") or {}).get("nome"),
        c.get("processo"), c.get("numeroControlePncpCompra"),
        br_money(c.get("valorGlobal")), br_money(c.get("valorInicial")), ref,
    )


def coletar_dia(base, dia, http=None, dormir=time.sleep, deve_parar=lambda: False, renovar=lambda: None):
    """Coleta todas as páginas de um dia, gravando página a página. Retoma da página registrada."""
    http = http or requests.Session()
    linha = base.db.execute("SELECT pagina_atual, paginas FROM dias WHERE dia=?", (dia,)).fetchone()
    pagina = (linha["pagina_atual"] or 0) + 1
    paginas = linha["paginas"]
    base.db.execute("UPDATE dias SET situacao='coletando'" + (", registros=0" if pagina == 1 else "") + " WHERE dia=?", (dia,))
    compacto = dia.replace("-", "")
    try:
        while paginas is None or pagina <= paginas:
            if deve_parar():
                return False
            corpo, url = _baixar(http, CONSULTA, dict(dataInicial=compacto, dataFinal=compacto, pagina=pagina,
                                                       tamanhoPagina=POR_PAGINA), dormir)
            agora = int(time.time())
            if not corpo:
                with base.transacao():
                    base.db.execute("UPDATE dias SET situacao='ok', paginas=0, total=0, erro=NULL, coletado_em=? "
                                    "WHERE dia=?", (agora, dia))
                return True
            dados = json.loads(corpo)
            itens = dados.get("data")
            if not isinstance(itens, list):
                raise RuntimeError("Resposta do PNCP sem a lista de contratos")
            paginas = int(dados.get("totalPaginas") or 1)
            sha = hashlib.sha256(corpo).hexdigest()
            ref = hashlib.sha256(encode([url, sha])).hexdigest()
            municipios = set()
            with base.transacao():
                base.db.execute("INSERT OR REPLACE INTO paginas VALUES(?,?,?,?,?,?,?)",
                                (ref, dia, pagina, url, sha, len(itens), agora))
                for c in itens:
                    if not c.get("numeroControlePNCP"):
                        continue
                    valores = _linha(c, dia, ref)
                    base.db.execute("INSERT OR REPLACE INTO contratos(" + ",".join(COLUNAS_CONTRATO) + ") VALUES("
                                    + ",".join("?" * len(valores)) + ")", valores)
                    if valores[1]:
                        municipios.add(valores[1])
                base.db.execute(SQL_MARCAR_VALORES + " WHERE pagina_ref=?", (ref,))
                base.db.executemany("UPDATE municipio_status SET sujo=1 WHERE codigo=?", [(m,) for m in municipios])
                base.db.execute("UPDATE dias SET pagina_atual=?, paginas=?, total=?, registros=registros+?, erro=NULL "
                                "WHERE dia=?", (pagina, paginas, dados.get("totalRegistros"), len(itens), dia))
                base.set("ultima_atividade", agora)
            renovar()
            if pagina >= paginas:
                break
            pagina += 1
            dormir(INTERVALO)
        with base.transacao():
            base.db.execute("UPDATE dias SET situacao='ok', coletado_em=?, erro=NULL WHERE dia=?", (int(time.time()), dia))
            base.set("dias_desde_analise", base.get("dias_desde_analise", 0) + 1)
        return True
    except Exception as e:
        with base.transacao():
            base.db.execute("UPDATE dias SET situacao='erro', tentativas=tentativas+1, erro=? WHERE dia=?",
                            (str(e)[:500], dia))
        log.warning("Dia %s com erro: %s", dia, e)
        return True


# ── Análise por município ─────────────────────────────────────────────────────

def _registros(base, codigo):
    rows, refs = [], {}
    for c in base.db.execute("SELECT * FROM contratos WHERE ibge=? ORDER BY dia", (codigo,)):
        r = normalize(doc("CONTRATO", c["controle"], contrato=c["controle"], licitacao=c["compra"],
                          fornecedor=c["fornecedor_ni"], nome=c["fornecedor_nome"], orgao=c["orgao_cnpj"],
                          nomeOrgao=c["orgao_nome"], descricao=c["objeto"], municipio=c["ibge"], uf=c["uf"],
                          data=c["dia"], valor=None if c["valor_suspeito"] else c["valor"]))
        r.update(id=c["controle"], fonte="pncp", evidencia=c["pagina_ref"])
        if c["valor_suspeito"]:
            r["valorSuspeito"] = c["valor_suspeito"]
        rows.append(r)
        refs[c["pagina_ref"]] = None
    if refs:
        marcas = ",".join("?" * len(refs))
        for p in base.db.execute(f"SELECT id,url,sha256,coletado_em FROM paginas WHERE id IN ({marcas})", list(refs)):
            refs[p["id"]] = dict(id=p["id"], origem=p["url"], sha256=p["sha256"], coletadoEm=p["coletado_em"])
    return rows, [r for r in refs.values() if r]


def _alerta_valores_implausiveis(rows):
    """Publicar valor impossível no PNCP é falha de transparência do órgão, mesmo que seja erro de digitação."""
    itens = [r for r in rows if r.get("valorSuspeito")]
    if not itens:
        return []
    ids = sorted({r["id"] for r in itens})
    return [dict(
        id=hashlib.sha256(encode(["VALOR_IMPLAUSIVEL_NA_FONTE", ids])).hexdigest()[:24],
        tipo="VALOR_IMPLAUSIVEL_NA_FONTE", categoria="transparencia", classificacao="indício",
        descricao=f"{len(ids)} {'contrato publicado' if len(ids) == 1 else 'contratos publicados'} no PNCP com valor"
                  " implausível para o órgão (acima de R$ 50 bilhões, acima de R$ 50 mil por habitante ou valor de"
                  " preenchimento). O valor ficou fora das somas e das análises.",
        diligencia="Conferir o valor no termo do contrato e pedir ao órgão a retificação da publicação no PNCP.",
        confianca="moderado", valor=None, documentos=ids,
        evidencias=sorted({r["evidencia"] for r in itens}), fontes=["pncp"],
        entidades=sorted({r[k] for r in itens for k in ("orgao", "fornecedor") if r.get(k)}))]


def analisar_municipio(base, codigo):
    """Roda a análise de sempre sobre os contratos do município e guarda só o resultado."""
    m = base.db.execute("SELECT nome, uf FROM municipios WHERE codigo=?", (codigo,)).fetchone()
    nome = f"{m['nome']}/{m['uf']}" if m else str(codigo)
    dias_ok = base.db.execute("SELECT COUNT(*) FROM dias WHERE situacao='ok'").fetchone()[0]
    base.db.execute("UPDATE municipio_status SET situacao='coletando' WHERE codigo=?", (codigo,))
    try:
        rows, refs = _registros(base, codigo)
        alertas = analyze("Contratos do PNCP · " + nome, rows, refs)["alertas"] if rows else []
        alertas += _alerta_valores_implausiveis(rows)
        total = sum((float(r["valor"]) for r in rows if r.get("valor")), 0.0)
        with base.transacao():
            base.db.execute(
                "UPDATE municipio_status SET situacao='ok', sujo=0, ultima_coleta=?, contratos=?, alertas=?,"
                " valor_total=?, alertas_json=?, dias_analisados=?, erro=NULL WHERE codigo=?",
                (int(time.time()), len(rows), len(alertas), f"{total:.2f}",
                 json.dumps(alertas, ensure_ascii=False), dias_ok, codigo))
            base.db.execute("DELETE FROM contrato_alerta WHERE ibge=?", (codigo,))
            base.db.executemany("INSERT OR IGNORE INTO contrato_alerta VALUES(?,?,?)",
                                [(d, codigo, a["id"]) for a in alertas for d in a.get("documentos", [])])
    except Exception as e:
        log.exception("Falha ao analisar o município %s", codigo)
        with base.transacao():
            base.db.execute("UPDATE municipio_status SET situacao='erro', sujo=0, erro=? WHERE codigo=?", (str(e)[:500], codigo))


def municipios_a_analisar(base, limite, fila_vazia):
    """Prioridade: UF pedida, depois os que nunca foram analisados, depois os maiores."""
    prioridade = base.get("prioridade_uf")
    dias_ok = base.db.execute("SELECT COUNT(*) FROM dias WHERE situacao='ok'").fetchone()[0]
    # Município pequeno é reanalisado a cada contrato novo (custa milissegundos). Um grande, já
    # analisado, só volta depois de muitos dias novos: reanalisar Recife a cada dia custaria horas.
    # Nunca analisado entra mesmo sem contrato novo: é assim que um município sem contratos passa a
    # "coletado sem alertas". Erro só volta quando chegam contratos novos, para não girar em falso.
    if not dias_ok:
        return []
    condicao = ("(s.sujo=1 OR s.situacao='nunca') AND (s.situacao IN ('nunca','erro') OR ? OR s.dias_analisados<=?"
                f" OR s.contratos<{REANALISE_PEQUENO})")
    return [r[0] for r in base.db.execute(
        f"SELECT s.codigo FROM municipio_status s JOIN municipios m ON m.codigo=s.codigo WHERE {condicao} "
        "ORDER BY (m.uf=?) DESC, (s.situacao='nunca') DESC, COALESCE(m.populacao,0) DESC LIMIT ?",
        (1 if fila_vazia else 0, dias_ok - REANALISE_DIAS, prioridade or "", limite))]


# ── Execução ──────────────────────────────────────────────────────────────────

class Coletor:
    """Laço único por processo. Um arrendamento no banco impede dois processos coletando juntos."""

    def __init__(self, caminho=None, http=None, dormir=time.sleep):
        self.caminho = caminho
        self.http = http
        self.dormir = dormir
        self.dono = f"{os.getpid()}-{threading.get_ident()}"

    def _arrendar(self, base):
        agora = time.time()
        with base.transacao():
            atual = base.get("arrendamento")
            if atual and atual["dono"] != self.dono and atual["expira"] > agora:
                return False
            base.set("arrendamento", dict(dono=self.dono, expira=agora + 300))
        return True

    def _renovar(self, base):
        with base.transacao():
            base.set("arrendamento", dict(dono=self.dono, expira=time.time() + 300))

    def passo(self, base):
        """Uma unidade de trabalho. Devolve False quando não há nada a fazer agora."""
        if not self._arrendar(base):
            return False
        # A tabela mestra existe antes de qualquer coleta: é ela que dá o total de municípios.
        if not base.db.execute("SELECT 1 FROM municipios LIMIT 1").fetchone() or \
                time.time() - base.get("municipios_atualizados_em", 0) > 7 * 86400:
            atualizar_municipios(base, self.http)
        if not base.get("indice_alertas_v1"):
            # Municípios analisados antes do índice de contratos com alerta são refeitos uma vez.
            with base.transacao():
                base.db.execute("UPDATE municipio_status SET sujo=1 WHERE alertas>0")
                base.set("indice_alertas_v1", True)
        estado = base.get("estado", "parado")
        if estado in ("pausado", "cancelado", "parado"):
            return False
        if estado == "concluido":
            if time.time() < base.get("proxima_incremental", 0):
                return False
            planejar(base, base.get("inicio", INICIO_PADRAO))
            reabrir_recentes(base)
            base.set("estado", "executando")
        dia = proximo_dia(base)
        if dia:
            base.set("dia_atual", dia)
            coletar_dia(base, dia, self.http or requests.Session(), self.dormir,
                        lambda: base.get("estado") != "executando", lambda: self._renovar(base))
        vazia = proximo_dia(base) is None
        lote = municipios_a_analisar(base, 2000, vazia)
        # Orçamento de tempo, não de quantidade: município sem contrato leva microssegundos, uma capital leva segundos.
        limite = time.time() + (60 if vazia else 10)
        for codigo in lote:
            if base.get("estado") != "executando" or time.time() > limite:
                return True
            analisar_municipio(base, codigo)
        if vazia and not lote:
            with base.transacao():
                base.set("estado", "concluido")
                base.set("dia_atual", None)
                base.set("concluido_em", int(time.time()))
                base.set("proxima_incremental", int(time.time()) + INCREMENTAL_HORAS * 3600)
            return False
        return True

    def laco(self):
        while True:
            base = None
            try:
                base = Base(self.caminho)
                ativo = self.passo(base)
            except Exception:
                log.exception("Falha na coleta nacional")
                ativo = False
            finally:
                if base:
                    base.close()
            self.dormir(0.2 if ativo else 15)


_iniciado = threading.Lock()
_rodando = False


def iniciar():
    """Uma linha de execução por processo; ligada só no container (INTELLIGENCE_NACIONAL_AUTOMATICO=1)."""
    global _rodando
    if os.getenv("INTELLIGENCE_NACIONAL_AUTOMATICO", "0") != "1":
        return
    with _iniciado:
        if _rodando:
            return
        _rodando = True
    threading.Thread(target=Coletor().laco, name="coleta-nacional", daemon=True).start()


# ── Comandos e consultas para a API ───────────────────────────────────────────

def comandar(base, acao, uf=None):
    if uf is not None and uf not in UFS:
        raise ValueError("UF desconhecida")
    with base.transacao():
        if acao == "coletar":
            anterior = base.get("estado")
            if anterior in (None, "parado", "cancelado", "concluido", "pausado"):
                base.set("iniciada_em", int(time.time()))
            if anterior == "concluido":
                # Carga já feita: um novo pedido é uma carga incremental, não uma recarga de tudo.
                desde = (date.today() - timedelta(days=RECENTES)).isoformat()
                base.db.execute("UPDATE dias SET situacao='pendente', pagina_atual=0, paginas=NULL, registros=0,"
                                " tentativas=0, erro=NULL WHERE dia>=?", (desde,))
            base.set("estado", "executando")
            base.set("prioridade_uf", uf)
            if uf:
                base.db.execute("UPDATE municipio_status SET sujo=1 WHERE codigo IN (SELECT codigo FROM municipios WHERE uf=?)", (uf,))
        elif acao == "pausar":
            if base.get("estado") == "executando":
                base.set("estado", "pausado")
        elif acao == "cancelar":
            base.set("estado", "cancelado")
            base.set("prioridade_uf", None)
            base.set("dia_atual", None)
            # Dia interrompido volta a pendente; páginas já gravadas continuam e a retomada parte delas.
            base.db.execute("UPDATE dias SET situacao='pendente' WHERE situacao='coletando'")
        else:
            raise ValueError("Ação desconhecida")
    if acao == "coletar":
        planejar(base, base.get("inicio", INICIO_PADRAO))
    return cobertura(base)


def cobertura(base):
    db = base.db
    total = db.execute("SELECT COUNT(*) FROM municipios").fetchone()[0]
    por_uf = []
    for r in db.execute(
            "SELECT m.uf, COUNT(*) total, SUM(s.situacao='ok') coletados, SUM(s.situacao='ok' AND s.alertas>0) com_alertas,"
            " SUM(s.situacao='erro') erros, SUM(s.contratos) contratos FROM municipios m JOIN municipio_status s"
            " ON s.codigo=m.codigo GROUP BY m.uf ORDER BY m.uf"):
        por_uf.append(dict(uf=r["uf"], total=r["total"], coletados=r["coletados"] or 0, comAlertas=r["com_alertas"] or 0,
                           erros=r["erros"] or 0, contratos=r["contratos"] or 0,
                           percentual=round(100 * (r["coletados"] or 0) / r["total"], 1) if r["total"] else 0))
    dias = {r[0]: r[1] for r in db.execute("SELECT situacao, COUNT(*) FROM dias GROUP BY situacao")}
    periodo = db.execute("SELECT MIN(dia), MAX(dia) FROM dias WHERE situacao='ok'").fetchone()
    # Período contínuo: do dia mais recente coletado até o primeiro buraco.
    continuo = None
    for (d, s) in db.execute("SELECT dia, situacao FROM dias ORDER BY dia DESC"):
        if s != "ok":
            if continuo:
                break
            continue
        continuo = d
    dias_total = sum(dias.values())
    dias_ok = dias.get("ok", 0)
    estado = base.get("estado", "parado")
    ultima = base.get("ultima_atividade")
    paginas_feitas = db.execute("SELECT COUNT(*) FROM paginas").fetchone()[0]
    ritmo = None
    if base.get("iniciada_em") and paginas_feitas:
        restantes = dias_total - dias_ok
        decorrido = max(1, (ultima or time.time()) - base.get("iniciada_em"))
        ritmo = dict(diasRestantes=restantes, segundosPorDia=round(decorrido / max(1, dias_ok), 1))
    coletados = sum(u["coletados"] for u in por_uf)
    falhas_dias = [dict(dia=r[0], erro=r[1], tentativas=r[2]) for r in
                   db.execute("SELECT dia, erro, tentativas FROM dias WHERE situacao='erro' ORDER BY dia DESC LIMIT 50")]
    falhas_mun = [dict(codigo=r[0], nome=r[1], uf=r[2], erro=r[3]) for r in db.execute(
        "SELECT s.codigo, m.nome, m.uf, s.erro FROM municipio_status s JOIN municipios m ON m.codigo=s.codigo"
        " WHERE s.situacao='erro' ORDER BY m.uf, m.nome LIMIT 100")]
    return dict(
        fonte="PNCP · API de consulta de contratos", municipiosTotal=total, municipiosColetados=coletados,
        municipiosComAlertas=sum(u["comAlertas"] for u in por_uf),
        ufsComColeta=sum(1 for u in por_uf if u["coletados"]), ufsTotal=len(por_uf),
        contratos=db.execute("SELECT COALESCE(SUM(registros),0) FROM dias").fetchone()[0],
        contratosSemMunicipio=db.execute("SELECT COUNT(*) FROM contratos WHERE ibge IS NULL").fetchone()[0],
        periodo=dict(inicio=base.get("inicio", INICIO_PADRAO), coletadoDe=periodo[0], coletadoAte=periodo[1],
                     continuoDesde=continuo),
        dias=dict(total=dias_total, ok=dias_ok, pendentes=dias.get("pendente", 0), coletando=dias.get("coletando", 0),
                  erro=dias.get("erro", 0)),
        execucao=dict(estado=estado, prioridadeUf=base.get("prioridade_uf"), diaAtual=base.get("dia_atual"),
                      progresso=round(100 * dias_ok / dias_total, 1) if dias_total else 0, ultimaAtividade=ultima,
                      concluidoEm=base.get("concluido_em"), proximaIncremental=base.get("proxima_incremental"),
                      ritmo=ritmo),
        municipiosAtualizadosEm=base.get("municipios_atualizados_em"),
        porUf=por_uf, falhas=dict(dias=falhas_dias, municipios=falhas_mun))


def municipios(base, uf=None):
    filtro, args = ("WHERE m.uf=?", (uf,)) if uf else ("", ())
    return [dict(codigo=r["codigo"], nome=r["nome"], uf=r["uf"], regiao=r["regiao"], populacao=r["populacao"],
                 situacao=_situacao(r), contratos=r["contratos"], alertas=r["alertas"], ultimaColeta=r["ultima_coleta"])
            for r in base.db.execute(
                "SELECT m.*, s.situacao status, s.contratos, s.alertas, s.ultima_coleta FROM municipios m"
                f" JOIN municipio_status s ON s.codigo=m.codigo {filtro} ORDER BY m.uf, m.nome", args)]


def _situacao(r):
    """Os três estados da tela: sem coleta, coletado sem alertas, com alertas (e erro, à parte)."""
    if r["status"] == "ok":
        return "com-alertas" if r["alertas"] else "sem-alertas"
    return "erro" if r["status"] == "erro" else "sem-coleta"


def municipio(base, codigo):
    r = base.db.execute(
        "SELECT m.*, s.situacao status, s.contratos, s.alertas, s.ultima_coleta, s.valor_total, s.alertas_json, s.erro"
        " FROM municipios m JOIN municipio_status s ON s.codigo=m.codigo WHERE m.codigo=?", (codigo,)).fetchone()
    if not r:
        raise KeyError("Município fora da tabela do IBGE")
    return dict(codigo=r["codigo"], nome=r["nome"], uf=r["uf"], regiao=r["regiao"], populacao=r["populacao"],
                situacao=_situacao(r),
                contratos=base.db.execute("SELECT COUNT(*) FROM contratos WHERE ibge=?", (codigo,)).fetchone()[0],
                contratosNaAnalise=r["contratos"], alertas=json.loads(r["alertas_json"] or "[]"),
                valorTotal=r["valor_total"], ultimaColeta=r["ultima_coleta"], erro=r["erro"])


# Por valor, os implausíveis vão sempre para o fim, nos dois sentidos.
ORDENS = {"data": "c.dia", "valor": "(c.valor_suspeito IS NOT NULL), CAST(c.valor AS REAL)", "fornecedor": "c.fornecedor_nome",
          "orgao": "c.orgao_nome", "numero": "c.controle", "objeto": "c.objeto", "modalidade": "c.categoria",
          "alertas": "(SELECT COUNT(*) FROM contrato_alerta a WHERE a.controle=c.controle)",
          "vigencia": "c.vigencia_fim", "situacao": "c.tipo"}
ORDENS["risco"] = ORDENS["alertas"]


# ── Pontuação de risco ────────────────────────────────────────────────────────
# Um contrato não tem "risco" próprio na fonte: a pontuação resume os alertas
# (indícios) vinculados a ele, para ordenar e filtrar a fila de análise. Não é
# juízo de irregularidade. A mesma fórmula está no frontend em
# frontend/src/app/pages/contratos/risco.ts; as duas precisam continuar iguais.
PESO_CONFIANCA = {"alto": 45, "alta": 45, "moderado": 30, "moderada": 30, "baixo": 15, "baixa": 15}
NIVEIS_RISCO = (("baixo", 1), ("moderado", 25), ("elevado", 50), ("alto", 70), ("critico", 90))
# Alertas que estimam diferença de preço ou pagamento: a soma do valor deles é o "possível sobrepreço".
TIPOS_SOBREPRECO = ("PRECO_ATIPICO", "PRECO_ACIMA_REFERENCIA", "PAGAMENTO_ACIMA_MEDICAO", "PAGO_ACIMA_")


def pontuacao_risco(alertas):
    """0 a 100: soma dos pesos por confiança e +10 por categoria distinta além da primeira."""
    if not alertas:
        return 0
    soma = sum(PESO_CONFIANCA.get(str(a.get("confianca") or "").lower(), 30) for a in alertas)
    categorias = {a.get("categoria") or "outros" for a in alertas}
    return min(100, soma + 10 * (len(categorias) - 1))


def nivel_risco(pontos):
    nivel = "sem"
    for nome, minimo in NIVEIS_RISCO:
        if pontos >= minimo:
            nivel = nome
    return nivel


def _alertas_por_contrato(base):
    """controle -> alertas vinculados, a partir do resultado guardado de cada município."""
    por_id = {}
    for (texto,) in base.db.execute("SELECT alertas_json FROM municipio_status WHERE alertas>0"):
        for a in json.loads(texto or "[]"):
            por_id[a["id"]] = a
    vinculos = {}
    for controle, alerta in base.db.execute("SELECT controle, alerta FROM contrato_alerta ORDER BY controle, alerta"):
        if alerta in por_id:
            vinculos.setdefault(controle, []).append(por_id[alerta])
    return vinculos


def _digitos(texto):
    return "".join(ch for ch in str(texto) if ch.isalnum()).upper()


def _filtros(params):
    """Condições comuns à lista e ao resumo (tudo menos alertas e risco)."""
    onde, args = [], []
    municipio = str(params.get("municipio") or "").strip()
    if municipio.isdigit():
        onde.append("c.ibge=?"); args.append(int(municipio))
    elif municipio:
        onde.append("c.ibge IN (SELECT codigo FROM municipios WHERE nome LIKE ?)"); args.append("%" + municipio[:60] + "%")
    if params.get("uf"):
        onde.append("c.uf=?"); args.append(params["uf"].strip().upper())
    if params.get("controle"):
        onde.append("c.controle=?"); args.append(params["controle"].strip())
    for campo, documento, nome in (("orgao", "c.orgao_cnpj", "c.orgao_nome"),
                                   ("fornecedor", "c.fornecedor_ni", "c.fornecedor_nome")):
        valor = str(params.get(campo) or "").strip()
        if not valor:
            continue
        if len(_digitos(valor)) >= 8 and _digitos(valor).isdigit():
            onde.append(documento + " LIKE ?"); args.append(_digitos(valor) + "%")
        else:
            onde.append(nome + " LIKE ?"); args.append("%" + valor[:80] + "%")
    if params.get("min"):
        onde.append("CAST(c.valor AS REAL)>=?"); args.append(float(params["min"]))
    if params.get("max"):
        onde.append("CAST(c.valor AS REAL)<=?"); args.append(float(params["max"]))
    if params.get("inicio"):
        onde.append("c.dia>=?"); args.append(date.fromisoformat(params["inicio"]).isoformat())
    if params.get("fim"):
        onde.append("c.dia<=?"); args.append(date.fromisoformat(params["fim"]).isoformat())
    if params.get("modalidade"):
        onde.append("(COALESCE(c.categoria,'')||' '||COALESCE(c.tipo,'')) LIKE ?"); args.append("%" + params["modalidade"][:60] + "%")
    if params.get("situacao"):
        onde.append("c.tipo LIKE ?"); args.append("%" + params["situacao"][:60] + "%")
    if params.get("busca") or params.get("q"):
        termo = "%" + str(params.get("busca") or params.get("q")).strip()[:80] + "%"
        onde.append("(c.objeto LIKE ? OR c.fornecedor_nome LIKE ? OR c.orgao_nome LIKE ? OR c.controle LIKE ?"
                    " OR c.fornecedor_ni LIKE ?)")
        args += [termo] * 5
    return onde, args


def _risco_param(params):
    risco = str(params.get("risco") or "").strip().lower()
    if risco and risco != "sem" and risco not in dict(NIVEIS_RISCO):
        raise ValueError("Nível de risco desconhecido")
    return risco


def _com_alertas(vinculos, risco=""):
    """Controles com alertas, opcionalmente só os de um nível de risco."""
    return sorted(c for c, alertas in vinculos.items()
                  if not risco or nivel_risco(pontuacao_risco(alertas)) == risco)


def contratos(base, params):
    """Contratos filtrados, ordenados e paginados no servidor, com os totais do recorte inteiro."""
    onde, args = _filtros(params)
    risco = _risco_param(params)
    base_where = list(onde)
    vinculos = _alertas_por_contrato(base)
    todos_com_alerta = json.dumps(sorted(vinculos))
    # Os contratos com alertas são poucos: as consultas partem deles (json_each) e buscam o contrato
    # pela chave, em vez de varrer milhões de linhas com EXISTS.
    so_alertas = bool(params.get("alertas")) or (risco and risco != "sem")
    if risco == "sem":
        onde.append("c.controle NOT IN (SELECT controle FROM contrato_alerta)")
    origem = "contratos c"
    args_origem = []
    if so_alertas:
        origem = "json_each(?) a CROSS JOIN contratos c ON c.controle=a.value"
        args_origem = [json.dumps(_com_alertas(vinculos, risco if risco != "sem" else ""))]
    where = ("WHERE " + " AND ".join(onde)) if onde else ""
    where_base = ("WHERE " + " AND ".join(base_where)) if base_where else ""
    pagina = max(1, int(params.get("pagina", 1)))
    tamanho = min(5000, max(1, int(params.get("tamanho", 25))))
    direcao = "ASC" if str(params.get("direcao", "desc")).lower() == "asc" else "DESC"
    ordem = ORDENS.get(params.get("ordem", "data"), ORDENS["data"])
    com_alertas = base.db.execute(
        f"SELECT COUNT(*) FROM json_each(?) a CROSS JOIN contratos c ON c.controle=a.value {where_base}",
        [todos_com_alerta] + args).fetchone()[0]
    if where_base:
        total_recorte, soma, suspeitos = base.db.execute(
            f"SELECT COUNT(*), SUM(CASE WHEN c.valor_suspeito IS NULL THEN CAST(c.valor AS REAL) END),"
            f" COUNT(c.valor_suspeito) FROM contratos c {where_base}", args).fetchone()
    else:
        # Sem filtro, a contagem vem do checkpoint: varrer milhões de linhas a cada página seria lento.
        total_recorte, soma = base.db.execute("SELECT COALESCE(SUM(registros),0) FROM dias").fetchone()[0], None
        suspeitos = base.db.execute("SELECT COUNT(*) FROM contratos WHERE valor_suspeito IS NOT NULL").fetchone()[0]
    total = total_recorte
    if so_alertas or risco == "sem":
        total, soma_filtrada = base.db.execute(
            f"SELECT COUNT(*), SUM(CASE WHEN c.valor_suspeito IS NULL THEN CAST(c.valor AS REAL) END)"
            f" FROM {origem} {where}", args_origem + args).fetchone()
        if so_alertas or where_base:
            soma = soma_filtrada
    linhas = base.db.execute(
        f"SELECT c.*, p.url, p.sha256, p.coletado_em FROM {origem} JOIN paginas p ON p.id=c.pagina_ref {where}"
        f" ORDER BY {ordem} {direcao}, c.controle LIMIT ? OFFSET ?",
        args_origem + args + [tamanho, (pagina - 1) * tamanho]).fetchall()
    itens = []
    for r in linhas:
        registro = {k: v for k, v in dict(
            id=r["controle"], registro=r["controle"], tipo="CONTRATO", fonte="pncp", evidencia=r["pagina_ref"],
            contrato=r["controle"], licitacao=r["compra"], fornecedor=r["fornecedor_ni"], nome=r["fornecedor_nome"],
            orgao=r["orgao_cnpj"], nomeOrgao=r["orgao_nome"], descricao=r["objeto"], data=r["dia"], valor=r["valor"],
            municipio=str(r["ibge"]) if r["ibge"] else None, uf=r["uf"], modalidade=r["categoria"],
            situacao=r["tipo"], inicioVigencia=r["assinatura"], fimVigencia=r["vigencia_fim"],
            valorSuspeito=r["valor_suspeito"]).items() if v is not None}
        alertas = vinculos.get(r["controle"], [])
        pontos = pontuacao_risco(alertas)
        itens.append(dict(registro=registro, unidade=r["unidade"], esfera=r["esfera"], processo=r["processo"],
                          valorInicial=r["valor_inicial"],
                          evidencia=dict(id=r["pagina_ref"], origem=r["url"], sha256=r["sha256"],
                                         coletadoEm=r["coletado_em"]),
                          alertas=alertas, risco=dict(pontuacao=pontos, nivel=nivel_risco(pontos))))
    return dict(total=total, totalRecorte=total_recorte, comAlertas=com_alertas, valorTotal=None if soma is None else f"{soma:.2f}",
                valoresSuspeitos=suspeitos,
                pagina=pagina, tamanho=tamanho, itens=itens)


# ── Resumo analítico do recorte ───────────────────────────────────────────────
# Somar milhões de linhas leva de segundos a minutos. O resumo é calculado numa
# linha de execução à parte e guardado por recorte e versão dos dados; enquanto
# isso a API responde {"estado": "calculando"} (ou o último resumo, marcado como
# desatualizado) e a tela consulta de novo.
CAMPOS_RESUMO = ("busca", "municipio", "uf", "orgao", "fornecedor", "min", "max", "inicio", "fim", "modalidade",
                 "situacao", "alertas", "risco")
RESUMO_VALIDADE_DIAS = 7
RESUMO_CALCULO_MAXIMO = 15 * 60  # segundos até outro processo assumir um cálculo interrompido
RESUMO_RECALCULO_MINIMO = 30 * 60  # durante a coleta os dados mudam a cada dia baixado; não recalcula a cada um
_calculando = set()
_trava_resumo = threading.Lock()


def _versao_dados(base):
    registros, ultima = base.db.execute("SELECT COALESCE(SUM(registros),0), MAX(coletado_em) FROM dias").fetchone()
    vinculos = base.db.execute("SELECT COUNT(*) FROM contrato_alerta").fetchone()[0]
    return f"{registros}:{ultima}:{vinculos}"


def _chave_resumo(params):
    filtros = {k: str(params.get(k)).strip() for k in CAMPOS_RESUMO if str(params.get(k) or "").strip()}
    return "resumo:" + hashlib.sha256(json.dumps(filtros, sort_keys=True).encode()).hexdigest()[:32], filtros


def calcular_resumo(base, params):
    """Agregados do recorte: totais, série mensal, modalidade, instrumento, UF, fornecedores e indícios."""
    onde, args = _filtros(params)
    risco = _risco_param(params)
    vinculos = _alertas_por_contrato(base)
    origem, args_origem = "contratos c", []
    if params.get("alertas") or (risco and risco != "sem"):
        origem = "json_each(?) a CROSS JOIN contratos c ON c.controle=a.value"
        args_origem = [json.dumps(_com_alertas(vinculos, risco if risco != "sem" else ""))]
    elif risco == "sem":
        onde.append("c.controle NOT IN (SELECT controle FROM contrato_alerta)")
    where = ("WHERE " + " AND ".join(onde)) if onde else ""
    valor = "CASE WHEN c.valor_suspeito IS NULL THEN CAST(c.valor AS REAL) END"
    inicial = "CASE WHEN c.valor_suspeito IS NULL THEN CAST(c.valor_inicial AS REAL) END"
    acrescimo = (f"CASE WHEN c.valor_suspeito IS NULL AND CAST(c.valor AS REAL) > CAST(c.valor_inicial AS REAL)"
                 f" AND CAST(c.valor_inicial AS REAL) > 0 THEN CAST(c.valor AS REAL) - CAST(c.valor_inicial AS REAL) END")
    # Uma única varredura do recorte para série, modalidade, instrumento e UF.
    grupos = base.db.execute(
        f"SELECT substr(c.dia,1,7), COALESCE(c.categoria,''), COALESCE(c.tipo,''), COALESCE(c.uf,''), COUNT(*),"
        f" SUM({valor}), SUM({inicial}), SUM({acrescimo}), COUNT(c.valor_suspeito)"
        f" FROM {origem} {where} GROUP BY 1,2,3,4", args_origem + args).fetchall()

    def somar(indice):
        acc = {}
        for g in grupos:
            a = acc.setdefault(g[indice], [0, 0.0])
            a[0] += g[4]
            a[1] += g[5] or 0.0
        return acc

    meses = {}
    for g in grupos:
        m = meses.setdefault(g[0], [0, 0.0, 0.0])
        m[0] += g[4]; m[1] += g[5] or 0.0; m[2] += g[6] or 0.0
    total = sum(g[4] for g in grupos)
    fornecedores = base.db.execute(
        f"SELECT c.fornecedor_ni, MAX(c.fornecedor_nome), COUNT(*), SUM({valor}) s FROM {origem} {where}"
        f"{' AND' if where else ' WHERE'} c.fornecedor_ni IS NOT NULL GROUP BY c.fornecedor_ni ORDER BY s DESC LIMIT 10",
        args_origem + args).fetchall()
    # Indícios do recorte: os contratos com alertas são poucos, a consulta parte deles.
    no_recorte = [r[0] for r in base.db.execute(
        f"SELECT c.controle FROM json_each(?) a CROSS JOIN contratos c ON c.controle=a.value {where}",
        [json.dumps(_com_alertas(vinculos, risco if risco != "sem" else ""))] + args)] if risco != "sem" else []
    niveis = {nome: 0 for nome, _ in NIVEIS_RISCO}
    alertas_recorte, contratos_por_alerta = {}, {}
    for controle in no_recorte:
        alertas = vinculos.get(controle, [])
        niveis[nivel_risco(pontuacao_risco(alertas))] += 1
        for a in alertas:
            alertas_recorte[a["id"]] = a
            contratos_por_alerta[a["id"]] = contratos_por_alerta.get(a["id"], 0) + 1
    categorias = {}
    for a in alertas_recorte.values():
        c = categorias.setdefault(a.get("tipo") or "OUTRO", dict(tipo=a.get("tipo") or "OUTRO",
                                                                categoria=a.get("categoria") or "outros",
                                                                alertas=0, contratos=0))
        c["alertas"] += 1
        c["contratos"] += contratos_por_alerta[a["id"]]
    sobrepreco = sum(float(a["valor"]) for a in alertas_recorte.values()
                     if a.get("valor") and str(a.get("tipo", "")).startswith(TIPOS_SOBREPRECO))
    ordenar = lambda acc: sorted(({"nome": k or "Não informado", "contratos": v[0], "valor": round(v[1], 2)}
                                  for k, v in acc.items()), key=lambda x: -x["contratos"])
    return dict(
        totais=dict(contratos=total, valor=round(sum(g[5] or 0.0 for g in grupos), 2),
                    valorInicial=round(sum(g[6] or 0.0 for g in grupos), 2),
                    acrescimo=round(sum(g[7] or 0.0 for g in grupos), 2),
                    valoresSuspeitos=sum(g[8] for g in grupos), comAlertas=len(no_recorte),
                    indicios=len(alertas_recorte),
                    riscoElevado=sum(niveis[n] for n in ("elevado", "alto", "critico")),
                    sobrepreco=round(sobrepreco, 2) if sobrepreco else None),
        porMes=[dict(mes=k, contratos=v[0], valor=round(v[1], 2), valorInicial=round(v[2], 2))
                for k, v in sorted(meses.items()) if k],
        porModalidade=ordenar(somar(1)), porInstrumento=ordenar(somar(2)),
        porUf=[dict(uf=x["nome"], contratos=x["contratos"], valor=x["valor"]) for x in ordenar(somar(3))
               if x["nome"] != "Não informado"],
        fornecedores=[dict(documento=f[0], nome=f[1] or f[0], contratos=f[2], valor=round(f[3] or 0.0, 2))
                      for f in fornecedores],
        risco=[dict(nivel="sem", contratos=max(0, total - len(no_recorte)))] +
              [dict(nivel=n, contratos=niveis[n]) for n, _ in NIVEIS_RISCO],
        indicios=sorted(categorias.values(), key=lambda c: (-c["contratos"], c["tipo"])))


def _guardar_resumo(base, chave, valor):
    base.db.execute("INSERT OR REPLACE INTO controle VALUES(?,?)", (chave, json.dumps(valor, ensure_ascii=False)))


def _calcular_em_segundo_plano(chave, filtros, versao, caminho=None):
    try:
        base = Base(caminho)
        try:
            dados = calcular_resumo(base, filtros)
            _guardar_resumo(base, chave, dict(versao=versao, calculadoEm=int(time.time()), filtros=filtros, dados=dados))
            # Limpa resumos de recortes que ninguém consulta há dias.
            limite = time.time() - RESUMO_VALIDADE_DIAS * 86400
            for k, v in base.db.execute("SELECT chave, valor FROM controle WHERE chave LIKE 'resumo:%'").fetchall():
                if (json.loads(v).get("calculadoEm") or 0) < limite:
                    base.db.execute("DELETE FROM controle WHERE chave=?", (k,))
        finally:
            base.close()
    except Exception:
        log.exception("Falha ao calcular o resumo %s", filtros)
        try:
            base = Base(caminho)
            try:
                base.db.execute("DELETE FROM controle WHERE chave=?", (chave + ":calculando",))
                _guardar_resumo(base, chave + ":erro", dict(em=int(time.time()), versao=versao))
            finally:
                base.close()
        except Exception:
            log.exception("Falha ao registrar o erro do resumo")
    finally:
        with _trava_resumo:
            _calculando.discard(chave)


def resumo(base, params, sincrono=False):
    """Resumo do recorte. Responde na hora com o que houver guardado e calcula o que faltar em segundo plano."""
    _risco_param(params)
    chave, filtros = _chave_resumo(params)
    versao = _versao_dados(base)
    guardado = base.get(chave)
    if guardado and guardado.get("versao") == versao:
        return dict(estado="pronto", desatualizado=False, calculadoEm=guardado["calculadoEm"], **guardado["dados"])
    erro = base.get(chave + ":erro")
    if erro and erro.get("versao") == versao and not sincrono:
        return dict(estado="erro", mensagem="Não foi possível calcular o resumo deste recorte.")
    if sincrono:
        dados = calcular_resumo(base, filtros)
        _guardar_resumo(base, chave, dict(versao=versao, calculadoEm=int(time.time()), filtros=filtros, dados=dados))
        return dict(estado="pronto", desatualizado=False, calculadoEm=int(time.time()), **dados)
    agora = int(time.time())
    if guardado and agora - guardado.get("calculadoEm", 0) < RESUMO_RECALCULO_MINIMO:
        return dict(estado="pronto", desatualizado=True, calculadoEm=guardado["calculadoEm"], **guardado["dados"])
    # Um cálculo por recorte entre os processos: marca no banco, com prazo para o caso de o processo morrer.
    marca = base.get(chave + ":calculando")
    with _trava_resumo:
        iniciar = chave not in _calculando and not (marca and marca.get("versao") == versao
                                                    and agora - marca.get("desde", 0) < RESUMO_CALCULO_MAXIMO)
        if iniciar:
            _calculando.add(chave)
    if iniciar:
        _guardar_resumo(base, chave + ":calculando", dict(versao=versao, desde=agora))
        caminho = base.db.execute("PRAGMA database_list").fetchone()[2] or None

        def tarefa():
            try:
                _calcular_em_segundo_plano(chave, filtros, versao, caminho)
            finally:
                try:
                    b = Base(caminho)
                    try:
                        b.db.execute("DELETE FROM controle WHERE chave=?", (chave + ":calculando",))
                    finally:
                        b.close()
                except Exception:
                    log.exception("Falha ao liberar o cálculo do resumo")

        threading.Thread(target=tarefa, name="resumo-nacional", daemon=True).start()
    if guardado:
        return dict(estado="pronto", desatualizado=True, calculadoEm=guardado["calculadoEm"], **guardado["dados"])
    return dict(estado="calculando")


def api(caminho, metodo, ler_corpo, params):
    """Rotas públicas em /api/intelligence/public/nacional/..."""
    base = Base()
    try:
        if caminho == "/cobertura" and metodo == "GET":
            return cobertura(base)
        if caminho == "/municipios" and metodo == "GET":
            uf = params.get("uf")
            if uf and uf.upper() not in UFS:
                raise ValueError("UF desconhecida")
            return municipios(base, uf.upper() if uf else None)
        if caminho.startswith("/municipios/") and metodo == "GET" and caminho[12:].isdigit():
            return municipio(base, int(caminho[12:]))
        if caminho == "/contratos" and metodo == "GET":
            return contratos(base, params)
        if caminho == "/resumo" and metodo == "GET":
            return resumo(base, params)
        if caminho.startswith("/fiscalizacao") and metodo == "GET":
            import fiscalizacao
            resto = caminho[len("/fiscalizacao"):]
            if resto in ("", "/camadas"):
                return fiscalizacao.camadas(base)
            if resto.startswith("/camadas/"):
                return fiscalizacao.dados_camada(base, resto[len("/camadas/"):])
            if resto.startswith("/municipios/") and resto[12:].isdigit():
                return fiscalizacao.municipio(base, int(resto[12:]))
        if caminho in ("/coletar", "/pausar", "/cancelar") and metodo == "POST":
            corpo = ler_corpo() if caminho == "/coletar" else {}
            uf = corpo.get("uf") if isinstance(corpo, dict) else None
            return comandar(base, caminho[1:], uf.upper() if uf else None)
        raise KeyError("Rota nacional inexistente")
    finally:
        base.close()
