#!/usr/bin/env python3
"""Prueba las 208 rutas de la API de AmaiCoin contra el backend de verdad y los servicios reales.

Se ejecuta en la carpeta del backend, donde está el .env, con Docker encendido:
    python3 scripts/probar_api.py

Qué hace:
  1. Crea una base aparte, amaicoin_pruebas, en el contenedor amaicoin-db. La tuya no se toca.
  2. Enciende otra copia del backend en el puerto 8090, con tu .env: Google, Brevo y Cloudinary reales.
  3. Te pide ingresar con Google una vez, con la cuenta de ADMIN_EMAIL. El resto va solo.
  4. Recorre la API como administrador, vendedor, estudiante e invitado, y comprueba quién no debe pasar.
  5. Borra la base y las imágenes que creó, y te dice cuántas rutas respondieron como debían.

Con --conservar no borra la base. Solo usa la biblioteca estándar de Python. No muestra tus claves.
"""
import base64
import hashlib
import http.client
import json
import os
import re
import secrets
import shutil
import signal
import socket
import struct
import subprocess
import sys
import threading
import time
import traceback
import urllib.error
import urllib.parse
import urllib.request
import uuid
import webbrowser
import zlib
from datetime import date, datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from types import SimpleNamespace

CONTENEDOR = os.environ.get("AMAICOIN_DB", "amaicoin-db")
BASE = "amaicoin_pruebas"
PUERTO_API = 8090
PUERTO_PAGINA = 5173
CLAVE = "un caballo azul en Otavalo"
OTRA_CLAVE = "tres llamas verdes en Ibarra"
PIN_DEL_ADMIN = "482615"
MEMORIA = 5                  # segundos que el backend recuerda lo público (PUBLIC_CACHE_TTL): un cambio tarda eso en verse sin sesión
INFORME = Path("target/prueba-api.txt")
REGISTRO = Path("target/prueba-api-backend.log")

RUTAS = """
PUT /api/account/google
PUT /api/account/password
GET /api/account/pin
PUT /api/account/pin
POST /api/account/pin/confirm
POST /api/account/pin/reset-link
GET /api/account/profile
PUT /api/account/profile
DELETE /api/account/sessions
GET /api/account/sessions
GET /api/admin/audit
GET /api/admin/avatar-slots
POST /api/admin/avatar-slots
PUT /api/admin/avatar-slots/{code}
GET /api/admin/carts
POST /api/admin/carts
PUT /api/admin/carts/{id}
GET /api/admin/carts/{id}/staff
DELETE /api/admin/carts/{id}/staff/{userId}
PUT /api/admin/carts/{id}/staff/{userId}
GET /api/admin/cash-sessions
POST /api/admin/cash-sessions
GET /api/admin/cash-sessions/turns
GET /api/admin/cash-sessions/{id}
POST /api/admin/cash-sessions/{id}/close
GET /api/admin/cash-sessions/{id}/products-to-count
GET /api/admin/codes
POST /api/admin/codes
PUT /api/admin/codes/{id}
GET /api/admin/coin-adjustments
POST /api/admin/coin-adjustments
GET /api/admin/days-off
POST /api/admin/days-off
DELETE /api/admin/days-off/{id}
GET /api/admin/documents
POST /api/admin/documents
GET /api/admin/games
POST /api/admin/games
GET /api/admin/games/reports/players
GET /api/admin/games/reports/sessions
GET /api/admin/games/reports/usage
POST /api/admin/games/sessions/{id}/void
PUT /api/admin/games/{code}
PUT /api/admin/games/{code}/levels
POST /api/admin/games/{code}/players/{userId}/reset
GET /api/admin/inventory
GET /api/admin/inventory/alerts
GET /api/admin/inventory/movements
POST /api/admin/inventory/movements
PUT /api/admin/inventory/{cartId}/{productId}/minimum
GET /api/admin/locations
POST /api/admin/locations
PUT /api/admin/locations/{id}
POST /api/admin/orders/{id}/cancel
GET /api/admin/pass-seasons
POST /api/admin/pass-seasons
POST /api/admin/pass-seasons/gifts
DELETE /api/admin/pass-seasons/{id}
GET /api/admin/pass-seasons/{id}
PUT /api/admin/pass-seasons/{id}
PUT /api/admin/pass-seasons/{id}/levels/{level}
GET /api/admin/pass-seasons/{id}/progress
PUT /api/admin/pass-seasons/{id}/schedule
GET /api/admin/payments
GET /api/admin/payments/waiting
POST /api/admin/payments/reject
POST /api/admin/payments/{orderId}/fix-validation
GET /api/admin/payments/{orderId}/receipt
POST /api/admin/payments/{orderId}/reject
POST /api/admin/payments/{orderId}/validate
GET /api/admin/privacy/{userId}
POST /api/admin/privacy/{userId}/anonymize
GET /api/admin/products
POST /api/admin/products
POST /api/admin/products/images
GET /api/admin/products/{id}
PUT /api/admin/products/{id}
GET /api/admin/profitability/guardrails
GET /api/admin/profitability/indicators
GET /api/admin/profitability/monthly
POST /api/admin/profitability/simulation
GET /api/admin/promotions
POST /api/admin/promotions
PUT /api/admin/promotions/{id}
GET /api/admin/promotions/{id}/products
PUT /api/admin/promotions/{id}/products/{productId}
GET /api/admin/receipt-claims
POST /api/admin/receipt-claims/{claimId}/resolve
GET /api/admin/refunds
POST /api/admin/refunds/{orderId}
POST /api/admin/refunds/{orderId}/missing
GET /api/admin/reports/money/flow
GET /api/admin/reports/money/liability
GET /api/admin/reports/money/mismatches
GET /api/admin/reports/sales/orders
GET /api/admin/reports/sales/orders/by-code/{code}
GET /api/admin/reports/sales/orders/{id}/history
GET /api/admin/reports/sales/products
GET /api/admin/reports/sales/revenue
GET /api/admin/reports/sales/stock-differences
GET /api/admin/rewards
POST /api/admin/rewards
POST /api/admin/rewards/{id}/extend
GET /api/admin/roulette-prizes
POST /api/admin/roulette-prizes
PUT /api/admin/roulette-prizes/{id}
GET /api/admin/schedules
POST /api/admin/schedules
PUT /api/admin/schedules/{id}
GET /api/admin/security
GET /api/admin/settings
PUT /api/admin/settings/{key}
GET /api/admin/staff
POST /api/admin/staff
GET /api/admin/unclaimed-orders
POST /api/admin/unclaimed-orders/{orderId}/extend
POST /api/admin/users/search
GET /api/admin/users/{id}
PUT /api/admin/users/{id}/active
PUT /api/admin/users/{id}/cedula
PUT /api/admin/users/{id}/full-name
DELETE /api/admin/users/{id}/display-name
PUT /api/admin/users/{id}/role
POST /api/admin/users/{id}/unblock
POST /api/admin/users/{id}/unlock-credentials
DELETE /api/admin/users/{id}/pin
DELETE /api/admin/users/{userId}/pause
POST /api/admin/wallet-adjustments
POST /api/auth/google
POST /api/auth/links
POST /api/auth/login
POST /api/auth/logout
POST /api/auth/refresh
POST /api/auth/register
POST /api/auth/reset-password
POST /api/auth/reset-pin
POST /api/auth/unlock
POST /api/auth/verify-email
POST /api/guest/orders
POST /api/guest/orders/receipt
POST /api/guest/orders/search
POST /api/guest/orders/claims
GET /api/public/catalog
GET /api/public/config
GET /api/public/digital-catalog
GET /api/public/documents
GET /api/public/locations
GET /api/public/locations/{id}/turns
GET /api/public/promotions
GET /api/student/avatar
GET /api/student/avatar-contest
GET /api/student/avatar-contest/candidates
POST /api/student/avatar-contest/votes
DELETE /api/student/avatar/items/{productId}
PUT /api/student/avatar/items/{productId}
GET /api/student/avatar/wardrobe
GET /api/student/catalog
GET /api/student/character
PUT /api/student/character
POST /api/student/codes/redeem
GET /api/student/consents
PUT /api/student/consents/{code}
GET /api/student/digital-catalog
GET /api/student/game-profile
GET /api/student/game-profile/prizes
GET /api/student/games
GET /api/student/games/sessions/current
POST /api/student/games/sessions/{id}/abandon
POST /api/student/games/sessions/{id}/finish
POST /api/student/games/{code}/sessions
GET /api/student/orders
POST /api/student/orders
GET /api/student/orders/{id}
POST /api/student/orders/{id}/receipt
POST /api/student/orders/{id}/cancel
POST /api/student/orders/{id}/items
DELETE /api/student/orders/{id}/items/{itemId}
GET /api/student/pass
GET /api/student/pause
POST /api/student/pause
GET /api/student/promotions
GET /api/student/rankings/games/{code}
GET /api/student/rankings/podiums
GET /api/student/rankings/podiums/avatar
GET /api/student/rankings/weekly
GET /api/student/receipts
POST /api/student/receipts/{orderId}/claim
GET /api/student/referral
PUT /api/student/referral/referrer
GET /api/student/rewards
GET /api/student/roulette/odds
POST /api/student/roulette/spin
GET /api/student/roulette/spins
GET /api/student/wallet
GET /api/student/wallet/history
GET /api/vendor/cash-sessions
POST /api/vendor/cash-sessions
GET /api/vendor/cash-sessions/turns
GET /api/vendor/cash-sessions/{id}
POST /api/vendor/cash-sessions/{id}/close
GET /api/vendor/cash-sessions/{id}/products-to-count
GET /api/vendor/direct-sales
POST /api/vendor/direct-sales
GET /api/vendor/direct-sales/products
POST /api/vendor/direct-sales/{id}/void
GET /api/vendor/orders
POST /api/vendor/orders/search
POST /api/vendor/orders/{id}/dispatch
""".strip().splitlines()


# ---------------------------------------------------------------- resultados

class Falla(Exception):
    """Un paso no salió como debía: se deja la sección y se sigue con la siguiente."""


bien = {}            # ruta -> qué respondió
fallas = []          # (sección, texto)
comprobaciones = 0
seccion_actual = ""


def falla(texto):
    fallas.append((seccion_actual, texto))
    raise Falla(texto)


def ver(condicion, texto):
    global comprobaciones
    comprobaciones += 1
    if not condicion:
        falla(texto)


# ---------------------------------------------------------------- llamadas a la API

def pedir_http(metodo, ruta, cabeceras=None, cuerpo=None):
    conexion = http.client.HTTPConnection("localhost", PUERTO_API, timeout=60)
    try:
        conexion.request(metodo, ruta, body=cuerpo, headers=cabeceras or {})
        respuesta = conexion.getresponse()
        texto = respuesta.read()
        return respuesta.status, respuesta.headers, texto
    except OSError as error:
        falla(f"{metodo} {ruta}: el backend no respondió ({error})")
    finally:
        conexion.close()


def formulario(partes):
    """Un formulario con archivos, como lo arma FormData en el navegador."""
    corte = "----amaicoin" + secrets.token_hex(8)
    cuerpo = b""
    for nombre, archivo, tipo, contenido in partes:
        cuerpo += (f'--{corte}\r\nContent-Disposition: form-data; name="{nombre}"; filename="{archivo}"\r\n'
                   f"Content-Type: {tipo}\r\n\r\n").encode() + contenido + b"\r\n"
    return f"multipart/form-data; boundary={corte}", cuerpo + f"--{corte}--\r\n".encode()


def llamar(ruta, quien=None, datos=None, espera=200, codigo=None, consulta=None, partes=None, cookie=None, **ids):
    """Llama a una ruta de la lista, como «GET /api/admin/carts/{id}», y comprueba el estado.

    codigo: el campo «code» que debe traer el error, cuando se espera un rechazo.
    """
    global comprobaciones
    comprobaciones += 1
    metodo, patron = ruta.split(" ", 1)
    assert ruta in RUTAS, ruta
    destino = re.sub(r"\{(\w+)\}", lambda m: urllib.parse.quote(str(ids[m[1]]), safe=""), patron)
    if consulta:
        destino += "?" + urllib.parse.urlencode(consulta)
    cabeceras, cuerpo = {}, None
    if quien:
        cabeceras["Authorization"] = "Bearer " + quien.jwt
    if cookie:
        cabeceras["Cookie"] = cookie
        cabeceras["X-AmaiCoin-Client"] = "prueba"
    if partes:
        cabeceras["Content-Type"], cuerpo = formulario(partes)
    elif datos is not None:
        cabeceras["Content-Type"] = "application/json"
        cuerpo = json.dumps(datos).encode()
    estado, recibidas, texto = pedir_http(metodo, destino, cabeceras, cuerpo)
    try:
        respuesta = json.loads(texto) if texto else None
    except ValueError:
        respuesta = None
    if estado != espera or (codigo and (respuesta or {}).get("code") != codigo):
        detalle = ""
        if isinstance(respuesta, dict) and estado >= 400:
            detalle = " · ".join(str(respuesta[c]) for c in ("code", "detail", "errors", "errorId") if respuesta.get(c))
        falla(f"{ruta}\n      esperaba {espera}{' ' + codigo if codigo else ''} y respondió {estado}  {detalle}")
    if 200 <= espera < 300:
        bien.setdefault(ruta, estado)
    if ruta in ("POST /api/auth/login", "POST /api/auth/google", "POST /api/auth/refresh") and estado == 200:
        galleta = (recibidas.get("Set-Cookie") or "").split(";")[0]
        return SimpleNamespace(jwt=respuesta["accessToken"], cookie=galleta, id=respuesta["user"]["id"],
                               rol=respuesta["user"]["role"])
    return respuesta


# ---------------------------------------------------------------- base de datos de prueba

def psql(sql, base=BASE, sin_reglas=False):
    """Lo que la API no puede hacer: leer el token de un correo o adelantar el tiempo."""
    if sin_reglas:
        sql = "SET session_replication_role = replica;\n" + sql
    hecho = subprocess.run(["docker", "exec", "-i", CONTENEDOR, "psql", "-U", "postgres", "-d", base, "-qAtX",
                            "-v", "ON_ERROR_STOP=1"], input=sql, capture_output=True, text=True)
    if hecho.returncode:
        raise RuntimeError(hecho.stderr.strip())
    return hecho.stdout.strip()


def enlace(sesion_o_id, proposito):
    """Un enlace como el del correo. La base solo guarda su huella, así que aquí se emite otro igual."""
    quien = getattr(sesion_o_id, "id", sesion_o_id)
    token = psql(f"SELECT fn_auth_issue_token('{quien}', '{proposito}')")
    ver(token, f"la base no emitió el enlace {proposito}")
    return token


# ---------------------------------------------------------------- datos de apoyo

def clave_unica():
    return str(uuid.uuid4())


def imagen():
    """Una imagen PNG de verdad y distinta cada vez: Cloudinary la abre y la base no acepta dos iguales."""
    lado = 48
    filas = b"".join(b"\0" + secrets.token_bytes(lado * 3) for _ in range(lado))

    def trozo(tipo, contenido):
        return struct.pack(">I", len(contenido)) + tipo + contenido + struct.pack(">I", zlib.crc32(tipo + contenido))
    return (b"\x89PNG\r\n\x1a\n" + trozo(b"IHDR", struct.pack(">IIBBBBB", lado, lado, 8, 2, 0, 0, 0))
            + trozo(b"IDAT", zlib.compress(filas)) + trozo(b"IEND", b""))


def cedula():
    """Una cédula de Imbabura inventada que cumple el dígito verificador."""
    inicio = "100" + "%06d" % secrets.randbelow(1_000_000)
    suma = 0
    for i, cifra in enumerate(inicio):
        valor = int(cifra) * (2 if i % 2 == 0 else 1)
        suma += valor - 9 if valor > 9 else valor
    return inicio + str((10 - suma % 10) % 10)


def referencia():
    return "TX" + secrets.token_hex(6).upper()


def fila(filas, campo, valor):
    return next((f for f in (filas or []) if str(f.get(campo)) == str(valor)), None)


def descargar(direccion):
    try:
        with urllib.request.urlopen(direccion, timeout=30) as respuesta:
            return respuesta.status, respuesta.read()
    except urllib.error.HTTPError as error:
        return error.code, b""
    except OSError as error:
        falla(f"no se pudo abrir la imagen en Cloudinary ({error})")


# ---------------------------------------------------------------- las pruebas

d = SimpleNamespace(correos=0, subidas=[])
SECCIONES = []


def seccion(nombre):
    def anotar(funcion):
        SECCIONES.append((nombre, funcion))
        return funcion
    return anotar


def alias(nombre):
    """Un correo distinto por persona que llega al buzón del proyecto: amaicoin+ana.x1@gmail.com."""
    usuario, dominio = d.correo_admin.split("@")
    return f"{usuario.split('+')[0]}+{nombre}.{d.tanda}@{dominio}"


def registrar(nombre, completo):
    """Se registra con su correo, abre el enlace, elige contraseña e ingresa."""
    correo = alias(nombre)
    llamar("POST /api/auth/register", datos={"email": correo, "fullName": completo}, espera=202)
    d.correos += 1
    cuenta = psql(f"SELECT id FROM users WHERE email = '{correo}'")
    llamar("POST /api/auth/verify-email", datos={"token": enlace(cuenta, "EMAIL_VERIFY"), "password": CLAVE}, espera=204)
    return entrar(correo, CLAVE)


def entrar(correo, clave):
    sesion = llamar("POST /api/auth/login", datos={"email": correo, "password": clave})
    sesion.correo = correo
    return sesion


def confirmar_admin():
    """Lo que piden los cambios delicados: ingresar otra vez y el PIN. Vale 5 minutos, así que se repite antes de cada uno."""
    d.admin = llamar("POST /api/auth/google", datos={"idToken": d.google})
    llamar("POST /api/account/pin/confirm", d.admin, {"pin": PIN_DEL_ADMIN})


@seccion("Ingreso con Google")
def _():
    d.admin = llamar("POST /api/auth/google", datos={"idToken": d.google})
    ver(d.admin.rol == "ADMIN", "esa cuenta de Google no es la de ADMIN_EMAIL")
    llamar("POST /api/auth/google", datos={"idToken": "falso"}, espera=401, codigo="INVALID_GOOGLE_TOKEN")
    llamar("PUT /api/account/pin", d.admin, {"pin": "4826"}, espera=400, codigo="WEAK_PIN")
    llamar("PUT /api/account/pin", d.admin, {"pin": PIN_DEL_ADMIN}, espera=204)


@seccion("Una cuenta por buzón")
def _():
    # El alias llega al buzón del administrador, que ya tiene cuenta: responde igual que siempre, pero no crea otra.
    llamar("POST /api/auth/register", datos={"email": alias("nadie"), "fullName": "Nadie Prueba"}, espera=202)
    ver(psql("SELECT count(*) FROM users") == "1", "un alias del mismo buzón creó otra cuenta")
    # Las demás personas de esta prueba reciben sus correos en ese mismo buzón, así que aquí la regla se apaga.
    apagar = {"value": "false", "previousValue": "true"}
    llamar("PUT /api/admin/settings/{key}", d.admin, apagar, key="one_account_per_mailbox", espera=428, codigo="AP018")
    confirmar_admin()
    llamar("PUT /api/admin/settings/{key}", d.admin, apagar, key="one_account_per_mailbox")


@seccion("Registro y contraseña")
def _():
    d.ana = registrar("ana", "Ana Prueba")
    d.eva = registrar("eva", "Eva Prueba")
    d.caro = registrar("caro", "Caro Prueba")
    ver(d.ana.rol == "STUDENT", "una cuenta nueva debe ser de estudiante")
    llamar("POST /api/auth/links", datos={"email": d.ana.correo, "purpose": "PASSWORD_RESET"}, espera=202)
    d.correos += 1
    llamar("POST /api/auth/reset-password",
           datos={"token": enlace(d.ana, "PASSWORD_RESET"), "password": OTRA_CLAVE}, espera=204)
    d.ana = entrar(d.ana.correo, OTRA_CLAVE)
    llamar("PUT /api/account/password", d.ana,
           {"currentPassword": OTRA_CLAVE, "newPassword": CLAVE}, espera=204)


@seccion("Bloqueo y desbloqueo de la contraseña")
def _():
    malos = {"email": d.eva.correo, "password": "no es la mía"}
    for _ in range(3):
        llamar("POST /api/auth/login", datos=malos, espera=401, codigo="INVALID_CREDENTIALS")
    d.correos += 1
    llamar("POST /api/auth/login", datos={"email": d.eva.correo, "password": CLAVE}, espera=401)
    llamar("POST /api/auth/unlock", datos={"token": enlace(d.eva, "ACCOUNT_UNLOCK")}, espera=204)
    d.eva = entrar(d.eva.correo, CLAVE)


@seccion("Sesiones y perfil")
def _():
    otra = entrar(d.ana.correo, CLAVE)
    ver(len(llamar("GET /api/account/sessions", d.ana)) >= 2, "deberían verse dos dispositivos")
    renovada = llamar("POST /api/auth/refresh", cookie=otra.cookie)
    llamar("POST /api/auth/logout", cookie=renovada.cookie, espera=204)
    llamar("POST /api/auth/refresh", cookie=renovada.cookie, espera=401, codigo="SESSION_EXPIRED")
    llamar("DELETE /api/account/sessions", d.ana, espera=204)
    d.ana = entrar(d.ana.correo, CLAVE)
    d.cedula = cedula()
    ver(llamar("GET /api/account/profile", d.ana)["email"] == d.ana.correo, "el perfil trae otro correo")
    perfil = llamar("PUT /api/account/profile", d.ana,
                    {"fullName": "Ana Prueba", "displayName": "Anita", "cedula": d.cedula})
    ver(perfil["cedula"] == d.cedula, "no se guardó la cédula")


@seccion("PIN de los pagos")
def _():
    ver(llamar("GET /api/account/pin", d.ana)["hasPin"] is False, "no debería tener PIN todavía")
    llamar("PUT /api/account/pin", d.ana, {"pin": "4826"}, espera=204)
    llamar("POST /api/account/pin/confirm", d.ana, {"pin": "4826"})
    llamar("POST /api/account/pin/reset-link", d.ana, espera=202)
    d.correos += 1
    llamar("POST /api/auth/reset-pin", datos={"token": enlace(d.ana, "PIN_RESET"), "pin": "7391"}, espera=204)
    llamar("POST /api/account/pin/confirm", d.ana, {"pin": "7391"})


@seccion("Escuelas, carritos y turnos")
def _():
    d.hoy = date.fromisoformat(psql("SELECT fn_local_today()"))
    d.manana = d.hoy + timedelta(days=1)

    def turno(carrito, escuela, dia, inicio, fin):
        return {"cartId": carrito, "locationId": escuela, "slotName": "Entrada", "dayOfWeek": dia.isoweekday(),
                "startTime": inicio, "endTime": fin, "active": True}

    escuela = {"name": "Escuela de prueba", "address": "Ibarra", "active": True}
    d.escuela = llamar("POST /api/admin/locations", d.admin, escuela, espera=201)["id"]
    llamar("PUT /api/admin/locations/{id}", d.admin, escuela | {"address": "Ibarra, centro"}, id=d.escuela)
    ver(fila(llamar("GET /api/admin/locations", d.admin)["items"], "id", d.escuela), "falta la escuela en el panel")
    d.carrito = llamar("POST /api/admin/carts", d.admin, {"name": "Carrito 1", "active": True}, espera=201)["id"]
    d.carrito2 = llamar("POST /api/admin/carts", d.admin, {"name": "Carrito 2", "active": True}, espera=201)["id"]
    llamar("PUT /api/admin/carts/{id}", d.admin, {"name": "Carrito dos", "active": True}, id=d.carrito2)
    llamar("GET /api/admin/carts", d.admin)
    d.turno = llamar("POST /api/admin/schedules", d.admin,
                     turno(d.carrito, d.escuela, d.hoy, "00:00", "23:59:59"), espera=201)["id"]
    d.turno_manana = llamar("POST /api/admin/schedules", d.admin,
                            turno(d.carrito, d.escuela, d.manana, "06:00", "07:00"), espera=201)["id"]
    d.turno2 = llamar("POST /api/admin/schedules", d.admin,
                      turno(d.carrito2, d.escuela, d.hoy, "00:00", "23:59:59"), espera=201)["id"]
    llamar("PUT /api/admin/schedules/{id}", d.admin,
           turno(d.carrito, d.escuela, d.manana, "06:20", "07:00"), id=d.turno_manana)
    ver(len(llamar("GET /api/admin/schedules", d.admin, consulta={"locationId": d.escuela})) == 3, "deberían ser 3 turnos")
    feriado = {"serviceDay": str(d.manana), "locationId": d.escuela, "reason": "Feriado"}
    libre = llamar("POST /api/admin/days-off", d.admin, feriado, espera=201)["id"]
    ver(fila(llamar("GET /api/admin/days-off", d.admin)["items"], "id", libre), "falta el día sin atención")
    llamar("DELETE /api/admin/days-off/{id}", d.admin, id=libre, espera=204)
    ver(fila(llamar("GET /api/public/locations"), "id", d.escuela), "la escuela no se ve sin sesión")
    turnos = llamar("GET /api/public/locations/{id}/turns", id=d.escuela)
    proximo = fila(turnos, "scheduleId", d.turno)
    ver(proximo, "falta el turno de hoy")
    ver(not fila(turnos, "scheduleId", d.turno_manana), "ofrece un turno de mañana, y solo se pide para hoy")
    ver(proximo["ordersOpenAt"], "el turno no dice desde cuándo se pide")
    ver(proximo["cashPickupUntil"] and proximo["paidPickupUntil"], "el turno no dice hasta cuándo se retira")


@seccion("Lo que la PWA sabe antes de pedir")
def _():
    ver(llamar("GET /api/public/config")["deuna"] is None, "ofrece DeUna sin decir a dónde transferir")
    # La cuenta DeUna, el personal y las monedas piden un ingreso reciente y, además, el PIN, los dos en esa misma sesión.
    d.admin = llamar("POST /api/auth/google", datos={"idToken": d.google})
    cambio = {"value": "0991234567", "previousValue": ""}
    llamar("PUT /api/admin/settings/{key}", d.admin, cambio, key="deuna_phone", espera=428, codigo="AP018")
    confirmar_admin()
    ver(llamar("GET /api/account/pin", d.admin)["recentLogin"], "no reconoce el ingreso de esta sesión")
    for clave, valor in (("deuna_phone", "0991234567"), ("deuna_account_name", "AmaiCoin")):
        llamar("PUT /api/admin/settings/{key}", d.admin, {"value": valor, "previousValue": ""}, key=clave)
        d.correos += 1                                                           # se avisa a los administradores
    time.sleep(MEMORIA + 0.5)
    ver((llamar("GET /api/public/config")["deuna"] or {}).get("phone") == "0991234567", "no dice a dónde transferir")
    error = llamar("GET /api/public/catalog", espera=400, codigo="INVALID_REQUEST")
    ver(error["errors"] == [{"field": "locationId", "message": "es obligatorio"}], "no dice qué dato falta")


@seccion("Personal")
def _():
    correo = alias("vera")
    creada = llamar("POST /api/admin/staff", d.admin,
                    {"email": correo, "fullName": "Vera Vendedora", "role": "VENDOR"}, espera=201)
    d.correos += 1
    llamar("POST /api/auth/verify-email",
           datos={"token": enlace(creada["id"], "EMAIL_VERIFY"), "password": CLAVE}, espera=204)
    for carrito in (d.carrito, d.carrito2):
        llamar("PUT /api/admin/carts/{id}/staff/{userId}", d.admin, id=carrito, userId=creada["id"], espera=204)
    ver(fila(llamar("GET /api/admin/carts/{id}/staff", d.admin, id=d.carrito), "userId", creada["id"]),
        "la vendedora no quedó en el carrito")
    llamar("DELETE /api/admin/carts/{id}/staff/{userId}", d.admin, id=d.carrito2, userId=creada["id"], espera=204)
    ver(fila(llamar("GET /api/admin/staff", d.admin), "id", creada["id"]), "falta en la lista del personal")
    d.vera = entrar(correo, CLAVE)
    ver(d.vera.rol == "VENDOR", "debería entrar como vendedora")


@seccion("Cuentas desde el panel")
def _():
    caro = d.caro.id
    encontrados = llamar("POST /api/admin/users/search", d.admin, {"text": d.caro.correo, "role": "STUDENT"})["items"]
    ver(fila(encontrados, "id", caro), "la búsqueda no encontró la cuenta")
    ver(llamar("GET /api/admin/users/{id}", d.admin, id=caro)["emailVerified"], "debería tener el correo confirmado")
    for rol in ("VENDOR", "STUDENT"):
        ver(llamar("PUT /api/admin/users/{id}/role", d.admin, {"role": rol}, id=caro)["role"] == rol, "no cambió el rol")
    for activa in (False, True):
        llamar("PUT /api/admin/users/{id}/active", d.admin, {"active": activa}, id=caro)
    llamar("PUT /api/admin/users/{id}/cedula", d.admin, {"cedula": cedula()}, id=caro)
    corregida = llamar("PUT /api/admin/users/{id}/full-name", d.admin, {"fullName": "Caro Corregida"}, id=caro)
    ver(corregida["fullName"] == "Caro Corregida", "no se corrigió el nombre")
    psql(f"UPDATE users SET display_name = 'Ofensivo' WHERE id = '{caro}'", sin_reglas=True)
    ver(llamar("DELETE /api/admin/users/{id}/display-name", d.admin, id=caro)["displayName"] is None, "siguió el alias")
    psql(f"UPDATE users SET is_blocked = TRUE, blocked_at = now(), blocked_reason = 'Prueba' WHERE id = '{caro}'",
         sin_reglas=True)
    ver(llamar("POST /api/admin/users/{id}/unblock", d.admin, id=caro)["blocked"] is False, "siguió bloqueada")
    llamar("POST /api/admin/users/{id}/unlock-credentials", d.admin, id=caro, espera=204)
    # Otro administrador que olvidó su PIN: aquí se le pone uno cualquiera, porque entra solo con Google.
    llamar("PUT /api/admin/users/{id}/role", d.admin, {"role": "ADMIN"}, id=caro)
    d.correos += 1                                                               # se avisa a los administradores
    psql(f"INSERT INTO user_credentials (user_id, pin_hash, pin_updated_at) VALUES ('{caro}', '{{argon2}}{'x' * 24}', now())"
         " ON CONFLICT (user_id) DO UPDATE SET pin_hash = EXCLUDED.pin_hash, pin_updated_at = now()", sin_reglas=True)
    llamar("DELETE /api/admin/users/{id}/pin", d.admin, id=caro, espera=204)
    ver(psql(f"SELECT pin_hash IS NULL FROM user_credentials WHERE user_id = '{caro}'") == "t", "siguió con su PIN")
    llamar("PUT /api/admin/users/{id}/role", d.admin, {"role": "STUDENT"}, id=caro)


@seccion("Documentos y aceptaciones")
def _():
    for codigo in ("REGLAMENTO_MONEDAS", "PRIVACIDAD"):
        ficha = {"code": codigo, "title": "Texto de prueba", "url": "https://example.com/texto.pdf"}
        llamar("POST /api/admin/documents", d.admin, espera=201, partes=[
            ("document", "blob", "application/json", json.dumps(ficha).encode()),
            ("file", "texto.pdf", "application/pdf", b"%PDF-1.4 " + secrets.token_bytes(20))])
    llamar("GET /api/admin/documents", d.admin)
    ver(fila(llamar("GET /api/public/documents"), "code", "REGLAMENTO_MONEDAS"), "falta el reglamento publicado")
    for persona in (d.ana, d.eva):
        for pendiente in llamar("GET /api/student/consents", persona):
            llamar("PUT /api/student/consents/{code}", persona, code=pendiente["code"], espera=204)
        ver(all(c["acceptedAt"] for c in llamar("GET /api/student/consents", persona)), "quedó algo sin aceptar")


@seccion("Productos e imágenes (Cloudinary)")
def _():
    foto = imagen()
    d.foto = llamar("POST /api/admin/products/images", d.admin, espera=201,
                    partes=[("image", "agua.png", "image/png", foto)])["url"]
    d.subidas.append(d.foto)
    ver(d.foto.startswith("https://res.cloudinary.com/"), "la imagen no llegó a Cloudinary")
    estado, contenido = descargar(d.foto)
    ver(estado == 200 and contenido, f"la foto del producto no se puede ver ({estado})")
    agua = {"name": "Agua", "type": "PHYSICAL", "price": 0.75, "unitCost": 0.30, "imageUrl": d.foto}
    creada = llamar("POST /api/admin/products", d.admin, agua, espera=201)
    d.agua = creada["id"]
    llamar("PUT /api/admin/products/{id}", d.admin,
           agua | {"description": "Sin gas", "version": creada["version"]}, id=d.agua)
    ver(llamar("GET /api/admin/products/{id}", d.admin, id=d.agua)["description"] == "Sin gas", "no se guardó el cambio")
    llamar("GET /api/admin/products", d.admin, consulta={"type": "PHYSICAL"})


@seccion("Inventario y catálogo")
def _():
    for carrito in (d.carrito, d.carrito2):
        repuesto = llamar("POST /api/admin/inventory/movements", d.admin,
                          {"cartId": carrito, "productId": d.agua, "delta": 40, "reason": "RESTOCK",
                           "note": "Prueba", "requestKey": clave_unica()}, espera=201)
        ver(repuesto["stock"] == 40, "el stock debería ser 40")
    llamar("PUT /api/admin/inventory/{cartId}/{productId}/minimum", d.admin, {"minStock": 40},
           cartId=d.carrito, productId=d.agua, espera=204)
    ver(fila(llamar("GET /api/admin/inventory/alerts", d.admin), "cartId", d.carrito), "falta el aviso de reponer")
    llamar("GET /api/admin/inventory", d.admin, consulta={"cartId": d.carrito})
    ver(llamar("GET /api/admin/inventory/movements", d.admin, consulta={"cartId": d.carrito})["items"], "faltan movimientos")
    for ruta, quien in (("GET /api/public/catalog", None), ("GET /api/student/catalog", d.ana)):
        d.en_catalogo = fila(llamar(ruta, quien, consulta={"locationId": d.escuela}), "productId", d.agua)
        ver(d.en_catalogo, "el agua no sale en el catálogo")
        ver(d.en_catalogo["reservableUnits"] == 3, "una cuenta nueva o un invitado debería poder apartar 3")
    ver(llamar("GET /api/student/digital-catalog", d.ana), "el catálogo digital está vacío")


@seccion("TiendaCoin")
def _():
    for persona in (d.ana, d.eva):
        ajuste = llamar("POST /api/admin/coin-adjustments", d.admin,
                        {"userId": persona.id, "amount": 10, "reason": "ADMIN_GRANT", "note": "Prueba",
                         "requestKey": clave_unica()})
        ver(ajuste["applied"] and ajuste["balance"] == 10, "el saldo debería ser 10")
    llamar("GET /api/admin/coin-adjustments", d.admin, consulta={"userId": d.ana.id})
    ver(llamar("GET /api/student/wallet", d.ana)["balance"] == 10, "la billetera no muestra 10")
    ver(llamar("GET /api/student/wallet/history", d.ana)["items"], "falta el movimiento en el historial")


@seccion("Referidos")
def _():
    codigo = llamar("GET /api/student/referral", d.ana)["referralCode"]
    ver(llamar("PUT /api/student/referral/referrer", d.eva, {"code": codigo})["invitedBy"], "no quedó quién la invitó")


def pedido_de_agua(pago, cantidad=1, **extra):
    linea = {"productId": d.agua, "quantity": cantidad, "unitPrice": 0.75}
    return {"paymentMethod": pago, "requestKey": clave_unica(), "scheduleId": d.turno, "serviceDate": str(d.hoy),
            "items": [linea]} | extra


def enviar_captura(hecho, quien=None, imagen_enviada=None, numero=None, **esperado):
    """El segundo paso de pagar con DeUna. El invitado dice de qué pedido es con su QR."""
    d.captura = imagen_enviada or imagen()
    datos = {"reference": numero or referencia()}
    ruta = "POST /api/student/orders/{id}/receipt" if quien else "POST /api/guest/orders/receipt"
    return llamar(ruta, quien, id=hecho.get("id"), partes=[
        ("data", "blob", "application/json", json.dumps(datos if quien else datos | {"qrToken": hecho["qrToken"]}).encode()),
        ("receipt", "captura.png", "image/png", d.captura)], **esperado)


def pagar_con_deuna(pedido, quien=None):
    """Aparta el pedido y después envía la captura, como la PWA."""
    hecho = llamar("POST /api/student/orders" if quien else "POST /api/guest/orders", quien, pedido, espera=201)
    ver((hecho if quien else hecho["order"])["receiptDueAt"], "no dice hasta cuándo se aparta")
    ver(enviar_captura(hecho, quien)["late"] is False, "la captura llegó a tiempo y dice que no")
    ya_no_cambia(psql(f"SELECT id FROM orders WHERE qr_token = '{hecho['qrToken']}'"))
    return hecho


def ya_no_cambia(pedido):
    """Pasan los 2 minutos en que el cliente puede cambiar su captura: ya la ve el administrador."""
    psql(f"UPDATE orders SET receipt_retry_until = now() - interval '1 second' WHERE id = '{pedido}'", sin_reglas=True)


def validar(pedido, numero=None, **esperado):
    """Como quien ya vio el aviso de que ese número no es el que escribió el cliente."""
    return llamar("POST /api/admin/payments/{orderId}/validate", d.admin, {"reference": numero or referencia(), "confirmed": True},
                  orderId=pedido, **(esperado or {"espera": 204}))


@seccion("Pedidos del estudiante")
def _():
    datos = pedido_de_agua("CASH")
    pedido = llamar("POST /api/student/orders", d.ana, datos, espera=201)
    ver(pedido["status"] == "PENDING_CASH", "debería quedar por cobrar")
    ver(llamar("POST /api/student/orders", d.ana, datos, espera=201)["id"] == pedido["id"], "repetirlo creó otro pedido")
    ver(fila(llamar("GET /api/student/orders", d.ana)["items"], "id", pedido["id"]), "falta en sus pedidos")
    llamar("GET /api/student/orders/{id}", d.ana, id=pedido["id"])
    llamar("GET /api/student/orders/{id}", d.eva, id=pedido["id"], espera=404)
    ampliado = llamar("POST /api/student/orders/{id}/items", d.ana,
                      {"productId": d.agua, "quantity": 2, "unitPrice": 0.75}, id=pedido["id"])
    ver(ampliado["totalAmount"] == 2.25, "el total debería ser 2,25")
    sobra = fila(ampliado["items"], "quantity", 2)["id"]
    llamar("DELETE /api/student/orders/{id}/items/{itemId}", d.ana, id=pedido["id"], itemId=sobra)
    ver(llamar("POST /api/student/orders/{id}/cancel", d.ana, id=pedido["id"])["status"] == "CANCELLED", "no se anuló")
    barato = pedido_de_agua("CASH")
    barato["items"][0]["unitPrice"] = 0.10
    llamar("POST /api/student/orders", d.ana, barato, espera=400, codigo="AP007")
    otro_dia = pedido_de_agua("CASH") | {"scheduleId": d.turno_manana, "serviceDate": str(d.manana)}
    llamar("POST /api/student/orders", d.ana, otro_dia, espera=400, codigo="AP007")
    llamar("POST /api/student/orders", d.ana, pedido_de_agua("CASH", 1.5), espera=400, codigo="INVALID_REQUEST")


@seccion("Caja y entrega en efectivo")
def _():
    d.entregado = llamar("POST /api/student/orders", d.ana, pedido_de_agua("CASH", 2), espera=201)
    sin_agua = llamar("POST /api/student/orders", d.eva, pedido_de_agua("CASH"), espera=201)
    ver(fila(llamar("GET /api/vendor/cash-sessions/turns", d.vera), "scheduleId", d.turno), "falta el turno de hoy")
    entrega = {"code": d.entregado["pickupCode"]}
    llamar("POST /api/vendor/orders/{id}/dispatch", d.vera, entrega, id=d.entregado["id"], espera=409, codigo="AP012")
    d.caja = llamar("POST /api/vendor/cash-sessions", d.vera, {"scheduleId": d.turno, "openingAmount": 10}, espera=201)["id"]
    ver(fila(llamar("GET /api/vendor/orders", d.vera)["items"], "orderId", d.entregado["id"]), "falta en el panel")
    ver(llamar("POST /api/vendor/orders/search", d.vera, {"cedula": d.cedula}), "la cédula no encontró sus pedidos")
    hallado = llamar("POST /api/vendor/orders/search", d.vera, entrega)
    ver(hallado and hallado[0]["amountToCollect"] == 1.5, "debería cobrar 1,50")
    ver(llamar("POST /api/vendor/orders/{id}/dispatch", d.vera, entrega, id=d.entregado["id"])["status"] == "DELIVERED",
        "no se entregó")
    anular = "POST /api/admin/orders/{id}/cancel"
    llamar(anular, d.vera, {"reason": "OUT_OF_STOCK"}, id=sin_agua["id"], espera=403)
    ver(llamar(anular, d.admin, {"reason": "OUT_OF_STOCK"}, id=sin_agua["id"])["status"] == "CANCELLED", "el administrador no pudo anularlo")


@seccion("Ventas sin la app")
def _():
    caja = {"cashSessionId": d.caja}
    ver(fila(llamar("GET /api/vendor/direct-sales/products", d.vera, consulta=caja), "productId", d.agua), "falta el agua")
    venta = llamar("POST /api/vendor/direct-sales", d.vera,
                   caja | {"requestKey": clave_unica(), "items": [{"productId": d.agua, "quantity": 3}]}, espera=201)
    llamar("POST /api/vendor/direct-sales", d.vera,
           caja | {"requestKey": clave_unica(), "items": [{"productId": d.agua, "quantity": 1}]}, espera=201)
    llamar("POST /api/vendor/direct-sales/{id}/void", d.vera, {"note": "Me equivoqué"}, id=venta[0]["id"], espera=204)
    ver(len(llamar("GET /api/vendor/direct-sales", d.vera, consulta=caja)) == 2, "deberían verse las dos ventas")


@seccion("Pago con DeUna de un invitado (captura privada)")
def _():
    invitado = pagar_con_deuna(pedido_de_agua("DEUNA"))
    captura = d.captura
    qr, codigo = invitado["qrToken"], invitado["order"]["pickupCode"]
    ver(llamar("POST /api/guest/orders/search", datos={"qrToken": qr})["order"]["status"] == "PENDING_VERIFICATION", "otro estado")
    pedido, direccion = psql(f"SELECT id || ' ' || receipt_image_url FROM orders WHERE qr_token = '{qr}'").split(" ")
    ver("/image/authenticated/" in direccion, "la captura no quedó como privada")
    ver(fila(llamar("GET /api/admin/payments", d.admin)["items"], "orderId", pedido), "falta en la cola de comprobantes")
    ver(llamar("GET /api/admin/payments/waiting", d.admin)["waiting"] == 1, "no cuenta la captura que espera")
    firmado = llamar("GET /api/admin/payments/{orderId}/receipt", d.admin, orderId=pedido)["url"]
    estado, contenido = descargar(firmado)
    ver(estado == 200, f"el enlace del administrador no abre la captura ({estado})")
    ver(hashlib.sha256(contenido).digest() == hashlib.sha256(captura).digest(), "se abrió otra imagen")
    estado, _ = descargar(direccion)
    ver(estado in (401, 403, 404), f"la captura se puede ver sin permiso ({estado})")
    numero = referencia()
    llamar("POST /api/admin/payments/{orderId}/validate", d.admin, {"reference": numero}, orderId=pedido, espera=409, codigo="AP021")
    validar(pedido, numero)
    hallado = llamar("POST /api/vendor/orders/search", d.vera, {"code": codigo})
    ver(hallado and hallado[0]["status"] == "VERIFIED", "el código no encontró el pedido pagado")
    llamar("POST /api/vendor/orders/{id}/dispatch", d.vera, {"code": codigo}, id=pedido)
    otro = pagar_con_deuna(pedido_de_agua("DEUNA"))
    otro = psql(f"SELECT id FROM orders WHERE qr_token = '{otro['qrToken']}'")
    validar(otro, numero, espera=409)
    # Se anula desde el panel: queda por devolver, y el dinero nunca llegó.
    llamar("POST /api/admin/orders/{id}/cancel", d.admin, {"reason": "ADMIN"}, id=otro)
    ver(fila(llamar("GET /api/admin/refunds", d.admin)["items"], "orderId", otro), "falta en devoluciones")
    llamar("POST /api/admin/refunds/{orderId}/missing", d.admin, {"note": "No está en la cuenta", "fake": False}, orderId=otro)


@seccion("Comprobante rechazado, reclamo y devolución")
def _():
    pedido = pagar_con_deuna(pedido_de_agua("DEUNA"), d.ana)["id"]
    llamar("POST /api/admin/payments/{orderId}/reject", d.admin, {"fake": True}, orderId=pedido, espera=204)
    ver(fila(llamar("GET /api/student/receipts", d.ana)["items"], "orderId", pedido), "no ve su comprobante rechazado")
    llamar("POST /api/student/receipts/{orderId}/claim", d.ana, {"reference": "123", "message": "Sí pagué"},
           orderId=pedido, espera=204)
    reclamo = fila(llamar("GET /api/admin/receipt-claims", d.admin)["items"], "orderId", pedido)
    ver(reclamo, "el reclamo no llegó al panel")
    llamar("POST /api/admin/receipt-claims/{claimId}/resolve", d.admin,
           {"outcome": "PAYMENT_FOUND", "answer": "Ya apareció", "reference": referencia()},
           claimId=reclamo["claimId"], espera=204)
    llamar("POST /api/admin/refunds/{orderId}", d.admin, {"method": "DEUNA", "reference": referencia()}, orderId=pedido)
    qr = pagar_con_deuna(pedido_de_agua("DEUNA"))["qrToken"]
    pedido = psql(f"SELECT id FROM orders WHERE qr_token = '{qr}'")
    llamar("POST /api/admin/payments/{orderId}/reject", d.admin, {"fake": False}, orderId=pedido, espera=204)
    llamar("POST /api/guest/orders/claims", datos={"qrToken": qr, "reference": "TX-1"}, espera=204)
    qr = pagar_con_deuna(pedido_de_agua("DEUNA"))["qrToken"]
    otro = psql(f"SELECT id FROM orders WHERE qr_token = '{qr}'")
    lote = llamar("POST /api/admin/payments/reject", d.admin, {"orderIds": [otro, pedido], "fake": False})
    ver(lote["rejected"] == [otro] and lote["skipped"] == [{"orderId": pedido, "code": "AP001"}], f"el lote respondió {lote}")


@seccion("Una captura repetida, otra ajena y otra tardía")
def _():
    hecho = llamar("POST /api/student/orders", d.ana, pedido_de_agua("DEUNA"), espera=201)
    validar(hecho["id"], espera=409, codigo="AP001")                             # todavía no hay nada que mirar
    enviar_captura(hecho, d.eva, espera=403, codigo="AP010")
    numero = referencia()
    enviar_captura(hecho, d.ana, numero=numero)
    ver(enviar_captura(hecho, d.ana, d.captura, numero)["order"]["id"] == hecho["id"], "repetirla no devolvió el mismo pedido")
    # Se equivocó de foto: la cambia una vez, y la primera desaparece de Cloudinary.
    equivocada = psql(f"SELECT receipt_image_url FROM orders WHERE id = '{hecho['id']}'")
    ver(enviar_captura(hecho, d.ana)["order"]["receiptRetryUntil"] is None, "todavía deja cambiarla otra vez")
    ver(psql(f"SELECT discarded_receipt_url IS NULL AND receipt_image_url <> '{equivocada}' FROM orders WHERE id = '{hecho['id']}'") == "t",
        "Cloudinary no borró la captura que se cambió")
    enviar_captura(hecho, d.ana, espera=409, codigo="AP001")
    llamar("POST /api/admin/payments/{orderId}/reject", d.admin, {"fake": False}, orderId=hecho["id"], espera=204)
    # Pagó, pero el apartado ya había vencido: su dinero queda en devoluciones por revisar.
    hecho = llamar("POST /api/student/orders", d.ana, pedido_de_agua("DEUNA"), espera=201)
    psql(f"UPDATE orders SET receipt_due_at = now() - interval '1 minute' WHERE id = '{hecho['id']}'", sin_reglas=True)
    psql("CALL sp_expire_receipt_holds()")
    tarde = enviar_captura(hecho, d.ana)
    ver(tarde["late"] and tarde["order"]["status"] == "CANCELLED", "una captura tardía revivió el pedido")
    ver(fila(llamar("GET /api/admin/refunds", d.admin)["items"], "orderId", hecho["id"])["receiptWasLate"], "falta en devoluciones")
    llamar("POST /api/admin/refunds/{orderId}/missing", d.admin, {"note": "No está en la cuenta", "fake": False}, orderId=hecho["id"])


@seccion("Pagado y no retirado")
def _():
    qr = pagar_con_deuna(pedido_de_agua("DEUNA"))["qrToken"]
    pedido = psql(f"SELECT id FROM orders WHERE qr_token = '{qr}'")
    validar(pedido)
    corregir = "POST /api/admin/payments/{orderId}/fix-validation"
    ver(llamar(corregir, d.admin, {"note": "Era el pago de otro"}, orderId=pedido)["status"] == "PENDING_VERIFICATION", "no volvió a la cola")
    validar(pedido)
    ver(llamar(corregir, d.admin, {"note": "Copié mal", "reference": referencia()}, orderId=pedido)["status"] == "VERIFIED", "dejó de estar validado")
    psql(f"UPDATE orders SET pickup_until = now() - interval '2 days' WHERE id = '{pedido}'", sin_reglas=True)
    ver(fila(llamar("GET /api/admin/unclaimed-orders", d.admin)["items"], "orderId", pedido), "falta entre los no retirados")
    llamar("POST /api/admin/unclaimed-orders/{orderId}/extend", d.admin,
           {"day": str(d.hoy + timedelta(days=7)), "note": "Viene la otra semana"}, orderId=pedido)


@seccion("Cierre de caja")
def _():
    esperado = llamar("GET /api/vendor/cash-sessions/{id}", d.vera, id=d.caja)["expectedAmount"]
    ver(esperado == 12.25, f"la caja debería esperar 12,25 y espera {esperado}")
    por_contar = llamar("GET /api/vendor/cash-sessions/{id}/products-to-count", d.vera, id=d.caja)
    ver(fila(por_contar, "productId", d.agua) and "stock" not in por_contar[0], "la lista para contar")
    hay = {f.split("|")[0]: int(f.split("|")[1]) for f in
           psql(f"SELECT string_agg(product_id || '|' || units, ' ') FROM fn_cart_physical_units('{d.carrito}')").split()}
    hay[d.agua] -= 1                                    # falta una: nadie registró esa venta
    cierre = {"countedAmount": esperado, "products": [{"productId": p["productId"], "units": hay[p["productId"]]} for p in por_contar]}
    llamar("POST /api/vendor/cash-sessions/{id}/close", d.vera, cierre, id=d.caja, espera=409, codigo="AP012")
    cerrada = llamar("POST /api/vendor/cash-sessions/{id}/close", d.admin, cierre, id=d.caja)
    ver(cerrada["open"] is False and cerrada["difference"] == 0, "la caja no cuadró")
    falta = fila(llamar("GET /api/admin/reports/sales/stock-differences", d.admin)["items"], "cashSessionId", d.caja)
    ver(falta and falta["productId"] == d.agua and falta["difference"] == -1, "el reporte no dice qué producto falta")
    llamar("GET /api/vendor/cash-sessions", d.vera)
    llamar("GET /api/admin/cash-sessions/turns", d.admin)
    caja = llamar("POST /api/admin/cash-sessions", d.admin, {"scheduleId": d.turno2, "openingAmount": 0}, espera=201)["id"]
    llamar("GET /api/admin/cash-sessions", d.admin)
    llamar("GET /api/admin/cash-sessions/{id}", d.admin, id=caja)
    llamar("POST /api/admin/cash-sessions/{id}/close", d.admin, {"countedAmount": 0, "products": [
        {"productId": p["productId"], "units": 0} for p in llamar("GET /api/admin/cash-sessions/{id}/products-to-count", d.admin, id=caja)]}, id=caja)


@seccion("Promociones")
def _():
    ahora = datetime.now(timezone.utc)
    promo = {"code": "PRUEBA-" + d.tanda.upper(), "name": "Agua al 2x1", "membersOnly": False, "active": True,
             "startsAt": (ahora - timedelta(hours=1)).isoformat(), "endsAt": (ahora + timedelta(days=1)).isoformat()}
    una = llamar("POST /api/admin/promotions", d.admin, promo, espera=201)["id"]
    llamar("PUT /api/admin/promotions/{id}", d.admin, promo | {"description": "Solo hoy"}, id=una)
    llamar("PUT /api/admin/promotions/{id}/products/{productId}", d.admin, {"coinPrice": 0.25, "maxUnitsPerUser": 2},
           id=una, productId=d.agua, espera=204)
    vigente = fila(llamar("GET /api/student/promotions", d.ana), "id", una)
    ver(vigente and vigente["products"][0]["imageUrl"] == d.foto, "la promoción no se ve con la foto del producto")
    ver(fila(llamar("GET /api/public/promotions"), "id", una), "un invitado no ve la promoción")
    llamar("GET /api/public/digital-catalog")
    error = llamar("POST /api/guest/orders",
                   datos={"paymentMethod": "STORE_COIN", "requestKey": clave_unica(), "scheduleId": d.turno,
                          "serviceDate": str(d.hoy), "items": [
                              {"productId": d.agua, "promotionId": una, "quantity": 1, "unitCoins": 0.25}]}, espera=403, codigo="AP022")
    ver("Crea una cuenta" in error["detail"], "no le dice al invitado que cree una cuenta")
    pagado = llamar("POST /api/student/orders", d.ana,
                    {"paymentMethod": "STORE_COIN", "requestKey": clave_unica(), "scheduleId": d.turno,
                     "serviceDate": str(d.hoy), "items": [
                        {"productId": d.agua, "promotionId": una, "quantity": 2, "unitCoins": 0.25}]}, espera=201)
    ver(pagado["status"] == "VERIFIED" and pagado["totalCoins"] == 0.5, "no se cobraron 0,50 TC")
    vendidas = llamar("GET /api/admin/promotions/{id}/products", d.admin, id=una)
    ver(vendidas[0]["unitsSold"] == 2, "no se contaron las unidades")
    llamar("GET /api/admin/promotions", d.admin)


@seccion("Videojuegos")
def _():
    d.juego = "prueba_" + d.tanda
    juego = {"code": d.juego, "name": "Juego de prueba", "sortOrder": 99, "active": True, "dailyHearts": 3,
             "rankingTopN": 3, "rankingRewardQuantity": 1, "rankingRewardTc": 0}
    creado = llamar("POST /api/admin/games", d.admin, juego, espera=201)
    niveles = [{"level": n, "roundSeconds": s, "roundHearts": 3, "minSeconds": 10, "goalScore": 50, "maxScore": 10000,
                "maxScorePerSecond": 100, "rewardTc": tc, "winsToLevelUp": 10, "bonusQuantity": 1, "bonusMaxPerWeek": 1,
                "difficulty": {"velocidad": 1.5}, "version": 0}
               for n, s, tc in (("EASY", 60, 0.005), ("MEDIUM", 90, 0.015), ("HARD", 120, 0.03))]
    llamar("PUT /api/admin/games/{code}/levels", d.admin, {"levels": niveles}, code=d.juego)
    llamar("PUT /api/admin/games/{code}", d.admin, juego | {"description": "Prueba", "version": creado["version"]}, code=d.juego)
    ver(fila(llamar("GET /api/admin/games", d.admin), "code", d.juego), "falta el juego en el panel")
    ver(fila(llamar("GET /api/student/games", d.ana), "code", d.juego)["needsPurchase"] is False, "ya compró: puede jugar")
    ver(fila(llamar("GET /api/student/games", d.eva), "code", d.juego)["needsPurchase"], "a Eva le falta la primera compra")
    llamar("POST /api/student/games/{code}/sessions", d.eva, {}, code=d.juego, espera=409, codigo="AP015")

    def jugar(puntaje):
        partida = llamar("POST /api/student/games/{code}/sessions", d.ana, {}, code=d.juego, espera=201)["id"]
        ver(llamar("GET /api/student/games/sessions/current", d.ana)["id"] == partida, "no se ve la partida en curso")
        psql(f"UPDATE game_sessions SET started_at = started_at - interval '61 seconds' WHERE id = '{partida}'", sin_reglas=True)
        return partida, llamar("POST /api/student/games/sessions/{id}/finish", d.ana,
                               {"won": True, "score": puntaje, "heartsLeft": 2, "details": {"lineas": 4}}, id=partida)

    ver(fila(llamar("GET /api/student/games", d.ana), "code", d.juego)["coinsLeftToday"] >= 0.005, "Ana compró: puede ganar monedas")
    primera, resultado = jugar(100)
    ver(resultado["won"] and resultado["storeCoin"] == 0.005, "ganar debería pagar 0,005 TC")
    otra = llamar("POST /api/student/games/sessions/{id}/finish", d.ana, {"won": True, "score": 100, "heartsLeft": 2}, id=primera)
    ver(otra["storeCoin"] == 0.005, "repetir el envío debería devolver el mismo resultado")
    trampa, resultado = jugar(99_999_999)
    ver(resultado["won"] is False, "un puntaje imposible no debería ganar")
    ver(fila(llamar("GET /api/admin/games/reports/sessions", d.admin), "sessionId", trampa), "falta la partida por revisar")
    llamar("POST /api/admin/games/sessions/{id}/void", d.admin, {"note": "Trampa"}, id=trampa, espera=204)
    llamar("GET /api/admin/games/reports/usage", d.admin)
    llamar("GET /api/admin/games/reports/players", d.admin)


@seccion("Corazones y abandono")
def _():
    confirmar_admin()                                                            # regalar corazones pide el PIN
    # La primera compra de Eva son corazones pagados por transferencia: se entregan al validar el comprobante.
    corazones = llamar("POST /api/admin/products", d.admin, {"name": "Corazones de prueba", "type": "DIGITAL_HEART", "price": 1,
                       "unitCost": 0, "pointsReward": 0, "digitalAmount": 3, "gameCode": d.juego}, espera=201)["id"]
    compra = pagar_con_deuna({"paymentMethod": "DEUNA", "requestKey": clave_unica(),
                              "items": [{"productId": corazones, "quantity": 1, "unitPrice": 1}]}, d.eva)["id"]
    validar(compra)
    ver(fila(llamar("GET /api/student/games", d.eva), "code", d.juego)["needsPurchase"] is False, "Eva ya debería poder jugar")
    regalo = {"userId": d.eva.id, "currency": "HEARTS", "delta": 2, "gameCode": d.juego, "note": "Regalo",
              "requestKey": clave_unica()}
    ver(llamar("POST /api/admin/wallet-adjustments", d.admin, regalo)["applied"], "no se regalaron los corazones")
    ver(llamar("POST /api/admin/wallet-adjustments", d.admin, regalo)["applied"] is False, "se regalaron dos veces")
    partida = llamar("POST /api/student/games/{code}/sessions", d.eva, {}, code=d.juego, espera=201)["id"]
    ver(llamar("POST /api/student/games/sessions/{id}/abandon", d.eva, id=partida)["status"] == "ABANDONED", "otro estado")
    llamar("POST /api/admin/games/{code}/players/{userId}/reset", d.admin, {"note": "Prueba"},
           code=d.juego, userId=d.eva.id, espera=204)


@seccion("Ruleta")
def _():
    premio = {"label": "Premio de prueba", "tier": "NADA", "quantity": 1, "weight": 0.001, "active": True}
    uno = llamar("POST /api/admin/roulette-prizes", d.admin, premio, espera=201)["id"]
    llamar("PUT /api/admin/roulette-prizes/{id}", d.admin, premio | {"active": False}, id=uno)
    llamar("GET /api/admin/roulette-prizes", d.admin)
    ver(llamar("GET /api/student/roulette/odds", d.ana), "no se ven las probabilidades")
    ver(llamar("POST /api/student/roulette/spin", d.ana, {"extra": False})["usedFreeSpin"], "debería ser el giro gratis")
    llamar("POST /api/student/roulette/spin", d.ana, {"extra": False}, espera=409, codigo="AP009")
    llamar("GET /api/student/roulette/spins", d.ana)
    llamar("GET /api/student/game-profile", d.ana)
    llamar("GET /api/student/game-profile/prizes", d.ana)


@seccion("Códigos físicos")
def _():
    confirmar_admin()
    lote = {"storeCoin": 0.5, "count": 2, "quantity": 1, "maxRedemptions": 1, "prefix": "AMAI"}
    codigos = llamar("POST /api/admin/codes", d.admin, lote, espera=201)["codes"]
    ver(llamar("POST /api/student/codes/redeem", d.ana, {"code": codigos[0].lower()})["storeCoin"] == 0.5, "no dio 0,50 TC")
    llamar("POST /api/student/codes/redeem", d.eva, {"code": codigos[0]}, espera=400, codigo="AP004")
    otro = fila(llamar("GET /api/admin/codes", d.admin)["items"], "code", codigos[1])
    llamar("PUT /api/admin/codes/{id}", d.admin, {"active": False}, id=otro["id"])


@seccion("Premios físicos")
def _():
    llamar("POST /api/admin/rewards", d.admin, {"userId": d.ana.id, "productId": d.agua, "quantity": 1,
                                                "note": "Concurso", "requestKey": clave_unica()})
    premio = llamar("GET /api/student/rewards", d.ana)[0]
    ver(premio["status"] == "AVAILABLE", "el premio debería poder retirarse")
    ver(fila(llamar("GET /api/admin/rewards", d.admin, consulta={"userId": d.ana.id}), "id", premio["id"]), "falta en el panel")
    psql(f"UPDATE user_rewards SET status = 'EXPIRED', expires_at = now() - interval '1 hour' WHERE id = '{premio['id']}'",
         sin_reglas=True)
    llamar("POST /api/admin/rewards/{id}/extend", d.admin, {"days": 10, "note": "Faltó stock"}, id=premio["id"], espera=204)


@seccion("Avatar y personaje")
def _():
    espacio = {"code": "PRUEBA_X", "name": "Espacio de prueba", "maxItems": 2, "sortOrder": 900, "active": True}
    llamar("POST /api/admin/avatar-slots", d.admin, espacio, espera=201)
    llamar("PUT /api/admin/avatar-slots/{code}", d.admin, espacio | {"active": False}, code="PRUEBA_X")
    llamar("GET /api/admin/avatar-slots", d.admin)
    fondo = llamar("POST /api/admin/products", d.admin,
                   {"name": "Fondo de prueba", "type": "AVATAR_ITEM", "price": 0, "avatarSlot": "BACKGROUND",
                    "avatarAssetKey": "prueba_" + d.tanda}, espera=201)["id"]
    prenda = fila(llamar("GET /api/student/avatar/wardrobe", d.ana), "productId", fondo)
    ver(prenda, "la prenda gratuita no llegó al armario")
    llamar("PUT /api/student/avatar/items/{productId}", d.ana, productId=fondo)
    capas = llamar("GET /api/student/avatar", d.ana)
    ver("prueba_" + d.tanda in str(capas), "no se puso el fondo")
    llamar("DELETE /api/student/avatar/items/{productId}", d.ana, productId=fondo)
    otro = fila(llamar("GET /api/student/character", d.ana), "current", False)
    llamar("PUT /api/student/character", d.ana, {"productId": otro["productId"], "priceTc": otro["priceTc"]})


@seccion("Concurso y rankings")
def _():
    candidatos = llamar("GET /api/student/avatar-contest/candidates", d.ana)["items"]
    ver(fila(candidatos, "userId", d.eva.id), "falta una candidata")
    llamar("POST /api/student/avatar-contest/votes", d.ana, {"userId": d.eva.id}, espera=204)
    ver(llamar("GET /api/student/avatar-contest", d.ana)["votesLeft"] == 0, "debería quedarse sin votos")
    llamar("GET /api/student/rankings/weekly", d.ana)
    ver(llamar("GET /api/student/rankings/games/{code}", d.ana, code=d.juego)["top"], "el ranking del juego está vacío")
    llamar("GET /api/student/rankings/podiums", d.ana)
    llamar("GET /api/student/rankings/podiums/avatar", d.ana)


@seccion("Pase AmaiCoin")
def _():
    una = llamar("POST /api/admin/pass-seasons", d.admin, {"name": "Temporada de prueba"}, espera=201)
    borrador = una["season"]["id"]
    llamar("PUT /api/admin/pass-seasons/{id}", d.admin, {"name": "Otro nombre"}, id=borrador)
    detalle = llamar("GET /api/admin/pass-seasons/{id}", d.admin, id=borrador)
    ver(len(detalle["levels"]) == 10, "el Pase debería tener 10 niveles")
    llamar("PUT /api/admin/pass-seasons/{id}/levels/{level}", d.admin, detalle["levels"][0]["data"], id=borrador, level=1)
    llamar("DELETE /api/admin/pass-seasons/{id}", d.admin, id=borrador, espera=204)
    primera = llamar("GET /api/admin/pass-seasons", d.admin)[0]["id"]
    llamar("GET /api/student/pass", d.ana, espera=204)
    llamar("PUT /api/admin/pass-seasons/{id}/schedule", d.admin, {"startsOn": str(d.hoy)}, id=primera)
    confirmar_admin()                                                            # y regalar el Pase
    ver(llamar("POST /api/admin/pass-seasons/gifts", d.admin, {"userId": d.eva.id, "note": "Concurso"})["granted"],
        "no se regaló el Pase")
    ver(llamar("GET /api/student/pass", d.eva)["premium"], "debería tener el Pase comprado")
    llamar("GET /api/admin/pass-seasons/{id}/progress", d.admin, id=primera)


@seccion("Pausa voluntaria")
def _():
    llamar("POST /api/student/pause", d.eva, {"days": 1})
    ver(llamar("GET /api/student/pause", d.eva)["pausedUntil"], "no quedó en pausa")
    llamar("DELETE /api/admin/users/{userId}/pause", d.admin, userId=d.eva.id, espera=204)
    ver(llamar("GET /api/student/pause", d.eva)["pausedUntil"] is None, "siguió en pausa")


@seccion("Parámetros y rentabilidad")
def _():
    confirmar_admin()
    clave = "monthly_avatar_top_n"
    actual = fila(llamar("GET /api/admin/settings", d.admin), "key", clave)["value"]
    llamar("PUT /api/admin/settings/{key}", d.admin, {"value": "4", "previousValue": actual}, key=clave)
    llamar("PUT /api/admin/settings/{key}", d.admin, {"value": "999", "previousValue": "4"}, key=clave, espera=400, codigo="AP016")
    llamar("GET /api/admin/profitability/monthly", d.admin)
    llamar("GET /api/admin/profitability/indicators", d.admin)
    llamar("GET /api/admin/profitability/guardrails", d.admin)
    simulado = llamar("POST /api/admin/profitability/simulation", d.admin,
                      {"salesUsd": 1000, "grossMarginPct": 40, "unusedCoinsPct": 20, "extraCoins": 10, "passMembers": 0,
                       "memberSalesPct": 0, "paidReferrals": 5})
    ver(simulado["grossMarginUsd"] == 400, "el margen simulado debería ser 400")


@seccion("Reportes y bitácora")
def _():
    ver(fila(llamar("GET /api/admin/reports/sales/orders", d.admin, consulta={"size": 100})["items"],
             "orderId", d.entregado["id"]), "falta el pedido entregado en el reporte")
    hallado = llamar("GET /api/admin/reports/sales/orders/by-code/{code}", d.admin, code=d.entregado["orderCode"])
    ver(hallado["orderId"] == d.entregado["id"], "el código no encontró el pedido")
    suyos = llamar("GET /api/admin/reports/sales/orders", d.admin, consulta={"customerId": d.ana.id})["items"]
    ver(suyos and all(p["customerName"] == "Ana Prueba" for p in suyos), "trae pedidos de otra persona")
    ver(len(llamar("GET /api/admin/reports/sales/orders/{id}/history", d.admin, id=d.entregado["id"])) == 2, "otra historia")
    ver(llamar("GET /api/admin/reports/sales/revenue", d.admin), "el reporte de ingresos está vacío")
    ver(llamar("GET /api/admin/reports/sales/products", d.admin), "el reporte de productos está vacío")
    ver(llamar("GET /api/admin/reports/money/flow", d.admin), "el flujo de dinero está vacío")
    llamar("GET /api/admin/reports/money/liability", d.admin)
    ver(llamar("GET /api/admin/reports/money/mismatches", d.admin) == [], "la base encontró descuadres")
    ver(llamar("GET /api/admin/audit", d.admin)["items"], "la bitácora está vacía")
    llamar("GET /api/admin/security", d.admin)


@seccion("Eliminar los datos de una cuenta")
def _():
    confirmar_admin()
    llamar("GET /api/admin/privacy/{userId}", d.admin, userId=d.caro.id)
    llamar("POST /api/admin/privacy/{userId}/anonymize", d.admin, {"email": "otra@example.com"}, userId=d.caro.id,
           espera=409, codigo="EMAIL_MISMATCH")
    llamar("POST /api/admin/privacy/{userId}/anonymize", d.admin, {"email": d.caro.correo}, userId=d.caro.id, espera=204)
    ver(d.caro.correo not in psql(f"SELECT email FROM users WHERE id = '{d.caro.id}'"), "el correo sigue guardado")
    llamar("POST /api/auth/login", datos={"email": d.caro.correo, "password": CLAVE}, espera=401)


@seccion("Unir Google a una cuenta con contraseña")
def _():
    # Para no pedirte otra cuenta de Google, el administrador de esta base suelta la suya.
    psql(f"UPDATE users SET email = 'admin.anterior@example.com', google_sub = NULL WHERE id = '{d.admin.id}'", sin_reglas=True)
    llamar("POST /api/auth/register", datos={"email": d.correo_google, "fullName": "Cuenta Unida"}, espera=202)
    d.correos += 1
    cuenta = psql(f"SELECT id FROM users WHERE email = lower('{d.correo_google}')")
    llamar("POST /api/auth/verify-email", datos={"token": enlace(cuenta, "EMAIL_VERIFY"), "password": CLAVE}, espera=204)
    sesion = entrar(d.correo_google, CLAVE)
    ver(llamar("PUT /api/account/google", sesion, {"idToken": d.google, "password": CLAVE})["googleLinked"], "no se unió")
    ver(llamar("POST /api/auth/google", datos={"idToken": d.google}).id == sesion.id, "Google entró a otra cuenta")


@seccion("Quién no debe pasar")
def _():
    """Cada ruta protegida, sin sesión, con un JWT falso y con el rol equivocado."""
    global comprobaciones
    malos = []

    def probar(ruta, quien, esperado, jwt):
        global comprobaciones
        comprobaciones += 1
        metodo, patron = ruta.split(" ", 1)
        destino = re.sub(r"\{(\w+)\}", lambda m: "1" if m[1] == "level" else str(uuid.uuid4()), patron)
        estado, _, _ = pedir_http(metodo, destino, {"Authorization": "Bearer " + jwt} if jwt else {})
        if estado != esperado:
            malos.append(f"{ruta} {quien}: esperaba {esperado} y respondió {estado}")

    for ruta in RUTAS:
        grupo = ruta.split("/")[2]
        if grupo in ("public", "auth", "guest"):
            continue
        probar(ruta, "sin sesión", 401, None)
        probar(ruta, "con un JWT falso", 401, "a.b.c")
        if grupo in ("admin", "vendor"):
            probar(ruta, "como estudiante", 403, d.eva.jwt)
        if grupo in ("admin", "student"):
            probar(ruta, "como vendedora", 403, d.vera.jwt)
        if grupo == "student":
            probar(ruta, "como administrador", 403, d.admin.jwt)
    if malos:
        falla("\n      ".join(malos))


@seccion("Correos (Brevo)")
def _():
    for _ in range(30):
        registro = REGISTRO.read_text(encoding="utf-8", errors="replace")
        enviados, perdidos = registro.count("Correo enviado: "), re.findall(r"No se envió el correo.*", registro)
        if enviados >= d.correos or perdidos:
            break
        time.sleep(1)
    ver(not perdidos, perdidos[0] if perdidos else "")
    ver(enviados == d.correos, f"Brevo aceptó {enviados} correos de {d.correos}")


@seccion("Errores inesperados")
def _():
    registro = REGISTRO.read_text(encoding="utf-8", errors="replace")
    ver("Error inesperado" not in registro, f"hay un error 500 en {REGISTRO}")


# ---------------------------------------------------------------- preparación

PAGINA = """<!doctype html><html lang="es"><meta charset="utf-8"><title>AmaiCoin · Prueba de la API</title>
<style>:root{color-scheme:light dark}body{font:17px/1.5 system-ui,sans-serif;max-width:34rem;margin:4rem auto;padding:0 1rem}</style>
<h1>Prueba de la API</h1>
<p id="texto">Ingresa con <b>__CORREO__</b>, la cuenta del administrador. Es lo único que tienes que hacer.</p>
<div id="google"></div>
<script>
async function listo(r) {
  await fetch('/ingreso', { method: 'POST', body: r.credential });
  document.getElementById('google').remove();
  document.getElementById('texto').textContent = 'Listo. Vuelve a la terminal: ahí se ve el avance.';
}
function mostrar() {
  google.accounts.id.initialize({ client_id: __CLIENTE__, callback: listo });
  google.accounts.id.renderButton(document.getElementById('google'), { theme: 'outline', size: 'large', locale: 'es' });
}
</script>
<script src="https://accounts.google.com/gsi/client?hl=es" async onload="mostrar()"></script></html>"""


def salir(texto):
    sys.exit("\n" + texto)


def ejecutar(*orden, **opciones):
    return subprocess.run(orden, capture_output=True, text=True, **opciones)


def leer_env():
    if not Path(".env").is_file() or not Path("mvnw").is_file():
        salir("Ejecuta esto en la carpeta del backend, donde está el .env:\n  cd ~/Documentos/amaicoin-backend")
    datos = {}
    for linea in Path(".env").read_text(encoding="utf-8").splitlines():
        partes = re.match(r"\s*(?:export\s+)?(\w+)=(.*)$", linea)
        if partes:
            valor = partes[2].strip()
            if len(valor) > 1 and valor[0] == valor[-1] and valor[0] in "\"'":
                valor = valor[1:-1]
            datos[partes[1]] = valor
    faltan = [c for c in ("GOOGLE_CLIENT_ID", "ADMIN_EMAIL", "BREVO_API_KEY", "MAIL_FROM", "CLOUDINARY_URL") if not datos.get(c)]
    if faltan:
        salir("Falta completar en el .env: " + ", ".join(faltan))
    if not re.fullmatch(r"cloudinary://[\w-]+:[\w-]+@[\w-]+", datos["CLOUDINARY_URL"]):
        salir("CLOUDINARY_URL debe ser cloudinary://API_KEY:API_SECRET@CLOUD_NAME, sin < >")
    return datos


def ocupado(puerto):
    with socket.socket() as s:
        s.settimeout(1)
        return s.connect_ex(("127.0.0.1", puerto)) == 0


def preparar_base():
    if not shutil.which("docker"):
        salir("No encuentro Docker.")
    estado = ejecutar("docker", "inspect", "-f", "{{.State.Running}}", CONTENEDOR)
    if estado.returncode:
        salir(f"No existe el contenedor {CONTENEDOR}: es el que creamos para tu base local.")
    if estado.stdout.strip() != "true":
        ejecutar("docker", "start", CONTENEDOR)
    for _ in range(40):
        if ejecutar("docker", "exec", CONTENEDOR, "pg_isready", "-h", "127.0.0.1", "-U", "postgres").returncode == 0:
            break
        time.sleep(1)
    else:
        salir("La base no terminó de encender.")
    psql(f"DROP DATABASE IF EXISTS {BASE} WITH (FORCE);", "postgres")
    psql(f"CREATE DATABASE {BASE};", "postgres")


def compilar():
    """Usa el .jar que dejó «./mvnw clean verify»; si el código es más nuevo, lo arma otra vez."""
    armados = [j for j in Path("target").glob("amaicoin-backend-*.jar")]
    fuentes = [Path("pom.xml")] + [f for f in Path("src/main").rglob("*") if f.is_file()]
    if armados and armados[0].stat().st_mtime > max(f.stat().st_mtime for f in fuentes):
        return armados[0]
    print("  Armando el backend (solo la primera vez o si cambió el código)...")
    hecho = ejecutar("./mvnw", "-q", "-DskipTests", "package")
    if hecho.returncode:
        salir("No compiló:\n" + (hecho.stdout + hecho.stderr)[-1500:])
    return next(Path("target").glob("amaicoin-backend-*.jar"))


def encender(env, jar):
    propio = os.environ | env | {
        "SPRING_PROFILES_ACTIVE": "dev", "SERVER_PORT": str(PUERTO_API), "DB_NAME": BASE, "MAIL_ENABLED": "true",
        "JWT_TTL": "2h", "SCHEDULER_ENABLED": "false", "PUBLIC_CACHE_TTL": f"{MEMORIA}s",
        # Todo sale de una sola IP y de pocas cuentas: los límites los prueba «./mvnw verify».
        "RATE_LIMIT_LOGINS": "100000", "RATE_LIMIT_LINKS": "100000", "RATE_LIMIT_GUEST_ORDERS": "100000",
        "RATE_LIMIT_PUBLIC": "100000", "RATE_LIMIT_REQUESTS": "100000", "RATE_LIMIT_CODES": "100000", "RATE_LIMIT_RECEIPTS": "100000"}
    java = Path(os.environ["JAVA_HOME"], "bin", "java") if os.environ.get("JAVA_HOME") else "java"
    REGISTRO.parent.mkdir(exist_ok=True)
    proceso = subprocess.Popen([str(java), "-jar", str(jar)], env=propio, stdout=REGISTRO.open("w", encoding="utf-8"),
                               stderr=subprocess.STDOUT, start_new_session=True)
    for _ in range(180):
        if proceso.poll() is not None:
            break
        try:
            conexion = http.client.HTTPConnection("localhost", PUERTO_API, timeout=3)
            conexion.request("GET", "/actuator/health")
            if conexion.getresponse().status == 200:
                return proceso
        except OSError:
            pass
        time.sleep(1)
    if proceso.poll() is None:
        proceso.terminate()
    lineas = [l for l in REGISTRO.read_text(encoding="utf-8", errors="replace").splitlines() if l.strip()]
    salir("El backend no encendió. Lo último que dijo:\n" + "\n".join(lineas[-15:]))


def pedir_google(cliente, correo):
    """Google solo entrega la identidad a una página abierta en http://localhost:5173."""
    recibido = threading.Event()
    pagina = PAGINA.replace("__CORREO__", correo).replace("__CLIENTE__", json.dumps(cliente)).encode()

    class Pagina(BaseHTTPRequestHandler):
        def responder(self, contenido=b""):
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(contenido)))
            self.send_header("Referrer-Policy", "no-referrer-when-downgrade")
            self.send_header("Cross-Origin-Opener-Policy", "same-origin-allow-popups")
            self.end_headers()
            self.wfile.write(contenido)

        def do_GET(self):
            self.responder(pagina)

        def do_POST(self):
            d.google = self.rfile.read(int(self.headers["Content-Length"])).decode()
            self.responder()
            recibido.set()

        def log_message(self, *_):
            pass

    servidor = ThreadingHTTPServer(("127.0.0.1", PUERTO_PAGINA), Pagina)
    threading.Thread(target=servidor.serve_forever, daemon=True).start()
    print(f"\n→ Abre http://localhost:{PUERTO_PAGINA} e ingresa con {correo}")
    webbrowser.open(f"http://localhost:{PUERTO_PAGINA}")
    if not recibido.wait(600):
        salir("Pasaron 10 minutos sin el ingreso con Google. Vuelve a ejecutarlo cuando puedas.")
    time.sleep(0.5)
    servidor.shutdown()
    servidor.server_close()
    datos = d.google.split(".")[1]
    d.correo_google = json.loads(base64.urlsafe_b64decode(datos + "=" * (-len(datos) % 4)))["email"]


def limpiar_cloudinary(url):
    """Borra de Cloudinary solo las imágenes que subió esta prueba."""
    clave, secreto, nube = re.fullmatch(r"cloudinary://([\w-]+):([\w-]+)@([\w-]+)", url).groups()
    try:
        capturas = psql("SELECT receipt_image_url FROM orders WHERE receipt_image_url IS NOT NULL").splitlines()
    except RuntimeError:
        capturas = []
    borradas = 0
    for direccion in d.subidas + capturas:
        partes = re.fullmatch(r"https://res\.cloudinary\.com/[^/]+/image/(upload|authenticated)/v\d+/(.+)\.\w+", direccion)
        if not partes:
            continue
        campos = {"invalidate": "true", "public_id": partes[2], "timestamp": str(int(time.time())), "type": partes[1]}
        firma = "&".join(f"{c}={v}" for c, v in sorted(campos.items())) + secreto
        campos |= {"api_key": clave, "signature": hashlib.sha1(firma.encode()).hexdigest()}
        try:
            with urllib.request.urlopen(f"https://api.cloudinary.com/v1_1/{nube}/image/destroy",
                                        urllib.parse.urlencode(campos).encode(), timeout=30) as respuesta:
                borradas += json.load(respuesta).get("result") == "ok"
        except (OSError, ValueError):
            pass
    print(f"  Imágenes de prueba borradas de Cloudinary: {borradas} de {len(d.subidas) + len(capturas)}")


def recorrer():
    global seccion_actual
    for nombre, prueba in SECCIONES:
        seccion_actual = nombre
        antes = len(fallas)
        try:
            prueba()
        except Falla:
            pass
        except AttributeError as error:
            fallas.append((nombre, f"no se pudo probar: depende de un paso anterior que falló ({error})"))
        except Exception as error:                      # una respuesta con otra forma, por ejemplo
            linea = traceback.extract_tb(error.__traceback__)[-1]
            fallas.append((nombre, f"{type(error).__name__}: {error} (línea {linea.lineno})"))
        print(f"  {'✔' if len(fallas) == antes else '✖'} {nombre}")
        for _, texto in fallas[antes:]:
            print(f"      {texto}")
        if nombre == "Ingreso con Google" and len(fallas) > antes:
            break                                       # sin administrador no se puede seguir


def informar():
    pendientes = [r for r in RUTAS if r not in bien]
    lineas = [f"Rutas que respondieron como debían: {len(bien)} de {len(RUTAS)}",
              f"Comprobaciones: {comprobaciones}", f"Fallas: {len(fallas)}"]
    detalle = [f"[{s}] {t}" for s, t in fallas] + [f"sin probar: {r}" for r in pendientes]
    print("\n" + "\n".join(lineas))
    if pendientes:
        print("Rutas sin probar:\n  " + "\n  ".join(pendientes[:10] + (["…"] if len(pendientes) > 10 else [])))
    INFORME.write_text("\n".join(lineas + [""] + detalle + [""] + [f"{e}  {r}" for r, e in sorted(bien.items())]) + "\n",
                       encoding="utf-8")
    print(f"\nInforme: {INFORME}   Registro del backend: {REGISTRO}")
    print("TODO BIEN" if not fallas and not pendientes else "Hay algo por revisar: el detalle está en el informe.")


def principal():
    env = leer_env()
    for puerto, quien in ((PUERTO_PAGINA, "probar_servicios.py"), (PUERTO_API, "otra prueba")):
        if ocupado(puerto):
            salir(f"El puerto {puerto} está ocupado, quizá por {quien}. Ciérralo con Ctrl+C y repite.")
    d.tanda = "".join(secrets.choice("abcdefghjkmnpqrstuvwxyz") for _ in range(5))
    d.correo_admin = env["ADMIN_EMAIL"]
    print("Preparando:")
    jar = compilar()
    preparar_base()
    print("  Base aparte lista. Encendiendo el backend...")
    proceso = encender(env, jar)
    try:
        pedir_google(env["GOOGLE_CLIENT_ID"], d.correo_admin)
        print("\nProbando:")
        recorrer()
        print("\nLimpiando:")
        limpiar_cloudinary(env["CLOUDINARY_URL"])
    finally:
        os.killpg(proceso.pid, signal.SIGTERM)
        try:
            proceso.wait(30)
        except subprocess.TimeoutExpired:
            proceso.kill()
        if "--conservar" not in sys.argv:
            psql(f"DROP DATABASE IF EXISTS {BASE} WITH (FORCE);", "postgres")
    informar()
    sys.exit(1 if fallas or len(bien) < len(RUTAS) else 0)


if __name__ == "__main__":
    try:
        principal()
    except KeyboardInterrupt:
        print("\nCancelado.")
