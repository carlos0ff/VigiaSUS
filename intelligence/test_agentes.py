"""Equipe de agentes (agentes.py) e fila de análises (analises_ia.py), com o modelo simulado."""
import io
import json
import re
import os
import unittest
from unittest.mock import patch

import requests

import test_intelligence
from analises_ia import processar_proximo
from app import application

AMBIENTE_IA = {"INTELLIGENCE_AI_URL": "http://ollama.local", "INTELLIGENCE_AI_MODEL": "teste"}
CNPJ = "11222333000181"


def documentos():
    base = dict(orgao="SECRETARIA DE SAUDE", fornecedor="11.222.333/0001-81", contrato="CT-1", nome="ACME LTDA")
    regs = [
        dict(base, tipo="CONTRATO", registro="c1", data="2025-01-10", valor="1000.00"),
        dict(base, tipo="PAGAMENTO", registro="p1", data="2025-02-01", valor="900.00", documento="NF1"),
        dict(base, tipo="PAGAMENTO", registro="p2", data="2025-03-01", valor="600.00", documento="NF2"),
        dict(tipo="SOCIO", registro="s1", raiz="11222333", socio="12345678909", nome="JOAO DA SILVA",
             dataVinculo="20240105", descricao="Sócio JOAO DA SILVA, CPF 123.456.789-09"),
    ]
    return [dict(origem="documento local", original=dict(r), registro=r) for r in regs]


class ModeloFalso:
    """Responde como cada agente, a partir do lote que recebeu."""

    def __init__(self, falhar=()):
        self.chamadas = []
        self.falhar = set(falhar)

    def __call__(self, sistema, usuario, esquema, limite, cfg):
        self.chamadas.append((sistema, usuario))
        # Os agentes têm nome ("Você é Lisbeth, o Agente 1 — ..."): o simulador identifica pelo número.
        agente = "Você é o Agente " + re.search(r"Agente (\d)", sistema).group(1)
        if agente in self.falhar:
            raise requests.ConnectionError("modelo fora do ar")
        if "Agente 5" in agente:
            ids = [a["id"] for a in json.loads(usuario.split("Achados (JSON): ", 1)[1])]
            return json.dumps(dict(
                avaliacoes=[dict(achado=ids[0], parecer="mantido", classeSugerida="fato", motivo="Registro direto."),
                            dict(achado=ids[-1], parecer="rebaixado", classeSugerida="hipotese",
                                 motivo="Uma única fonte documental.")],
                contradicoes=[], lacunas=["Obter as notas fiscais originais."], diligencias=["Ouvir o fiscal do contrato."]))
        if "Agente 6" in agente:
            ids = [a["id"] for a in json.loads(usuario.split("Achados validados (JSON): ", 1)[1])]
            return json.dumps(dict(
                resumoExecutivo=f"Pagamentos acima do contratado [{ids[0]}].", contextualizacao="Contrato CT-1.",
                analiseFinanceira="Pago 1500 contra 1000 contratados.", analiseContratos="Um contrato.",
                analiseRelacionamentos="EMPRESA_001 tem PESSOA_001 como sócio.",
                padroesSuspeitos=[dict(titulo="Pagamento excedente", descricao="Ver achado.", achados=[ids[0]]),
                                  dict(titulo="Sem lastro", descricao="Inventado.", achados=["XYZ"])],
                conclusaoTecnica="O gestor desviou recursos.", recomendacoes=["Requisitar ordens bancárias."]))
        lote = json.loads(usuario.split("Dados (JSON): ", 1)[1])
        registros = [r["id"] for r in lote["registros"]]
        alertas = [a["id"] for a in lote["alertasCalculados"]]
        achados = []
        if registros:
            achados.append(dict(classe="fato", tipologia="pagamento_acima_contratado", titulo="Pagamentos superam o contrato",
                                texto="Soma paga excede o valor contratado.", justificativa="1500 > 1000.",
                                criticidade="alta", referencias=registros[:3], entidades=["EMPRESA_001.E1", "PESSOA_999"]))
        if alertas:
            achados.append(dict(classe="fato", tipologia="inexistente", titulo="Só alerta", texto="Apoiado só em alerta.",
                                justificativa="Alerta calculado.", criticidade="critica", referencias=alertas[:1]))
        achados.append(dict(classe="indicio", tipologia="sobrepreco", titulo="Referência inventada", texto="x",
                            justificativa="y", criticidade="media", referencias=["nao-existe"]))
        achados.append(dict(classe="fato", tipologia="sobrepreco", titulo="Imputação", texto="A empresa é criminosa.",
                            justificativa="z", criticidade="alta", referencias=registros[:1]))
        return json.dumps(dict(achados=achados, lacunas=["Sem notas fiscais."], diligencias=["Obter ordens bancárias."]))


class EquipeTest(unittest.TestCase):
    setUp = test_intelligence.EndpointTest.setUp
    login = test_intelligence.EndpointTest.login

    def call(self, path, body=None, method=None):
        caminho, _, consulta = path.partition("?")
        raw = json.dumps(body).encode() if body is not None else b""
        env = dict(PATH_INFO="/api/intelligence" + caminho, QUERY_STRING=consulta,
                   REQUEST_METHOD=method or ("POST" if raw else "GET"), HTTP_COOKIE=self.cookie,
                   CONTENT_LENGTH=str(len(raw)), CONTENT_TYPE="application/json", HTTP_X_REQUESTED_WITH="VigiaSUS")
        env["wsgi.input"] = io.BytesIO(raw)
        status = []

        def start(s, headers):
            status.append(int(s.split()[0]))
            for k, v in headers:
                if k == "Set-Cookie":
                    self.cookie = v.split(";")[0]
        return status, json.loads(b"".join(application(env, start)))

    def caso(self, docs=None):
        self.login("analista")
        status, r = self.call("/analyze", dict(investigacao="caso", objeto="Execução do contrato CT-1",
                                               documentos=docs or documentos()))
        self.assertEqual(status, [200], r)
        return r

    def processar(self, modelo):
        with patch.dict(os.environ, AMBIENTE_IA):
            return processar_proximo(self.path, self.key, chamar=modelo)

    def test_fluxo_completo_com_validacoes(self):
        self.caso()
        status, pedido = self.call("/ia/analises", dict(investigacao="caso"))
        self.assertEqual(status, [200], pedido)
        self.assertEqual(pedido["status"], "na_fila")
        # Pedido repetido em andamento não duplica.
        self.assertEqual(self.call("/ia/analises", dict(investigacao="caso"))[1]["id"], pedido["id"])

        modelo = ModeloFalso()
        self.assertEqual(self.processar(modelo), pedido["id"])
        self.assertIsNone(self.processar(modelo))  # fila vazia

        status, r = self.call("/ia/analises/" + pedido["id"])
        self.assertEqual(status, [200], r)
        self.assertEqual(r["status"], "concluida", r.get("erro"))
        rel = r["relatorio"]
        self.assertEqual([s["numero"] for s in rel["secoes"]], list(range(1, 16)))
        situacoes = {a["agente"]: a["situacao"] for a in rel["agentes"]}
        self.assertEqual(situacoes["lavagem"], "concluido")
        self.assertEqual(situacoes["evidencias"], "concluido")

        achados = rel["achados"]
        titulos = {a["titulo"]: a for a in achados}
        self.assertNotIn("Imputação", titulos)                          # imputação de crime descartada
        self.assertEqual(titulos["Só alerta"]["classe"], "indicio")      # fato só com alerta vira indício
        self.assertEqual(titulos["Só alerta"]["tipologia"], "outra")
        self.assertEqual(titulos["Referência inventada"]["classe"], "inconclusivo")
        self.assertEqual(titulos["Referência inventada"]["referencias"], [])
        fato = next(a for a in achados if a["titulo"] == "Pagamentos superam o contrato" and a["classe"] == "fato")
        self.assertNotIn("PESSOA_999", fato["entidades"])                # entidade inexistente removida
        self.assertTrue(all(a["criticidade"] != "alta" for a in achados if a["classe"] in ("hipotese", "inconclusivo")))
        # O agente 5 pode rebaixar, nunca promover.
        rebaixado = [a for a in achados if a.get("parecerEvidencias", {}).get("parecer") == "rebaixado"]
        self.assertTrue(rebaixado and all(a["classe"] in ("hipotese", "inconclusivo") for a in rebaixado))
        # Relator: padrão sem achado e conclusão que imputa conduta não passam.
        secoes = {s["numero"]: s for s in rel["secoes"]}
        self.assertEqual([p["titulo"] for p in secoes[9]["dados"]["padroes"]], ["Pagamento excedente"])
        self.assertIn("omitido", secoes[15]["texto"])
        self.assertTrue(any("imputa" in d["motivo"] for d in rel["descartes"]))
        # Cálculo demonstrável e evidência com origem e SHA-256.
        contrato = secoes[6]["dados"]["contratoVersusPago"][0]
        self.assertEqual(contrato["diferencaPagoContratado"], "500.00")
        self.assertIn("1500.00 − 1000.00", contrato["calculo"])
        evid = secoes[12]["dados"]["porAchado"][0]["evidencias"][0]
        self.assertEqual(evid["origem"], "documento local")
        self.assertTrue(evid["sha256"])
        # Data AAAAMMDD da RFB entra na linha do tempo.
        self.assertIn("2024-01-05", [e["data"] for e in secoes[10]["dados"]["eventos"]])
        # Analista vê a identidade restaurada.
        self.assertIn("ACME LTDA (11.222.333/0001-81)", json.dumps(rel, ensure_ascii=False))

        # Nada de nome, CPF ou CNPJ no que foi ao modelo.
        status, envio = self.call("/ia/analises/" + pedido["id"] + "/envio")
        self.assertEqual(status, [200])
        enviado = json.dumps(envio["envio"], ensure_ascii=False)
        for proibido in ("ACME", "JOAO", CNPJ, "11.222.333", "12345678909", "123.456.789"):
            self.assertNotIn(proibido, enviado)
        self.assertIn("EMPRESA_001", enviado)
        # Prompt dinâmico: tipologias sem dados declaradas como lacuna.
        financeiro = next(e for e in envio["envio"] if e["agente"] == "financeiro")["usuario"]
        self.assertIn("Execução do contrato CT-1", financeiro)
        self.assertIn("Tipologias SEM dados", financeiro)

        # Leitor: sem identidades nem origem das evidências, e sem acesso ao envio.
        self.login("leitor")
        r = self.call("/ia/analises/" + pedido["id"])[1]
        texto = json.dumps(r["relatorio"], ensure_ascii=False)
        for proibido in ("ACME", "JOAO", CNPJ, "documento local"):
            self.assertNotIn(proibido, texto)
        self.assertEqual(self.call("/ia/analises/" + pedido["id"] + "/envio")[0], [403])
        self.assertEqual(self.call("/ia/analises", dict(investigacao="caso"))[0], [403])
        self.assertEqual(len(self.call("/ia/analises?investigacao=caso")[1]), 1)

    def bruto(self, path):
        env = dict(PATH_INFO="/api/intelligence" + path, QUERY_STRING="", REQUEST_METHOD="GET", HTTP_COOKIE=self.cookie,
                   CONTENT_LENGTH="0", CONTENT_TYPE="", wsgi_input=None)
        env["wsgi.input"] = io.BytesIO(b"")
        resposta = {}

        def start(status, headers):
            resposta["status"], resposta["headers"] = int(status.split()[0]), dict(headers)
        corpo = b"".join(application(env, start))
        return resposta["status"], resposta["headers"], corpo

    def test_pdf_do_relatorio_e_pagina(self):
        # A página e seus arquivos abrem sem login, com CSP restritiva; os dados exigem sessão.
        status, h, corpo = self.bruto("/ia/painel")
        self.assertEqual(status, 200)
        self.assertTrue(h["Content-Type"].startswith("text/html"))
        self.assertIn("script-src 'self'", h["Content-Security-Policy"])
        self.assertIn(b"painel.js", corpo)
        self.assertEqual(self.bruto("/ia/painel.js")[1]["Content-Type"], "text/javascript; charset=utf-8")
        self.assertEqual(self.bruto("/ia/analises")[0], 401)

        self.caso()
        pedido = self.call("/ia/analises", dict(investigacao="caso"))[1]
        self.assertEqual(self.bruto("/ia/analises/" + pedido["id"] + "/pdf")[0], 409)  # ainda na fila
        self.processar(ModeloFalso())
        status, h, pdf = self.bruto("/ia/analises/" + pedido["id"] + "/pdf")
        self.assertEqual(status, 200)
        self.assertEqual(h["Content-Type"], "application/pdf")
        self.assertIn("attachment", h["Content-Disposition"])
        self.assertTrue(pdf.startswith(b"%PDF"))
        self.login("leitor")
        status, _, pdf_leitor = self.bruto("/ia/analises/" + pedido["id"] + "/pdf")
        self.assertEqual(status, 200)
        self.assertTrue(pdf_leitor.startswith(b"%PDF"))

    def test_visao_publica_sem_login_e_pseudonimizada(self):
        self.login("analista")
        status, r = self.call("/analyze", dict(investigacao="caso", objeto="Contratos da ACME LTDA (11.222.333/0001-81)",
                                               documentos=documentos()))
        self.assertEqual(status, [200], r)
        pessoa = self.call("/ia/analises", dict(investigacao="caso", foco=dict(tipo="empresa", valor=CNPJ)))[1]
        inteira = self.call("/ia/analises", dict(investigacao="caso"))[1]
        modelo = ModeloFalso()
        self.processar(modelo)
        self.processar(modelo)
        pendente = self.call("/ia/analises", dict(investigacao="caso"))[1]  # fica na fila
        self.cookie = ""  # sem login daqui em diante
        status, lista = self.call("/ia/publico/analises")
        self.assertEqual(status, [200])
        texto = json.dumps(lista, ensure_ascii=False)
        for proibido in ("ACME", CNPJ, "11.222.333", "analista"):
            self.assertNotIn(proibido, texto)
        concluida = next(a for a in lista if a["id"] == pessoa["id"])
        self.assertEqual(concluida["foco"], dict(tipo="empresa"))           # valor do alvo não aparece
        self.assertIn("EMPRESA_001", concluida["objeto"])                     # título mascarado
        self.assertEqual(next(a for a in lista if a["id"] == pendente["id"])["status"], "na_fila")
        self.assertEqual(next(a for a in lista if a["id"] == inteira["id"])["status"], "concluida")
        status, r = self.call("/ia/publico/analises/" + pessoa["id"])
        self.assertEqual(status, [200])
        texto = json.dumps(r, ensure_ascii=False)
        for proibido in ("ACME", "JOAO", CNPJ, "11.222.333", "documento local", "12345678909"):
            self.assertNotIn(proibido, texto)
        self.assertIsNone(r["solicitante"])
        self.assertEqual(self.call("/ia/publico/analises/" + pendente["id"])[0], [404])   # ainda na fila
        self.assertEqual(r["relatorio"]["foco"], dict(tipo="empresa", valor="EMPRESA_001.E1"))
        status, h, pdf = self.bruto("/ia/publico/analises/" + pessoa["id"] + "/pdf")
        self.assertEqual(status, 200)
        self.assertTrue(pdf.startswith(b"%PDF"))
        self.assertEqual(self.bruto("/ia/publico/agentes.js")[0], 200)
        # O modelo também não viu o nome escrito no título da investigação.
        self.assertNotIn("ACME", json.dumps([u for _, u in modelo.chamadas], ensure_ascii=False))
        # As rotas restritas continuam exigindo login.
        self.assertEqual(self.call("/ia/analises/" + pessoa["id"])[0], [401])

    def test_chat_com_os_agentes(self):
        self.caso()
        pedido = self.call("/ia/analises", dict(investigacao="caso", foco=dict(tipo="empresa", valor=CNPJ)))[1]
        self.processar(ModeloFalso())
        vistos = []

        def modelo(mensagens, limite, cfg):
            vistos.append(mensagens)
            pergunta = mensagens[-1]["content"]
            if "crime" in pergunta:
                return "A EMPRESA_001.E1 é criminosa."
            return "Fato documentado: EMPRESA_001.E1 recebeu acima do contratado [FIN-abc123]. CPF 123.456.789-09."

        pergunta = dict(agente="financeiro", analise=pedido["id"],
                        mensagens=[dict(papel="usuario", texto="Os pagamentos superam o contrato?")])
        with patch.dict(os.environ, AMBIENTE_IA), patch("chat_ia.chamar_ollama_texto", modelo):
            # Equipe logada: nomes restaurados na resposta; o modelo só viu rótulos.
            status, r = self.call("/ia/chat", pergunta)
            self.assertEqual(status, [200], r)
            self.assertEqual(r["agenteNome"], "Lisbeth · Auditora financeira")
            self.assertEqual(r["apelido"], "Lisbeth")
            self.assertIn("ACME LTDA", r["texto"])
            self.assertIn("[DOCUMENTO]", r["texto"])                 # documento solto apagado
            self.assertNotIn("123.456.789", r["texto"])
            enviado = json.dumps(vistos, ensure_ascii=False)
            for proibido in ("ACME", "JOAO", CNPJ, "11.222.333"):
                self.assertNotIn(proibido, enviado)
            self.assertIn("Auditor financeiro", vistos[0][0]["content"])  # papel do agente no sistema
            self.assertIn("Você é Lisbeth", vistos[0][0]["content"])
            self.assertIn("FIN-", vistos[0][0]["content"])                # achados no contexto

            # Sem login: só rótulos.
            self.cookie = ""
            status, r = self.call("/ia/publico/chat", pergunta)
            self.assertEqual(status, [200], r)
            self.assertIn("EMPRESA_001.E1", r["texto"])
            self.assertNotIn("ACME", r["texto"])
            # Imputação bloqueada.
            r = self.call("/ia/publico/chat", dict(pergunta, mensagens=[dict(papel="usuario", texto="Quem cometeu crime?")]))[1]
            self.assertTrue(r["bloqueado"])
            self.assertNotIn("criminosa", r["texto"])
            # Sem análise: fala da equipe.
            status, r = self.call("/ia/publico/chat", dict(agente="relator", mensagens=[dict(papel="usuario", texto="Como vocês trabalham?")]))
            self.assertEqual(status, [200])
            self.assertIn("Nenhuma análise foi escolhida", vistos[-1][0]["content"])
            # Validações.
            self.assertEqual(self.call("/ia/publico/chat", dict(agente="hacker", mensagens=pergunta["mensagens"]))[0], [400])
            self.assertEqual(self.call("/ia/publico/chat", dict(pergunta, mensagens=[]))[0], [400])
            self.assertEqual(self.call("/ia/publico/chat", dict(pergunta, analise="0" * 24))[0], [404])
            # Limite por cliente.
            with patch("chat_ia.LIMITE_PUBLICO", 4):  # 4 perguntas sem login já foram feitas acima
                self.assertEqual(self.call("/ia/publico/chat", pergunta)[0], [429])
        self.assertEqual(self.bruto("/ia/chat")[0], 200)

    def fluxo(self, path, body):
        """Chama uma rota em etapas e devolve (status, cabeçalhos, eventos NDJSON)."""
        raw = json.dumps(body).encode()
        env = dict(PATH_INFO="/api/intelligence" + path, QUERY_STRING="", REQUEST_METHOD="POST", HTTP_COOKIE=self.cookie,
                   CONTENT_LENGTH=str(len(raw)), CONTENT_TYPE="application/json", HTTP_X_REQUESTED_WITH="VigiaSUS")
        env["wsgi.input"] = io.BytesIO(raw)
        resposta = {}

        def start(status, headers):
            resposta["status"], resposta["headers"] = int(status.split()[0]), dict(headers)
        corpo = b"".join(application(env, start))
        return resposta["status"], resposta["headers"], [json.loads(l) for l in corpo.splitlines() if l.strip()]

    def test_chat_em_etapas(self):
        self.caso()
        pedido = self.call("/ia/analises", dict(investigacao="caso", foco=dict(tipo="empresa", valor=CNPJ)))[1]
        self.processar(ModeloFalso())

        def fluxo_modelo(mensagens, limite, cfg):
            if "crime" in mensagens[-1]["content"]:
                yield "A EMPRESA_001.E1 é "
                yield "criminosa."
                return
            for pedaco in ("Fato documentado: EMPRESA_001.E1 recebeu ", "acima do contratado [FIN-abc123]. ",
                           "CPF 123.456.789-09."):
                yield pedaco

        pergunta = dict(agente="financeiro", analise=pedido["id"], progresso=True,
                        mensagens=[dict(papel="usuario", texto="Os pagamentos superam o contrato?")])
        with patch.dict(os.environ, AMBIENTE_IA), patch("chat_ia.chamar_ollama_fluxo", fluxo_modelo):
            status, h, eventos = self.fluxo("/ia/chat", pergunta)
            self.assertEqual(status, 200)
            self.assertTrue(h["Content-Type"].startswith("application/x-ndjson"))
            self.assertEqual(h["X-Accel-Buffering"], "no")
            etapas = [e.get("etapa") for e in eventos if "etapa" in e]
            self.assertEqual([etapas[0], etapas[1], etapas[-1]], ["contexto", "modelo", "verificacao"])
            self.assertGreater(eventos[0]["achados"], 0)
            self.assertEqual(eventos[-2]["tokens"], 3)
            # Nenhum evento intermediário traz texto do modelo: só a resposta final, já verificada.
            self.assertFalse(any("ACME" in json.dumps(e) or "123.456" in json.dumps(e) for e in eventos[:-1]))
            final = eventos[-1]["resposta"]
            self.assertIn("ACME LTDA", final["texto"])          # equipe: nomes restaurados
            self.assertIn("[DOCUMENTO]", final["texto"])

            self.cookie = ""
            status, _, eventos = self.fluxo("/ia/publico/chat", pergunta)
            self.assertEqual(status, 200)
            self.assertIn("EMPRESA_001.E1", eventos[-1]["resposta"]["texto"])
            self.assertNotIn("ACME", json.dumps(eventos))
            _, _, eventos = self.fluxo("/ia/publico/chat", dict(pergunta, mensagens=[dict(papel="usuario", texto="Quem cometeu crime?")]))
            self.assertTrue(eventos[-1]["resposta"]["bloqueado"])
            self.assertNotIn("criminosa", json.dumps(eventos))

        def falha(mensagens, limite, cfg):
            yield "parcial"
            raise requests.ConnectionError("caiu")
        with patch.dict(os.environ, AMBIENTE_IA), patch("chat_ia.chamar_ollama_fluxo", falha):
            status, _, eventos = self.fluxo("/ia/publico/chat", pergunta)
            self.assertEqual(status, 200)
            self.assertIn("não respondeu", eventos[-1]["erro"])
            self.assertNotIn("parcial", json.dumps(eventos))

    def test_chat_em_etapas_cancelado_fecha_o_modelo(self):
        import chat_ia
        fechado = []

        def modelo(mensagens, limite, cfg):
            try:
                while True:
                    yield "x"
            finally:
                fechado.append(True)
        with patch.dict(os.environ, AMBIENTE_IA):
            eventos = chat_ia.responder_em_etapas(None, "relator", [dict(role="user", content="oi")], chamar_fluxo=modelo,
                                                  relogio=iter(range(0, 10 ** 6)).__next__)
            self.assertEqual(next(eventos)["etapa"], "contexto")
            self.assertEqual(next(eventos)["etapa"], "modelo")
            next(eventos)
            eventos.close()  # o cliente cancelou
        self.assertEqual(fechado, [True])

    def test_estado_do_modelo(self):
        import chat_ia

        class R:
            def __init__(self, dados, erro=False):
                self.dados, self.erro = dados, erro

            def raise_for_status(self):
                if self.erro:
                    raise requests.HTTPError("500")

            def json(self):
                return self.dados
        with patch.dict(os.environ, AMBIENTE_IA):
            modelo = os.environ["INTELLIGENCE_AI_MODEL"]
            ok = chat_ia.estado_modelo(lambda url: R({"models": [{"name": modelo}]}))
            self.assertEqual((ok["disponivel"], ok["carregado"]), (True, True))
            ausente = chat_ia.estado_modelo(lambda url: R({"models": [{"name": "outro"}]}))
            self.assertFalse(ausente["disponivel"])

            def fora(url):
                raise requests.ConnectionError("fora")
            self.assertFalse(chat_ia.estado_modelo(fora)["disponivel"])

    def test_agente_sem_dados_nao_chama_o_modelo(self):
        # Só pagamentos: o analista societário não tem empresas, sócios nem alertas da área.
        regs = [dict(tipo="PAGAMENTO", registro=f"p{i}", orgao="SEC", fornecedor=CNPJ, data="2025-02-01",
                     valor=v, documento=f"NF{i}") for i, v in enumerate(("10.00", "20.00"))]
        self.caso([dict(origem="documento local", original=dict(r), registro=r) for r in regs])
        pedido = self.call("/ia/analises", dict(investigacao="caso"))[1]
        modelo = ModeloFalso()
        self.processar(modelo)
        chamados = ["Você é o Agente " + re.search(r"Agente (\d)", s).group(1) for s, _ in modelo.chamadas]
        self.assertIn("Você é o Agente 1", chamados)
        self.assertNotIn("Você é o Agente 3", chamados)
        r = self.call("/ia/analises/" + pedido["id"])[1]
        self.assertEqual({a["agente"]: a["situacao"] for a in r["relatorio"]["agentes"]}["societario"], "sem dados")
        lacunas = r["relatorio"]["secoes"][13]["dados"]["lacunas"]
        self.assertTrue(any(x.startswith("Analista societário: o recorte não tem dados") for x in lacunas))

    def test_alvo_selecionado_e_validado(self):
        self.caso()
        status, alvos = self.call("/ia/alvos?investigacao=caso")
        self.assertEqual(status, [200])
        empresa = next(a for a in alvos if a["valor"] == CNPJ)
        self.assertEqual(empresa["tipo"], "empresa")
        self.assertIn("ACME LTDA", empresa["rotulo"])
        status, r = self.call("/ia/analises", dict(investigacao="caso", foco=dict(tipo="empresa", valor="11.222.333/0001-81")))
        self.assertEqual(status, [200], r)
        self.assertEqual(r["foco"], dict(tipo="empresa", valor=CNPJ))
        status, r = self.call("/ia/analises", dict(investigacao="caso", foco=dict(tipo="pessoa", valor="99999999999")))
        self.assertEqual(status, [400])
        self.assertEqual(self.call("/ia/analises", dict(investigacao="caso", foco=dict(tipo="planeta", valor="x")))[0], [400])
        self.assertEqual(self.call("/ia/analises", dict(investigacao="inexistente"))[0], [400])

    def test_falha_de_um_agente_nao_derruba_a_analise(self):
        self.caso()
        pedido = self.call("/ia/analises", dict(investigacao="caso"))[1]
        self.processar(ModeloFalso(falhar={"Você é o Agente 3"}))
        r = self.call("/ia/analises/" + pedido["id"])[1]
        self.assertEqual(r["status"], "concluida_com_falhas")
        situacoes = {a["agente"]: a["situacao"] for a in r["relatorio"]["agentes"]}
        self.assertEqual(situacoes["societario"], "falhou")
        self.assertEqual(situacoes["financeiro"], "concluido")

    def test_sem_modelo_configurado_o_pedido_falha_com_aviso(self):
        self.caso()
        pedido = self.call("/ia/analises", dict(investigacao="caso"))[1]
        with patch.dict(os.environ, {"INTELLIGENCE_AI_URL": "", "INTELLIGENCE_AI_MODEL": ""}):
            processar_proximo(self.path, self.key, chamar=ModeloFalso())
        r = self.call("/ia/analises/" + pedido["id"])[1]
        self.assertEqual(r["status"], "falhou")
        self.assertIn("INTELLIGENCE_AI_URL", r["erro"])


if __name__ == "__main__":
    unittest.main()
