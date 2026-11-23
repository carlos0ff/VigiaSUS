#!/usr/bin/env bash
# Restaura localmente o snapshot da demo do VPS (docker-compose.estado-vps.yml).
#
# Espera em dados-vps/:
#   app.jar          jar do backend que roda no VPS
#   vigisus.dump     pg_dump -Fc do Postgres
#   neo4j-data.tgz   tar do volume /data do Neo4j
#   intel-data.tgz   SQLite do intelligence (cifrados com o INTELLIGENCE_KEY do .env)
#
# Para baixar um snapshot novo do VPS: ./scripts/baixar-estado-vps.sh
set -euo pipefail
cd "$(dirname "$0")/.."

C="docker compose -f docker-compose.estado-vps.yml"
D=dados-vps
for f in app.jar vigisus.dump neo4j-data.tgz intel-data.tgz; do
  [ -f "$D/$f" ] || { echo "Falta $D/$f"; exit 1; }
done
[ -f .env ] || { echo "Falta .env (copie do VPS: /opt/vigiasus-demo/.env)"; exit 1; }

echo "» Parando a stack e recriando os volumes"
$C down -v

echo "» Neo4j"
$C create neo4j >/dev/null
docker run --rm -v vigiasus-local_neo4j_data:/data -v "$PWD/$D":/in:ro alpine \
  sh -c 'tar xzf /in/neo4j-data.tgz -C /data && chown -R 7474:7474 /data'

echo "» Intelligence"
$C create intelligence >/dev/null
docker run --rm -v vigiasus-local_intelligence_data:/data -v "$PWD/$D":/in:ro alpine \
  sh -c 'tar xzf /in/intel-data.tgz -C /data && chown -R 10240 /data'

echo "» Postgres"
$C up -d postgres
until $C exec -T postgres pg_isready -U vigisus >/dev/null 2>&1; do sleep 1; done
$C exec -T postgres pg_restore -U vigisus -d vigisus --no-owner --clean --if-exists < "$D/vigisus.dump" || true

echo "» Subindo tudo"
$C up -d --build
$C ps
echo "Frontend: http://localhost:4200"
