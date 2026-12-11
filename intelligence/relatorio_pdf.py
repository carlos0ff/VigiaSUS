"""PDF do relatório da equipe de agentes (agentes.montar_relatorio), com tabelas e gráficos vetoriais.

Recebe o relatório já na visão do perfil (analises_ia.visao): o leitor recebe
o PDF com pseudônimos e sem a origem das evidências, como na tela.

Estrutura: capa com os números e os principais achados, sumário com páginas
(e marcadores de navegação do PDF), as 15 seções e os anexos. Tabelas longas
são resumidas no PDF; a lista completa fica na tela e na API.
"""
import math
import re
from collections import Counter, defaultdict
from datetime import datetime, timezone
from decimal import Decimal, InvalidOperation

from fpdf import FPDF
from fpdf.enums import XPos, YPos
from fpdf.fonts import FontFace

AZUL = (20, 50, 90)
AZUL_CLARO = (228, 235, 245)
CINZA = (110, 116, 128)
CORES_CLASSE = dict(fato=(31, 94, 160), indicio=(196, 120, 0), hipotese=(110, 90, 160), inconclusivo=(120, 120, 120))
CORES_CRIT = dict(baixa=(90, 140, 90), media=(196, 150, 0), alta=(205, 90, 30), critica=(170, 30, 30))
CORES_NIVEL = {"crítico": (170, 30, 30), "alto": (205, 90, 30), "médio": (196, 150, 0), "baixo": (90, 140, 90)}
CORES_NO = dict(orgao=(31, 94, 160), empresa=(205, 90, 30), pessoa=(60, 140, 90), endereco=(150, 150, 150),
                contrato=(150, 150, 190), indeterminado=(150, 150, 150))
NOMES_NO = dict(orgao="Órgão", empresa="Empresa", pessoa="Pessoa", endereco="Endereço", contrato="Contrato")
NOMES_CLASSE = dict(fato="Fato documentado", indicio="Indício", hipotese="Hipótese", inconclusivo="Inconclusivo")
NOMES_CRIT = dict(baixa="baixa", media="média", alta="alta", critica="crítica")
NOMES_ALERTA = {
    "FORNECEDOR_SANCIONADO": "Fornecedor sancionado", "PAGO_ACIMA_CONTRATO": "Pago acima do contrato",
    "PAGO_ACIMA_LIQUIDACAO": "Pago acima do liquidado", "POSSIVEL_DUPLICIDADE": "Possível duplicidade",
    "DOCUMENTACAO_INCOMPLETA": "Documentação incompleta", "PRECO_ATIPICO": "Preço atípico",
    "PRECO_ACIMA_REFERENCIA": "Preço acima da referência", "PAGAMENTO_ACIMA_MEDICAO": "Pago acima da medição",
    "POSSIVEL_FRACIONAMENTO": "Possível fracionamento", "COMPETICAO_RESTRITA_RECORRENTE": "Competição restrita",
    "ADITIVOS_RECORRENTES": "Aditivos recorrentes", "CONCENTRACAO": "Concentração em fornecedor",
    "CONSTITUICAO_RECENTE": "Empresa recém-aberta", "EMPRESA_RECENTE": "Empresa recém-aberta",
    "POSSIVEL_CONFLITO": "Possível conflito de interesses", "FLUXO_FINANCEIRO_CIRCULAR": "Fluxo circular",
    "VARIACAO_PATRIMONIAL_A_CONCILIAR": "Variação patrimonial", "DIVERGENCIA_BENEFICIARIO": "Beneficiário divergente",
    "DIVERGENCIA_DESTINACAO": "Destinação divergente", "VINCULO_SOCIO": "Sócio em comum",
    "VINCULO_ADMINISTRADOR": "Administrador em comum", "VINCULO_ENDERECO": "Endereço em comum",
    "TOTAIS_CONCORRENTES": "Totais concorrentes", "CONCILIACAO_DIVERGENTE": "Conciliação divergente",
}
CALCULO_PADRAO = {"FORNECEDOR_SANCIONADO": "valor do contrato firmado com o fornecedor sancionado"}
PESO_CONFIANCA = {"alto": 0, "moderado": 1, "baixo": 2}
TROCAS = {"−": "-", "–": "-", "—": "-", "…": "...", "“": '"', "”": '"', "‘": "'", "’": "'", "•": "-", "≥": ">=",
          "≤": "<=", "→": "->", "×": "x", "├": "+", "┘": "+", "┐": "+", "←": "<-", "✓": "v", "★": "*", " ": " "}


def t(valor):
    """Texto compatível com as fontes padrão do PDF (Latin-1)."""
    s = "" if valor is None else str(valor)
    for a, b in TROCAS.items():
        s = s.replace(a, b)
    return s.encode("latin-1", "replace").decode("latin-1")


def reais(v):
    try:
        d = Decimal(str(v))
    except (InvalidOperation, ValueError):
        return t(v) if v is not None else "-"
    inteiro, _, centavos = f"{abs(d):.2f}".partition(".")
    grupos = f"{int(inteiro):,}".replace(",", ".")
    return ("-" if d < 0 else "") + f"R$ {grupos},{centavos}"


def numero(v):
    try:
        return float(Decimal(str(v)))
    except (InvalidOperation, ValueError, TypeError):
        return 0.0


def legivel(texto):
    """Valores 'R$ 1794.0000' viram 'R$ 1.794,00'; títulos todo em maiúsculas ganham caixa normal."""
    # Só números crus (1794.0000); valores já formatados (1.794,00) não casam por causa do lookahead.
    s = re.sub(r"R\$ ?(-?\d+\.\d+|-?\d+)(?!\d|[.,]\d)", lambda m: reais(m.group(1)), str(texto or ""))
    letras = [c for c in s if c.isalpha()]
    if len(letras) > 12 and sum(c.isupper() for c in letras) / len(letras) > 0.85:
        s = s[:1] + s[1:].lower()
        s = re.sub(r"\b(ceis|cnep|cnpj|cpf|pep|pncp|rfb|tcu|cgu|sus)\b", lambda m: m.group(1).upper(), s)
    return s


def data_br(iso):
    m = re.fullmatch(r"(\d{4})-(\d{2})-(\d{2})", str(iso or "")[:10])
    return f"{m[3]}/{m[2]}/{m[1]}" if m else (iso or "-")


class Documento(FPDF):
    def __init__(self, titulo):
        super().__init__(format="A4")
        self.titulo_doc = titulo
        self.set_auto_page_break(True, 16)
        self.set_margins(16, 16, 16)
        self.set_title(t(titulo))
        self.set_author("VigiaSUS - equipe de agentes de IA")
        self.set_subject("Relatório investigativo pseudonimizado sujeito a revisão humana")
        self.alias_nb_pages()

    @property
    def largura(self):
        return self.w - self.l_margin - self.r_margin

    def header(self):
        if self.page_no() == 1:
            return
        self.set_font("Helvetica", "", 7)
        self.set_text_color(*CINZA)
        self.cell(0, 4, t("VigiaSUS · " + self.titulo_doc)[:120], new_x=XPos.LMARGIN, new_y=YPos.NEXT)
        self.set_draw_color(220)
        self.line(self.l_margin, self.get_y() + 0.5, self.w - self.r_margin, self.get_y() + 0.5)
        self.set_text_color(0)
        self.ln(4)

    def footer(self):
        self.set_y(-11)
        self.set_font("Helvetica", "", 7)
        self.set_text_color(*CINZA)
        self.cell(self.largura / 2, 4, t("Documento de trabalho · indícios não são prova · sujeito a revisão humana"))
        self.cell(self.largura / 2, 4, t(f"Página {self.page_no()} de {{nb}}"), align="R")
        self.set_text_color(0)

    def cabe(self, altura):
        if self.get_y() + altura > self.h - self.b_margin:
            self.add_page()

    # Texto
    def secao(self, numero_, texto):
        self.cabe(65)  # o título nunca fica sozinho no pé da página
        self.ln(2)
        self.start_section(t(f"{numero_}. {texto}"))
        y = self.get_y()
        self.set_fill_color(*AZUL)
        self.rect(self.l_margin, y, 9, 9, style="F")
        self.set_xy(self.l_margin, y)
        self.set_font("Helvetica", "B", 11)
        self.set_text_color(255)
        self.cell(9, 9, str(numero_), align="C")
        self.set_text_color(*AZUL)
        self.set_font("Helvetica", "B", 13)
        self.set_xy(self.l_margin + 12, y + 0.5)
        self.multi_cell(self.largura - 12, 8, t(texto), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
        self.set_text_color(0)
        self.ln(2)

    def subtitulo(self, texto, nota=None):
        self.cabe(18)
        self.ln(1.5)
        self.set_font("Helvetica", "B", 9.5)
        self.set_text_color(*AZUL)
        self.multi_cell(0, 5, t(texto), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
        self.set_text_color(0)
        if nota:
            self.set_font("Helvetica", "", 7.5)
            self.set_text_color(*CINZA)
            self.multi_cell(0, 3.8, t(nota), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
            self.set_text_color(0)
        self.ln(0.5)

    def paragrafo(self, texto, tamanho=9.5, estilo="", cor=None):
        if not texto:
            return
        self.set_font("Helvetica", estilo, tamanho)
        if cor:
            self.set_text_color(*cor)
        self.multi_cell(0, tamanho * 0.5, t(legivel(texto)), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
        self.set_text_color(0)
        self.ln(1)

    def lista(self, itens, tamanho=8.5, limite=None):
        mostrar = itens[:limite] if limite else itens
        for x in mostrar:
            self.set_font("Helvetica", "", tamanho)
            self.set_x(self.l_margin + 2)
            self.cell(3.5, tamanho * 0.5, "-")
            self.multi_cell(self.largura - 5.5, tamanho * 0.5, t(legivel(x)), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
            self.ln(0.6)
        if limite and len(itens) > limite:
            self.vazio(f"E mais {len(itens) - limite} item(ns) na tela e na API.")

    def vazio(self, texto="Sem dados neste recorte."):
        self.set_font("Helvetica", "I", 8.5)
        self.set_text_color(*CINZA)
        self.multi_cell(0, 4.5, t(texto), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
        self.set_text_color(0)
        self.ln(1)

    def caixa(self, texto, cor=(250, 243, 225), borda=(196, 150, 0), tamanho=8.5):
        self.set_font("Helvetica", "", tamanho)
        y = self.get_y()
        self.set_fill_color(*cor)
        self.set_x(self.l_margin + 1.5)
        self.multi_cell(self.largura - 1.5, tamanho * 0.52, t(texto), fill=True, padding=2.2,
                        new_x=XPos.LMARGIN, new_y=YPos.NEXT)
        if self.get_y() > y:
            self.set_fill_color(*borda)
            self.rect(self.l_margin, y, 1.5, self.get_y() - y, style="F")
        self.ln(2)

    def selo(self, texto, cor, tamanho=7):
        self.set_font("Helvetica", "B", tamanho)
        self.set_fill_color(*cor)
        self.set_text_color(255)
        self.cell(self.get_string_width(t(texto)) + 4, 4.4, t(texto), fill=True, align="C")
        self.set_text_color(0)
        self.cell(1.5, 4.4, "")

    def tabela(self, cabecalho, linhas, larguras=None, tamanho=7.5, limite=None, alinhar=None, nota_limite=None):
        if not linhas:
            self.vazio()
            return
        total = len(linhas)
        if limite and total > limite:
            linhas = linhas[:limite]
        self.set_font("Helvetica", "", tamanho)
        self.set_draw_color(215)
        self.set_fill_color(255, 255, 255)
        alinhar = alinhar or ["LEFT"] * len(cabecalho)
        with self.table(col_widths=larguras, line_height=tamanho * 0.5 + 0.7, text_align=alinhar,
                        headings_style=FontFace(emphasis="BOLD", fill_color=AZUL_CLARO, color=AZUL),
                        cell_fill_color=(248, 249, 251), cell_fill_mode="ROWS", padding=(0.8, 1.2)) as tab:
            linha = tab.row()
            for c in cabecalho:
                linha.cell(t(c))
            for valores in linhas:
                linha = tab.row()
                for v in valores:
                    linha.cell(t(legivel(v) if isinstance(v, str) else v)[:600])
        if limite and total > limite:
            self.vazio(nota_limite or f"Mostrando {limite} de {total} linhas. A lista completa está na tela e na API.")
        self.ln(2)

    # Gráficos
    def barras(self, titulo, series, rotulos, cores, altura=50, formato=reais, nomes=None):
        """Barras agrupadas. Devolve False (e não desenha nada) quando não há valor a mostrar."""
        if not rotulos or not any(any(v for v in s) for s in series):
            return False
        self.cabe(altura + 22)
        self.set_font("Helvetica", "B", 8.5)
        self.set_text_color(*AZUL)
        self.cell(0, 5, t(titulo), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
        self.set_text_color(0)
        x0, y0 = self.l_margin + 20, self.get_y() + 2
        largura = self.w - self.r_margin - x0
        maximo = max(max(s) for s in series) or 1
        self.set_font("Helvetica", "", 6)
        for frac in (0, 0.25, 0.5, 0.75, 1):
            y = y0 + altura - altura * frac
            self.set_draw_color(235)
            self.line(x0, y, x0 + largura, y)
            self.set_xy(self.l_margin, y - 2)
            self.set_text_color(*CINZA)
            self.cell(19, 4, t(formato(maximo * frac)).replace("R$ ", ""), align="R")
        self.set_text_color(0)
        grupo = largura / len(rotulos)
        barra = max(0.6, (grupo * 0.72) / len(series))
        for i, rot in enumerate(rotulos):
            for j, s in enumerate(series):
                h = altura * (s[i] / maximo) if maximo else 0
                self.set_fill_color(*cores[j])
                self.rect(x0 + i * grupo + grupo * 0.14 + j * barra, y0 + altura - h, barra, h, style="F")
            if len(rotulos) <= 14 or i % math.ceil(len(rotulos) / 14) == 0:
                self.set_xy(x0 + i * grupo, y0 + altura + 0.8)
                self.set_text_color(*CINZA)
                self.cell(grupo, 3.5, t(rot)[:14], align="C")
        self.set_text_color(0)
        self.set_y(y0 + altura + 5.5)
        if nomes:
            self.legenda(list(zip(nomes, cores)))
        self.ln(1)
        return True

    def legenda(self, itens):
        self.set_font("Helvetica", "", 7)
        for nome, cor in itens:
            self.set_fill_color(*cor)
            self.rect(self.get_x(), self.get_y() + 1, 3, 3, style="F")
            self.cell(4, 5, "")
            self.cell(self.get_string_width(t(nome)) + 6, 5, t(nome))
        self.ln(6)

    def rede(self, nos, arestas, titulo):
        if not nos:
            self.vazio("Sem relacionamentos neste recorte.")
            return
        # Pessoas, empresas e órgãos primeiro; contratos entram só como pontos de ligação.
        principais = sorted([n for n in nos if n["tipo"] != "contrato"], key=lambda n: -n.get("grau", 0))[:30]
        ids = {n["id"] for n in principais}
        contratos = [n for n in nos if n["tipo"] == "contrato"
                     and sum(a["de"] == n["id"] or a["para"] == n["id"] for a in arestas
                             if a["de"] in ids or a["para"] in ids) >= 2][:30]
        nos = principais + contratos
        ids = {n["id"] for n in nos}
        arestas = [a for a in arestas if a["de"] in ids and a["para"] in ids]
        lado = 135
        self.cabe(lado + 22)
        self.set_font("Helvetica", "B", 8.5)
        self.set_text_color(*AZUL)
        self.cell(0, 5, t(titulo), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
        self.set_text_color(0)
        topo = self.get_y() + 2
        self.set_draw_color(225)
        self.rect(self.l_margin, topo, self.largura, lado, style="D")
        cx, cy = self.w / 2, topo + lado / 2
        centrais = [n for n in nos if n["tipo"] == "orgao"][:3]
        externos = [n for n in principais if n not in centrais]
        pos = {}
        for i, n in enumerate(centrais):
            pos[n["id"]] = (cx + (i - (len(centrais) - 1) / 2) * 22, cy)
        for i, n in enumerate(externos):
            ang = 2 * math.pi * i / max(1, len(externos)) - math.pi / 2
            pos[n["id"]] = (cx + 72 * math.cos(ang), cy + 52 * math.sin(ang))
        for n in contratos:
            # Contrato entre o órgão e o fornecedor ligados a ele.
            viz = [pos[a["para"] if a["de"] == n["id"] else a["de"]] for a in arestas
                   if n["id"] in (a["de"], a["para"]) and (a["para"] if a["de"] == n["id"] else a["de"]) in pos]
            pos[n["id"]] = (sum(p[0] for p in viz) / len(viz), sum(p[1] for p in viz) / len(viz)) if viz else (cx, cy)
        self.set_line_width(0.15)
        for a in arestas:
            (x1, y1), (x2, y2) = pos[a["de"]], pos[a["para"]]
            self.set_draw_color(*((205, 90, 30) if a["tipo"] in ("tem sócio", "administrado por", "estabelecido em")
                                  else (190, 195, 205)))
            self.line(x1, y1, x2, y2)
        for n in nos:
            x, y = pos[n["id"]]
            r = 0.9 if n["tipo"] == "contrato" else 1.8 + min(3.0, n.get("grau", 1) * 0.3)
            self.set_fill_color(*CORES_NO.get(n["tipo"], (150, 150, 150)))
            self.ellipse(x - r, y - r, 2 * r, 2 * r, style="F")
            if n["tipo"] != "contrato":
                self.set_font("Helvetica", "B" if n["tipo"] == "orgao" else "", 5.6)
                self.set_xy(x - 22, y + r + 0.4)
                self.cell(44, 2.6, t(n.get("rotulo") or n["id"])[:30], align="C")
        self.set_line_width(0.2)
        self.set_y(topo + lado + 2)
        self.legenda([(NOMES_NO.get(k, k), v) for k, v in CORES_NO.items() if any(n["tipo"] == k for n in nos)])

    def achado(self, a):
        self.cabe(32)
        y0 = self.get_y()
        pagina = self.page_no()
        x = self.l_margin + 3.5
        self.set_x(x)
        self.selo(NOMES_CLASSE.get(a["classe"], a["classe"]), CORES_CLASSE.get(a["classe"], (110, 110, 110)))
        self.selo("criticidade " + NOMES_CRIT.get(a["criticidade"], a["criticidade"]),
                  CORES_CRIT.get(a["criticidade"], (110, 110, 110)))
        self.set_font("Helvetica", "", 7)
        self.set_text_color(*CINZA)
        self.cell(0, 4.4, t(f"{a['agenteNome']} · {a['tipologia'].replace('_', ' ')} · {a['id']}"),
                  new_x=XPos.LMARGIN, new_y=YPos.NEXT)
        self.set_text_color(0)
        largura = self.largura - 3.5

        def bloco(texto, tamanho, estilo="", cor=None, altura=None):
            if not texto:
                return
            self.set_x(x)
            self.set_font("Helvetica", estilo, tamanho)
            if cor:
                self.set_text_color(*cor)
            self.multi_cell(largura, altura or tamanho * 0.48, t(legivel(texto)), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
            self.set_text_color(0)

        self.ln(0.8)
        bloco(a["titulo"], 9.5, "B")
        self.ln(0.6)
        if legivel(a["texto"]).strip().lower() != legivel(a["titulo"]).strip().lower():
            bloco(a["texto"], 8.8)
        bloco("Justificativa: " + a["justificativa"] if a.get("justificativa") else "", 8, "I", CINZA)
        notas = []
        if a["classe"] != a.get("classeOriginal"):
            notas.append(f"classe proposta: {NOMES_CLASSE.get(a.get('classeOriginal'), '-')}, ajustada na validação")
        if a.get("parecerEvidencias"):
            p = a["parecerEvidencias"]
            notas.append(f"analista de evidências: {p['parecer']}")
        if a.get("checagem", {}).get("notas"):
            notas += a["checagem"]["notas"]
        if notas:
            bloco("Validação: " + "; ".join(notas), 7.2, cor=CINZA)
        if a.get("diligencia"):
            bloco("Diligência: " + a["diligencia"], 7.5, cor=AZUL)
        refs = ", ".join(r[:14] for r in a["referencias"][:8]) + (" ..." if len(a["referencias"]) > 8 else "")
        bloco("Referências: " + (refs or "nenhuma"), 6.8, cor=CINZA)
        if self.page_no() == pagina:
            self.set_fill_color(*CORES_CLASSE.get(a["classe"], (110, 110, 110)))
            self.rect(self.l_margin, y0, 1.4, self.get_y() - y0, style="F")
        self.ln(3)


def _cartoes(pdf, itens, altura=19):
    """Linha de cartões de números (rótulo, valor, detalhe)."""
    n = len(itens)
    gap = 3
    w = (pdf.largura - gap * (n - 1)) / n
    y = pdf.get_y()
    for i, (rotulo, valor, detalhe) in enumerate(itens):
        x = pdf.l_margin + i * (w + gap)
        pdf.set_fill_color(246, 248, 251)
        pdf.set_draw_color(222, 227, 235)
        pdf.rect(x, y, w, altura, style="DF")
        pdf.set_xy(x + 3, y + 2.2)
        pdf.set_font("Helvetica", "", 7)
        pdf.set_text_color(*CINZA)
        pdf.cell(w - 6, 3.5, t(rotulo))
        pdf.set_xy(x + 3, y + 6.2)
        pdf.set_font("Helvetica", "B", 15)
        pdf.set_text_color(*AZUL)
        pdf.cell(w - 6, 7, t(valor))
        pdf.set_xy(x + 3, y + 13.6)
        pdf.set_font("Helvetica", "", 6.5)
        pdf.set_text_color(*CINZA)
        pdf.cell(w - 6, 3.5, t(detalhe)[:48])
    pdf.set_text_color(0)
    pdf.set_y(y + altura + 4)


def _sumario(pdf, outline):
    pdf.set_xy(pdf.l_margin, pdf.t_margin + 8)
    pdf.set_font("Helvetica", "B", 16)
    pdf.set_text_color(*AZUL)
    pdf.cell(pdf.largura, 10, t("Sumário"), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
    pdf.ln(3)
    for s in outline:
        if s.level:
            continue
        pdf.set_font("Helvetica", "", 10)
        pdf.set_text_color(30)
        nome = s.name
        pagina = str(s.page_number)
        largura_nome = pdf.get_string_width(nome)
        largura_pag = pdf.get_string_width(pagina)
        pontos = max(0, int((pdf.largura - largura_nome - largura_pag - 4) / pdf.get_string_width(".")))
        link = pdf.add_link(page=s.page_number)
        pdf.cell(0, 7.5, nome + " " + "." * pontos + " " + pagina, link=link, new_x=XPos.LMARGIN, new_y=YPos.NEXT)
    pdf.set_text_color(0)


def _capa(pdf, pedido, rel, secoes):
    # Faixa de título
    pdf.set_fill_color(*AZUL)
    pdf.rect(0, 0, pdf.w, 62, style="F")
    pdf.set_xy(pdf.l_margin, 14)
    pdf.set_font("Helvetica", "B", 9)
    pdf.set_text_color(170, 190, 225)
    pdf.cell(0, 5, t("VIGIASUS · EQUIPE DE AGENTES INVESTIGATIVOS"), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
    pdf.set_font("Helvetica", "B", 22)
    pdf.set_text_color(255)
    pdf.cell(0, 11, t("Relatório investigativo"), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
    pdf.set_font("Helvetica", "", 11)
    pdf.multi_cell(pdf.largura, 5.5, t(str(rel.get("objeto", "")).strip())[:220], new_x=XPos.LMARGIN, new_y=YPos.NEXT)
    pdf.set_text_color(0)
    pdf.set_y(70)

    achados = rel["achados"]
    fortes = [a for a in achados if a["classe"] in ("fato", "indicio")]
    d1 = secoes[1]["dados"]
    soma = secoes[11]["dados"].get("somaDosValoresApontados")
    _cartoes(pdf, [
        ("Registros analisados", f"{d1['registros']:,}".replace(",", "."), f"{len(secoes[4]['dados']['consultas'])} consulta(s) a fontes"),
        ("Alertas calculados", str(d1["alertas"]), "regras automáticas do sistema"),
        ("Achados com lastro", str(len(fortes)),
         f"{d1['porClasse'].get('fato', 0)} fato(s) · {d1['porClasse'].get('indicio', 0)} indício(s)"),
        ("Valor apontado", reais(soma).replace("R$ ", "R$") if soma else "-", "soma de alertas, não é prejuízo"),
    ])

    # Principais achados
    ordem = {"critica": 0, "alta": 1, "media": 2, "baixa": 3}
    principais = sorted(fortes, key=lambda a: (ordem.get(a["criticidade"], 4), a["classe"] != "fato"))[:5]
    pdf.set_font("Helvetica", "B", 11)
    pdf.set_text_color(*AZUL)
    pdf.cell(0, 6, t("Principais achados"), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
    pdf.set_text_color(0)
    pdf.ln(1)
    if not principais:
        pdf.vazio("Nenhum fato ou indício sustentado por referência verificável nesta análise.")
    for i, a in enumerate(principais, 1):
        y = pdf.get_y()
        pdf.set_fill_color(*CORES_CLASSE.get(a["classe"], CINZA))
        pdf.ellipse(pdf.l_margin, y + 0.6, 5, 5, style="F")
        pdf.set_xy(pdf.l_margin, y + 0.6)
        pdf.set_font("Helvetica", "B", 7.5)
        pdf.set_text_color(255)
        pdf.cell(5, 5, str(i), align="C")
        pdf.set_text_color(0)
        pdf.set_xy(pdf.l_margin + 8, y)
        pdf.set_font("Helvetica", "B", 9)
        pdf.multi_cell(pdf.largura - 8, 4.6, t(legivel(a["titulo"])), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
        pdf.set_x(pdf.l_margin + 8)
        pdf.set_font("Helvetica", "", 7.5)
        pdf.set_text_color(*CINZA)
        pdf.multi_cell(pdf.largura - 8, 3.8, t(f"{NOMES_CLASSE[a['classe']]} · criticidade {NOMES_CRIT.get(a['criticidade'])}"
                                               f" · {a['agenteNome']}"), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
        pdf.set_text_color(0)
        pdf.ln(1.8)
    pdf.ln(2)

    # Resumo executivo curto
    resumo = secoes[1].get("texto")
    if resumo:
        pdf.set_font("Helvetica", "B", 11)
        pdf.set_text_color(*AZUL)
        pdf.cell(0, 6, t("Em resumo"), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
        pdf.set_text_color(0)
        pdf.paragrafo(resumo[:900] + ("..." if len(resumo) > 900 else ""), 9)

    # Metadados e aviso
    pdf.cabe(48)
    foco = rel.get("foco", {})
    quando = datetime.fromtimestamp(pedido.get("finalizadoEm") or 0, timezone.utc).strftime("%d/%m/%Y %H:%M UTC")
    alvo = "investigação inteira" if foco.get("tipo") == "investigacao" else f"{foco.get('tipo')}: {foco.get('valor', '')}"
    pdf.tabela(["Investigação", "Alvo", "Concluída em", "Modelo", "Análise"],
               [[f"{rel.get('investigacao') if rel.get('investigacao') not in (None, '-', '—') else 'versão pública'}"
                 f" (v{rel.get('versao')})", alvo, quando, rel.get("modelo") or "-",
                 str(pedido.get("id"))[:12]]], larguras=(42, 38, 36, 26, 38), tamanho=7)
    pdf.caixa(rel.get("aviso", ""), tamanho=7.6)
    # Legenda das classes, em uma linha
    pdf.set_font("Helvetica", "", 7)
    for c in ("fato", "indicio", "hipotese", "inconclusivo"):
        pdf.selo(NOMES_CLASSE[c], CORES_CLASSE[c], 6.5)
    pdf.ln(5)
    pdf.set_font("Helvetica", "", 6.8)
    pdf.set_text_color(*CINZA)
    pdf.multi_cell(0, 3.6, t("Fato: mostrado por registro oficial. Indício: apontado por alerta ou cruzamento, a confirmar. "
                             "Hipótese: explicação possível, não testada. Inconclusivo: sem lastro suficiente."),
                   new_x=XPos.LMARGIN, new_y=YPos.NEXT)
    pdf.set_text_color(0)


def _linha_do_tempo(eventos):
    """Agrupa os eventos repetidos (ex.: 60 contratos no mesmo dia) e mantém os singulares."""
    grupos = defaultdict(list)
    for e in eventos:
        grupos[(e["data"], e["evento"], e["fonte"])].append(e)
    linhas = []
    for (data, evento, fonte), es in sorted(grupos.items()):
        total = sum(numero(e.get("valor")) for e in es if e.get("valor"))
        if len(es) > 2:
            linhas.append([data_br(data), f"{len(es)} x {evento}", reais(total) if total else "-", "vários", fonte])
        else:
            for e in es:
                linhas.append([data_br(data), evento, reais(e["valor"]) if e.get("valor") else "-",
                               e.get("contrato") or e.get("entidade") or "-", fonte])
    return linhas


def gerar(pedido, rel):
    """Bytes do PDF."""
    objeto = str(rel.get("objeto", "")).strip()
    pdf = Documento(f"Relatório investigativo · {objeto}"[:110])
    secoes = {s["numero"]: s for s in rel["secoes"]}
    achados = {a["id"]: a for a in rel["achados"]}

    pdf.add_page()
    _capa(pdf, pedido, rel, secoes)
    pdf.add_page()
    pdf.insert_toc_placeholder(_sumario, pages=1)

    # 1
    s = secoes[1]
    pdf.secao(1, s["titulo"])
    pdf.paragrafo(s.get("texto"))
    d = s["dados"]
    pdf.tabela(["Registros", "Alertas", "Achados", "Fatos", "Indícios", "Hipóteses", "Inconclusivos"],
               [[d["registros"], d["alertas"], d["achados"], *(d["porClasse"].get(c, 0) for c in
                                                             ("fato", "indicio", "hipotese", "inconclusivo"))]],
               alinhar=["CENTER"] * 7)
    pdf.subtitulo("Equipe de agentes")
    pdf.tabela(["Agente", "Situação", "Achados", "Detalhe"], [
        [e["nome"], e["situacao"], e.get("achados", e.get("avaliacoes", "-")),
         ", ".join(f"{k}: {v}" for k, v in e.items() if k in ("registrosEnviados", "alertasEnviados", "contradicoes", "erro"))
         or "-"] for e in rel.get("agentes", [])], larguras=(48, 42, 18, 72))

    # 2
    s = secoes[2]
    pdf.secao(2, s["titulo"])
    entidades = sorted(s["dados"]["entidades"], key=lambda e: (-(e.get("sancoes") or 0), -int(bool(e.get("pep"))),
                                                               -((e.get("outrasFontes") or {}).get("entes") or 0),
                                                               -numero(e.get("valor"))))
    pdf.subtitulo("Pessoas e empresas", "Ordenadas por sanções, exposição política (PEP) e valor envolvido.")
    pdf.tabela(["Entidade", "Natureza", "Papéis", "Reg.", "Valor envolvido", "Sanções", "Outros entes"],
               [[e.get("documento") or e["pseudonimo"], e["natureza"], ", ".join(f"{k} ({v})" for k, v in e["papeis"].items()),
                 e["quantidadeRegistros"], reais(e["valor"]), e["sancoes"] or "-",
                 (e.get("outrasFontes") or {}).get("entes") or "-"]
                for e in entidades], larguras=(50, 17, 34, 10, 29, 15, 19), limite=25,
               alinhar=["LEFT", "LEFT", "LEFT", "RIGHT", "RIGHT", "CENTER", "CENTER"],
               nota_limite=f"Mostrando as 25 mais relevantes de {len(entidades)} entidades.")
    pdf.subtitulo("Órgãos públicos")
    pdf.tabela(["Órgão", "Nome", "Registros", "Valor"],
               [[o["orgao"], o.get("nome") or "-", o["registros"], reais(o["valor"])] for o in s["dados"]["orgaos"]],
               larguras=(40, 82, 20, 38), alinhar=["LEFT", "LEFT", "RIGHT", "RIGHT"])

    # 3
    s = secoes[3]
    pdf.secao(3, s["titulo"])
    pdf.paragrafo(s.get("texto") or "")
    pdf.caixa("Objeto: " + str(s["dados"]["objeto"]).strip(), cor=(240, 244, 250), borda=AZUL)

    # 4
    s = secoes[4]
    pdf.secao(4, s["titulo"])
    d = s["dados"]
    pdf.subtitulo("Consultas realizadas")
    pdf.tabela(["Fonte", "Filtros", "Registros"],
               [[c["fonte"], ", ".join(f"{k}={v}" for k, v in (c.get("filtros") or {}).items()) or "-",
                 c.get("quantidade", "-")] for c in d["consultas"]], larguras=(40, 110, 30), alinhar=["LEFT", "LEFT", "RIGHT"])
    pdf.subtitulo("Evidências", "Cada evidência é o arquivo original guardado com SHA-256, para conferência de integridade.")
    pdf.tabela(["Referência", "Origem", "SHA-256", "Coletada em"],
               [[e["id"][:16], e.get("origem", "-"), (e.get("sha256") or "-")[:24] + "...",
                 datetime.fromtimestamp(e["coletadoEm"], timezone.utc).strftime("%d/%m/%Y") if e.get("coletadoEm") else "-"]
                for e in d["evidencias"]], larguras=(28, 88, 42, 22), limite=30)
    plat = d.get("plataforma") or {}
    if plat.get("consultada"):
        pdf.subtitulo("Fontes da plataforma cruzadas",
                      f"Os CNPJs da investigação ({plat.get('cnpjsConsultados', 0)}) foram procurados nos registros de "
                      f"{plat.get('fontesComDados', 0)} fontes com dados coletados (/app/fontes); "
                      f"{plat.get('registrosEncontrados', 0)} ocorrência(s) em {plat.get('fontesComOcorrencia', 0)} fonte(s).")
        pdf.tabela(["Fonte", "Categoria", "Ocorrências", "Empresas"],
                   [[f["nome"], (f.get("categoria") or "-").replace("_", " ").lower(), f["registros"], f["entidades"]]
                    for f in plat.get("porFonte", [])], larguras=(100, 40, 20, 20), limite=20,
                   alinhar=["LEFT", "LEFT", "RIGHT", "RIGHT"])
    elif plat.get("erro"):
        pdf.vazio(plat["erro"])
    if d.get("cadastros"):
        pdf.subtitulo("Cadastros oficiais cruzados (sanções e PEP)")
        pdf.tabela(["Cadastro", "Arquivo de origem", "Referência"], [list(c) for c in d["cadastros"]],
                   larguras=(28, 118, 34))

    # 5
    s = secoes[5]
    pdf.secao(5, s["titulo"])
    pdf.paragrafo(s.get("texto"))
    d = s["dados"]
    if d["totais"]:
        pdf.tabela(["Rubrica", "Registros", "Total", "Cálculo"],
                   [[x["tipo"].replace("_", " ").lower(), x["quantidade"], reais(x["total"]), x["calculo"]] for x in d["totais"]],
                   larguras=(36, 18, 34, 92), alinhar=["LEFT", "RIGHT", "RIGHT", "LEFT"])
    if d["orcamento"]:
        pdf.subtitulo("Execução orçamentária")
        pdf.tabela(["Órgão", "Exercício", "Dotação atualizada", "Empenhado", "Pago", "% pago/dotação"],
                   [[b["orgao"], b["exercicio"], reais(b["indicadores"].get("ORCAMENTO_ATUALIZADO")),
                     reais(b["indicadores"].get("EMPENHO")), reais(b["indicadores"].get("PAGAMENTO")),
                     (b["indicadores"].get("EXECUCAO_FINANCEIRA_PERCENTUAL") or "-") + "%"] for b in d["orcamento"]],
                   larguras=(40, 18, 34, 30, 30, 28), limite=20)
    serie = d["serieMensal"][-24:]
    desenhou = pdf.barras("Valores por mês", [[numero(m.get(k)) for m in serie] for k in ("EMPENHO", "LIQUIDACAO", "PAGAMENTO")],
                          [m["mes"] for m in serie], [(150, 170, 200), (230, 170, 80), (31, 94, 160)],
                          nomes=["Empenho", "Liquidação", "Pagamento"])
    if not (d["totais"] or d["orcamento"] or desenhou):
        pdf.caixa("Este recorte não traz orçamento, empenhos, liquidações nem pagamentos. A análise financeira e "
                  "patrimonial depende de obter esses dados (por exemplo, SIAFI/SICONFI ou o portal de transparência "
                  "do órgão).", cor=(244, 245, 247), borda=CINZA)
    _achados_da_secao(pdf, s, achados)

    # 6
    s = secoes[6]
    pdf.secao(6, s["titulo"])
    pdf.paragrafo(s.get("texto"))
    cvp = s["dados"]["contratoVersusPago"]
    tem_pagamento = any(numero(c["pago"]) for c in cvp)
    total_contratado = sum(numero(c["contratado"]) for c in cvp)
    if cvp:
        pdf.paragrafo(f"{len(cvp)} contrato(s) no recorte, somando {reais(total_contratado)} contratados"
                      + (". Não há pagamentos no recorte: a comparação contratado x pago não é possível."
                         if not tem_pagamento else "."), 8.5, cor=CINZA)
    pdf.tabela(["Contrato", "Fornecedor", "Data", "Contratado", "Aditivos", "Pago", "Pago - contratado"],
               [[c["contrato"], c.get("fornecedor") or "-", data_br(c.get("data")), reais(c["contratado"]),
                 reais(c.get("aditivos")) if numero(c.get("aditivos")) else "-",
                 reais(c["pago"]) if numero(c["pago"]) else "-",
                 reais(c["diferencaPagoContratado"]) if numero(c["pago"]) and c["diferencaPagoContratado"] else "-"]
                for c in cvp], larguras=(36, 34, 17, 25, 20, 22, 26), limite=25,
               alinhar=["LEFT", "LEFT", "LEFT", "RIGHT", "RIGHT", "RIGHT", "RIGHT"],
               nota_limite=f"Mostrando os 25 maiores de {len(cvp)} contratos.")
    top = cvp[:12]
    if tem_pagamento:
        pdf.barras("Contratado x pago (maiores contratos)", [[numero(c["contratado"]) for c in top],
                                                              [numero(c["pago"]) for c in top]],
                   [c["contrato"][-9:] for c in top], [(150, 170, 200), (205, 90, 30)], nomes=["Contratado", "Pago"])
    else:
        pdf.barras("Maiores contratos (valor contratado)", [[numero(c["contratado"]) for c in top]],
                   [c["contrato"][-9:] for c in top], [(31, 94, 160)])
    if s["dados"]["concentracao"]:
        pdf.subtitulo("Concentração de pagamentos por fornecedor")
        pdf.tabela(["Órgão", "Fornecedor", "% dos pagamentos", "Pagamentos", "Valor"],
                   [[c["orgao"], c["fornecedor"], c["percentual"] + "%", c["pagamentos"], reais(c["valor"])]
                    for c in sorted(s["dados"]["concentracao"], key=lambda c: -numero(c["percentual"]))],
                   larguras=(40, 50, 28, 25, 37), limite=15, alinhar=["LEFT", "LEFT", "RIGHT", "RIGHT", "RIGHT"])
    _achados_da_secao(pdf, s, achados)

    # 7
    s = secoes[7]
    pdf.secao(7, s["titulo"])
    pdf.paragrafo(s.get("texto"))
    rede = s["dados"]
    pdf.rede(rede["nos"], rede["arestas"], f"Rede de conexões · {rede['totalNos']} nós e {rede['totalArestas']} vínculos "
                                           "(as pessoas, empresas e órgãos mais conectados)")
    rotulo = {n["id"]: n.get("rotulo") or n["id"] for n in rede["nos"]}
    societarios = [a for a in rede["arestas"] if a["tipo"] not in ("contratou", "fornecido por")]
    contratuais = len(rede["arestas"]) - len(societarios)
    if societarios:
        pdf.subtitulo("Vínculos societários e de endereço")
        pdf.tabela(["De", "Vínculo", "Para", "Data", "Fonte"],
                   [[rotulo.get(a["de"], a["de"]), a["tipo"], rotulo.get(a["para"], a["para"]), data_br(a.get("data")),
                     a.get("fonte") or "-"] for a in societarios], larguras=(55, 25, 55, 22, 23), limite=30)
    pdf.paragrafo(f"Além disso, {contratuais} vínculo(s) contratuais (órgão contratou -> contrato -> fornecedor) estão "
                  "no diagrama e na lista completa da tela." if contratuais else "", 8, cor=CINZA)
    _achados_da_secao(pdf, s, achados)

    # 8
    s = secoes[8]
    pdf.secao(8, s["titulo"])
    if s["achados"]:
        for ident in s["achados"]:
            pdf.achado(achados[ident])
    else:
        pdf.vazio("Nenhum fato ou indício sustentado por referência verificável.")
    alertas = sorted(s["dados"]["alertasCalculados"], key=lambda a: (PESO_CONFIANCA.get(a["confianca"], 3), -numero(a["valor"])))
    pdf.subtitulo("Alertas calculados pelo sistema", "Ordenados por confiança e valor. Alerta é indício a verificar, não prova.")
    pdf.tabela(["Alerta", "Tipo", "Confiança", "Valor", "Descrição"],
               [[a["id"][:10], NOMES_ALERTA.get(a["tipo"], a["tipo"]), a["confianca"], reais(a["valor"]) if a["valor"] else "-",
                 a["descricao"]] for a in alertas], larguras=(18, 32, 17, 24, 89), limite=25,
               alinhar=["LEFT", "LEFT", "LEFT", "RIGHT", "LEFT"])

    # 9
    s = secoes[9]
    pdf.secao(9, s["titulo"])
    if s["dados"]["padroes"]:
        for p in s["dados"]["padroes"]:
            pdf.caixa(legivel(p["titulo"]) + "\n" + legivel(p["descricao"]) + "\nSustentado por: " + ", ".join(p["achados"]),
                      cor=(250, 244, 236), borda=(205, 90, 30))
    else:
        pdf.vazio("Nenhum padrão sustentado por achado validado.")

    # 10
    s = secoes[10]
    pdf.secao(10, s["titulo"])
    eventos = s["dados"]["eventos"]
    por_mes = Counter(e["data"][:7] for e in eventos)
    meses = sorted(por_mes)[-30:]
    pdf.barras("Eventos por mês", [[por_mes[m] for m in meses]], meses, [(31, 94, 160)], altura=32,
               formato=lambda v: f"{v:.0f}")
    pdf.tabela(["Data", "Evento", "Valor", "Contrato / entidade", "Fonte"], _linha_do_tempo(eventos),
               larguras=(20, 60, 30, 45, 25), limite=45, alinhar=["LEFT", "LEFT", "RIGHT", "LEFT", "LEFT"])

    # 11
    s = secoes[11]
    pdf.secao(11, s["titulo"])
    d = s["dados"]
    pdf.tabela(["Alerta", "Tipo", "Valor", "Como foi calculado"],
               [[a["alerta"][:10], NOMES_ALERTA.get(a["tipo"], a["tipo"]), reais(a["valor"]),
                 a.get("calculo") or CALCULO_PADRAO.get(a["tipo"], "ver descrição do alerta")]
                for a in sorted(d["alertasComValor"], key=lambda a: -numero(a["valor"]))],
               larguras=(20, 40, 30, 90), alinhar=["LEFT", "LEFT", "RIGHT", "LEFT"], limite=30)
    if d["somaDosValoresApontados"]:
        pdf.paragrafo(f"Soma dos valores apontados: {reais(d['somaDosValoresApontados'])}.", 9.5, "B")
    pdf.paragrafo(d["observacao"], 8, "I", CINZA)

    # 12
    s = secoes[12]
    pdf.secao(12, s["titulo"])
    for item in s["dados"]["porAchado"]:
        pdf.cabe(16)
        pdf.set_font("Helvetica", "B", 8.5)
        pdf.set_text_color(*CORES_CLASSE.get(item["classe"], CINZA))
        pdf.multi_cell(0, 4.6, t(f"{legivel(item['titulo'])}  ({NOMES_CLASSE.get(item['classe'])} · {item['achado']})"),
                       new_x=XPos.LMARGIN, new_y=YPos.NEXT)
        pdf.set_text_color(0)
        if not item["evidencias"]:
            pdf.vazio("Sem evidência verificável.")
        for e in item["evidencias"][:6]:
            pdf.set_font("Helvetica", "", 7.3)
            pdf.set_x(pdf.l_margin + 3)
            texto = (f"{e['natureza']} {e['referencia'][:14]} · {e['tipo']}"
                     + (f" · {e.get('fonte')}" if e.get("fonte") else "")
                     + (f" · {data_br(e['data'])}" if e.get("data") else "")
                     + (f" · {reais(e['valor'])}" if e.get("valor") else "")
                     + (f" · cálculo: {e['calculo']}" if e.get("calculo") else "")
                     + (f" · SHA-256 {e['sha256'][:16]}..." if e.get("sha256") else ""))
            pdf.multi_cell(pdf.largura - 3, 3.9, t(texto), new_x=XPos.LMARGIN, new_y=YPos.NEXT)
            if str(e.get("origem") or "").startswith("http"):
                pdf.set_x(pdf.l_margin + 3)
                pdf.set_text_color(31, 94, 160)
                pdf.set_font("Helvetica", "U", 6.8)
                pdf.multi_cell(pdf.largura - 3, 3.6, t(e["origem"][:170]), link=e["origem"], new_x=XPos.LMARGIN, new_y=YPos.NEXT)
                pdf.set_text_color(0)
        if len(item["evidencias"]) > 6:
            pdf.vazio(f"E mais {len(item['evidencias']) - 6} evidência(s).")
        pdf.ln(1.8)

    # 13
    s = secoes[13]
    pdf.secao(13, s["titulo"])
    d = s["dados"]
    crit = d["criticidade"]
    pdf.barras("Achados por criticidade", [[crit.get(c, 0) for c in ("baixa", "media", "alta", "critica")]],
               ["baixa", "média", "alta", "crítica"], [(205, 90, 30)], altura=28, formato=lambda v: f"{v:.0f}")
    com_risco = [r for r in d["entidades"] if r["pontuacao"]]
    pdf.subtitulo("Entidades com indicadores de risco", d["metodo"])
    pdf.tabela(["Entidade", "Pontuação", "Nível", "Sinais"],
               [[r["entidade"], r["pontuacao"], r["nivel"],
                 "; ".join(f"{n}x {sinal}" for sinal, n in Counter(x["sinal"].strip() for x in r["sinais"]).most_common(4))]
                for r in com_risco], larguras=(58, 20, 22, 80), limite=25, alinhar=["LEFT", "RIGHT", "LEFT", "LEFT"])

    # 14
    s = secoes[14]
    pdf.secao(14, s["titulo"])
    d = s["dados"]
    pdf.subtitulo("Lacunas de informação")
    pdf.lista(list(dict.fromkeys(d["lacunas"])) or ["Nenhuma registrada."], limite=15)
    pdf.subtitulo("Diligências complementares")
    pdf.lista(list(dict.fromkeys(d["diligencias"])) or ["Nenhuma proposta."], limite=15)
    if d["contradicoes"]:
        pdf.subtitulo("Contradições entre achados")
        pdf.lista([f"{c['descricao']} ({', '.join(c['achados'])})" for c in d["contradicoes"]])

    # 15
    s = secoes[15]
    pdf.secao(15, s["titulo"])
    pdf.paragrafo(s.get("texto"))
    if s["dados"]["recomendacoes"]:
        pdf.subtitulo("Recomendações")
        for i, r in enumerate(s["dados"]["recomendacoes"], 1):
            pdf.paragrafo(f"{i}. {r}", 9)
    pdf.ln(4)
    pdf.caixa("Este relatório foi produzido por agentes de IA sobre dados pseudonimizados, com cálculos feitos pelo "
              "sistema. É um documento de trabalho: nenhuma conclusão substitui a análise do revisor humano e as "
              "diligências indicadas.", cor=(240, 244, 250), borda=AZUL, tamanho=7.8)

    # Anexos
    demais = [a for a in rel["achados"] if a["classe"] in ("hipotese", "inconclusivo")]
    if demais or rel.get("descartes"):
        pdf.add_page()
    if demais:
        pdf.start_section(t("Anexo A. Hipóteses e pontos inconclusivos"))
        pdf.subtitulo("Anexo A. Hipóteses e pontos inconclusivos")
        for a in demais:
            pdf.achado(a)
    if rel.get("descartes"):
        pdf.start_section(t("Anexo B. Afirmações descartadas na validação"))
        pdf.subtitulo("Anexo B. Afirmações descartadas na validação",
                      "Textos dos agentes que não entraram no relatório: sem lastro, fora do formato ou que imputavam "
                      "conduta. Ficam registrados para o revisor.")
        pdf.tabela(["Agente", "Motivo", "Texto"],
                   [[x.get("agente") or "-", x.get("motivo") or "-", x.get("texto") or "-"] for x in rel["descartes"]],
                   larguras=(25, 60, 95), limite=40)
    return bytes(pdf.output())


def _achados_da_secao(pdf, secao, achados):
    ids = [i for i in secao.get("achados", []) if i in achados]
    if ids:
        pdf.subtitulo("Achados dos agentes nesta área")
        for i in ids:
            pdf.achado(achados[i])
