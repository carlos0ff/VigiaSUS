"""Cruzamento com as fontes da plataforma (fontes_plataforma.py) e uso pelos agentes."""
import json
import unittest
from datetime import datetime, timezone

from analysis import analyze, normalize
from dossie import consolidar, registro_para_ia
from fontes_plataforma import consultar, resumir

CNPJ = "11222333000181"
OUTRO = "99888777000166"


class Cursor:
    def __init__(self, linhas):
        self.linhas, self.sql, self.parametros = linhas, [], []

    def execute(self, sql, params=None):
        self.sql.append(sql)
        self.parametros.append(params)
        self._resultado = [(3,)] if "count(DISTINCT" in sql else self.linhas

    def fetchone(self):
        return self._resultado[0]

    def fetchall(self):
        return self._resultado


class Conexao:
    def __init__(self, linhas):
        self.c = Cursor(linhas)

    def cursor(self):
        return self.c

    def close(self):
        pass


def linha(fonte, dados, nome="Fiorilli · Prefeitura X · Contratos", categoria="PORTAIS_CENTRAIS"):
    return (fonte, "k-" + fonte, json.dumps(dados), "https://portal.example/contratos", "ab" * 32,
            datetime(2026, 11, 20, tzinfo=timezone.utc), nome, "Prefeitura X", categoria)


class ConsultaTest(unittest.TestCase):
    def test_acha_cnpj_formatado_e_cru_e_resume_campos(self):
        conexao = Conexao([
            linha("fiorilli-x-contratos", {"INSMF": "11.222.333/0001-81", "VALCON": "74615", "DTASSI": "19/11/2025 00:00:00",
                                           "OBJETO": "Aquisição de fórmulas", "ENTIDADE": "PREFEITURA DE X"}),
            linha("fiorilli-pncp-brasil", {"niFornecedor": CNPJ, "valorGlobal": 203.44, "dataAssinatura": "2026-08-04",
                                           "objetoContrato": "Empenho", "unidadeOrgao": {"municipioNome": "Rancharia",
                                                                                          "ufSigla": "SP"}}),
        ])
        r = consultar([CNPJ, "123", CNPJ], conexao)
        self.assertIsNone(r["erro"])
        self.assertEqual(r["fontesComDados"], 3)
        self.assertEqual(len(r["ocorrencias"]), 2)
        # A busca usa os dois formatos e só leitura (parâmetros, sem texto do usuário no SQL).
        padroes = conexao.c.parametros[1][0]
        self.assertIn(f"%{CNPJ}%", padroes)
        self.assertIn("%11.222.333/0001-81%", padroes)
        a, b = r["ocorrencias"]
        self.assertEqual((a["valor"], a["data"], a["ente"]), ("74615.00", "2025-11-19", "PREFEITURA DE X"))
        self.assertEqual((b["valor"], b["data"], b["ente"], b["uf"]), ("203.44", "2026-08-04", "Rancharia", "SP"))

    def test_sem_configuracao_ou_banco_fora_registra_o_erro(self):
        self.assertIn("não configuradas", consultar([CNPJ])["erro"])

        class Quebrada(Conexao):
            def cursor(self):
                raise RuntimeError("conexão recusada")
        self.assertIn("Falha ao consultar", consultar([CNPJ], Quebrada([]))["erro"])

    def test_resumir_ignora_valores_invalidos(self):
        self.assertIsNone(resumir({"VALOR": "abc", "data": "ontem"})["valor"])


class DossieTest(unittest.TestCase):
    def estado(self):
        rows = []
        for i, r in enumerate([dict(tipo="CONTRATO", registro="c1", contrato="C1", orgao="SEC", fornecedor=CNPJ,
                                    nome="ACME LTDA", data="2025-12-02", valor="5000")]):
            rows.append(dict(normalize(r), id=f"r{i}", fonte="pncp", evidencia="e1"))
        return dict(id="c", versao=1, objeto="t", registros=rows, evidencias=[dict(id="e1", origem="x", sha256="h")],
                    **analyze("t", rows, [dict(id="e1", origem="x")]))

    def test_ocorrencias_viram_contexto_pseudonimizado(self):
        def plataforma(cnpjs):
            self.assertEqual(cnpjs, [CNPJ])
            return consultar(cnpjs, Conexao([
                linha("fiorilli-x-contratos", {"INSMF": "11.222.333/0001-81", "VALCON": "1000",
                                               "OBJETO": "Serviço contratado da ACME LTDA", "ENTIDADE": "PREFEITURA DE X"}),
                linha("fiorilli-y-contratos", {"INSMF": "11.222.333/0001-81", "VALCON": "500", "ENTIDADE": "PREFEITURA DE Y"}),
            ]))
        dossie, ps = consolidar(self.estado(), None, None, plataforma=plataforma)
        plat = dossie["plataforma"]
        self.assertTrue(plat["consultada"])
        self.assertEqual(plat["registrosEncontrados"], 2)
        self.assertEqual(plat["porEntidade"]["EMPRESA_001.E1"], dict(registros=2, fontes=2, entes=2, valor="1500.00"))
        self.assertEqual(dossie["entidades"]["EMPRESA_001.E1"]["outrasFontes"]["entes"], 2)
        extras = [x for x in dossie["cadastros"] if x["tipo"] == "FONTE_PLATAFORMA"]
        self.assertEqual(len(extras), 2)
        # Contexto, não risco: a pontuação não muda por aparecer em outras fontes.
        self.assertEqual(next(r for r in dossie["riscos"] if r["entidade"] == "EMPRESA_001.E1")["pontuacao"], 0)
        # O que vai ao modelo não traz nome nem CNPJ.
        from dossie import higienizar_estrutura
        enviado = json.dumps(higienizar_estrutura(extras, ps), ensure_ascii=False)
        self.assertNotIn("ACME", enviado)
        self.assertNotIn("11.222.333", enviado)
        self.assertNotIn(CNPJ, json.dumps([registro_para_ia(r, ps) for r in dossie["registros"]]))

    def test_alerta_de_sancao_cita_outros_entes(self):
        from test_orcamento_e_sancoes import CadastrosFalsos

        def plataforma(cnpjs):
            return consultar(cnpjs, Conexao([linha("fiorilli-y", {"INSMF": "11.222.333/0001-81", "ENTIDADE": "PREFEITURA DE Y"})]))
        dossie, _ = consolidar(self.estado(), None, CadastrosFalsos(), plataforma=plataforma)
        alerta = next(a for a in dossie["alertas"] if a["tipo"] == "FORNECEDOR_SANCIONADO")
        self.assertIn("1 outro(s) ente(s)", alerta["descricao"])

    def test_sem_plataforma_vira_lacuna(self):
        dossie, _ = consolidar(self.estado(), None, None)
        self.assertFalse(dossie["plataforma"]["consultada"])
        self.assertTrue(any("Fontes da plataforma" in x for x in dossie["lacunas"]))


if __name__ == "__main__":
    unittest.main()
