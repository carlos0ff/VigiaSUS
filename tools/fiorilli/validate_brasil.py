from pathlib import Path
from concurrent.futures import ThreadPoolExecutor,as_completed
from urllib.parse import urlsplit
import json,requests,re,unicodedata,hashlib
ROOT=Path(__file__).resolve().parent
source=json.loads((ROOT/'brasil-descoberta.json').read_text())
portais={p['base'].lower().rstrip('/'):p for p in source['portais']}
previous={p['base'].lower():p for p in json.loads((ROOT/'fiorilli-portais.json').read_text())['portais']} if (ROOT/'fiorilli-portais.json').exists() else {}
def slug(s):return re.sub('[^a-z0-9]+','-',unicodedata.normalize('NFKD',s).encode('ascii','ignore').decode().lower()).strip('-')
for nome,uf,base,evidence in json.loads((ROOT/'seeds-oficiais.json').read_text()):
    portais[base.lower()]=dict(id=slug(nome)[:36]+'-'+uf.lower(),nome=nome,base=base,entidades=[nome],uf=uf,
        provedor='Fiorilli',diretorio=evidence,linkPublicado=base)
def validar(p):
    if p['base'].lower() in previous:
        return previous[p['base'].lower()]
    if p.get('provedor')=='CEGEP':
        # Município não inferido para consórcio e conselhos profissionais.
        p['uf']='PB' if p['nome'].startswith('Itabaiana') else ('PE' if ' - ' in p['nome'] else '')
    if not p.get('uf'):
        m=re.search(r'\.([a-z]{2})\.(?:gov|leg)\.br',p['base']+' '+p.get('diretorio',''))
        if m:p['uf']=m[1].upper()
    params=dict(ConectarExercicio='2025',Listagem='Contratos',Ano='2025',Empresa='1',MostraDadosConsolidado='True',ContratosApenasPublicados='False')
    try:
        r=requests.get(p['base']+'/VersaoJson/LicitacoesEContratos/',params=params,timeout=(6,18))
        p['http']=r.status_code
        if r.status_code==200:
            d=r.json()
            p['compativel']=isinstance(d,list) and (not d or isinstance(d[0],dict) and 'CODIGO' in d[0] and 'EMPRESA' in d[0])
            if p['compativel']:p['registrosContratos']=len(d);p.pop('erro',None)
            else:p['erro']='Resposta incompatível com o contrato da API Fiorilli'
        else:p['erro']='HTTP '+str(r.status_code)
    except Exception as e:p['erro']=type(e).__name__+': '+str(e)[-200:];p['compativel']=False
    p.pop('campos',None)
    print(p['nome'][:65],p.get('uf',''),p.get('http'),p.get('registrosContratos'),flush=True)
    return p
out=[]
with ThreadPoolExecutor(max_workers=6) as pool:
    for f in as_completed([pool.submit(validar,p) for p in portais.values()]):out.append(f.result())
ids=set()
for p in out:
    if p['id'] in ids:p['id']=p['id'][:32]+'-'+hashlib.sha256(p['base'].encode()).hexdigest()[:8]
    ids.add(p['id'])
source['portais']=sorted(out,key=lambda p:(p.get('uf',''),p['nome']))
source['escopo']='Todos os portais Fiorilli do Brasil — descoberta pública, cobertura ainda em expansão'
(ROOT/'fiorilli-portais.json').write_text(json.dumps(source,ensure_ascii=False,indent=2))
print('TOTAL',len(out),'COMPATIVEIS',sum(p.get('compativel',False) for p in out),flush=True)
