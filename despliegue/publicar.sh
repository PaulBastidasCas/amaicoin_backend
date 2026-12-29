#!/usr/bin/env bash
# Publica en el servidor la versión que está en esta carpeta. Si no arranca, vuelve sola a la anterior.
#   git pull && despliegue/publicar.sh
#   despliegue/publicar.sh --volver            a la que estaba puesta antes que esta
#   despliegue/publicar.sh --volver 3f2a9c1    a una de las que siguen guardadas
#   despliegue/publicar.sh --lista             qué versiones hay, y cuál está puesta
#
# Cada versión es una imagen con el nombre de su commit, y se guardan las 4 últimas: volver no compila nada y tarda un minuto. La
# base no vuelve: por eso cada migración debe servir también para el código anterior (README, Volver a la versión anterior).
set -euo pipefail
cd "$(dirname "$0")/.."

IMAGEN=amaicoin-backend
GUARDADAS=4
ESPERA=240                          # segundos: con 1 núcleo, arrancar tarda cerca de un minuto
ACTUAL=despliegue/.env              # VERSION=<commit>. Docker Compose lo lee solo
HISTORIA=despliegue/versiones.log   # una línea por cada versión que llegó a funcionar; no se sube a Git

compose() { docker compose -f despliegue/compose.yml "$@"; }
error() { echo "✖ $*" >&2; exit 1; }
existe() { docker image inspect "$IMAGEN:$1" > /dev/null 2>&1; }
puesta() { sed -n 's/^VERSION=//p' "$ACTUAL" 2> /dev/null || true; }
funcionaron() { cut -d' ' -f3 "$HISTORIA" 2> /dev/null || true; }

# Enciende esa versión y espera a que Docker la vea sana.
poner() {
  printf 'VERSION=%s\n' "$1" > "$ACTUAL"
  compose up -d --no-build --wait --wait-timeout "$ESPERA"
}

anotar() {
  printf '%s %s\n' "$(date '+%F %T')" "$1" >> "$HISTORIA"
  echo "✔ Funciona la versión $1"
}

lista() {
  local version hoy
  hoy=$(puesta)
  while read -r version; do
    existe "$version" || continue
    if [ "$version" = "$hoy" ]; then echo "* $version"; else echo "  $version"; fi
  done < <(funcionaron | tac | awk '!vista[$0]++')
}

# La última que funcionó y no es la que está puesta.
anterior() {
  local version hoy
  hoy=$(puesta)
  while read -r version; do
    if [ "$version" != "$hoy" ] && existe "$version"; then echo "$version"; return; fi
  done < <(funcionaron | tac | awk '!vista[$0]++')
}

volver() {
  local destino=${1:-$(anterior)}
  [ -n "$destino" ] || error "No hay una versión anterior guardada en este servidor"
  existe "$destino" || error "La versión $destino ya no está guardada. Las que hay: $(lista | tr '\n' ' ')"
  echo "Volviendo a $destino…"
  poner "$destino" || error "Tampoco arrancó $destino. Mira: docker compose -f despliegue/compose.yml logs --tail 100 backend"
  anotar "$destino"
}

publicar() {
  local version previa
  git diff --quiet HEAD || error "Hay cambios sin guardar en esta carpeta: no se sabría qué versión es"
  version=$(git rev-parse --short=12 HEAD)
  previa=$(puesta)
  existe "$version" || docker build --tag "$IMAGEN:$version" .
  echo "Encendiendo $version…"
  if ! poner "$version"; then
    compose logs --tail 60 backend >&2 || true
    if [ -z "$previa" ] || [ "$previa" = "$version" ]; then error "La versión $version no arrancó y no hay otra a la que volver"; fi
    echo "La versión $version no arrancó" >&2
    volver "$previa"
    docker image rm "$IMAGEN:$version" > /dev/null || true
    exit 1
  fi
  anotar "$version"
  # Las viejas ocupan medio giga cada una. Quedan las últimas que funcionaron.
  lista | cut -c3- | tail -n "+$((GUARDADAS + 1))" | while read -r vieja; do docker image rm "$IMAGEN:$vieja" > /dev/null || true; done
}

case "${1:-}" in
  "") publicar ;;
  --volver) volver "${2:-}" ;;
  --lista) lista ;;
  *) error "No conozco «$1». Mira el inicio de este archivo" ;;
esac
