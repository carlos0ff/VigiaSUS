"""Coletores das fontes do catálogo (coletores_plataforma.py), com banco e rede simulados."""
import json
import unittest
from unittest.mock import patch

import coletores_plataforma as cp


class Cursor:
    def __init__(self, banco):
        self.banco = banco
        self._um = None

    def __enter__(self):
        return self

    def __exit__(self, *a):
        return False

    def execute(self, sql, params=None):
        self.banco.sql.append((sql, params))
        if sql.startswith("SELECT id FROM fontes_dados"):
            self._um = (7,) if params[0] in self.banco.catalogo else None
        elif "RETURNING id" in sql:
            self._um = (99,)
        elif "pg_try_advisory_lock" in sql:
            self._um = (True,)

    def executemany(self, sql, linhas):
        self.banco.registros.extend(linhas)

    def fetchone(self):
        return self._um


class Banco:
    def __init__(self, catalogo=("ibge-ipca",)):
        self.catalogo, self.sql, self.registros, self.commits, self.rollbacks = set(catalogo), [], [], 0, 0

    def cursor(self):
        return Cursor(self)

    def commit(self):
        self.commits += 1

    def rollback(self):
        self.rollbacks += 1

    def status(self):
        return [p for s, p in self.sql if s.startswith("UPDATE fontes_dados")]


class Resposta:
    def __init__(self, dados, url="https://servicodados.ibge.gov.br/x"):
        self.dados, self.url, self.content = dados, url, json.dumps(dados).encode()

    def json(self):
        return self.dados


SIDRA = [{"id": "63", "variavel": "IPCA - Variação mensal", "unidade": "%", "resultados": [{
    "classificacoes": [], "series": [{"localidade": {"id": "1", "nivel": {"id": "N1", "nome": "Brasil"}, "nome": "Brasil"},
                                      "serie": {"202609": "0.48", "202610": "0.09"}}]}]}]


class ColetoresTest(unittest.TestCase):
    def test_sidra_vira_uma_linha_por_periodo(self):
        with patch.object(cp, "_get", return_value=Resposta(SIDRA)):
            origem, bruto, linhas, chaves, periodo = cp.ibge_ipca()
        self.assertEqual(len(linhas), 2)
        self.assertEqual(linhas[1]["periodo"], "202610")
        self.assertEqual(linhas[1]["valor"], "0.09")
        self.assertEqual(len(set(chaves)), 2)
        self.assertEqual(periodo, "2026")

    def test_execucao_grava_resposta_registros_e_status(self):
        banco = Banco()
        coletor = lambda: ("https://origem", b"bruto", [{"a": 1}, {"a": 1}, {"a": 2}], ["k1", "k1", "k2"], "2026")
        r = cp.executar("ibge-ipca", banco, coletor)
        self.assertEqual(r["status"], "CONCLUIDA")
        self.assertEqual(r["registros"], 2)                      # chave repetida não duplica
        self.assertEqual([x[1] for x in banco.registros], ["k1", "k2"])
        resposta = next(p for s, p in banco.sql if s.startswith("INSERT INTO fonte_respostas"))
        self.assertEqual(len(resposta[3]), 64)                    # SHA-256 da resposta original
        self.assertTrue(any("status='ATIVA'" in s for s, _ in banco.sql))

    def test_falha_marca_com_falha_e_desfaz_registros(self):
        banco = Banco()

        def quebra():
            raise RuntimeError("origem fora do ar")
        r = cp.executar("ibge-ipca", banco, quebra)
        self.assertEqual(r["status"], "FALHA")
        self.assertIn("origem fora do ar", r["erro"])
        self.assertEqual(banco.rollbacks, 1)
        self.assertTrue(any("status='COM_FALHA'" in s for s, _ in banco.sql))
        self.assertEqual(banco.registros, [])

    def test_resposta_vazia_e_falha(self):
        r = cp.executar("ibge-ipca", Banco(), lambda: ("u", b"", [], [], ""))
        self.assertEqual(r["status"], "FALHA")

    def test_fonte_fora_do_catalogo(self):
        with self.assertRaises(KeyError):
            cp.executar("nao-existe", Banco(), lambda: None)

    def test_reafirmar_reflete_listas_importadas(self):
        banco = Banco()
        cp.reafirmar(banco, {"ceis": dict(registros=23548, verificadoEm=1796143127), "cnep": dict(registros=0)})
        atualizadas = [p[-1] for s, p in banco.sql if s.startswith("UPDATE fontes_dados SET status='ATIVA', registros")]
        self.assertEqual(atualizadas, ["cgu-ceis"])               # base sem registros não é marcada

    def test_chave_longa_vira_hash(self):
        self.assertEqual(len(cp._chave("x" * 100)), 64)
        self.assertEqual(cp._chave("a", 1), "a|1")


class ComChaveTest(unittest.TestCase):
    def test_sem_chave_nao_roda_e_avisa_no_catalogo(self):
        import os
        with patch.dict(os.environ, {"TRANSPARENCIA_API_KEY": "", "DATAJUD_API_KEY": "", "DADOSGOV_API_TOKEN": ""}):
            self.assertNotIn("cgu-contratos", cp.disponiveis())
            self.assertIn("rfb-qsa", cp.disponiveis())          # recortes da fase 3 não dependem de chave
            self.assertNotIn("rfb-estabelecimentos", cp.disponiveis())  # 5,5 GB/mês: só se ligado
            banco = Banco()
            cp.reafirmar(banco, {})
            avisos = [p for s, p in banco.sql if "ultima_mensagem_erro=%s WHERE codigo=%s" in s]
            self.assertIn(("cgu-contratos"), [p[1] for p in avisos])
            self.assertTrue(all("Aguardando chave" in p[0] for p in avisos))
        with patch.dict(os.environ, {"TRANSPARENCIA_API_KEY": "segredo"}):
            self.assertIn("cgu-contratos", cp.disponiveis())

    def test_cgu_pagina_ate_vazio_e_chave_so_no_cabecalho(self):
        import os
        chamadas = []

        class R:
            def __init__(self, url, dados):
                self.url, self.dados, self.content = url, dados, json.dumps(dados).encode()

            def json(self):
                return self.dados

        def falso(url, params=None, headers=None):
            chamadas.append((url, params, headers))
            pagina = params["pagina"]
            return R(f"{url}?pagina={pagina}", [{"id": pagina}] if pagina <= 2 else [])
        with patch.dict(os.environ, {"TRANSPARENCIA_API_KEY": "segredo"}), patch.object(cp, "_get", falso), \
                patch.object(cp.time, "sleep", lambda s: None):
            origem, bruto, linhas, chaves, periodo = cp.cgu_ceaf()
        self.assertEqual([l["id"] for l in linhas], [1, 2])
        self.assertEqual(len(chamadas), 3)
        self.assertEqual(chamadas[0][2]["chave-api-dados"], "segredo")
        self.assertNotIn("segredo", origem)
        self.assertNotIn(b"segredo", bruto)


if __name__ == "__main__":
    unittest.main()
