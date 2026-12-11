"""Fase 3: recortes de arquivos públicos grandes (Receita Federal, TSE, IBAMA).

Esses arquivos têm de centenas de MB a vários GB. Em vez de importar tudo, cada coletor baixa o
arquivo em fluxo para um arquivo temporário, percorre o CSV linha a linha e guarda só o que
interessa às investigações:

- Receita Federal (sócios, empresas, Simples, estabelecimentos): as linhas dos CNPJs-alvo, isto é,
  os fornecedores que aparecem nas fontes da plataforma e nas investigações;
- TSE 2024: candidatos eleitos, o resumo dos bens deles e as despesas de campanha pagas a
  fornecedores que também são CNPJs-alvo (o mesmo fornecedor na campanha e no contrato);
- IBAMA: autos de infração lavrados contra CNPJs-alvo.

A procedência fica em cada registro: o arquivo de origem e o SHA-256 dele. Em `fonte_respostas`
vai o recorte (as linhas guardadas), não o arquivo inteiro.
"""
import csv
import hashlib
import io
import os
import re
import tempfile
import zipfile
from collections import defaultdict
from datetime import date

import requests

UA = {"User-Agent": "VigiaSUS/1.0 (coleta de dados abertos)"}
RFB_DAV = "https://arquivos.receitafederal.gov.br/public.php/dav/files/YggdBLfdninEJX9/"
TSE = "https://cdn.tse.jus.br/estatistica/sead/odsele/"
IBAMA = "https://dadosabertos.ibama.gov.br/dados/SIFISC/auto_infracao/auto_infracao/auto_infracao_csv.zip"
LIMITE_ARQUIVO = int(os.getenv("INTELLIGENCE_COLETA_MAX_BYTES", str(2_500_000_000)))
LIMITE_LINHAS = 60_000

COLUNAS_RFB = {
    "Socios": ["cnpjBasico", "identificadorSocio", "nomeSocio", "documentoSocio", "qualificacaoSocio", "dataEntrada",
               "pais", "cpfRepresentante", "nomeRepresentante", "qualificacaoRepresentante", "faixaEtaria"],
    "Empresas": ["cnpjBasico", "razaoSocial", "naturezaJuridica", "qualificacaoResponsavel", "capitalSocial", "porte",
                 "enteFederativo"],
    "Simples": ["cnpjBasico", "opcaoSimples", "dataOpcaoSimples", "dataExclusaoSimples", "opcaoMei", "dataOpcaoMei",
                "dataExclusaoMei"],
    "Estabelecimentos": ["cnpjBasico", "cnpjOrdem", "cnpjDv", "matrizFilial", "nomeFantasia", "situacaoCadastral",
                         "dataSituacao", "motivoSituacao", "cidadeExterior", "pais", "dataInicioAtividade",
                         "cnaePrincipal", "cnaeSecundaria", "tipoLogradouro", "logradouro", "numero", "complemento",
                         "bairro", "cep", "uf", "municipio", "ddd1", "telefone1", "ddd2", "telefone2", "dddFax", "fax",
                         "email", "situacaoEspecial", "dataSituacaoEspecial"],
}
# Contato de empresas não interessa à análise e não precisa ficar exposto.
OMITIR = {"ddd1", "telefone1", "ddd2", "telefone2", "dddFax", "fax", "email"}


def cnpj_valido(d):
    if not re.fullmatch(r"\d{14}", d) or d == d[0] * 14:
        return False

    def dv(base, pesos):
        s = sum(int(a) * b for a, b in zip(base, pesos)) % 11
        return "0" if s < 2 else str(11 - s)
    return d[12] == dv(d[:12], [5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2]) and d[13] == dv(d[:13], [6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2])


def cnpjs_alvo(conexao, extras=()):
    """CNPJs válidos que aparecem nas fontes da plataforma (exceto os próprios recortes) e nas investigações."""
    with conexao.cursor() as cur:
        cur.execute(r"""SELECT DISTINCT regexp_replace(m[1], '\D', '', 'g')
                        FROM fonte_registros r,
                             regexp_matches(r.dados::text, '(\d{2}\.?\d{3}\.?\d{3}/?\d{4}-?\d{2})', 'g') AS m
                        WHERE r.fonte NOT LIKE 'rfb-%%' AND r.fonte NOT LIKE 'tse-%%' AND r.fonte <> 'ibama-autos'""")
        achados = {row[0] for row in cur.fetchall()}
    achados |= {re.sub(r"\D", "", c) for c in extras}
    return {c for c in achados if cnpj_valido(c)}


def cnpjs_das_investigacoes():
    """CNPJs dos registros das investigações do serviço de inteligência (fornecedores e órgãos)."""
    try:
        from storage import Store
        store = Store(os.environ["INTELLIGENCE_DB"], os.environ["INTELLIGENCE_KEY"])
    except Exception:
        return set()
    try:
        saida = set()
        for (caso,) in store.db.execute("SELECT id FROM cases").fetchall():
            for r in store.version(caso).get("registros", []):
                for k in ("fornecedor", "cnpj", "orgao", "beneficiario"):
                    v = re.sub(r"\D", "", str(r.get(k) or ""))
                    if len(v) == 14:
                        saida.add(v)
        return saida
    except Exception:
        return set()
    finally:
        store.close()


TENTATIVAS = 4


def baixar(url, destino, metodo="GET"):
    """Download em fluxo, com limite de tamanho. Se a conexão cair, retoma do ponto em que parou
    (cabeçalho Range) até TENTATIVAS vezes; se a origem não aceitar Range, recomeça do zero.
    Devolve o SHA-256 do arquivo completo."""
    import time
    total = 0
    for tentativa in range(1, TENTATIVAS + 1):
        cabecalhos = dict(UA, Range=f"bytes={total}-") if total else UA
        try:
            with requests.request(metodo, url, headers=cabecalhos, stream=True, timeout=(15, 300)) as r:
                r.raise_for_status()
                if total and r.status_code != 206:  # origem ignorou o Range: recomeça
                    destino.seek(0)
                    destino.truncate()
                    total = 0
                for pedaco in r.iter_content(1 << 20):
                    destino.write(pedaco)
                    total += len(pedaco)
                    if total > LIMITE_ARQUIVO:
                        raise RuntimeError(f"Arquivo acima do limite de {LIMITE_ARQUIVO // 1_000_000} MB")
            break
        except (requests.ConnectionError, requests.Timeout, requests.exceptions.ChunkedEncodingError):
            if tentativa == TENTATIVAS:
                raise
            time.sleep(min(60, 10 * tentativa))
    destino.flush()
    destino.seek(0)
    digest = hashlib.sha256()
    for bloco in iter(lambda: destino.read(1 << 20), b""):
        digest.update(bloco)
    destino.seek(0)
    return digest.hexdigest()


def _linhas_csv(arquivo_zip, membro, encoding="latin-1", delimitador=";"):
    with zipfile.ZipFile(arquivo_zip) as z:
        with z.open(membro) as bruto:
            yield from csv.reader(io.TextIOWrapper(bruto, encoding=encoding, newline=""), delimiter=delimitador)


def _membros(arquivo_zip, padrao):
    with zipfile.ZipFile(arquivo_zip) as z:
        return [i.filename for i in z.infolist() if re.search(padrao, i.filename, re.I) and not i.is_dir()]


def competencia_rfb():
    r = requests.request("PROPFIND", RFB_DAV, headers=dict(UA, Depth="1"), timeout=60)
    r.raise_for_status()
    meses = sorted(set(re.findall(r"/YggdBLfdninEJX9/(\d{4}-\d{2})/", r.text)))
    if not meses:
        raise RuntimeError("Nenhuma competência publicada pela Receita")
    return meses[-1]


def recorte_rfb(familia, alvos, partes=10):
    """Linhas de um arquivo da RFB (Socios, Empresas, Simples, Estabelecimentos) para os CNPJs-alvo."""
    bases = {c[:8] for c in alvos}
    mes = competencia_rfb()
    colunas = COLUNAS_RFB[familia]
    linhas, chaves, recorte, origens = [], [], [], []
    nomes = [f"{familia}.zip"] if familia == "Simples" else [f"{familia}{i}.zip" for i in range(partes)]
    for nome in nomes:
        url = f"{RFB_DAV}{mes}/{nome}"
        with tempfile.TemporaryFile() as tmp:
            sha = baixar(url, tmp)
            origens.append(f"{nome} sha256={sha}")
            for membro in _membros(tmp, r".*"):
                for n, campos in enumerate(_linhas_csv(tmp, membro)):
                    if not campos or campos[0] not in bases:
                        continue
                    dados = {k: v.strip() for k, v in zip(colunas, campos) if k not in OMITIR and v.strip()}
                    if familia == "Estabelecimentos":
                        dados["cnpj"] = dados["cnpjBasico"] + campos[1] + campos[2]
                    dados.update(arquivoOrigem=f"{mes}/{nome}", sha256Arquivo=sha)
                    linhas.append(dados)
                    chaves.append(_chave_rfb(familia, campos, n))
                    recorte.append(";".join(campos))
                    if len(linhas) >= LIMITE_LINHAS:
                        break
        if len(linhas) >= LIMITE_LINHAS:
            break
    origem = f"{RFB_DAV}{mes}/ ({', '.join(origens)})"
    return origem, "\n".join(recorte).encode("utf-8"), linhas, chaves, mes[:4]


def _chave_rfb(familia, campos, n):
    if familia == "Estabelecimentos":
        return campos[0] + campos[1] + campos[2]
    if familia == "Socios":
        return hashlib.sha256(";".join(campos[:6]).encode()).hexdigest()
    return campos[0]


# ─── TSE 2024 ───────────────────────────────────────────────────────────────

def _tse_zip(caminho, tmp):
    return baixar(TSE + caminho, tmp)


def _dict_csv(tmp, membro):
    linhas = _linhas_csv(tmp, membro)
    cab = next(linhas)
    for campos in linhas:
        yield dict(zip(cab, campos))


def tse_eleitos(ano=2024):
    """Candidatos eleitos em 2024 (prefeitos, vices e vereadores): nome, cargo, partido e município."""
    linhas, chaves, recorte = [], [], []
    with tempfile.TemporaryFile() as tmp:
        sha = _tse_zip(f"consulta_cand/consulta_cand_{ano}.zip", tmp)
        membro = next(m for m in _membros(tmp, rf"_{ano}_BRASIL\.csv$"))
        for d in _dict_csv(tmp, membro):
            if "ELEITO" not in d.get("DS_SIT_TOT_TURNO", "") or d.get("DS_SIT_TOT_TURNO", "").startswith("NÃO"):
                continue
            linhas.append({k: d.get(k) for k in ("ANO_ELEICAO", "SG_UF", "SG_UE", "NM_UE", "DS_CARGO", "SQ_CANDIDATO",
                                                 "NM_CANDIDATO", "NM_URNA_CANDIDATO", "SG_PARTIDO", "DS_SIT_TOT_TURNO",
                                                 "DS_OCUPACAO")} | {"arquivoOrigem": membro, "sha256Arquivo": sha})
            chaves.append(d["SQ_CANDIDATO"])
            recorte.append(d["SQ_CANDIDATO"])
    return TSE + f"consulta_cand/consulta_cand_{ano}.zip", "\n".join(recorte).encode(), linhas, chaves, str(ano)


def tse_bens(ano=2024):
    """Resumo dos bens declarados pelos eleitos: total, quantidade e os maiores itens."""
    _, _, eleitos, _, _ = tse_eleitos(ano)
    por_sq = {e["SQ_CANDIDATO"]: e for e in eleitos}
    soma, itens = defaultdict(float), defaultdict(list)
    with tempfile.TemporaryFile() as tmp:
        sha = _tse_zip(f"bem_candidato/bem_candidato_{ano}.zip", tmp)
        membro = next(m for m in _membros(tmp, rf"_{ano}_BRASIL\.csv$"))
        for d in _dict_csv(tmp, membro):
            sq = d.get("SQ_CANDIDATO")
            if sq not in por_sq:
                continue
            try:
                valor = float(d.get("VR_BEM_CANDIDATO", "0").replace(".", "").replace(",", "."))
            except ValueError:
                valor = 0.0
            soma[sq] += valor
            itens[sq].append((valor, d.get("DS_TIPO_BEM_CANDIDATO"), (d.get("DS_BEM_CANDIDATO") or "")[:120]))
    linhas, chaves = [], []
    for sq, total in soma.items():
        e = por_sq[sq]
        maiores = sorted(itens[sq], reverse=True)[:5]
        linhas.append({"SQ_CANDIDATO": sq, "NM_CANDIDATO": e["NM_CANDIDATO"], "DS_CARGO": e["DS_CARGO"],
                       "NM_UE": e["NM_UE"], "SG_UF": e["SG_UF"], "SG_PARTIDO": e["SG_PARTIDO"],
                       "valorTotalBens": f"{total:.2f}", "quantidadeBens": len(itens[sq]),
                       "maioresBens": [dict(valor=f"{v:.2f}", tipo=t, descricao=x) for v, t, x in maiores],
                       "arquivoOrigem": membro, "sha256Arquivo": sha})
        chaves.append(sq)
    return TSE + f"bem_candidato/bem_candidato_{ano}.zip", "\n".join(chaves).encode(), linhas, chaves, str(ano)


def tse_despesas(alvos, ano=2024):
    """Despesas de campanha contratadas com fornecedores que também são CNPJs-alvo."""
    linhas, chaves, recorte = [], [], []
    caminho = f"prestacao_contas/prestacao_de_contas_eleitorais_candidatos_{ano}.zip"
    with tempfile.TemporaryFile() as tmp:
        sha = _tse_zip(caminho, tmp)
        membro = next(m for m in _membros(tmp, rf"despesas_contratadas_candidatos_{ano}_BRASIL\.csv$"))
        for d in _dict_csv(tmp, membro):
            fornecedor = re.sub(r"\D", "", d.get("NR_CPF_CNPJ_FORNECEDOR", ""))
            if fornecedor not in alvos:
                continue
            linhas.append({k: d.get(k) for k in ("ANO_ELEICAO", "SG_UF", "NM_UE", "DS_CARGO", "SQ_CANDIDATO",
                                                 "NM_CANDIDATO", "SG_PARTIDO", "NR_CPF_CNPJ_FORNECEDOR",
                                                 "NM_FORNECEDOR", "DS_ORIGEM_DESPESA", "DS_DESPESA", "DT_DESPESA",
                                                 "VR_DESPESA_CONTRATADA")}
                          | {"cnpjFornecedor": fornecedor, "arquivoOrigem": membro, "sha256Arquivo": sha})
            chaves.append(hashlib.sha256("|".join(str(v) for v in d.values()).encode()).hexdigest())
            recorte.append(fornecedor)
            if len(linhas) >= LIMITE_LINHAS:
                break
    return TSE + caminho, "\n".join(recorte).encode(), linhas, chaves, str(ano)


def ibama_autos(alvos):
    """Autos de infração do IBAMA lavrados contra CNPJs-alvo."""
    linhas, chaves, recorte = [], [], []
    with tempfile.TemporaryFile() as tmp:
        sha = baixar(IBAMA, tmp)
        for membro in _membros(tmp, r"\.csv$"):
            for d in _dict_csv(tmp, membro):
                doc = re.sub(r"\D", "", d.get("CPF_CNPJ_INFRATOR", ""))
                if doc not in alvos:
                    continue
                campos = ("SEQ_AUTO_INFRACAO", "NUM_AUTO_INFRACAO", "DAT_HORA_AUTO_INFRACAO", "NOME_INFRATOR",
                          "CPF_CNPJ_INFRATOR", "VAL_AUTO_INFRACAO", "DES_AUTO_INFRACAO", "DES_INFRACAO", "MUNICIPIO",
                          "UF", "DES_STATUS_FORMULARIO", "TIPO_AUTO", "GRAVIDADE_INFRACAO")
                linhas.append({k: d.get(k) for k in campos if k in d}
                              | {"cnpjInfrator": doc, "arquivoOrigem": membro, "sha256Arquivo": sha})
                chaves.append(d.get("SEQ_AUTO_INFRACAO") or d.get("NUM_AUTO_INFRACAO")
                              or hashlib.sha256(str(d).encode()).hexdigest())
                recorte.append(doc)
    return IBAMA, "\n".join(recorte).encode(), linhas, chaves, str(date.today().year)
