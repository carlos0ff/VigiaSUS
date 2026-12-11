"""Recorte da base mensal da RFB por raiz de CNPJ e partição do arquivo."""
import csv
import hashlib
import io
import json
import os
import tempfile
import zipfile

from connectors import Client, SourceError, checked, doc
from storage import encode

class Receita(Client):
    name="receita-cnpj"
    filters=["competencia","raiz","arquivo","parte"]

    def read(self,q):
        month=checked(q,"competencia",r"20[0-9]{2}-(?:0[1-9]|1[0-2])")
        root=checked(q,"raiz",r"[A-Z0-9]{8}")
        family=checked(q,"arquivo",r"Empresas|Estabelecimentos|Socios")
        part=checked(q,"parte","[0-9]")
        url=f"https://arquivos.receitafederal.gov.br/public.php/dav/files/YggdBLfdninEJX9/{month}/{family}{part}.zip"
        key=hashlib.sha256(encode([url,root])).hexdigest()
        raw=self.store.cached(key,3600)
        if raw is None:
            self.store.wait_turn(self.name,2)
            with tempfile.TemporaryFile() as tmp, self.http.get(url,stream=True,timeout=(8,45),allow_redirects=False) as res:
                self.store.response(self.name,key,res.status_code)
                if res.status_code!=200:
                    raise SourceError(f"Receita Federal retornou HTTP {res.status_code}")
                digest=hashlib.sha256()
                for chunk in res.iter_content(262144):
                    tmp.write(chunk)
                    digest.update(chunk)
                    if tmp.tell()>int(os.getenv("RFB_MAX_ZIP_BYTES","900000000")):
                        raise SourceError("Partição maior que o limite de disco configurado")
                rows=[]
                with zipfile.ZipFile(tmp) as archive:
                    files=[i for i in archive.infolist() if not i.is_dir()]
                    if len(files)!=1 or files[0].file_size>6_000_000_000:
                        raise SourceError("Partição RFB fora do layout esperado")
                    with archive.open(files[0]) as stream:
                        for n,line in enumerate(stream,1):
                            if not line.startswith((b'"'+root.encode()+b'";',root.encode()+b';')):
                                continue
                            rows.append([n,line.decode("latin-1")])
                            if len(rows)>5000:
                                raise SourceError("O recorte excede 5.000 linhas")
                raw=encode(dict(arquivo=files[0].filename,sha256Zip=digest.hexdigest(),linhas=rows))
                self.store.remember(key,raw)
        records=[]
        for n,line in json.loads(raw)["linhas"]:
            r=next(csv.reader([line],delimiter=";"))
            if family=="Empresas":
                records.append(doc("EMPRESA",root,nome=r[1],raiz=root))
            elif family=="Estabelecimentos":
                records.append(doc("ESTABELECIMENTO","".join(r[:3]),fornecedor="".join(r[:3]),raiz=root,
                                   nomeFantasia=r[4],dataAbertura=r[10],endereco=" ".join(r[13:17]+r[18:21])))
            else:
                # A RFB divulga CPFs descaracterizados. Não usar nome ou CPF parcial como chave de pessoa.
                records.append(doc("SOCIO",f"{root}/{part}/{n}",raiz=root,nome=r[2],
                                   socio=r[3] if r[1]=="1" else None,qualificacao=r[4],dataVinculo=r[5]))
        yield url,raw,records
