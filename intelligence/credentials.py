"""Gera configuração no terminal do administrador. A senha é lida sem eco."""
import argparse
import base64
import getpass
import hashlib
import json
import secrets

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("usuario")
    parser.add_argument("perfil",choices=("leitor","analista","revisor"))
    parser.add_argument("--gerar-chave",action="store_true")
    args=parser.parse_args()
    password=getpass.getpass("Senha: ")
    if len(password)<12:
        parser.error("Use pelo menos 12 caracteres")
    salt=secrets.token_bytes(16)
    digest=hashlib.pbkdf2_hmac("sha256",password.encode(),salt,600000)
    print(json.dumps({args.usuario:dict(role=args.perfil,salt=salt.hex(),hash=digest.hex())}))
    if args.gerar_chave:
        print("INTELLIGENCE_KEY="+base64.b64encode(secrets.token_bytes(32)).decode())
