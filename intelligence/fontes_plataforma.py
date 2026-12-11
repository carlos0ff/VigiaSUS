"""Registros já coletados pelas fontes da plataforma (backend, /app/fontes), cruzados por CNPJ.

O backend guarda o que cada fonte coletou em `fonte_registros` (JSON por registro) e a resposta
original em `fonte_respostas` (origem e SHA-256). Este módulo procura nesses registros os CNPJs
das empresas de uma investigação e devolve cada ocorrência com a procedência, para os agentes
verem, por exemplo, o mesmo fornecedor contratado por outras prefeituras.

Acesso só de leitura: a sessão é aberta com `default_transaction_read_only` e tempo limite.
Sem `INTELLIGENCE_PG_DSN`, a consulta não acontece e o dossiê registra a lacuna.
"""
import json
import os
import re
from datetime import date

LIMITE_REGISTROS = 1500
LIMITE_CNPJS = 150

CHAVES_VALOR = ("valorGlobal", "valorInicial", "VALCON", "VALOR", "valor", "valorTotal", "VALORTOTAL", "VLR", "VALORHOMOLOGADO")
CHAVES_DATA = ("dataAssinatura", "DTASSI", "dataPublicacaoPncp", "DATAE", "DTPUBL", "data", "dataInicio", "VIGENI")
CHAVES_OBJETO = ("objetoContrato", "OBJETO", "DISCR", "objeto", "descricao", "OBJ")
CHAVES_ENTE = ("ENTIDADE", "NOMEENTIDADE", "orgao", "ORGAO")


def formatar_cnpj(d):
    return f"{d[:2]}.{d[2:5]}.{d[5:8]}/{d[8:12]}-{d[12:]}"


def _plano(d, prefixo=""):
    """Achata JSON aninhado em pares chave -> valor (ex.: unidadeOrgao.municipioNome)."""
    saida = {}
    for k, v in (d or {}).items():
        if isinstance(v, dict):
            saida.update(_plano(v, prefixo + k + "."))
        elif not isinstance(v, list):
            saida[prefixo + k] = v
    return saida


def _valor(campos):
    for k in CHAVES_VALOR:
        v = campos.get(k)
        if v in (None, ""):
            continue
        texto = str(v).strip()
        if "," in texto:
            texto = texto.replace(".", "").replace(",", ".")
        try:
            numero = float(texto)
        except ValueError:
            continue
        if 0 < numero < 1e12:
            return f"{numero:.2f}"
    return None


def _data(campos):
    for k in CHAVES_DATA:
        v = str(campos.get(k) or "").strip()
        m = re.match(r"(\d{4})-(\d{2})-(\d{2})", v) or re.match(r"(\d{2})/(\d{2})/(\d{4})", v)
        if not m:
            continue
        a, b, c = m.groups()
        ano, mes, dia = (a, b, c) if len(a) == 4 else (c, b, a)
        try:
            return date(int(ano), int(mes), int(dia)).isoformat()
        except ValueError:
            continue
    return None


def _primeiro(campos, chaves):
    for k in chaves:
        if str(campos.get(k) or "").strip():
            return str(campos[k]).strip()
    return None


def resumir(dados):
    """Campos comuns às fontes (valor, data, objeto, ente) a partir de JSONs de formatos diferentes."""
    campos = _plano(dados)
    ente = (_primeiro(campos, CHAVES_ENTE) or campos.get("unidadeOrgao.municipioNome")
            or campos.get("orgaoEntidade.razaoSocial"))
    uf = campos.get("unidadeOrgao.ufSigla") or campos.get("UF")
    return dict(valor=_valor(campos), data=_data(campos), objeto=(_primeiro(campos, CHAVES_OBJETO) or "")[:300],
                ente=(str(ente)[:120] if ente else None), uf=uf,
                modalidade=_primeiro(campos, ("MODALI", "LICIT", "modalidadeNome", "tipoContrato.nome")))


def conectar():
    dsn = os.getenv("INTELLIGENCE_PG_DSN")
    if not dsn:
        return None
    import psycopg
    return psycopg.connect(dsn, connect_timeout=5,
                           options="-c default_transaction_read_only=on -c statement_timeout=30000")


def consultar(cnpjs, conexao=None):
    """Ocorrências dos CNPJs nos registros coletados.

    Devolve dict(ocorrencias=[...], fontesComDados=n, erro=None). Cada ocorrência tem o CNPJ,
    a fonte (código, nome, categoria, órgão), o resumo do registro e a procedência.
    """
    cnpjs = sorted({c for c in cnpjs if re.fullmatch(r"\d{14}", str(c))})[:LIMITE_CNPJS]
    fechar = conexao is None
    try:
        conexao = conexao or conectar()
    except Exception as e:  # banco fora do ar não derruba a análise
        return dict(ocorrencias=[], fontesComDados=0, erro=f"Banco das fontes indisponível: {str(e)[:160]}")
    if conexao is None:
        return dict(ocorrencias=[], fontesComDados=0, erro="Fontes da plataforma não configuradas (INTELLIGENCE_PG_DSN)")
    try:
        cur = conexao.cursor()
        cur.execute("SELECT count(DISTINCT fonte) FROM fonte_registros")
        com_dados = cur.fetchone()[0]
        if not cnpjs:
            return dict(ocorrencias=[], fontesComDados=com_dados, erro=None)
        # Recortes da Receita (sócios, empresas, Simples) trazem só a raiz do CNPJ, num campo próprio.
        padroes = ([f"%{c}%" for c in cnpjs] + [f"%{formatar_cnpj(c)}%" for c in cnpjs]
                   + [f'%"cnpjBasico": "{c[:8]}"%' for c in cnpjs])
        cur.execute(
            "SELECT r.fonte, r.chave, r.dados::text, s.origem, s.sha256, s.coletado_em, f.nome, f.orgao, f.categoria "
            "FROM fonte_registros r JOIN fonte_respostas s ON s.execucao_id = r.execucao_id "
            "LEFT JOIN fontes_dados f ON f.codigo = r.fonte "
            "WHERE r.dados::text LIKE ANY(%s) LIMIT %s", (padroes, LIMITE_REGISTROS))
        ocorrencias = []
        for fonte, chave, texto, origem, sha, coletado, nome, orgao, categoria in cur.fetchall():
            achados = [c for c in cnpjs if c in texto or formatar_cnpj(c) in texto
                       or f'"cnpjBasico": "{c[:8]}"' in texto]
            try:
                dados = json.loads(texto)
            except ValueError:
                continue
            for c in achados:
                ocorrencias.append(dict(cnpj=c, fonte=fonte, chave=chave, nomeFonte=nome or fonte, orgaoFonte=orgao,
                                        categoria=categoria, origem=origem, sha256=sha,
                                        coletadoEm=int(coletado.timestamp()) if coletado else None, **resumir(dados)))
        return dict(ocorrencias=ocorrencias, fontesComDados=com_dados, erro=None,
                    truncado=len(ocorrencias) >= LIMITE_REGISTROS)
    except Exception as e:
        return dict(ocorrencias=[], fontesComDados=0, erro=f"Falha ao consultar as fontes: {str(e)[:160]}")
    finally:
        if fechar and conexao is not None:
            conexao.close()
