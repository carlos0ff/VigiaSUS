#!/usr/bin/env bash
# Baixa do VPS um snapshot dos dados e do jar da demo para dados-vps/.
# Não para nem altera os containers da demo.
#   VPS=root@<ip> ./scripts/baixar-estado-vps.sh
set -euo pipefail
cd "$(dirname "$0")/.."
: "${VPS:?defina VPS=root@<ip-do-vps>}"
D=dados-vps
mkdir -p "$D"

E=$(ssh "$VPS" 'set -e
E=$(mktemp -d); chmod 777 $E
docker cp vigiasus-demo-backend-1:/app/app.jar $E/app.jar
docker exec vigiasus-demo-postgres-1 pg_dump -U vigisus -Fc vigisus > $E/vigisus.dump
docker run --rm --user root -v vigiasus-demo_neo4j_data:/data:ro -v $E:/out --entrypoint tar neo4j:5 czf /out/neo4j-data.tgz -C /data .
mkdir -m 777 $E/intel
# Backup online via API do SQLite, como o mesmo usuário do app (uid 10240).
docker run --rm --user 10240 -v vigiasus-demo_intelligence_data:/data -v $E/intel:/out --entrypoint python3 vigiasus-demo-intelligence:latest -c "
import sqlite3,glob,os
for f in sorted(glob.glob(\"/data/intelligence.sqlite*\")):
    if f.endswith((\"-wal\",\"-shm\",\"-journal\")): continue
    s=sqlite3.connect(f,timeout=60); d=sqlite3.connect(\"/out/\"+os.path.basename(f)); s.backup(d); d.close(); s.close()
"
tar czf $E/intel-data.tgz -C $E/intel . && rm -rf $E/intel
echo $E' | tail -1)
rsync -avz --progress "$VPS:$E/" "$D/"
ssh "$VPS" "rm -rf $E"
echo "Pronto. Rode ./scripts/restaurar-estado-vps.sh"
