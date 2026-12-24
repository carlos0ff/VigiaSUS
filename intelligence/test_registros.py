"""Cadastros de sanções e PEP: importação, correspondência e controle de acesso."""
import base64
import csv
import hashlib
import io
import json
import os
import tempfile
import unittest
import zipfile
from datetime import date, timedelta
from unittest.mock import MagicMock, patch

import registros as R
from providers import listar


def zip_csv(nome, cabecalho, linhas):
    texto = io.StringIO()
    w = csv.writer(texto, delimiter=";", quoting=csv.QUOTE_ALL, lineterminator="\r\n")
    w.writerow(cabecalho)
    w.writerows(linhas)
    bruto = io.BytesIO()
    with zipfile.ZipFile(bruto, "w") as z:
        z.writestr(nome, texto.getvalue().encode("cp1252"))
    return bruto.getvalue()


HOJE = date.today()
FUTURO = (HOJE + timedelta(days=400)).strftime("%d/%m/%Y")
PASSADO = (HOJE - timedelta(days=400)).strftime("%d/%m/%Y")

# Documentos válidos pelos dígitos verificadores, mas inventados para o teste.
CPF = "52998224725"
CNPJ = "11222333000181"
CNPJ_FILIAL = "11222333000262"


def linha_ceis(codigo, tipo, doc, nome, fim=FUTURO):
    l = [""] * len(R.CABECALHOS["ceis"])
    valores = {"CADASTRO": "CEIS", "CÓDIGO DA SANÇÃO": codigo, "TIPO DE PESSOA": tipo,
               "CPF OU CNPJ DO SANCIONADO": doc, "NOME DO SANCIONADO": nome,
               "CATEGORIA DA SANÇÃO": "Suspensão", "DATA INÍCIO SANÇÃO": PASSADO, "DATA FINAL SANÇÃO": fim,
               "ÓRGÃO SANCIONADOR": "Órgão fictício", "FUNDAMENTAÇÃO LEGAL": "Lei 14.133/2021"}
    for k, v in valores.items():
        l[R.CABECALHOS["ceis"].index(k)] = v
    return l


CEIS = zip_csv("20990101_CEIS.csv", R.CABECALHOS["ceis"], [
    linha_ceis("1", "J", CNPJ, "EMPRESA TESTE LTDA"),
    linha_ceis("2", "F", CPF, "FULANO DE TESTE"),
    linha_ceis("3", "J", CNPJ_FILIAL, "EMPRESA TESTE LTDA FILIAL", fim=PASSADO),
])

PEP = zip_csv("209901_PEP.csv", R.CABECALHOS["pep"], [
    ["***.982.247-**", "FULANO DE TESTE", "DAS-5", "Diretor", "5", "Órgão fictício", PASSADO, "Não informada", "Não informada"],
    ["***.982.247-**", "OUTRA PESSOA", "DAS-1", "Assessor", "1", "Órgão fictício", PASSADO, PASSADO, PASSADO],
])


class RegistrosTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.key = base64.b64encode(os.urandom(32)).decode()
        self.reg = R.Registros(self.tmp.name + "/r", self.key)
        self.addCleanup(self.reg.close)

    def importar(self, base, conteudo, forcar=True):
        with patch.object(R, "baixar", return_value=("20990101", "https://" + R.HOST_ARQUIVOS + "/a.zip", conteudo)):
            return self.reg.importar(base, forcar=forcar)

    def test_cpf_fica_cifrado_e_aparece_mascarado(self):
        self.importar("ceis", CEIS)
        cru = self.reg.db.execute("SELECT doc_chave, doc_exibicao, doc_cifrado FROM sancoes WHERE codigo='2'").fetchone()
        self.assertNotIn(CPF, cru[0])
        self.assertEqual(cru[1], "***.982.247-**")
        self.assertNotIn(CPF.encode(), cru[2])
        # O arquivo inteiro também fica selado: o CPF não aparece em claro no banco.
        with open(self.tmp.name + "/r", "rb") as f:
            self.assertNotIn(CPF.encode(), f.read())

    def test_cnpj_exato_e_mesma_raiz_separados_por_confianca(self):
        self.importar("ceis", CEIS)
        r = self.reg.sancoes_por_cnpj(CNPJ)
        self.assertEqual([(x["codigo"], x["confianca"], x["situacao"]) for x in r],
                         [("1", "alta", "vigente"), ("3", "média", "encerrada")])
        self.assertEqual(r[0]["fonte"]["sha256"], hashlib.sha256(CEIS).hexdigest())

    def test_documento_invalido_nao_consulta(self):
        self.importar("ceis", CEIS)
        with self.assertRaises(ValueError):
            self.reg.sancoes_por_cnpj("11222333000180")
        with self.assertRaises(ValueError):
            self.reg.sancoes_por_cpf("11111111111")

    def test_busca_aberta_por_nome_omite_pessoa_fisica(self):
        self.importar("ceis", CEIS)
        self.assertEqual(self.reg.sancoes_por_nome("teste", pessoas_fisicas=False)[0]["tipoPessoa"], "J")
        self.assertNotIn("F", {x["tipoPessoa"] for x in self.reg.sancoes_por_nome("teste")})
        self.assertIn("F", {x["tipoPessoa"] for x in self.reg.sancoes_por_nome("teste", pessoas_fisicas=True)})

    def test_cabecalho_alterado_mantem_retrato_anterior(self):
        self.importar("ceis", CEIS)
        alterado = zip_csv("20990102_CEIS.csv", ["COLUNA NOVA"] + R.CABECALHOS["ceis"][1:], [])
        with self.assertRaises(R.FonteIndisponivel):
            self.importar("ceis", alterado)
        self.assertEqual(len(self.reg.sancoes_por_cnpj(CNPJ)), 2)

    def test_arquivo_identico_nao_regrava(self):
        self.importar("ceis", CEIS)
        r = self.importar("ceis", CEIS, forcar=False)
        self.assertIsNone(r)  # ainda dentro da validade
        self.reg.db.execute("UPDATE importacoes SET importado_em=0")
        self.assertTrue(self.importar("ceis", CEIS, forcar=False)["inalterado"])

    def test_pep_exige_nome_igual_para_confianca_alta(self):
        self.importar("pep", PEP)
        alta = self.reg.pep(nome="Fulano de Teste", cpf=CPF)
        self.assertEqual([(x["nome"], x["confianca"]) for x in alta], [("FULANO DE TESTE", "alta")])
        # Mesmo trecho de CPF com nome diferente é outra pessoa: não aparece.
        self.assertEqual(self.reg.pep(nome="Beltrano", cpf=CPF), [])
        so_cpf = self.reg.pep(cpf=CPF)
        self.assertEqual({x["confianca"] for x in so_cpf}, {"baixa"})
        self.assertEqual({x["situacao"] for x in so_cpf}, {"em exercício", "encerrado"})

    def test_redirecionamento_fora_do_servidor_oficial_e_recusado(self):
        sessao = MagicMock()
        pagina = MagicMock(status_code=200, text='arquivos.push({"ano" : "2099", "mes" : "01", "dia" : "01", "origem" :  "CEIS"}')
        redir = MagicMock(status_code=302, headers={"Location": "https://outro-host.example/ceis.zip"})
        sessao.get.side_effect = [pagina, redir]
        with self.assertRaises(R.FonteIndisponivel):
            R.baixar(sessao, "ceis")

    def test_le_a_data_mais_recente_publicada(self):
        sessao = MagicMock()
        sessao.get.return_value = MagicMock(status_code=200, text=(
            'arquivos.push({"ano" : "2026", "mes" : "11", "dia" : "13", "origem" :  "CEPIM"}'
            'arquivos.push({"ano" : "2026", "mes" : "11", "dia" : "16", "origem" :  "CEIS"}'))
        self.assertEqual(R.referencia_mais_recente(sessao, "cepim"), "20261113")


class ProvedoresTest(unittest.TestCase):
    def test_credencial_aparece_so_como_configurada(self):
        with patch.dict(os.environ, {"DATAJUD_API_KEY": "segredo-de-teste"}, clear=False):
            itens = {p["codigo"]: p for p in listar()}
        texto = json.dumps(list(itens.values()), ensure_ascii=False)
        self.assertNotIn("segredo-de-teste", texto)
        self.assertTrue(itens["datajud"]["credencialConfigurada"])
        self.assertEqual(itens["apibrasil"]["situacao"], "desativado")

    def test_todo_provedor_ativo_documenta_base_legal_e_finalidade(self):
        for p in listar():
            if p["situacao"] != "desativado":
                self.assertTrue(p["baseLegal"] and p["finalidade"] and p["url"], p["codigo"])


class RotasTest(unittest.TestCase):
    """Rotas públicas e internas sobre os cadastros."""

    def setUp(self):
        from test_intelligence import EndpointTest
        self.base = EndpointTest("test_public_queries_use_official_sources_and_separate_storage")
        self.base.setUp()
        self.addCleanup(self.base.doCleanups)
        reg = R.Registros(os.environ["INTELLIGENCE_DB"] + ".registros", os.environ["INTELLIGENCE_KEY"])
        with patch.object(R, "baixar", return_value=("20990101", "https://" + R.HOST_ARQUIVOS + "/a.zip", CEIS)):
            reg.importar("ceis", forcar=True)
        with patch.object(R, "baixar", return_value=("209901", "https://" + R.HOST_ARQUIVOS + "/p.zip", PEP)):
            reg.importar("pep", forcar=True)
        reg.close()

    def test_consulta_publica_por_cnpj(self):
        status, data = self._get("/public/sancoes", "cnpj=" + CNPJ)
        self.assertTrue(status.startswith("200"))
        self.assertEqual(data[0]["codigo"], "1")

    def test_publico_nao_consulta_pessoa_fisica(self):
        status, _ = self._get("/public/sancoes", "cpf=" + CPF)
        self.assertTrue(status.startswith("400"))
        status, _ = self._get("/public/pep", "nome=fulano")
        self.assertTrue(status.startswith("404"))

    def test_leitor_nao_consulta_pep_e_analista_consulta_com_auditoria(self):
        self._login("leitor")
        self.assertTrue(self._get("/pep", "nome=fulano")[0].startswith("403"))
        self._login("analista")
        status, data = self._get("/pep", "cpf=" + CPF)
        self.assertTrue(status.startswith("200"))
        self.assertTrue(data)
        from storage import Store
        st = Store(os.environ["INTELLIGENCE_DB"], os.environ["INTELLIGENCE_KEY"])
        eventos = [e for e, in st.db.execute("SELECT event FROM audit WHERE event LIKE 'consulta pep%'")]
        st.close()
        self.assertEqual(len(eventos), 1)
        self.assertNotIn(CPF, eventos[0])

    def test_provedores_publicos_mostram_cadastros_importados(self):
        status, data = self._get("/public/providers", "")
        ceis = next(p for p in data if p["codigo"] == "ceis")
        self.assertEqual(ceis["registros"], 3)
        self.assertEqual(ceis["referenciaAtual"], "20990101")

    # ─── apoio ──────────────────────────────────────────────────────────────

    def _login(self, perfil):
        self.base.cookie = ""
        self.base.login(perfil)

    def _get(self, caminho, consulta):
        from app import application
        env = dict(PATH_INFO="/api/intelligence" + caminho, REQUEST_METHOD="GET", QUERY_STRING=consulta,
                   HTTP_COOKIE=self.base.cookie, CONTENT_LENGTH="0", CONTENT_TYPE="application/json")
        env["wsgi.input"] = io.BytesIO(b"")
        resposta = []
        corpo = application(env, lambda s, h: resposta.append(s))
        return resposta[0], json.loads(b"".join(corpo))


if __name__ == "__main__":
    unittest.main()
