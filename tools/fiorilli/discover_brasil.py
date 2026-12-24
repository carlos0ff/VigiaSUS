"""Descoberta em diretórios públicos dos representantes oficiais, sem varredura de rede."""
from pathlib import Path
from html.parser import HTMLParser
from urllib.parse import urljoin,urlsplit,urlunsplit
from concurrent.futures import ThreadPoolExecutor,as_completed
import requests,json,re,unicodedata,threading,hashlib

ROOT=Path(__file__).resolve().parent
OUT=ROOT
def norm(s):return unicodedata.normalize('NFKD',s).encode('ascii','ignore').decode().lower()
def slug(s):return re.sub('[^a-z0-9]+','-',norm(s)).strip('-')
class Links(HTMLParser):
    def __init__(self):super().__init__();self.href=None;self.text=[];self.links=[]
    def handle_starttag(self,t,a):
        if t=='a':self.href=dict(a).get('href','');self.text=[]
        if t=='iframe' and dict(a).get('src'):self.links.append((dict(a)['src'],'iframe'))
    def handle_data(self,s):
        if self.href is not None:self.text.append(s)
    def handle_endtag(self,t):
        if t=='a' and self.href is not None:
            self.links.append((self.href,' '.join(' '.join(self.text).split())));self.href=None
def read(url):
    cache=OUT/'cache';cache.mkdir(exist_ok=True)
    key=cache/(hashlib.sha256(url.encode()).hexdigest()+'.json')
    if key.exists():
        saved=json.loads(key.read_text());return saved['url'],saved['links']
    r=requests.get(url,timeout=(5,10),headers={'User-Agent':'VigiaSUS/1.0 (public transparency directory)'})
    r.raise_for_status()
    if len(r.content)>4_000_000:raise ValueError('Página de diretório acima do limite')
    p=Links();p.feed(r.text)
    key.write_text(json.dumps(dict(url=r.url,links=p.links),ensure_ascii=False))
    return r.url,p.links
official='https://fiorilli.com.br/representantes'
url,links=read(official)
skip=('fiorilli.com.br','facebook','instagram','linkedin','youtube','google','whatsapp','wa.me','w3.org','cloudflare')
seeds={}
for href,label in links:
    href=urljoin(url,href);u=urlsplit(href)
    if u.scheme not in ('http','https') or not u.hostname or any(x in u.hostname for x in skip):continue
    if u.hostname.endswith('.local'):continue
    seeds.setdefault(href,label)
# Diretório institucional atual da CEGEP, para onde seu domínio redireciona.
seeds['https://grupojbx.com.br/area_cliente/']='CEGEP / Grupo JBX'
seeds['https://www.contreina.com/home']='CONTREINA'
seen=set(); portals={};reports=[]
def candidate(href,label,page,provider):
    u=urlsplit(href)
    if u.scheme not in ('http','https') or not u.hostname:return
    match=re.search(r'/(transparencia[^/]*|scpi[0-9]*)\b',u.path,re.I)
    if not match:return
    # Caminhos de portais municipais, não páginas explicativas dos fornecedores.
    if 'scpi' in match.group(1).lower():
        if re.search('treinamento|consulta|grupo jbx',norm(label+' '+u.hostname)):return
        path=u.path[:match.start()]+'/Transparencia'
    else:
        path=u.path[:match.end()]
        if path.lower() in ('/transparencia','/portal-da-transparencia') and u.hostname==urlsplit(page).hostname:
            return
    base=urlunsplit((u.scheme,u.netloc,path,'',''))
    if base not in portals:
        portals[base]=dict(id=slug(u.hostname.replace('www.','')+'-'+str(u.port or '')+'-'+path)[-42:],
            nome=label or u.hostname,base=base,entidades=[label or u.hostname],provedor=provider,
            diretorio=page,linkPublicado=href)
def crawl(seed,provider):
    queue=[seed];done=set();found=[];errors=[]
    for depth in range(4):
        nextq=[]
        for page in queue:
            if page in done:continue
            done.add(page)
            try:
                final,links=read(page)
                for href,label in links:
                    href=urljoin(final,href)
                    found.append((href,label,final,provider))
                    h=urlsplit(href)
                    text=norm(label+' '+h.path)
                    municipal=bool(h.hostname and re.search(r'\.(gov|leg)\.br$',h.hostname))
                    internal=h.hostname==urlsplit(final).hostname
                    if depth<3 and h.scheme in ('http','https') and (municipal or internal) \
                       and (municipal or re.search('transparen|cliente|acesso.*sistema|portais|dados-abertos',text)) \
                       and not re.search(r'login|senha|chamado|\.pdf|\.zip|\.exe|cadastro|noticia|post|blog|\?',href,re.I):
                        nextq.append(href.split('#')[0])
            except Exception as e:errors.append(dict(url=page,erro=type(e).__name__+': '+str(e)[-200:]))
        queue=list(dict.fromkeys(nextq))[:200]
    return found,dict(provedor=provider,inicio=seed,paginas=len(done),erros=errors)
with ThreadPoolExecutor(max_workers=6) as pool:
    futures=[pool.submit(crawl,url,name) for url,name in seeds.items()]
    for f in as_completed(futures):
        found,report=f.result();reports.append(report)
        for row in found:candidate(*row)
        print(report['provedor'],report['paginas'],'páginas','portais acumulados',len(portals),flush=True)
# Inclui as 29 instalações CEGEP já verificadas, com nomes e endereços publicados.
for p in json.loads((OUT/'portais.json').read_text())['portais']:
    p['provedor']='CEGEP';portals[p['base']]=p
result=dict(origemRepresentantes=official,verificadoEm='2026-11-16',diretorios=reports,
            portais=sorted(portals.values(),key=lambda p:p['base']))
(OUT/'brasil-descoberta.json').write_text(json.dumps(result,ensure_ascii=False,indent=2))
print('TOTAL',len(portals),'DIRETÓRIOS',len(reports),flush=True)
