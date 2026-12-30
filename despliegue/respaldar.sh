#!/usr/bin/env bash
# Saca una copia de la base, comprueba que se pueda leer, la sube cifrada a la nube y borra las de hace más de DIAS días. De madrugada y
# después de cada turno, con cron: si la base se daña, se pierde como mucho lo de un turno.
#   30 2  * * * /opt/amaicoin/despliegue/respaldar.sh >> /var/log/amaicoin-respaldo.log 2>&1
#   10 7  * * * /opt/amaicoin/despliegue/respaldar.sh >> /var/log/amaicoin-respaldo.log 2>&1
#   45 13 * * * /opt/amaicoin/despliegue/respaldar.sh >> /var/log/amaicoin-respaldo.log 2>&1
#   45 18 * * * /opt/amaicoin/despliegue/respaldar.sh >> /var/log/amaicoin-respaldo.log 2>&1
# Es la hora del servidor, que suele venir en UTC: antes, `timedatectl set-timezone America/Guayaquil` y reinicia cron.
#
# Lee despliegue/respaldo.env, con una variable por renglón. Si la clave tiene «@», «/», «:», «?», «#» o «%», escríbela codificada:
# «@» es %40.
#   RESPALDO_URL='postgresql://amaicoin_respaldo.<ref>:<clave>@<pooler>:5432/postgres?sslmode=verify-full&sslrootcert=/ca.crt'
#   PG_VERSION=17
#   DIAS=30
#   NUBE=cifrado:
#   AVISO_URL=https://hc-ping.com/<id>
# PG_VERSION es la de tu Supabase, o una mayor. NUBE es un destino de rclone de tipo «crypt» (README, Respaldos): cifra cada copia aquí,
# antes de subirla. Uno sin cifrar se rechaza, porque las copias tienen datos personales. AVISO_URL es una dirección de healthchecks.io:
# si una vez no recibe la llamada, te escribe; solo se llama si también llegó la copia de la nube. Sin ella el respaldo se hace igual,
# pero nadie se entera el día que deje de hacerse.
set -euo pipefail
umask 077
cd "$(dirname "$0")"
[ -f respaldo.env ] || { echo "Falta despliegue/respaldo.env (README, Respaldos)" >&2; exit 1; }
# El valor se toma tal cual, con comillas o sin ellas. No se ejecuta el archivo: el «&» de la dirección separaría órdenes.
leer() { sed -nE "s/\r\$//; s/^[[:space:]]*(export[[:space:]]+)?$1=//p" respaldo.env | tail -n 1 | sed -E "s/[[:space:]]+\$//; s/^'(.*)'\$/\1/; s/^\"(.*)\"\$/\1/"; }
RESPALDO_URL=$(leer RESPALDO_URL) PG_VERSION=$(leer PG_VERSION) DIAS=$(leer DIAS) AVISO_URL=$(leer AVISO_URL) NUBE=$(leer NUBE)
[ -n "$RESPALDO_URL" ] || { echo "Falta RESPALDO_URL en despliegue/respaldo.env" >&2; exit 1; }
[ -f supabase-ca.crt ] || { echo "Falta despliegue/supabase-ca.crt (README, Publicar en un VPS)" >&2; exit 1; }

exec 9> .respaldar.lock
flock -n 9 || { echo "$(date '+%F %T') Ya hay otro respaldo en marcha" >&2; exit 1; }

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

# A la nube. La configuración va en una carpeta, y no suelta, porque rclone la reescribe al renovar su acceso.
rclone() { docker run --rm -i -v "$PWD/rclone:/config/rclone" -v "$PWD/$carpeta:/respaldos:ro" rclone/rclone:1 "$@"; }
if [ -n "$NUBE" ]; then
  destino=$(rclone config show "${NUBE%%:*}" 2>&1) || true
  if ! grep -q '^type = crypt' <<< "$destino"; then
    echo "$(date '+%F %T') NUBE debe ser un destino «crypt» de despliegue/rclone/rclone.conf: así la copia sale cifrada" >&2; exit 1
  fi
  archivo=$(basename "$copia")
  rclone copy /respaldos "$NUBE" --include "/$archivo"
  rclone cryptcheck /respaldos "$NUBE" --one-way --include "/$archivo" 2> /dev/null || { echo "$(date '+%F %T') La copia de la nube no es igual a la de aquí" >&2; exit 1; }
  rclone delete "$NUBE" --include '/amaicoin-*.dump' --min-age "${DIAS:-30}d"
  echo "$(date '+%F %T') $archivo está en la nube, cifrada"
else
  echo "Aviso: sin NUBE en respaldo.env, las copias están solo en este servidor" >&2
fi

# Las viejas se borran solo después de tener la nueva.
find "$carpeta" -name 'amaicoin-*.dump' -mtime "+${DIAS:-30}" -delete
echo "$(date '+%F %T') $copia, $(du -h "$copia" | cut -f1). Hay $(find "$carpeta" -name 'amaicoin-*.dump' | wc -l) copias"
if [ -n "$AVISO_URL" ]; then curl -fsS -m 10 --retry 3 -o /dev/null "$AVISO_URL"
else echo "Aviso: sin AVISO_URL en respaldo.env, nadie se entera el día que este respaldo falle" >&2; fi
