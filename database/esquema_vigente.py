#!/usr/bin/env python3
"""Escribe en un archivo el esquema que de verdad tiene la base: todas las migraciones aplicadas, y no solo la primera.

    python3 database/esquema_vigente.py                              con Docker; deja target/esquema_vigente.sql
    python3 database/esquema_vigente.py --url postgresql://postgres:clave@localhost:5432/postgres
    python3 database/esquema_vigente.py --salida /tmp/esquema.sql

schema_v16.sql es la fuente de V1 y de R: no trae lo que cambiaron las migraciones siguientes. Este archivo es para leer y comparar,
no para instalar: se genera en cada verificación de GitHub (Actions, «esquema-vigente») y no se sube a Git, así nunca queda viejo.
Con --url necesita pg_dump, de la versión del servidor o una mayor.
"""
import argparse
import re
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import probar_base as p  # noqa: E402

RAIZ = Path(__file__).resolve().parent.parent
CABECERA = """-- Esquema vigente de AmaiCoin: {cuantas} migraciones, de V1 a {ultima}, y R.
-- Archivo generado por database/esquema_vigente.py. No lo edites ni lo instales: la base la crea Flyway.

"""


def numero(archivo):
    return int(re.match(r"V(\d+)", archivo.name)[1])


def volcar(contenedor):
    orden = ["pg_dump", "--schema-only", "--schema=public", "--no-owner"]
    if contenedor:
        hecho = subprocess.run(["docker", "exec", contenedor, *orden, "-U", "postgres", p.BASE], capture_output=True, text=True)
    else:
        hecho = subprocess.run([*orden, p.psycopg.conninfo.make_conninfo(p.url, dbname=p.BASE)], capture_output=True, text=True)
    if hecho.returncode:
        sys.exit("pg_dump falló:\n" + hecho.stderr.strip())
    # Lo que cambia sin que cambie el esquema: la versión del programa y una clave al azar que pone pg_dump desde 2025.
    return "\n".join(linea for linea in hecho.stdout.splitlines() if not re.match(r"-- Dumped (from|by)|\\(un)?restrict ", linea)) + "\n"


def principal():
    opciones = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    opciones.add_argument("--url", help="un PostgreSQL ya encendido, con un superusuario")
    opciones.add_argument("--version", default="16", help="la versión de PostgreSQL en Docker")
    opciones.add_argument("--salida", type=Path, default=RAIZ / "target/esquema_vigente.sql")
    pedido = opciones.parse_args()
    contenedor, p.url = (None, pedido.url) if pedido.url else p.encender_docker(pedido.version)
    creados = None
    try:
        p.esperar()
        creados = p.preparar()
        versiones = sorted(p.MIGRACIONES.glob("V*.sql"), key=numero)
        for archivo in versiones + sorted(p.MIGRACIONES.glob("R__*.sql")):
            p.aplicar(archivo)
        esquema = volcar(contenedor)
    finally:
        if contenedor:
            subprocess.run(["docker", "rm", "-f", contenedor], capture_output=True)
        elif creados is not None:
            p.limpiar(creados)
    pedido.salida.parent.mkdir(parents=True, exist_ok=True)
    pedido.salida.write_text(CABECERA.format(cuantas=len(versiones), ultima=versiones[-1].name.split("__")[0]) + esquema, encoding="utf-8")
    print(f"{pedido.salida}: {esquema.count('CREATE TABLE ')} tablas, {esquema.count('CREATE VIEW ')} vistas,"
          f" {esquema.count('CREATE FUNCTION ') + esquema.count('CREATE PROCEDURE ')} funciones, {esquema.count('CREATE POLICY ')} políticas")


if __name__ == "__main__":
    principal()
