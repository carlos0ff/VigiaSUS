import os
import sqlite3
import tempfile
import unittest

import fiscalizacao
import registros
from nacional import Base

SANCIONADA = "33333333000133"
LIMPA = "44444444000144"


class CamadasFiscalizacao(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.base = Base(os.path.join(self.dir.name, "n.sqlite"))
        db = self.base.db
        db.executemany("INSERT INTO municipios VALUES(?,?,?,?,?,0)", [
            (2611606, "Recife", "PE", "Nordeste", 10000), (1302603, "Manaus", "AM", "Norte", 20000)])
        db.execute("INSERT INTO dias(dia, situacao) VALUES('2025-03-01','ok')")
        linhas = [
            ("c1", 2611606, "PE", "2025-03-01", "2025-03-01", SANCIONADA),  # sanção vigente na assinatura
            ("c2", 2611606, "PE", "2025-03-01", "2025-03-01", LIMPA),
            ("c3", 1302603, "AM", "2025-03-01", "2019-01-01", SANCIONADA),  # antes da sanção: não conta
        ]
        for controle, ibge, uf, dia, assinatura, ni in linhas:
            db.execute("INSERT INTO contratos(controle, ibge, uf, dia, assinatura, fornecedor_ni, pagina_ref) "
                       "VALUES(?,?,?,?,?,?, 'p')", (controle, ibge, uf, dia, assinatura, ni))
        self.registros = os.path.join(self.dir.name, "r.sqlite")
        reg = sqlite3.connect(self.registros)
        reg.executescript(registros.SCHEMA)
        reg.execute("INSERT INTO importacoes VALUES(1,'ceis','x','u','a','h',1,0,0,NULL)")
        reg.execute("INSERT INTO sancoes(base, codigo, tipo_pessoa, doc_exibicao, nome, inicio, fim, importacao) "
                    "VALUES('ceis','1','J',?, 'EMPRESA', '2024-01-01', '2026-01-01', 1)",
                    (registros.formatar_cnpj(SANCIONADA),))
        reg.commit()
        reg.close()

    def tearDown(self):
        self.base.close()
        self.dir.cleanup()

    def test_tres_camadas_por_municipio_e_uf(self):
        d = fiscalizacao.calcular(self.base, self.registros)["camadas"]
        # 2 contratos em Recife (10 mil hab.) = 2 por 10 mil; 1 em Manaus (20 mil) = 0,5.
        self.assertEqual(d["contratos"]["municipios"]["2611606"], dict(valor=2, taxa=2.0, populacao=10000))
        self.assertEqual(d["contratos"]["municipios"]["1302603"]["taxa"], 0.5)
        self.assertEqual(d["fornecedores"]["municipios"]["2611606"]["valor"], 2)
        self.assertEqual(d["fornecedores"]["ufs"]["PE"]["valor"], 2)
        # Só o contrato assinado com a sanção vigente conta.
        self.assertEqual(d["sancoes"]["municipios"], {"2611606": dict(valor=1, taxa=None, populacao=10000)})
        self.assertEqual(d["sancoes"]["ufs"]["PE"]["valor"], 1)

    def test_sem_base_de_sancoes_a_camada_fica_vazia(self):
        d = fiscalizacao.calcular(self.base, os.path.join(self.dir.name, "nao-existe"))["camadas"]
        self.assertEqual(d["sancoes"]["municipios"], {})
        self.assertEqual(len(d["contratos"]["municipios"]), 2)

    def test_rota_responde_calculando_e_depois_os_dados(self):
        # Simula um cálculo já em andamento, para o teste não disparar a thread real.
        fiscalizacao._calculando.add(fiscalizacao.CHAVE)
        self.addCleanup(fiscalizacao._calculando.discard, fiscalizacao.CHAVE)
        primeira = fiscalizacao.camadas(self.base)
        self.assertFalse(primeira[0]["disponivel"])
        self.assertEqual([c["codigo"] for c in primeira], ["contratos", "sancoes", "fornecedores"])
        self.base.set(fiscalizacao.CHAVE, dict(versao=fiscalizacao._versao(self.base), calculadoEm=1,
                                               dados=fiscalizacao.calcular(self.base, self.registros)))
        camada = fiscalizacao.dados_camada(self.base, "sancoes")
        self.assertTrue(camada["camada"]["disponivel"])
        self.assertEqual(camada["camada"]["categoria"], "Fiscalização")
        self.assertEqual(camada["camada"]["periodo"], "01/03/2025 a 01/03/2025")
        itens = fiscalizacao.municipio(self.base, 2611606)
        self.assertEqual({i["codigo"]: i["valor"] for i in itens}, {"contratos": 2, "sancoes": 1, "fornecedores": 2})
        with self.assertRaises(KeyError):
            fiscalizacao.dados_camada(self.base, "outra")


if __name__ == "__main__":
    unittest.main()
