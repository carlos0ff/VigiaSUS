"""Persistência do núcleo investigativo. Uma conexão por requisição."""
import base64
import hashlib
import json
import os
import sqlite3
import time
from contextlib import contextmanager
from pathlib import Path

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

SCHEMA = """
CREATE TABLE IF NOT EXISTS cases(id TEXT PRIMARY KEY, created INTEGER NOT NULL, updated INTEGER);
CREATE TABLE IF NOT EXISTS versions(case_id TEXT, version INTEGER, payload BLOB NOT NULL,
 PRIMARY KEY(case_id,version), FOREIGN KEY(case_id) REFERENCES cases(id) ON DELETE CASCADE);
CREATE TABLE IF NOT EXISTS evidence(case_id TEXT, id TEXT, payload BLOB NOT NULL,
 PRIMARY KEY(case_id,id), FOREIGN KEY(case_id) REFERENCES cases(id) ON DELETE CASCADE);
CREATE TABLE IF NOT EXISTS audit(id INTEGER PRIMARY KEY, ts INTEGER, actor TEXT, event TEXT, case_id TEXT);
CREATE TABLE IF NOT EXISTS cache(scope TEXT PRIMARY KEY, ts INTEGER, payload BLOB);
CREATE TABLE IF NOT EXISTS throttle(source TEXT PRIMARY KEY, next REAL);
CREATE TABLE IF NOT EXISTS ia_analises(
 id TEXT PRIMARY KEY, case_id TEXT NOT NULL, versao INTEGER NOT NULL, foco TEXT NOT NULL, status TEXT NOT NULL,
 etapa TEXT, progresso INTEGER NOT NULL DEFAULT 0, criado INTEGER NOT NULL, iniciado INTEGER, finalizado INTEGER,
 heartbeat INTEGER, tentativas INTEGER NOT NULL DEFAULT 0, erro TEXT, ator TEXT, modelo TEXT, resultado BLOB,
 FOREIGN KEY(case_id) REFERENCES cases(id) ON DELETE CASCADE);
CREATE INDEX IF NOT EXISTS idx_ia_analises_status ON ia_analises(status, criado);
CREATE INDEX IF NOT EXISTS idx_ia_analises_caso ON ia_analises(case_id, criado);
CREATE TABLE IF NOT EXISTS response_history(
 id INTEGER PRIMARY KEY, ts INTEGER NOT NULL, source TEXT NOT NULL, scope TEXT NOT NULL, status INTEGER NOT NULL);
"""

def encode(value):
    return json.dumps(value, ensure_ascii=False, allow_nan=False, separators=(",", ":"), sort_keys=True).encode()

class Store:
    def __init__(self, path, key):
        Path(path).parent.mkdir(parents=True, exist_ok=True)
        self.db = sqlite3.connect(path, timeout=20)
        self.db.execute("PRAGMA foreign_keys=ON")
        self.db.executescript(SCHEMA)
        if "updated" not in self._colunas_cases():
            # Bancos anteriores só tinham a data de criação, e o expurgo apagava casos
            # ativos. Sem saber a última alteração dos casos existentes, conta-se a partir
            # de agora: nenhum caso é apagado por causa da migração.
            # Vários processos abrem o banco ao mesmo tempo: a checagem se repete dentro
            # da transação (BEGIN IMMEDIATE), e só o primeiro altera a tabela.
            with self.transaction():
                if "updated" not in self._colunas_cases():
                    self.db.execute("ALTER TABLE cases ADD COLUMN updated INTEGER")
                    self.db.execute("UPDATE cases SET updated=unixepoch()")
        self.cipher = AESGCM(base64.b64decode(key, validate=True))

    def _colunas_cases(self):
        return {c[1] for c in self.db.execute("PRAGMA table_info(cases)")}

    def close(self):
        self.db.close()

    def seal(self, key, data):
        iv = os.urandom(12)
        return iv + self.cipher.encrypt(iv, data, key.encode())

    def open(self, key, data):
        return self.cipher.decrypt(data[:12], data[12:], key.encode())

    @contextmanager
    def transaction(self):
        self.db.execute("BEGIN IMMEDIATE")
        with self.db:
            yield

    def log(self, actor, action, case):
        self.db.execute("INSERT INTO audit(ts,actor,event,case_id) VALUES(?,?,?,?)",
                        (int(time.time()), actor, action, case))

    def evidence(self, case, origin, raw):
        digest = hashlib.sha256(raw).hexdigest()
        ref = hashlib.sha256(encode([origin, digest])).hexdigest()
        self.db.execute("INSERT OR IGNORE INTO evidence VALUES(?,?,?)",
                        (case, ref, self.seal(case + ref, raw)))
        return {"id": ref, "origem": origin, "sha256": digest, "coletadoEm": int(time.time())}

    def read_evidence(self, case, ref):
        row = self.db.execute("SELECT payload FROM evidence WHERE case_id=? AND id=?", (case, ref)).fetchone()
        if not row:
            raise KeyError("Evidência inexistente")
        return self.open(case + ref, row[0])

    def version(self, case, number=None):
        if number is None:
            row = self.db.execute("SELECT version,payload FROM versions WHERE case_id=? ORDER BY version DESC LIMIT 1",(case,)).fetchone()
        else:
            row = self.db.execute("SELECT version,payload FROM versions WHERE case_id=? AND version=?", (case,number)).fetchone()
        if row:
            n, blob = row
            return json.loads(self.open(f"{case}/{n}", blob))
        raise KeyError("Versão inexistente")

    def save(self, case, obj, expected):
        current = self.db.execute("SELECT MAX(version) FROM versions WHERE case_id=?", (case,)).fetchone()[0] or 0
        if current != expected:
            raise Conflict("A investigação mudou. Recarregue a versão atual.")
        now = int(time.time())
        self.db.execute("INSERT OR IGNORE INTO cases(id,created,updated) VALUES(?,?,?)", (case,now,now))
        self.db.execute("UPDATE cases SET updated=? WHERE id=?", (now,case))
        n = current + 1
        obj.update(versao=n, atualizadoEm=int(time.time()))
        self.db.execute("INSERT INTO versions VALUES(?,?,?)", (case,n,self.seal(f"{case}/{n}",encode(obj))))
        return obj

    def cached(self, scope, ttl):
        row = self.db.execute("SELECT payload FROM cache WHERE scope=? AND ts>=?", (scope,time.time()-ttl)).fetchone()
        if row:
            return self.open(scope, row[0])

    def remember(self, scope, raw):
        with self.transaction():
            self.db.execute("INSERT OR REPLACE INTO cache VALUES(?,?,?)",(scope,int(time.time()),self.seal(scope,raw)))

    def response(self, source, scope, status):
        with self.transaction():
            self.db.execute("INSERT INTO response_history(ts,source,scope,status) VALUES(unixepoch(),?,?,?)",(source,scope,status))

    def wait_turn(self, source, interval):
        with self.transaction():
            row = self.db.execute("SELECT next FROM throttle WHERE source=?",(source,)).fetchone()
            now = time.time()
            start = max(row[0], now) if row else now
            if start - now > 20:
                raise RuntimeError("Fonte temporariamente ocupada")
            self.db.execute("INSERT OR REPLACE INTO throttle VALUES(?,?)",(source,start+interval))
        time.sleep(max(start-time.time(),0))

    def purge(self, days):
        cutoff = int(time.time()) - days*86400
        with self.transaction():
            self.db.execute("DELETE FROM cache WHERE ts<?",(int(time.time())-3600,))
            # Pela última versão salva, não pela criação: caso em andamento não expira.
            self.db.execute("DELETE FROM cases WHERE COALESCE(updated,created)<?",(cutoff,))
            self.db.execute("DELETE FROM audit WHERE ts<?",(cutoff,))
            self.db.execute("DELETE FROM response_history WHERE ts<?",(cutoff,))

class Conflict(Exception):
    pass
