#!/usr/bin/env bash
# Restaura una copia en un PostgreSQL desechable y comprueba que todo cuadre. Una copia que nunca se restauró no es un respaldo:
# hazlo una vez al mes y antes de cada cambio grande.
#   despliegue/probar_respaldo.sh                    la última
#   despliegue/probar_respaldo.sh respaldos/x.dump   esa
set -euo pipefail
cd "$(dirname "$0")"
version=
if [ -f respaldo.env ]; then version=$(sed -nE "s/^[[:space:]]*(export[[:space:]]+)?PG_VERSION=['\"]?([0-9]+).*/\2/p" respaldo.env | tail -n 1); fi
version=${version:-17}
copia=${1:-$(ls -t respaldos/amaicoin-*.dump | head -1)}
nombre="amaicoin-prueba-$$"
docker run -d --rm --name "$nombre" -e POSTGRES_HOST_AUTH_METHOD=trust --network none "postgres:$version-alpine" > /dev/null
trap 'docker rm -f "$nombre" > /dev/null' EXIT
consulta() { docker exec -i "$nombre" psql -U postgres -h 127.0.0.1 -v ON_ERROR_STOP=1 -At "$@"; }
for _ in $(seq 60); do consulta -c 'SELECT 1' > /dev/null 2>&1 && break; sleep 1; done

# La copia trae el esquema public y sus políticas, pero no los roles. Las extensiones, en Supabase, van en su propio esquema.
consulta -q -c 'CREATE ROLE amaicoin_app' -c 'CREATE ROLE amaicoin_admin' -c 'DROP SCHEMA public' -c 'CREATE SCHEMA extensions' -c 'ALTER DATABASE postgres SET search_path = public, extensions'
docker exec -i "$nombre" pg_restore -U postgres -h 127.0.0.1 -d postgres --no-owner --no-privileges --exit-on-error --single-transaction < "$copia"

echo "Restaurada $copia"
consulta -c "SELECT 'Cuentas: ' || (SELECT count(*) FROM users) || ', pedidos: ' || count(*) || ', el último: ' ||
    COALESCE(max(created_at)::text, 'ninguno') FROM orders"
malos=$(consulta -c "SELECT (SELECT count(*) FROM vw_ledger_mismatches) + (SELECT count(*) FROM cart_inventory WHERE stock < 0)")
if [ "$malos" != 0 ]; then echo "✖ $malos saldos o productos no cuadran" >&2; exit 1; fi
echo "✔ Los saldos y el stock cuadran"
