import json
import os
import tempfile
import unittest
from datetime import date

import nacional
from nacional import Base, Coletor, valor_suspeito, cobertura, coletar_dia, comandar, contratos, municipio, municipios, planejar


class Resposta:
    def __init__(self, status, corpo=b"", url="https://pncp.gov.br/x", dados=None, headers=None):
        self.status_code = status
        self.content = corpo if dados is None else json.dumps(dados).encode()
        self.url = url
        self.headers = headers or {}
        self._dados = dados

    def json(self):
        return self._dados

    def raise_for_status(self):
        if self.status_code >= 400:
            raise RuntimeError(self.status_code)


def mun(codigo, nome, uf):
    return {"id": codigo, "nome": nome, "microrregiao": {"mesorregiao": {"UF": {"sigla": uf, "regiao": {"nome": "R"}}}}}


# 5.000 municípios fictícios + os três usados nos testes; o mínimo exigido da lista é 5.000.
MUNICIPIOS = [mun(2611606, "Recife", "PE"), mun(1302603, "Manaus", "AM"), mun(3550308, "São Paulo", "SP")] + \
    [mun(1100000 + i, f"Município {i}", "RO") for i in range(5000)]


def contrato(controle, ibge, uf, fornecedor="11111111000111", valor=100.0):
    return {"numeroControlePNCP": controle, "unidadeOrgao": {"codigoIbge": str(ibge), "ufSigla": uf, "nomeUnidade": "U"},
            "orgaoEntidade": {"cnpj": "22222222000122", "razaoSocial": "ÓRGÃO", "esferaId": "M"},
            "niFornecedor": fornecedor, "nomeRazaoSocialFornecedor": "FORNECEDOR", "objetoContrato": "Objeto",
            "valorGlobal": valor, "valorInicial": valor, "tipoContrato": {"nome": "Contrato"}}


class HttpFalso:
    """PNCP com páginas por dia e falhas programadas; IBGE com a lista acima."""

    def __init__(self, dias, falhas=()):
        self.dias = dias
        self.falhas = list(falhas)
        self.chamadas = []

    def get(self, url, params=None, **_):
        if "agregados" in url:
            return Resposta(503)
        if "localidades" in url:
            return Resposta(200, dados=MUNICIPIOS)
        self.chamadas.append(dict(params))
        if self.falhas:
            return Resposta(self.falhas.pop(0))
        dia = params["dataInicial"]
        paginas = self.dias.get(dia, [])
        if not paginas:
            return Resposta(204)
        p = params["pagina"]
        return Resposta(200, dados={"data": paginas[p - 1], "totalPaginas": len(paginas),
                                    "totalRegistros": sum(map(len, paginas))},
                        url=f"https://pncp.gov.br/api/consulta/v1/contratos?dia={dia}&pagina={p}")


class NacionalTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.caminho = os.path.join(self.dir.name, "n.sqlite")
        self.base = Base(self.caminho)
        nacional.atualizar_municipios(self.base, HttpFalso({}))

    def tearDown(self):
        self.base.close()
        self.dir.cleanup()

    def test_tabela_mestra_define_o_total(self):
        c = cobertura(self.base)
        self.assertEqual(c["municipiosTotal"], len(MUNICIPIOS))
        self.assertEqual(c["municipiosColetados"], 0)
        self.assertEqual({m["situacao"] for m in municipios(self.base, "PE")}, {"sem-coleta"})

    def test_paginacao_completa_e_retentativa(self):
        http = HttpFalso({"20261110": [[contrato("A-1", 2611606, "PE")], [contrato("A-2", 1302603, "AM")],
                                       [contrato("A-3", 3550308, "SP")]]}, falhas=[503, 429])
        planejar(self.base, "2026-11-10", date(2026, 11, 10))
        self.assertTrue(coletar_dia(self.base, "2026-11-10", http, dormir=lambda s: None))
        dia = self.base.db.execute("SELECT * FROM dias WHERE dia='2026-11-10'").fetchone()
        self.assertEqual((dia["situacao"], dia["paginas"], dia["registros"]), ("ok", 3, 3))
        self.assertEqual(len(http.chamadas), 5)  # 2 falhas + 3 páginas
        self.assertEqual(self.base.db.execute("SELECT COUNT(*) FROM contratos").fetchone()[0], 3)

    def test_retoma_da_pagina_registrada(self):
        paginas = [[contrato("B-1", 2611606, "PE")], [contrato("B-2", 2611606, "PE")]]
        planejar(self.base, "2026-11-11", date(2026, 11, 11))
        parar = iter([False, True])
        coletar_dia(self.base, "2026-11-11", HttpFalso({"20261111": paginas}), lambda s: None, lambda: next(parar))
        self.assertEqual(self.base.db.execute("SELECT situacao, pagina_atual FROM dias").fetchone()[:], ("coletando", 1))
        http = HttpFalso({"20261111": paginas})
        coletar_dia(self.base, "2026-11-11", http, lambda s: None)
        self.assertEqual([c["pagina"] for c in http.chamadas], [2])
        self.assertEqual(self.base.db.execute("SELECT situacao FROM dias").fetchone()[0], "ok")

    def test_erro_persistente_marca_o_dia_e_segue(self):
        planejar(self.base, "2026-11-12", date(2026, 11, 12))
        coletar_dia(self.base, "2026-11-12", HttpFalso({}, falhas=[503] * 10), lambda s: None)
        d = self.base.db.execute("SELECT situacao, tentativas, erro FROM dias").fetchone()
        self.assertEqual((d[0], d[1]), ("erro", 1))
        self.assertIn("503", d[2])
        self.assertEqual(cobertura(self.base)["falhas"]["dias"][0]["dia"], "2026-11-12")

    def test_ciclo_completo_com_tres_estados(self):
        # Recife recebe três contratos do mesmo fornecedor e o maior concentra os pagamentos? Não: só contratos,
        # então o resultado depende das regras existentes. O teste confere os estados, não a regra.
        http = HttpFalso({"20261113": [[contrato("C-1", 2611606, "PE"), contrato("C-2", 2611606, "PE"),
                                        contrato("C-3", 1302603, "AM"), {"numeroControlePNCP": "C-4",
                                        "unidadeOrgao": {}, "orgaoEntidade": {}}]]})
        planejar(self.base, "2026-11-13", date(2026, 11, 13))
        self.base.db.execute("DELETE FROM dias WHERE dia<>'2026-11-13'")
        comandar(self.base, "coletar", "PE")
        self.base.db.execute("DELETE FROM dias WHERE dia<>'2026-11-13'")
        coletor = Coletor(self.caminho, http, dormir=lambda s: None)
        while coletor.passo(self.base):
            pass
        c = cobertura(self.base)
        self.assertEqual(c["execucao"]["estado"], "concluido")
        self.assertEqual(c["municipiosColetados"], len(MUNICIPIOS))
        self.assertEqual(c["contratosSemMunicipio"], 1)
        recife = municipio(self.base, 2611606)
        self.assertEqual(recife["contratos"], 2)
        self.assertIn(recife["situacao"], ("sem-alertas", "com-alertas"))
        self.assertEqual(municipio(self.base, 3550308)["contratos"], 0)
        pagina = contratos(self.base, {"uf": "pe"})
        self.assertEqual(pagina["total"], 2)
        self.assertEqual(pagina["valorTotal"], "200.00")
        self.assertTrue(pagina["itens"][0]["evidencia"]["sha256"])
        self.assertEqual(pagina["itens"][0]["registro"]["municipio"], "2611606")
        self.assertEqual(contratos(self.base, {"municipio": "Reci"})["total"], 2)
        self.assertEqual(contratos(self.base, {"min": "150"})["total"], 0)
        self.assertEqual(contratos(self.base, {"controle": "C-3"})["itens"][0]["registro"]["uf"], "AM")
        self.assertEqual(contratos(self.base, {"alertas": "1", "uf": "PE"})["total"],
                         contratos(self.base, {"uf": "PE"})["comAlertas"])

    def test_pausa_cancelamento_e_uf_invalida(self):
        comandar(self.base, "coletar", None)
        self.assertEqual(comandar(self.base, "pausar")["execucao"]["estado"], "pausado")
        self.assertFalse(Coletor(self.caminho, HttpFalso({})).passo(self.base))
        self.assertEqual(comandar(self.base, "cancelar")["execucao"]["estado"], "cancelado")
        with self.assertRaises(ValueError):
            comandar(self.base, "coletar", "XX")

    def test_regra_de_valor_implausivel(self):
        self.assertEqual(valor_suspeito("999999999999.999"), "preenchimento")
        self.assertEqual(valor_suspeito("99999999.0"), "preenchimento")
        self.assertEqual(valor_suspeito("2371097155200.0", "E"), "acima-do-limite")
        # Palmeiras de Goiás: R$ 34,5 bi num município de ~30 mil habitantes.
        self.assertEqual(valor_suspeito("34561780200.0", "M", 30000), "desproporcional")
        self.assertIsNone(valor_suspeito("34561780200.0", "F", 30000))
        self.assertIsNone(valor_suspeito("5000000000.0", "M", 11_000_000))
        self.assertIsNone(valor_suspeito("99000.0", "M", 1000))
        self.assertIsNone(valor_suspeito(None))
        self.assertIsNone(valor_suspeito("abc"))

    def test_valor_implausivel_fica_fora_de_somas_ordem_e_analise(self):
        self.base.db.execute("UPDATE municipios SET populacao=30000 WHERE codigo=2611606")
        dia = [[contrato("V-1", 2611606, "PE", valor=1000.0), contrato("V-2", 2611606, "PE", valor=2371097155200.0),
                contrato("V-3", 2611606, "PE", valor=34561780200.0)]]
        planejar(self.base, "2026-11-13", date(2026, 11, 13))
        coletar_dia(self.base, "2026-11-13", HttpFalso({"20261113": dia}), lambda s: None)
        pagina = contratos(self.base, {"uf": "PE", "ordem": "valor", "direcao": "desc"})
        self.assertEqual(pagina["valoresSuspeitos"], 2)
        self.assertEqual(pagina["valorTotal"], "1000.00")
        self.assertEqual(pagina["itens"][0]["registro"]["id"], "V-1")
        motivos = {i["registro"]["id"]: i["registro"].get("valorSuspeito") for i in pagina["itens"]}
        self.assertEqual(motivos, {"V-1": None, "V-2": "acima-do-limite", "V-3": "desproporcional"})
        self.assertEqual(pagina["itens"][1]["registro"]["valor"], "2371097155200.0")  # valor da fonte preservado
        nacional.analisar_municipio(self.base, 2611606)
        s = self.base.db.execute("SELECT valor_total, alertas_json FROM municipio_status WHERE codigo=2611606").fetchone()
        self.assertEqual(s["valor_total"], "1000.00")
        alerta = [a for a in json.loads(s["alertas_json"]) if a["tipo"] == "VALOR_IMPLAUSIVEL_NA_FONTE"]
        self.assertEqual(alerta[0]["documentos"], ["V-2", "V-3"])

    def test_base_antiga_recebe_a_coluna_e_marca_o_acervo(self):
        self.base.db.execute("INSERT INTO contratos(controle, dia, valor, esfera, pagina_ref)"
                             " VALUES('X-1', '2026-01-01', '999999999999.999', 'M', 'r')")
        self.base.set("valores_suspeitos_marcados", None)
        self.base.db.execute("DELETE FROM controle WHERE chave='valores_suspeitos_marcados'")
        self.base.close()
        self.base = Base(self.caminho)
        self.assertEqual(self.base.db.execute("SELECT valor_suspeito FROM contratos WHERE controle='X-1'").fetchone()[0],
                         "preenchimento")

    def _acervo_com_alerta(self):
        """Recife com um contrato implausível (gera alerta) e dois normais; Manaus com um normal."""
        dia = [[contrato("R-1", 2611606, "PE", valor=1000.0), contrato("R-2", 2611606, "PE", valor=2371097155200.0),
                contrato("R-3", 2611606, "PE", fornecedor="33333333000133", valor=500.0),
                contrato("M-1", 1302603, "AM", valor=250.0)]]
        dia[0][0]["valorInicial"] = 800.0
        dia[0][3]["tipoContrato"] = {"nome": "Empenho"}
        planejar(self.base, "2026-11-13", date(2026, 11, 13))
        coletar_dia(self.base, "2026-11-13", HttpFalso({"20261113": dia}), lambda s: None)
        nacional.analisar_municipio(self.base, 2611606)
        nacional.analisar_municipio(self.base, 1302603)

    def test_pontuacao_e_nivel_de_risco(self):
        self.assertEqual(nacional.pontuacao_risco([]), 0)
        self.assertEqual(nacional.nivel_risco(0), "sem")
        self.assertEqual(nacional.pontuacao_risco([{"confianca": "baixo", "categoria": "financeiro"}]), 15)
        self.assertEqual(nacional.nivel_risco(15), "baixo")
        self.assertEqual(nacional.nivel_risco(30), "moderado")
        dois = [{"confianca": "moderado", "categoria": "financeiro"}, {"confianca": "baixo", "categoria": "societário"}]
        self.assertEqual(nacional.pontuacao_risco(dois), 55)
        self.assertEqual(nacional.nivel_risco(55), "elevado")
        self.assertEqual(nacional.nivel_risco(75), "alto")
        self.assertEqual(nacional.pontuacao_risco([{"confianca": "moderado"}] * 5), 100)
        self.assertEqual(nacional.nivel_risco(100), "critico")

    def test_lista_traz_risco_e_filtra_por_alerta_risco_e_situacao(self):
        self._acervo_com_alerta()
        todos = contratos(self.base, {"tamanho": 10})
        self.assertEqual((todos["total"], todos["comAlertas"]), (4, 1))
        riscos = {i["registro"]["id"]: i["risco"] for i in todos["itens"]}
        self.assertEqual(riscos["R-2"], {"pontuacao": 30, "nivel": "moderado"})
        self.assertEqual(riscos["R-1"], {"pontuacao": 0, "nivel": "sem"})
        com = contratos(self.base, {"alertas": "sim"})
        self.assertEqual([i["registro"]["id"] for i in com["itens"]], ["R-2"])
        self.assertEqual(com["total"], 1)
        self.assertEqual([i["registro"]["id"] for i in contratos(self.base, {"risco": "moderado"})["itens"]], ["R-2"])
        self.assertEqual(contratos(self.base, {"risco": "alto"})["total"], 0)
        sem = contratos(self.base, {"risco": "sem", "uf": "PE"})
        self.assertEqual(sorted(i["registro"]["id"] for i in sem["itens"]), ["R-1", "R-3"])
        self.assertEqual(sem["valorTotal"], "1500.00")
        self.assertEqual([i["registro"]["id"] for i in contratos(self.base, {"situacao": "empenho"})["itens"]], ["M-1"])
        with self.assertRaises(ValueError):
            contratos(self.base, {"risco": "inventado"})

    def test_resumo_do_recorte(self):
        self._acervo_com_alerta()
        r = nacional.resumo(self.base, {"uf": "PE"}, sincrono=True)
        self.assertEqual(r["estado"], "pronto")
        t = r["totais"]
        self.assertEqual((t["contratos"], t["valor"], t["valoresSuspeitos"], t["comAlertas"], t["indicios"]),
                         (3, 1500.0, 1, 1, 1))
        self.assertEqual(t["acrescimo"], 200.0)  # R-1: 1000 global sobre 800 inicial
        self.assertEqual(t["riscoElevado"], 0)
        self.assertIsNone(t["sobrepreco"])
        self.assertEqual(r["porMes"], [{"mes": "2026-11", "contratos": 3, "valor": 1500.0, "valorInicial": 1300.0}])
        self.assertEqual(r["porUf"], [{"uf": "PE", "contratos": 3, "valor": 1500.0}])
        self.assertEqual(r["fornecedores"][0], {"documento": "11111111000111", "nome": "FORNECEDOR", "contratos": 2,
                                                "valor": 1000.0})
        self.assertEqual({x["nivel"]: x["contratos"] for x in r["risco"]}["moderado"], 1)
        self.assertEqual({x["nivel"]: x["contratos"] for x in r["risco"]}["sem"], 2)
        self.assertEqual(r["indicios"][0]["tipo"], "VALOR_IMPLAUSIVEL_NA_FONTE")
        # Guardado: a segunda consulta não recalcula e o recorte nacional é outro.
        self.assertEqual(nacional.resumo(self.base, {"uf": "PE"})["calculadoEm"], r["calculadoEm"])
        self.assertEqual(nacional.resumo(self.base, {}, sincrono=True)["totais"]["contratos"], 4)

    def test_resumo_calcula_em_segundo_plano(self):
        self._acervo_com_alerta()
        primeira = nacional.resumo(self.base, {"uf": "AM"})
        self.assertEqual(primeira["estado"], "calculando")
        for t in [t for t in nacional.threading.enumerate() if t.name == "resumo-nacional"]:
            t.join(10)
        pronto = nacional.resumo(self.base, {"uf": "AM"})
        self.assertEqual((pronto["estado"], pronto["totais"]["contratos"]), ("pronto", 1))
        self.assertEqual(pronto["porInstrumento"][0]["nome"], "Empenho")

    def test_contrato_sem_ibge_nao_vira_municipio(self):
        self.assertIsNone(nacional._linha({"numeroControlePNCP": "X", "unidadeOrgao": {"codigoIbge": "26"}}, "2026-01-01", "r")[1])


if __name__ == "__main__":
    unittest.main()
