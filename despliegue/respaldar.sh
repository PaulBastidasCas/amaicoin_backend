#!/usr/bin/env bash
# Saca una copia de la base, comprueba que se pueda leer y borra las de hace más de DIAS días. Cada madrugada, con cron:
#   30 2 * * * /opt/amaicoin/despliegue/respaldar.sh >> /var/log/amaicoin-respaldo.log 2>&1
# Son las 02:30 del servidor, que suele venir en UTC: antes, `timedatectl set-timezone America/Guayaquil` y reinicia cron.
#
# Lee despliegue/respaldo.env:
#   RESPALDO_URL=postgresql://amaicoin_respaldo.<ref>:<clave>@<pooler>:5432/postgres?sslmode=verify-full&sslrootcert=/ca.crt
#   PG_VERSION=17          la de tu Supabase, o una mayor
#   DIAS=30
#   AVISO_URL=             opcional: una dirección de healthchecks.io. Si un día no recibe la llamada, te escribe
set -euo pipefail
umask 077
cd "$(dirname "$0")"
set -a; . ./respaldo.env; set +a
: "${RESPALDO_URL:?Falta RESPALDO_URL en respaldo.env}"
[ -f supabase-ca.crt ] || { echo "Falta despliegue/supabase-ca.crt (README, Publicar en un VPS)" >&2; exit 1; }

carpeta=respaldos
mkdir -p "$carpeta"
copia="$carpeta/amaicoin-$(date +%Y%m%d-%H%M%S).dump"
trap 'rm -f "$copia.parcial"' EXIT

# La dirección va por la entrada, y no como argumento, para que la clave no se vea en la lista de procesos.
postgres() { docker run --rm -i -v "$PWD/supabase-ca.crt:/ca.crt:ro" "postgres:${PG_VERSION:-17}-alpine" "$@"; }
printf '%s\n' "$RESPALDO_URL" | postgres sh -c 'read -r url; pg_dump "$url" --schema=public --extension=pgcrypto --extension=btree_gist --format=custom --no-owner' > "$copia.parcial"

# Una copia cortada no se puede listar. Y sin la tabla de pedidos, no es la base correcta.
contenido=$(postgres pg_restore --list < "$copia.parcial")
if [[ $contenido != *"TABLE DATA public orders "* ]]; then echo "$(date '+%F %T') La copia no sirve" >&2; exit 1; fi
mv "$copia.parcial" "$copia"

# Las viejas se borran solo después de tener la nueva.
find "$carpeta" -name 'amaicoin-*.dump' -mtime "+${DIAS:-30}" -delete
echo "$(date '+%F %T') $copia, $(du -h "$copia" | cut -f1). Hay $(find "$carpeta" -name 'amaicoin-*.dump' | wc -l) copias"
if [ -n "${AVISO_URL:-}" ]; then curl -fsS -m 10 --retry 3 -o /dev/null "$AVISO_URL"; fi
