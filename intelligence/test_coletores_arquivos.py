"""Recortes da fase 3 (coletores_arquivos.py), com arquivos ZIP falsos no lugar dos downloads."""
import io
import unittest
import zipfile
from unittest.mock import patch

import coletores_arquivos as ca

ALVO = "11222333000181"


def zip_com(nome, texto, encoding="latin-1"):
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w") as z:
        z.writestr(nome, texto.encode(encoding))
    return buf.getvalue()


def baixar_falso(conteudos):
    def baixar(url, destino, metodo="GET"):
        destino.write(conteudos[url.rsplit("/", 1)[-1]])
        destino.flush()
        destino.seek(0)
        return "f" * 64
    return baixar


class RecortesTest(unittest.TestCase):
    def test_cnpj_valido(self):
        self.assertTrue(ca.cnpj_valido(ALVO))
        self.assertFalse(ca.cnpj_valido("11222333000182"))
        self.assertFalse(ca.cnpj_valido("00000000000000"))

    def test_socios_so_dos_alvos_e_sem_contato(self):
        socios = ('"11222333";"2";"JOAO DA SILVA";"***456789**";"49";"20200101";"";"";"";"00";"4"\n'
                  '"99888777";"2";"OUTRA PESSOA";"***111222**";"49";"20200101";"";"";"";"00";"4"\n')
        conteudos = {f"Socios{i}.zip": zip_com("K3241.SOCIOCSV", socios if i == 0 else "") for i in range(10)}
        with patch.object(ca, "baixar", baixar_falso(conteudos)), patch.object(ca, "competencia_rfb", return_value="2026-11"):
            origem, bruto, linhas, chaves, periodo = ca.recorte_rfb("Socios", {ALVO})
        self.assertEqual(len(linhas), 1)
        self.assertEqual(linhas[0]["nomeSocio"], "JOAO DA SILVA")
        self.assertEqual(linhas[0]["cnpjBasico"], "11222333")
        self.assertEqual(linhas[0]["arquivoOrigem"], "2026-11/Socios0.zip")
        self.assertEqual(periodo, "2026")
        self.assertNotIn(b"OUTRA PESSOA", bruto)

    def test_estabelecimento_monta_cnpj_e_omite_telefone_e_email(self):
        campos = ["11222333", "0001", "81", "1", "ACME", "02", "20200101", "00", "", "", "20190105", "4711302", "",
                  "RUA", "A", "1", "", "CENTRO", "01000000", "SP", "7107", "11", "999999999", "", "", "", "",
                  "contato@acme.com", "", ""]
        texto = ";".join(f'"{c}"' for c in campos) + "\n"
        conteudos = {f"Estabelecimentos{i}.zip": zip_com("K.ESTABELE", texto if i == 0 else "") for i in range(10)}
        with patch.object(ca, "baixar", baixar_falso(conteudos)), patch.object(ca, "competencia_rfb", return_value="2026-11"):
            _, _, linhas, chaves, _ = ca.recorte_rfb("Estabelecimentos", {ALVO})
        self.assertEqual(linhas[0]["cnpj"], ALVO)
        self.assertEqual(chaves, [ALVO])
        self.assertNotIn("email", linhas[0])
        self.assertNotIn("telefone1", linhas[0])

    def test_despesas_de_campanha_com_fornecedor_alvo(self):
        cab = "ANO_ELEICAO;SG_UF;NM_UE;DS_CARGO;SQ_CANDIDATO;NM_CANDIDATO;SG_PARTIDO;NR_CPF_CNPJ_FORNECEDOR;NM_FORNECEDOR;DS_DESPESA;VR_DESPESA_CONTRATADA\n"
        texto = cab + f"2024;SP;X;Prefeito;1;FULANO;P;{ALVO};ACME;Material;1000,00\n2024;SP;X;Prefeito;1;FULANO;P;99888777000166;B;Y;5\n"
        conteudos = {"prestacao_de_contas_eleitorais_candidatos_2024.zip":
                     zip_com("despesas_contratadas_candidatos_2024_BRASIL.csv", texto)}
        with patch.object(ca, "baixar", baixar_falso(conteudos)):
            _, _, linhas, _, _ = ca.tse_despesas({ALVO})
        self.assertEqual(len(linhas), 1)
        self.assertEqual(linhas[0]["cnpjFornecedor"], ALVO)
        self.assertEqual(linhas[0]["VR_DESPESA_CONTRATADA"], "1000,00")


class DownloadTest(unittest.TestCase):
    def test_retoma_do_ponto_em_que_parou(self):
        import tempfile
        import requests
        partes = []

        class R:
            def __init__(self, status, blocos, quebra=False):
                self.status_code, self.blocos, self.quebra = status, blocos, quebra

            def __enter__(self):
                return self

            def __exit__(self, *a):
                return False

            def raise_for_status(self):
                pass

            def iter_content(self, n):
                for b in self.blocos:
                    yield b
                if self.quebra:
                    raise requests.exceptions.ChunkedEncodingError("conexão caiu")

        respostas = [R(200, [b"abc"], quebra=True), R(206, [b"def"])]

        def falso(metodo, url, headers=None, **kw):
            partes.append(headers.get("Range"))
            return respostas.pop(0)
        with tempfile.TemporaryFile() as tmp, patch.object(ca.requests, "request", falso), \
                patch("time.sleep", lambda s: None):
            sha = ca.baixar("https://x/y.zip", tmp)
            self.assertEqual(tmp.read(), b"abcdef")
        self.assertEqual(partes, [None, "bytes=3-"])
        import hashlib
        self.assertEqual(sha, hashlib.sha256(b"abcdef").hexdigest())


if __name__ == "__main__":
    unittest.main()
