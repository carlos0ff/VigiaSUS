"""Coletores das fontes do catálogo (/app/fontes) que o backend Java ainda não coleta.

O backend que roda é o `app.jar` da demo (o código reconstruído ainda não compila), então os
coletores novos ficam aqui e gravam nas mesmas tabelas que o backend usa:

- `sincronizacoes_fonte`: uma linha por execução (status, contagens, erro);
- `fonte_respostas`: a resposta original da origem, com SHA-256 (procedência);
- `fonte_registros`: um registro JSON por linha, com chave estável (upsert);
- `fontes_dados`: status ATIVA/COM_FALHA, última sincronização, contagem.

Cada coletor devolve (origem, bruto, linhas, chaves, período). Tudo vem de APIs públicas sem
chave; as que exigem chave ficam para a fase 2. O backend, ao reiniciar, volta a marcar como
PENDENTE as fontes sem adaptador Java; por isso o worker reafirma o status periodicamente.

Também marca como integradas as listas de sanções que o serviço de inteligência já importa
inteiras (registros.py): CEIS, CNEP e CEPIM. Essas não são copiadas para o Postgres; o catálogo
só passa a refletir que estão em uso.
"""
import csv
import hashlib
import io
import json
import logging
import os
import re
import threading
import time
from datetime import date, datetime, timedelta, timezone

import requests

log = logging.getLogger("coletores")
UA = {"User-Agent": "VigiaSUS/1.0 (coleta de dados abertos)"}
TRAVA = 4_242_017  # pg_advisory_lock: uma coleta por vez entre os processos
REAFIRMAR = 15 * 60
LIMITE_LINHAS = 20_000


def _get(url, **kw):
    r = requests.get(url, headers=kw.pop("headers", UA), timeout=(10, 120), **kw)
    r.raise_for_status()
    return r


def _chave(*partes):
    texto = "|".join(str(p) for p in partes)
    return texto if len(texto) <= 64 else hashlib.sha256(texto.encode()).hexdigest()


def _sidra(codigo, url, nome_valor="valor"):
    """Agregados do IBGE (API v3): uma linha por localidade e período."""
    r = _get(url)
    linhas, chaves = [], []
    for variavel in r.json():
        for resultado in variavel.get("resultados", []):
            categorias = "; ".join(f"{c['nome']}: {list(c['categoria'].values())[0]}" for c in resultado.get("classificacoes", []))
            for serie in resultado.get("series", []):
                loc = serie["localidade"]
                for periodo, valor in serie["serie"].items():
                    linhas.append({"variavel": variavel["variavel"], "unidade": variavel.get("unidade"),
                                   "localidade": loc["nome"], "codigoLocalidade": loc["id"],
                                   "nivel": loc["nivel"]["nome"], "periodo": periodo, nome_valor: valor,
                                   "classificacao": categorias or None})
                    chaves.append(_chave(variavel["id"], loc["id"], periodo, categorias))
    periodo = max((l["periodo"] for l in linhas), default="")[:4]
    return r.url, r.content, linhas, chaves, periodo


def ibge_ipca():
    return _sidra("ibge-ipca", "https://servicodados.ibge.gov.br/api/v3/agregados/1737/periodos/-24/variaveis/63|2265"
                               "?localidades=N1[all]")


def ibge_pnad():
    return _sidra("ibge-pnad", "https://servicodados.ibge.gov.br/api/v3/agregados/4099/periodos/-8/variaveis/4099"
                               "?localidades=N1[all]|N3[all]")


def ibge_censo():
    return _sidra("ibge-censo", "https://servicodados.ibge.gov.br/api/v3/agregados/9514/periodos/2022/variaveis/93"
                                "?localidades=N6[all]", "populacao")


def ibge_geociencias():
    r = _get("https://servicodados.ibge.gov.br/api/v1/localidades/municipios")
    linhas, chaves = [], []
    for m in r.json():
        micro = m.get("microrregiao") or {}
        meso = micro.get("mesorregiao") or {}
        uf = meso.get("UF") or (m.get("regiao-imediata") or {}).get("regiao-intermediaria", {}).get("UF") or {}
        linhas.append({"codigoIbge": m["id"], "municipio": m["nome"], "uf": uf.get("sigla"),
                       "regiao": (uf.get("regiao") or {}).get("nome"), "microrregiao": micro.get("nome"),
                       "mesorregiao": meso.get("nome"),
                       "regiaoImediata": (m.get("regiao-imediata") or {}).get("nome")})
        chaves.append(str(m["id"]))
    return r.url, r.content, linhas, chaves, str(date.today().year)


SERIES_IPEA = {"PRECOS12_IPCAG12": "IPCA (% a.m.)", "IGP12_IGPMG12": "IGP-M (% a.m.)",
               "BM12_TJOVER12": "Selic over (% a.m.)", "GAC12_SALMINRE12": "Salário mínimo real (R$)"}


def ipeadata():
    linhas, chaves, brutos, ultimo = [], [], [], ""
    for codigo, nome in SERIES_IPEA.items():
        r = _get(f"http://www.ipeadata.gov.br/api/odata4/ValoresSerie(SERCODIGO='{codigo}')")
        brutos.append(r.content)
        for v in r.json().get("value", [])[-120:]:  # últimos 10 anos de série mensal
            data = (v.get("VALDATA") or "")[:10]
            linhas.append({"serie": codigo, "nome": nome, "data": data, "valor": v.get("VALVALOR")})
            chaves.append(_chave(codigo, data))
            ultimo = max(ultimo, data)
    return ("http://www.ipeadata.gov.br/api/odata4/ValoresSerie", b"\n".join(brutos), linhas, chaves, ultimo[:4])


def _ckan(base):
    """Catálogo de conjuntos de dados de um portal CKAN (metadados e recursos)."""
    linhas, chaves, brutos = [], [], []
    for inicio in range(0, 2000, 500):
        r = _get(f"{base}/api/3/action/package_search", params=dict(rows=500, start=inicio))
        brutos.append(r.content)
        res = r.json()["result"]
        for p in res["results"]:
            linhas.append({"conjunto": p["name"], "titulo": p.get("title"), "organizacao": (p.get("organization") or {}).get("title"),
                           "descricao": (p.get("notes") or "")[:600], "atualizadoEm": (p.get("metadata_modified") or "")[:10],
                           "recursos": [dict(nome=x.get("name"), formato=x.get("format"), url=x.get("url"))
                                        for x in p.get("resources", [])][:20]})
            chaves.append(_chave(p["name"]))
        if inicio + 500 >= res["count"]:
            break
    return f"{base}/api/3/action/package_search", b"\n".join(brutos), linhas, chaves, str(date.today().year)


def tesouro_transparente():
    return _ckan("https://www.tesourotransparente.gov.br/ckan")


def aneel():
    return _ckan("https://dadosabertos.aneel.gov.br")


def bnafar():
    """Posição de estoque de medicamentos (BNAFAR/HORUS): as páginas mais recentes."""
    linhas, chaves, brutos = [], [], []
    for pagina in range(10):
        r = _get("https://apidadosabertos.saude.gov.br/daf/estoque-medicamentos-bnafar-horus",
                 params=dict(limit=1000, offset=pagina * 1000))
        brutos.append(r.content)
        itens = r.json().get("parametros") or []
        for i in itens:
            linhas.append(i)
            chaves.append(_chave(i.get("codigo_cnes"), i.get("codigo_catmat"), i.get("data_posicao_estoque"),
                                 i.get("numero_lote") or i.get("lote")))
        if len(itens) < 1000:
            break
    periodo = max((str(l.get("data_posicao_estoque") or "") for l in linhas), default="")[:4]
    return ("https://apidadosabertos.saude.gov.br/daf/estoque-medicamentos-bnafar-horus", b"\n".join(brutos),
            linhas, chaves, periodo)


MODALIDADES = {6: "Pregão eletrônico", 8: "Dispensa", 9: "Inexigibilidade", 4: "Concorrência eletrônica"}


def comprasnet():
    """Contratações da Lei 14.133 publicadas nos últimos 7 dias (API de dados abertos do Compras.gov.br)."""
    fim = date.today()
    inicio = fim - timedelta(days=7)
    linhas, chaves, brutos = [], [], []
    for codigo, nome in MODALIDADES.items():
        for pagina in range(1, 11):
            r = _get("https://dadosabertos.compras.gov.br/modulo-contratacoes/1_consultarContratacoes_PNCP_14133",
                     params=dict(pagina=pagina, tamanhoPagina=500, codigoModalidade=codigo,
                                 dataPublicacaoPncpInicial=inicio.isoformat(), dataPublicacaoPncpFinal=fim.isoformat()))
            brutos.append(r.content)
            dados = r.json()
            for c in dados.get("resultado") or []:
                c = dict(c, modalidadeConsultada=nome)
                linhas.append(c)
                chaves.append(_chave(c.get("idCompra") or c.get("numeroControlePNCP")))
            if pagina >= (dados.get("totalPaginas") or 1) or len(linhas) >= LIMITE_LINHAS:
                break
    return ("https://dadosabertos.compras.gov.br/modulo-contratacoes/1_consultarContratacoes_PNCP_14133",
            b"\n".join(brutos), linhas, chaves, str(fim.year))


def inpe_queimadas():
    """Focos de calor do arquivo diário mais recente do INPE (Brasil)."""
    base = "https://dataserver-coids.inpe.br/queimadas/queimadas/focos/csv/diario/Brasil/"
    indice = _get(base).text
    arquivos = sorted(set(re.findall(r'href="(focos_diario_br_\d{8}\.csv)"', indice)))
    if not arquivos:
        raise RuntimeError("Nenhum arquivo diário encontrado no INPE")
    r = _get(base + arquivos[-1])
    leitor = csv.DictReader(io.StringIO(r.content.decode("utf-8", "replace")))
    linhas, chaves = [], []
    for i, l in enumerate(leitor):
        if i >= LIMITE_LINHAS:
            break
        linhas.append(l)
        chaves.append(_chave(l.get("id") or l.get("foco_id"), l.get("data_hora_gmt") or l.get("data_pas"),
                             l.get("lat") or l.get("latitude"), l.get("lon") or l.get("longitude")))
    return r.url, r.content, linhas, chaves, arquivos[-1][16:20]


# ─── Fase 2: APIs que exigem chave ──────────────────────────────────────────
# Só rodam com a chave no ambiente; sem ela, o catálogo mostra "aguardando chave".
CGU = "https://api.portaldatransparencia.gov.br/api-de-dados"
ORGAOS_SAUDE = {"36000": "Ministério da Saúde", "36201": "Fiocruz", "36211": "Funasa", "36212": "Anvisa", "36213": "ANS"}


def _cgu(caminho, params, paginas=20, pausa=0.8):
    """Páginas da API do Portal da Transparência (90 req/min de dia): devolve (urls, brutos, itens)."""
    chave = os.environ["TRANSPARENCIA_API_KEY"]
    brutos, itens, primeira = [], [], None
    for pagina in range(1, paginas + 1):
        r = _get(f"{CGU}/{caminho}", params=dict(params, pagina=pagina), headers=dict(UA, **{"chave-api-dados": chave}))
        primeira = primeira or r.url
        brutos.append(r.content)
        lote = r.json()
        if not isinstance(lote, list) or not lote:
            break
        itens.extend(lote)
        time.sleep(pausa)
    return primeira or f"{CGU}/{caminho}", b"\n".join(brutos), itens


def _br(d):
    return d.strftime("%d/%m/%Y")


def cgu_contratos():
    fim, inicio = date.today(), date.today() - timedelta(days=31)
    linhas, chaves, brutos = [], [], []
    for codigo, nome in ORGAOS_SAUDE.items():
        url, bruto, itens = _cgu("contratos", dict(codigoOrgao=codigo, dataInicial=_br(inicio), dataFinal=_br(fim)))
        brutos.append(bruto)
        for c in itens:
            linhas.append(dict(c, orgaoConsultado=nome))
            chaves.append(_chave(c.get("id") or c.get("numero"), codigo))
    return f"{CGU}/contratos", b"\n".join(brutos), linhas, chaves, str(fim.year)


def cgu_emendas():
    ano = date.today().year
    url, bruto, itens = _cgu("emendas", dict(ano=ano, codigoFuncao="10"), paginas=40)  # função 10 = Saúde
    return url, bruto, itens, [_chave(e.get("codigoEmenda"), e.get("localidadeDoGasto")) for e in itens], str(ano)


def cgu_viagens():
    fim, inicio = date.today(), date.today() - timedelta(days=30)
    url, bruto, itens = _cgu("viagens", dict(dataIdaDe=_br(inicio), dataIdaAte=_br(fim), dataRetornoDe=_br(inicio),
                                            dataRetornoAte=_br(fim + timedelta(days=30)), codigoOrgao="36000"))
    return url, bruto, itens, [_chave(v.get("id") or (v.get("pcdp") or {}).get("numero")) for v in itens], str(fim.year)


def cgu_servidores():
    # Lotação no Ministério da Saúde. Dados públicos por lei (LAI); o Portal já mascara o CPF.
    url, bruto, itens = _cgu("servidores", dict(orgaoServidorLotacao="36000"), paginas=30)
    return url, bruto, itens, [_chave((s.get("servidor") or {}).get("idServidorAposentadoPensionista") or s.get("id")
                                      or json.dumps(s, sort_keys=True)[:200]) for s in itens], str(date.today().year)


def cgu_ceaf():
    url, bruto, itens = _cgu("ceaf", {}, paginas=300, pausa=0.7)
    return url, bruto, itens, [_chave(x.get("id")) for x in itens], str(date.today().year)


def portal_transparencia():
    """Tabela de órgãos SIAFI: a referência de códigos usada pelas demais consultas do Portal."""
    url, bruto, itens = _cgu("orgaos-siafi", {}, paginas=200, pausa=0.7)
    return url, bruto, itens, [_chave(o.get("codigo")) for o in itens], str(date.today().year)


TRIBUNAIS = ("trf1", "trf2", "trf3", "trf4", "trf5", "trf6")


def cnj_datajud():
    """Ações de improbidade administrativa (classe 64) mais recentes nos TRFs. A API pública não traz as partes."""
    chave = os.environ["DATAJUD_API_KEY"]
    linhas, chaves, brutos = [], [], []
    consulta = {"size": 200, "sort": [{"dataAjuizamento": {"order": "desc"}}],
                "query": {"match": {"classe.codigo": 64}}}
    for t in TRIBUNAIS:
        r = requests.post(f"https://api-publica.datajud.cnj.jus.br/api_publica_{t}/_search", json=consulta,
                          headers=dict(UA, Authorization=f"APIKey {chave}"), timeout=(10, 120))
        r.raise_for_status()
        brutos.append(r.content)
        for h in r.json().get("hits", {}).get("hits", []):
            p = h["_source"]
            p = dict({k: v for k, v in p.items() if k != "movimentos"}, tribunal=t.upper(),
                     ultimosMovimentos=(p.get("movimentos") or [])[-3:])
            linhas.append(p)
            chaves.append(_chave(p.get("numeroProcesso"), t))
    return "https://api-publica.datajud.cnj.jus.br", b"\n".join(brutos), linhas, chaves, str(date.today().year)


def dados_abertos_gov():
    token = os.environ["DADOSGOV_API_TOKEN"]
    linhas, chaves, brutos = [], [], []
    for pagina in range(1, 21):
        r = _get("https://dados.gov.br/dados/api/publico/conjuntos-dados", params=dict(isPrivado="false", pagina=pagina),
                 headers=dict(UA, **{"chave-api-dados-abertos": token}))
        brutos.append(r.content)
        lote = r.json()
        lote = lote if isinstance(lote, list) else lote.get("registros") or lote.get("content") or []
        if not lote:
            break
        for c in lote:
            linhas.append({k: c.get(k) for k in ("id", "nome", "titulo", "descricao", "organizacao", "nomeOrganizacao",
                                                 "dataUltimaAtualizacaoMetadados", "temas") if k in c})
            chaves.append(_chave(c.get("id") or c.get("nome")))
    return "https://dados.gov.br/dados/api/publico/conjuntos-dados", b"\n".join(brutos), linhas, chaves, str(date.today().year)


COM_CHAVE = {
    "cgu-contratos": ("TRANSPARENCIA_API_KEY", cgu_contratos),
    "cgu-emendas": ("TRANSPARENCIA_API_KEY", cgu_emendas),
    "cgu-viagens": ("TRANSPARENCIA_API_KEY", cgu_viagens),
    "cgu-servidores": ("TRANSPARENCIA_API_KEY", cgu_servidores),
    "cgu-ceaf": ("TRANSPARENCIA_API_KEY", cgu_ceaf),
    "portal-transparencia": ("TRANSPARENCIA_API_KEY", portal_transparencia),
    "cnj-datajud": ("DATAJUD_API_KEY", cnj_datajud),
    "dados-abertos-gov": ("DADOSGOV_API_TOKEN", dados_abertos_gov),
}
COMO_OBTER = {
    "TRANSPARENCIA_API_KEY": "cadastro gratuito em portaldatransparencia.gov.br/api-de-dados/cadastrar-email",
    "DATAJUD_API_KEY": "chave pública publicada pelo CNJ em datajud-wiki.cnj.jus.br/api-publica/acesso",
    "DADOSGOV_API_TOKEN": "token gerado no perfil do usuário em dados.gov.br (login gov.br)",
}


# ─── Fase 3: recortes de arquivos grandes (coletores_arquivos.py) ───────────
# código -> (dias entre coletas, função que recebe os CNPJs-alvo)
def _pesados():
    import coletores_arquivos as ca
    pesados = {
        "rfb-qsa": (30, lambda alvos: ca.recorte_rfb("Socios", alvos)),
        "rfb-cnpj": (30, lambda alvos: ca.recorte_rfb("Empresas", alvos)),
        "rfb-simples": (30, lambda alvos: ca.recorte_rfb("Simples", alvos)),
        "tse-candidaturas": (180, lambda alvos: ca.tse_eleitos()),
        "tse-bens": (180, lambda alvos: ca.tse_bens()),
        "tse-prestacao-contas": (180, lambda alvos: ca.tse_despesas(alvos)),
        "ibama-autos": (7, lambda alvos: ca.ibama_autos(alvos)),
    }
    if os.getenv("INTELLIGENCE_COLETA_RFB_ESTABELECIMENTOS") == "1":
        pesados["rfb-estabelecimentos"] = (30, lambda alvos: ca.recorte_rfb("Estabelecimentos", alvos))
    return pesados


DIAS_PADRAO = 1
ESPERA_FALHA = timedelta(hours=6)


def disponiveis(alvos=None):
    """Coletores que podem rodar agora: os sem chave, os com chave configurada e os recortes da fase 3.
    `alvos` é uma função que devolve os CNPJs-alvo (calculada só se algum recorte rodar)."""
    prontos = dict(COLETORES)
    prontos.update({c: f for c, (var, f) in COM_CHAVE.items() if os.getenv(var)})
    cache = {}

    def com_alvos(f):
        def rodar():
            if "alvos" not in cache:
                cache["alvos"] = alvos() if alvos else set()
                log.info("CNPJs-alvo para os recortes: %d", len(cache["alvos"]))
            return f(cache["alvos"])
        return rodar
    prontos.update({c: com_alvos(f) for c, (dias, f) in _pesados().items()})
    return prontos


def intervalo_dias(codigo):
    pesados = _pesados()
    return pesados[codigo][0] if codigo in pesados else DIAS_PADRAO


def vencidas(conexao, codigos):
    """Fontes cuja última coleta bem-sucedida feita aqui é mais antiga que o intervalo dela."""
    with conexao.cursor() as cur:
        cur.execute("SELECT f.codigo, max(s.finalizado_em) FROM fontes_dados f JOIN sincronizacoes_fonte s "
                    "ON s.fonte_id=f.id WHERE s.disparo='INTELLIGENCE' AND s.status='CONCLUIDA' AND f.codigo = ANY(%s) "
                    "GROUP BY f.codigo", (list(codigos),))
        ultimas = dict(cur.fetchall())
        # Depois de uma falha, espera ESPERA_FALHA antes de tentar de novo (arquivos de GB não ficam em laço).
        cur.execute("SELECT f.codigo, max(s.iniciado_em) FROM fontes_dados f JOIN sincronizacoes_fonte s "
                    "ON s.fonte_id=f.id WHERE s.disparo='INTELLIGENCE' AND s.status='FALHA' AND f.codigo = ANY(%s) "
                    "GROUP BY f.codigo", (list(codigos),))
        falhas = dict(cur.fetchall())
    agora = datetime.now(timezone.utc)
    saida = []
    for c in codigos:
        if c in ultimas and agora - ultimas[c] < timedelta(days=intervalo_dias(c)) - timedelta(hours=1):
            continue
        if c in falhas and (c not in ultimas or falhas[c] > ultimas[c]) and agora - falhas[c] < ESPERA_FALHA:
            continue
        saida.append(c)
    return saida


COLETORES = {
    "ibge-ipca": ibge_ipca, "ibge-pnad": ibge_pnad, "ibge-censo": ibge_censo, "ibge-geociencias": ibge_geociencias,
    "ipeadata": ipeadata, "tesouro-transparente": tesouro_transparente, "aneel": aneel, "bnafar": bnafar,
    "comprasnet": comprasnet, "inpe-queimadas": inpe_queimadas,
}
# Fontes que o serviço de inteligência já importa inteiras (registros.py): catálogo -> base local.
COBERTAS = {"cgu-ceis": "ceis", "cgu-cnep": "cnep", "cgu-cepim": "cepim"}


# ─── Gravação no banco da plataforma ────────────────────────────────────────

def conectar():
    dsn = os.getenv("INTELLIGENCE_PG_DSN_COLETA")
    if not dsn:
        return None
    import psycopg
    return psycopg.connect(dsn, connect_timeout=5, autocommit=False)


def _fonte_id(cur, codigo):
    cur.execute("SELECT id FROM fontes_dados WHERE codigo=%s", (codigo,))
    row = cur.fetchone()
    if not row:
        raise KeyError(f"Fonte {codigo} não está no catálogo")
    return row[0]


def executar(codigo, conexao, coletor=None):
    """Roda um coletor e grava a execução, a resposta e os registros. Devolve o resumo da execução."""
    coletor = coletor or disponiveis()[codigo]
    with conexao.cursor() as cur:
        fonte_id = _fonte_id(cur, codigo)
        cur.execute("INSERT INTO sincronizacoes_fonte(disparo,iniciado_em,status,fonte_id) VALUES "
                    "('INTELLIGENCE', now(), 'EM_EXECUCAO', %s) RETURNING id", (fonte_id,))
        execucao = cur.fetchone()[0]
    conexao.commit()
    try:
        origem, bruto, linhas, chaves, periodo = coletor()
        if not linhas:
            raise RuntimeError("A origem respondeu sem registros")
        vistas, unicas = set(), []
        for linha, chave in zip(linhas, chaves):
            if chave not in vistas:
                vistas.add(chave)
                unicas.append((linha, chave))
        with conexao.cursor() as cur:
            cur.execute("INSERT INTO fonte_respostas(execucao_id,fonte,origem,sha256,original) VALUES (%s,%s,%s,%s,%s)",
                        (execucao, codigo, origem[:2000], hashlib.sha256(bruto).hexdigest(), bruto))
            cur.executemany(
                "INSERT INTO fonte_registros(fonte,chave,periodo,dados,execucao_id) VALUES (%s,%s,%s,%s::jsonb,%s) "
                "ON CONFLICT (fonte,chave) DO UPDATE SET dados=excluded.dados, execucao_id=excluded.execucao_id, "
                "periodo=excluded.periodo",
                [(codigo, chave, (periodo or str(date.today().year))[:4], json.dumps(linha, ensure_ascii=False, default=str),
                  execucao) for linha, chave in unicas])
            cur.execute("UPDATE sincronizacoes_fonte SET status='CONCLUIDA', finalizado_em=now(), registros_lidos=%s, "
                        "registros_persistidos=%s, registros_ignorados=%s, periodo_referencia=%s WHERE id=%s",
                        (len(linhas), len(unicas), len(linhas) - len(unicas), (periodo or "")[:20], execucao))
            cur.execute("UPDATE fontes_dados SET status='ATIVA', ultima_sincronizacao=now(), ultima_mensagem_erro=NULL, "
                        "registros_processados=(SELECT count(*) FROM fonte_registros WHERE fonte=%s), atualizado_em=now() "
                        "WHERE id=%s", (codigo, fonte_id))
        conexao.commit()
        return dict(fonte=codigo, status="CONCLUIDA", registros=len(unicas), execucao=execucao)
    except Exception as e:
        conexao.rollback()
        mensagem = f"{type(e).__name__}: {str(e)[:300]}"
        with conexao.cursor() as cur:
            cur.execute("UPDATE sincronizacoes_fonte SET status='FALHA', finalizado_em=now(), mensagem_erro=%s WHERE id=%s",
                        (mensagem[:1000], execucao))
            cur.execute("UPDATE fontes_dados SET status='COM_FALHA', ultima_mensagem_erro=%s, atualizado_em=now() WHERE id=%s",
                        (mensagem[:1000], fonte_id))
        conexao.commit()
        return dict(fonte=codigo, status="FALHA", erro=mensagem, execucao=execucao)


def reafirmar(conexao, situacao_registros=None):
    """Volta a marcar como ATIVA as fontes coletadas aqui (o backend as zera ao reiniciar)
    e reflete no catálogo as listas que o serviço de inteligência importa."""
    with conexao.cursor() as cur:
        cur.execute("UPDATE fontes_dados f SET status='ATIVA' WHERE f.codigo = ANY(%s) AND f.status='PENDENTE' "
                    "AND EXISTS (SELECT 1 FROM sincronizacoes_fonte s WHERE s.fonte_id=f.id AND s.disparo='INTELLIGENCE' "
                    "AND s.status='CONCLUIDA')", (list(COLETORES) + list(COM_CHAVE) + list(_pesados()),))
        if os.getenv("INTELLIGENCE_COLETA_RFB_ESTABELECIMENTOS") != "1":
            cur.execute("UPDATE fontes_dados SET ultima_mensagem_erro=%s WHERE codigo='rfb-estabelecimentos' AND status='PENDENTE'",
                        ("Recorte desligado: são 5,5 GB por mês. Ligue com INTELLIGENCE_COLETA_RFB_ESTABELECIMENTOS=1 no .env.",))
        for codigo, (var, _) in COM_CHAVE.items():
            if not os.getenv(var):
                cur.execute("UPDATE fontes_dados SET ultima_mensagem_erro=%s WHERE codigo=%s AND status='PENDENTE'",
                            (f"Aguardando chave de API: defina {var} no .env ({COMO_OBTER[var]}).", codigo))
        for codigo, base in COBERTAS.items():
            info = (situacao_registros or {}).get(base)
            if not info or not info.get("registros"):
                continue
            quando = datetime.fromtimestamp(info["verificadoEm"], timezone.utc) if info.get("verificadoEm") else None
            cur.execute("UPDATE fontes_dados SET status='ATIVA', registros_processados=%s, ultima_sincronizacao=%s, "
                        "ultima_mensagem_erro=NULL WHERE codigo=%s", (info["registros"], quando, codigo))
    conexao.commit()


def _situacao_registros():
    try:
        from public_queries import registros_abertos
        reg = registros_abertos()
        try:
            return {s["base"]: s for s in reg.situacao()}
        finally:
            reg.close()
    except Exception:
        return {}


def coletar_tudo(conexao, apenas=None):
    """Roda os coletores (com trava entre processos). Devolve a lista de resumos."""
    with conexao.cursor() as cur:
        cur.execute("SELECT pg_try_advisory_lock(%s)", (TRAVA,))
        if not cur.fetchone()[0]:
            return []
    try:
        resultados = []
        import coletores_arquivos as ca
        prontos = disponiveis(lambda: ca.cnpjs_alvo(conexao, ca.cnpjs_das_investigacoes()))
        for codigo in (apenas or vencidas(conexao, list(prontos))):
            resultados.append(executar(codigo, conexao, prontos[codigo]))
            log.info("Coleta %s: %s", codigo, resultados[-1])
        reafirmar(conexao, _situacao_registros())
        return resultados
    finally:
        with conexao.cursor() as cur:
            cur.execute("SELECT pg_advisory_unlock(%s)", (TRAVA,))
        conexao.commit()


_iniciado = threading.Lock()
_rodando = False


def iniciar():
    """Worker de coleta: uma vez por dia; a cada 15 min reafirma o status no catálogo."""
    global _rodando
    if os.getenv("INTELLIGENCE_COLETA_AUTOMATICA", "0") != "1" or not os.getenv("INTELLIGENCE_PG_DSN_COLETA"):
        return
    with _iniciado:
        if _rodando:
            return
        _rodando = True

    def laco():
        time.sleep(30)
        while True:
            try:
                conexao = conectar()
                try:
                    coletar_tudo(conexao)  # só as vencidas; também reafirma o status do catálogo
                finally:
                    conexao.close()
            except Exception:
                log.exception("Falha no worker de coleta")
            time.sleep(REAFIRMAR)

    threading.Thread(target=laco, name="coletores-plataforma", daemon=True).start()


if __name__ == "__main__":
    import sys
    logging.basicConfig(level=logging.INFO)
    c = conectar()
    if c is None:
        sys.exit("Defina INTELLIGENCE_PG_DSN_COLETA")
    try:
        print(json.dumps(coletar_tudo(c, sys.argv[1:] or None), ensure_ascii=False, indent=1))
    finally:
        c.close()
