"""Achados da primeira análise real (25/11/2026): orçamento do lote e fornecedor sancionado."""
import unittest

from agentes import MINIMO_REGISTROS, _caber, _tam
from analysis import analyze, normalize
from dossie import consolidar

CNPJ = "11222333000181"


class OrcamentoDoLoteTest(unittest.TestCase):
    def test_contexto_grande_nao_zera_os_registros(self):
        # Antes: o contexto sozinho estourava o orçamento e o agente recebia 0 registros.
        lote = dict(contexto=dict(contratoVersusPago=[dict(contrato=f"C{i}", referencias=[f"r{j}" for j in range(50)],
                                                           calculo="x" * 80) for i in range(40)]),
                    alertasCalculados=[dict(id=f"a{i}", descricao="y" * 200, documentos=[f"d{j}" for j in range(30)])
                                       for i in range(40)],
                    cadastrosOficiais=[], registros=[dict(id=f"r{i}", texto="z" * 150) for i in range(158)])
        _caber(lote, 12000)
        self.assertGreaterEqual(len(lote["registros"]), MINIMO_REGISTROS)
        self.assertLessEqual(_tam(lote["contexto"]), 12000 * 0.4 + 500)
        self.assertTrue(all(len(c["referencias"]) <= 3 for c in lote["contexto"]["contratoVersusPago"]))


class CadastrosFalsos:
    def situacao(self):
        return [dict(base="ceis", registros=10)]

    def sancoes_por_cnpj(self, cnpj):
        if cnpj != CNPJ:
            return []
        return [dict(cadastro="CEIS", categoria="Impedimento", inicio="2024-01-01", fim="2026-12-31", situacao="vigente",
                     correspondencia="CNPJ idêntico", confianca="alta", orgaoSancionador="X", processo="1",
                     fonte=dict(url="https://cgu.example/ceis.zip", sha256="ab" * 32, importadoEm=1, referencia="20261125"))]

    def sancoes_por_cpf(self, cpf):
        return []

    def pep(self, nome=None, cpf=None):
        return []


class FornecedorSancionadoTest(unittest.TestCase):
    def test_contrato_com_fornecedor_sancionado_vira_alerta(self):
        rows = []
        for i, r in enumerate([dict(tipo="CONTRATO", registro="c1", contrato="C1", orgao="SEC", fornecedor=CNPJ,
                                    data="2025-12-02", valor="5000"),
                               dict(tipo="CONTRATO", registro="c2", contrato="C2", orgao="SEC", fornecedor="99888777000166",
                                    data="2025-12-02", valor="10")]):
            rows.append(dict(normalize(r), id=f"r{i}", fonte="pncp", evidencia="e1"))
        state = dict(id="c", versao=1, objeto="t", registros=rows, evidencias=[dict(id="e1", origem="x", sha256="h")],
                     **analyze("t", rows, [dict(id="e1", origem="x")]))
        dossie, _ = consolidar(state, None, CadastrosFalsos())
        alertas = [a for a in dossie["alertas"] if a["tipo"] == "FORNECEDOR_SANCIONADO"]
        self.assertEqual(len(alertas), 1)
        self.assertIn("r0", alertas[0]["documentos"])
        self.assertEqual(alertas[0]["confianca"], "alto")              # vigente na data e CNPJ idêntico
        self.assertIn("vigente(s) na data", alertas[0]["descricao"])
        self.assertEqual(dossie["quantidades"]["alertas"], len(dossie["alertas"]))
        # O alerta forte vira achado do sistema, mesmo sem nenhum agente escolhê-lo.
        from agentes import achados_do_sistema
        ps = consolidar(state, None, CadastrosFalsos())[1]
        sis = achados_do_sistema(dossie, ps, [])
        self.assertEqual(len(sis), 1)
        self.assertEqual(sis[0]["classe"], "indicio")
        self.assertEqual(sis[0]["agenteNome"], "Regras automáticas")
        self.assertIn(alertas[0]["id"], sis[0]["referencias"])
        self.assertIn("r0", sis[0]["referencias"])
        self.assertTrue(sis[0]["titulo"].startswith("Contrato com fornecedor sancionado"))


if __name__ == "__main__":
    unittest.main()
