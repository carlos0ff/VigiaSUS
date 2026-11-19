"""Cadastros oficiais de sanções e de pessoas expostas politicamente (PEP).

Fonte: arquivos abertos do Portal da Transparência (CGU), baixados como ZIP com
um CSV. Cada importação substitui o retrato anterior da base inteira, numa
transação: ou o cadastro novo entra completo, ou o anterior continua valendo.

Regras de tratamento:

* O CEIS e o CNEP publicam o CPF completo de pessoas físicas sancionadas. Aqui
  ele é guardado cifrado, pesquisado por HMAC e exibido mascarado. Somente
  perfis autenticados consultam pessoas físicas.
* A lista de PEP já vem com CPF mascarado (***.123.456-**). Os seis dígitos
  visíveis e o nome servem para correspondência com grau de confiança; nunca
  identificam alguém sozinhos.
* Constar num cadastro é um fato administrativo publicado. Não é condenação
  criminal nem prova de irregularidade em outro contrato.
"""
import base64
import csv
import hashlib
import hmac
import io
import os
import re
import sqlite3
import threading
import time
import unicodedata
import zipfile
from datetime import date, datetime
from pathlib import Path

import requests
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

PORTAL = "https://portaldatransparencia.gov.br/download-de-dados/"
HOST_ARQUIVOS = "dadosabertos-download.cgu.gov.br"
LIMITE_ZIP = 60_000_000
IDADE_MAXIMA = 20 * 3600  # reimporta depois de 20 horas

SCHEMA = """
CREATE TABLE IF NOT EXISTS importacoes(
 id INTEGER PRIMARY KEY, base TEXT NOT NULL, referencia TEXT NOT NULL, url TEXT NOT NULL,
 arquivo TEXT NOT NULL, sha256 TEXT NOT NULL, linhas INTEGER NOT NULL, ignoradas INTEGER NOT NULL,
 importado_em INTEGER NOT NULL, original BLOB);
CREATE TABLE IF NOT EXISTS sancoes(
 base TEXT NOT NULL, codigo TEXT NOT NULL, tipo_pessoa TEXT, doc_chave TEXT, doc_cifrado BLOB,
 doc_exibicao TEXT, raiz TEXT, nome TEXT, nome_busca TEXT, razao_social TEXT, categoria TEXT,
 inicio TEXT, fim TEXT, publicacao TEXT, transito TEXT, abrangencia TEXT, orgao TEXT, uf TEXT,
 esfera TEXT, fundamentacao TEXT, processo TEXT, valor TEXT, detalhe TEXT, importacao INTEGER NOT NULL,
 PRIMARY KEY(base,codigo));
CREATE INDEX IF NOT EXISTS sancoes_doc ON sancoes(doc_chave);
CREATE INDEX IF NOT EXISTS sancoes_raiz ON sancoes(raiz);
CREATE INDEX IF NOT EXISTS sancoes_nome ON sancoes(nome_busca);
CREATE TABLE IF NOT EXISTS pep(
 id INTEGER PRIMARY KEY, cpf_mascarado TEXT, cpf_meio TEXT, nome TEXT, nome_busca TEXT, sigla TEXT,
 funcao TEXT, nivel TEXT, orgao TEXT, inicio TEXT, fim TEXT, fim_carencia TEXT, importacao INTEGER NOT NULL);
CREATE INDEX IF NOT EXISTS pep_meio ON pep(cpf_meio);
CREATE INDEX IF NOT EXISTS pep_nome ON pep(nome_busca);
CREATE TABLE IF NOT EXISTS travas(nome TEXT PRIMARY KEY, ate REAL NOT NULL);
"""

# Cabeçalhos conferidos nos arquivos publicados em 13 a 16/11/2026.
CABECALHOS = {
    "ceis": ["CADASTRO", "CÓDIGO DA SANÇÃO", "TIPO DE PESSOA", "CPF OU CNPJ DO SANCIONADO",
             "NOME DO SANCIONADO", "NOME INFORMADO PELO ÓRGÃO SANCIONADOR", "RAZÃO SOCIAL - CADASTRO RECEITA",
             "NOME FANTASIA - CADASTRO RECEITA", "NÚMERO DO PROCESSO", "CATEGORIA DA SANÇÃO",
             "DATA INÍCIO SANÇÃO", "DATA FINAL SANÇÃO", "DATA PUBLICAÇÃO", "PUBLICAÇÃO",
             "DETALHAMENTO DO MEIO DE PUBLICAÇÃO", "DATA DO TRÂNSITO EM JULGADO", "ABRAGÊNCIA DA SANÇÃO",
             "ÓRGÃO SANCIONADOR", "UF ÓRGÃO SANCIONADOR", "ESFERA ÓRGÃO SANCIONADOR", "FUNDAMENTAÇÃO LEGAL",
             "DATA ORIGEM INFORMAÇÃO", "ORIGEM INFORMAÇÕES", "OBSERVAÇÕES"],
    "cepim": ["CNPJ ENTIDADE", "NOME ENTIDADE", "NÚMERO CONVÊNIO", "ÓRGÃO CONCEDENTE", "MOTIVO DO IMPEDIMENTO"],
    "leniencia": ["ID DO ACORDO", "CNPJ DO SANCIONADO", "RAZÃO SOCIAL – CADASTRO RECEITA",
                  "NOME FANTASIA – CADASTRO RECEITA", "DATA DE INÍCIO DO ACORDO", "DATA DE FIM DO ACORDO",
                  "SITUAÇÃO DO ACORDO DE LENIÊNICA", "DATA DA INFORMAÇÃO", "NÚMERO DO PROCESSO",
                  "TERMOS DO ACORDO", "ÓRGÃO SANCIONADOR"],
    "pep": ["CPF", "Nome_PEP", "Sigla_Função", "Descrição_Função", "Nível_Função", "Nome_Órgão",
            "Data_Início_Exercício", "Data_Fim_Exercício", "Data_Fim_Carência"],
}
CABECALHOS["cnep"] = CABECALHOS["ceis"][:10] + ["VALOR DA MULTA"] + CABECALHOS["ceis"][10:]

# Página de download (lista a data mais recente) e nome do CSV dentro do ZIP.
BASES = {
    "ceis": dict(pagina="ceis", origem="CEIS", csv="_CEIS.csv", diario=True,
                 nome="Cadastro de Empresas Inidôneas e Suspensas (CEIS)"),
    "cnep": dict(pagina="cnep", origem="CNEP", csv="_CNEP.csv", diario=True,
                 nome="Cadastro Nacional de Empresas Punidas (CNEP)"),
    "cepim": dict(pagina="cepim", origem="CEPIM", csv="_CEPIM.csv", diario=True,
                  nome="Cadastro de Entidades Privadas sem Fins Lucrativos Impedidas (CEPIM)"),
    "leniencia": dict(pagina="acordos-leniencia", origem="AcordosLeniencia", csv="_Acordos.csv", diario=True,
                      nome="Acordos de leniência"),
    "pep": dict(pagina="pep", origem="PEP", csv="_PEP.csv", diario=False,
                nome="Pessoas Expostas Politicamente (PEP)"),
}


class FonteIndisponivel(Exception):
    pass


def so_digitos(valor):
    return re.sub(r"\D", "", valor or "")


def normalizar_nome(nome):
    """Maiúsculas, sem acento e sem pontuação, com um espaço entre palavras."""
    sem_acento = unicodedata.normalize("NFD", nome or "").encode("ascii", "ignore").decode()
    return " ".join(re.sub(r"[^A-Z0-9 ]", " ", sem_acento.upper()).split())


def data_iso(valor):
    """DD/MM/AAAA → AAAA-MM-DD. Valores como "Não informada" viram None."""
    valor = (valor or "").strip()
    if re.fullmatch(r"\d{2}/\d{2}/\d{4}", valor):
        return datetime.strptime(valor, "%d/%m/%Y").date().isoformat()
    return None


def mascarar_cpf(digitos):
    return f"***.{digitos[3:6]}.{digitos[6:9]}-**"


def formatar_cnpj(d):
    return f"{d[:2]}.{d[2:5]}.{d[5:8]}/{d[8:12]}-{d[12:]}"


def cnpj_valido(d):
    if not re.fullmatch(r"\d{14}", d) or len(set(d)) == 1:
        return False
    def dv(base, pesos):
        resto = sum(int(a) * b for a, b in zip(base, pesos)) % 11
        return "0" if resto < 2 else str(11 - resto)
    p1 = [5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2]
    return d[12] == dv(d[:12], p1) and d[13] == dv(d[:13], [6] + p1)


def cpf_valido(d):
    if not re.fullmatch(r"\d{11}", d) or len(set(d)) == 1:
        return False
    for n in (9, 10):
        resto = sum(int(d[i]) * (n + 1 - i) for i in range(n)) * 10 % 11
        if str(resto % 10) != d[n]:
            return False
    return True


def vigente(inicio, fim, hoje=None):
    """Situação na data de hoje, a partir das datas publicadas."""
    hoje = (hoje or date.today()).isoformat()
    if inicio and inicio > hoje:
        return "futura"
    if fim and fim < hoje:
        return "encerrada"
    return "vigente"


class Registros:
    """Base local dos cadastros. Uma conexão por instância."""

    def __init__(self, caminho, chave_b64):
        Path(caminho).parent.mkdir(parents=True, exist_ok=True)
        self.db = sqlite3.connect(caminho, timeout=30)
        self.db.executescript(SCHEMA)
        chave = base64.b64decode(chave_b64, validate=True)
        self._cifra = AESGCM(chave)
        # Chave derivada só para busca de documentos: o hash não serve para mais nada.
        self._hmac = hmac.digest(chave, b"registros-documento-v1", "sha256")

    def close(self):
        self.db.close()

    def selar(self, contexto, dados):
        """AES-GCM com o contexto como dado associado, no mesmo formato do núcleo (IV + texto cifrado)."""
        iv = os.urandom(12)
        return iv + self._cifra.encrypt(iv, dados, contexto.encode())

    def abrir(self, contexto, dados):
        return self._cifra.decrypt(dados[:12], dados[12:], contexto.encode())

    def chave_documento(self, digitos):
        return hmac.new(self._hmac, digitos.encode(), "sha256").hexdigest()

    # ─── Importação ─────────────────────────────────────────────────────────

    def trava(self, nome, segundos):
        """Trava entre processos (gunicorn tem vários workers)."""
        agora = time.time()
        with self.db:
            cur = self.db.execute(
                "INSERT INTO travas VALUES(?,?) ON CONFLICT(nome) DO UPDATE SET ate=excluded.ate WHERE travas.ate<?",
                (nome, agora + segundos, agora))
            return cur.rowcount == 1

    def soltar(self, nome):
        with self.db:
            self.db.execute("DELETE FROM travas WHERE nome=?", (nome,))

    def ultima(self, base):
        return self.db.execute(
            "SELECT id,referencia,url,arquivo,sha256,linhas,ignoradas,importado_em FROM importacoes "
            "WHERE base=? ORDER BY id DESC LIMIT 1", (base,)).fetchone()

    def importar(self, base, sessao=None, forcar=False):
        """Baixa o arquivo mais recente da base e substitui o retrato anterior.

        :return: dicionário com o resultado, ou ``None`` se a base já estava atualizada
        """
        if base not in BASES:
            raise ValueError("Base desconhecida")
        ultima = self.ultima(base)
        if ultima and not forcar and ultima[7] > time.time() - IDADE_MAXIMA:
            return None
        sessao = sessao or requests.Session()
        referencia, url, conteudo = baixar(sessao, base)
        digest = hashlib.sha256(conteudo).hexdigest()
        if ultima and ultima[4] == digest and not forcar:
            # Mesmo arquivo: só registra a verificação.
            with self.db:
                self.db.execute("UPDATE importacoes SET importado_em=? WHERE id=?", (int(time.time()), ultima[0]))
            return dict(base=base, referencia=referencia, sha256=digest, linhas=ultima[5], inalterado=True)

        nome_csv, linhas = ler_csv(base, conteudo)
        with self.db:
            cur = self.db.execute(
                "INSERT INTO importacoes(base,referencia,url,arquivo,sha256,linhas,ignoradas,importado_em,original) "
                "VALUES(?,?,?,?,?,0,0,?,?)",
                (base, referencia, url, nome_csv, digest, int(time.time()),
                 self.selar(f"original/{base}/{digest}", conteudo)))
            importacao = cur.lastrowid
            # Só o original mais recente fica guardado; os anteriores mantêm o hash.
            self.db.execute("UPDATE importacoes SET original=NULL WHERE base=? AND id<>?", (base, importacao))
            if base == "pep":
                self.db.execute("DELETE FROM pep")
                gravadas, ignoradas = self._gravar_pep(linhas, importacao)
            else:
                self.db.execute("DELETE FROM sancoes WHERE base=?", (base,))
                gravadas, ignoradas = self._gravar_sancoes(base, linhas, importacao)
            self.db.execute("UPDATE importacoes SET linhas=?, ignoradas=? WHERE id=?",
                            (gravadas, ignoradas, importacao))
        return dict(base=base, referencia=referencia, sha256=digest, linhas=gravadas, ignoradas=ignoradas)

    def _documento(self, bruto, tipo):
        """Separa CPF (cifrado, mascarado) de CNPJ (público) e de identificadores fora do padrão."""
        d = so_digitos(bruto)
        if len(d) == 11 and tipo != "J":
            return "F", self.chave_documento(d), self.selar("doc/" + d, d.encode()), mascarar_cpf(d), None
        if len(d) == 14:
            return "J", self.chave_documento(d), None, formatar_cnpj(d), d[:8]
        # Estrangeiras e registros sem documento: guarda como publicado, sem chave de busca.
        return tipo or "?", None, None, (bruto or "").strip() or None, None

    def _gravar_sancoes(self, base, linhas, importacao):
        gravadas = ignoradas = 0
        for r in linhas:
            if base in ("ceis", "cnep"):
                codigo = r["CÓDIGO DA SANÇÃO"]
                tipo, chave, cifrado, exibicao, raiz = self._documento(r["CPF OU CNPJ DO SANCIONADO"], r["TIPO DE PESSOA"])
                nome = r["NOME DO SANCIONADO"] or r["NOME INFORMADO PELO ÓRGÃO SANCIONADOR"]
                valores = dict(razao_social=r["RAZÃO SOCIAL - CADASTRO RECEITA"] or None,
                               categoria=r["CATEGORIA DA SANÇÃO"], inicio=data_iso(r["DATA INÍCIO SANÇÃO"]),
                               fim=data_iso(r["DATA FINAL SANÇÃO"]), publicacao=data_iso(r["DATA PUBLICAÇÃO"]),
                               transito=data_iso(r["DATA DO TRÂNSITO EM JULGADO"]),
                               abrangencia=r["ABRAGÊNCIA DA SANÇÃO"], orgao=r["ÓRGÃO SANCIONADOR"],
                               uf=r["UF ÓRGÃO SANCIONADOR"] or None, esfera=r["ESFERA ÓRGÃO SANCIONADOR"] or None,
                               fundamentacao=r["FUNDAMENTAÇÃO LEGAL"], processo=r["NÚMERO DO PROCESSO"] or None,
                               valor=(r.get("VALOR DA MULTA") or "").replace(".", "").replace(",", ".") or None,
                               detalhe=r["OBSERVAÇÕES"] or None)
            elif base == "cepim":
                codigo = r["CNPJ ENTIDADE"] + "/" + r["NÚMERO CONVÊNIO"]
                tipo, chave, cifrado, exibicao, raiz = self._documento(r["CNPJ ENTIDADE"], "J")
                nome = r["NOME ENTIDADE"]
                valores = dict(categoria="Impedimento de receber transferências (CEPIM)",
                               orgao=r["ÓRGÃO CONCEDENTE"], processo="Convênio " + r["NÚMERO CONVÊNIO"],
                               detalhe=r["MOTIVO DO IMPEDIMENTO"])
            else:  # leniencia
                # Um acordo abrange várias empresas do grupo: uma linha por empresa.
                codigo = r["ID DO ACORDO"] + "/" + r["CNPJ DO SANCIONADO"]
                tipo, chave, cifrado, exibicao, raiz = self._documento(r["CNPJ DO SANCIONADO"], "J")
                nome = r["RAZÃO SOCIAL – CADASTRO RECEITA"] or r["NOME FANTASIA – CADASTRO RECEITA"]
                valores = dict(categoria="Acordo de leniência — " + r["SITUAÇÃO DO ACORDO DE LENIÊNICA"],
                               inicio=data_iso(r["DATA DE INÍCIO DO ACORDO"]), fim=data_iso(r["DATA DE FIM DO ACORDO"]),
                               orgao=r["ÓRGÃO SANCIONADOR"], processo=r["NÚMERO DO PROCESSO"] or None,
                               detalhe=r["TERMOS DO ACORDO"])
            if not codigo or not nome:
                ignoradas += 1
                continue
            self.db.execute(
                "INSERT OR REPLACE INTO sancoes(base,codigo,tipo_pessoa,doc_chave,doc_cifrado,doc_exibicao,raiz,nome,"
                "nome_busca,razao_social,categoria,inicio,fim,publicacao,transito,abrangencia,orgao,uf,esfera,"
                "fundamentacao,processo,valor,detalhe,importacao) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                (base, codigo, tipo, chave, cifrado, exibicao, raiz, nome, normalizar_nome(nome),
                 valores.get("razao_social"), valores.get("categoria"), valores.get("inicio"), valores.get("fim"),
                 valores.get("publicacao"), valores.get("transito"), valores.get("abrangencia"), valores.get("orgao"),
                 valores.get("uf"), valores.get("esfera"), valores.get("fundamentacao"), valores.get("processo"),
                 valores.get("valor"), valores.get("detalhe"), importacao))
            gravadas += 1
        return gravadas, ignoradas

    def _gravar_pep(self, linhas, importacao):
        gravadas = ignoradas = 0
        for r in linhas:
            mascara = r["CPF"].strip()
            meio = so_digitos(mascara)
            if not re.fullmatch(r"\*\*\*\.\d{3}\.\d{3}-\*\*", mascara) or not r["Nome_PEP"].strip():
                ignoradas += 1
                continue
            self.db.execute(
                "INSERT INTO pep(cpf_mascarado,cpf_meio,nome,nome_busca,sigla,funcao,nivel,orgao,inicio,fim,fim_carencia,"
                "importacao) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
                (mascara, meio, r["Nome_PEP"].strip(), normalizar_nome(r["Nome_PEP"]), r["Sigla_Função"] or None,
                 r["Descrição_Função"] or None, r["Nível_Função"] or None, r["Nome_Órgão"] or None,
                 data_iso(r["Data_Início_Exercício"]), data_iso(r["Data_Fim_Exercício"]),
                 data_iso(r["Data_Fim_Carência"]), importacao))
            gravadas += 1
        return gravadas, ignoradas

    # ─── Consultas ──────────────────────────────────────────────────────────

    def situacao(self):
        """Última importação de cada base, para a tela de procedência."""
        saida = []
        for base, cfg in BASES.items():
            u = self.ultima(base)
            saida.append(dict(base=base, nome=cfg["nome"], referencia=u[1] if u else None, url=u[2] if u else None,
                              arquivo=u[3] if u else None, sha256=u[4] if u else None,
                              registros=u[5] if u else 0, ignorados=u[6] if u else 0,
                              verificadoEm=u[7] if u else None,
                              pagina=PORTAL + cfg["pagina"]))
        return saida

    def _procedencia(self, importacao):
        r = self.db.execute("SELECT base,referencia,url,arquivo,sha256,importado_em FROM importacoes WHERE id=?",
                            (importacao,)).fetchone()
        return dict(base=r[0], referencia=r[1], url=r[2], arquivo=r[3], sha256=r[4], importadoEm=r[5]) if r else None

    def _sancao(self, linha, correspondencia, confianca):
        (base, codigo, tipo, doc, nome, razao, categoria, inicio, fim, publicacao, transito, abrangencia, orgao,
         uf, esfera, fundamentacao, processo, valor, detalhe, importacao) = linha
        return dict(cadastro=base.upper(), codigo=codigo, tipoPessoa=tipo, documento=doc, nome=nome,
                    razaoSocial=razao, categoria=categoria, inicio=inicio, fim=fim, publicacao=publicacao,
                    transitoEmJulgado=transito, abrangencia=abrangencia, orgaoSancionador=orgao, uf=uf,
                    esfera=esfera, fundamentacao=fundamentacao, processo=processo, valorMulta=valor,
                    detalhe=detalhe, situacao=vigente(inicio, fim), correspondencia=correspondencia,
                    confianca=confianca, fonte=self._procedencia(importacao))

    _COLUNAS = ("base,codigo,tipo_pessoa,doc_exibicao,nome,razao_social,categoria,inicio,fim,publicacao,transito,"
                "abrangencia,orgao,uf,esfera,fundamentacao,processo,valor,detalhe,importacao")

    def sancoes_por_cnpj(self, cnpj):
        """Sanções do CNPJ exato e, separadas, as de outros estabelecimentos da mesma raiz."""
        d = so_digitos(cnpj)
        if not cnpj_valido(d):
            raise ValueError("CNPJ inválido")
        exatas = [self._sancao(l, "CNPJ idêntico", "alta") for l in self.db.execute(
            f"SELECT {self._COLUNAS} FROM sancoes WHERE doc_chave=? ORDER BY inicio DESC", (self.chave_documento(d),))]
        raiz = [self._sancao(l, "mesma raiz de CNPJ (outro estabelecimento da empresa)", "média") for l in self.db.execute(
            f"SELECT {self._COLUNAS} FROM sancoes WHERE raiz=? AND doc_chave<>? ORDER BY inicio DESC",
            (d[:8], self.chave_documento(d)))]
        return exatas + raiz

    def sancoes_por_cpf(self, cpf):
        d = so_digitos(cpf)
        if not cpf_valido(d):
            raise ValueError("CPF inválido")
        return [self._sancao(l, "CPF idêntico", "alta") for l in self.db.execute(
            f"SELECT {self._COLUNAS} FROM sancoes WHERE doc_chave=? ORDER BY inicio DESC", (self.chave_documento(d),))]

    def sancoes_por_nome(self, nome, pessoas_fisicas=False, limite=50):
        """Busca por nome. Correspondência só por nome tem confiança baixa e não gera alerta sozinha."""
        termo = normalizar_nome(nome)
        if len(termo) < 4:
            raise ValueError("Informe ao menos 4 letras do nome")
        filtro = "" if pessoas_fisicas else " AND tipo_pessoa<>'F'"
        return [self._sancao(l, "nome semelhante", "baixa") for l in self.db.execute(
            f"SELECT {self._COLUNAS} FROM sancoes WHERE nome_busca LIKE ?{filtro} ORDER BY nome LIMIT ?",
            ("%" + termo + "%", limite))]

    def pep(self, nome=None, cpf=None, limite=50):
        """Agentes na lista de PEP. Com CPF completo, compara os seis dígitos visíveis e o nome."""
        if cpf:
            d = so_digitos(cpf)
            if not cpf_valido(d):
                raise ValueError("CPF inválido")
            linhas = self.db.execute("SELECT cpf_mascarado,nome,nome_busca,sigla,funcao,nivel,orgao,inicio,fim,"
                                     "fim_carencia,importacao FROM pep WHERE cpf_meio=?", (d[3:9],)).fetchall()
            alvo = normalizar_nome(nome) if nome else None
            saida = []
            for l in linhas:
                if alvo and l[2] == alvo:
                    corr, conf = "dígitos visíveis do CPF e nome idênticos", "alta"
                elif alvo:
                    continue  # mesmo trecho de CPF com nome diferente: outra pessoa
                else:
                    corr, conf = "somente dígitos visíveis do CPF — confirme o nome", "baixa"
                saida.append(self._pep(l, corr, conf))
            return saida
        termo = normalizar_nome(nome or "")
        if len(termo) < 4:
            raise ValueError("Informe ao menos 4 letras do nome ou um CPF")
        return [self._pep(l, "nome semelhante", "baixa") for l in self.db.execute(
            "SELECT cpf_mascarado,nome,nome_busca,sigla,funcao,nivel,orgao,inicio,fim,fim_carencia,importacao "
            "FROM pep WHERE nome_busca LIKE ? ORDER BY nome LIMIT ?", ("%" + termo + "%", limite))]

    def _pep(self, l, correspondencia, confianca):
        mascara, nome, _, sigla, funcao, nivel, orgao, inicio, fim, carencia, importacao = l
        hoje = date.today().isoformat()
        if fim and fim < hoje:
            situacao = "em carência" if carencia and carencia >= hoje else "encerrado"
        else:
            situacao = "em exercício"
        return dict(cpf=mascara, nome=nome, sigla=sigla, funcao=funcao, nivel=nivel, orgao=orgao, inicio=inicio,
                    fim=fim, fimCarencia=carencia, situacao=situacao, correspondencia=correspondencia,
                    confianca=confianca, fonte=self._procedencia(importacao))


# ─── Download ───────────────────────────────────────────────────────────────

def referencia_mais_recente(sessao, base):
    """Lê na página do Portal a data do arquivo mais recente publicado."""
    cfg = BASES[base]
    resp = sessao.get(PORTAL + cfg["pagina"], timeout=(8, 30))
    if resp.status_code != 200:
        raise FonteIndisponivel(f"Portal da Transparência retornou HTTP {resp.status_code}")
    datas = re.findall(r'arquivos\.push\(\{"ano"\s*:\s*"(\d{4})",\s*"mes"\s*:\s*"(\d{2})",\s*"dia"\s*:\s*"(\d{0,2})",'
                       r'\s*"origem"\s*:\s*"' + re.escape(cfg["origem"]) + '"', resp.text)
    if not datas:
        raise FonteIndisponivel("A página do Portal não lista arquivos desta base")
    ano, mes, dia = max(datas)
    return ano + mes + (dia if cfg["diario"] else "")


def baixar(sessao, base):
    referencia = referencia_mais_recente(sessao, base)
    url = PORTAL + BASES[base]["pagina"] + "/" + referencia
    resp = sessao.get(url, timeout=(8, 60), allow_redirects=False)
    destino = resp.headers.get("Location", "")
    if resp.status_code not in (301, 302) or requests.utils.urlparse(destino).hostname != HOST_ARQUIVOS:
        raise FonteIndisponivel("O Portal não redirecionou para o servidor oficial de arquivos")
    with sessao.get(destino, timeout=(8, 120), stream=True, allow_redirects=False) as arq:
        if arq.status_code != 200:
            raise FonteIndisponivel(f"Arquivo de {referencia} indisponível (HTTP {arq.status_code})")
        dados = bytearray()
        for bloco in arq.iter_content(262144):
            dados.extend(bloco)
            if len(dados) > LIMITE_ZIP:
                raise FonteIndisponivel("Arquivo acima do limite configurado")
    return referencia, destino, bytes(dados)


def ler_csv(base, conteudo):
    """Abre o ZIP, confere o cabeçalho esperado e devolve as linhas como dicionários."""
    try:
        arquivo = zipfile.ZipFile(io.BytesIO(conteudo))
    except zipfile.BadZipFile as e:
        raise FonteIndisponivel("O arquivo recebido não é um ZIP válido") from e
    nomes = [i.filename for i in arquivo.infolist() if i.filename.endswith(BASES[base]["csv"])]
    if len(nomes) != 1:
        raise FonteIndisponivel("Layout do ZIP diferente do esperado")
    bruto = arquivo.read(nomes[0])
    try:
        texto = bruto.decode("utf-8-sig")
    except UnicodeDecodeError:
        texto = bruto.decode("cp1252")
    leitor = csv.DictReader(io.StringIO(texto, newline=""), delimiter=";")
    if leitor.fieldnames != CABECALHOS[base]:
        # Coluna nova ou renomeada: falha em vez de gravar campos trocados.
        raise FonteIndisponivel(f"Cabeçalho de {base.upper()} mudou na fonte; revise o importador")
    return nomes[0], list(leitor)


# ─── Atualização em segundo plano ───────────────────────────────────────────

_iniciado = threading.Lock()
_rodando = False


def caminho_padrao():
    return os.getenv("INTELLIGENCE_DB", "intelligence.sqlite") + ".registros"


def atualizar_tudo(caminho=None, chave=None, sessao=None):
    """Importa as bases vencidas. Uma trava evita importação duplicada entre workers."""
    reg = Registros(caminho or caminho_padrao(), chave or os.environ["INTELLIGENCE_KEY"])
    resultados = []
    try:
        if not reg.trava("importacao", 1800):
            return resultados
        try:
            for base in BASES:
                try:
                    r = reg.importar(base, sessao)
                    if r:
                        resultados.append(r)
                except (FonteIndisponivel, requests.RequestException) as e:
                    resultados.append(dict(base=base, erro=str(e)))
        finally:
            reg.soltar("importacao")
    finally:
        reg.close()
    return resultados


def iniciar_atualizacao_periodica(intervalo=3600):
    """Inicia, uma vez por processo, a verificação horária das bases."""
    global _rodando
    # Ligado só no container (Dockerfile); testes e execução local não vão à rede sem pedir.
    if os.getenv("INTELLIGENCE_REGISTROS_AUTOMATICO", "0") != "1" or not os.getenv("INTELLIGENCE_KEY"):
        return
    with _iniciado:
        if _rodando:
            return
        _rodando = True

    def laco():
        import logging
        while True:
            try:
                for r in atualizar_tudo():
                    logging.getLogger("registros").info("Cadastros oficiais: %s", r)
            except Exception:
                logging.getLogger("registros").exception("Falha ao atualizar cadastros oficiais")
            time.sleep(intervalo)

    threading.Thread(target=laco, name="registros-oficiais", daemon=True).start()


if __name__ == "__main__":
    import json
    import sys
    if sys.argv[1:] != ["importar"]:
        sys.exit("Uso: python3 registros.py importar")
    print(json.dumps(atualizar_tudo(), ensure_ascii=False, indent=2))
