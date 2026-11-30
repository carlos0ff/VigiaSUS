"""Camadas de fiscalização do mapa, por município e por UF.

Três camadas, calculadas a partir de dados já coletados pelo serviço:

- contratos: contratos publicados no PNCP por 10 mil habitantes (o número, não o
  valor: valores declarados no PNCP têm erros de digitação de várias ordens de grandeza);
- sancoes: fornecedores contratados com sanção do CEIS ou do CNEP vigente na data
  da assinatura do contrato (comparação por CNPJ completo);
- fornecedores: fornecedores distintos contratados pelos órgãos do município.

O cálculo varre os contratos inteiros (dezenas de segundos), então roda em segundo
plano e fica guardado na tabela de controle da base nacional, com a versão dos
dados. Enquanto não há resultado, a rota responde "calculando".
"""
import logging
import os
import sqlite3
import threading
import time

import nacional
import registros

log = logging.getLogger(__name__)

CHAVE = "camadas-fiscalizacao"
RECALCULO_MINIMO = 3600
CALCULO_MAXIMO = 1800
_trava = threading.Lock()
_calculando = set()

CAMADAS = {
    "contratos": dict(
        nome="Contratos e licitações", unidade="Contratos", unidadeCor="Contratos por 10 mil habitantes", usaTaxa=True,
        leitura="Mais claro = mais contratos publicados no PNCP pelos órgãos do município, por 10 mil habitantes.",
        fonte="PNCP", orgao="Ministério da Gestão"),
    "sancoes": dict(
        nome="Empresas sancionadas (CEIS/CNEP)", unidade="Fornecedores", unidadeCor="Fornecedores", usaTaxa=False,
        leitura="Mais claro = mais fornecedores com sanção do CEIS ou do CNEP vigente na data do contrato. "
                "É um indício para análise, não uma irregularidade comprovada.",
        fonte="CEIS / CNEP × PNCP", orgao="CGU"),
    "fornecedores": dict(
        nome="Fornecedores e empresas", unidade="Fornecedores", unidadeCor="Fornecedores", usaTaxa=False,
        leitura="Mais claro = mais fornecedores distintos contratados pelos órgãos do município (PNCP). "
                "Quadro societário da Receita ainda não importado.",
        fonte="PNCP", orgao="Ministério da Gestão"),
}


def _sancionadas(caminho_registros):
    """CNPJ → [(início, fim)] das sanções CEIS/CNEP de pessoa jurídica. O CNPJ é público na base."""
    if not os.path.exists(caminho_registros):
        return {}, None
    db = sqlite3.connect(f"file:{caminho_registros}?mode=ro", uri=True, timeout=30)
    try:
        periodos = {}
        for doc, inicio, fim in db.execute(
                "SELECT doc_exibicao, inicio, fim FROM sancoes WHERE tipo_pessoa='J' AND base IN ('ceis','cnep')"):
            d = registros.so_digitos(doc)
            if len(d) == 14:
                periodos.setdefault(d, []).append((inicio, fim))
        versao = db.execute("SELECT MAX(id) FROM importacoes WHERE base IN ('ceis','cnep')").fetchone()[0]
        return periodos, versao
    finally:
        db.close()


def _vigente_em(periodos, dia):
    return any((not ini or ini <= dia) and (not fim or dia <= fim) for ini, fim in periodos)


def calcular(base, caminho_registros=None):
    """Valores das três camadas por município e por UF."""
    caminho_registros = caminho_registros or registros.caminho_padrao()
    pop = {c: (uf, p) for c, uf, p in base.db.execute("SELECT codigo, uf, populacao FROM municipios")}
    mun = {k: {} for k in CAMADAS}
    ufs = {k: {} for k in CAMADAS}

    valor_mun, valor_uf = {}, {}
    for ibge, uf, n, forn in base.db.execute(
            "SELECT ibge, uf, COUNT(*), COUNT(DISTINCT fornecedor_ni) FROM contratos "
            "WHERE ibge IS NOT NULL GROUP BY ibge"):
        valor_mun[ibge] = n
        mun["fornecedores"][ibge] = forn
        uf = pop.get(ibge, (uf, None))[0]
        if uf in nacional.UFS:
            valor_uf[uf] = valor_uf.get(uf, 0) + n
    for uf, forn in base.db.execute(
            "SELECT uf, COUNT(DISTINCT fornecedor_ni) FROM contratos WHERE uf IS NOT NULL AND ibge IS NOT NULL GROUP BY uf"):
        if uf in nacional.UFS:
            ufs["fornecedores"][uf] = forn

    sancionadas, versao_sancoes = _sancionadas(caminho_registros)
    if sancionadas:
        base.db.execute("CREATE TEMP TABLE IF NOT EXISTS sancionadas(cnpj TEXT PRIMARY KEY)")
        base.db.execute("DELETE FROM temp.sancionadas")
        base.db.executemany("INSERT INTO temp.sancionadas VALUES(?)", [(c,) for c in sancionadas])
        por_mun, por_uf = {}, {}
        for ibge, uf, ni, assinatura, dia in base.db.execute(
                "SELECT c.ibge, c.uf, c.fornecedor_ni, c.assinatura, c.dia FROM contratos c "
                "JOIN temp.sancionadas s ON s.cnpj = c.fornecedor_ni WHERE c.ibge IS NOT NULL"):
            if _vigente_em(sancionadas[ni], (assinatura or dia or "")[:10]):
                por_mun.setdefault(ibge, set()).add(ni)
                if uf in nacional.UFS:
                    por_uf.setdefault(uf, set()).add(ni)
        base.db.execute("DROP TABLE IF EXISTS temp.sancionadas")
        mun["sancoes"] = {k: len(v) for k, v in por_mun.items()}
        ufs["sancoes"] = {k: len(v) for k, v in por_uf.items()}

    def ponto(valor, populacao, taxa):
        t = round(valor * 10000 / populacao, 2) if taxa and populacao else None
        return dict(valor=round(valor, 2), taxa=t, populacao=populacao)

    pop_uf = {}
    for uf, p in pop.values():
        if uf and p:
            pop_uf[uf] = pop_uf.get(uf, 0) + p
    saida = {}
    for codigo, meta in CAMADAS.items():
        valores_mun = valor_mun if codigo == "contratos" else mun[codigo]
        valores_uf = valor_uf if codigo == "contratos" else ufs[codigo]
        saida[codigo] = dict(
            municipios={str(k): ponto(v, pop.get(k, (None, None))[1], meta["usaTaxa"]) for k, v in valores_mun.items()},
            ufs={k: ponto(v, pop_uf.get(k), meta["usaTaxa"]) for k, v in valores_uf.items()},
        )
    dias = base.db.execute("SELECT MIN(dia), MAX(dia) FROM dias WHERE situacao='ok'").fetchone()
    return dict(camadas=saida, periodo=list(dias) if dias else None, versaoSancoes=versao_sancoes)


def _versao(base):
    try:
        sancoes = os.path.getmtime(registros.caminho_padrao())
    except OSError:
        sancoes = 0
    return f"{nacional._versao_dados(base)}:{int(sancoes) // 86400}"


def _periodo_texto(periodo):
    if not periodo or not periodo[0]:
        return None
    ini, fim = periodo
    return f"{ini[8:10]}/{ini[5:7]}/{ini[:4]} a {fim[8:10]}/{fim[5:7]}/{fim[:4]}"


def _calcular_em_segundo_plano(caminho, versao):
    try:
        base = nacional.Base(caminho)
        try:
            dados = calcular(base)
            base.set(CHAVE, dict(versao=versao, calculadoEm=int(time.time()), dados=dados))
        finally:
            base.close()
    except Exception:
        log.exception("Falha ao calcular as camadas de fiscalização")
    finally:
        try:
            base = nacional.Base(caminho)
            try:
                base.db.execute("DELETE FROM controle WHERE chave=?", (CHAVE + ":calculando",))
            finally:
                base.close()
        except Exception:
            log.exception("Falha ao liberar o cálculo das camadas")
        with _trava:
            _calculando.discard(CHAVE)


def _guardado(base):
    """O resultado guardado (mesmo desatualizado) e, se preciso, dispara o recálculo."""
    versao = _versao(base)
    guardado = base.get(CHAVE)
    agora = int(time.time())
    atual = bool(guardado and guardado.get("versao") == versao)
    recente = bool(guardado and agora - guardado.get("calculadoEm", 0) < RECALCULO_MINIMO)
    if not atual and not recente:
        marca = base.get(CHAVE + ":calculando")
        with _trava:
            iniciar = CHAVE not in _calculando and not (marca and agora - marca.get("desde", 0) < CALCULO_MAXIMO)
            if iniciar:
                _calculando.add(CHAVE)
        if iniciar:
            base.set(CHAVE + ":calculando", dict(desde=agora))
            caminho = base.db.execute("PRAGMA database_list").fetchone()[2] or None
            threading.Thread(target=_calcular_em_segundo_plano, args=(caminho, versao),
                             name="camadas-fiscalizacao", daemon=True).start()
    return guardado, atual


def _meta(codigo, guardado, atual):
    meta = CAMADAS[codigo]
    dados = (guardado or {}).get("dados") or {}
    valores = (dados.get("camadas") or {}).get(codigo) or {}
    pronto = guardado is not None
    return dict(
        codigo=codigo, nome=meta["nome"], categoria="Fiscalização", disponivel=pronto,
        motivo=None if pronto else "Calculando a partir dos contratos coletados; tente de novo em alguns minutos.",
        statusFonte=("Ativa" if atual else "Atualizando") if pronto else "Calculando",
        unidade=meta["unidade"], unidadeCor=meta["unidadeCor"], usaTaxa=meta["usaTaxa"], leitura=meta["leitura"],
        fonte=meta["fonte"], orgao=meta["orgao"], periodo=_periodo_texto(dados.get("periodo")), preliminar=not atual,
        ultimaAtualizacao=(time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(guardado["calculadoEm"]))
                           if pronto else None),
        municipiosComDado=len(valores.get("municipios") or {}),
    )


def camadas(base):
    guardado, atual = _guardado(base)
    return [_meta(c, guardado, atual) for c in CAMADAS]


def dados_camada(base, codigo):
    if codigo not in CAMADAS:
        raise KeyError("Camada de fiscalização inexistente")
    guardado, atual = _guardado(base)
    valores = (((guardado or {}).get("dados") or {}).get("camadas") or {}).get(codigo) or {}
    return dict(camada=_meta(codigo, guardado, atual), municipios=valores.get("municipios") or {},
                ufs=valores.get("ufs") or {})


def municipio(base, ibge):
    """Os três valores de um município, para o painel lateral do mapa."""
    guardado, atual = _guardado(base)
    camadas_ = ((guardado or {}).get("dados") or {}).get("camadas") or {}
    itens = []
    for codigo in CAMADAS:
        meta = _meta(codigo, guardado, atual)
        p = (camadas_.get(codigo) or {}).get("municipios", {}).get(str(ibge))
        itens.append(dict(codigo=codigo, nome=meta["nome"], disponivel=meta["disponivel"], valor=p["valor"] if p else 0,
                          taxa=p["taxa"] if p else None, unidade=meta["unidade"], fonte=meta["fonte"],
                          periodo=meta["periodo"]))
    return itens
