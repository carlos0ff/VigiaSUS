import base64
import hashlib
import io
import json
import os
import tempfile
import unittest
from unittest.mock import patch

from app import application
from connectors import Obras, PNCP, Siconfi
from storage import Store
from investigations import synthesis
from receita import Receita
from connectors import Datajud, Transparencia
import zipfile
from unittest.mock import MagicMock

class EndpointTest(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.path=self.tmp.name+"/db"
        self.key=base64.b64encode(os.urandom(32)).decode()
        salt=os.urandom(16)
        u=dict(salt=salt.hex(),hash=hashlib.pbkdf2_hmac("sha256",b"teste",salt,600000).hex())
        users={r:dict(u,role=r) for r in ("analista","leitor","revisor")}
        env=patch.dict(os.environ,dict(INTELLIGENCE_KEY=self.key,INTELLIGENCE_DB=self.path,INTELLIGENCE_USERS=json.dumps(users)))
        env.start()
        self.addCleanup(env.stop)
        self.cookie=""

    def call(self,path,body=None,method=None):
        raw=json.dumps(body).encode() if body is not None else b""
        env=dict(PATH_INFO="/api/intelligence"+path,REQUEST_METHOD=method or ("POST" if raw else "GET"),
                 HTTP_COOKIE=self.cookie,CONTENT_LENGTH=str(len(raw)),CONTENT_TYPE="application/json",
                 HTTP_X_REQUESTED_WITH="VigiaSUS")
        env["wsgi.input"]=io.BytesIO(raw)
        status=[]
        def start(s,headers):
            status.append(int(s.split()[0]))
            for k,v in headers:
                if k=="Set-Cookie":
                    self.cookie=v.split(";")[0]
        return status,json.loads(b"".join(application(env,start)))

    def login(self,role):
        status,_=self.call("/login",dict(usuario=role,senha="teste"))
        self.assertEqual(status,[200])

    def test_public_queries_use_official_sources_and_separate_storage(self):
        with patch.dict(os.environ, {"INTELLIGENCE_USERS": ""}):
            self.assertEqual(self.call("/public/sources")[0], [200])
            spec=dict(fonte="obrasgov",filtros=dict(projeto="XYZ"))
            response=("https://api-publica.obrasgov.gestao.gov.br/obras/projeto-investimento", b'{"data":[{"id_projeto_investimento":"XYZ"}],"total_pages":1}')
            with patch.object(Obras,"fetch",return_value=response) as fetch:
                status,r=self.call("/public/analyze",spec)
                self.assertEqual(status,[200],r)
                self.assertEqual(self.call("/public/analyze",spec)[1]["id"],r["id"])
                self.assertEqual(fetch.call_count,1)
            self.assertEqual(r["registros"][0]["registro"],"XYZ")
            self.assertEqual(r["evidencias"][0]["origem"],response[0])
            self.assertEqual(self.call("/public/cases/"+r["id"])[0],[200])
            self.assertEqual(self.call("/public/analyze",dict(spec,documentos=[{}]))[0],[400])
            self.assertEqual(self.call("/cases")[0],[401])
        self.login("analista")
        self.assertEqual(self.call("/cases")[1],[])

    def test_evidence_analysis_and_review(self):
        self.assertEqual(self.call("/cases")[0],[401])
        self.login("analista")
        docs=[]
        for i,(kind,v) in enumerate([("ORCAMENTO_ATUALIZADO","200"),("EMPENHO","160"),("LIQUIDACAO","100"),("PAGAMENTO","65"),("PAGAMENTO","65")]):
            r=dict(tipo=kind,registro=str(i),orgao="SEC",fornecedor="11.111.111/0001-00",
                   contrato="ABC",data="2025-12-31",valor=v,documento="NF-01")
            docs.append(dict(origem="documento local",original=dict(r),registro=r))
        d=dict(investigacao="caso",objeto="Execução documentada",documentos=docs)
        status,r=self.call("/analyze",d)
        self.assertEqual(status,[200],r)
        inc=r["orcamento"][0]["indicadores"]
        self.assertEqual((inc["SALDO_DOTACAO"],inc["EXECUCAO_FINANCEIRA_PERCENTUAL"],inc["RESTOS_A_PAGAR"]),("40.00","65.00",None))
        self.assertEqual({a["tipo"] for a in r["alertas"]},{"POSSIVEL_DUPLICIDADE","PAGO_ACIMA_LIQUIDACAO"})
        self.assertEqual(len(r["relatorio"]),19)
        ref=r["evidencias"][0]
        ep="/cases/caso/evidence/"+ref["id"]
        original=self.call(ep)[1]
        self.assertEqual(hashlib.sha256(base64.b64decode(original["base64"])).hexdigest(),ref["sha256"])
        self.assertEqual(self.call("/analyze",d)[0],[409])
        self.login("leitor")
        masked=self.call("/cases/caso")[1]
        self.assertNotIn("11111111000100",json.dumps(masked))
        self.assertEqual(self.call(ep)[0],[403])
        self.assertEqual(self.call("/analyze",d)[0],[403])
        self.login("revisor")
        status,new=self.call("/cases/caso/review",dict(versaoBase=1,alerta=r["alertas"][0]["id"],decisao="diligenciar",justificativa="Solicitar ordens"))
        self.assertEqual((status,new["versao"]),([200],2))
        self.assertEqual(self.call("/cases/caso/versions/1")[1]["revisoes"],{})
        self.assertEqual(self.call("/dashboard")[1]["despesas"],"130.00")
        with open(self.path,"rb") as f:
            self.assertNotIn(b"NF-01",f.read())

    def test_pagination_failure_rolls_back(self):
        self.login("analista")
        with patch.object(Obras,"fetch",side_effect=[("url",b'{"data":[{"id_projeto_investimento":"A"}],"total_pages":2}'),("url",b'{}')]):
            status,_=self.call("/analyze",dict(investigacao="teste",objeto="Obras",consultas=[dict(fonte="obrasgov",filtros=dict(projeto="A"))]))
        self.assertNotEqual(status,[200])
        self.assertEqual(self.call("/cases")[1],[])

    def test_replay_and_changed_snapshot(self):
        self.login("analista")
        d=dict(investigacao="teste",objeto="Obras",consultas=[dict(fonte="obrasgov",filtros=dict(projeto="A"))])
        for i,title in enumerate(("Obra 1","Obra 1","Obra 2")):
            with patch.object(Obras,"fetch",return_value=("url",json.dumps(dict(data=[dict(id_projeto_investimento="A",desc_nome=title)],total_pages=1)).encode())):
                status,r=self.call("/analyze",dict(d,versaoBase=i))
            self.assertEqual(status,[200],r)
            self.assertEqual(len(r["registros"]),1)
            self.assertEqual(r["registros"][0]["descricao"],title)
        self.assertEqual(len(r["evidencias"]),2)

    def test_circular_payments_are_a_lead_without_a_loss_amount(self):
        self.login("analista")
        docs=[]
        for src,dst,day,v in [("A","B","2025-01-02","42"),("B","A","2025-01-05","42.00")]:
            record=dict(tipo="PAGAMENTO",registro=src,valor=v,data=day,pagador=src,beneficiario=dst,documento=src)
            docs.append(dict(origem="comprovante "+src,original=record,registro=record))
        status,state=self.call("/analyze",dict(investigacao="fluxo",objeto="Análise de fluxo",documentos=docs))
        self.assertEqual(status,[200])
        alert=state["alertas"][0]
        self.assertEqual(alert["tipo"],"FLUXO_FINANCEIRO_CIRCULAR")
        self.assertIsNone(alert["valor"])
        self.assertEqual(len(alert["evidencias"]),2)

    def test_authenticated_sources_keep_keys_on_server(self):
        self.login("analista")
        with patch.dict(os.environ,{"DATAJUD_API_KEY":"credencial-teste","TRANSPARENCIA_API_KEY":"chave-teste"}):
            proc="0"*20
            hit={"_id":"abc","_source":{"numeroProcesso":proc}}
            with patch.object(Datajud,"fetch",return_value=("cnj",json.dumps({"hits":{"hits":[hit]}}).encode())) as mock:
                status,state=self.call("/analyze",dict(investigacao="proc",objeto="Processo",
                         consultas=[dict(fonte="datajud",filtros=dict(tribunal="tjsp",processo=proc))]))
                self.assertEqual(status,[200])
                self.assertEqual(mock.call_args.kwargs["headers"]["Authorization"],"APIKey credencial-teste")
                self.assertNotIn("credencial-teste",json.dumps(state))
            with patch.object(Transparencia,"fetch",side_effect=[("p1",b'[{"id":32,"valorFinalCompra":"1.234,50"}]'),("p2",b'[]')]) as mock:
                status,state=self.call("/analyze",dict(investigacao="cgu",objeto="Contratos",
                         consultas=[dict(fonte="transparencia",filtros=dict(orgao="36000",inicio="2025-01-01",fim="2025-01-10"))]))
                self.assertEqual(status,[200])
                self.assertEqual(state["registros"][0]["valor"],"1234.50")
                self.assertEqual(mock.call_count,2)

    def test_receita_keeps_selected_lines_and_archive_digest(self):
        self.login("analista")
        buf=io.BytesIO()
        with zipfile.ZipFile(buf,"w") as z:
            z.writestr("EMPRESAS","00000001;Empresa A\n00000002;Empresa B\n")
        response=MagicMock(status_code=200)
        response.iter_content.return_value=[buf.getvalue()]
        with patch("requests.Session.get") as fetch:
            fetch.return_value.__enter__.return_value=response
            status,state=self.call("/analyze",dict(investigacao="rfb",objeto="Cadastro",
                         consultas=[dict(fonte="receita-cnpj",filtros=dict(competencia="2026-10",raiz="00000001",arquivo="Empresas",parte="0"))]))
            self.assertEqual(status,[200],state)
            self.assertEqual([r["nome"] for r in state["registros"]],["EMPRESA A"])
            evidence=self.call("/cases/rfb/evidence/"+state["evidencias"][0]["id"])[1]
            excerpt=json.loads(base64.b64decode(evidence["base64"]))
            self.assertEqual(excerpt["sha256Zip"],hashlib.sha256(buf.getvalue()).hexdigest())
            self.assertEqual(excerpt["linhas"],[[1,"00000001;Empresa A\n"]])

    def test_ai_groups_and_summarizes_without_personal_documents(self):
        rows=[dict(id=str(i),tipo="DOCUMENTO",evidencia=str(i),cpf="123.456.789-00") for i in range(41)]
        with patch.dict(os.environ,{"INTELLIGENCE_AI_URL":"http://local","INTELLIGENCE_AI_MODEL":"teste"}),patch("requests.post") as post:
            post.return_value.json.return_value={"response":"síntese"}
            draft=synthesis(dict(registros=rows,alertas=[]))
            self.assertEqual(post.call_count,3)
            self.assertEqual(draft["sinteseFinal"]["grupos"],[1,2])
            self.assertEqual(sum(len(g["referencias"]) for g in draft["grupos"]),41)
            self.assertNotIn("123.456.789-00",str(post.call_args_list))

if __name__=="__main__":
    unittest.main()
