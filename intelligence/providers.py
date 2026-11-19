"""Registro de provedores de dados da inteligência investigativa.

Cada provedor documenta de onde vêm os dados, como se autentica, o que devolve,
quanto custa, quais limites tem e com que fundamento é usado. A tela de
procedência e o endpoint ``/providers`` leem daqui; nada é presumido sobre
liberação de acesso: provedor que exige credencial aparece como "requer
credencial" até a variável correspondente ser configurada no servidor.

O campo ``baseLegal`` registra o fundamento declarado pelo projeto. Ele precisa
ser validado pelo encarregado de dados antes de uso institucional.
"""
import os

DADOS_PUBLICOS = ("LGPD, art. 7º, §§ 3º e 4º (dados tornados públicos pelo titular ou de acesso público), "
                  "observadas a finalidade, a boa-fé e o interesse público que justificaram a publicação; "
                  "Lei 12.527/2011 (Lei de Acesso à Informação)")
DADOS_ABERTOS = "Lei 12.527/2011 (Lei de Acesso à Informação) e Decreto 8.777/2016 (Política de Dados Abertos)"
FINALIDADE_CONTROLE = "Controle social e fiscalização da aplicação de recursos públicos"

PROVEDORES = [
    dict(codigo="ceis", nome="Cadastro de Empresas Inidôneas e Suspensas (CEIS)", orgao="CGU",
         url="https://portaldatransparencia.gov.br/download-de-dados/ceis",
         documentacao="https://portaldatransparencia.gov.br/sancoes/ceis",
         autenticacao="nenhuma (arquivo aberto)", credencial=None,
         endpoints=["GET /download-de-dados/ceis/{AAAAMMDD} → ZIP com CSV"],
         campos=["código da sanção", "tipo de pessoa", "CPF ou CNPJ", "nome", "categoria", "início", "fim",
                 "trânsito em julgado", "abrangência", "órgão sancionador", "fundamentação legal", "processo"],
         custo="gratuito", limites="um arquivo por dia; só o arquivo mais recente fica disponível",
         baseLegal=DADOS_PUBLICOS, finalidade=FINALIDADE_CONTROLE,
         atualizacao="diária; importado a cada 20 h", modulo="registros",
         observacao="Publica CPF completo de pessoas físicas. Guardado cifrado e exibido mascarado; "
                    "consulta de pessoa física só para perfis autenticados."),
    dict(codigo="cnep", nome="Cadastro Nacional de Empresas Punidas (CNEP)", orgao="CGU",
         url="https://portaldatransparencia.gov.br/download-de-dados/cnep",
         documentacao="https://portaldatransparencia.gov.br/sancoes/cnep",
         autenticacao="nenhuma (arquivo aberto)", credencial=None,
         endpoints=["GET /download-de-dados/cnep/{AAAAMMDD} → ZIP com CSV"],
         campos=["mesmos do CEIS", "valor da multa"],
         custo="gratuito", limites="um arquivo por dia", baseLegal=DADOS_PUBLICOS, finalidade=FINALIDADE_CONTROLE,
         atualizacao="diária; importado a cada 20 h", modulo="registros",
         observacao="Punições da Lei Anticorrupção (Lei 12.846/2013)."),
    dict(codigo="cepim", nome="Entidades Privadas sem Fins Lucrativos Impedidas (CEPIM)", orgao="CGU",
         url="https://portaldatransparencia.gov.br/download-de-dados/cepim",
         documentacao="https://portaldatransparencia.gov.br/sancoes/cepim",
         autenticacao="nenhuma (arquivo aberto)", credencial=None,
         endpoints=["GET /download-de-dados/cepim/{AAAAMMDD} → ZIP com CSV"],
         campos=["CNPJ", "nome da entidade", "convênio", "órgão concedente", "motivo do impedimento"],
         custo="gratuito", limites="publicação não é diária", baseLegal=DADOS_ABERTOS,
         finalidade=FINALIDADE_CONTROLE, atualizacao="conforme publicação; verificado a cada 20 h",
         modulo="registros", observacao="Sem datas de início e fim: a fonte não as publica."),
    dict(codigo="leniencia", nome="Acordos de leniência", orgao="CGU",
         url="https://portaldatransparencia.gov.br/download-de-dados/acordos-leniencia",
         documentacao="https://portaldatransparencia.gov.br/sancoes/acordos-leniencia",
         autenticacao="nenhuma (arquivo aberto)", credencial=None,
         endpoints=["GET /download-de-dados/acordos-leniencia/{AAAAMMDD} → ZIP com CSV"],
         campos=["acordo", "CNPJ ou identificador estrangeiro", "razão social", "início", "fim", "situação",
                 "processo", "termos", "órgão"],
         custo="gratuito", limites="publicação não é diária", baseLegal=DADOS_ABERTOS,
         finalidade=FINALIDADE_CONTROLE, atualizacao="conforme publicação; verificado a cada 20 h",
         modulo="registros",
         observacao="Acordo de leniência é colaboração com a autoridade, não condenação."),
    dict(codigo="pep", nome="Pessoas Expostas Politicamente (PEP)", orgao="CGU",
         url="https://portaldatransparencia.gov.br/download-de-dados/pep",
         documentacao="https://portaldatransparencia.gov.br/download-de-dados/pep",
         autenticacao="nenhuma (arquivo aberto)", credencial=None,
         endpoints=["GET /download-de-dados/pep/{AAAAMM} → ZIP com CSV"],
         campos=["CPF mascarado", "nome", "função", "nível", "órgão", "início", "fim", "fim da carência"],
         custo="gratuito", limites="publicação mensal irregular", baseLegal=DADOS_PUBLICOS,
         finalidade="Diligência reforçada sobre agentes públicos (Resolução COAF 40/2021)",
         atualizacao="mensal; verificado a cada 20 h", modulo="registros",
         observacao="Ser PEP é indicador de diligência, nunca de irregularidade. Consulta só para perfis autenticados."),
    dict(codigo="pncp", nome="Portal Nacional de Contratações Públicas", orgao="Ministério da Gestão",
         url="https://pncp.gov.br/api/consulta", documentacao="https://pncp.gov.br/api/consulta/swagger-ui/index.html",
         autenticacao="nenhuma", credencial=None, endpoints=["GET /v1/contratos"],
         campos=["contrato", "compra", "fornecedor", "órgão", "objeto", "valor global", "publicação"],
         custo="gratuito", limites="até 32 dias por coleta; 1 requisição por segundo neste serviço",
         baseLegal=DADOS_ABERTOS, finalidade=FINALIDADE_CONTROLE, atualizacao="sob demanda, cache de 15 min",
         modulo="conectores"),
    dict(codigo="transparencia", nome="API do Portal da Transparência", orgao="CGU",
         url="https://api.portaldatransparencia.gov.br/api-de-dados",
         documentacao="https://api.portaldatransparencia.gov.br/swagger-ui/index.html",
         autenticacao="chave no cabeçalho chave-api-dados", credencial="TRANSPARENCIA_API_KEY",
         endpoints=["GET /contratos"], campos=["contrato", "órgão", "valor final da compra"],
         custo="gratuito, com cadastro", limites="limite de requisições por minuto definido pela CGU",
         baseLegal=DADOS_ABERTOS, finalidade=FINALIDADE_CONTROLE, atualizacao="sob demanda", modulo="conectores"),
    dict(codigo="datajud", nome="API Pública do DataJud", orgao="CNJ",
         url="https://api-publica.datajud.cnj.jus.br", documentacao="https://datajud-wiki.cnj.jus.br/api-publica/",
         autenticacao="chave pública no cabeçalho Authorization: APIKey", credencial="DATAJUD_API_KEY",
         endpoints=["POST /api_publica_{tribunal}/_search"], campos=["metadados do processo", "movimentações"],
         custo="gratuito", limites="processos sob sigilo não são retornados",
         baseLegal="Resolução CNJ 331/2020 e Portaria CNJ 160/2020; LGPD, art. 7º, VI",
         finalidade=FINALIDADE_CONTROLE, atualizacao="sob demanda", modulo="conectores"),
    dict(codigo="tcu", nome="Certidões do TCU", orgao="TCU", url="https://certidoes-apf.apps.tcu.gov.br/",
         documentacao="https://certidoes-apf.apps.tcu.gov.br/", autenticacao="nenhuma", credencial=None,
         endpoints=["GET /api/rest/publico/certidoes/{cnpj}"], campos=["tipo de certidão", "situação"],
         custo="gratuito", limites="consulta por CNPJ", baseLegal=DADOS_ABERTOS,
         finalidade=FINALIDADE_CONTROLE, atualizacao="sob demanda", modulo="conectores"),
    dict(codigo="receita-cnpj", nome="Cadastro Nacional da Pessoa Jurídica (arquivos abertos)", orgao="Receita Federal",
         url="https://arquivos.receitafederal.gov.br/index.php/s/YggdBLfdninEJX9",
         documentacao="https://www.gov.br/receitafederal/pt-br/assuntos/orientacao-tributaria/cadastros/consultas/dados-publicos-cnpj",
         autenticacao="nenhuma", credencial=None, endpoints=["arquivos mensais Empresas, Estabelecimentos e Socios"],
         campos=["razão social", "CNAE", "abertura", "capital", "endereço", "sócios com CPF mascarado"],
         custo="gratuito", limites="arquivos de vários gigabytes; publicação mensal",
         baseLegal=DADOS_ABERTOS, finalidade=FINALIDADE_CONTROLE, atualizacao="mensal", modulo="conectores"),
    dict(codigo="siconfi", nome="SICONFI — Declaração de Contas Anuais", orgao="Tesouro Nacional",
         url="https://apidatalake.tesouro.gov.br/ords/siconfi/tt", documentacao="https://apidatalake.tesouro.gov.br/docs/siconfi/",
         autenticacao="nenhuma", credencial=None, endpoints=["GET /dca"], campos=["contas por anexo e coluna"],
         custo="gratuito", limites="responde HTTP 429 acima de algumas centenas de consultas por minuto",
         baseLegal=DADOS_ABERTOS, finalidade=FINALIDADE_CONTROLE, atualizacao="anual", modulo="conectores"),
    dict(codigo="apibrasil", nome="API Brasil (provedor privado)", orgao="empresa privada",
         url="https://www.apibrasil.com.br/", documentacao=None,
         autenticacao="token do contrato", credencial="APIBRASIL_TOKEN", endpoints=[],
         campos=[], custo="pago por consulta, conforme contrato", limites="conforme contrato",
         baseLegal=None, finalidade=None, atualizacao=None, modulo=None, desativado=True,
         observacao="Desativado. Exige contrato, documentação dos endpoints, comprovação da origem lícita dos "
                    "dados e base legal registrada antes de qualquer integração. Dados de endereço, renda, "
                    "família e benefícios não serão exibidos sem fundamento legal específico."),
]


def listar(ultimas_respostas=None, registros=None):
    """Provedores com a situação atual: ativo, requer credencial ou desativado.

    :param ultimas_respostas: {fonte: timestamp da última resposta bem-sucedida}
    :param registros: lista de ``Registros.situacao()`` para as bases importadas
    """
    ultimas_respostas = ultimas_respostas or {}
    importadas = {r["base"]: r for r in (registros or [])}
    saida = []
    for p in PROVEDORES:
        item = dict(p)
        if p.get("desativado"):
            item["situacao"] = "desativado"
        elif p["credencial"] and not os.getenv(p["credencial"]):
            item["situacao"] = "requer credencial"
        else:
            item["situacao"] = "ativo"
        # Nunca expõe o valor da credencial, só se ela existe.
        item["credencialConfigurada"] = bool(p["credencial"] and os.getenv(p["credencial"]))
        if p["codigo"] in importadas:
            imp = importadas[p["codigo"]]
            item["ultimaAtualizacao"] = imp["verificadoEm"]
            item["referenciaAtual"] = imp["referencia"]
            item["registros"] = imp["registros"]
            if not imp["verificadoEm"] and item["situacao"] == "ativo":
                item["situacao"] = "ainda não importado"
        else:
            item["ultimaAtualizacao"] = ultimas_respostas.get(p["codigo"])
        saida.append(item)
    return saida
