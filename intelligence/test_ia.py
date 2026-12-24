import json
import os
import unittest
from unittest.mock import patch

from ia import contexto, sintetizar, validar

AMBIENTE = {"INTELLIGENCE_AI_URL": "http://local", "INTELLIGENCE_AI_MODEL": "teste"}


def resposta(achados, diligencias=()):
    return {"response": json.dumps({"achados": achados, "diligencias": list(diligencias)})}


class ValidacaoTest(unittest.TestCase):
    def test_fato_sem_referencia_valida_vira_inconclusivo(self):
        bruto = json.dumps({"achados": [{"classe": "fato", "texto": "Pagamento acima do contrato.", "referencias": ["x9"]}],
                            "diligencias": []})
        achados, _, descartes = validar(bruto, {"a1"})
        self.assertEqual(achados[0]["classe"], "inconclusivo")
        self.assertEqual(achados[0]["referencias"], [])
        self.assertEqual(len(descartes), 2)

    def test_referencias_validas_sao_mantidas(self):
        bruto = json.dumps({"achados": [{"classe": "indicio", "texto": "Concentração no credor.", "referencias": ["a1", "zz"]}],
                            "diligencias": ["Obter as ordens bancárias."]})
        achados, diligencias, _ = validar(bruto, {"a1"})
        self.assertEqual(achados, [{"classe": "indicio", "texto": "Concentração no credor.", "referencias": ["a1"]}])
        self.assertEqual(diligencias, ["Obter as ordens bancárias."])

    def test_imputacao_de_crime_e_bloqueada(self):
        for texto in ("A empresa é criminosa.", "Houve fraude comprovada no contrato.", "O gestor desviou recursos."):
            achados, _, descartes = validar(json.dumps({"achados": [{"classe": "fato", "texto": texto, "referencias": ["a1"]}],
                                                        "diligencias": []}), {"a1"})
            self.assertEqual(achados, [], texto)
            self.assertIn("imputa", descartes[0]["motivo"])

    def test_classe_desconhecida_vira_inconclusivo(self):
        achados, _, _ = validar(json.dumps({"achados": [{"classe": "certeza", "texto": "x", "referencias": ["a1"]}],
                                            "diligencias": []}), {"a1"})
        self.assertEqual(achados[0]["classe"], "inconclusivo")

    def test_resposta_fora_do_formato_e_preservada_como_inconclusiva(self):
        achados, _, descartes = validar("texto livre", {"a1"})
        self.assertEqual(achados[0]["classe"], "inconclusivo")
        self.assertEqual(descartes[0]["motivo"], "resposta fora do formato estruturado")


class SinteseTest(unittest.TestCase):
    def estado(self):
        registros = [dict(id=f"r{i}", tipo="PAGAMENTO", evidencia="e1", cpf="123.456.789-00", nome="FULANO DE TAL")
                     for i in range(3)]
        alertas = [dict(id="al1", tipo="CONCENTRACAO", categoria="financeiro", classificacao="indício",
                        descricao="Um credor recebeu metade.", valor="100.00", confianca="baixo",
                        diligencia="Avaliar mercado.", documentos=["r0", "r1"])]
        return dict(objeto="Pagamentos do fundo", registros=registros, alertas=alertas,
                    sincronizacoes=[dict(fonte="pncp")], orcamento=[])

    def test_contexto_nao_leva_dados_pessoais(self):
        ctx = json.dumps(contexto(self.estado()), ensure_ascii=False)
        self.assertNotIn("123.456.789-00", ctx)
        self.assertNotIn("FULANO", ctx)
        self.assertIn("CONCENTRACAO", ctx)

    def test_etapas_e_referencias(self):
        respostas = [
            resposta([{"classe": "fato", "texto": "Três pagamentos documentados.", "referencias": ["r0", "r1", "r2"]}]),
            resposta([{"classe": "indicio", "texto": "Concentração em um credor.", "referencias": ["al1", "r0"]}],
                     ["Comparar com o mercado."]),
            resposta([{"classe": "indicio", "texto": "Pagamentos concentrados em um credor.", "referencias": ["al1", "inventada"]}],
                     ["Comparar com o mercado."]),
        ]
        with patch.dict(os.environ, AMBIENTE), patch("requests.post") as post:
            post.return_value.json.side_effect = respostas
            draft = sintetizar(self.estado())
        self.assertEqual(post.call_count, 3)
        self.assertEqual(draft["situacao"], "rascunho para revisão")
        self.assertEqual(draft["sinteseFinal"]["grupos"], [1, 2])
        self.assertEqual(draft["sinteseFinal"]["achados"][0]["referencias"], ["al1"])
        self.assertTrue(any(d["motivo"] == "referências inexistentes no lote" for d in draft["descartes"]))
        enviado = str(post.call_args_list)
        self.assertNotIn("123.456.789-00", enviado)
        self.assertNotIn("FULANO", enviado)
        self.assertIn("analista de auditoria", enviado)
        self.assertIn("orçamento não executado não é dinheiro desviado", enviado)


if __name__ == "__main__":
    unittest.main()
