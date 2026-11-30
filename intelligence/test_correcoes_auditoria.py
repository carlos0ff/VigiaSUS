"""Correções da auditoria de 24/11/2026 (docs/auditoria-tecnica-2026-11-24.md): S4 e D1."""
import base64
import io
import json
import os
import sqlite3
import tempfile
import time
import unittest

from app import application
from storage import Store
import test_intelligence


class LimiteLoginTest(unittest.TestCase):
    setUp = test_intelligence.EndpointTest.setUp  # só o ambiente de usuários; não herda os testes de EndpointTest

    def login_de(self, ip, senha):
        raw = json.dumps(dict(usuario="analista", senha=senha)).encode()
        env = dict(PATH_INFO="/api/intelligence/login", REQUEST_METHOD="POST", REMOTE_ADDR="172.18.0.5",
                   HTTP_X_REAL_IP=ip, CONTENT_LENGTH=str(len(raw)), CONTENT_TYPE="application/json",
                   HTTP_X_REQUESTED_WITH="VigiaSUS")
        env["wsgi.input"] = io.BytesIO(raw)
        status = []
        b"".join(application(env, lambda s, h: status.append(int(s.split()[0]))))
        return status[0]

    def test_bloqueio_vale_por_cliente_e_nao_por_proxy(self):
        # Todos chegam pelo mesmo REMOTE_ADDR (o nginx); só o cliente que errou é bloqueado.
        for _ in range(20):
            self.assertEqual(self.login_de("203.0.113.1", "errada"), 401)
        self.assertEqual(self.login_de("203.0.113.1", "teste"), 429)
        self.assertEqual(self.login_de("203.0.113.2", "teste"), 200)

    def test_login_bem_sucedido_nao_consome_o_limite(self):
        for _ in range(21):
            self.assertEqual(self.login_de("203.0.113.3", "teste"), 200)


class ExpurgoTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.path = self.tmp.name + "/db"
        self.key = base64.b64encode(os.urandom(32)).decode()

    def test_caso_antigo_com_versao_recente_nao_expira(self):
        store = Store(self.path, self.key)
        antigo = int(time.time()) - 400 * 86400
        with store.transaction():
            store.save("ativo", dict(id="ativo"), 0)
            store.save("parado", dict(id="parado"), 0)
            store.db.execute("UPDATE cases SET created=?", (antigo,))
            store.db.execute("UPDATE cases SET updated=? WHERE id='parado'", (antigo,))
        store.purge(365)
        self.assertEqual([r[0] for r in store.db.execute("SELECT id FROM cases")], ["ativo"])
        self.assertEqual(store.version("ativo")["versao"], 1)
        store.close()

    def test_nova_versao_renova_o_prazo(self):
        store = Store(self.path, self.key)
        antigo = int(time.time()) - 400 * 86400
        with store.transaction():
            store.save("c", dict(id="c"), 0)
            store.db.execute("UPDATE cases SET created=?,updated=?", (antigo, antigo))
            store.save("c", dict(id="c"), 1)
        store.purge(365)
        self.assertEqual(store.version("c")["versao"], 2)
        store.close()

    def test_migracao_de_banco_antigo_nao_apaga_casos(self):
        antigo = int(time.time()) - 400 * 86400
        db = sqlite3.connect(self.path)
        db.execute("CREATE TABLE cases(id TEXT PRIMARY KEY, created INTEGER NOT NULL)")
        db.execute("INSERT INTO cases VALUES('legado',?)", (antigo,))
        db.commit()
        db.close()
        store = Store(self.path, self.key)
        store.purge(365)
        self.assertEqual([r[0] for r in store.db.execute("SELECT id FROM cases")], ["legado"])
        store.close()
        Store(self.path, self.key).close()  # reabrir não migra de novo


if __name__ == "__main__":
    unittest.main()
