"""Análise por investigação, com referências persistentes para todos os achados."""
import hashlib
import re
import unicodedata
from collections import defaultdict
from datetime import date
from decimal import Decimal, InvalidOperation, ROUND_HALF_UP
from statistics import median

from storage import encode

MONEY=("ORCAMENTO_INICIAL","ORCAMENTO_ATUALIZADO","RECEITA_PREVISTA","RECEITA_ARRECADADA",
       "RECURSO_RECEBIDO","EMPENHO","LIQUIDACAO","PAGAMENTO","RESTOS_A_PAGAR")
TYPES=set(MONEY)|{"TOTAL_"+k for k in MONEY}|set("CONTRATO LICITACAO ADITIVO SOCIO ADMINISTRADOR AGENTE_PUBLICO BENEFICIARIO ESTABELECIMENTO EMPRESA OBRA PLANO_TRANSFERENCIA PROCESSO AUDITORIA CERTIDAO DOCUMENTO ITEM DISTRITO".split())
SECTIONS=("Resumo executivo","Objeto da investigação","Metodologia","Fontes consultadas","Situação orçamentária",
          "Análise de receitas e despesas","Análise de contratos","Análise de licitações","Análise de fornecedores",
          "Relacionamentos empresariais","Identificação de inconsistências","Possíveis indícios de fraude",
          "Análise de possíveis mecanismos de lavagem","Valores questionáveis","Linha do tempo","Evidências documentais",
          "Limitações da análise","Conclusão técnica","Recomendações de diligências")

def norm(s):
    return " ".join(unicodedata.normalize("NFKC",str(s)).upper().split())

def identifier(s):
    return re.sub(r"[.\s/\-]","",norm(s))

def amount(value):
    try:
        v=Decimal(str(value))
        if not v.is_finite() or abs(v)>Decimal("1e17") or v.as_tuple().exponent < -6:
            raise ValueError
        return v
    except (InvalidOperation,ValueError):
        raise ValueError("Valor monetário inválido") from None

def normalize(raw):
    if not isinstance(raw,dict) or raw.get("tipo") not in TYPES or not str(raw.get("registro") or "").strip():
        raise ValueError("Cada registro exige tipo reconhecido e identificador na origem")
    r={k:str(v).strip() for k,v in raw.items() if type(v) in (int,float,str,Decimal) and str(v).strip()}
    for k in ("cpf","cnpj","socio","administrador","fornecedor","agente","pessoa","processo"):
        if k in r:
            r[k]=identifier(r[k])
    for k in ("contrato","licitacao","orgao","documento","transferencia","endereco","unidade","item","nome","nomeFantasia"):
        if k in r:
            r[k]=norm(r[k])
    for k in ("valor","precoUnitario","precoReferencia","quantidade","quantidadeRecebida","quantidadePaga","patrimonioInicial","patrimonioFinal","ingressosLiquidos","outrosAjustes"):
        if k in r:
            r[k]=str(amount(r[k]))
    if "data" in r:
        r["data"]=date.fromisoformat(r["data"]).isoformat()
    if r["tipo"].removeprefix("TOTAL_") in MONEY and "valor" not in r:
        raise ValueError("Lançamento financeiro sem valor")
    return r

def group(rows,*keys):
    result=defaultdict(list)
    for r in rows:
        if all(r.get(k) for k in keys):
            result[tuple(r[k] for k in keys)].append(r)
    return result

def money(v):
    return str(v.quantize(Decimal(".01"),rounding=ROUND_HALF_UP)) if v is not None else None

def analyze(case,rows,refs):
    alerts=[]
    def alert(rule,items,reason,action,value=None,category="financeiro",confidence="moderado"):
        ids=sorted({r["id"] for r in items})
        alerts.append(dict(id=hashlib.sha256(encode([rule,ids])).hexdigest()[:24],tipo=rule,categoria=category,
            classificacao="indício",descricao=reason,diligencia=action,confianca=confidence,valor=money(value),
            documentos=ids,evidencias=sorted({r["evidencia"] for r in items}),fontes=sorted({r["fonte"] for r in items}),
            entidades=sorted({r[k] for r in items for k in ("orgao","fornecedor","socio","agente") if k in r})))
    # Só unifica fatos de fontes distintas quando o analista fornece uma chave de conciliação.
    consolidated=[]
    for _,items in group(rows,"tipo","chaveConciliacao").items():
        canonical=items[0]
        fields=("valor","orgao","fornecedor","contrato","data","municipio","programa")
        if any(any(r.get(k)!=canonical.get(k) for k in fields) for r in items[1:]):
            alert("CONCILIACAO_DIVERGENTE",items,"As fontes atribuídas ao mesmo fato têm campos incompatíveis.","Reconciliar as fontes antes de incluir estes valores nos totais.")
        else:
            consolidated.append(canonical)
    rows=[r for r in rows if not r.get("chaveConciliacao")]+consolidated
    budgets=[]
    for (org,year,program,place),rs in group([dict(r,exercicio=r.get("exercicio") or r.get("data","")[:4],programa=r.get("programa","—"),municipio=r.get("municipio","—")) for r in rows],"orgao","exercicio","programa","municipio").items():
        vals={}
        evidence=set()
        for kind in MONEY:
            totals=[r for r in rs if r["tipo"]=="TOTAL_"+kind]
            entries=[r for r in rs if r["tipo"]==kind]
            chosen=totals or entries
            evidence.update(r["evidencia"] for r in chosen)
            vals[kind]=None
            if len(totals)>1:
                alert("TOTAIS_CONCORRENTES",totals,"Há mais de um total para a mesma rubrica e recorte.","Conciliar os demonstrativos e suas abrangências.")
            elif chosen:
                vals[kind]=sum(amount(r["valor"]) for r in chosen)
        if not evidence:
            continue
        dot,emp,paid=map(vals.get,("ORCAMENTO_ATUALIZADO","EMPENHO","PAGAMENTO"))
        vals["SALDO_DOTACAO"]=dot-emp if None not in (dot,emp) else None
        vals["EXECUCAO_FINANCEIRA_PERCENTUAL"]=100*paid/dot if dot and dot>0 and paid is not None else None
        budgets.append(dict(orgao=org,exercicio=year,programa=program,municipio=place,evidencias=sorted(evidence),
                            indicadores={k:money(v) for k,v in vals.items()}))
    payments=[r for r in rows if r["tipo"]=="PAGAMENTO" and amount(r["valor"])>0]
    contracts=[r for r in rows if r["tipo"]=="CONTRATO"]
    for _,rs in group(payments,"orgao","fornecedor","contrato","documento","valor","data").items():
        if len(rs)>1 and len({r["fonte"] for r in rs})==1:
            alert("POSSIVEL_DUPLICIDADE",rs,"Pagamentos coincidem em órgão, credor, contrato, documento, valor e data.","Conferir ordens bancárias, estornos e republicações.")
    for r in payments:
        if not r.get("documento"):
            alert("DOCUMENTACAO_INCOMPLETA",[r],"Pagamento sem referência ao comprovante no recorte.","Obter a ordem bancária e a nota fiscal.")
    for _,rs in group(rows,"orgao","contrato").items():
        payments_c=[r for r in rs if r["tipo"]=="PAGAMENTO"]
        for kind in ("LIQUIDACAO","CONTRATO"):
            base=[r for r in rs if r["tipo"]==kind and "valor" in r]
            if payments_c and base and (kind!="CONTRATO" or len(base)==1):
                delta=sum(amount(r["valor"]) for r in payments_c)-sum(amount(r["valor"]) for r in base)
                if delta>0:
                    alert("PAGO_ACIMA_"+kind,base+payments_c,"Pagamentos superam o valor comparável disponível para o contrato.","Verificar cobertura, aditivos e datas dos documentos.",delta)
        adds=[r for r in rs if r["tipo"]=="ADITIVO"]
        if len(adds)>=3:
            alert("ADITIVOS_RECORRENTES",adds,"O contrato tem pelo menos três alterações documentadas.","Conferir natureza, motivos e impacto de cada aditivo.",confidence="baixo")
    concentrations=[]
    for (org,),rs in group(payments,"orgao").items():
        total=sum(amount(r["valor"]) for r in rs)
        for (supplier,),subset in group(rs,"fornecedor").items():
            part=sum(amount(r["valor"]) for r in subset)
            pct=100*part/total
            concentrations.append(dict(orgao=org,fornecedor=supplier,percentual=money(pct),pagamentos=len(subset),valor=money(part)))
            if pct>=50 and len({r.get("fornecedor") for r in rs if r.get("fornecedor")})>=3:
                alert("CONCENTRACAO",subset,"Um credor recebeu pelo menos metade dos pagamentos positivos observados no órgão.","Avaliar mercado, cobertura do período e justificativa.",confidence="baixo")
    for _,rs in group(contracts,"orgao","item","unidade").items():
        peers=[r for r in rs if "precoUnitario" in r and amount(r["precoUnitario"])>0]
        if len(peers)>=5:
            typical=median(amount(r["precoUnitario"]) for r in peers)
            for r in peers:
                if amount(r["precoUnitario"])>2*typical:
                    alert("PRECO_ATIPICO",[r]+[p for p in peers if p is not r],"Preço unitário supera duas vezes a mediana do grupo.","Confirmar especificação, quantidade, época e local de entrega.")
    for r in rows:
        if r.get("tipo")=="ITEM" and r.get("medicaoDefinitiva")=="sim" and {"quantidadeRecebida","quantidadePaga","precoUnitario","unidade"} <= r.keys():
            extra=amount(r["quantidadePaga"])-amount(r["quantidadeRecebida"])
            if extra>0 and amount(r["precoUnitario"])>0:
                alert("PAGAMENTO_ACIMA_MEDICAO",[r],"A quantidade paga excede a medição de recebimento informada.","Confrontar a medição definitiva, notas e ordens bancárias.",extra*amount(r["precoUnitario"]))
        if {"precoUnitario","precoReferencia","unidade","referenciaComparavel"} <= r.keys() and r["referenciaComparavel"]=="sim":
            diff=amount(r["precoUnitario"])-amount(r["precoReferencia"])
            if diff>0:
                alert("PRECO_ACIMA_REFERENCIA",[r],"Preço unitário acima da referência indicada como comparável.","Validar a pesquisa de preços e verificar entrega e pagamento.",
                      diff*amount(r["quantidade"]) if r.get("quantidade") else None)
    for _,rs in group(contracts,"orgao","fornecedor","item","data").items():
        if len({r.get("contrato") for r in rs})>=3:
            alert("POSSIVEL_FRACIONAMENTO",rs,"Ao menos três contratos para o mesmo item, fornecedor, órgão e dia.","Examinar o planejamento da compra e a autonomia dos objetos.",confidence="baixo")
    edges=[]
    for r in rows:
        for left,right,rel in (("orgao","contrato","contratou"),("contrato","fornecedor","fornecido por"),
                ("raiz","socio","tem sócio"),("fornecedor","administrador","administrado por"),
                ("fornecedor","endereco","estabelecido em"),("transferencia","beneficiario","destinada a"),
                ("orgao","agente","agente vinculado"),("pagamento","beneficiario","pago a")):
            if r.get(left) and r.get(right):
                edges.append(dict(de=r[left],para=r[right],tipo=rel,fonte=r["fonte"],data=r.get("dataVinculo") or r.get("data"),evidencia=r["evidencia"],registro=r["id"]))
    for key,owner in (("socio","raiz"),("administrador","fornecedor"),("endereco","fornecedor")):
        for _,rs in group(rows,key).items():
            if len({r[owner] for r in rs if r.get(owner)})>=2:
                alert("VINCULO_"+key.upper(),rs,"Empresas compartilham "+key+" no recorte.","Confirmar identidade e vigência em registros independentes.",category="societário",confidence="baixo")
    # Relações observadas em registros distintos só são cruzadas por identificador completo.
    establishments=group([r for r in rows if r["tipo"]=="ESTABELECIMENTO"],"fornecedor")
    for r in contracts:
        for est in establishments.get((r.get("fornecedor"),),[]):
            if est.get("dataAbertura") and r.get("data"):
                delta=(date.fromisoformat(r["data"])-date.fromisoformat(est["dataAbertura"])).days
                if 0<=delta<=90:
                    alert("CONSTITUICAO_RECENTE",[est,r],"Contrato publicado nos primeiros 90 dias do estabelecimento.","Conferir capacidade operacional à época.",category="societário",confidence="baixo")
    agents=group(rows,"agente")
    for r in rows:
        for person in {r.get("socio"),r.get("administrador")} - {None}:
            if (person,) in agents and len(person)==11 and person.isdigit():
                alert("POSSIVEL_CONFLITO",[r]+agents[(person,)],"O mesmo identificador integral consta no vínculo empresarial e no registro de agente público.","Verificar atribuições, período e participação no processo.",category="societário")
    for r in contracts:
        if r.get("dataAbertura") and r.get("data"):
            delta=(date.fromisoformat(r["data"])-date.fromisoformat(r["dataAbertura"])).days
            if 0<=delta<=90:
                alert("EMPRESA_RECENTE",[r],"Abertura até 90 dias antes do contrato.","Avaliar capacidade técnica e operacional.",category="societário",confidence="baixo")
    for r in rows:
        if r.get("origemRecurso") and r.get("destinoDocumentado") and r.get("destinoPrevisto") and norm(r["destinoPrevisto"])!=norm(r["destinoDocumentado"]):
            alert("DIVERGENCIA_DESTINACAO",[r],"O destino documentado difere da destinação prevista.","Verificar autorização de remanejamento e comprovante bancário.")
        if r.get("beneficiarioDeclarado") and r.get("beneficiarioEfetivo") and identifier(r["beneficiarioDeclarado"])!=identifier(r["beneficiarioEfetivo"]):
            alert("DIVERGENCIA_BENEFICIARIO",[r],"Identificadores do beneficiário declarado e do destinatário divergem.","Identificar intermediários autorizados e titularidade do destino.",category="societário")
        if {"patrimonioInicial","patrimonioFinal","ingressosLiquidos","outrosAjustes"} <= r.keys() and r.get("periodoConciliado")=="sim":
            diff=amount(r["patrimonioFinal"])-amount(r["patrimonioInicial"])-amount(r["ingressosLiquidos"])-amount(r["outrosAjustes"])
            if diff>0:
                alert("VARIACAO_PATRIMONIAL_A_CONCILIAR",[r],"A variação supera os ingressos e ajustes declarados no período.","Conferir avaliação, dívidas, alienações e abrangência das declarações.",diff,"societário")
    for _,rs in group([r for r in rows if r["tipo"]=="LICITACAO"],"orgao","item","fornecedor").items():
        single=[r for r in rs if r.get("propostasValidas")=="1" and r.get("licitacao")]
        if len({r["licitacao"] for r in single})>=3:
            alert("COMPETICAO_RESTRITA_RECORRENTE",single,"Três ou mais certames do grupo registram uma única proposta válida e o mesmo vencedor.","Examinar publicidade, especificações e motivos das inabilitações.",confidence="baixo")
    for (origin,destination),outgoing in group(payments,"pagador","beneficiario").items():
        if origin>=destination:
            continue
        incoming=[p for p in payments if p.get("pagador")==destination and p.get("beneficiario")==origin]
        for first in outgoing:
            paired=[p for p in incoming if amount(p["valor"])==amount(first["valor"]) and first.get("data") and p.get("data")
                    and abs((date.fromisoformat(p["data"])-date.fromisoformat(first["data"])).days)<=7]
            if paired:
                alert("FLUXO_FINANCEIRO_CIRCULAR",[first,*paired],"Mesmas partes trocaram pagamentos de igual valor em até sete dias.","Verificar estornos, devoluções e a causa econômica dos dois movimentos.",confidence="baixo")
    sources=sorted({r["origem"] for r in refs})
    timeline=sorted([{"data":r["data"],"tipo":r["tipo"],"registro":r["id"],"evidencia":r["evidencia"]} for r in rows if r.get("data")],key=lambda r:r["data"])
    def entries(kinds):
        return [r["id"] for r in rows if r["tipo"] in kinds]
    sections=[f"{len(rows)} registros examinados, {len(alerts)} apontamentos para revisão.",case,
        "Cruzamento por identificadores e rubricas do mesmo recorte. Indicadores em reais nominais.",sources,budgets,
        concentrations,entries({"CONTRATO","ADITIVO"}),entries({"LICITACAO"}),concentrations,edges,
        [a["id"] for a in alerts],[a["id"] for a in alerts],[a["id"] for a in alerts if a["tipo"]=="FLUXO_FINANCEIRO_CIRCULAR"] or "Inconclusivo sem cadeia documental da origem e do destino dos recursos.",
        [{"alerta":a["id"],"valor":a["valor"]} for a in alerts if a["valor"]],timeline,refs,
        "Cobertura limitada aos documentos selecionados. Ausência de registro exige confirmação. Percentual financeiro = pago / dotação atualizada.",
        "Análise preliminar sujeita à validação humana.",sorted({a["diligencia"] for a in alerts})]
    return dict(orcamento=budgets,alertas=alerts,grafo=edges,concentracao=concentrations,
                relatorio=[dict(secao=k,conteudo=v) for k,v in zip(SECTIONS,sections)])
