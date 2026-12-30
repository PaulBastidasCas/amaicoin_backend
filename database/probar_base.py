#!/usr/bin/env python3
"""Prueba las reglas de la base sin pasar por Java: instala las migraciones en una base nueva y la ataca.

    pip install "psycopg[binary]"
    python3 database/probar_base.py                      enciende un PostgreSQL en Docker y lo borra al terminar
    python3 database/probar_base.py --url postgresql://postgres:clave@localhost:5432/postgres
    python3 database/probar_base.py --solo stock         solo las secciones que tengan ese texto
    python3 database/probar_base.py --version 17         otra versión de PostgreSQL en Docker (15 o superior)

Con --url hace falta un superusuario. Crea y borra la base amaicoin_suite, y los roles del backend que falten; a los que ya
existen no les cambia la contraseña. Nunca toca otra base.

Hace lo mismo que Flyway y con un propietario que no es superusuario. Después actúa con los dos usuarios del backend, así
que valen los permisos, RLS y los límites de tiempo de producción. Los CP-NN son los casos de prueba del SRS.
Termina con código 1 si algo falla.
"""
import argparse
import hashlib
import json
import random
import re
import secrets
import shutil
import subprocess
import sys
import tempfile
import threading
import time
import traceback
import uuid
from contextlib import contextmanager
from datetime import date, timedelta
from pathlib import Path

try:
    import psycopg
    from psycopg import sql as SQL
except ImportError:
    sys.exit('Falta psycopg:  pip install "psycopg[binary]"')

MIGRACIONES = Path(__file__).resolve().parent.parent / "src/main/resources/db/migration"
BASE, DUENO = "amaicoin_suite", "amaicoin_suite_dueno"
COMUN, PANEL = "amaicoin_backend", "amaicoin_backend_admin"
CORREO_ADMIN = "admin.prueba@gmail.com"
SECCIONES, FALLAS = [], []
aprobadas = 0
url = None


# ------------------------------------------------------------------------------------------------ herramientas

def seccion(nombre):
    def anotar(prueba):
        SECCIONES.append((nombre, prueba))
        return prueba
    return anotar


def ver(bien, texto):
    """Una comprobación. Si falla, la sección sigue."""
    global aprobadas
    if bien:
        aprobadas += 1
    else:
        FALLAS.append((actual, texto))


def igual(obtenido, esperado, texto):
    ver(obtenido == esperado, f"{texto}: esperaba {esperado!r} y salió {obtenido!r}")


def rechaza(codigo, hacer, texto):
    """La base debe responder con ese SQLSTATE, o con uno de ellos."""
    codigos = (codigo,) if isinstance(codigo, str) else codigo
    try:
        hacer()
    except psycopg.Error as error:
        ver(error.sqlstate in codigos, f"{texto}: esperaba {codigo} y respondió {error.sqlstate} {str(error).splitlines()[0]}")
        return str(error)
    ver(False, f"{texto}: esperaba {codigo} y se aceptó")
    return ""


def conectar(rol=None, base=BASE):
    con = psycopg.connect(psycopg.conninfo.make_conninfo(url, dbname=base), autocommit=True, prepare_threshold=None)
    if rol:
        con.execute(SQL.SQL("SET SESSION AUTHORIZATION {}").format(SQL.Identifier(rol)))
        for opcion in (con.execute("SELECT unnest(rolconfig) FROM pg_roles WHERE rolname = current_user").fetchall()
                       if rol in (COMUN, PANEL) else []):
            nombre, valor = opcion[0].split("=", 1)          # las que PostgreSQL aplica al ingresar
            con.execute("SELECT set_config(%s, %s, false)", (nombre, valor))
    return con


class Quien:
    """Alguien que usa la aplicación: por qué canal entra, con qué identidad y desde qué sesión."""

    def __init__(self, usuario=None, canal=COMUN, sesion=None):
        self.id, self.canal, self.sesion = usuario, canal, sesion

    def filas(self, consulta, *valores, con=None):
        con = con or conexion(self.canal)
        con.execute("SELECT set_config('app.user_id', %s, false), set_config('app.session_id', %s, false)",
                    (str(self.id or ""), str(self.sesion or "")))
        cursor = con.execute(consulta, valores)
        return cursor.fetchall() if cursor.description else []

    def fila(self, consulta, *valores, con=None):
        filas = self.filas(consulta, *valores, con=con)
        return filas[0] if filas else None

    def uno(self, consulta, *valores, con=None):
        fila = self.fila(consulta, *valores, con=con)
        return fila[0] if fila else None


_conexiones = {}


def conexion(rol):
    if rol not in _conexiones or _conexiones[rol].closed:
        _conexiones[rol] = conectar(rol)
    return _conexiones[rol]


def a_la_vez(cuantos, hacer):
    """Ejecuta hacer(i, conexión) en hilos que arrancan juntos. Devuelve cada resultado o el SQLSTATE con que falló."""
    salida, listos = [None] * cuantos, threading.Barrier(cuantos)

    def hilo(i):
        try:
            with conectar(COMUN) as comun, conectar(PANEL) as panel:
                listos.wait(30)
                salida[i] = hacer(i, {COMUN: comun, PANEL: panel})
        except psycopg.Error as error:
            salida[i] = error.sqlstate or type(error).__name__
        except Exception as error:                               # un fallo de la prueba, no de la base
            salida[i] = f"{type(error).__name__}: {error}"

    hilos = [threading.Thread(target=hilo, args=(i,)) for i in range(cuantos)]
    [h.start() for h in hilos]
    [h.join(60) for h in hilos]
    return salida


def dueno(consulta, *valores):
    cursor = conexion(DUENO).execute(consulta, valores)
    return cursor.fetchone()[0] if cursor.description else None


def sin_reglas(consulta, *valores):
    """Un cambio sin triggers, para simular que pasó el tiempo."""
    con = conexion(None)
    con.execute("SET session_replication_role = replica")
    try:
        return con.execute(consulta, valores).rowcount
    finally:
        con.execute("SET session_replication_role = origin")


# ------------------------------------------------------------------------------------------------ datos de prueba

class Tienda:
    """Una escuela con un carrito que atiende hoy a cualquier hora, y un producto a 1,00."""

    def __init__(self, stock=50, precio="1.00", dias=0):
        admin = Quien(ADMIN.id, PANEL)
        self.escuela = admin.uno("INSERT INTO locations (name) VALUES ('Escuela') RETURNING id")
        self.carrito = admin.uno("INSERT INTO carts (name) VALUES ('Carrito') RETURNING id")
        self.dia = HOY + timedelta(days=dias)
        self.turno = self.franja(self.dia)
        self.producto = self.nuevo_producto(stock, precio)

    def franja(self, dia, carrito=None, inicio="00:00", fin="23:59:59"):
        return ADMIN.uno("INSERT INTO schedules (cart_id, location_id, slot_name, day_of_week, start_time, end_time)"
                         " VALUES (%s, %s, 'Entrada', %s, %s, %s) RETURNING id",
                         carrito or self.carrito, self.escuela, dia.isoweekday(), inicio, fin)

    def nuevo_producto(self, stock, precio="1.00", nombre="Agua"):
        producto = ADMIN.uno("INSERT INTO products (name, price, unit_cost, type) VALUES (%s, %s, 0.40, 'PHYSICAL') RETURNING id",
                             nombre, precio)
        ADMIN.uno("INSERT INTO cart_inventory (cart_id, product_id, min_stock) VALUES (%s, %s, 0) RETURNING id",
                  self.carrito, producto)
        if stock:
            ADMIN.uno("SELECT fn_inventory_adjust(%s, %s, %s, 'RESTOCK', 'Prueba')", self.carrito, producto, stock)
        return producto

    def stock(self, producto=None):
        return dueno("SELECT stock FROM cart_inventory WHERE cart_id = %s AND product_id = %s",
                     self.carrito, producto or self.producto)

    def caja(self):
        return ADMIN.uno("SELECT id FROM fn_open_cash_session(%s, 0)", self.turno)


def conteo(caja, **distinto):
    """Lo que un vendedor honrado escribe al cerrar: cada producto con las unidades que hay. Con {id del producto: unidades}, otra cosa."""
    unidades = {str(p): n for p, n in conexion(DUENO).execute(
        "SELECT f.product_id, f.units FROM cash_sessions c CROSS JOIN LATERAL fn_cart_physical_units(c.cart_id) f WHERE c.id = %s", (caja,)).fetchall()}
    return json.dumps([{"product_id": p, "units": n} for p, n in (unidades | distinto).items()])


def cerrar(caja, contado, nota=None, quien=None, con=None, productos=None):
    return (quien or ADMIN).uno("SELECT id FROM fn_close_cash_session(%s, %s, %s::jsonb, %s)", caja, contado, productos or conteo(caja), nota, con=con)


def estudiante(correo=None, nombre="Ana Prueba", casilla=True, monedas=None):
    unico = uuid.uuid4().hex
    nuevo = Quien(PUERTA.uno("SELECT user_id FROM fn_auth_google_login(%s, %s, TRUE, %s)", unico,
                             correo or f"{unico}@gmail.com", nombre))
    if casilla:
        nuevo.uno("SELECT fn_accept_legal_document(%s, 'DECLARACION_EDAD')", nuevo.id)
    if monedas is not None:
        nuevo.uno("SELECT fn_accept_legal_document(%s, 'REGLAMENTO_MONEDAS')", nuevo.id)
        ADMIN.uno("SELECT fn_coin_admin_adjust(%s, %s::numeric, 'Prueba', 'ADMIN_GRANT')", nuevo.id, monedas)
    return nuevo


def vendedor(carrito):
    nuevo = estudiante(nombre="Vende Prueba", casilla=False)
    ADMIN.uno("SELECT id FROM fn_admin_set_user_role(%s, 'VENDOR')", nuevo.id)
    ADMIN.uno("INSERT INTO cart_staff (cart_id, user_id) VALUES (%s, %s) RETURNING id", carrito, nuevo.id)
    return nuevo


def linea(producto, cantidad=1, precio="1.00", moneda=False):
    return {"product_id": str(producto), "quantity": cantidad, "unit_coins" if moneda else "unit_price": float(precio)}


def pedir(quien, tienda, pago="CASH", cantidad=1, clave=None, lineas=None, dia=None, turno=None, con=None, columna="id"):
    captura = (f"https://img.invalid/{uuid.uuid4()}", hashlib.sha256(secrets.token_bytes(16)).hexdigest()) \
        if pago == "DEUNA" else (None, None)
    if lineas is None:
        lineas = [linea(tienda.producto, cantidad)] if pago != "STORE_COIN" else [linea(tienda.producto, cantidad, "0.909091", True)]
    return quien.uno(f"SELECT {columna} FROM fn_create_order(%s::payment_method_enum, %s::jsonb, %s, %s, %s, %s, %s)", pago,
                     json.dumps(lineas), clave or uuid.uuid4().hex, turno or tienda.turno, dia or tienda.dia, *captura, con=con)


def entregar(tienda, pedido, quien=None):
    """Un vendedor necesita el código del cliente; el administrador, no."""
    return (quien or ADMIN).uno("SELECT status::text FROM fn_dispatch_order(%s, %s)", pedido, quien and codigo_de(pedido))


def con_compra(tienda, **datos):
    """Un estudiante que ya retiró una compra pagada con dinero: deja de ser una cuenta nueva y puede jugar."""
    alguien = estudiante(**datos)
    pedido = pedir(alguien, tienda)
    if not dueno("SELECT count(*) FROM cash_sessions WHERE schedule_id = %s", tienda.turno):
        tienda.caja()
    entregar(tienda, pedido)
    return alguien


def estado(pedido):
    return dueno("SELECT status::text FROM orders WHERE id = %s", pedido)


def saldo(quien):
    return float(dueno("SELECT balance FROM coin_balances WHERE user_id = %s", quien.id))


def parametro(clave, valor):
    """Cambia un parámetro como el administrador y devuelve el que tenía."""
    antes = dueno("SELECT value FROM app_settings WHERE key = %s", clave)
    ADMIN.filas("UPDATE app_settings SET value = %s WHERE key = %s", str(valor), clave)
    return antes


@contextmanager
def con_parametros(**valores):
    """Cambia esos parámetros mientras dura el bloque. Con el propietario, porque alguno está bloqueado."""
    poner = lambda clave, valor: dueno("UPDATE app_settings SET value = %s WHERE key = %s RETURNING key", str(valor), clave)
    antes = {clave: dueno("SELECT value FROM app_settings WHERE key = %s", clave) for clave in valores}
    try:
        for clave, valor in valores.items():
            poner(clave, valor)
        yield
    finally:
        for clave, valor in antes.items():
            poner(clave, valor)


def con_anticipacion(dias=7):
    """Solo se pide para el mismo día (CP-213). Varios casos necesitan un turno que todavía no empieza, a cualquier hora que se corran."""
    return con_parametros(max_preorder_days=dias)


# ------------------------------------------------------------------------------------------------ instalación y permisos

@seccion("Instalación y permisos (CP-30, CP-81, CP-94)")
def _():
    aplicar(sorted(MIGRACIONES.glob("R__*.sql"))[0])                      # Flyway la repite en cada cambio
    ver(True, "la seguridad se aplica dos veces")
    igual(dueno("SELECT rolsuper FROM pg_roles WHERE rolname = %s", DUENO), False, "el propietario no es superusuario")
    igual(dueno("SELECT count(*) FROM pg_class c WHERE relnamespace = 'public'::regnamespace AND relkind = 'r' AND NOT relrowsecurity"),
          0, "tablas sin RLS")
    propias = ("FROM pg_proc p WHERE pronamespace = 'public'::regnamespace AND NOT EXISTS (SELECT 1 FROM pg_depend d"
               " WHERE d.objid = p.oid AND d.deptype IN ('e', 'i'))")
    igual(dueno(f"SELECT string_agg(proname, ', ') {propias} AND prosqlbody IS NULL AND proconfig IS NULL"), None,
          "funciones sin search_path fijo")
    igual(dueno(f"SELECT string_agg(proname, ', ') {propias} AND EXISTS (SELECT 1 FROM aclexplode(proacl) a WHERE a.grantee = 0)"),
          None, "funciones que puede ejecutar cualquiera")
    internas = ["fn_coin_post", "fn_award_store_coin", "fn_store_coin_spend", "fn_wallet_apply", "fn_grant_reward",
                "fn_auth_issue_token", "fn_auth_consume_token", "fn_auth_store_password", "fn_sessions_revoke_user",
                "fn_audit_security", "fn_unpaid_limits", "fn_find_account", "fn_email_key", "fn_registration_emails_left",
                "fn_graces_left"]
    for rol in (COMUN, PANEL):
        igual(dueno(f"SELECT string_agg(proname, ', ') {propias} AND proname = ANY (%s) AND has_function_privilege(%s, oid, 'EXECUTE')",
                    internas, rol), None, f"internas que ejecuta {rol}")
    igual(dueno(f"SELECT string_agg(proname, ', ') {propias} AND proname ~ '^(fn_auth_|fn_admin_|fn_session_|fn_purge_|sp_)'"
                " AND has_function_privilege(%s, oid, 'EXECUTE')", COMUN), None, "privilegiadas en el canal común")
    tablas = "SELECT string_agg(relname, ', ') FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind = 'r' AND "
    libros = ["orders", "order_items", "coin_ledger", "coin_balances", "wallet_ledger", "user_rewards", "user_credentials",
              "auth_tokens", "audit_log", "inventory_movements", "game_sessions", "roulette_spins", "cash_sessions"]
    for rol in (COMUN, PANEL):
        igual(dueno(tablas + "relname = ANY (%s) AND (has_table_privilege(%s, oid, 'INSERT') OR has_table_privilege(%s, oid, 'DELETE')"
                    " OR has_any_column_privilege(%s, oid, 'UPDATE'))", libros, rol, rol, rol), None, f"libros que escribe {rol}")
    igual(dueno(tablas + "has_table_privilege(%s, oid, 'TRUNCATE')", PANEL), None, "tablas que se pueden vaciar")
    for tabla in ("coin_ledger", "audit_log", "orders", "users"):
        rechaza("AP002", lambda: dueno(f"TRUNCATE {tabla} CASCADE"), f"el propietario vacía {tabla}")
    for rol in ("anon", "authenticated", "service_role"):
        con = conectar(rol)
        rechaza("42501", lambda: con.execute("SELECT 1 FROM users"), f"{rol} lee cuentas")
        rechaza("42501", lambda: con.execute("SELECT fn_local_today()"), f"{rol} ejecuta una función")
        con.close()
    for rol in (COMUN, PANEL):
        opciones = dueno("SELECT array_to_string(rolconfig, ' ') FROM pg_roles WHERE rolname = %s", rol)
        ver(all(o in opciones for o in ("statement_timeout=5s", "lock_timeout=2s", "idle_in_transaction_session_timeout=30s", "jit=off")),
            f"límites de {rol}: {opciones}")


@seccion("Cada quien ve y cambia solo lo suyo (CP-03, CP-54, CP-72)")
def _():
    tienda = Tienda(20)
    ana, eva = estudiante(monedas=3), estudiante(monedas=2)
    pedido = pedir(ana, tienda)
    for tabla in ("orders", "coin_ledger", "coin_balances", "user_game_stats", "user_consents", "wallet_ledger"):
        igual(eva.uno(f"SELECT count(*) FROM {tabla} WHERE user_id = %s", ana.id), 0, f"Eva lee {tabla} de Ana")
    ver(ana.uno("SELECT count(*) FROM orders WHERE user_id = %s", ana.id) == 1, "Ana ve su pedido")
    igual(eva.uno("SELECT count(*) FROM users WHERE id <> %s", eva.id), 0, "cuentas ajenas que ve Eva")
    igual(Quien().uno("SELECT count(*) FROM users"), 0, "cuentas que ve quien no ingresó")
    for texto, consulta in (
            ("se acredita monedas", "UPDATE coin_balances SET balance = 100"),
            ("escribe en el libro", "INSERT INTO coin_ledger (user_id, amount, reason) VALUES (gen_random_uuid(), 5, 'ADMIN_GRANT')"),
            ("se da un rol", "UPDATE users SET role = 'ADMIN'"),
            ("cambia un pedido", "UPDATE orders SET status = 'DELIVERED'"),
            ("cambia un precio", "UPDATE products SET price = 0"),
            ("cambia un parámetro", "UPDATE app_settings SET value = '100' WHERE key = 'cashback_pct'"),
            ("lee las contraseñas", "SELECT password_hash FROM user_credentials"),
            ("lee los enlaces", "SELECT token_hash FROM auth_tokens"),
            ("cambia su buzón", "UPDATE users SET email_key = NULL")):
        rechaza("42501", lambda: eva.filas(consulta), f"un estudiante {texto}")
    rechaza(("AP010", "42501"), lambda: eva.uno("SELECT fn_validate_deuna_payment(%s, 'TX1')", pedido), "un estudiante valida un pago")
    rechaza("AP010", lambda: eva.uno("SELECT fn_cancel_order(%s)", pedido), "un estudiante anula un pedido ajeno")
    rechaza("AP010", lambda: eva.uno("SELECT fn_dispatch_order(%s)", pedido), "un estudiante entrega")
    # Un administrador por el canal común no es nadie, aunque la petición diga su id.
    colado = Quien(ADMIN.id, COMUN)
    igual(colado.uno("SELECT fn_app_is_admin()"), False, "el ADMIN en el canal común")
    rechaza(("AP010", "42501"), lambda: colado.uno("SELECT fn_coin_admin_adjust(%s, 5, 'x')", eva.id), "ajuste por el canal común")
    ajena = Quien(eva.id, PANEL)
    rechaza("AP010", lambda: ajena.uno("SELECT fn_coin_admin_adjust(%s, 5, 'x')", eva.id), "un estudiante en el canal del panel")
    rechaza(("AP005", "42501"), lambda: eva.filas("INSERT INTO avatar_votes (voter_id, target_user_id) VALUES (%s, %s)", ana.id, eva.id),
            "votar a nombre de otro")


# ------------------------------------------------------------------------------------------------ cuentas

def registrar(correo, nombre="Ana Prueba"):
    return PUERTA.fila("SELECT user_id, verify_token FROM fn_auth_register_local(%s, %s)", correo, nombre)


def confirmar(token):
    return PUERTA.uno("SELECT fn_auth_verify_email(%s, %s)", token, HASH)


def unico(dominio="gmail.com"):
    return "u" + uuid.uuid4().hex[:16] + "@" + dominio


@seccion("Registro, enlaces y contraseña (CP-01, CP-65 a CP-69, CP-83)")
def _():
    ana = estudiante()
    igual(dueno("SELECT count(*) FROM user_avatar_equipped WHERE user_id = %s AND slot = 'CHARACTER'", ana.id), 1, "personaje inicial")
    correo = unico("ejemplo.com")
    cuenta, token = registrar(correo)
    igual(PUERTA.uno("SELECT status FROM fn_auth_password_login_material(%s)", correo), "NO_PASSWORD", "antes de abrir el enlace")
    igual(dueno("SELECT token_hash FROM auth_tokens WHERE user_id = %s", cuenta), hashlib.sha256(token.encode()).hexdigest(),
          "el enlace se guarda como hash")
    rechaza("23514", lambda: PUERTA.uno("SELECT fn_auth_verify_email(%s, 'sin-prefijo')", token), "contraseña sin cifrar")
    _, otro = registrar(correo)
    rechaza("AP020", lambda: confirmar(token), "el enlace reemplazado")
    confirmar(otro)
    rechaza("AP020", lambda: confirmar(otro), "un enlace usado dos veces")
    igual(registrar(correo), (None, None), "registrar un correo que ya tiene cuenta")
    igual(PUERTA.uno("SELECT status FROM fn_auth_password_login_material(%s)", correo), "OK", "después de confirmarlo")
    igual(PUERTA.uno("SELECT status FROM fn_auth_password_login_material(%s)", unico()), "NO_ACCOUNT", "un correo sin cuenta")

    fallar = "SELECT attempts_left, locked, unlock_token IS NOT NULL FROM fn_auth_register_login_failure(%s)"
    igual([PUERTA.fila(fallar, correo) for _ in range(4)],
          [(2, False, False), (1, False, False), (0, True, True), (0, True, False)], "tres fallos bloquean")
    igual(PUERTA.uno("SELECT status FROM fn_auth_password_login_material(%s)", correo), "LOCKED", "la contraseña bloqueada")
    enlace = PUERTA.uno("SELECT token FROM fn_auth_request_link(%s, 'ACCOUNT_UNLOCK')", correo)
    PUERTA.uno("SELECT fn_auth_unlock_account(%s)", enlace)
    igual(PUERTA.uno("SELECT status FROM fn_auth_password_login_material(%s)", correo), "OK", "después de desbloquearla")

    a_la_vez(10, lambda i, c: PUERTA.uno(fallar, correo, con=c[PANEL]))
    igual(dueno("SELECT password_failed_count FROM user_credentials WHERE user_id = %s", cuenta), 3, "10 fallos a la vez cuentan 3")
    sin_reglas("UPDATE user_credentials SET password_locked_until = NULL, password_failed_count = 0 WHERE user_id = %s", cuenta)
    enlace = PUERTA.uno("SELECT token FROM fn_auth_request_link(%s, 'PASSWORD_RESET')", correo)
    usos = a_la_vez(10, lambda i, c: PUERTA.uno("SELECT fn_auth_reset_password(%s, %s)", enlace, HASH, con=c[PANEL]))
    igual((usos.count(cuenta), usos.count("AP020")), (1, 9), "un enlace usado 10 veces a la vez")
    pedidos = [PUERTA.uno("SELECT token FROM fn_auth_request_link(%s, 'PASSWORD_RESET')", correo) for _ in range(4)]
    ver(pedidos[-1] is None, "el cuarto enlace de la hora no se emite")

    # Alguien registra el correo de otra persona, que después entra con Google.
    ajeno = unico()
    cuenta, _ = registrar(ajeno, "Nombre Falso")
    igual(PUERTA.fila("SELECT status, user_id FROM fn_auth_google_login(%s, %s, TRUE, 'Nombre Real')", "g" + ajeno, ajeno),
          ("OK", cuenta), "Google une la cuenta sin confirmar")
    igual(dueno("SELECT full_name FROM users WHERE id = %s", cuenta), "Nombre Real", "y le pone el nombre de Google")
    igual(dueno("SELECT count(*) FROM auth_tokens WHERE user_id = %s AND revoked_at IS NULL AND used_at IS NULL", cuenta), 0,
          "el enlace de quien la registró ya no sirve")
    igual(PUERTA.uno("SELECT status FROM fn_auth_google_login('otro-sub', %s, FALSE, 'X')", unico()), "UNVERIFIED", "Google sin verificar")


@seccion("Una cuenta por buzón")
def _():
    base = "juan" + uuid.uuid4().hex[:10]
    con_puntos = base[:4] + "." + base[4:8] + "." + base[8:]
    cuenta, _ = registrar(f"{base}@gmail.com")
    iguales = [f"{base}+1@gmail.com", f"{con_puntos}@gmail.com", f"{con_puntos}+x@googlemail.com", f" {base.upper()}@Gmail.com "]
    # Sin confirmar: se queda con el último correo escrito, porque el enlace va a ese.
    segunda, token = registrar(iguales[0], "Ana Dos")
    igual(segunda, cuenta, "un alias sin confirmar no crea otra cuenta")
    igual(dueno("SELECT email FROM users WHERE id = %s", cuenta), iguales[0], "se queda con el último correo")
    confirmar(token)
    for correo in iguales[1:]:
        igual(registrar(correo), (None, None), f"registrar {correo.strip()} con la cuenta confirmada")
        igual(PUERTA.fila("SELECT status, user_id FROM fn_auth_password_login_material(%s)", correo), ("OK", cuenta), f"entrar con {correo.strip()}")
    ver(PUERTA.uno("SELECT user_id FROM fn_auth_request_link(%s, 'PASSWORD_RESET')", iguales[2]) == cuenta, "recuperar con otra variante")
    igual(PUERTA.fila("SELECT status, user_id FROM fn_auth_google_login(%s, %s, TRUE, 'Juan')", "g" + base, f"{base}@gmail.com"), ("OK", cuenta),
          "Google reconoce la cuenta del mismo buzón")
    igual(dueno("SELECT email FROM users WHERE id = %s", cuenta), f"{base}@gmail.com", "y guarda el correo de Google")
    rechaza("23505", lambda: ADMIN.uno("SELECT id FROM fn_admin_create_user(%s, 'Vende Prueba')", f"{base}+v@gmail.com"), "personal con el mismo buzón")
    igual(dueno("SELECT count(*) FROM users WHERE email_key = %s", f"{base}@gmail.com"), 1, "una sola cuenta")

    # En otros dominios los puntos sí distinguen; el «+», no. Google no une sola una cuenta que no es de Gmail.
    uno, token = registrar(f"a.{base}@ejemplo.com")
    dos, _ = registrar(f"a{base}@ejemplo.com")
    ver(uno != dos, "fuera de Gmail los puntos distinguen dos buzones")
    confirmar(token)
    igual(registrar(f"a.{base}+z@ejemplo.com"), (None, None), "fuera de Gmail el «+» no crea otra cuenta")
    igual(PUERTA.uno("SELECT status FROM fn_auth_google_login(%s, %s, TRUE, 'X')", "h" + base, f"a.{base}@ejemplo.com"), "LINK_REQUIRED",
          "Google con una cuenta de otro dominio")

    correos = [f"{base[:6]}{'.' * (i % 2)}{base[6:]}x+{i}@gmail.com" for i in range(8)]
    ids = {str(r) for r in a_la_vez(8, lambda i, c: PUERTA.uno("SELECT user_id FROM fn_auth_register_local(%s, 'Ana Prueba')", correos[i], con=c[PANEL]))}
    igual(len(ids), 1, f"ocho variantes a la vez ({ids})")

    # Apagada, cada variante tiene su cuenta; al encenderla otra vez, las que ya existen siguen.
    parametro("one_account_per_mailbox", "false")
    try:
        hija, token = registrar(f"mama{base}+ana@gmail.com")
        hijo, _ = registrar(f"mama{base}+luis@gmail.com")
        ver(hija and hijo and hija != hijo, "con la regla apagada, dos hermanos usan el mismo buzón")
    finally:
        parametro("one_account_per_mailbox", "true")
    igual(confirmar(token), hija, "esa cuenta sigue funcionando")
    igual(PUERTA.fila("SELECT status, user_id FROM fn_auth_password_login_material(%s)", f"mama{base}+ana@gmail.com"), ("OK", hija), "y entra")


@seccion("Tope diario de correos de confirmación")
def _():
    usados = dueno("SELECT count(*) FROM auth_tokens WHERE purpose = 'EMAIL_VERIFY' AND created_at > now() - interval '24 hours'")
    conocido = unico()
    confirmar(registrar(conocido)[1])
    pendiente = unico()
    registrar(pendiente)
    antes = parametro("registration_emails_per_day", usados + 2)
    try:
        for correo in (unico(), conocido):                               # lo mismo, exista o no: no revela nada
            texto = rechaza("AP014", lambda: registrar(correo), "registrarse con el tope lleno")
            ver("Google" in texto, "el mensaje dice cómo entrar")
        ver(PUERTA.uno("SELECT token FROM fn_auth_request_link(%s, 'EMAIL_VERIFY')", pendiente) is None, "tampoco se reenvía")
        ver(PUERTA.uno("SELECT token FROM fn_auth_request_link(%s, 'PASSWORD_RESET')", conocido), "recuperar la contraseña sí funciona")
        igual(PUERTA.uno("SELECT status FROM fn_auth_google_login(%s, %s, TRUE, 'Ana')", uuid.uuid4().hex, unico()), "OK", "entrar con Google, también")
        nuevo = ADMIN.uno("SELECT id FROM fn_admin_create_user(%s, 'Vende Prueba')", unico())
        correo = dueno("SELECT email FROM users WHERE id = %s", nuevo)
        ver(PUERTA.uno("SELECT token FROM fn_auth_request_link(%s, 'EMAIL_VERIFY')", correo), "el personal nuevo recibe el suyo")
    finally:
        parametro("registration_emails_per_day", antes)


@seccion("Nombres a la vista de todos (CP-28)")
def _():
    correo = unico("ejemplo.com")
    cuenta, _ = registrar(correo, "Insulto Grave")
    ana, eva = estudiante(nombre="Ana Uno"), estudiante(nombre="Eva Dos")
    publico = "SELECT count(*) FROM vw_public_profiles WHERE user_id = %s"
    igual(ana.uno(publico, cuenta), 0, "una cuenta sin confirmar en los perfiles")
    igual(ana.uno(publico, eva.id), 1, "una confirmada")
    votar = "INSERT INTO avatar_votes (voter_id, target_user_id) VALUES (%s, %s)"
    rechaza("AP005", lambda: ana.filas(votar, ana.id, cuenta), "votar por una cuenta sin confirmar")
    rechaza("AP005", lambda: ana.filas(votar, ana.id, ADMIN.id), "votar por un administrador")
    rechaza(("AP005", "23514"), lambda: ana.filas(votar, ana.id, ana.id), "votar por uno mismo")
    ana.filas(votar, ana.id, eva.id)
    rechaza("AP005", lambda: ana.filas(votar, ana.id, estudiante().id), "un segundo voto en el mes")

    sin_reglas("UPDATE users SET created_at = now() - interval '6 days' WHERE id = %s", cuenta)
    sin_reglas("UPDATE auth_tokens SET created_at = created_at - interval '6 days', expires_at = expires_at - interval '6 days' WHERE user_id = %s", cuenta)
    igual(TAREAS.uno("SELECT fn_purge_unverified_accounts(200)"), 0, "cuentas que se borran a los 6 días")
    igual(dueno("SELECT full_name FROM users WHERE id = %s", cuenta), "Insulto Grave", "a los 6 días sigue")
    sin_reglas("UPDATE users SET created_at = now() - interval '8 days' WHERE id IN (%s, %s, %s)", cuenta, ana.id, eva.id)
    TAREAS.filas("SELECT fn_purge_unverified_accounts(200)")
    igual(dueno("SELECT full_name || '|' || is_active || '|' || (email_key IS NULL) FROM users WHERE id = %s", cuenta),
          "Usuario eliminado|false|true", "a los 8 días se borran sus datos")
    igual(dueno("SELECT count(*) FROM users WHERE id IN (%s, %s) AND anonymized_at IS NULL", ana.id, eva.id), 2, "las confirmadas siguen")
    ver(registrar(correo)[0] not in (None, cuenta), "el correo queda libre")


@seccion("Un alias no lleva enlaces ni teléfonos")
def _():
    ana, eva = estudiante(nombre="Ana Uno"), estudiante()
    poner = "UPDATE users SET display_name = %s WHERE id = %s"
    for malo in ("https://bit.ly/regalo", "t.me/gana", "premios.example", "ana@gmail.com", "0991234567", "llama 09 91 2", "<b>Ana</b>"):
        rechaza("23514", lambda: ana.filas(poner, malo, ana.id), f"el alias {malo}")
    for bueno in ("Anita 2010", "Ana M. Ruiz", "La Ñusta_7", "D'León-Núñez", None):
        ana.filas(poner, bueno, ana.id)
        igual(eva.uno("SELECT public_name FROM vw_public_profiles WHERE user_id = %s", ana.id), bueno or "Ana U.", "el nombre público")


@seccion("Purga por lotes")
def _():
    ana = estudiante()
    sin_reglas("INSERT INTO login_attempts (email_hash, method, success, failure_reason, created_at)"
               " SELECT md5(g::text) || md5(g::text), 'PASSWORD', FALSE, 'BAD_PASSWORD', now() - interval '91 days' FROM generate_series(1, 25000) g")
    dueno("ANALYZE login_attempts")
    igual([TAREAS.uno("SELECT fn_purge_security_data(10000)") for _ in range(4)], [10000, 10000, 5000, 0], "intentos vencidos, por lotes")
    igual(dueno("SELECT count(*) FROM login_attempts WHERE created_at < now() - interval '90 days'"), 0, "intentos vencidos que quedan")
    ver(dueno("SELECT count(*) FROM login_attempts WHERE user_id = %s", ana.id) == 1, "los recientes siguen")

    cuentas = [registrar(unico("ejemplo.com"))[0] for _ in range(5)]
    sin_reglas("UPDATE users SET created_at = now() - interval '8 days' WHERE id = ANY (%s)", cuentas)
    sin_reglas("UPDATE auth_tokens SET created_at = created_at - interval '2 days', expires_at = expires_at - interval '2 days' WHERE user_id = ANY (%s)", cuentas)
    igual([TAREAS.uno("SELECT fn_purge_unverified_accounts(2)") for _ in range(4)], [2, 2, 1, 0], "cuentas sin confirmar, de a dos")
    for funcion in ("fn_purge_security_data", "fn_purge_unverified_accounts"):
        rechaza("42501", lambda: ana.uno(f"SELECT {funcion}(1)"), f"un estudiante llama a {funcion}")


@seccion("Dos administradores editan lo mismo (CP-144)")
def _():
    tienda = Tienda(1)
    promocion = ADMIN.uno("INSERT INTO promotions (code, name, starts_at, ends_at, created_by)"
                          " VALUES (%s, 'Prueba', now(), now() + interval '1 day', %s) RETURNING id", "P-" + uuid.uuid4().hex[:8].upper(), ADMIN.id)
    for tabla, fila, columna in (("locations", tienda.escuela, "name"), ("carts", tienda.carrito, "name"),
                                 ("schedules", tienda.turno, "slot_name"), ("promotions", promocion, "name")):
        version = f"SELECT version FROM {tabla} WHERE id = %s"
        guardar = f"UPDATE {tabla} SET {columna} = %s, version = %s WHERE id = %s AND version = %s RETURNING version"      # lo que envía Hibernate
        igual(ADMIN.uno(version, fila), 0, f"{tabla}: una fila nueva")
        igual(ADMIN.uno(guardar, "Uno", 1, fila, 0), 1, f"{tabla}: el primero que guarda")
        igual(ADMIN.uno(guardar, "Dos", 1, fila, 0), None, f"{tabla}: el segundo, sobre la versión vieja")
        ADMIN.filas(f"UPDATE {tabla} SET {columna} = 'Tres' WHERE id = %s", fila)
        igual(ADMIN.uno(version, fila), 2, f"{tabla}: un cambio que no vino de Hibernate también cuenta")


# ------------------------------------------------------------------------------------------------ pedidos

@seccion("Crear un pedido (CP-07, CP-08, CP-10, CP-11, CP-77, CP-84)")
def _():
    tienda = Tienda(30)
    ana = con_compra(Tienda(2))
    rechaza("AP017", lambda: pedir(estudiante(casilla=False), tienda), "pedir sin marcar la casilla")
    rechaza("AP007", lambda: pedir(ana, tienda, lineas=[linea(tienda.producto, 1, "0.50")]), "otro precio")
    rechaza("AP007", lambda: pedir(ana, tienda, lineas=[{"product_id": str(tienda.producto)}]), "sin precio")
    rechaza("AP007", lambda: pedir(ana, tienda, lineas=[]), "sin líneas")
    for cantidad in (0, -1, 51):
        rechaza("AP007", lambda: pedir(ana, tienda, cantidad=cantidad), f"{cantidad} unidades")
    rechaza("AP007", lambda: pedir(ana, tienda, dia=HOY - timedelta(days=7)), "un día pasado")
    rechaza("AP007", lambda: pedir(ana, tienda, dia=HOY + timedelta(days=14)), "a 14 días")
    rechaza("AP007", lambda: pedir(ana, tienda, dia=HOY + timedelta(days=1)), "un día que no atiende")

    # Un solo pedido y un solo descuento, aunque el teléfono lo repita.
    clave = uuid.uuid4().hex
    ids = a_la_vez(10, lambda i, c: pedir(ana, tienda, "DEUNA", 2, clave, con=c[COMUN]))
    igual((len(set(ids)), tienda.stock()), (1, 28), "la misma clave 10 veces a la vez")
    pedido = pedir(ana, tienda, "CASH", 1)
    rechaza("AP003", lambda: pedir(ana, tienda, "CASH", 1), "un segundo pedido en efectivo")
    ana.uno("SELECT fn_add_order_item(%s, %s::jsonb)", pedido, json.dumps(linea(tienda.producto, 2)))
    igual((float(dueno("SELECT total_amount FROM orders WHERE id = %s", pedido)), tienda.stock()), (3.0, 25), "agregar una línea")
    rechaza("AP010", lambda: estudiante().uno("SELECT fn_add_order_item(%s, %s::jsonb)", pedido, json.dumps(linea(tienda.producto))),
            "agregar al pedido de otro")
    ana.uno("SELECT fn_cancel_order(%s)", pedido)
    igual((estado(pedido), tienda.stock()), ("CANCELLED", 28), "anularlo devuelve el stock")
    rechaza("AP001", lambda: ana.uno("SELECT fn_cancel_order(%s)", pedido), "anularlo dos veces")

    invitado = Quien()
    for pago in ("CASH", "STORE_COIN"):
        rechaza("AP014", lambda: pedir(invitado, tienda, pago), f"un invitado con {pago}")
    rechaza("AP007", lambda: pedir(invitado, tienda, "DEUNA", clave="corta"), "un invitado con una clave corta")
    rechaza("AP013", lambda: pedir(invitado, tienda, "DEUNA", 4), "un invitado pide 4")

    # 12 personas, 5 unidades, todas con alguna compra ya retirada: nadie más que el stock las frena.
    pequena = Tienda(5)
    clientes = [con_compra(tienda) for _ in range(12)]
    salidas = a_la_vez(12, lambda i, c: pedir(clientes[i], pequena, "CASH", 1, con=c[COMUN]))
    igual((sum(not isinstance(s, str) for s in salidas), salidas.count("AP008"), pequena.stock()), (5, 7, 0), "12 a la vez por 5 unidades")


@seccion("Stock apartado sin pagar")
def _():
    # Cómo se reparten los topes, con números grandes. Los que trae el sistema los prueba CP-217.
    with con_parametros(new_account_max_units=10, guest_max_units=10):
        topes_sin_pagar()


def topes_sin_pagar():
    # El ataque que vaciaba un producto: tres pedidos con capturas inventadas desde una cuenta recién creada.
    antes = parametro("unproven_cap_from_buyers", 0)                      # como en un carrito que ya tiene clientes
    tienda = Tienda(50)
    ana = estudiante()
    pedir(ana, tienda, "DEUNA", 6)
    texto = rechaza("AP013", lambda: pedir(ana, tienda, "DEUNA", 5), "11 unidades en dos pedidos de una cuenta nueva")
    ver("primera compra" in texto, "el mensaje dice por qué")
    pedir(ana, tienda, "DEUNA", 4)
    rechaza("AP013", lambda: pedir(ana, tienda, "CASH", 1), "ni una más con otro medio de pago")
    igual(tienda.stock(), 40, "una cuenta nueva aparta 10 de 50")
    for _ in range(2):
        pedir(estudiante(), tienda, "DEUNA", 10)
    texto = rechaza("AP013", lambda: pedir(estudiante(), tienda, "DEUNA", 1), "la cuarta cuenta nueva")
    ver("carrito" in texto, "el mensaje da una salida")
    igual(tienda.stock(), 20, "entre todas las nuevas, el 60 %")
    rechaza("AP013", lambda: pedir(Quien(), tienda, "DEUNA", 1), "un invitado, cuando las nuevas ya llenaron su parte")

    # Quien ya retiró una compra no depende de los demás, pero sus pedidos sin pagar suman 20.
    otra = Tienda(5)
    cliente = con_compra(otra)
    igual(cliente.uno("SELECT units FROM fn_reservable_units(%s)", tienda.carrito), 12, "lo que el catálogo le ofrece a un cliente: el 60 % de los 20 que quedan")
    ADMIN.uno("SELECT fn_inventory_adjust(%s, %s, 20, 'RESTOCK', 'Prueba')", tienda.carrito, tienda.producto)
    pedir(cliente, tienda, "DEUNA", 12)
    rechaza("AP013", lambda: pedir(cliente, tienda, "DEUNA", 9), "21 unidades en dos pedidos")
    segundo = pedir(cliente, tienda, "DEUNA", 8)
    igual(tienda.stock(), 20, "un cliente aparta hasta 20")
    # Validar el pago libera su cupo: ya no es stock sin pagar.
    ADMIN.uno("SELECT fn_validate_deuna_payment(%s, %s)", segundo, "TX" + uuid.uuid4().hex[:12])
    ADMIN.uno("SELECT fn_inventory_adjust(%s, %s, 20, 'RESTOCK', 'Prueba')", tienda.carrito, tienda.producto)
    pedir(cliente, tienda, "CASH", 8)
    ver(True, "con un pago validado puede apartar más")

    # Los invitados conservan su 30 %, y el stock que no alcanza sigue siendo AP008.
    diez = Tienda(10)
    igual(Quien().uno("SELECT units FROM fn_reservable_units(%s)", diez.carrito), 3, "lo que el catálogo le ofrece a un invitado")
    for _ in range(3):
        pedir(Quien(), diez, "DEUNA", 1)
    rechaza("AP013", lambda: pedir(Quien(), diez, "DEUNA", 1), "un cuarto invitado")
    pedir(estudiante(), diez, "CASH", 3)
    rechaza("AP013", lambda: pedir(estudiante(), diez, "CASH", 1), "entre invitados y nuevas, 6 de 10")
    rechaza("AP008", lambda: pedir(estudiante(), diez, "CASH", 5), "más de lo que queda")
    catalogo = "SELECT available_stock, reservable_units FROM fn_get_active_catalog(%s)"
    igual(estudiante().fila(catalogo, diez.escuela), (4, 0), "el catálogo de una cuenta nueva, con el cupo lleno")
    igual(con_compra(otra).fila(catalogo, diez.escuela), (4, 3), "el de un cliente que ya retiró una compra: el 60 % de 4, hacia arriba")
    sola = Tienda(1)
    pedir(estudiante(), sola)
    ver(True, "la última unidad se puede apartar")

    # A la vez: el tope no se pasa.
    carrera = Tienda(20)
    nuevas = [estudiante() for _ in range(16)]
    salidas = a_la_vez(16, lambda i, c: pedir(nuevas[i], carrera, "DEUNA", 1, con=c[COMUN]))
    igual((sum(not isinstance(s, str) for s in salidas), salidas.count("AP013"), carrera.stock()), (12, 4, 8), "16 cuentas nuevas a la vez")
    una = estudiante()
    grande = Tienda(100)
    salidas = a_la_vez(3, lambda i, c: pedir(una, grande, "DEUNA", 5, con=c[COMUN]))
    igual((sum(not isinstance(s, str) for s in salidas), salidas.count("AP013")), (2, 1), "una cuenta nueva en tres teléfonos")

    # Pagar con TiendaCoin no aparta nada sin pagar.
    rica = estudiante(monedas=4)
    lleno = Tienda(10)
    for _ in range(3):
        pedir(Quien(), lleno, "DEUNA", 1)
    pedir(estudiante(), lleno, "CASH", 3)
    igual(estado(pedir(rica, lleno, "STORE_COIN", 2)), "VERIFIED", "con TiendaCoin, aunque el cupo esté lleno")
    parametro("unproven_cap_from_buyers", antes)


@seccion("Pago con DeUna (CP-12, CP-13, CP-15, CP-16, CP-20)")
def _():
    tienda = Tienda(40)
    ana = con_compra(tienda)
    captura = (f"https://img.invalid/{uuid.uuid4()}", hashlib.sha256(b"una").hexdigest())
    crear = "SELECT id FROM fn_create_order('DEUNA', %s::jsonb, %s, %s, %s, %s, %s)"
    datos = lambda: (json.dumps([linea(tienda.producto)]), uuid.uuid4().hex, tienda.turno, tienda.dia, *captura)
    primero = ana.uno(crear, *datos())
    rechaza("23505", lambda: ana.uno(crear, *datos()), "la misma captura en otro pedido")
    segundo = pedir(ana, tienda, "DEUNA")
    ADMIN.uno("SELECT fn_validate_deuna_payment(%s, 'TX-ab 12')", primero)
    rechaza("23505", lambda: ADMIN.uno("SELECT fn_validate_deuna_payment(%s, 'txAB12')", segundo), "el mismo número escrito distinto")
    rechaza("AP001", lambda: ADMIN.uno("SELECT fn_validate_deuna_payment(%s, 'TX9')", primero), "validar dos veces")
    rechaza("AP010", lambda: ana.uno("SELECT fn_cancel_order(%s)", primero), "anular lo que ya transfirió")

    invitado = pedir(Quien(), tienda, "DEUNA")
    qr, codigo = conexion(DUENO).execute("SELECT qr_token, pickup_code FROM orders WHERE id = %s", (invitado,)).fetchone()
    igual(Quien().uno("SELECT status::text FROM fn_guest_order(%s)", qr), "PENDING_VERIFICATION", "el invitado ve su pedido")
    igual(Quien().uno("SELECT status FROM fn_guest_order('inventado')"), None, "con otro QR no ve nada")
    ADMIN.uno("SELECT fn_validate_deuna_payment(%s, %s)", invitado, "TX" + uuid.uuid4().hex[:12])
    vende = vendedor(tienda.carrito)
    rechaza("AP007", lambda: vende.uno("SELECT fn_dispatch_order(%s)", invitado), "entregar lo de un invitado sin su código")
    igual(vende.uno("SELECT status::text FROM fn_dispatch_order(p_code => %s)", codigo), "DELIVERED", "con su código se entrega")
    rechaza("AP001", lambda: vende.uno("SELECT fn_dispatch_order(%s, %s)", invitado, codigo), "entregar dos veces")

    # Dos comprobantes falsos suspenden la transferencia; el reclamo la devuelve.
    eva, queda = estudiante(), tienda.stock()
    falsos = []
    for _ in range(2):
        falsos.append(pedir(eva, tienda, "DEUNA"))
        ADMIN.uno("SELECT fn_reject_deuna_receipt(%s)", falsos[-1])
    igual(tienda.stock(), queda, "rechazar devuelve el stock")
    rechaza("AP003", lambda: pedir(eva, tienda, "DEUNA"), "pagar con DeUna suspendida")
    pedir(eva, tienda, "CASH")
    reclamo = eva.uno("SELECT id FROM fn_open_receipt_claim(%s, 'TX1', 'Sí pagué')", falsos[0])
    ADMIN.uno("SELECT fn_resolve_receipt_claim(%s, 'PAYMENT_FOUND', 'Apareció', %s)", reclamo, "TX" + uuid.uuid4().hex[:12])
    ADMIN.uno("SELECT fn_register_refund(%s, 'R1')", falsos[0])
    rechaza("AP001", lambda: ADMIN.uno("SELECT fn_register_refund(%s, 'R1')", falsos[0]), "devolver dos veces")


@seccion("Caja, entrega y plazos (CP-16, CP-18, CP-44, CP-63, CP-92, CP-93, CP-97)")
def _():
    tienda = Tienda(200)
    vende, ajeno = vendedor(tienda.carrito), vendedor(Tienda(1).carrito)
    ana = estudiante(monedas=0.000001)
    pedido = pedir(ana, tienda, cantidad=3)
    codigo = codigo_de(pedido)
    rechaza("AP012", lambda: entregar(tienda, pedido, vende), "cobrar sin caja")
    rechaza("AP010", lambda: ajeno.uno("SELECT fn_open_cash_session(%s, 0)", tienda.turno), "abrir la caja de otro carrito")
    salidas = a_la_vez(5, lambda i, c: vende.uno("SELECT id FROM fn_open_cash_session(%s, 10)", tienda.turno, con=c[COMUN]))
    igual(dueno("SELECT count(*) FROM cash_sessions WHERE schedule_id = %s", tienda.turno), 1, f"abrir la caja 5 veces a la vez ({salidas})")
    rechaza("AP010", lambda: entregar(tienda, pedido, ajeno), "entregar lo de otro carrito")
    salidas = a_la_vez(6, lambda i, c: vende.uno("SELECT status::text FROM fn_dispatch_order(%s, %s)", pedido, codigo, con=c[COMUN]))
    igual((salidas.count("DELIVERED"), salidas.count("AP001")), (1, 5), "entregarlo 6 veces a la vez")
    # 3,00 USD al 2 % y a 1,10 USD cada TC.
    igual(round(saldo(ana), 6), round(0.000001 + 0.054545, 6), "monedas por la compra")
    igual(dueno("SELECT count(*) FROM coin_ledger WHERE order_id = %s", pedido), 1, "se acreditan una vez")

    # No retirar: la primera no pasa nada, la segunda suspende el efectivo, la tercera bloquea.
    eva = estudiante()
    for falta in (1, 2):
        olvidado = pedir(eva, tienda)
        sin_reglas("UPDATE orders SET pickup_until = now() - interval '1 minute' WHERE id = %s", olvidado)
        TAREAS.filas("CALL sp_close_finished_shifts()")
        igual(estado(olvidado), "ABANDONED", f"el pedido sin retirar número {falta}")
    rechaza("AP003", lambda: pedir(eva, tienda), "efectivo después de dos faltas")
    igual(estado(pedir(eva, tienda, "DEUNA")), "PENDING_VERIFICATION", "pero sí con DeUna")
    sin_validar = pedir(estudiante(), tienda, "DEUNA")
    sin_reglas("UPDATE orders SET pickup_until = now() - interval '1 minute' WHERE id = %s", sin_validar)
    TAREAS.filas("CALL sp_close_finished_shifts()")
    igual(estado(sin_validar), "CANCELLED", "DeUna sin validar, al vencer")

    # Los mismos tres productos en distinto orden, mientras vencen otros: nadie se bloquea con nadie.
    productos = [tienda.nuevo_producto(500) for _ in range(3)]
    clientes = [con_compra(tienda) for _ in range(24)]

    def mezclado(i, c):
        if i % 8 == 0:
            TAREAS.filas("CALL sp_close_finished_shifts()", con=c[PANEL])
        orden = productos[i % 3:] + productos[:i % 3]
        return pedir(clientes[i], tienda, "CASH", lineas=[linea(p) for p in orden], con=c[COMUN])
    salidas = a_la_vez(24, mezclado)
    igual([s for s in salidas if isinstance(s, str)], [], "pedidos cruzados a la vez")


# ------------------------------------------------------------------------------------------------ monedas y juegos

@seccion("TiendaCoin y PIN (CP-41, CP-46, CP-47, CP-71)")
def _():
    tienda = Tienda(100)
    nadie = estudiante()
    rechaza("AP017", lambda: pedir(nadie, tienda, "STORE_COIN"), "pagar con monedas sin aceptar el reglamento")
    ana = estudiante(monedas=1)
    rechaza("AP006", lambda: pedir(ana, tienda, "STORE_COIN", 2), "sin saldo")
    pedido = pedir(ana, tienda, "STORE_COIN")
    igual((estado(pedido), round(saldo(ana), 6)), ("VERIFIED", 0.090909), "nace pagado y se descuenta el precio")
    ana.uno("SELECT fn_cancel_order(%s)", pedido)
    igual(saldo(ana), 1.0, "al anular vuelven todas")
    salidas = a_la_vez(8, lambda i, c: pedir(ana, tienda, "STORE_COIN", con=c[COMUN]))
    igual((sum(not isinstance(s, str) for s in salidas), round(saldo(ana), 6)), (1, 0.090909), f"8 pagos a la vez con saldo para uno ({salidas})")
    rechaza(("AP010", "42501"), lambda: ana.uno("SELECT fn_coin_admin_adjust(%s, 5, 'x')", ana.id), "regalarse monedas")
    clave = uuid.uuid4().hex
    for _ in range(3):
        ADMIN.uno("SELECT fn_coin_admin_adjust(%s, 1, 'Prueba', 'ADMIN_GRANT', %s)", ana.id, clave)
    igual(round(saldo(ana), 6), 1.090909, "el mismo regalo tres veces se aplica una")

    # El PIN: un pago grande o varios pequeños que juntos lo son.
    eva = estudiante(monedas=30)
    rechaza("AP018", lambda: pedir(eva, tienda, "STORE_COIN", 6), "más de 5 TC de una vez")
    primero = pedir(eva, tienda, "STORE_COIN", 3)
    segundo = pedir(eva, tienda, "STORE_COIN", 2)
    rechaza("AP018", lambda: pedir(eva, tienda, "STORE_COIN", 1), "5,45 TC en tres pagos")
    eva.uno("SELECT fn_cancel_order(%s)", segundo)
    segundo = pedir(eva, tienda, "STORE_COIN", 2)
    ver(True, "lo devuelto no cuenta como gastado")
    cuenta = con_sesion(eva)
    eva.sesion = cuenta.sesion
    cuenta.uno("SELECT fn_auth_set_pin(%s, %s)", eva.id, HASH)
    rechaza("AP018", lambda: pedir(eva, tienda, "STORE_COIN", 1), "con el PIN creado y sin confirmarlo")
    cuenta.uno("SELECT fn_auth_register_pin_success(%s)", eva.id)
    eva.uno("SELECT fn_cancel_order(%s)", primero)
    igual(estado(pedir(eva, tienda, "STORE_COIN", 8)), "VERIFIED", "con el PIN confirmado paga lo que quiera")
    sin_reglas("UPDATE coin_ledger SET created_at = created_at - interval '10 minutes' WHERE user_id = %s", eva.id)
    sin_reglas("UPDATE user_credentials SET step_up_until = now() - interval '5 minutes' WHERE user_id = %s", eva.id)
    eva.uno("SELECT fn_cancel_order(%s)", segundo)
    pedir(eva, tienda, "STORE_COIN", 5)
    ver(True, "vencida la confirmación, la cuenta empieza de cero")
    rechaza("AP018", lambda: pedir(eva, tienda, "STORE_COIN", 1), "y vuelve a pedirlo al pasar de 5 TC")
    rechaza("AP010", lambda: Quien(nadie.id, PANEL).uno("SELECT fn_auth_register_pin_success(%s)", eva.id), "confirmar el PIN de otro")
    for _ in range(3):
        cuenta.fila("SELECT * FROM fn_auth_register_pin_failure(%s)", eva.id)
    rechaza("AP019", lambda: cuenta.uno("SELECT fn_auth_register_pin_success(%s)", eva.id), "el PIN bloqueado")
    # Un cambio de personaje también es gastar.
    leo = estudiante(monedas=10)
    pedir(leo, tienda, "STORE_COIN", 5)
    fila = conexion(DUENO).execute("SELECT id FROM products WHERE avatar_slot = 'CHARACTER' AND price = 0 AND id NOT IN"
                                   " (SELECT product_id FROM user_avatar_equipped WHERE user_id = %s) LIMIT 1", (leo.id,)).fetchone()
    leo.fila("SELECT * FROM fn_change_character(%s, %s, 0)", leo.id, fila[0])            # el primero es gratis
    vuelta = conexion(DUENO).execute("SELECT id FROM products WHERE avatar_slot = 'CHARACTER' AND price = 0 AND id <> %s LIMIT 1", fila).fetchone()[0]
    precio = leo.uno("SELECT fn_character_change_price(%s, %s)", leo.id, vuelta)
    igual(float(precio), 0.25, "precio del segundo cambio")
    ver(leo.fila("SELECT * FROM fn_change_character(%s, %s, %s)", leo.id, vuelta, precio), "4,80 TC en total no piden PIN")
    precio = leo.uno("SELECT fn_character_change_price(%s, %s)", leo.id, fila[0])
    rechaza("AP018", lambda: leo.fila("SELECT * FROM fn_change_character(%s, %s, %s)", leo.id, fila[0], precio), "pasar de 5 TC con un cambio de personaje")


@seccion("Juegos, ruleta y códigos (CP-22, CP-25, CP-57, CP-100)")
def _():
    tienda = Tienda(5)
    ana, leo = con_compra(tienda, monedas=1), con_compra(tienda, monedas=1)
    rechaza("AP015", lambda: ana.uno("SELECT id FROM fn_game_start(%s, 'parejas')", ana.id), "un juego apagado")
    ADMIN.filas("UPDATE games SET is_active = TRUE WHERE code = 'parejas'")
    empezar = "SELECT id FROM fn_game_start(%s, 'parejas')"
    terminar = "SELECT won, reward_store_coin::float, flagged FROM fn_game_finish(%s, %s, TRUE, %s, 1)"
    rechaza("AP010", lambda: estudiante(monedas=1).uno(empezar, ana.id), "jugar por otro")
    salidas = a_la_vez(5, lambda i, c: ana.uno(empezar, ana.id, con=c[COMUN]))
    igual(sum(not isinstance(s, str) for s in salidas), 1, f"empezar 5 veces a la vez ({salidas})")
    partida = dueno("SELECT id FROM game_sessions WHERE user_id = %s", ana.id)
    rechaza("AP015", lambda: ana.uno("SELECT won FROM fn_game_finish(%s, %s, TRUE, 100, 1)", partida, ana.id), "ganar en un segundo")
    ana.uno("SELECT id FROM fn_game_abandon(%s, %s)", partida, ana.id)

    antes = saldo(leo)
    parte = parametro("game_coin_spend_pct", "100")                      # aquí se prueba el tope del día; el de sus compras, en CP-207

    def jugar(puntaje=None):
        partida = leo.uno(empezar, leo.id)
        sin_reglas("UPDATE game_sessions SET started_at = started_at - interval '40 seconds' WHERE id = %s", partida)
        return leo.fila(terminar, partida, leo.id, puntaje or dueno("SELECT goal_score FROM game_sessions WHERE id = %s", partida))
    igual(jugar(), (True, 0.005, False), "ganar en fácil")
    igual(jugar(99_999_999)[0::2], (False, True), "un puntaje imposible no gana y queda marcado")
    igual(round(saldo(leo) - antes, 6), 0.005, "lo que se ganó")
    sin_reglas("UPDATE games SET daily_hearts = 20 WHERE code = 'parejas'")
    ganado = sum(jugar()[1] for _ in range(19) if saldo(leo) < antes + 0.1)
    ver(ganado + 0.005 <= 0.100001, f"el tope diario de monedas: {ganado + 0.005:.3f}")
    sin_reglas("UPDATE games SET daily_hearts = 3 WHERE code = 'parejas'")
    parametro("game_coin_spend_pct", parte)

    salidas = a_la_vez(10, lambda i, c: ana.uno("SELECT prize_label FROM fn_spin_roulette(%s)", ana.id, con=c[COMUN]))
    igual(salidas.count("AP009"), 9, f"10 giros gratis a la vez ({salidas})")
    igual(round(float(dueno("SELECT sum(probability_pct) FROM vw_roulette_odds")), 1), 100.0, "las probabilidades suman 100 %")

    codigo = ADMIN.uno("SELECT fn_generate_physical_codes(NULL, 1, 1, NULL, 1, 'AMAI', 0.5)")
    varios = [estudiante(monedas=0.000001) for _ in range(8)]
    salidas = a_la_vez(8, lambda i, c: varios[i].fila("SELECT * FROM fn_redeem_code(%s, %s)", varios[i].id, codigo.lower(), con=c[COMUN]) and "sí")
    igual((salidas.count("sí"), salidas.count("AP004")), (1, 7), "un código de un uso, 8 personas a la vez")
    rechaza("AP004", lambda: ana.fila("SELECT * FROM fn_redeem_code(%s, 'NO-EXISTE')", ana.id), "un código inventado")


@seccion("La primera compra abre los juegos (CP-179)")
def _():
    ADMIN.filas("UPDATE games SET is_active = TRUE WHERE code = 'parejas'")
    tienda = Tienda(50)
    tienda.caja()
    ana = estudiante(monedas=5)
    falta = lambda q: q.uno("SELECT fn_games_need_purchase(%s)", q.id)
    empezar = lambda q: q.uno("SELECT status::text FROM fn_game_start(%s, 'parejas')", q.id)

    def cerrado(quien, que):
        igual(falta(quien), True, f"le falta la compra: {que}")
        ver("primero retira una compra" in str(rechaza("AP015", lambda: empezar(quien), que)), f"el mensaje no lo explica: {que}")
    cerrado(ana, "recién registrada")
    entregar(tienda, pedir(ana, tienda, "STORE_COIN"))
    cerrado(ana, "con una compra pagada con TiendaCoin")
    pedido = pedir(ana, tienda)
    cerrado(ana, "con un pedido en efectivo sin retirar")
    entregar(tienda, pedido)
    igual(falta(ana), False, "ya retiró una compra en efectivo")
    igual(empezar(ana), "STARTED", "y puede jugar")

    leo = estudiante(monedas=1)
    pedido = pedir(leo, tienda, "DEUNA")
    ADMIN.uno("SELECT fn_validate_deuna_payment(%s, %s)", pedido, "TX" + uuid.uuid4().hex[:12])
    cerrado(leo, "pagó por transferencia, pero no retiró")
    entregar(tienda, pedido)
    igual(empezar(leo), "STARTED", "la transferencia, ya retirada, también vale")

    # Lo digital no se retira: se entrega al validar el comprobante.
    eva = estudiante(monedas=1)
    corazones = ADMIN.uno("INSERT INTO products (name, price, unit_cost, points_reward, type, digital_amount, game_code)"
                          " VALUES ('Corazones de parejas', 1.00, 0, 0, 'DIGITAL_HEART', 3, 'parejas') RETURNING id")
    captura = (f"https://img.invalid/{uuid.uuid4()}", hashlib.sha256(secrets.token_bytes(16)).hexdigest())
    pedido = eva.uno("SELECT id FROM fn_create_order('DEUNA', %s::jsonb, %s, NULL, NULL, %s, %s)",
                     json.dumps([linea(corazones, 1)]), uuid.uuid4().hex, *captura)
    cerrado(eva, "con el comprobante sin validar")
    ADMIN.uno("SELECT fn_validate_deuna_payment(%s, %s)", pedido, "TX" + uuid.uuid4().hex[:12])
    igual(empezar(eva), "STARTED", "comprar corazones por transferencia sirve como primera compra")

    nueva = estudiante(monedas=1)
    rechaza("AP010", lambda: nueva.uno("SELECT fn_games_need_purchase(%s)", ana.id), "preguntar por otra persona")
    rechaza(("AP010", "42501"), lambda: nueva.uno("SELECT fn_has_money_purchase(%s)", ana.id), "ver las compras de otra persona")
    antes = parametro("games_require_purchase", "false")
    igual(falta(nueva), False, "con el parámetro apagado")
    igual(empezar(nueva), "STARTED", "se juega sin comprar")
    parametro("games_require_purchase", antes)
    igual(falta(nueva), True, "al encenderlo otra vez")
    partida = nueva.uno("SELECT id FROM game_sessions WHERE user_id = %s", nueva.id)
    igual(nueva.uno("SELECT status::text FROM fn_game_abandon(%s, %s)", partida, nueva.id), "ABANDONED", "la partida en curso se termina igual")


@seccion("Referidos (CP-76)")
def _():
    tienda = Tienda(50)
    padrino, ana = estudiante(monedas=0.000001), estudiante(monedas=0.000001)
    codigo = lambda q: dueno("SELECT referral_code FROM users WHERE id = %s", q.id)
    invitar = "SELECT id FROM fn_set_referrer(%s, %s)"
    rechaza("AP014", lambda: ana.uno(invitar, ana.id, codigo(ana)), "invitarse a sí misma")
    ana.uno(invitar, ana.id, codigo(padrino))
    rechaza("AP014", lambda: ana.uno(invitar, ana.id, codigo(estudiante())), "un segundo código")
    tienda.caja()
    antes = saldo(padrino)
    entregar(tienda, pedir(ana, tienda, cantidad=2))
    ver(saldo(padrino) > antes, "la primera compra premia a quien invitó")
    pagado = float(dueno("SELECT sum(amount) * 1.10 FROM coin_ledger WHERE reason = 'REFERRAL_BONUS' AND user_id IN (%s, %s)", padrino.id, ana.id))
    ver(0 < pagado <= 1.0, f"los dos premios no pasan de la mitad de la compra ({pagado:.2f} de 2,00)")
    despues = saldo(padrino)
    entregar(tienda, pedir(ana, tienda, cantidad=2))
    igual(saldo(padrino), despues, "la segunda compra no premia")


# ------------------------------------------------------------------------------------------------ administración

@seccion("Parámetros y la cuenta DeUna (CP-42, CP-60)")
def _():
    for clave, valor, codigo in (("cashback_pct", "21", "AP016"), ("cashback_pct", "NaN", "AP016"), ("cashback_pct", "dos", "AP016"),
                                 ("spin_sales_enabled", "true", "AP010"), ("store_coin_usd_value", "5", "AP010"),
                                 ("referral_bonus_tc", "0.46", "AP016"), ("abandon_cash_threshold", "19", "AP016"),
                                 ("unproven_stock_pct", "0", "AP016"), ("registration_emails_per_day", "0", "AP016"),
                                 ("deuna_phone", "12345", "AP016"), ("deuna_qr_url", "http://inseguro", "AP016")):
        rechaza(codigo, lambda: parametro(clave, valor), f"{clave} = {valor}")
    rechaza(("AP010", "42501"), lambda: Quien(estudiante().id, PANEL).filas("UPDATE app_settings SET value = '1' WHERE key = 'cashback_pct'"),
            "un estudiante en el canal del panel")
    antes = parametro("cashback_pct", "3")
    igual(dueno("SELECT changes -> 'value' ->> 0 FROM audit_log WHERE table_name = 'app_settings' AND actor_id = %s ORDER BY id DESC LIMIT 1", ADMIN.id),
          antes, "la bitácora guarda el valor anterior y quién lo cambió")
    parametro("cashback_pct", antes)

    ingresar_admin()
    parametro("deuna_phone", " 0991234567 ")
    igual(dueno("SELECT value FROM app_settings WHERE key = 'deuna_phone'"), "0991234567", "quien acaba de ingresar cambia la cuenta DeUna")
    sin_reglas("UPDATE login_attempts SET created_at = created_at - interval '1 hour' WHERE user_id = %s", ADMIN.id)
    for clave, valor in (("deuna_phone", "0999999999"), ("deuna_qr_url", "https://otro.invalid/qr.png"), ("deuna_account_name", "Otro"), ("deuna_phone", "")):
        rechaza("AP018", lambda: parametro(clave, valor), f"cambiar {clave} con un panel que quedó abierto")
    rechaza("AP016", lambda: parametro("deuna_phone", "12345"), "un celular mal escrito, aunque la sesión sea vieja")
    parametro("deuna_phone", "0991234567")
    ver(True, "guardar el mismo valor no pide nada")
    parametro("weekly_ranking_top_n", "3")
    ver(True, "los demás parámetros no piden otro ingreso")
    igual(ADMIN.uno("SELECT email FROM fn_admin_alert_recipients()"), CORREO_ADMIN, "a quién se le avisa")
    rechaza("AP010", lambda: Quien(estudiante().id, PANEL).filas("SELECT * FROM fn_admin_alert_recipients()"), "un estudiante pide esos correos")
    ingresar_admin()
    parametro("deuna_phone", "")


@seccion("Personal y último administrador (CP-73, CP-108)")
def _():
    rechaza("AP010", lambda: ADMIN.uno("SELECT id FROM fn_admin_set_user_active(%s, FALSE)", ADMIN.id), "desactivar al único administrador")
    for vuelta in range(5):
        correo = f"jefe{vuelta}{uuid.uuid4().hex[:8]}@gmail.com"
        otro = Quien(ADMIN.uno("SELECT id FROM fn_admin_create_user(%s, 'Otro Admin', 'ADMIN')", correo), PANEL)
        pareja = (ADMIN, otro)
        a_la_vez(2, lambda i, c: pareja[i].uno("SELECT id FROM fn_admin_set_user_active(%s, FALSE)", pareja[1 - i].id, con=c[PANEL]))
        activos = [r[0] for r in conexion(DUENO).execute("SELECT id FROM users WHERE role = 'ADMIN' AND is_active").fetchall()]
        igual(len(activos), 1, "dos administradores que se desactivan entre sí")
        dueno("UPDATE users SET is_active = TRUE WHERE id = %s RETURNING id", ADMIN.id)
        ingresar_admin()                                                 # desactivarlo cerró sus sesiones
        if otro.id in activos:
            ADMIN.uno("SELECT id FROM fn_admin_set_user_active(%s, FALSE)", otro.id)
    ana = estudiante(monedas=1)
    ADMIN.uno("SELECT id FROM fn_admin_set_user_active(%s, FALSE)", ana.id)
    rechaza("AP003", lambda: pedir(ana, Tienda(5)), "una cuenta desactivada pide")
    igual(PUERTA.uno("SELECT status FROM fn_auth_password_login_material(%s)", dueno("SELECT email FROM users WHERE id = %s", ana.id)), "INACTIVE",
          "y no puede entrar")


@seccion("Eliminar los datos de una cuenta (CP-29)")
def _():
    tienda = Tienda(20)
    correo = unico()
    ana = estudiante(correo, "Ana Borrada", monedas=1)
    tienda.caja()
    entregar(tienda, pedir(ana, tienda, cantidad=2))
    rechaza("AP013", lambda: ADMIN.uno("SELECT fn_anonymize_user(%s)", ana.id), "con saldo y sin nota")
    pendiente = pedir(ana, tienda, "DEUNA")
    rechaza("AP001", lambda: ADMIN.uno("SELECT fn_anonymize_user(%s, 'Prueba')", ana.id), "con un pago por revisar")
    ADMIN.uno("SELECT fn_reject_deuna_receipt(%s, FALSE)", pendiente)
    ADMIN.uno("SELECT fn_anonymize_user(%s, 'Prueba')", ana.id)
    igual(dueno("SELECT full_name || '|' || (google_sub IS NULL) || '|' || (email_key IS NULL) FROM users WHERE id = %s", ana.id),
          "Usuario eliminado|true|true", "sus datos")
    igual(dueno("SELECT count(*) FROM audit_log WHERE changes::text ILIKE %s OR detail::text ILIKE %s", f"%{correo}%", f"%{correo}%"), 0,
          "su correo en la bitácora")
    igual(dueno("SELECT count(*) FROM orders WHERE user_id = %s", ana.id), 2, "sus pedidos siguen en la contabilidad")
    otra = estudiante(correo, "Ana Nueva")
    ver(otra.id != ana.id, "el correo sirve para una cuenta nueva")


# ------------------------------------------------------------------------------------------------ más herramientas, para los casos del SRS que siguen


def digital(nombre, tipo, precio="1.00", **columnas):
    """Un producto que no se retira en el carrito."""
    datos = {"name": nombre, "price": precio, "unit_cost": 0, "type": tipo} | columnas
    return ADMIN.uno(f"INSERT INTO products ({', '.join(datos)}) VALUES ({', '.join(['%s'] * len(datos))}) RETURNING id", *datos.values())


def en_monedas(producto):
    return dueno("SELECT fn_line_unit_coins(%s)", producto)


def comprar_digital(quien, producto, pago="STORE_COIN", tienda=None, clave=None, con=None):
    """Lo digital no pide turno, salvo en efectivo, que se cobra en un carrito."""
    precio = en_monedas(producto) if pago == "STORE_COIN" else dueno("SELECT price FROM products WHERE id = %s", producto)
    captura = (f"https://img.invalid/{uuid.uuid4()}", hashlib.sha256(secrets.token_bytes(16)).hexdigest()) if pago == "DEUNA" else (None, None)
    return quien.uno(
        "SELECT id FROM fn_create_order(%s::payment_method_enum, %s::jsonb, %s, %s, %s, %s, %s)",
        pago,
        json.dumps([linea(producto, 1, precio, pago == "STORE_COIN")]),
        clave or uuid.uuid4().hex,
        tienda.turno if tienda else None,
        tienda.dia if tienda else None,
        *captura,
        con=con,
    )


def validar(pedido):
    return ADMIN.uno("SELECT status::text FROM fn_validate_deuna_payment(%s, %s)", pedido, "TX" + uuid.uuid4().hex[:12])


def codigo_de(pedido):
    return dueno("SELECT pickup_code FROM orders WHERE id = %s", pedido)


def vencer(*pedidos):
    """Pasa el plazo de retiro de esos pedidos y corre la tarea de cada 5 minutos."""
    sin_reglas("UPDATE orders SET pickup_until = now() - interval '1 minute' WHERE id = ANY (%s)", list(pedidos))
    TAREAS.filas("CALL sp_close_finished_shifts()")


def motivo(pedido):
    return dueno("SELECT status::text || ' ' || COALESCE(cancel_reason::text, '') FROM orders WHERE id = %s", pedido).strip()


def faltas(quien):
    return dueno("SELECT fn_missed_pickups(%s)", quien.id)


def ingreso(quien):
    """Un ingreso recién hecho con Google. Devuelve su número."""
    sub, correo = conexion(DUENO).execute("SELECT google_sub, email FROM users WHERE id = %s", (quien.id,)).fetchone()
    return PUERTA.uno("SELECT login_attempt_id FROM fn_auth_google_login(%s, %s, TRUE, 'Ana Prueba')", sub, correo)


def con_sesion(quien):
    """La misma persona en el canal del panel, con una sesión recién abierta. Como en Java, declara de qué familia es."""
    familia = uuid.uuid4()
    Quien(quien.id, PANEL).filas("INSERT INTO user_sessions (id, user_id, family_id, login_attempt_id, refresh_hash, expires_at)"
                                 " VALUES (%s, %s, %s, %s, %s, now() + interval '30 days')",
                                 uuid.uuid4(), quien.id, familia, ingreso(quien), secrets.token_hex(32))
    return Quien(quien.id, PANEL, familia)


def ingresar_admin():
    """El administrador entra otra vez y confirma su PIN: lo que piden las operaciones delicadas."""
    ADMIN.sesion = con_sesion(ADMIN).sesion
    if not ADMIN.uno("SELECT has_pin FROM fn_wallet_security_status(%s)", ADMIN.id):
        ADMIN.uno("SELECT fn_auth_set_pin(%s, %s)", ADMIN.id, HASH)
    ADMIN.uno("SELECT fn_auth_register_pin_success(%s)", ADMIN.id)


def habilitar(quien):
    """Otro administrador con todo confirmado, sin pasar por Google."""
    quien.sesion = uuid.uuid4()
    sin_reglas("INSERT INTO login_attempts (user_id, email_hash, method, success, session_family_id) VALUES (%s, repeat('a', 64), 'GOOGLE', TRUE, %s)",
               quien.id, quien.sesion)
    sin_reglas("INSERT INTO user_sessions (user_id, family_id, refresh_hash, expires_at) VALUES (%s, %s, %s, now() + interval '1 day')",
               quien.id, quien.sesion, secrets.token_hex(32))
    sin_reglas("INSERT INTO user_credentials (user_id, pin_hash, pin_updated_at, step_up_until, step_up_session)"
               " VALUES (%s, %s, now(), now() + interval '5 minutes', %s)", quien.id, HASH, quien.sesion)


def cedula():
    """Una cédula inventada que cumple el dígito verificador."""
    inicio = "100" + f"{secrets.randbelow(1_000_000):06d}"
    suma = sum(v - 9 if v > 9 else v for v in (int(c) * (2 if i % 2 == 0 else 1) for i, c in enumerate(inicio)))
    return inicio + str(-suma % 10)


CONSULTAS = MIGRACIONES.parent.parent / "reports/consultas_reportes.sql"


def reporte(nombre, **valores):
    """Una de las consultas con las que el backend arma los reportes, con el administrador como actor."""
    texto = CONSULTAS.read_text(encoding="utf-8").split(f"-- name: {nombre}\n")[1].split("\n-- name: ")[0].strip().rstrip(";")
    texto = re.sub(r"(?<![:\w]):([a-z_]+)", r"%(\1)s", texto.replace("%", "%%"))
    con = conexion(PANEL)
    con.execute("SELECT set_config('app.user_id', %s, false)", (str(ADMIN.id),))
    cursor = con.execute(texto, valores)
    columnas = [c.name for c in cursor.description]
    return [dict(zip(columnas, fila)) for fila in cursor.fetchall()]


def promocion(producto, monedas, **limites):
    """Una promoción vigente con ese producto."""
    nueva = ADMIN.uno(
        "INSERT INTO promotions (code, name, starts_at, ends_at, created_by) VALUES (%s, 'Prueba', now(), now() + interval '1 day', %s) RETURNING id",
        "P-" + uuid.uuid4().hex[:8].upper(),
        ADMIN.id,
    )
    ADMIN.uno(
        "INSERT INTO promotion_products (promotion_id, product_id, coin_price, max_units_per_user, max_units_total) VALUES (%s, %s, %s, %s, %s) RETURNING id",
        nueva,
        producto,
        monedas,
        limites.get("por_persona"),
        limites.get("en_total"),
    )
    return nueva


def temporada():
    """La temporada del Pase en curso. La primera vez la empieza hoy."""
    if not dueno("SELECT fn_pass_season_id()"):
        ADMIN.uno("SELECT id FROM fn_admin_schedule_pass_season((SELECT id FROM pass_seasons WHERE number = 1), %s)", HOY)
    return dueno("SELECT fn_pass_season_id()")


JUEGOS = ("parejas", "bloques", "obstaculos")


def encender(*juegos):
    ADMIN.filas("UPDATE games SET is_active = code = ANY (%s) WHERE is_active <> (code = ANY (%s))", list(juegos), list(juegos))


def nivel(juego, cual, **cambios):
    """Cambia las reglas de un nivel y devuelve las que tenía, para dejarlo igual."""
    campos = ", ".join(cambios)
    antes = ADMIN.fila(f"SELECT {campos} FROM game_levels WHERE game_code = %s AND level = %s::game_level_enum", juego, cual)
    ADMIN.filas(
        f"UPDATE game_levels SET {', '.join(c + ' = %s' for c in cambios)} WHERE game_code = %s AND level = %s::game_level_enum", *cambios.values(), juego, cual
    )
    return dict(zip(cambios, antes))


def empezar(quien, juego="parejas", cual=None, con=None):
    return quien.uno("SELECT id FROM fn_game_start(%s, %s, %s::game_level_enum)", quien.id, juego, cual, con=con)


def pasaron(partida, segundos):
    sin_reglas("UPDATE game_sessions SET started_at = started_at - make_interval(secs => %s) WHERE id = %s", segundos, partida)


def terminar(quien, partida, gana=True, puntaje=None, quedan=1, detalle=None, con=None):
    """Sin puntaje, la meta de su nivel."""
    if puntaje is None:
        puntaje = max(dueno("SELECT goal_score FROM game_sessions WHERE id = %s", partida), 100)
    fila = quien.fila(
        "SELECT won, status::text, reward_store_coin::float, unlocked_level::text, bonus_product_id, flagged, hearts_left, score"
        " FROM fn_game_finish(%s, %s, %s, %s, %s, %s::jsonb)",
        partida,
        quien.id,
        gana,
        puntaje,
        quedan,
        detalle,
        con=con,
    )
    return dict(zip(("gana", "estado", "monedas", "abre", "extra", "marcada", "quedan", "puntaje"), fila))


def ronda(quien, juego="parejas", cual=None, gana=True, puntaje=None, quedan=None):
    """Una ronda completa: se empieza, pasa el tiempo del nivel y se termina."""
    partida = empezar(quien, juego, cual)
    pasaron(partida, dueno("SELECT round_seconds FROM game_sessions WHERE id = %s", partida))
    return terminar(quien, partida, gana, puntaje, (1 if gana else 0) if quedan is None else quedan) | {"id": partida}


def puede_ganar(quien):
    """Cuánto TiendaCoin le falta por ganar hoy jugando, como lo ve la PWA."""
    return float(quien.uno("SELECT DISTINCT coins_left_today FROM fn_get_games()"))


def mover_partidas(dias, quienes, juegos=JUEGOS):
    """Como si lo jugado hubiera sido hace esos días. Quedan en otra semana: el puntaje de esta vuelve a cero."""
    sin_reglas(
        "UPDATE game_sessions SET started_at = started_at - make_interval(days => %s), expires_at = expires_at - make_interval(days => %s),"
        " finished_at = finished_at - make_interval(days => %s) WHERE user_id = ANY (%s) AND game_code = ANY (%s) AND status <> 'STARTED'",
        dias,
        dias,
        dias,
        [q.id for q in quienes],
        list(juegos),
    )
    sin_reglas(
        "UPDATE user_game_progress SET hearts_day = hearts_day - %s, week_score = 0, week_level = NULL, week_score_at = NULL"
        " WHERE user_id = ANY (%s) AND game_code = ANY (%s)",
        dias,
        [q.id for q in quienes],
        list(juegos),
    )


def otro_dia(quien):
    """Vuelven los corazones gratis, las partidas y el tope de monedas del día."""
    mover_partidas(98, [quien])
    sin_reglas("UPDATE coin_ledger SET created_at = created_at - interval '98 days' WHERE user_id = %s AND reason = 'GAME_REWARD'", quien.id)


def corazones(quien, juego="parejas"):
    """Los gratis que le quedan hoy y los extra."""
    return quien.fila("SELECT hearts - extra_hearts, extra_hearts FROM fn_get_games() WHERE game_code = %s", juego)


def avance(quien, juego="parejas"):
    return (
        conexion(DUENO)
        .execute("SELECT unlocked_level::text, win_streak FROM user_game_progress WHERE user_id = %s AND game_code = %s", (quien.id, juego))
        .fetchone()
    )


def dar_corazones(quien, cuantos, juego="parejas", clave=None, con=None):
    return ADMIN.uno("SELECT fn_admin_wallet_adjust(%s, 'HEARTS', %s, 'Prueba', %s, %s)", quien.id, cuantos, clave, juego, con=con)


# ------------------------------------------------------------------------------------------------ cuentas y sesiones


@seccion("Cuentas, cédula y PIN (CP-02, CP-04, CP-118, CP-147, CP-149, CP-151)")
def _():
    correo, sub = unico(), uuid.uuid4().hex
    entrar = "SELECT status, user_id FROM fn_auth_google_login(%s, %s, TRUE, 'Ana Prueba')"
    primero = PUERTA.fila(entrar, sub, correo)
    igual(PUERTA.fila(entrar, sub, correo), primero, "el mismo usuario de Google entra otra vez")
    igual(PUERTA.uno("SELECT status FROM fn_auth_google_login(%s, %s, TRUE, 'Otra')", uuid.uuid4().hex, correo), "CONFLICT", "otra cuenta de Google con ese correo")
    igual(dueno("SELECT count(*) FROM users WHERE lower(email) = %s", correo), 1, "una sola cuenta")
    correo, sub = unico(), uuid.uuid4().hex
    salidas = a_la_vez(6, lambda i, c: PUERTA.fila(entrar, sub, correo, con=c[PANEL]))
    igual((len({s[1] for s in salidas}), {s[0] for s in salidas}), (1, {"OK"}), f"el primer ingreso, 6 veces a la vez ({salidas})")

    ana = Quien(primero[1])
    poner = "UPDATE users SET cedula = %s WHERE id = %s RETURNING cedula"
    buena = cedula()
    for mala in (buena[:9] + str((int(buena[9]) + 1) % 10), "99" + buena[2:], buena[:9], buena[:8] + "AB"):
        rechaza("23514", lambda: ana.uno(poner, mala, ana.id), f"la cédula {mala}")
    igual(ana.uno(poner, buena, ana.id), buena, "una cédula correcta")
    otra = estudiante()
    rechaza("23505", lambda: otra.uno(poner, buena, otra.id), "la cédula de otra persona")
    for malo in ("sin-arroba", "a@b", "dos @espacios.com"):
        rechaza(("AP007", "23514"), lambda: registrar(malo), f"el correo {malo}")

    # Ocho registros a la vez con el mismo correo: una cuenta, un enlace vivo, y la contraseña la pone quien lo abre.
    correo = unico("ejemplo.com")
    salidas = a_la_vez(8, lambda i, c: PUERTA.fila("SELECT user_id, verify_token FROM fn_auth_register_local(%s, 'Ana Prueba')", correo, con=c[PANEL]))
    cuentas = {s[0] for s in salidas if isinstance(s, tuple) and s[0]}
    igual(len(cuentas), 1, f"8 registros a la vez con un correo ({salidas})")
    igual(dueno("SELECT count(*) FROM auth_tokens WHERE user_id = %s AND used_at IS NULL AND revoked_at IS NULL", cuentas.pop()), 1, "queda un solo enlace vivo")

    # El primer PIN pide un ingreso reciente; un intento fallido no lo es.
    leo = estudiante()
    cuenta = con_sesion(leo)
    sin_reglas("UPDATE login_attempts SET created_at = created_at - interval '1 hour' WHERE user_id = %s", leo.id)
    rechaza("AP018", lambda: cuenta.uno("SELECT fn_auth_set_pin(%s, %s)", leo.id, HASH), "el primer PIN con una sesión vieja")
    PUERTA.fila("SELECT * FROM fn_auth_register_login_failure(%s)", dueno("SELECT email FROM users WHERE id = %s", leo.id))
    rechaza("AP018", lambda: cuenta.uno("SELECT fn_auth_set_pin(%s, %s)", leo.id, HASH), "el primer PIN tras un ingreso fallido")
    otra = con_sesion(leo)
    rechaza("AP018", lambda: cuenta.uno("SELECT fn_auth_set_pin(%s, %s)", leo.id, HASH), "ingresar en otro teléfono no habilita la sesión vieja")
    cuenta = otra
    cuenta.uno("SELECT fn_auth_set_pin(%s, %s)", leo.id, HASH)
    igual(cuenta.uno("SELECT has_pin FROM fn_wallet_security_status(%s)", leo.id), True, "tras ingresar de nuevo")

    # Google no une solo un correo de otro proveedor: hay que escribir antes la contraseña.
    correo, sub = unico("ejemplo.com"), uuid.uuid4().hex
    eva = Quien(confirmar(registrar(correo)[1]), PANEL)
    intento = PUERTA.uno("SELECT login_attempt_id FROM fn_auth_register_login_success(%s)", eva.id)
    eva.sesion = uuid.uuid4()
    eva.filas("INSERT INTO user_sessions (id, user_id, family_id, login_attempt_id, refresh_hash, expires_at)"
              " VALUES (%s, %s, %s, %s, %s, now() + interval '30 days')", uuid.uuid4(), eva.id, eva.sesion, intento, secrets.token_hex(32))
    sin_reglas("UPDATE login_attempts SET created_at = created_at - interval '1 hour' WHERE user_id = %s", eva.id)
    igual(
        PUERTA.uno("SELECT status FROM fn_auth_google_login(%s, %s, TRUE, 'Eva')", sub, correo), "LINK_REQUIRED", "ingresar con Google y un correo de otro proveedor"
    )
    unir = lambda: eva.uno("SELECT fn_auth_link_google(%s, %s, %s, TRUE)", eva.id, sub, correo)
    rechaza("AP018", unir, "unir Google sin escribir la contraseña")
    PUERTA.fila("SELECT * FROM fn_auth_register_login_success(%s)", eva.id)
    rechaza("AP018", unir, "unirla desde esta sesión porque escribió su contraseña en otro equipo")
    eva.fila("SELECT * FROM fn_auth_register_login_success(%s)", eva.id)
    unir()
    igual(PUERTA.fila(entrar, sub, correo), ("OK", eva.id), "ya unida, entra con Google")
    PUERTA.uno("SELECT token FROM fn_auth_request_link(%s, 'PASSWORD_RESET')", correo)
    ADMIN.uno("SELECT id FROM fn_admin_set_user_role(%s, 'ADMIN')", eva.id)
    igual(PUERTA.uno("SELECT status FROM fn_auth_password_login_material(%s)", correo), "GOOGLE_ONLY", "un administrador no entra con contraseña")
    igual(dueno("SELECT password_hash FROM user_credentials WHERE user_id = %s", eva.id), None, "el ascendido pierde su contraseña")
    igual(dueno("SELECT count(*) FROM auth_tokens WHERE user_id = %s AND used_at IS NULL AND revoked_at IS NULL", eva.id), 0, "y sus enlaces")
    ver(PUERTA.uno("SELECT token FROM fn_auth_request_link(%s, 'PASSWORD_RESET')", correo) is None, "no puede pedir otra contraseña")
    igual(PUERTA.uno("SELECT status FROM fn_auth_google_login(%s, %s, TRUE, 'Eva')", sub, correo), "OK", "y entra con Google")
    ADMIN.uno("SELECT id FROM fn_admin_set_user_role(%s, 'STUDENT')", eva.id)

    for clave, valor in (("default_avatar_items", "no_existe"), ("google_allowed_domains", "sin punto")):
        rechaza("AP016", lambda: parametro(clave, valor), f"{clave} = {valor}")
    rechaza("23514", lambda: digital("Raro", "PHYSICAL", "NaN"), "un precio que no es un número")
    rechaza(
        ("AP013", "23514"), lambda: ADMIN.uno("SELECT fn_coin_admin_adjust(%s, 'NaN', 'Prueba', 'ADMIN_GRANT')", leo.id), "regalar una cantidad que no es un número"
    )


@seccion("Panel abierto: permisos y monedas (CP-185)")
def _():
    correo = unico()
    ana, vende, antiguo = estudiante(), vendedor(Tienda(1).carrito), estudiante()
    ADMIN.uno("SELECT id FROM fn_admin_set_user_role(%s, 'ADMIN')", antiguo.id)
    ADMIN.uno("SELECT id FROM fn_admin_set_user_active(%s, FALSE)", antiguo.id)
    delicadas = {
        "crear un administrador": lambda: ADMIN.uno("SELECT id FROM fn_admin_create_user(%s, 'Otro Admin', 'ADMIN')", correo),
        "crear un vendedor": lambda: ADMIN.uno("SELECT id FROM fn_admin_create_user(%s, 'Otro Vende')", correo),
        "ascender a alguien": lambda: ADMIN.uno("SELECT id FROM fn_admin_set_user_role(%s, 'ADMIN')", ana.id),
        "reactivar a un administrador anterior": lambda: ADMIN.uno("SELECT id FROM fn_admin_set_user_active(%s, TRUE)", antiguo.id),
        "regalar monedas": lambda: ADMIN.uno("SELECT fn_coin_admin_adjust(%s, 5000, 'Prueba', 'ADMIN_GRANT')", ana.id),
        "imprimir monedas": lambda: ADMIN.uno("SELECT fn_generate_physical_codes(NULL, 1, 1, NULL, 1, 'PANEL', 5000)"),
        "apagar el PIN de los pagos": lambda: parametro("wallet_pin_required", "false"),
        "cambiar un premio": lambda: parametro("cashback_pct", 10),
        "eliminar una cuenta": lambda: ADMIN.uno("SELECT fn_anonymize_user(%s, 'Prueba')", ana.id),
    }
    sin_reglas("UPDATE login_attempts SET created_at = created_at - interval '1 hour' WHERE user_id = %s", ADMIN.id)
    try:
        for que, hacer in delicadas.items():
            rechaza("AP018", hacer, f"{que} con un panel que quedó abierto")
        igual((dueno("SELECT count(*) FROM users WHERE email = %s", correo), saldo(ana)), (0, 0.0), "no quedó nada hecho")
        igual(dueno("SELECT count(*) FROM physical_codes WHERE code LIKE 'PANEL-%%'"), 0, "ni un código con monedas")
        rechaza("AP010", lambda: parametro("spin_sales_enabled", "true"), "un parámetro bloqueado dice que está bloqueado, no que falta el PIN")
        rechaza("AP016", lambda: parametro("cashback_pct", 1000), "y un valor fuera de rango, que no se admite")
        parametro("pickup_grace_minutes", parametro("pickup_grace_minutes", 20))
        ver(True, "lo que no mueve dinero ni seguridad no espera")
        ADMIN.uno("SELECT id FROM fn_admin_set_user_active(%s, FALSE)", vende.id)
        ADMIN.uno("SELECT id FROM fn_admin_set_user_active(%s, FALSE)", ana.id)
        ADMIN.uno("SELECT id FROM fn_admin_set_user_active(%s, TRUE)", ana.id)
        ver(True, "desactivar a cualquiera y reactivar a un estudiante no espera")
        rechaza("AP010", lambda: Quien(ana.id, PANEL).uno("SELECT id FROM fn_admin_create_user(%s, 'X', 'ADMIN')", correo), "un estudiante recién ingresado")
    finally:
        ingresar_admin()
    ADMIN.uno("SELECT fn_coin_admin_adjust(%s, 1, 'Prueba', 'ADMIN_GRANT')", ana.id)
    igual(saldo(ana), 1.0, "tras ingresar otra vez sí se puede")
    ADMIN.uno("SELECT id FROM fn_admin_set_user_role(%s, 'STUDENT')", antiguo.id)
    rechaza(("AP010", "42501"), lambda: ana.uno("SELECT fn_assert_recent_login('x')"), "la comprobación es interna")


@seccion("Sesiones y bloqueos que crecen (CP-70, CP-148)")
def _():
    ana, eva = estudiante(), estudiante()
    en_panel = Quien(ana.id, PANEL)
    abrir = (
        "INSERT INTO user_sessions (id, user_id, family_id, login_attempt_id, refresh_hash, expires_at)"
        " VALUES (%s, %s, %s, %s, %s, now() + interval '365 days') RETURNING id"
    )
    huella = lambda: secrets.token_hex(32)
    nueva = lambda intento, dueno_=ana, familia=None, clave=None: en_panel.uno(abrir, uuid.uuid4(), dueno_.id, familia or uuid.uuid4(), intento, clave or huella())
    rechaza("AP020", lambda: nueva(None), "una sesión sin ingreso")
    viejo = ingreso(ana)
    sin_reglas("UPDATE login_attempts SET created_at = created_at - interval '3 minutes' WHERE id = %s", viejo)
    rechaza("AP020", lambda: nueva(viejo), "una sesión con un ingreso viejo")
    rechaza(("AP020", "42501"), lambda: nueva(ingreso(eva), eva), "una sesión a nombre de otra")
    intento, clave, familia = ingreso(ana), huella(), uuid.uuid4()
    sesion = nueva(intento, familia=familia, clave=clave)
    rechaza(("AP020", "23505"), lambda: nueva(intento), "el mismo ingreso para dos sesiones")
    ver(dueno("SELECT expires_at <= now() + interval '30 days' FROM user_sessions WHERE id = %s", sesion), "se recorta a 30 días")

    # Lo que hace SessionService al renovar, diez veces a la vez con el mismo token.
    def renovar(i, c):
        con = c[PANEL]
        with con.transaction():
            fila = PUERTA.fila("SELECT id, family_id, user_id FROM fn_session_lookup(%s)", clave, con=con)
            abierta = en_panel.uno("SELECT id FROM user_sessions WHERE family_id = %s AND rotated_at IS NULL AND revoked_at IS NULL", fila[1], con=con)
            siguiente = uuid.uuid4()
            en_panel.filas("UPDATE user_sessions SET rotated_at = now(), replaced_by = %s WHERE id = %s", siguiente, abierta, con=con)
            return en_panel.uno(abrir, siguiente, ana.id, fila[1], None, huella(), con=con)

    salidas = a_la_vez(10, renovar)
    igual([s for s in salidas if isinstance(s, str)], [], "10 renovaciones a la vez")
    vivas = "SELECT count(*) FROM user_sessions WHERE family_id = %s AND rotated_at IS NULL AND revoked_at IS NULL"
    igual(dueno(vivas, familia), 1, "queda una sola sesión viva")
    viva = dueno("SELECT id FROM user_sessions WHERE family_id = %s AND rotated_at IS NULL", familia)
    en_panel.filas("UPDATE user_sessions SET revoked_at = now(), revoke_reason = 'TOKEN_REUSE' WHERE id = %s", viva)
    igual(dueno("SELECT count(*) FROM audit_log WHERE action = 'REFRESH_TOKEN_REUSE' AND subject_user_id = %s", ana.id), 1, "el reuso queda en la bitácora")
    rechaza("AP002", lambda: en_panel.filas("UPDATE user_sessions SET revoked_at = NULL WHERE id = %s", viva), "revivir una sesión")
    otra = nueva(ingreso(ana))
    ADMIN.uno("SELECT id FROM fn_admin_set_user_active(%s, FALSE)", ana.id)
    ver(dueno("SELECT revoked_at IS NOT NULL FROM user_sessions WHERE id = %s", otra), "desactivar la cuenta cierra sus sesiones")

    # Cada bloqueo dura el doble, hasta una hora; insistir no lo alarga y solo el primero envía un correo.
    correo = unico("ejemplo.com")
    cuenta = confirmar(registrar(correo)[1])
    fallar = lambda: PUERTA.fila("SELECT attempts_left, locked, unlock_token IS NOT NULL FROM fn_auth_register_login_failure(%s)", correo)
    minutos = "SELECT round(extract(epoch FROM password_locked_until - now()) / 60)::int FROM user_credentials WHERE user_id = %s"
    pasa = lambda: sin_reglas("UPDATE user_credentials SET password_locked_until = now() - interval '1 second' WHERE user_id = %s", cuenta)
    duran, enlaces = [], []
    for _ in range(6):
        enlaces.append([fallar() for _ in range(3)][-1][2])
        duran.append(dueno(minutos, cuenta))
        igual(fallar(), (0, True, False), "fallar estando bloqueada")
        igual(dueno(minutos, cuenta), duran[-1], "no alarga el plazo")
        pasa()
    igual(duran, [5, 10, 20, 40, 60, 60], "minutos de cada bloqueo")
    igual(enlaces, [True] + [False] * 5, "solo el primero envía un enlace")
    igual(PUERTA.uno("SELECT status FROM fn_auth_password_login_material(%s)", correo), "OK", "vencido el plazo se levanta solo")
    PUERTA.fila("SELECT * FROM fn_auth_register_login_success(%s)", cuenta)
    [fallar() for _ in range(3)]
    igual(dueno(minutos, cuenta), 5, "un ingreso correcto reinicia la serie")
    pasa()
    sin_reglas("UPDATE user_credentials SET password_lock_level = 4, password_locked_at = now() - interval '25 hours' WHERE user_id = %s", cuenta)
    [fallar() for _ in range(3)]
    igual(dueno(minutos, cuenta), 5, "un día sin fallos, también")
    correo = unico()
    leo = Quien(confirmar(registrar(correo)[1]))
    igual([fallar() for _ in range(3)][-1][1], True, "la contraseña de una cuenta de Gmail, bloqueada")
    igual(PUERTA.fila("SELECT status, user_id FROM fn_auth_google_login(%s, %s, TRUE, 'Leo')", uuid.uuid4().hex, correo), ("OK", leo.id), "con Google entra igual")


# ------------------------------------------------------------------------------------------------ pedidos, pagos y turnos


@seccion("Lo que se vende y a quién (CP-06, CP-14, CP-17, CP-34, CP-35, CP-43, CP-53, CP-59)")
def _():
    tienda = Tienda(50)
    ADMIN.filas("UPDATE games SET is_active = TRUE WHERE code = 'parejas'")
    rechaza("23P01", lambda: tienda.franja(tienda.dia, inicio="10:00", fin="11:00"), "una franja que se cruza con otra del mismo carrito")
    tienda.caja()
    ana, vende = estudiante(monedas=5), vendedor(tienda.carrito)
    numero = cedula()
    ana.filas("UPDATE users SET cedula = %s WHERE id = %s", numero, ana.id)
    corazones = digital("Corazones", "DIGITAL_HEART", digital_amount=3, game_code="parejas")
    pedido = comprar_digital(ana, corazones, "DEUNA")
    validar(pedido)
    igual(estado(pedido), "DELIVERED", "lo digital se entrega al validar el pago")
    igual(dueno("SELECT hearts FROM user_game_progress WHERE user_id = %s AND game_code = 'parejas'", ana.id), 3, "y llegan sus corazones")

    pedido = pedir(ana, tienda)
    vista = vende.fila("SELECT customer_cedula_masked, amount_to_collect FROM vw_vendor_active_orders WHERE order_id = %s", pedido)
    ver(vista and vista[0].endswith(numero[-4:]) and numero not in vista[0] and numero[:6] not in vista[0], f"el vendedor ve la cédula enmascarada ({vista})")
    igual(vende.uno("SELECT order_id FROM fn_vendor_find_orders(%s)", numero), pedido, "y encuentra el pedido con ella")
    igual(ADMIN.uno("SELECT customer_cedula FROM vw_admin_orders_audit WHERE order_id = %s", pedido), numero, "el administrador ve la cédula completa")
    igual([Quien(vende.id, canal).uno("SELECT count(*) FROM vw_admin_orders_audit") for canal in (COMUN, PANEL)], [0, 0], "un vendedor no ve filas en la auditoría")

    invitado = Quien()
    rechaza("AP007", lambda: comprar_digital(invitado, corazones, "DEUNA"), "un invitado compra algo digital")
    rechaza("AP014", lambda: comprar_digital(invitado, corazones), "un invitado paga con TiendaCoin")
    igual(invitado.uno("SELECT count(*) FROM fn_get_digital_catalog()"), 0, "el catálogo digital de un invitado")

    giros = digital("Giros", "DIGITAL_SPIN", digital_amount=3)
    tipos = lambda: {f[0] for f in ana.filas("SELECT product_id FROM fn_get_digital_catalog()")}
    eva = estudiante(monedas=5)
    for pago in ("DEUNA", "CASH", "STORE_COIN"):
        rechaza("AP014", lambda: comprar_digital(eva, giros, pago, tienda), f"comprar giros con {pago}")
    ver(giros not in tipos() and corazones in tipos(), "el catálogo no ofrece giros")
    parametro("heart_sales_enabled", "false")
    try:
        for pago in ("DEUNA", "CASH"):
            rechaza("AP014", lambda: comprar_digital(eva, corazones, pago, tienda), f"corazones con {pago} y la venta apagada")
        igual(
            ana.fila("SELECT money_allowed, coin_price IS NOT NULL FROM fn_get_digital_catalog() WHERE product_id = %s", corazones),
            (False, True),
            "se ofrecen solo en TiendaCoin",
        )
        igual(estado(comprar_digital(ana, corazones)), "DELIVERED", "y con TiendaCoin se compran")
    finally:
        parametro("heart_sales_enabled", "true")

    devolver = lambda cual, como: ADMIN.uno("SELECT status::text FROM fn_register_refund(%s, 'Recibo 1', %s)", cual, como)
    pagado = pedir(ana, tienda, "DEUNA")
    validar(pagado)
    ADMIN.uno("SELECT fn_cancel_order(%s, 'OUT_OF_STOCK')", pagado)
    antes = saldo(ana)
    rechaza(("AP007", "23514"), lambda: devolver(pagado, "STORE_COIN"), "devolver una transferencia en TiendaCoin")
    devolver(pagado, "CASH")
    igual(
        (dueno("SELECT refund_method::text || ' ' || refund_reference FROM orders WHERE id = %s", pagado), saldo(ana)),
        ("CASH Recibo 1", antes),
        "devuelta en efectivo, con recibo y sin tocar monedas",
    )
    ana.uno("SELECT fn_cancel_order(%s)", pedido)
    rechaza("AP001", lambda: devolver(pedido, "CASH"), "devolver un pedido en efectivo que no se cobró")

    olvidado = comprar_digital(ana, corazones, "DEUNA")
    TAREAS.filas("CALL sp_close_finished_shifts()")
    igual(estado(olvidado), "PENDING_VERIFICATION", "antes de 48 horas sigue por validar")
    sin_reglas("UPDATE orders SET created_at = now() - interval '49 hours' WHERE id = %s", olvidado)
    TAREAS.filas("CALL sp_close_finished_shifts()")
    igual(motivo(olvidado), "CANCELLED NOT_VERIFIED_IN_TIME", "digital sin validar en 48 horas")
    igual(ADMIN.uno("SELECT count(*) FROM vw_admin_pending_refunds WHERE order_id = %s", olvidado), 1, "y queda por revisar para devolución")


@seccion("El total y las cantidades (CP-09, CP-112, CP-115, CP-123)")
def _():
    tienda = Tienda(100)
    con = conectar(DUENO)
    crear = (
        "INSERT INTO orders (id, user_id, cart_id, location_id, schedule_id, service_date, total_amount, payment_method, status, request_key)"
        " VALUES (%s, %s, %s, %s, %s, %s, 1.00, 'CASH', 'PENDING_CASH', %s)"
    )
    ana = estudiante()

    def sin_lineas():
        with con.transaction():
            con.execute(crear, (uuid.uuid4(), ana.id, tienda.carrito, tienda.escuela, tienda.turno, tienda.dia, uuid.uuid4().hex))

    rechaza(("AP007", "23514"), sin_lineas, "confirmar un pedido sin líneas")
    con.close()
    pedido = pedir(ana, tienda)
    rechaza(("AP002", "AP007", "23514"), lambda: dueno("UPDATE orders SET total_amount = 9 WHERE id = %s", pedido), "un total que no cuadra, aun como propietario")
    ana.uno("SELECT fn_cancel_order(%s)", pedido)

    # El tope de unidades por pedido, de un cliente que ya retiró alguna compra.
    otro = tienda.nuevo_producto(100)
    ana = con_compra(tienda)
    rechaza("AP013", lambda: pedir(ana, tienda, cantidad=21), "21 unidades en una línea")
    rechaza("AP013", lambda: pedir(ana, tienda, lineas=[linea(tienda.producto, 11), linea(otro, 10)]), "21 unidades en dos líneas")
    pedido = pedir(ana, tienda, cantidad=20)
    agregar = lambda cual, producto: ana.uno("SELECT fn_add_order_item(%s, %s::jsonb)", cual, json.dumps(linea(producto)))
    rechaza("AP013", lambda: agregar(pedido, otro), "agregar la 21")
    ana.uno("SELECT fn_cancel_order(%s)", pedido)
    antes = parametro("student_max_units", "5")
    try:
        rechaza("AP013", lambda: pedir(ana, tienda, cantidad=6), "con el tope en 5")
        ADMIN.uno("SELECT fn_admin_grant_reward(%s, %s, 1, 'Prueba')", ana.id, otro)
        premio = dueno("SELECT id FROM user_rewards WHERE user_id = %s", ana.id)
        regalo = {"product_id": str(otro), "quantity": 1, "reward_id": str(premio)}
        pedido = pedir(ana, tienda, lineas=[linea(tienda.producto, 5), regalo])
        igual(float(dueno("SELECT total_amount FROM orders WHERE id = %s", pedido)), 5.0, "el premio no cuenta en el tope ni se cobra")
    finally:
        parametro("student_max_units", antes)

    # Vencido el plazo, ni el estudiante ni el vendedor lo anulan: se cuenta la falta.
    vende = vendedor(tienda.carrito)
    quitar = lambda quien: quien.uno("SELECT fn_remove_order_item((SELECT id FROM order_items WHERE order_id = %s AND NOT is_free_reward))", pedido)
    sin_reglas("UPDATE orders SET pickup_until = now() - interval '1 minute' WHERE id = %s", pedido)
    for quien, nombre in ((ana, "el estudiante"), (vende, "el vendedor")):
        rechaza(("AP012", "AP010"), lambda: quien.uno("SELECT fn_cancel_order(%s)", pedido), f"vencido, {nombre} lo anula")
        rechaza(("AP012", "AP010"), lambda: quitar(quien), f"vencido, {nombre} le quita productos")
    TAREAS.filas("CALL sp_close_finished_shifts()")
    igual((estado(pedido), faltas(ana)), ("ABANDONED", 1), "la falta se cuenta")
    otro_pedido = pedir(ana, tienda)
    sin_reglas("UPDATE orders SET pickup_until = now() - interval '1 minute' WHERE id = %s", otro_pedido)
    ADMIN.uno("SELECT fn_cancel_order(%s, 'ADMIN')", otro_pedido)
    igual((estado(otro_pedido), faltas(ana)), ("CANCELLED", 1), "el administrador sí lo anula, sin falta")

    # Con la caja cerrada no se cobra nada más, pero un premio se retira igual.
    corta = Tienda(20)
    for monto in (None, -1):
        rechaza("AP013", lambda: ADMIN.uno("SELECT id FROM fn_open_cash_session(%s, %s)", corta.turno, monto), f"abrir la caja con {monto}")
    caja = corta.caja()
    eva = estudiante()
    ADMIN.uno("SELECT fn_admin_grant_reward(%s, %s, 1, 'Prueba')", eva.id, corta.producto)
    premio = dueno("SELECT id FROM user_rewards WHERE user_id = %s", eva.id)
    retiro = pedir(eva, corta, lineas=[{"product_id": str(corta.producto), "quantity": 1, "reward_id": str(premio)}])
    for contado in (None, -1):
        rechaza("AP013", lambda: cerrar(caja, contado), f"cerrar la caja con {contado}")
    sin_reglas(
        "UPDATE cash_sessions SET app_cash_amount = 0, direct_sales_amount = 0, counted_amount = 0, closed_by = opened_by, closed_at = now() WHERE id = %s", caja
    )
    rechaza(
        "AP012", lambda: eva.uno("SELECT fn_add_order_item(%s, %s::jsonb)", retiro, json.dumps(linea(corta.producto))), "agregar algo por cobrar con la caja cerrada"
    )
    igual(entregar(corta, retiro), "DELIVERED", "el premio se retira")


@seccion("Toda entrega lleva el código (CP-186)")
def _():
    tienda = Tienda(100)
    tienda.caja()
    vende, ana = vendedor(tienda.carrito), estudiante(monedas=5)
    numero = cedula()
    ana.filas("UPDATE users SET cedula = %s WHERE id = %s", numero, ana.id)
    sin_codigo = lambda cual: vende.uno("SELECT status::text FROM fn_dispatch_order(%s)", cual)
    con_codigo = lambda cual, cod: vende.uno("SELECT status::text FROM fn_dispatch_order(%s, %s)", cual, cod)

    transferencia, monedas = pedir(ana, tienda, "DEUNA"), pedir(ana, tienda, "STORE_COIN")
    validar(transferencia)
    igual(vende.uno("SELECT count(*) FROM fn_vendor_find_orders(%s)", numero), 2, "la cédula encuentra sus pedidos")
    for cual, nombre in ((transferencia, "DeUna"), (monedas, "TiendaCoin")):
        texto = rechaza("AP007", lambda: sin_codigo(cual), f"entregar sin código lo pagado con {nombre}")
        ver("código" in texto, "el mensaje dice qué pedir")
        rechaza(("AP007", "AP010"), lambda: con_codigo(cual, "ZZZZZZZZ"), f"con un código inventado ({nombre})")
        rechaza(("AP007", "AP010"), lambda: con_codigo(cual, numero), f"con la cédula en lugar del código ({nombre})")
    rechaza(("AP007", "AP010"), lambda: con_codigo(transferencia, codigo_de(monedas)), "con el código de otro pedido")
    igual(con_codigo(transferencia, codigo_de(transferencia)), "DELIVERED", "con su código secreto")
    igual(
        vende.uno("SELECT status::text FROM fn_dispatch_order(p_code => %s)", dueno("SELECT qr_token FROM orders WHERE id = %s", monedas)), "DELIVERED", "con su QR"
    )

    invitado = pedir(Quien(), tienda, "DEUNA")
    validar(invitado)
    rechaza("AP007", lambda: sin_codigo(invitado), "lo de un invitado, sin código")
    igual(con_codigo(invitado, codigo_de(invitado)), "DELIVERED", "lo de un invitado, con su código")

    efectivo = pedir(ana, tienda)
    otro = pedir(estudiante(), tienda)
    texto = rechaza("AP007", lambda: sin_codigo(efectivo), "lo que se cobra en la entrega, sin código")
    ver("código" in texto, "el mensaje dice qué pedir")
    rechaza(("AP007", "AP010"), lambda: con_codigo(efectivo, codigo_de(otro)), "cobrarle a uno el pedido de otro")
    rechaza(("AP007", "AP010"), lambda: con_codigo(efectivo, numero), "en efectivo, con la cédula en lugar del código")
    igual(con_codigo(efectivo, codigo_de(efectivo)), "DELIVERED", "en efectivo, con su código")
    ADMIN.uno("SELECT fn_admin_grant_reward(%s, %s, 1, 'Prueba')", ana.id, tienda.producto)
    premio = dueno("SELECT id FROM user_rewards WHERE user_id = %s AND status = 'AVAILABLE'", ana.id)
    retiro = pedir(ana, tienda, lineas=[{"product_id": str(tienda.producto), "quantity": 1, "reward_id": str(premio)}])
    rechaza("AP007", lambda: sin_codigo(retiro), "un premio, que tampoco se cobra, sin código")
    igual(con_codigo(retiro, codigo_de(retiro)), "DELIVERED", "un premio con su código")

    perdido = pedir(ana, tienda, "STORE_COIN")
    igual(entregar(tienda, perdido), "DELIVERED", "si perdió el teléfono, lo entrega el administrador")
    igual(
        dueno(
            "SELECT count(*) FROM audit_log WHERE action = 'DISPATCHED_WITHOUT_CODE' AND actor_id = %s"
            " AND detail::text LIKE '%%' || (SELECT order_code FROM orders WHERE id = %s) || '%%'",
            ADMIN.id,
            perdido,
        ),
        1,
        "y queda en la bitácora",
    )


@seccion("Feriados, franjas y plazos (CP-05, CP-19, CP-91, CP-95, CP-114)")
def _():
    tienda = Tienda(100)
    ana, eva, vende = estudiante(monedas=5), estudiante(), vendedor(tienda.carrito)
    efectivo, pagado = pedir(ana, tienda), pedir(eva, tienda, "DEUNA")
    validar(pagado)
    plazo = lambda cual: dueno("SELECT pickup_until FROM orders WHERE id = %s", cual)
    antes, stock = plazo(pagado), tienda.stock()
    feriado = "INSERT INTO service_exceptions (service_day, location_id, reason) VALUES (%s, %s, 'Feriado') RETURNING id"
    rechaza(("AP010", "42501"), lambda: Quien(vende.id, PANEL).uno(feriado, tienda.dia, tienda.escuela), "un vendedor marca un feriado")
    rechaza("AP007", lambda: ADMIN.uno(feriado, HOY - timedelta(days=1), tienda.escuela), "un feriado en el pasado")
    # Otro turno, mañana, para que lo pagado tenga a dónde ir.
    tienda.franja(HOY + timedelta(days=1))
    marcado = ADMIN.uno(feriado, tienda.dia, tienda.escuela)
    igual((motivo(efectivo), faltas(ana), tienda.stock()), ("CANCELLED NO_SERVICE", 0, stock + 1), "el efectivo se anula sin falta y vuelve su stock")
    ver(estado(pagado) == "VERIFIED" and plazo(pagado) >= antes, "lo pagado espera")
    rechaza(("AP007", "AP012"), lambda: pedir(ana, tienda), "pedir para un día feriado")
    ADMIN.filas("DELETE FROM service_exceptions WHERE id = %s", marcado)
    igual(estado(pedir(ana, tienda)), "PENDING_CASH", "al borrarlo vuelve a atender")

    # Suspender un turno justo cuando entra un pedido: ninguno queda abierto.
    for vuelta in range(15):
        otra, alguien = Tienda(5), estudiante()

        def cruce(i, c, otra=otra, alguien=alguien):
            if i:
                return pedir(alguien, otra, con=c[COMUN])
            return ADMIN.uno(
                "INSERT INTO service_exceptions (service_day, schedule_id, reason) VALUES (%s, %s, 'Lluvia') RETURNING id", otra.dia, otra.turno, con=c[PANEL]
            )

        salidas = a_la_vez(2, cruce)
        abiertos = dueno("SELECT count(*) FROM orders WHERE schedule_id = %s AND status = 'PENDING_CASH'", otra.turno)
        if abiertos or isinstance(salidas[0], str):
            ver(False, f"suspender y pedir a la vez: {salidas}, {abiertos} abiertos")
            break
    else:
        ver(True, "15 veces, suspender y pedir a la vez")

    # Los tres turnos reales de una escuela, de lunes a viernes.
    escuela = ADMIN.uno("INSERT INTO locations (name) VALUES ('Tres turnos') RETURNING id")
    carrito = ADMIN.uno("INSERT INTO carts (name) VALUES ('Carrito') RETURNING id")
    lunes = HOY + timedelta(days=(7 - HOY.weekday()) % 7 + 7)
    turnos = {}
    for dia in range(5):
        for nombre, inicio, fin in (("Entrada", "06:30", "07:15"), ("Salida", "12:30", "13:30"), ("Tarde", "17:30", "18:30")):
            turnos[dia, nombre] = ADMIN.uno(
                "INSERT INTO schedules (cart_id, location_id, slot_name, day_of_week, start_time, end_time)" " VALUES (%s, %s, %s, %s, %s, %s) RETURNING id",
                carrito,
                escuela,
                nombre,
                dia + 1,
                inicio,
                fin,
            )
    hasta = lambda turno, dia, estado_: dueno(
        "SELECT to_char(fn_pickup_until(%s, %s, %s::order_status_enum) AT TIME ZONE 'America/Guayaquil', 'YYYY-MM-DD HH24:MI')", turnos[turno], dia, estado_
    )
    viernes = lunes + timedelta(days=4)
    igual(hasta((0, "Entrada"), lunes, "PENDING_CASH"), f"{lunes} 07:20", "efectivo: el fin de su turno más 5 minutos")
    igual(hasta((4, "Tarde"), viernes, "VERIFIED"), f"{viernes + timedelta(days=3)} 18:35", "pagado el viernes: el lunes a las 18:35")
    libre = ADMIN.uno(feriado, viernes + timedelta(days=3), escuela)
    igual(hasta((4, "Tarde"), viernes, "VERIFIED"), f"{viernes + timedelta(days=4)} 18:35", "si el lunes es feriado, el martes")
    ADMIN.filas("DELETE FROM service_exceptions WHERE id = %s", libre)

    # Lo pagado y no retirado pasa al administrador, sin falta.
    parados = Tienda(20)
    monedas, deuna = pedir(ana, parados, "STORE_COIN"), pedir(eva, parados, "DEUNA")
    validar(deuna)
    quedaba = saldo(ana)
    vencer(monedas, deuna)
    igual((motivo(monedas), estado(deuna)), ("CANCELLED NO_SERVICE", "VERIFIED"), "vencidos: TiendaCoin se cierra sola y la transferencia espera")
    ver(saldo(ana) > quedaba, "las monedas vuelven solas")
    igual((faltas(ana), faltas(eva)), (0, 0), "sin falta: ese carrito no abrió su caja")
    sin_retirar = "SELECT count(*) FROM vw_admin_unclaimed_orders WHERE order_id = %s"
    en_panel = "SELECT count(*) FROM vw_vendor_active_orders WHERE order_id = %s"
    cobra = vendedor(parados.carrito)
    igual((ADMIN.uno(sin_retirar, deuna), cobra.uno(en_panel, deuna)), (1, 0), "está en la lista del administrador y no en el panel")
    ampliar = lambda dia, nota="Viajó": ADMIN.uno("SELECT fn_admin_extend_pickup(%s, %s, %s)", deuna, dia, nota)
    rechaza("AP013", lambda: ampliar(HOY + timedelta(days=7), " "), "ampliar sin motivo")
    rechaza("AP007", lambda: ampliar(HOY + timedelta(days=1)), "ampliar a un día sin turno")
    ampliar(HOY + timedelta(days=7))
    rechaza("AP007", lambda: ampliar(HOY), "ampliar nunca acorta")
    igual((ADMIN.uno(sin_retirar, deuna), cobra.uno(en_panel, deuna)), (0, 1), "al ampliarlo vuelve al panel")
    vencer(deuna)
    hay = parados.stock()
    ADMIN.uno("SELECT fn_cancel_order(%s, 'UNCLAIMED')", deuna)
    igual(
        (parados.stock(), ADMIN.uno("SELECT count(*) FROM vw_admin_pending_refunds WHERE order_id = %s", deuna)),
        (hay + 1, 1),
        "al cerrar el caso vuelve el stock y queda la devolución",
    )

    # Cambios en el carrito con pedidos hechos.
    for tabla, fila in (("schedules", "turno"), ("carts", "carrito"), ("locations", "escuela")):
        otra = Tienda(10)
        uno, dos = estudiante(), estudiante()
        efectivo, pagado = pedir(uno, otra), pedir(dos, otra, "DEUNA")
        validar(pagado)
        antes = plazo(pagado)
        ADMIN.filas(f"UPDATE {tabla} SET is_active = FALSE WHERE id = %s", getattr(otra, fila))
        igual((motivo(efectivo), faltas(uno), otra.stock()), ("CANCELLED NO_SERVICE", 0, 9), f"desactivar {tabla}: el efectivo se anula sin falta")
        ver(estado(pagado) == "VERIFIED" and plazo(pagado) >= antes, f"desactivar {tabla}: el plazo de lo pagado no se acorta")
    otra = Tienda(10)
    dia = HOY + timedelta(days=1)
    turno = otra.franja(dia, inicio="10:00", fin="11:00")
    with con_anticipacion():
        pedido = pedir(estudiante(), otra, turno=turno, dia=dia)
    ADMIN.filas("UPDATE schedules SET end_time = '12:00' WHERE id = %s", turno)
    igual(
        dueno("SELECT to_char(pickup_until AT TIME ZONE 'America/Guayaquil', 'HH24:MI') FROM orders WHERE id = %s", pedido),
        "12:05",
        "cambiar la hora mueve el plazo",
    )
    ADMIN.filas("UPDATE schedules SET day_of_week = %s WHERE id = %s", (dia + timedelta(days=1)).isoweekday(), turno)
    igual(motivo(pedido), "CANCELLED NO_SERVICE", "cambiar el día anula lo pedido en efectivo")
    rechaza("AP012", lambda: entregar(otra, pedir(estudiante(), otra)), "cobrar sin abrir la caja")
    sin_caja = pedir(estudiante(), otra)
    vencer(sin_caja)
    igual(motivo(sin_caja), "CANCELLED NO_SERVICE", "si nadie abrió la caja, no hay falta")

    # Cerrar la caja mientras entran pedidos en efectivo: ninguno queda por cobrar.
    for vuelta in range(8):
        otra, alguien = Tienda(5), estudiante()
        caja = otra.caja()
        productos = conteo(caja)

        def cierre(i, c, otra=otra, alguien=alguien, caja=caja, productos=productos):
            if i:
                return pedir(alguien, otra, con=c[COMUN])
            return cerrar(caja, 0, con=c[PANEL], productos=productos)

        salidas = a_la_vez(2, cierre)
        mal = dueno(
            "SELECT count(*) FROM orders o JOIN cash_sessions c ON c.schedule_id = o.schedule_id AND c.closed_at IS NOT NULL"
            " WHERE o.schedule_id = %s AND o.status = 'PENDING_CASH'",
            otra.turno,
        )
        if mal:
            ver(False, f"un pedido por cobrar en una caja cerrada ({salidas})")
            break
    else:
        ver(True, "8 veces, cerrar la caja y pedir a la vez")

    # El catálogo en el límite entre dos franjas, con la sesión en UTC.
    otra = Tienda(10)
    ADMIN.filas("UPDATE schedules SET start_time = '07:00', end_time = '08:00' WHERE id = %s", otra.turno)
    segunda = otra.franja(otra.dia, inicio="08:00", fin="09:00")
    con = conectar(COMUN)
    con.execute("SET TIME ZONE 'UTC'")
    en = lambda hora: [
        f[0]
        for f in Quien().filas(
            "SELECT schedule_id FROM fn_get_active_catalog(%s, (%s::date + %s::time) AT TIME ZONE 'America/Guayaquil') WHERE product_id = %s",
            otra.escuela,
            otra.dia,
            hora,
            otra.producto,
            con=con,
        )
    ]
    igual((en("07:59:59"), en("08:00:00")), ([otra.turno], [segunda]), "el producto sale una vez y en la franja correcta de Ecuador")
    con.close()


@seccion("Entregar en otro carrito, stock y dinero (CP-21, CP-90, CP-96, CP-111, CP-138)")
def _():
    tienda = Tienda(20)
    ana, eva = con_compra(tienda, monedas=9), con_compra(tienda)
    vecino = ADMIN.uno("INSERT INTO carts (name) VALUES ('Vecino') RETURNING id")
    tienda.franja(tienda.dia, vecino)
    uno, dos = vendedor(tienda.carrito), vendedor(vecino)
    hay = lambda carrito: dueno("SELECT stock FROM cart_inventory WHERE cart_id = %s AND product_id = %s", carrito, tienda.producto)
    entrega = lambda quien, cual, con=None: quien.uno("SELECT status::text FROM fn_dispatch_order(%s, %s)", cual, codigo_de(cual), con=con)
    pagado, efectivo = pedir(ana, tienda, "STORE_COIN"), pedir(eva, tienda)
    rechaza("AP008", lambda: entrega(dos, pagado), "el vecino no tiene ese producto")
    igual((estado(pagado), hay(tienda.carrito)), ("VERIFIED", 16), "y nada cambia")
    rechaza("AP010", lambda: entrega(dos, efectivo), "el vecino no cobra el efectivo de otro carrito")
    ADMIN.uno("INSERT INTO cart_inventory (cart_id, product_id, min_stock) VALUES (%s, %s, 0) RETURNING id", vecino, tienda.producto)
    ADMIN.uno("SELECT fn_inventory_adjust(%s, %s, 5, 'RESTOCK', 'Prueba')", vecino, tienda.producto)
    igual(entrega(dos, pagado), "DELIVERED", "con stock, el vecino entrega lo pagado")
    igual((hay(tienda.carrito), hay(vecino)), (17, 4), "el stock de los dos se ajusta")
    pagado = pedir(ana, tienda, "STORE_COIN")
    codigo = codigo_de(pagado)
    salidas = a_la_vez(6, lambda i, c: (uno, dos)[i % 2].uno("SELECT status::text FROM fn_dispatch_order(%s, %s)", pagado, codigo, con=c[COMUN]))
    igual((salidas.count("DELIVERED"), hay(tienda.carrito) + hay(vecino)), (1, 20), f"6 entregas a la vez desde los dos carritos ({salidas})")

    rechaza("42501", lambda: ADMIN.filas("UPDATE cart_inventory SET stock = 99 WHERE cart_id = %s", tienda.carrito), "editar el stock a mano")
    mover = lambda cuanto, por, nota="Prueba", quien=ADMIN: quien.uno(
        "SELECT fn_inventory_adjust(%s, %s, %s, %s::inventory_reason_enum, %s)", vecino, tienda.producto, cuanto, por, nota
    )
    rechaza("AP008", lambda: mover(-100, "SHRINKAGE"), "una merma mayor al stock")
    rechaza("AP007", lambda: mover(-1, "SHRINKAGE", " "), "un movimiento sin nota")
    rechaza("AP010", lambda: mover(1, "RESTOCK", quien=Quien(dos.id, PANEL)), "un vendedor mueve el stock")
    quedan = hay(vecino)
    ADMIN.filas("UPDATE cart_inventory SET min_stock = %s WHERE cart_id = %s", quedan, vecino)
    igual(
        ADMIN.fila("SELECT needs_restock, stock FROM vw_inventory_status WHERE cart_id = %s AND product_id = %s", vecino, tienda.producto),
        (True, quedan),
        "al mínimo avisa, y cambiarlo no mueve el stock",
    )

    # Un DeUna anulado sin validar: el administrador comprueba si el dinero llegó.
    otra = Tienda(20)
    perdido = pedir(estudiante(), otra, "DEUNA")
    vencer(perdido)
    descartar = lambda cual, nota="No aparece en DeUna", quien=ADMIN: quien.uno("SELECT fn_mark_payment_missing(%s, %s, FALSE)", cual, nota)
    por_devolver = "SELECT count(*) FROM vw_admin_pending_refunds WHERE order_id = %s"
    rechaza("AP010", lambda: descartar(perdido, quien=Quien(uno.id, PANEL)), "un vendedor descarta una devolución")
    rechaza("AP013", lambda: descartar(perdido, " "), "descartarla sin nota")
    confirmado = pedir(estudiante(), otra, "DEUNA")
    validar(confirmado)
    ADMIN.uno("SELECT fn_cancel_order(%s, 'OUT_OF_STOCK')", confirmado)
    rechaza("AP001", lambda: descartar(confirmado), "descartar un pago confirmado")
    igual(ADMIN.uno(por_devolver, perdido), 1, "está por revisar")
    descartar(perdido)
    igual((ADMIN.uno(por_devolver, perdido), dueno("SELECT payment_missing_by FROM orders WHERE id = %s", perdido)), (0, ADMIN.id), "sale de la lista, con su autor")
    rechaza("AP001", lambda: descartar(perdido), "descartarla dos veces")
    a_borrar = "SELECT count(*) FROM fn_receipts_to_purge(100000) WHERE order_id = %s"
    igual(TAREAS.uno(a_borrar, perdido), 0, "su captura todavía se guarda")
    sin_reglas("UPDATE orders SET payment_missing_at = now() - interval '91 days', cancelled_at = now() - interval '91 days' WHERE id = %s", perdido)
    igual((TAREAS.uno(a_borrar, perdido), TAREAS.uno(a_borrar, confirmado)), (1, 0), "a los 90 días se borra; la de una devolución pendiente, no")
    ADMIN.uno("SELECT fn_register_refund(%s, 'Apareció')", perdido)
    ver(dueno("SELECT refunded_at IS NOT NULL FROM orders WHERE id = %s", perdido), "si el dinero aparece después, se devuelve")

    # Ventas directas en el carrito, sin pedido.
    caja = ADMIN.uno("SELECT id FROM fn_open_cash_session(%s, 10)", otra.turno)
    cobra, clave = vendedor(otra.carrito), uuid.uuid4().hex
    vender = lambda cuantos, producto=otra.producto, clave=None, quien=cobra, con=None: quien.uno(
        "SELECT id FROM fn_register_direct_sale(%s, %s::jsonb, %s)",
        caja,
        json.dumps([{"product_id": str(producto), "quantity": cuantos}]),
        clave or uuid.uuid4().hex,
        con=con,
    )
    antes = otra.stock()
    ventas = a_la_vez(5, lambda i, c: vender(2, clave=clave, con=c[COMUN]))
    igual((len(set(ventas)), otra.stock()), (1, antes - 2), f"la misma venta 5 veces a la vez ({ventas})")
    rechaza("AP008", lambda: vender(100), "vender más de lo que hay")
    rechaza("AP010", lambda: vender(1, quien=uno), "vender en la caja de otro carrito")
    especial = otra.nuevo_producto(5, nombre="Especial")
    ADMIN.filas("UPDATE products SET members_only = TRUE WHERE id = %s", especial)
    rechaza("AP007", lambda: vender(1, especial), "vender algo que es solo para miembros")
    rechaza("AP007", lambda: vender(1, digital("Corazones", "DIGITAL_HEART", digital_amount=3, game_code="parejas")), "vender algo digital en el carrito")
    igual(float(ADMIN.uno("SELECT direct_sales_amount FROM vw_cash_sessions WHERE cash_session_id = %s", caja)), 2.0, "la caja la suma una vez")
    rechaza("AP013", lambda: cobra.uno("SELECT id FROM fn_void_direct_sale(%s, ' ')", ventas[0]), "anularla sin decir por qué")
    cobra.uno("SELECT id FROM fn_void_direct_sale(%s, 'Se equivocó')", ventas[0])
    igual(otra.stock(), antes, "anularla devuelve el producto")
    rechaza("AP001", lambda: cobra.uno("SELECT id FROM fn_void_direct_sale(%s, 'Otra vez')", ventas[0]), "anularla dos veces")

    productos = conteo(caja)

    def cerrando(i, c):
        if i == 0:
            return cerrar(caja, 10, "Prueba", con=c[PANEL], productos=productos)
        return vender(1, con=c[COMUN])

    salidas = a_la_vez(8, cerrando)
    vendidas = sum(not isinstance(s, str) for s in salidas[1:])
    igual(sorted({s for s in salidas if isinstance(s, str)}) in ([], ["AP001"]), True, f"vender mientras se cierra la caja ({salidas})")
    igual(
        (float(dueno("SELECT direct_sales_amount FROM cash_sessions WHERE id = %s", caja)), otra.stock()),
        (float(vendidas), antes - vendidas),
        "la caja cierra con todas las que entraron",
    )
    rechaza("AP001", lambda: vender(1), "vender con la caja cerrada")


# ------------------------------------------------------------------------------------------------ ruleta, rankings, avatar y juegos


@seccion("La ruleta (CP-23, CP-55, CP-56, CP-109, CP-122)")
def _():
    ana = estudiante(monedas=1)
    antes = [f[0] for f in ADMIN.filas("SELECT id FROM roulette_prizes WHERE is_active")]
    solo = lambda *ids: ADMIN.filas("UPDATE roulette_prizes SET is_active = id = ANY (%s) WHERE is_active <> (id = ANY (%s))", list(ids), list(ids))
    premio = lambda producto, peso=1, cantidad=1: ADMIN.uno(
        "INSERT INTO roulette_prizes (label, product_id, quantity, weight) VALUES ('Prueba', %s, %s, %s) RETURNING id", producto, cantidad, peso
    )
    giros = lambda quien, cuantos: ADMIN.uno("SELECT fn_admin_wallet_adjust(%s, 'SPINS', %s, 'Prueba')", quien.id, cuantos)
    girar = lambda quien, extra=True, con=None: quien.fila("SELECT prize_id, product_id, daily_streak FROM fn_spin_roulette(%s, %s)", quien.id, extra, con=con)
    corazon = dueno("SELECT product_id FROM roulette_prizes p JOIN products x ON x.id = p.product_id WHERE x.type = 'DIGITAL_HEART' LIMIT 1")
    try:
        uno, tres = premio(corazon, 1), premio(corazon, 3)
        solo(uno, tres)
        giros(ana, 4000)
        veces = sum(
            ana.uno("SELECT count(*) FILTER (WHERE s.prize_id = %s) FROM generate_series(1, 400) g, fn_spin_roulette(%s, g > 0) s", uno, ana.id) for _ in range(10)
        )
        ver(900 <= veces <= 1100, f"4.000 giros con peso 1 contra 3: salió {veces / 40:.1f} % en lugar de 25 ± 2,5")
        igual(
            (dueno("SELECT spins_count FROM user_game_stats WHERE user_id = %s", ana.id), dueno("SELECT count(*) FROM roulette_spins WHERE user_id = %s", ana.id)),
            (0, 4000),
            "se descuentan 4.000 y todos quedan registrados",
        )
        rechaza("AP006", lambda: girar(ana), "girar sin giros extra")
        rechaza("AP002", lambda: dueno("UPDATE roulette_spins SET prize_label = 'Otro' WHERE user_id = %s", ana.id), "editar un giro, aun como propietario")

        pase = dueno("SELECT id FROM products WHERE type = 'PASS' LIMIT 1")
        marco = dueno("SELECT id FROM products WHERE avatar_slot = 'FRAME' LIMIT 1")
        for cual, nombre in ((pase, "el Pase"), (marco, "un marco del Pase")):
            rechaza("AP007", lambda: premio(cual), f"{nombre} como premio de la ruleta")
        igual(
            dueno("SELECT count(*) FROM information_schema.columns WHERE table_name = 'roulette_prizes' AND column_name LIKE '%%coin%%'"),
            0,
            "la ruleta no tiene dónde configurar monedas",
        )
        cien = lambda: float(dueno("SELECT round(sum(probability_pct), 1) FROM vw_roulette_odds"))
        igual(cien(), 100.0, "las probabilidades publicadas suman 100 %")

        # Siete días seguidos regalan un giro.
        leo = estudiante(monedas=1)
        for dia in range(1, 8):
            racha = girar(leo, False)[2]
            sin_reglas("UPDATE roulette_spins SET spin_date = spin_date - 1 WHERE user_id = %s", leo.id)
            sin_reglas("UPDATE user_game_stats SET last_free_spin_date = last_free_spin_date - 1 WHERE user_id = %s", leo.id)
        igual((racha, dueno("SELECT spins_count FROM user_game_stats WHERE user_id = %s", leo.id)), (7, 1), "la racha de 7 días regala un giro")
        sin_reglas("UPDATE user_game_stats SET last_free_spin_date = last_free_spin_date - 1 WHERE user_id = %s", leo.id)
        igual(girar(leo, False)[2], 1, "saltarse un día la reinicia")

        # La autoexclusión.
        pausar = lambda dias, quien=ana: quien.fila("SELECT id FROM fn_pause_gamification(%s, %s)", ana.id, dias)
        for dias in (400, -1):
            rechaza("AP007", lambda: pausar(dias), f"pausar {dias} días")
        pausar(30)
        rechaza("AP003", lambda: girar(ana, False), "girar en pausa")
        rechaza("AP010", lambda: pausar(0), "levantar la propia pausa")
        rechaza("AP010", lambda: ana.filas("UPDATE users SET gamification_paused_until = now() WHERE id = %s", ana.id), "acortarla a mano")
        pausar(7)
        ver(dueno("SELECT gamification_paused_until > now() + interval '29 days' FROM users WHERE id = %s", ana.id), "pedir una más corta no la acorta")
        pausar(0, ADMIN)
        ver(girar(ana, False), "el administrador la levanta")

        # Una edición de 2 copias y 12 giros a la vez.
        limitada = digital(
            "Edición limitada", "AVATAR_ITEM", "0.00", avatar_slot="HAT", avatar_asset_key="limitada_" + uuid.uuid4().hex[:6], max_supply=2, is_exclusive=True
        )
        raro = premio(limitada, 1000)
        solo(uno, raro)
        varios = [estudiante(monedas=0.000001) for _ in range(12)]
        salidas = a_la_vez(12, lambda i, c: girar(varios[i], False, con=c[COMUN]))
        anunciados = sum(isinstance(s, tuple) and s[1] == limitada for s in salidas)
        igual((anunciados, dueno("SELECT count(*) FROM user_avatar_items WHERE product_id = %s", limitada)), (2, 2), f"12 giros a la vez por 2 copias ({salidas})")
        igual((dueno("SELECT count(*) FROM vw_roulette_odds WHERE prize_id = %s", raro), cien()), (0, 100.0), "agotada, sale de las probabilidades")

        # Un premio físico: sin stock no se sortea, y lo ganado y sin retirar aparta su unidad.
        tienda = Tienda(0)
        fisico = premio(tienda.producto, 1000)
        solo(uno, fisico)
        igual(dueno("SELECT count(*) FROM vw_roulette_odds WHERE prize_id = %s", fisico), 0, "sin stock no se publica")
        ADMIN.uno("SELECT fn_inventory_adjust(%s, %s, 2, 'RESTOCK', 'Prueba')", tienda.carrito, tienda.producto)
        varios = [estudiante(monedas=0.000001) for _ in range(8)]
        salidas = a_la_vez(8, lambda i, c: girar(varios[i], False, con=c[COMUN]))
        ganan = [varios[i] for i, s in enumerate(salidas) if isinstance(s, tuple) and s[1] == tienda.producto]
        igual(len(ganan), 2, f"8 giros a la vez por 2 unidades ({salidas})")
        a_la_venta = lambda: dueno("SELECT count(*) FROM vw_roulette_odds WHERE prize_id = %s", fisico)
        igual(a_la_venta(), 0, "sale de la ruleta")
        suyo = dueno("SELECT id FROM user_rewards WHERE user_id = %s", ganan[0].id)
        entregar(tienda, pedir(ganan[0], tienda, lineas=[{"product_id": str(tienda.producto), "quantity": 1, "reward_id": str(suyo)}]))
        igual(a_la_venta(), 0, "retirar uno no abre otro cupo")
        ADMIN.uno("SELECT fn_inventory_adjust(%s, %s, 1, 'RESTOCK', 'Prueba')", tienda.carrito, tienda.producto)
        igual(a_la_venta(), 1, "al reponer, vuelve")
    finally:
        solo(*antes)


@seccion("Rankings de puntos y del avatar (CP-24, CP-98, CP-113, CP-188)")
def _():
    encender("parejas")
    pasada = dueno("SELECT fn_week_start(fn_local_today()) - 7")
    puntos = lambda quien, cuantos, semanas=1, hora=0: (
        ADMIN.uno("SELECT fn_admin_wallet_adjust(%s, 'POINTS', %s, 'Prueba')", quien.id, cuantos),
        sin_reglas(
            "UPDATE wallet_ledger SET created_at = fn_local_midnight(%s) + make_interval(hours => %s) WHERE id = (SELECT max(id) FROM wallet_ledger WHERE user_id = %s)",
            pasada - timedelta(days=7 * (semanas - 1)),
            10 + hora,
            quien.id,
        ),
    )
    gente = [estudiante(monedas=0.000001) for _ in range(5)]
    puntos(gente[0], 900), puntos(gente[1], 500, hora=2), puntos(gente[2], 500, hora=1), puntos(gente[3], 400), puntos(gente[4], 300)
    sin_reglas("UPDATE users SET is_blocked = TRUE, blocked_at = now() WHERE id = %s", gente[0].id)
    vivo = [f[0] for f in conexion(DUENO).execute("SELECT user_id FROM fn_weekly_standings(%s) ORDER BY rank_position LIMIT 3", (pasada,)).fetchall()]
    igual(vivo, [gente[2].id, gente[1].id, gente[3].id], "en el empate, primero quien llegó antes; el bloqueado no participa")
    # El día que toca, una compra tiene tomada la cuenta de una ganadora: el cierre se rinde a los 2 segundos y no deja nada a medias.
    compra = conectar()
    compra.execute("BEGIN")
    compra.execute("SELECT 1 FROM user_game_stats WHERE user_id = %s FOR UPDATE", (gente[2].id,))
    rechaza("55P03", lambda: TAREAS.filas("CALL sp_close_ranking('WEEKLY_POINTS')"), "cerrar mientras una compra tiene tomada una cuenta")
    compra.execute("ROLLBACK")
    compra.close()
    igual(dueno("SELECT count(*) FROM ranking_closures WHERE kind = 'WEEKLY_POINTS'"), 0, "el cierre que chocó no deja nada")
    salidas = a_la_vez(4, lambda i, c: TAREAS.filas("CALL sp_close_ranking('WEEKLY_POINTS')", con=c[PANEL]) == [])
    podio = lambda semana: [
        f[0]
        for f in conexion(DUENO)
        .execute(
            "SELECT r.user_id FROM ranking_results r JOIN ranking_closures c ON c.id = r.closure_id"
            " WHERE c.kind = 'WEEKLY_POINTS' AND c.period_start = %s ORDER BY rank_position",
            (semana,),
        )
        .fetchall()
    ]
    igual((salidas, podio(pasada)), ([True] * 4, vivo), "cerrarlo 4 veces a la vez deja el podio que se veía")
    TAREAS.filas("CALL sp_close_ranking('WEEKLY_POINTS')")
    igual(
        [dueno("SELECT count(*) FROM coin_ledger WHERE user_id = %s AND reason = 'WEEKLY_RANKING'", g.id) for g in gente],
        [0, 1, 1, 1, 0],
        "un premio por persona, aunque la tarea corra todos los días",
    )
    rechaza("AP012", lambda: TAREAS.filas("CALL sp_close_ranking('WEEKLY_POINTS', %s)", pasada + timedelta(days=7)), "cerrar la semana en curso")
    rechaza("AP012", lambda: TAREAS.filas("CALL sp_close_ranking('WEEKLY_POINTS', %s)", pasada + timedelta(days=1)), "un periodo que no empieza un lunes")

    # Un cierre que faltó se recupera con el siguiente: solo las semanas con puntos, hasta 8 atrás.
    for semanas in (3, 5, 12):
        puntos(gente[4], 100, semanas)
    a_la_vez(3, lambda i, c: TAREAS.filas("CALL sp_close_ranking('WEEKLY_POINTS')", con=c[PANEL]))
    cerradas = [
        (pasada - f[0]).days // 7 + 1
        for f in conexion(DUENO).execute("SELECT period_start FROM ranking_closures WHERE kind = 'WEEKLY_POINTS' ORDER BY 1 DESC").fetchall()
    ]
    igual(cerradas, [1, 3, 5], "semanas recuperadas")
    igual(dueno("SELECT count(*) FROM coin_ledger WHERE user_id = %s AND reason = 'WEEKLY_RANKING'", gente[4].id), 2, "un premio por cada una")

    # El concurso del avatar, con una prenda que ya tiene quien gana.
    prenda = digital("Corona", "AVATAR_ITEM", "0.00", avatar_slot="HAT", avatar_asset_key="corona_" + uuid.uuid4().hex[:6], is_exclusive=True)
    vota = lambda de, a: de.filas("INSERT INTO avatar_votes (voter_id, target_user_id) VALUES (%s, %s)", de.id, a.id)
    ana, eva = estudiante(monedas=0.000001), estudiante(monedas=0.000001)
    votantes = [estudiante() for _ in range(3)]
    vota(votantes[0], ana), vota(votantes[1], ana), vota(votantes[2], eva)
    ADMIN.uno("SELECT fn_admin_grant_reward(%s, %s, 1, 'Prueba')", ana.id, prenda)
    mes = dueno("SELECT (fn_month_start(fn_local_today()) - interval '1 month')::date")
    sin_reglas("UPDATE avatar_votes SET period_month = %s, created_at = created_at - interval '31 days' WHERE voter_id = ANY (%s)", mes, [v.id for v in votantes])
    antes = parametro("monthly_avatar_reward_item_id", prenda)
    try:
        TAREAS.filas("CALL sp_close_ranking('MONTHLY_AVATAR')")
        TAREAS.filas("CALL sp_close_ranking('MONTHLY_AVATAR')")
    finally:
        parametro("monthly_avatar_reward_item_id", antes)
    entregado = lambda quien: dueno(
        "SELECT reward_product_id FROM ranking_results r JOIN ranking_closures c ON c.id = r.closure_id WHERE c.kind = 'MONTHLY_AVATAR' AND r.user_id = %s", quien.id
    )
    igual((entregado(ana), entregado(eva)), (None, prenda), "el podio anota solo la prenda que entregó")
    for clave in ("monthly_avatar_reward_item_id", "weekly_ranking_reward_product_id"):
        rechaza("AP016", lambda: parametro(clave, dueno("SELECT id FROM products WHERE type = 'PASS' LIMIT 1")), f"el Pase en {clave}")
    rechaza("AP016", lambda: parametro("monthly_avatar_reward_item_id", Tienda(1).producto), "un producto del carrito como premio del avatar")

    # Ni el propietario de la base borra o reescribe lo ganado.
    for texto, consulta in (
        ("borra un premio", "DELETE FROM ranking_results"),
        ("borra una prenda", f"DELETE FROM user_avatar_items WHERE user_id = '{ana.id}'"),
        ("borra votos", "DELETE FROM avatar_votes"),
        ("borra una cuenta", f"DELETE FROM users WHERE id = '{ana.id}'"),
        ("cambia un voto", f"UPDATE avatar_votes SET target_user_id = '{gente[0].id}'"),
    ):
        rechaza("AP002", lambda: dueno(consulta), f"el propietario {texto}")


@seccion("El avatar (CP-27, CP-33, CP-58, CP-119, CP-120, CP-121)")
def _():
    prenda = lambda espacio="HAT", precio="1.00", **mas: digital(
        "Prenda", "AVATAR_ITEM", precio, avatar_slot=espacio, avatar_asset_key="prenda_" + uuid.uuid4().hex[:8], **mas
    )
    ponerse = lambda quien, cual, espacio, a=None: quien.uno(
        "INSERT INTO user_avatar_equipped (user_id, product_id, slot) VALUES (%s, %s, %s) RETURNING id", (a or quien).id, cual, espacio
    )
    ana, eva = estudiante(monedas=5), estudiante(monedas=5)
    gorra = prenda()
    rechaza("23503", lambda: ponerse(ana, gorra, "HAT"), "ponerse algo que no tiene")
    comprar_digital(ana, gorra)
    rechaza("23503", lambda: ponerse(ana, gorra, "FACE"), "ponerse la gorra en la cara")
    rechaza("42501", lambda: ponerse(eva, gorra, "HAT", ana), "vestir el avatar de otra")
    ponerse(ana, gorra, "HAT")
    capas = reporte("avatar_por_capas", usuarios=[str(ana.id)])
    igual([c["sort_order"] for c in capas], sorted(c["sort_order"] for c in capas), "sale en orden de capas")
    lleva = {c["slot"]: c["assets"] for c in capas}
    ver(lleva["CHARACTER"] and lleva["BACKGROUND"] and lleva["HAT"][0].startswith("prenda_"), f"con su personaje, su fondo y lo que lleva ({lleva})")
    accesorios = [prenda("ACCESSORY", "0.10") for _ in range(4)]
    for cual in accesorios:
        comprar_digital(ana, cual)
    for cual in accesorios[:3]:
        ponerse(ana, cual, "ACCESSORY")
    rechaza("AP007", lambda: ponerse(ana, accesorios[3], "ACCESSORY"), "un cuarto accesorio")

    # Lo gratuito llega a todos los estudiantes activos, también si se activa después.
    tiene = lambda quien, cual: dueno("SELECT count(*) FROM user_avatar_items WHERE user_id = %s AND product_id = %s", quien.id, cual)
    gratis, oculta = prenda(precio="0.00"), prenda(precio="0.00", is_active=False)
    igual((tiene(ana, gratis), tiene(eva, gratis), tiene(ana, oculta)), (1, 1, 0), "lo gratuito llega al crearlo")
    ADMIN.filas("UPDATE products SET is_active = TRUE WHERE id = %s", oculta)
    igual(tiene(ana, oculta), 1, "y al activarlo")
    nuevo = Quien(ADMIN.uno("SELECT id FROM fn_admin_create_user(%s, 'Vende Prueba')", unico()))
    igual(tiene(nuevo, gratis), 0, "al personal no")
    ADMIN.uno("SELECT id FROM fn_admin_set_user_role(%s, 'STUDENT')", nuevo.id)
    igual(
        (tiene(nuevo, gratis), dueno("SELECT count(*) FROM user_avatar_equipped WHERE user_id = %s AND slot = 'CHARACTER'", nuevo.id)),
        (1, 1),
        "al pasar a estudiante recibe lo gratuito y su personaje",
    )
    ADMIN.filas("UPDATE products SET is_active = FALSE WHERE id = ANY (%s)", [gratis, oculta])

    # Una prenda se cobra una vez, y de una edición limitada solo se venden sus copias.
    otra = prenda()
    salidas = a_la_vez(6, lambda i, c: comprar_digital(eva, otra, con=c[COMUN]))
    igual((sum(not isinstance(s, str) for s in salidas), tiene(eva, otra)), (1, 1), f"comprar la misma prenda 6 veces a la vez ({salidas})")
    pendiente = prenda()
    pedido = comprar_digital(eva, pendiente, "DEUNA")
    rechaza("AP007", lambda: comprar_digital(eva, pendiente, "DEUNA"), "la misma prenda en dos pedidos pendientes")
    igual(ADMIN.uno("SELECT fn_admin_grant_reward(%s, %s, 1, 'Prueba')", eva.id, pendiente), False, "ganar lo que se está comprando")
    validar(pedido)
    igual(tiene(eva, pendiente), 1, "llega una vez")
    limitada = prenda(max_supply=2)
    varios = [estudiante(monedas=2) for _ in range(10)]
    salidas = a_la_vez(10, lambda i, c: comprar_digital(varios[i], limitada, con=c[COMUN]))
    numeros = [f[0] for f in conexion(DUENO).execute("SELECT serial_number FROM user_avatar_items WHERE product_id = %s ORDER BY 1", (limitada,)).fetchall()]
    igual((salidas.count("AP011"), numeros), (8, [1, 2]), f"10 compras a la vez de 2 copias ({salidas})")

    # El personaje inicial: al azar, uno por persona.
    iniciales = [f[0] for f in conexion(DUENO).execute("SELECT p.id FROM products p WHERE p.is_active AND fn_is_starter_character(p)").fetchall()]
    puesto = lambda quien: dueno("SELECT product_id FROM user_avatar_equipped WHERE user_id = %s AND slot = 'CHARACTER'", quien.id)
    doscientos = [estudiante(casilla=False).id for _ in range(200)]
    cuentas = (
        conexion(DUENO)
        .execute("SELECT count(*) FROM user_avatar_equipped WHERE slot = 'CHARACTER' AND user_id = ANY (%s) GROUP BY product_id", (doscientos,))
        .fetchall()
    )
    igual((len(cuentas), sum(c[0] for c in cuentas)), (len(iniciales), 200), "200 registros: todos con un personaje, y salen todos los iniciales")
    ver(min(c[0] for c in cuentas) > 200 / len(iniciales) * 0.6, f"repartidos al azar ({cuentas})")
    otro = lambda quien: next(i for i in iniciales if i != puesto(quien))
    cambiar = lambda quien, a, precio, con=None, de=None: quien.uno(
        "SELECT paid_tc::float FROM fn_change_character(%s, %s, %s::numeric)", (de or quien).id, a, precio, con=con
    )
    leo = estudiante(monedas=0.4)
    igual(cambiar(leo, otro(leo), 0), 0.0, "el primer cambio es gratis")
    rechaza("AP007", lambda: cambiar(leo, otro(leo), 0), "confirmar otro precio")
    rechaza("AP010", lambda: cambiar(eva, otro(leo), 0.25, de=leo), "cambiar el de otro")
    destino = otro(leo)
    a_la_vez(8, lambda i, c: cambiar(leo, destino, 0.25, con=c[COMUN]))
    igual((puesto(leo), saldo(leo)), (destino, 0.15), "8 toques a la vez cobran una vez 0,25 TC")
    rechaza("AP006", lambda: cambiar(leo, otro(leo), 0.25), "cambiar sin saldo")
    sin_reglamento = estudiante()
    cambiar(sin_reglamento, otro(sin_reglamento), 0)
    rechaza("AP017", lambda: cambiar(sin_reglamento, otro(sin_reglamento), 0.25), "pagar un cambio sin aceptar el reglamento")

    # Un personaje que se vende. Ponérselo y volver al propio no cuesta.
    zorro = prenda("CHARACTER")
    propio = puesto(ana)
    rechaza("AP007", lambda: cambiar(ana, zorro, 0), "ponerse un personaje que no compró")
    comprar_digital(ana, zorro)
    igual((cambiar(ana, zorro, 0), cambiar(ana, propio, 0)), (0.0, 0.0), "ponérselo y volver al propio")
    rechaza("AP007", lambda: comprar_digital(ana, iniciales[0]), "comprar un personaje inicial")
    premiado = prenda("CHARACTER")
    ADMIN.uno("SELECT fn_admin_grant_reward(%s, %s, 1, 'Prueba')", eva.id, premiado)
    igual(cambiar(eva, premiado, 0), 0.0, "uno ganado como premio")
    rechaza(("AP002", "23505"), lambda: ponerse(ana, zorro, "CHARACTER"), "ponérselo sin la función")
    ana.filas("DELETE FROM user_avatar_equipped WHERE user_id = %s AND slot = 'CHARACTER'", ana.id)
    igual(puesto(ana), propio, "quitárselo no tiene efecto")
    retirar = lambda cual, con=None: ADMIN.uno("UPDATE products SET is_active = FALSE WHERE id = %s RETURNING id", cual, con=con)
    for cual in iniciales[2:]:
        retirar(cual)
    salidas = a_la_vez(2, lambda i, c: retirar(iniciales[i], con=c[PANEL]))
    igual(salidas.count("AP016"), 1, f"dos administradores retiran los dos últimos personajes iniciales ({salidas})")
    ADMIN.filas("UPDATE products SET is_active = TRUE WHERE id = ANY (%s) AND NOT is_active", iniciales)
    igual(
        dueno(
            "SELECT count(*) FROM users u WHERE u.role = 'STUDENT' AND u.anonymized_at IS NULL AND (SELECT count(*) FROM user_avatar_equipped e WHERE e.user_id = u.id AND e.slot = 'CHARACTER') <> 1"
        ),
        0,
        "nadie queda sin personaje ni lleva dos",
    )

    # Con todos los demás espacios apagados, la cuenta se crea igual.
    rechaza(
        "AP016",
        lambda: parametro("default_avatar_items", dueno("SELECT avatar_asset_key FROM products WHERE id = %s", iniciales[0])),
        "un personaje entre los ítems iniciales",
    )
    ADMIN.filas("UPDATE avatar_slots SET is_active = FALSE WHERE code <> 'CHARACTER'")
    try:
        ver(puesto(estudiante()), "un registro con los demás espacios apagados")
    finally:
        ADMIN.filas("UPDATE avatar_slots SET is_active = TRUE WHERE NOT is_active")


@seccion("Jugar: corazones, tiempo y premio (CP-101, CP-102)")
def _():
    encender(*JUEGOS)
    tienda = Tienda(60)
    ana = con_compra(tienda, monedas=1)
    for juego in JUEGOS:
        rechaza("AP015", lambda: empezar(ana, juego, "MEDIUM"), f"{juego}: un nivel sin abrir")
        partida = empezar(ana, juego)
        rechaza("AP015", lambda: terminar(ana, partida, puntaje=100_000), f"{juego}: ganar antes del mínimo")
        dura, minimo, meta, tope = (
            conexion(DUENO).execute("SELECT round_seconds, min_seconds, goal_score, max_score FROM game_sessions WHERE id = %s", (partida,)).fetchone()
        )
        pasaron(partida, minimo)
        if meta:
            rechaza("AP015", lambda: terminar(ana, partida, puntaje=meta - 1), f"{juego}: ganar sin la meta")
        rechaza("AP015", lambda: terminar(ana, partida, puntaje=max(meta, 100), quedan=0), f"{juego}: ganar sin corazones")
        igual(terminar(ana, partida, puntaje=max(meta, 100))["monedas"], 0.005, f"{juego}: el premio de su nivel")
        imposible = ronda(ana, juego, puntaje=tope + 1)
        igual((imposible["gana"], imposible["marcada"], imposible["monedas"]), (False, True, 0.0), f"{juego}: un puntaje imposible")
    # Perder a los 3 segundos vale; y el detalle se guarda, si es un objeto corto.
    otro_dia(ana)
    partida = empezar(ana)
    pasaron(partida, 3)
    for malo in ("[1]", json.dumps({"x": "y" * 2100})):
        rechaza("AP015", lambda: terminar(ana, partida, False, 20, 0, malo), "un detalle que no es un objeto corto")
    igual(terminar(ana, partida, False, 20, 0, '{"parejas": 2}')["estado"], "FINISHED", "perder a los 3 segundos")
    igual(dueno("SELECT details ->> 'parejas' FROM game_sessions WHERE id = %s", partida), "2", "y queda su detalle")

    # La partida conserva las reglas con las que empezó, aunque cambien o se apague el juego.
    otro_dia(ana)
    partida = empezar(ana)
    antes = nivel("parejas", "EASY", reward_tc=0.01, goal_score=900)
    ADMIN.filas("UPDATE games SET is_active = FALSE WHERE code = 'parejas'")
    pasaron(partida, 60)
    igual(terminar(ana, partida, puntaje=600)["monedas"], 0.005, "cambiar las reglas y apagar el juego a mitad de la partida")
    rechaza("AP015", lambda: empezar(ana), "empezar otra con el juego apagado")
    ADMIN.filas("UPDATE games SET is_active = TRUE WHERE code = 'parejas'")
    nivel("parejas", "EASY", **antes)

    # Un solo premio aunque el teléfono repita, y los corazones extra vuelven una vez.
    leo = con_compra(tienda, monedas=1)
    ronda(leo, gana=False)
    dar_corazones(leo, 3 - corazones(leo)[1])
    salidas = a_la_vez(6, lambda i, c: empezar(leo, con=c[COMUN]))
    partida = next(s for s in salidas if not isinstance(s, str))
    igual((salidas.count("AP015"), corazones(leo)), (5, (0, 0)), "empezar 6 veces a la vez")
    pasaron(partida, 60)
    antes = saldo(leo)
    salidas = a_la_vez(5, lambda i, c: terminar(leo, partida, con=c[COMUN])["monedas"])
    igual((salidas, round(saldo(leo) - antes, 6), corazones(leo)), ([0.005] * 5, 0.005, (0, 3)), "terminarla 5 veces a la vez: el mismo resultado, un premio")
    igual(leo.uno("SELECT status::text FROM fn_game_abandon(%s, %s)", empezar(leo), leo.id), "ABANDONED", "abandonar")
    igual(corazones(leo), (0, 0), "cuesta los corazones que arriesgó")

    # El tope de partidas del día suma todos los juegos, y cada juego puede tener el suyo.
    otro_dia(leo)
    antes = parametro("game_max_sessions_per_day", "4")
    try:
        for juego in ("parejas", "bloques", "obstaculos", "parejas"):
            ronda(leo, juego)
        rechaza("AP015", lambda: empezar(leo, "bloques"), "la quinta del día, con tope de 4")
    finally:
        parametro("game_max_sessions_per_day", antes)
    ADMIN.filas("UPDATE games SET max_sessions_per_day = 2 WHERE code = 'parejas'")
    rechaza("AP015", lambda: empezar(leo), "la tercera de un juego con tope de 2")
    ADMIN.filas("UPDATE games SET max_sessions_per_day = NULL WHERE code = 'parejas'")

    # Un juego nuevo se agrega y se juega sin tocar la base.
    codigo = "trivia_" + uuid.uuid4().hex[:6]
    ADMIN.uno("INSERT INTO games (code, name, daily_hearts, is_active) VALUES (%s, 'Trivia', 3, TRUE) RETURNING code", codigo)
    igual(ADMIN.uno("SELECT count(*) FROM game_levels WHERE game_code = %s", codigo), 3, "nace con sus tres niveles")
    igual(ronda(ana, codigo)["gana"], True, "y se juega")
    rechaza("AP002", lambda: ADMIN.filas("UPDATE games SET code = 'otro' WHERE code = %s", codigo), "cambiar su código")
    rechaza("42501", lambda: ADMIN.filas("DELETE FROM games WHERE code = %s", codigo), "borrarlo")
    rechaza("42501", lambda: ADMIN.filas("DELETE FROM game_levels WHERE game_code = %s", codigo), "borrar sus niveles")
    for cambios in (
        {"round_hearts": 0},
        {"round_seconds": 5},
        {"min_seconds": 61},
        {"goal_score": 100_000_000},
        {"max_score_per_second": 0},
        {"wins_to_level_up": 0},
    ):
        rechaza("23514", lambda: nivel(codigo, "EASY", **cambios), f"reglas imposibles: {cambios}")
    rechaza("AP016", lambda: nivel(codigo, "EASY", reward_tc=0.02), "que el fácil pague más que el medio")
    rechaza("AP016", lambda: nivel(codigo, "HARD", reward_tc=0.2), "que una victoria pague más que el tope del día")
    rechaza("AP016", lambda: parametro("game_daily_coin_cap", "0.001"), "bajar el tope por debajo de lo que paga una victoria")
    # Los tres juntos, del fácil al difícil o al revés: solo cuenta cómo quedan al guardar.
    for orden, pagos in ((("EASY", "MEDIUM", "HARD"), (0.02, 0.03, 0.04)), (("HARD", "MEDIUM", "EASY"), (0.003, 0.002, 0.001))):
        with conexion(PANEL).transaction():
            for cual, paga in zip(orden, pagos):
                ADMIN.filas("UPDATE game_levels SET reward_tc = %s WHERE game_code = %s AND level = %s::game_level_enum", paga, codigo, cual)
    igual(
        [float(f[0]) for f in ADMIN.filas("SELECT reward_tc FROM game_levels WHERE game_code = %s ORDER BY level", codigo)],
        [0.001, 0.002, 0.003],
        "guardar los tres niveles juntos, en cualquier orden",
    )
    igual(
        dueno(
            "SELECT count(DISTINCT l.level) FROM audit_log a JOIN game_levels l ON l.id::text = a.row_key WHERE a.table_name = 'game_levels' AND a.actor_id = %s AND l.game_code = %s",
            ADMIN.id,
            codigo,
        ),
        3,
        "cada cambio queda en la bitácora con su nivel",
    )
    ADMIN.filas("UPDATE games SET is_active = FALSE WHERE code = %s", codigo)


@seccion("Rachas, niveles y premio extra (CP-105, CP-127, CP-129, CP-134)")
def _():
    encender("parejas")
    antes_tope = parametro("game_max_sessions_per_day", "100")
    antes_cap, antes_parte = parametro("game_daily_coin_cap", "5"), parametro("game_coin_spend_pct", "100")
    antes_facil = nivel("parejas", "EASY", bonus_product_id=None)
    antes_dificil = nivel("parejas", "HARD", bonus_product_id=dueno("SELECT bonus_product_id FROM game_levels WHERE game_code = 'parejas' AND level = 'HARD'"))
    tienda = Tienda(60)
    try:
        ana = con_compra(tienda, monedas=1)
        for _ in range(9):
            ronda(ana)
        igual(avance(ana), ("EASY", 9), "nueve seguidas")
        ronda(ana, gana=False)
        igual(avance(ana), ("EASY", 0), "una derrota reinicia la cuenta")
        dar_corazones(ana, 60)
        abre = [ronda(ana)["abre"] for _ in range(10)]
        igual((abre, avance(ana)), ([None] * 9 + ["MEDIUM"], ("MEDIUM", 0)), "la décima seguida abre el nivel medio")
        igual(ronda(ana, cual="MEDIUM")["monedas"], 0.015, "que paga más")
        rechaza("AP015", lambda: empezar(ana, cual="HARD"), "el difícil, sin abrirlo")
        igual((ronda(ana, cual="EASY")["monedas"], avance(ana)), (0.005, ("MEDIUM", 1)), "un nivel ya superado paga lo suyo y no toca la racha")

        # Abandonar, dejar vencer, terminar tarde o mandar un puntaje imposible: se corta la racha y cuesta los corazones.
        def vencida():
            partida = empezar(ana)
            sin_reglas("UPDATE game_sessions SET started_at = started_at - interval '1 hour', expires_at = now() - interval '1 second' WHERE id = %s", partida)
            return partida

        salidas = {
            "abandonar": lambda: ana.uno("SELECT id FROM fn_game_abandon(%s, %s)", empezar(ana), ana.id),
            "dejarla vencer": lambda: (vencida(), TAREAS.filas("CALL sp_close_finished_shifts()")),
            "terminar tarde": lambda: igual(terminar(ana, vencida())["estado"], "EXPIRED", "terminar una partida vencida"),
            "un puntaje imposible": lambda: ronda(ana, puntaje=50_000),
        }
        for nombre, salir in salidas.items():
            if avance(ana)[1] == 0:
                ronda(ana)
            habia = sum(corazones(ana))
            salir()
            igual((avance(ana)[1], sum(corazones(ana))), (0, habia - 3), f"{nombre} corta la racha y cuesta tres corazones")

        # Cuántas victorias pide un nivel se puede cambiar.
        cuantas = nivel("parejas", "MEDIUM", wins_to_level_up=2)
        ronda(ana)
        igual(ronda(ana)["abre"], "HARD", "con dos victorias")
        nivel("parejas", "MEDIUM", **cuantas)

        # Diez seguidas en difícil dan el premio extra, una vez por semana.
        extra = lambda: sum(
            f[0]
            for f in conexion(DUENO).execute("SELECT delta FROM wallet_ledger WHERE user_id = %s AND reason = 'GAME' AND currency = 'HEARTS'", (ana.id,)).fetchall()
        )
        rondas = [ronda(ana, cual="HARD") for _ in range(10)]
        igual(
            ([bool(r["extra"]) for r in rondas], extra(), rondas[-1]["monedas"]),
            ([False] * 9 + [True], 6, 0.03),
            "la décima en difícil da 6 corazones, además de las monedas",
        )
        rondas = [ronda(ana, cual="HARD") for _ in range(10)]
        igual((any(r["extra"] for r in rondas), extra()), (False, 6), "otras diez en la semana, no")

        revisar = [f for f in reporte("jugadores_por_revisar", dias=7) if f["user_id"] == ana.id]
        ver(revisar and revisar[0]["level"] == "HARD" and revisar[0]["win_pct"] == 100, f"quien siempre gana sale en la lista ({revisar})")
        reiniciar = lambda nota: ADMIN.uno("SELECT unlocked_level::text FROM fn_admin_reset_game_progress(%s, 'parejas', %s)", ana.id, nota)
        rechaza("AP013", lambda: reiniciar(" "), "reiniciar su avance sin nota")
        habia = corazones(ana)
        igual((reiniciar("Hizo trampa"), corazones(ana)), ("EASY", habia), "vuelve al fácil y conserva sus corazones")
        igual(dueno("SELECT count(*) FROM audit_log WHERE action = 'GAME_PROGRESS_RESET' AND subject_user_id = %s", ana.id), 1, "queda en la bitácora")

        # Un premio físico con una sola unidad y dos ganadores a la vez.
        unico_ = Tienda(1)
        nivel("parejas", "EASY", bonus_product_id=unico_.producto, wins_to_level_up=1)
        dos = [con_compra(tienda, monedas=1) for _ in range(2)]
        partidas = [empezar(q) for q in dos]
        [pasaron(p_, 60) for p_ in partidas]
        salidas = a_la_vez(2, lambda i, c: terminar(dos[i], partidas[i], con=c[COMUN])["extra"])
        igual(
            (salidas.count(unico_.producto), salidas.count(None), dueno("SELECT count(*) FROM user_rewards WHERE product_id = %s", unico_.producto)),
            (1, 1, 1),
            f"la unidad la gana uno ({salidas})",
        )
        nivel("parejas", "EASY", bonus_product_id=None, wins_to_level_up=10)

        # Los reportes para calibrar.
        resumen = {(f["game_code"], f["level"]): f for f in reporte("resumen_juegos", dias=1)}
        facil = resumen["parejas", "EASY"]
        cuenta = (
            conexion(DUENO)
            .execute(
                "SELECT count(*), count(*) FILTER (WHERE won), count(*) FILTER (WHERE flagged) FROM game_sessions"
                " WHERE game_code = 'parejas' AND level = 'EASY' AND started_at > now() - interval '1 day'"
            )
            .fetchone()
        )
        igual((facil["sessions"], facil["won"], facil["flagged"]), cuenta, "el uso de cada nivel")
        normal, justa = (ronda(dos[0], cual="EASY", puntaje=n)["id"] for n in (600, 950))
        sospechosas = {f["session_id"] for f in reporte("partidas_por_revisar", dias=1)}
        igual((justa in sospechosas, normal in sospechosas), (True, False), "solo salen las que rozan el límite")

        # Repetir un ajuste del administrador con la misma clave.
        clave, cual = uuid.uuid4().hex, tienda.producto
        habia = tienda.stock()
        a_la_vez(5, lambda i, c: ADMIN.uno("SELECT fn_inventory_adjust(%s, %s, 5, 'RESTOCK', 'Prueba', %s)", tienda.carrito, cual, clave, con=c[PANEL]))
        igual(tienda.stock(), habia + 5, "reponer 5 veces a la vez con la misma clave")
        habia = corazones(dos[1])
        a_la_vez(5, lambda i, c: dar_corazones(dos[1], 2, clave=clave, con=c[PANEL]))
        igual(corazones(dos[1]), (habia[0], habia[1] + 2), "regalar corazones 5 veces a la vez con la misma clave")

        # El domingo a las 00:00 todos vuelven al fácil. La semana empieza hoy: lo de antes fue la semana pasada.
        leo = con_compra(tienda, monedas=1)
        dar_corazones(leo, 30)
        nivel("parejas", "EASY", wins_to_level_up=2)
        meta = nivel("parejas", "MEDIUM", goal_score=100)
        ronda(leo), ronda(leo, puntaje=700), ronda(leo)
        nivel("parejas", "MEDIUM", **meta)
        nivel("parejas", "EASY", wins_to_level_up=10)
        igual(avance(leo), ("MEDIUM", 1), "nivel medio y una victoria")
        extras = corazones(leo)[1]
        a_medias = empezar(leo, cual="EASY")

        def semana_pasada(quien):
            sin_reglas(
                "UPDATE user_game_progress SET week_start = week_start - 7, hearts_day = hearts_day - 7, week_score_at = week_score_at - interval '7 days' WHERE user_id = %s",
                quien.id,
            )
            sin_reglas(
                "UPDATE game_sessions SET started_at = started_at - interval '7 days', finished_at = finished_at - interval '7 days' WHERE user_id = %s", quien.id
            )

        semana_pasada(leo)
        vista = leo.fila("SELECT unlocked_level::text, win_streak, best_score, week_best_score, week_position FROM fn_get_games() WHERE game_code = 'parejas'")
        igual(vista, ("EASY", 0, 700, None, None), "semana nueva: fácil, sin racha ni puesto, y con su récord")
        igual(corazones(leo), (3, extras), "conserva los extra y tiene los gratis del día")
        igual(leo.uno("SELECT status::text FROM fn_game_abandon(%s, %s)", a_medias, leo.id), "ABANDONED", "abandonar una partida de la semana pasada")
        ronda(leo)
        vieja = empezar(leo)
        sin_reglas("UPDATE game_sessions SET started_at = started_at - interval '7 days' WHERE id = %s", vieja)
        terminar(leo, vieja, puntaje=800)
        pasada = dueno("SELECT fn_game_week_start(fn_local_today()) - 7")
        ver(
            dueno("SELECT count(*) FROM fn_game_standings('parejas', %s) WHERE user_id = %s AND best_score = 800", pasada, leo.id) == 1,
            "una ronda cuenta para la semana en que empezó",
        )
    finally:
        nivel("parejas", "EASY", **(antes_facil | {"wins_to_level_up": 10}))
        nivel("parejas", "HARD", **antes_dificil)
        parametro("game_max_sessions_per_day", antes_tope)
        parametro("game_daily_coin_cap", antes_cap)
        parametro("game_coin_spend_pct", antes_parte)


@seccion("El ranking de cada juego (CP-103, CP-104, CP-113)")
def _():
    codigo = "ranking_" + uuid.uuid4().hex[:6]
    premiado, apagado, vacio = codigo + "a", codigo + "b", codigo + "c"
    for juego in (premiado, apagado, vacio):
        ADMIN.uno("INSERT INTO games (code, name, is_active, ranking_top_n) VALUES (%s, %s, TRUE, 3) RETURNING code", juego, juego)
    tienda = Tienda(60)
    # Las semanas de los juegos empiezan en domingo. Los puntos se ganan hoy y después se pasan de semana.
    gente = [con_compra(tienda, monedas=1) for _ in range(5)]
    ronda(gente[0], premiado, puntaje=900), ronda(gente[1], premiado, puntaje=500), ronda(gente[2], premiado, puntaje=500)
    ronda(gente[3], premiado, puntaje=300)
    marcada = ronda(gente[4], premiado, puntaje=99_000)
    igual(marcada["marcada"], True, "un puntaje imposible queda marcado")
    en_vivo = lambda juego=premiado: [f[0] for f in gente[0].filas("SELECT user_id FROM vw_game_leaderboard WHERE game_code = %s ORDER BY rank_position", juego)]
    mi_puesto = lambda quien: quien.fila("SELECT best_score, rank_position FROM fn_my_game_week(%s)", premiado)
    igual(en_vivo()[:4], [g.id for g in gente[:4]], "en el empate, primero quien llegó antes; la marcada no entra")
    igual([mi_puesto(g) for g in gente], [(900, 1), (500, 2), (500, 3), (300, 4), None], "el puesto de cada una es el del ranking")
    sin_reglas("UPDATE users SET is_blocked = TRUE, blocked_at = now() WHERE id = %s", gente[0].id)
    igual((en_vivo()[0], mi_puesto(gente[1])), (gente[1].id, (500, 1)), "si bloquean al primero, todos suben")
    sin_reglas("UPDATE users SET is_blocked = FALSE, blocked_at = NULL WHERE id = %s", gente[0].id)

    tramposa = dueno("SELECT id FROM game_sessions WHERE user_id = %s AND game_code = %s", gente[0].id, premiado)
    anular = lambda nota="Trampa", quien=ADMIN: quien.uno("SELECT id FROM fn_admin_void_game_session(%s, %s)", tramposa, nota)
    vende = vendedor(tienda.carrito)
    habia = saldo(gente[0])
    rechaza("AP010", lambda: anular(quien=Quien(vende.id, PANEL)), "un vendedor anula una partida")
    rechaza("AP013", lambda: anular(" "), "anularla sin nota")
    anular()
    rechaza("AP015", anular, "anularla dos veces")
    igual((en_vivo()[0], mi_puesto(gente[0]), saldo(gente[0])), (gente[1].id, None, habia), "sale del ranking y no se tocan sus monedas")
    rechaza("AP002", lambda: dueno("UPDATE game_sessions SET score = 1 WHERE id = %s", tramposa), "editar una partida, aun como propietario")

    # Cerrar la semana.
    ronda(gente[0], apagado, puntaje=400)
    ADMIN.filas("UPDATE games SET ranking_reward_product_id = %s, ranking_reward_tc = 0.1 WHERE code = %s", tienda.producto, premiado)
    ADMIN.filas("UPDATE games SET is_active = FALSE WHERE code = %s", apagado)
    vivo = en_vivo()[:3]
    mover_partidas(7, gente, (premiado, apagado))
    a_la_vez(4, lambda i, c: TAREAS.filas("CALL sp_close_ranking('WEEKLY_GAME')", con=c[PANEL]))
    podio = lambda juego: [
        f[0]
        for f in conexion(DUENO)
        .execute("SELECT r.user_id FROM ranking_results r JOIN ranking_closures c ON c.id = r.closure_id WHERE c.game_code = %s ORDER BY rank_position", (juego,))
        .fetchall()
    ]
    igual((podio(premiado), podio(apagado), podio(vacio)), (vivo, [gente[0].id], []), "un podio por juego, también del que se apagó; sin partidas no hay cierre")
    igual(
        [dueno("SELECT count(*) FROM user_rewards WHERE user_id = %s AND source = 'GAME_RANKING'", g.id) for g in gente],
        [0, 1, 1, 1, 0],
        "el premio se entrega una vez",
    )
    igual(
        gente[1].uno("SELECT count(*) FROM vw_reward_history WHERE user_id = %s AND source = 'GAME_RANKING'", gente[1].id),
        2,
        "y sale en su historial, con las monedas",
    )
    esta = dueno("SELECT fn_game_week_start(fn_local_today())")
    rechaza("AP012", lambda: TAREAS.filas("CALL sp_close_ranking('WEEKLY_GAME', %s)", esta), "cerrar la semana en curso")

    # Una semana vieja se recupera, salvo si las reglas del juego cambiaron después.
    ronda(gente[4], vacio, puntaje=200)
    mover_partidas(21, gente, (vacio,))
    TAREAS.filas("CALL sp_close_ranking('WEEKLY_GAME')")
    igual(podio(vacio), [], "el juego cambió hace menos de tres semanas: no se cierra")
    sin_reglas("UPDATE games SET updated_at = now() - interval '60 days' WHERE code = %s", vacio)
    TAREAS.filas("CALL sp_close_ranking('WEEKLY_GAME')")
    igual(podio(vacio), [gente[4].id], "si no cambió, se recupera")
    ADMIN.filas("UPDATE games SET is_active = FALSE WHERE code = ANY (%s)", [premiado, apagado, vacio])


@seccion("Corazones (CP-128)")
def _():
    encender("parejas", "bloques")
    tienda = Tienda(60)
    ana = con_compra(tienda, monedas=1)
    dar_corazones(ana, -corazones(ana)[1])  # el que trajo su compra
    igual(corazones(ana), (3, 0), "tres gratis cada día")
    ronda(ana, quedan=1)
    igual(corazones(ana), (3, 0), "perder dos y ganar los devuelve todos")
    igual((ronda(ana, gana=False, puntaje=50, quedan=2)["gana"], corazones(ana)), (False, (3, 0)), "llegar al final con corazones y sin ganar, también")
    dar_corazones(ana, 1)
    ronda(ana, gana=False)
    igual(corazones(ana), (0, 1), "perderlos todos gasta primero los gratis")
    igual(corazones(ana, "bloques")[0], 3, "solo los de ese juego")
    partida = empezar(ana)
    igual(dueno("SELECT round_hearts FROM game_sessions WHERE id = %s", partida), 1, "con uno se juega con uno")
    pasaron(partida, 60)
    terminar(ana, partida, False, 50, 0)
    rechaza("AP006", lambda: empezar(ana), "sin corazones")
    otro_dia(ana)
    igual(corazones(ana), (3, 0), "al día siguiente vuelven tres, sin acumularse")

    # Mezclar gratis y extra: cada uno vuelve a su sitio.
    sin_reglas("UPDATE user_game_progress SET hearts_used = 2, hearts_day = fn_local_today() WHERE user_id = %s AND game_code = 'parejas'", ana.id)
    dar_corazones(ana, 5)
    partida = empezar(ana)
    igual(corazones(ana), (0, 3), "arriesga uno gratis y dos extra")
    pasaron(partida, 60)
    terminar(ana, partida)
    igual(corazones(ana), (1, 5), "y al ganar cada uno vuelve a su sitio")
    # Cruzar la medianoche: al terminar ya es otro día y los gratis están completos.
    partida = empezar(ana)
    sin_reglas("UPDATE user_game_progress SET hearts_day = hearts_day - 1 WHERE user_id = %s", ana.id)
    sin_reglas("UPDATE game_sessions SET started_at = started_at - interval '1 day' WHERE id = %s", partida)
    terminar(ana, partida)
    igual(corazones(ana), (3, 5), "una ronda que cruzó la medianoche no regala de más")

    # Comprar.
    paquete = digital("Corazones", "DIGITAL_HEART", "0.10", digital_amount=3, game_code="parejas")
    salidas = a_la_vez(8, lambda i, c: comprar_digital(ana, paquete, con=c[COMUN]))
    compradas = sum(not isinstance(s, str) for s in salidas)
    igual(corazones(ana), (3, 5 + 3 * compradas), f"8 compras a la vez ({salidas})")
    rechaza("AP017", lambda: comprar_digital(estudiante(), paquete), "comprarlos con monedas sin el reglamento")
    rechaza(
        "AP007",
        lambda: comprar_digital(ana, digital("De un juego apagado", "DIGITAL_HEART", "0.10", digital_amount=3, game_code="obstaculos")),
        "para un juego apagado",
    )
    ana.fila("SELECT id FROM fn_pause_gamification(%s, 1)", ana.id)
    rechaza("AP003", lambda: comprar_digital(ana, paquete), "en autoexclusión")
    ADMIN.fila("SELECT id FROM fn_pause_gamification(%s, 0)", ana.id)

    # Comprar, jugar y recibir regalos a la vez.
    varios = [con_compra(tienda, monedas=3) for _ in range(3)]

    def mezcla(i, c):
        quien, hechos = varios[i % 3], []
        for paso in range(3):
            try:
                if i % 3 == 0:
                    comprar_digital(quien, paquete, con=c[COMUN])
                elif i % 3 == 1:
                    dar_corazones(quien, 1, con=c[PANEL])
                else:
                    partida = empezar(quien, con=c[COMUN])
                    terminar(quien, partida, False, 0, 0, con=c[COMUN])
                hechos.append("ok")
            except psycopg.Error as error:
                hechos.append(error.sqlstate)
        return hechos

    codigos = {h for s in a_la_vez(30, mezcla) for h in (s if isinstance(s, list) else [s])}
    ver(
        not codigos & {"40P01", "55P03", "57014"} and all(re.fullmatch(r"ok|AP0\d\d", x) for x in codigos), f"90 operaciones a la vez, sin interbloqueos ({codigos})"
    )
    igual(dueno("SELECT count(*) FROM vw_ledger_mismatches"), 0, "y los saldos cuadran con su libro")


# ------------------------------------------------------------------------------------------------ monedas, comprobantes y el Pase


@seccion("El Pase: comprarlo y lo que da (CP-75)")
def _():
    encender("parejas")
    tienda = Tienda(60)
    tienda.caja()
    pase = dueno("SELECT id FROM products WHERE type = 'PASS' AND is_active")
    ana, eva = con_compra(tienda, monedas=20), estudiante(monedas=20)
    de_miembros = digital("Gorra de miembros", "AVATAR_ITEM", avatar_slot="HAT", avatar_asset_key="gorra_" + uuid.uuid4().hex[:6], members_only=True)
    if not dueno("SELECT fn_pass_season_id()"):
        rechaza("AP014", lambda: comprar_digital(ana, pase, "DEUNA"), "comprar el Pase sin temporada")
    temporada()
    sin_reglamento = estudiante()
    rechaza("AP017", lambda: comprar_digital(sin_reglamento, pase, "DEUNA"), "comprar el Pase sin aceptar el reglamento")
    rechaza("AP014", lambda: comprar_digital(ana, de_miembros), "comprar lo de miembros sin el Pase")
    igual(ana.uno("SELECT count(*) FROM fn_get_digital_catalog() WHERE product_id = %s", de_miembros), 0, "y no se le muestra")
    salidas = a_la_vez(2, lambda i, c: comprar_digital(ana, pase, "DEUNA", con=c[COMUN]))
    igual([s for s in salidas if isinstance(s, str)], ["AP007"], f"comprarlo en dos teléfonos ({salidas})")
    validar(next(s for s in salidas if not isinstance(s, str)))
    igual(ana.uno("SELECT has_premium FROM fn_get_pass()"), True, "lo tiene")
    igual(
        dueno("SELECT fn_pass_ends_at(%s) = fn_local_midnight((SELECT ends_on FROM pass_seasons WHERE id = fn_pass_season_id()) + 1)", ana.id),
        True,
        "hasta que termina la temporada",
    )
    rechaza("AP007", lambda: comprar_digital(ana, pase, "DEUNA"), "comprarlo otra vez")
    igual(ana.uno("SELECT count(*) FROM fn_get_digital_catalog() WHERE product_id = %s", de_miembros), 1, "ahora ve lo de miembros")
    igual(estado(comprar_digital(ana, de_miembros)), "DELIVERED", "y lo compra")

    # 2,00 USD con el Pase: 1,5 veces los puntos, dos corazones en cada juego y 3 % en monedas.
    pedido = pedir(ana, tienda, cantidad=4)
    juegos = dueno("SELECT count(*) FROM games WHERE is_active")
    entregar(tienda, pedido)
    libro = lambda moneda: dueno("SELECT COALESCE(sum(delta), 0) FROM wallet_ledger WHERE order_id = %s AND currency = %s::wallet_currency_enum", pedido, moneda)
    igual((libro("POINTS"), libro("HEARTS")), (60, 2 * juegos), "4,00 USD con el Pase: puntos y corazones")
    igual(float(dueno("SELECT sum(amount) FROM coin_ledger WHERE order_id = %s", pedido)), 0.10909, "y monedas")

    regalar = lambda quien, nota: ADMIN.uno("SELECT fn_admin_grant_pass(%s, %s)", quien.id, nota)
    rechaza("AP013", lambda: regalar(eva, " "), "regalarlo sin nota")
    igual([regalar(eva, "Ganó el concurso"), regalar(eva, "Otra vez")], [True, False], "regalarlo dos veces no hace nada más")
    igual(eva.uno("SELECT count(*) FROM vw_reward_history WHERE user_id = %s AND reward ILIKE '%%pase%%'", eva.id), 1, "el regalado sale en su historial")
    otra = estudiante()
    salidas = a_la_vez(5, lambda i, c: ADMIN.uno("SELECT fn_admin_grant_pass(%s, 'Prueba')", otra.id, con=c[PANEL]))
    igual(salidas.count(True), 1, f"regalarlo 5 veces a la vez ({salidas})")


@seccion("TiendaCoin no se compra ni se retira (CP-48, CP-49, CP-50, CP-51, CP-61, CP-87, CP-89)")
def _():
    # Buscar en el catálogo de la base una forma de cargar, retirar o transferir monedas.
    igual(
        dueno(
            "SELECT string_agg(e.enumlabel, ' ') FROM pg_enum e JOIN pg_type t ON t.oid = e.enumtypid WHERE t.typname IN ('coin_reason_enum', 'product_type_enum')"
            " AND e.enumlabel ~ '(WITHDRAW|TRANSFER|CASH_OUT|TOP_UP|DEPOSIT|COIN_PURCHASE|STORE_COIN)'"
        ),
        None,
        "motivos o productos para cargar o sacar monedas",
    )
    igual(
        dueno(
            "SELECT string_agg(proname, ' ') FROM pg_proc WHERE pronamespace = 'public'::regnamespace"
            " AND proname ~ '(withdraw|transfer|cash_?out|top_?up|deposit|buy_coin|sell_coin|exchange)'"
        ),
        None,
        "funciones para cargar o sacar monedas",
    )
    igual(
        dueno("SELECT string_agg(relname, ' ') FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relname ~ '(withdraw|transfer|topup|deposit|payout)'"),
        None,
        "tablas",
    )
    igual(dueno("SELECT string_agg(key, ' ') FROM app_settings WHERE key ~ '(withdraw|transfer|top_?up|coin_sale|deposit|payout)'"), None, "parámetros")
    igual(
        dueno(
            "SELECT string_agg(table_name || '.' || column_name, ' ') FROM information_schema.columns WHERE table_schema = 'public'"
            " AND column_name ~ '(birth|guardian|parent_|tutor|representa|^age$|_age$)'"
        ),
        None,
        "columnas con la edad o un representante",
    )
    rechaza("AP010", lambda: parametro("store_coin_usd_value", "2"), "el administrador cambia el valor de la moneda")

    # Sin la casilla del registro no pide ni juega; con ella y el reglamento, sí.
    tienda = Tienda(100)
    nuevo = estudiante(casilla=False)
    ADMIN.uno("SELECT fn_coin_admin_adjust(%s, 3, 'Prueba', 'ADMIN_GRANT')", nuevo.id)
    aceptar = lambda quien, cual: quien.uno("SELECT id FROM fn_accept_legal_document(%s, %s)", nuevo.id, cual)
    rechaza("AP017", lambda: pedir(nuevo, tienda, "STORE_COIN"), "pedir sin la casilla")
    rechaza("AP017", lambda: nuevo.fila("SELECT * FROM fn_spin_roulette(%s)", nuevo.id), "girar sin la casilla")
    rechaza("AP010", lambda: aceptar(estudiante(), "DECLARACION_EDAD"), "que otro la marque")
    aceptar(nuevo, "DECLARACION_EDAD")
    aceptar(nuevo, "REGLAMENTO_MONEDAS")
    igual(estado(pedir(nuevo, tienda, "STORE_COIN")), "VERIFIED", "al marcarla, paga con TiendaCoin")
    ver(nuevo.fila("SELECT * FROM fn_spin_roulette(%s)", nuevo.id), "y gira")

    # Los precios en monedas.
    ana = estudiante(monedas=30)
    en_dolares = lambda cual: float(dueno("SELECT price FROM products WHERE id = %s", cual))
    especial = tienda.nuevo_producto(20, nombre="Especial")
    ADMIN.filas("UPDATE products SET coin_price = 2, is_special = TRUE WHERE id = %s", especial)
    igual(en_dolares(especial), 2.2, "un especial de 2 TC equivale a 2,20 USD")
    rechaza("23514", lambda: digital("Especial sin precio", "PHYSICAL", "1.00", is_special=True), "un especial sin precio en monedas")
    rechaza("23514", lambda: digital("Regalado", "PHYSICAL", "0.00"), "un producto del carrito a cero")
    barato = tienda.nuevo_producto(20, "0.75", "Jugo")
    oferta = promocion(barato, "0.25", por_persona=3)
    antes = saldo(ana)

    def comprar(cual, cantidad=1, precio=None, promo=None, pago="STORE_COIN"):
        if precio is None:
            precio = en_monedas(cual) if pago == "STORE_COIN" else en_dolares(cual)
        pedido = pedir(ana, tienda, pago, lineas=[linea(cual, cantidad, precio, pago == "STORE_COIN") | ({"promotion_id": str(promo)} if promo else {})])
        if pago == "STORE_COIN":  # solo caben tres pedidos abiertos
            entregar(tienda, pedido)
        return pedido

    gasto = lambda pedido: float(dueno("SELECT total_coins FROM orders WHERE id = %s", pedido))
    uno = comprar(barato, 3, "0.25", oferta)
    igual((gasto(uno), round(antes - saldo(ana), 6)), (0.75, 0.75), "tres unidades de una promoción a 0,25 TC")
    rechaza("AP014", lambda: comprar(barato, 1, "0.25", oferta), "una cuarta, con tope de tres por persona")
    rechaza("AP014", lambda: pedir(ana, tienda, "CASH", lineas=[linea(barato, 1, "0.28") | {"promotion_id": str(oferta)}]), "pagar la promoción en efectivo")
    vencida = promocion(barato, "0.25")
    ADMIN.filas("UPDATE promotions SET ends_at = now() - interval '1 minute', starts_at = now() - interval '1 day' WHERE id = %s", vencida)
    rechaza("AP014", lambda: comprar(barato, 1, "0.25", vencida), "una promoción vencida")
    igual(gasto(comprar(barato)), 0.681818, "0,75 USD son 0,681818 TC")
    igual(gasto(comprar(especial)), 2.0, "el especial, 2 TC exactos")
    rechaza("AP014", lambda: comprar(especial, pago="CASH"), "el especial en efectivo")
    igual(estado(comprar(barato, pago="CASH")), "PENDING_CASH", "el normal también se paga en efectivo")
    texto = rechaza("AP007", lambda: comprar(barato, precio="0.60"), "confirmar un precio viejo")
    ver("0.681818" in texto, "el error dice el precio nuevo")
    temporada()
    pase = dueno("SELECT id FROM products WHERE type = 'PASS' AND is_active")
    ana = estudiante(monedas=5)  # quien ya gastó más de 5 TC necesita su PIN
    igual((gasto(comprar_digital(ana, pase)), dueno("SELECT fn_pass_active(%s)", ana.id)), (3.636364, True), "el Pase, 3,636364 TC, y se activa")
    igual(ana.uno("SELECT count(*) FROM fn_get_active_catalog(%s) WHERE coin_price IS NULL", tienda.escuela), 0, "todo el catálogo dice su precio en TiendaCoin")

    # 61 días sin moverlas no pasa nada; 182, vencen.
    quieta = estudiante(monedas=4)
    hace = lambda dias: [
        sin_reglas(f"UPDATE {t} SET {c} = now() - make_interval(days => %s) WHERE {q} = %s", dias, quieta.id)
        for t, c, q in (
            ("coin_ledger", "created_at", "user_id"),
            ("login_attempts", "created_at", "user_id"),
            ("users", "last_login_at", "id"),
            ("users", "created_at", "id"),
        )
    ]
    hace(61)
    TAREAS.filas("CALL sp_expire_inactive_coins()")
    igual(saldo(quieta), 4.0, "a los 61 días sin actividad")
    hace(182)
    TAREAS.filas("CALL sp_expire_inactive_coins()")
    igual((saldo(quieta), dueno("SELECT count(*) FROM coin_ledger WHERE user_id = %s AND reason = 'EXPIRED'", quieta.id)), (0.0, 1), "a los 182 vence el saldo")

    # Eliminar una cuenta con un pedido pagado con monedas: primero se anula y después se liquida.
    adios = estudiante(monedas=3)
    pagado = pedir(adios, tienda, "STORE_COIN")
    ADMIN.uno("SELECT fn_anonymize_user(%s, 'Se liquidó')", adios.id)
    igual((estado(pagado), saldo(adios)), ("CANCELLED", 0.0), "su pedido se anula y el saldo queda en cero")


@seccion("Lo digital en efectivo y los cambios de personaje (CP-130, CP-131, CP-133)")
def _():
    ADMIN.filas("UPDATE games SET is_active = TRUE WHERE code = 'parejas'")
    tienda = Tienda(30)
    tienda.caja()
    vende, ana = vendedor(tienda.carrito), estudiante(monedas=5)
    prenda = lambda **mas: digital("Gorra", "AVATAR_ITEM", avatar_slot="HAT", avatar_asset_key="gorra_" + uuid.uuid4().hex[:8], **mas)
    tiene = lambda quien, cual: dueno("SELECT count(*) FROM user_avatar_items WHERE user_id = %s AND product_id = %s", quien.id, cual)
    gorra = prenda()
    pedido = comprar_digital(ana, gorra, "CASH", tienda)
    igual(
        (vende.uno("SELECT digital_only FROM vw_vendor_active_orders WHERE order_id = %s", pedido), tiene(ana, gorra)),
        (True, 0),
        "el vendedor ve que solo debe cobrar",
    )
    entregar(tienda, pedido, vende)
    igual(tiene(ana, gorra), 1, "llega al cobrar")
    igual(dueno("SELECT sum(delta) FROM wallet_ledger WHERE order_id = %s AND currency = 'POINTS'", pedido), 10, "con sus puntos")
    for vuelta in range(3):
        sin_pagar = comprar_digital(ana, prenda(), "CASH", tienda)
        vencer(sin_pagar)
        igual((motivo(sin_pagar), faltas(ana)), ("CANCELLED NOT_PAID", 0), "algo digital sin pagar se anula sin falta")
    limitada = comprar_digital(ana, prenda(max_supply=5), "CASH", tienda)
    vencer(limitada)
    igual((estado(limitada), faltas(ana)), ("ABANDONED", 1), "apartar una edición limitada y no pagarla sí es falta")
    comida = pedir(estudiante(), tienda, lineas=[linea(tienda.producto), linea(prenda())])
    vencer(comida)
    igual(estado(comida), "ABANDONED", "con comida, también")
    cerrado = Tienda(5)
    nadie = comprar_digital(estudiante(), prenda(), "CASH", cerrado)
    vencer(nadie)
    igual(motivo(nadie), "CANCELLED NO_SERVICE", "si nadie abrió la caja, sin atención")

    # Los cambios de personaje: primero los gratis, después los comprados y al final monedas.
    cambio = dueno("SELECT id FROM products WHERE type = 'CHARACTER_CHANGE' AND is_active LIMIT 1")
    leo = estudiante(monedas=5)
    entregar(tienda, comprar_digital(leo, cambio, "CASH", tienda), vende)
    validar(comprar_digital(leo, cambio, "DEUNA"))
    comprar_digital(leo, cambio)
    comprados = lambda: dueno("SELECT character_credits FROM user_game_stats WHERE user_id = %s", leo.id)
    igual(comprados(), 3, "comprados en efectivo, por transferencia y con TiendaCoin")
    iniciales = [f[0] for f in conexion(DUENO).execute("SELECT p.id FROM products p WHERE p.is_active AND fn_is_starter_character(p)").fetchall()]
    puesto = lambda: dueno("SELECT product_id FROM user_avatar_equipped WHERE user_id = %s AND slot = 'CHARACTER'", leo.id)
    otro = lambda: next(i for i in iniciales if i != puesto())
    cambiar = lambda a, precio, con=None: leo.uno("SELECT paid_tc::float FROM fn_change_character(%s, %s, %s::numeric)", leo.id, a, precio, con=con)
    cambiar(otro(), 0)
    igual(comprados(), 3, "el primero es gratis y no gasta los comprados")
    destino = otro()
    a_la_vez(6, lambda i, c: cambiar(destino, 0, con=c[COMUN]))
    igual((comprados(), puesto()), (2, destino), "6 toques a la vez gastan uno")
    cambiar(otro(), 0), cambiar(otro(), 0)
    igual((comprados(), float(leo.uno("SELECT fn_character_change_price(%s, %s)", leo.id, otro()))), (0, 0.25), "sin comprados, vuelve a costar monedas")
    precios = lambda: tuple(
        float(x)
        for x in conexion(DUENO)
        .execute("SELECT price, fn_line_unit_coins(id), fn_setting_numeric('character_change_price_tc') FROM products WHERE id = %s", (cambio,))
        .fetchone()
    )
    antes = parametro("character_change_price_tc", "0.5")
    igual(precios(), (0.55, 0.5, 0.5), "un solo parámetro cambia los tres precios")
    parametro("character_change_price_tc", "0")
    rechaza("AP007", lambda: pedir(leo, tienda, "STORE_COIN", lineas=[linea(cambio, 1, 0, True)]), "en cero no se vende: es gratis")
    parametro("character_change_price_tc", antes)
    igual(precios(), (0.28, 0.25, 0.25), "y vuelven")

    # Corazones con dinero: apagar la venta respeta lo que ya se pidió.
    corazones = digital("Corazones", "DIGITAL_HEART", digital_amount=3, game_code="parejas")
    eva = estudiante(monedas=1)
    suyos = lambda: dueno("SELECT COALESCE(max(hearts), 0) FROM user_game_progress WHERE user_id = %s AND game_code = 'parejas'", eva.id)
    entregar(tienda, comprar_digital(eva, corazones, "CASH", tienda), vende)
    pendiente = comprar_digital(eva, corazones, "DEUNA")
    parametro("heart_sales_enabled", "false")
    try:
        rechaza("AP014", lambda: comprar_digital(eva, corazones, "DEUNA"), "comprar con la venta apagada")
        validar(pendiente)
        igual(suyos(), 6, "lo ya pedido se respeta")
    finally:
        parametro("heart_sales_enabled", "true")
    igual(
        dueno("SELECT count(*) FROM audit_log WHERE table_name = 'app_settings' AND row_key = 'heart_sales_enabled' AND actor_id = %s", ADMIN.id) >= 2,
        True,
        "cada cambio queda en la bitácora",
    )
    partida = eva.uno("SELECT id FROM fn_game_start(%s, 'parejas')", eva.id)
    ADMIN.uno("SELECT fn_anonymize_user(%s, 'Prueba')", eva.id)
    igual(
        (dueno("SELECT status::text FROM game_sessions WHERE id = %s", partida), dueno("SELECT anonymized_at IS NOT NULL FROM users WHERE id = %s", eva.id)),
        ("EXPIRED", True),
        "eliminar la cuenta cierra su partida",
    )


@seccion("Comprobantes rechazados y reclamos (CP-111, CP-132, CP-140)")
def _():
    tienda = Tienda(200)
    ana = con_compra(tienda, monedas=9)
    rechazar = lambda cual, falso=True, con=None: ADMIN.uno("SELECT status::text FROM fn_reject_deuna_receipt(%s, %s)", cual, falso, con=con)
    por_deuna = lambda quien=ana: pedir(quien, tienda, "DEUNA")
    falsos = lambda quien=ana: dueno("SELECT fn_fake_receipts(%s)", quien.id)
    suspendida = lambda quien=ana: dueno("SELECT deuna_suspended_until > now() + interval '29 days' FROM users WHERE id = %s", quien.id)
    borroso, primero = por_deuna(), por_deuna()
    rechazar(borroso, False)
    rechazar(primero)
    igual((falsos(), suspendida()), (1, None), "una foto borrosa no cuenta y el primero solo avisa")
    segundo = por_deuna()
    rechazar(segundo)
    igual((falsos(), suspendida()), (2, True), "el segundo suspende la transferencia 30 días")
    rechaza("AP003", por_deuna, "pagar por transferencia")
    igual((estado(pedir(ana, tienda, "STORE_COIN")), estado(pedir(ana, tienda))), ("VERIFIED", "PENDING_CASH"), "con TiendaCoin y en efectivo sí puede")

    eva = con_compra(tienda)
    dos = [por_deuna(eva), por_deuna(eva)]
    a_la_vez(2, lambda i, c: rechazar(dos[i], con=c[PANEL]))
    igual((falsos(eva), suspendida(eva)), (2, True), "dos rechazos a la vez se cuentan los dos")
    ADMIN.uno("SELECT id FROM fn_unblock_user(%s)", eva.id)
    igual((falsos(eva), bool(suspendida(eva))), (0, False), "al levantarla, los anteriores dejan de contar")
    viejo = por_deuna(eva)
    rechazar(viejo)
    sin_reglas("UPDATE orders SET cancelled_at = now() - interval '91 days' WHERE id = %s", viejo)
    igual(falsos(eva), 0, "uno de hace 91 días no cuenta")
    igual(rechazar(por_deuna(Quien())), "CANCELLED", "rechazar el de un invitado")
    # El dinero que nunca llegó también cuenta, y devolverlo lo descuenta.
    caduco = por_deuna(eva)
    vencer(caduco)
    ADMIN.uno("SELECT fn_mark_payment_missing(%s, 'No aparece')", caduco)
    igual(falsos(eva), 1, "un pago que nunca llegó")
    ADMIN.uno("SELECT fn_register_refund(%s, 'Apareció')", caduco)
    igual(falsos(eva), 0, "si se devuelve el dinero, deja de contar")

    # Reclamos.
    abrir = lambda cual, quien=ana, numero="TX" + uuid.uuid4().hex[:10], texto="Sí pagué": quien.uno(
        "SELECT id FROM fn_open_receipt_claim(%s, %s, %s)", cual, numero, texto
    )
    responder = lambda cual, que, texto="Revisado", numero=None, quien=ADMIN, con=None: quien.uno(
        "SELECT status::text FROM fn_resolve_receipt_claim(%s, %s::receipt_claim_status_enum, %s, %s)", cual, que, texto, numero, con=con
    )
    igual(
        ana.uno("SELECT count(*) FROM vw_user_rejected_receipts WHERE order_id = %s AND receipt_image_url IS NOT NULL", primero), 1, "ve el rechazado con su captura"
    )
    rechaza("AP010", lambda: abrir(primero, eva), "reclamar por un pedido ajeno")
    reclamo = abrir(primero)
    igual(abrir(primero), reclamo, "reclamar dos veces no abre otro")
    igual(
        ADMIN.uno("SELECT receipt_image_url IS NOT NULL FROM vw_admin_receipt_claims WHERE claim_id = %s", reclamo),
        True,
        "el administrador lo ve con la captura ya subida",
    )
    vende = vendedor(tienda.carrito)
    for quien, nombre in ((ana, "un estudiante"), (vende, "un vendedor")):
        rechaza("AP010", lambda: responder(reclamo, "REJECTED", quien=Quien(quien.id, PANEL)), f"{nombre} lo responde")
    rechaza("AP013", lambda: responder(reclamo, "REJECTED", " "), "responder sin texto")
    rechaza("AP007", lambda: responder(reclamo, "PAYMENT_FOUND"), "encontrar el pago sin su número")
    validado, numero = por_deuna(eva), "TX" + uuid.uuid4().hex[:12]
    ADMIN.uno("SELECT fn_validate_deuna_payment(%s, %s)", validado, numero)
    rechaza("23505", lambda: responder(reclamo, "PAYMENT_FOUND", numero=numero), "con el número de otro pedido")
    rechaza("AP001", lambda: ADMIN.uno("SELECT fn_anonymize_user(%s, 'x')", ana.id), "eliminar la cuenta con un reclamo abierto")
    sin_reglas("UPDATE orders SET cancelled_at = now() - interval '100 days' WHERE id = %s", primero)
    igual(TAREAS.uno("SELECT count(*) FROM fn_receipts_to_purge(100000) WHERE order_id = %s", primero), 0, "la captura no se borra con el reclamo abierto")
    sin_reglas("UPDATE orders SET cancelled_at = now() WHERE id = %s", primero)

    cobros = lambda: sum(f["amount_usd"] for f in reporte("flujo_dinero") if f["concept"] == "COBRO_SIN_VALIDAR")
    todo = lambda: float(sum(f["amount_usd"] for f in reporte("flujo_dinero")))
    antes = cobros()
    salidas = a_la_vez(2, lambda i, c: responder(reclamo, "PAYMENT_FOUND", numero="TX" + uuid.uuid4().hex[:12], con=c[PANEL]))
    igual(sorted(salidas), ["AP001", "PAYMENT_FOUND"], "dos administradores responden a la vez")
    igual((falsos(), bool(suspendida())), (1, False), "deja de contar y la suspensión se levanta sola")
    igual(
        (ADMIN.uno("SELECT refund_check FROM vw_admin_pending_refunds WHERE order_id = %s", primero) is not None, float(cobros() - antes)),
        (True, 1.0),
        "pasa a devoluciones y entra al flujo ese día",
    )
    igual((responder(abrir(segundo), "HONEST_MISTAKE"), falsos()), ("HONEST_MISTAKE", 0), "el error de buena fe solo deja de contar")
    tercero = por_deuna()
    rechazar(tercero)
    igual((responder(abrir(tercero), "REJECTED"), falsos()), ("REJECTED", 1), "mantener el rechazo no cambia nada")
    rechaza("AP001", lambda: abrir(tercero), "reclamar por lo ya respondido")
    cuarto = por_deuna()
    rechazar(cuarto, False)
    sin_reglas("UPDATE orders SET cancelled_at = now() - interval '31 days' WHERE id = %s", cuarto)
    rechaza("AP012", lambda: abrir(cuarto), "reclamar a los 31 días")
    invitado = por_deuna(Quien())
    rechazar(invitado)
    qr = dueno("SELECT qr_token FROM orders WHERE id = %s", invitado)
    rechaza(
        "AP007",
        lambda: Quien().uno("SELECT id FROM fn_open_receipt_claim(p_qr_token => %s, p_reference => 'TX1', p_message => 'Soy Ana')", qr),
        "un invitado deja sus datos",
    )
    ver(Quien().uno("SELECT id FROM fn_open_receipt_claim(p_qr_token => %s, p_reference => 'TX1')", qr), "un invitado reclama con su QR")
    quinto = por_deuna()
    rechazar(quinto, False)
    sexto = por_deuna()
    rechazar(sexto, False)
    sin_reglas("UPDATE users SET is_blocked = TRUE, blocked_at = now() WHERE id = %s", ana.id)
    ver(abrir(sexto), "con la cuenta bloqueada sí puede reclamar")
    ADMIN.uno("SELECT id FROM fn_admin_set_user_active(%s, FALSE)", ana.id)
    rechaza(("AP003", "AP010"), lambda: abrir(quinto), "reclamar con la cuenta inactiva")

    # El dinero que entra y sale: un pago confirmado y devuelto suma cero, y uno que nunca se validó, también.
    base = todo()
    otro = pedir(eva, tienda, "DEUNA", 2)
    validar(otro)
    igual(round(todo() - base, 2), 2.0, "confirmar 2,00 USD los suma ese día")
    ADMIN.uno("SELECT fn_cancel_order(%s, 'OUT_OF_STOCK')", otro)
    ADMIN.uno("SELECT fn_register_refund(%s, 'R')", otro)
    igual(round(todo() - base, 2), 0.0, "al devolverlos vuelve a cero")
    nunca = por_deuna(eva)
    vencer(nunca)
    ADMIN.uno("SELECT fn_register_refund(%s, 'R')", nunca)
    igual(round(todo() - base, 2), 0.0, "devolver uno que nunca se validó tampoco descuadra")


@seccion("Referidos: cuándo no se premia (CP-116)")
def _():
    tienda = Tienda(100)
    tienda.caja()
    barato = tienda.nuevo_producto(50, "0.75", "Jugo")
    codigo = lambda q: dueno("SELECT referral_code FROM users WHERE id = %s", q.id)
    invitar = lambda quien, padrino: quien.uno("SELECT id FROM fn_set_referrer(%s, %s)", quien.id, codigo(padrino))
    premios = lambda q: dueno("SELECT count(*) FROM coin_ledger WHERE user_id = %s AND reason = 'REFERRAL_BONUS'", q.id)
    padrino = estudiante(monedas=0.000001)
    rechaza("AP014", lambda: invitar(con_compra(tienda), padrino), "un código después de haber comprado")
    ana = estudiante(monedas=0.000001)
    invitar(ana, padrino)
    entregar(tienda, pedir(ana, tienda, lineas=[linea(barato, 1, "0.75")]))
    entregar(tienda, pedir(ana, tienda, cantidad=3))
    igual((premios(ana), premios(padrino)), (0, 0), "una primera compra de 0,75 no premia, y la segunda ya no es la primera")
    nuevos = [estudiante(monedas=0.000001) for _ in range(3)]
    pedidos = []
    for nuevo in nuevos:
        invitar(nuevo, padrino)
        pedidos.append(pedir(nuevo, tienda, cantidad=2))
    a_la_vez(3, lambda i, c: ADMIN.uno("SELECT status::text FROM fn_dispatch_order(%s)", pedidos[i], con=c[PANEL]))
    igual(([premios(n) for n in nuevos], premios(padrino)), ([1, 1, 1], 3), "tres primeras compras a la vez")


@seccion("La economía en los reportes (CP-61, CP-78)")
def _():
    temporada()
    encender("parejas")
    con_compra(Tienda(10))
    simulado = reporte("simulador_economico", ventas=1000, margen_pct=40, no_usado_pct=20, tc_extra=0, miembros=0, ventas_miembros_pct=0, referidos=0)[0]
    igual(float(simulado["costo_pct_ventas"]), 0.96, "el costo de la fidelización, en % de las ventas")
    reglas = {f["rule_no"]: f["status"] for f in reporte("guardarrailes")}
    igual(len(reglas), 8, "ocho reglas")
    igual(set(reglas.values()), {"OK"}, f"con los valores de fábrica y una temporada en curso ({reglas})")
    en_curso, empieza, termina = conexion(DUENO).execute("SELECT id, starts_on, ends_on FROM pass_seasons WHERE id = fn_pass_season_id()").fetchone()
    sin_reglas("UPDATE pass_seasons SET starts_on = NULL, ends_on = NULL WHERE id = %s", en_curso)
    igual([f["rule_no"] for f in reporte("guardarrailes") if f["status"] != "OK"], [6], "sin temporada, solo pide darle fecha")
    sin_reglas("UPDATE pass_seasons SET starts_on = %s, ends_on = %s WHERE id = %s", empieza, termina, en_curso)
    mes = reporte("rentabilidad_mensual")[0]
    pase = float(
        dueno(
            "SELECT COALESCE(sum(oi.line_total), 0) FROM order_items oi JOIN orders o ON o.id = oi.order_id JOIN products p ON p.id = oi.product_id"
            " WHERE p.type = 'PASS' AND o.status = 'DELIVERED' AND o.payment_method <> 'STORE_COIN'"
        )
    )
    igual(round(float(mes["net_cash_usd"] - mes["goods_sold_money_usd"] - mes["direct_sales_usd"]), 2), pase, "el dinero del mes suma el Pase pagado con dinero")
    tienda = Tienda(10)
    tienda.caja()
    antes = float(mes["net_cash_usd"])
    estudiante_ = estudiante(monedas=0.000001)
    entregar(tienda, comprar_digital(estudiante_, dueno("SELECT id FROM products WHERE type = 'PASS' AND is_active"), "CASH", tienda))
    igual(round(float(reporte("rentabilidad_mensual")[0]["net_cash_usd"]) - antes, 2), 4.0, "el Pase cobrado en efectivo entra en el mes")
    ver(reporte("indicadores_mensuales")[0]["members"] >= 1, "y cuenta como miembro")
    # Las ventas sin la app: las registradas llevan su costo; todas entran al dinero del día.
    caja = dueno("SELECT id FROM cash_sessions WHERE schedule_id = %s", tienda.turno)
    directas = lambda: float(sum(f["amount_usd"] for f in reporte("flujo_dinero") if f["concept"] == "VENTA_DIRECTA"))
    habia, costo = directas(), float(reporte("rentabilidad_mensual")[0]["direct_cost_usd"])
    ADMIN.uno("SELECT id FROM fn_register_direct_sale(%s, %s::jsonb, 'una')", caja, json.dumps([{"product_id": str(tienda.producto), "quantity": 2}]))
    cerrar(caja, 6)                                                      # 4 del Pase y 2 de la venta directa
    igual(
        (directas() - habia, round(float(reporte("rentabilidad_mensual")[0]["direct_cost_usd"]) - costo, 2)),
        (2.0, 0.8),
        "ventas sin la app en el flujo y su costo en la rentabilidad",
    )
    caro = digital("Corazones regalados", "DIGITAL_HEART", "0.01", digital_amount=50, game_code="parejas")
    texto = {f["rule_no"]: (f["status"], f["current_value"]) for f in reporte("guardarrailes")}[1]
    ver(texto[0] == "ALERTA" and "EASY" in texto[1], f"corazones demasiado baratos: nombra los niveles que pagarían de más ({texto})")
    ADMIN.filas("UPDATE products SET is_active = FALSE WHERE id = %s", caro)
    igual({f["rule_no"]: f["status"] for f in reporte("guardarrailes")}[1], "OK", "y al retirarlos vuelve a estar bien")


@seccion("Premios, plazos y cuentas cerradas (CP-26, CP-117, CP-124)")
def _():
    tienda = Tienda(20)
    ana, vende = estudiante(), vendedor(tienda.carrito)
    regalar = lambda quien, producto=tienda.producto: ADMIN.uno("SELECT fn_admin_grant_reward(%s, %s, 1, 'Prueba')", quien.id, producto)
    regalar(ana)
    premio = dueno("SELECT id FROM user_rewards WHERE user_id = %s", ana.id)
    retirar = lambda: pedir(ana, tienda, lineas=[{"product_id": str(tienda.producto), "quantity": 1, "reward_id": str(premio)}])
    sin_reglas("UPDATE user_rewards SET expires_at = now() - interval '1 minute' WHERE id = %s", premio)
    TAREAS.filas("CALL sp_expire_rewards()")
    igual(dueno("SELECT status::text FROM user_rewards WHERE id = %s", premio), "EXPIRED", "un premio vencido")
    rechaza("AP011", retirar, "retirar un premio vencido")
    ampliar = lambda dias=7, nota="Estuvo enferma", quien=ADMIN: quien.uno("SELECT status::text FROM fn_admin_extend_reward(%s, %s, %s)", premio, dias, nota)
    rechaza("AP010", lambda: ampliar(quien=Quien(vende.id, PANEL)), "un vendedor le da otro plazo")
    rechaza("AP013", lambda: ampliar(nota=" "), "otro plazo sin nota")
    igual(ampliar(), "AVAILABLE", "el administrador lo reabre")
    rechaza("AP007", lambda: ampliar(1), "con menos días de los que tiene")
    ADMIN.filas("UPDATE products SET is_active = FALSE WHERE id = %s", tienda.producto)
    rechaza("AP007", lambda: pedir(ana, tienda), "comprar lo que ya no se vende")
    pedido = retirar()
    ana.uno("SELECT fn_cancel_order(%s)", pedido)
    igual(dueno("SELECT status::text FROM user_rewards WHERE id = %s", premio), "AVAILABLE", "anular el pedido libera el premio")
    igual(entregar(tienda, retirar()), "DELIVERED", "el premio se entrega igual")
    rechaza("AP011", ampliar, "ampliar un premio ya reclamado")

    # Nada llega a una cuenta eliminada ni a un vendedor.
    ADMIN.filas("UPDATE products SET is_active = TRUE WHERE id = %s", tienda.producto)
    fuera = estudiante()
    ADMIN.uno("SELECT fn_anonymize_user(%s)", fuera.id)
    temporada()
    for quien, nombre in ((fuera, "una cuenta eliminada"), (vende, "un vendedor")):
        for que, dar in (
            ("monedas", lambda: ADMIN.uno("SELECT fn_coin_admin_adjust(%s, 1, 'Prueba', 'ADMIN_GRANT')", quien.id)),
            ("corazones", lambda: dar_corazones(quien, 1)),
            ("un premio", lambda: regalar(quien)),
            ("el Pase", lambda: ADMIN.uno("SELECT fn_admin_grant_pass(%s, 'Prueba')", quien.id)),
        ):
            rechaza("AP007", dar, f"dar {que} a {nombre}")
    rechaza("AP002", lambda: ADMIN.uno("SELECT id FROM fn_admin_set_user_active(%s, TRUE)", fuera.id), "reactivar una cuenta eliminada")
    rechaza("AP002", lambda: dueno("UPDATE users SET is_active = TRUE WHERE id = %s", fuera.id), "ni el propietario de la base")


@seccion("Las temporadas del Pase (CP-137)")
def _():
    en_curso = temporada()
    fila = lambda cual, campo: dueno(f"SELECT {campo} FROM pass_seasons WHERE id = %s", cual)
    igual(fila(en_curso, "ends_on = (starts_on + interval '3 months')::date - 1"), True, "dura tres meses")
    borrador = ADMIN.uno("SELECT id FROM fn_admin_create_pass_season('Prueba')")
    igual(estudiante().uno("SELECT count(*) FROM pass_seasons WHERE id = %s", borrador), 0, "nadie ve un borrador")
    programar = lambda desde, hasta=None, cual=borrador: ADMIN.uno("SELECT id FROM fn_admin_schedule_pass_season(%s, %s, %s)", cual, desde, hasta)
    rechaza("AP010", lambda: Quien(estudiante().id, PANEL).uno("SELECT id FROM fn_admin_create_pass_season('x')"), "un estudiante crea una temporada")
    rechaza("AP016", lambda: programar(HOY + timedelta(days=5)), "que se cruce con la que está en curso")
    fin = fila(en_curso, "ends_on")
    rechaza("AP016", lambda: programar(fin + timedelta(days=1), fin + timedelta(days=10)), "una de 10 días")
    mision = ADMIN.uno("SELECT id FROM pass_missions WHERE season_id = %s AND level = 3 AND kind = 'PLAY_GAMES'", borrador)
    ADMIN.filas("DELETE FROM pass_missions WHERE id = %s", mision)
    texto = rechaza("AP016", lambda: programar(fin + timedelta(days=1)), "si pasar un nivel exigiría comprar")
    ver("nivel 3" in texto, "y dice cuál")
    ADMIN.filas("INSERT INTO pass_missions (season_id, level, title, kind, target) VALUES (%s, 3, 'Juega 5', 'PLAY_GAMES', 5)", borrador)
    programar(fin + timedelta(days=1))
    programar(fin + timedelta(days=3))
    igual(fila(borrador, "starts_on"), fin + timedelta(days=3), "antes de empezar se mueve")
    programar(None)
    igual(fila(borrador, "starts_on"), None, "o vuelve a ser un borrador")

    # La que ya empezó solo se alarga.
    empieza = fila(en_curso, "starts_on")
    rechaza("AP002", lambda: programar(empieza, fin - timedelta(days=5), en_curso), "acortar la que está en curso")
    rechaza("AP002", lambda: programar(None, None, en_curso), "o quitarle la fecha")
    programar(empieza, fin + timedelta(days=7), en_curso)
    igual(fila(en_curso, "ends_on"), fin + timedelta(days=7), "alargarla sí")
    rechaza("AP002", lambda: ADMIN.filas("UPDATE pass_rewards SET quantity = 9 WHERE season_id = %s AND level = 2", en_curso), "cambiar sus premios")
    rechaza(
        "AP002", lambda: ADMIN.filas("UPDATE pass_missions SET target = target + 1 WHERE season_id = %s AND level = 2", en_curso), "hacer más difícil una misión"
    )
    ADMIN.filas("UPDATE pass_missions SET target = target - 1 WHERE season_id = %s AND level = 9 AND kind = 'PLAY_GAMES'", en_curso)
    ver(True, "hacerla más fácil sí")
    rechaza(("AP002", "42501"), lambda: ADMIN.filas("DELETE FROM pass_seasons WHERE id = %s", en_curso), "borrarla")

    # Al cierre de ventas se programa sola la siguiente, una vez.
    sin_reglas("UPDATE pass_seasons SET starts_on = fn_local_today() - 80, ends_on = fn_local_today() + 10 WHERE id = %s", en_curso)
    rechaza(
        "AP014", lambda: comprar_digital(estudiante(monedas=5), dueno("SELECT id FROM products WHERE type = 'PASS' LIMIT 1")), "comprar el Pase a 10 días del final"
    )
    futuras = lambda: [f[0] for f in conexion(DUENO).execute("SELECT id FROM pass_seasons WHERE starts_on > fn_local_today()").fetchall()]
    antes = parametro("pass_auto_renew", "false")
    TAREAS.filas("CALL sp_roll_pass_season()")
    igual(futuras(), [], "con la renovación apagada no programa nada")
    parametro("pass_auto_renew", antes)
    a_la_vez(3, lambda i, c: TAREAS.filas("CALL sp_roll_pass_season()", con=c[PANEL]))
    igual(futuras(), [borrador], "usa el borrador que hay, una sola vez")
    igual(fila(borrador, "starts_on"), HOY + timedelta(days=11), "empieza al día siguiente")
    sin_reglas("UPDATE pass_seasons SET starts_on = NULL, ends_on = NULL WHERE id = %s", borrador)
    ADMIN.filas("DELETE FROM pass_missions WHERE season_id = %s AND level = 5", borrador)
    TAREAS.filas("CALL sp_roll_pass_season()")
    copia = futuras()
    ver(len(copia) == 1 and copia[0] != borrador, "con el borrador a medias, copia la anterior")
    marcos = lambda cual: dueno(
        "SELECT p.avatar_asset_key FROM pass_rewards r JOIN products p ON p.id = r.product_id WHERE r.season_id = %s AND r.level = 10 AND r.track = 'PREMIUM'", cual
    )
    ver(marcos(copia[0]) != marcos(en_curso), "con otra colección de prendas")
    # Semanas sin correr la tarea: empieza hoy, no en el pasado.
    sin_reglas("UPDATE pass_seasons SET starts_on = NULL, ends_on = NULL WHERE id = %s", copia[0])
    sin_reglas("UPDATE pass_seasons SET starts_on = fn_local_today() - 120, ends_on = fn_local_today() - 30 WHERE id = %s", en_curso)
    TAREAS.filas("CALL sp_roll_pass_season()")
    igual(dueno("SELECT starts_on FROM pass_seasons WHERE id = fn_pass_season_id()"), HOY, "tras semanas sin correrla, empieza hoy")
    # Se dejan como estaban.
    sin_reglas("UPDATE pass_seasons SET starts_on = NULL, ends_on = NULL WHERE id <> %s", en_curso)
    sin_reglas("UPDATE pass_seasons SET starts_on = %s, ends_on = %s WHERE id = %s", empieza, fin, en_curso)


@seccion("Avanzar en el Pase (CP-135, CP-136)")
def _():
    en_curso = temporada()
    encender("parejas", "bloques", "obstaculos")
    antes_tope, antes_cap = parametro("game_max_sessions_per_day", "100"), parametro("game_daily_coin_cap", "5")
    tienda = Tienda(200)
    pase = dueno("SELECT id FROM products WHERE type = 'PASS' AND is_active")
    nivel_de = lambda quien: dueno("SELECT COALESCE(max(level), 0) FROM user_pass_progress WHERE user_id = %s AND season_id = %s", quien.id, en_curso)
    premios = lambda quien, via: dueno(
        "SELECT count(*) FROM user_pass_rewards u JOIN pass_rewards r ON r.id = u.reward_id WHERE u.user_id = %s AND r.track = %s::pass_track_enum", quien.id, via
    )
    avanza = lambda quien, clase: dueno(
        "SELECT COALESCE(sum(u.progress), 0) FROM user_pass_missions u JOIN pass_missions m ON m.id = u.mission_id WHERE u.user_id = %s AND m.kind = %s::pass_mission_enum",
        quien.id,
        clase,
    )
    try:
        # Qué cuenta y qué no.
        ana = con_compra(tienda, monedas=9)
        sin_reglas("DELETE FROM user_pass_missions WHERE user_id = %s", ana.id)
        entregar(tienda, pedir(ana, tienda, "STORE_COIN"))
        comprar_digital(ana, digital("Prenda", "AVATAR_ITEM", avatar_slot="HAT", avatar_asset_key="p_" + uuid.uuid4().hex[:8]))
        pedir(ana, tienda)
        igual(avanza(ana, "BUY_PRODUCTS"), 0, "ni TiendaCoin, ni lo digital, ni lo que no se retira cuentan como compra")
        ana.uno("SELECT id FROM fn_game_abandon(%s, %s)", empezar(ana), ana.id)
        ronda(ana, puntaje=99_000)
        igual(avanza(ana, "PLAY_GAMES"), 0, "ni las rondas abandonadas o imposibles")
        ronda(ana, "bloques")
        igual((avanza(ana, "PLAY_GAMES"), avanza(ana, "WIN_GAMES")), (1, 1), "una ronda ganada cuenta en las dos")

        # Los diez niveles solo jugando.
        leo = estudiante(monedas=0.000001)
        parametro("games_require_purchase", "false")
        faciles = [nivel("parejas", c, wins_to_level_up=1) for c in ("EASY", "MEDIUM")]
        rondas = 0
        while nivel_de(leo) < 10 and rondas < 400:
            pide = leo.fila(
                "SELECT game_code, game_level::text FROM fn_get_pass_missions() WHERE level = %s AND NOT is_completed AND kind IN ('PLAY_GAMES', 'WIN_GAMES') ORDER BY kind LIMIT 1",
                nivel_de(leo) + 1,
            )
            cual = (
                pide[1]
                if pide and pide[1] and avance(leo) and ("EASY", "MEDIUM", "HARD").index(avance(leo)[0]) >= ("EASY", "MEDIUM", "HARD").index(pide[1])
                else None
            )
            if dueno("SELECT count(*) FROM game_sessions WHERE user_id = %s AND started_at >= fn_local_midnight(fn_local_today())", leo.id) >= 90:
                otro_dia(leo)
            ronda(leo, (pide and pide[0]) or "parejas", cual)
            rondas += 1
        igual((nivel_de(leo), premios(leo, "FREE"), premios(leo, "PREMIUM")), (10, 10, 0), f"los 10 niveles solo jugando, en {rondas} rondas")
        ronda(leo)
        igual(premios(leo, "FREE"), 10, "los premios gratuitos llegan una sola vez")
        for datos, c in zip(faciles, ("EASY", "MEDIUM")):
            nivel("parejas", c, **datos)

        # Comprarlo al final entrega todo junto; al inicio, nivel por nivel.
        marco = dueno("SELECT product_id FROM pass_rewards WHERE season_id = %s AND level = 10 AND track = 'PREMIUM'", en_curso)
        repetida = dueno(
            "SELECT product_id FROM pass_rewards r JOIN products p ON p.id = r.product_id WHERE season_id = %s AND r.level = 1 AND track = 'PREMIUM' AND p.type = 'AVATAR_ITEM'",
            en_curso,
        )
        sin_reglas("INSERT INTO user_avatar_items (user_id, product_id, acquired_via) VALUES (%s, %s, 'PASS')", leo.id, repetida)
        habia = saldo(leo)
        pedido = comprar_digital(leo, pase, "DEUNA")
        validar(pedido)
        igual(
            (premios(leo, "PREMIUM"), dueno("SELECT count(*) FROM user_avatar_items WHERE user_id = %s AND product_id = %s", leo.id, marco)),
            (10, 1),
            "comprarlo al final entrega los 10 premios y el marco",
        )
        igual(
            (round(saldo(leo) - habia, 6), dueno("SELECT count(*) FROM coin_ledger WHERE order_id = %s", pedido)),
            (0.25, 0),
            "0,25 TC a cambio de la prenda repetida, y nada por comprarlo",
        )
        nueva = con_compra(tienda, monedas=5)
        comprar_digital(nueva, pase)
        igual(premios(nueva, "PREMIUM"), nivel_de(nueva), "comprarlo al inicio entrega solo los de los niveles hechos")
        llego = nivel_de(nueva)
        for _ in range(3):
            ronda(nueva)
        ver(
            nivel_de(nueva) > llego and premios(nueva, "PREMIUM") == nivel_de(nueva) == premios(nueva, "FREE"),
            f"cada nivel entrega los dos premios ({nivel_de(nueva)})",
        )

        # Los marcos no salen de ningún otro lado.
        rechaza("AP007", lambda: ADMIN.uno("SELECT fn_admin_grant_reward(%s, %s, 1, 'Prueba')", ana.id, marco), "regalar un marco")
        rechaza(("AP007", "AP016"), lambda: ADMIN.uno("SELECT fn_generate_physical_codes(%s, 1)", marco), "un marco en un código")
        rechaza("AP016", lambda: nivel("parejas", "HARD", bonus_product_id=marco), "un marco como premio extra")
        rechaza(("AP007", "AP016"), lambda: comprar_digital(ana, marco), "comprar un marco")
        rechaza("AP016", lambda: parametro("monthly_avatar_reward_item_id", marco), "un marco en el concurso")
        rechaza("AP002", lambda: dueno("DELETE FROM user_pass_rewards WHERE user_id = %s", leo.id), "quitarle los premios a alguien")
        rechaza("AP002", lambda: dueno("UPDATE user_pass_progress SET premium_at = NULL WHERE user_id = %s", leo.id), "o el Pase, aun como propietario")

        # Comprarlo y regalarlo a la vez: se cobra o se regala, no las dos.
        for _ in range(4):
            alguien = estudiante(monedas=4)
            salidas = a_la_vez(
                2,
                lambda i, c: comprar_digital(alguien, pase, con=c[COMUN]) if i else ADMIN.uno("SELECT fn_admin_grant_pass(%s, 'Prueba')", alguien.id, con=c[PANEL]),
            )
            pagado = round(4 - saldo(alguien), 2) > 3
            if (salidas[0] is True) == pagado or not dueno("SELECT fn_pass_active(%s)", alguien.id):
                ver(False, f"comprarlo y regalarlo a la vez: {salidas}, saldo {saldo(alguien)}")
        ver(True, "comprarlo y regalarlo a la vez")
        # Junto con otros productos en el mismo pedido.
        tienda.caja() if not dueno("SELECT count(*) FROM cash_sessions WHERE schedule_id = %s", tienda.turno) else None
        otra = estudiante(monedas=0.000001)
        pedido = pedir(otra, tienda, lineas=[linea(tienda.producto, 2), linea(pase, 1, "4.00")])
        entregar(tienda, pedido)
        igual((dueno("SELECT fn_pass_active(%s)", otra.id), avanza(otra, "BUY_PRODUCTS") + premios(otra, "FREE") > 0), (True, True), "el Pase junto con comida")

        # Terminar una ronda y recibir tres compras a la vez.
        eva = con_compra(tienda, monedas=1)
        listos = [pedir(eva, tienda, "DEUNA") for _ in range(3)]
        [validar(x) for x in listos]
        partida = empezar(eva)
        pasaron(partida, 60)
        salidas = a_la_vez(
            4,
            lambda i, c: (
                terminar(eva, partida, con=c[COMUN])["estado"] if i == 3 else ADMIN.uno("SELECT status::text FROM fn_dispatch_order(%s)", listos[i], con=c[PANEL])
            ),
        )
        igual(salidas, ["DELIVERED"] * 3 + ["FINISHED"], "sin interbloqueos")
        # Con los juegos apagados nadie se queda atascado: sirven las misiones que hoy se pueden cumplir.
        sola = estudiante(monedas=0.000001)
        encender()
        entregar(tienda, pedir(sola, tienda))
        igual(nivel_de(sola), 1, "con los juegos apagados basta la misión de compra")
    finally:
        encender("parejas", "bloques", "obstaculos")
        parametro("games_require_purchase", "true")
        parametro("game_max_sessions_per_day", antes_tope)
        parametro("game_daily_coin_cap", antes_cap)


# ------------------------------------------------------------------------------------------------ detalles que faltaban en los casos de arriba


@seccion("Lo que faltaba de las cuentas (CP-01, CP-03, CP-29, CP-60, CP-66, CP-68, CP-69, CP-73, CP-108, CP-150)")
def _():
    tienda = Tienda(30)
    ana, eva, vende = estudiante(), estudiante(), vendedor(tienda.carrito)
    igual(
        conexion(DUENO)
        .execute(
            "SELECT (SELECT count(*) FROM user_game_stats WHERE user_id = %s), (SELECT count(*) FROM coin_balances WHERE user_id = %s),"
            " (SELECT count(*) FROM user_avatar_items i JOIN products p ON p.id = i.product_id WHERE i.user_id = %s AND p.avatar_asset_key = 'park_day')",
            (ana.id,) * 3,
        )
        .fetchone(),
        (1, 1, 1),
        "el primer ingreso crea sus estadísticas, su billetera y sus ítems gratuitos",
    )
    pedido = pedir(ana, tienda, "DEUNA")
    for canal in (COMUN, PANEL):
        rechaza(
            ("AP010", "42501"), lambda: Quien(ana.id, canal).uno("SELECT fn_validate_deuna_payment(%s, 'TX')", pedido), f"una estudiante valida su pago por {canal}"
        )
    rechaza(
        ("AP010", "42501"),
        lambda: Quien(ADMIN.id, COMUN).uno("SELECT fn_validate_deuna_payment(%s, 'TX')", pedido),
        "alguien que dice ser el administrador en el canal común",
    )
    ADMIN.uno("SELECT fn_validate_deuna_payment(%s, %s)", pedido, "TX" + uuid.uuid4().hex[:10])
    igual(dueno("SELECT validated_by FROM orders WHERE id = %s", pedido), ADMIN.id, "quién validó sale de la sesión")
    for quien in (vende, eva):
        rechaza(
            ("AP010", "42501"),
            lambda: Quien(quien.id, PANEL).filas("UPDATE app_settings SET value = '1' WHERE key = 'cashback_pct'"),
            "un parámetro, sin ser administrador",
        )

    # Diez contraseñas malas a la vez: se registran todas y hay un bloqueo y un enlace.
    correo = unico("ejemplo.com")
    cuenta = Quien(confirmar(registrar(correo)[1]), PANEL)
    a_la_vez(10, lambda i, c: PUERTA.fila("SELECT * FROM fn_auth_register_login_failure(%s)", correo, con=c[PANEL]))
    igual(
        conexion(DUENO)
        .execute(
            "SELECT (SELECT count(*) FROM login_attempts WHERE user_id = %s AND NOT success), (SELECT lock_count FROM user_credentials WHERE user_id = %s),"
            " (SELECT count(*) FROM auth_tokens WHERE user_id = %s AND purpose = 'ACCOUNT_UNLOCK')",
            (cuenta.id,) * 3,
        )
        .fetchone(),
        (10, 1, 1),
        "10 intentos, 1 bloqueo y 1 enlace",
    )
    igual(ADMIN.uno("SELECT failures_24h FROM vw_admin_security_overview WHERE user_id = %s", cuenta.id), 10, "se ven en el panel de seguridad")

    # Cambiar la contraseña cierra las demás sesiones y conserva la actual.
    abrir = lambda: cuenta.uno(
        "INSERT INTO user_sessions (id, user_id, family_id, login_attempt_id, refresh_hash, expires_at) VALUES (%s, %s, %s, %s, %s, now() + interval '30 days') RETURNING id",
        uuid.uuid4(),
        cuenta.id,
        uuid.uuid4(),
        PUERTA.uno("SELECT login_attempt_id FROM fn_auth_register_login_success(%s) AS x(login_attempt_id)", cuenta.id),
        secrets.token_hex(32),
    )
    sin_reglas("UPDATE user_credentials SET password_locked_until = NULL, password_failed_count = 0 WHERE user_id = %s", cuenta.id)
    esta = abrir()
    abrir()
    rechaza("AP010", lambda: Quien(eva.id, PANEL).uno("SELECT fn_auth_change_password(%s, %s, NULL)", cuenta.id, HASH), "cambiar la contraseña de otro")
    rechaza("AP010", lambda: ADMIN.uno("SELECT fn_auth_change_password(%s, %s, NULL)", cuenta.id, HASH), "ni como administrador")
    cuenta.uno("SELECT fn_auth_change_password(%s, %s, %s)", cuenta.id, HASH, esta)
    abiertas = "SELECT array_agg(id) FROM user_sessions WHERE user_id = %s AND revoked_at IS NULL"
    igual(dueno(abiertas, cuenta.id), [esta], "queda solo la sesión actual")
    # A los 90 días hay que ingresar otra vez, aunque se haya renovado siempre.
    sin_reglas(
        "UPDATE user_sessions SET family_started_at = now() - interval '91 days', created_at = now() - interval '1 day', rotated_at = now(), replaced_by = %s WHERE id = %s",
        (nueva := uuid.uuid4()),
        esta,
    )
    rechaza(
        "AP020",
        lambda: cuenta.uno(
            "INSERT INTO user_sessions (id, user_id, family_id, refresh_hash, expires_at) SELECT %s, user_id, family_id, %s, now() + interval '30 days' FROM user_sessions WHERE id = %s RETURNING id",
            nueva,
            secrets.token_hex(32),
            esta,
        ),
        "renovar durante más de 90 días",
    )

    # Google con un dominio que no se permite, y sin revelar si el correo existe.
    antes = parametro("google_allowed_domains", "utn.edu.ec")
    try:
        ver(PUERTA.uno("SELECT status FROM fn_auth_google_login(%s, %s, TRUE, 'Ana')", uuid.uuid4().hex, unico()) != "OK", "un dominio no permitido")
        igual(PUERTA.uno("SELECT status FROM fn_auth_google_login(%s, %s, TRUE, 'Ana')", uuid.uuid4().hex, unico("utn.edu.ec")), "OK", "uno permitido")
    finally:
        parametro("google_allowed_domains", antes)
    igual(
        PUERTA.fila("SELECT user_id, token FROM fn_auth_request_link(%s, 'PASSWORD_RESET')", unico()), (None, None), "pedir un enlace para un correo que no existe"
    )

    # La bitácora de lo que cambia el administrador.
    for tabla, columna, valor, fila in (
        ("products", "price", 1.25, tienda.producto),
        ("avatar_slots", "sort_order", 141, "ACCESSORY"),
        ("cart_inventory", "min_stock", 3, None),
    ):
        llave = "code" if tabla == "avatar_slots" else "id"
        fila = fila or dueno("SELECT id FROM cart_inventory WHERE cart_id = %s LIMIT 1", tienda.carrito)
        ADMIN.filas(f"UPDATE {tabla} SET {columna} = %s WHERE {llave} = %s", valor, fila)
        igual(
            dueno("SELECT actor_id FROM audit_log WHERE table_name = %s AND row_key = %s AND changes ? %s ORDER BY id DESC LIMIT 1", tabla, str(fila), columna),
            ADMIN.id,
            f"cambiar {tabla}.{columna} queda con su autor",
        )
    ADMIN.filas("UPDATE avatar_slots SET sort_order = 140 WHERE code = 'ACCESSORY'")
    ADMIN.filas("UPDATE products SET price = 1.00 WHERE id = %s", tienda.producto)
    rechaza("AP010", lambda: Quien(vende.id, PANEL).uno("SELECT id FROM fn_admin_create_user(%s, 'X')", unico()), "un vendedor crea personal")
    rechaza("AP010", lambda: ADMIN.uno("SELECT id FROM fn_admin_set_user_role(%s, 'STUDENT')", ADMIN.id), "quitarle el rol al último administrador")
    for vuelta in range(15):
        otro = Quien(ADMIN.uno("SELECT id FROM fn_admin_create_user(%s, 'Otro Admin', 'ADMIN')", unico()), PANEL)
        habilitar(otro)
        pareja, funcion = (ADMIN, otro), ("fn_admin_set_user_active(%s, FALSE)", "fn_admin_set_user_role(%s, 'STUDENT')")[vuelta % 2]
        a_la_vez(2, lambda i, c: pareja[i].uno(f"SELECT id FROM {funcion}", pareja[1 - i].id, con=c[PANEL]))
        activos = [r[0] for r in conexion(DUENO).execute("SELECT id FROM users WHERE role = 'ADMIN' AND is_active").fetchall()]
        if len(activos) != 1:
            ver(False, f"dos administradores que se quitan el rol a la vez: quedan {len(activos)}")
        sin_reglas("UPDATE users SET is_active = TRUE, role = 'ADMIN' WHERE id = %s", ADMIN.id)
        sin_reglas("UPDATE users SET role = 'STUDENT', is_active = FALSE WHERE id = %s", otro.id)
        ingresar_admin()                                                 # el cambio de rol cerró sus sesiones
    ver(True, "15 veces, dos administradores que se quitan el rol o se desactivan entre sí")

    # Eliminar una cuenta: su captura, sus premios, sus sesiones y el JWT que tenía abierto.
    leo = con_compra(tienda, monedas=1)
    ADMIN.uno("SELECT fn_admin_grant_reward(%s, %s, 1, 'Prueba')", leo.id, tienda.producto)
    captura = pedir(leo, tienda, "DEUNA")
    validar(captura)
    entregar(tienda, captura)
    sesion = Quien(leo.id, PANEL).uno(
        "INSERT INTO user_sessions (id, user_id, family_id, login_attempt_id, refresh_hash, expires_at, ip, user_agent) VALUES (%s, %s, %s, %s, %s, now() + interval '9 days', '10.0.0.1', 'X') RETURNING id",
        uuid.uuid4(),
        leo.id,
        uuid.uuid4(),
        ingreso(leo),
        secrets.token_hex(32),
    )
    ADMIN.uno("SELECT fn_anonymize_user(%s, 'Prueba')", leo.id)
    igual(
        conexion(DUENO).execute("SELECT ip, user_agent, revoked_at IS NOT NULL FROM user_sessions WHERE id = %s", (sesion,)).fetchone(),
        (None, None, True),
        "sus sesiones se cierran y pierden la IP y el dispositivo",
    )
    igual(dueno("SELECT status::text FROM user_rewards WHERE user_id = %s", leo.id), "EXPIRED", "sus premios sin retirar vencen")
    rechaza(
        ("AP002", "AP003", "AP010"),
        lambda: leo.filas("UPDATE users SET full_name = 'Leo', cedula = NULL, display_name = 'Leo' WHERE id = %s", leo.id),
        "escribir sus datos con el JWT que tenía abierto",
    )
    rechaza("AP002", lambda: dueno("UPDATE users SET full_name = 'Leo' WHERE id = %s", leo.id), "ni el propietario de la base")
    igual(TAREAS.uno("SELECT fn_mark_receipts_purged(%s)", [captura]), 1, "su captura se borra sin esperar 90 días")
    igual(
        conexion(DUENO)
        .execute("SELECT receipt_image_url, receipt_sha256 IS NOT NULL, receipt_purged_at IS NOT NULL FROM orders WHERE id = %s", (captura,))
        .fetchone(),
        (None, True, True),
        "y queda solo su huella",
    )


@seccion("Lo que faltaba de los pedidos (CP-07, CP-08, CP-10 a CP-13, CP-15, CP-16, CP-20, CP-44, CP-63, CP-77, CP-81, CP-84, CP-92, CP-93, CP-97)")
def _():
    # Un pedido de 2,50 con puntos automáticos y fijos: 19 puntos, un corazón por juego y 0,045454 TC.
    encender(*JUEGOS)
    tienda = Tienda(200)
    galleta, jugo = tienda.nuevo_producto(20, "0.70", "Galleta"), tienda.nuevo_producto(20, "1.10", "Jugo")
    ADMIN.filas("UPDATE products SET points_reward = 5 WHERE id = %s", jugo)
    ana = estudiante(monedas=0.000001)
    pedido = pedir(ana, tienda, lineas=[linea(galleta, 2, "0.70"), linea(jugo, 1, "1.10")])
    ADMIN.filas("UPDATE products SET points_reward = 99 WHERE id = ANY (%s)", [galleta, jugo])
    caja = tienda.caja()
    vende = vendedor(tienda.carrito)
    entregar(tienda, pedido, vende)
    rechaza("AP001", lambda: entregar(tienda, pedido, vende), "entregarlo otra vez")
    igual(
        conexion(DUENO)
        .execute(
            "SELECT sum(delta) FILTER (WHERE currency = 'POINTS'), sum(delta) FILTER (WHERE currency = 'HEARTS'), (SELECT sum(amount) FROM coin_ledger WHERE order_id = %s)::float"
            " FROM wallet_ledger WHERE order_id = %s",
            (pedido, pedido),
        )
        .fetchone(),
        (19, 3, 0.045454),
        "los puntos del pedido, un corazón en cada juego y las monedas, una sola vez",
    )

    # Qué día, a qué precio y cuánto.
    lejos = Tienda(10, dias=7)
    rechaza("AP007", lambda: pedir(ana, lejos), "pedir para dentro de 7 días")
    pedido = pedir(ana, tienda, lineas=[{"product_id": str(galleta), "unit_price": 0.70}])
    igual(dueno("SELECT quantity FROM order_items WHERE order_id = %s", pedido), 1, "sin cantidad es uno")

    # Agregar y quitar.
    agregar = lambda cual, *que, quien=ana: quien.uno("SELECT fn_add_order_item(%s, %s::jsonb)", cual, json.dumps(linea(*que)))
    quitar = lambda producto, cual=pedido, quien=ana: quien.uno(
        "SELECT fn_remove_order_item((SELECT id FROM order_items WHERE order_id = %s AND product_id = %s))", cual, producto
    )
    habia = tienda.stock(jugo)
    agregar(pedido, jugo, 2, "1.10")
    igual((float(dueno("SELECT total_amount FROM orders WHERE id = %s", pedido)), tienda.stock(jugo)), (2.9, habia - 2), "agregar recalcula el total y el stock")
    eva = estudiante()
    rechaza("AP010", lambda: quitar(jugo, quien=eva), "quitar del pedido de otra")
    quitar(jugo)
    igual((float(dueno("SELECT total_amount FROM orders WHERE id = %s", pedido)), tienda.stock(jugo)), (0.7, habia), "quitar, también")
    rechaza("AP007", lambda: quitar(galleta), "quitar la última línea")
    for cantidad in (51, 0, -1):
        rechaza("AP007", lambda: agregar(pedido, jugo, cantidad, "1.10"), f"agregar {cantidad} unidades")
    transferencia = pedir(eva, tienda, "DEUNA")
    rechaza("AP002", lambda: agregar(transferencia, jugo, 1, "1.10", quien=eva), "agregar a uno pagado por transferencia")
    rechaza("AP007", lambda: pedir(eva, tienda, lineas=[linea(tienda.producto)] * 31), "un pedido de 31 líneas")
    sin_reglas("UPDATE users SET is_blocked = TRUE, blocked_at = now() WHERE id = %s", ana.id)
    rechaza("AP003", lambda: agregar(pedido, jugo, 1, "1.10"), "agregar con la cuenta bloqueada")
    sin_reglas("UPDATE users SET is_blocked = FALSE, blocked_at = NULL WHERE id = %s", ana.id)
    sin_reglas("UPDATE orders SET pickup_until = now() - interval '1 minute' WHERE id = %s", pedido)
    rechaza("AP012", lambda: agregar(pedido, jugo, 1, "1.10"), "agregar con el plazo vencido")

    # A la vez.
    pocas = Tienda(5)
    clientes = [con_compra(tienda) for _ in range(25)]
    salidas = a_la_vez(25, lambda i, c: pedir(clientes[i], pocas, con=c[COMUN]))
    igual((sum(not isinstance(s, str) for s in salidas), salidas.count("AP008"), pocas.stock()), (5, 20, 0), "25 personas a la vez por 5 unidades")
    igual(
        dueno("SELECT sum(delta) FROM inventory_movements WHERE cart_id = %s AND product_id = %s", pocas.carrito, pocas.producto),
        0,
        "el stock coincide con sus movimientos",
    )
    leo = con_compra(tienda, monedas=0.000001)
    salidas = a_la_vez(5, lambda i, c: pedir(leo, tienda, con=c[COMUN]))
    igual((sum(not isinstance(s, str) for s in salidas), salidas.count("AP003")), (1, 4), "5 pedidos en efectivo a la vez")
    pedir(leo, tienda, "DEUNA"), pedir(leo, tienda, "DEUNA")
    rechaza("AP003", lambda: pedir(leo, tienda, "DEUNA"), "un cuarto pedido abierto")
    clave = secrets.token_hex(16)
    igual(len(set(a_la_vez(5, lambda i, c: pedir(Quien(), tienda, "DEUNA", clave=clave, con=c[COMUN])))), 1, "el pedido de un invitado reintentado 5 veces a la vez")

    # Los mismos tres productos en distinto orden, entregas cruzadas entre dos carritos y vencimientos: 96 pedidos y 16 entregas.
    productos = [tienda.nuevo_producto(400) for _ in range(3)]
    vecino = ADMIN.uno("INSERT INTO carts (name) VALUES ('Vecino') RETURNING id")
    tienda.franja(tienda.dia, vecino)
    for producto in productos:
        ADMIN.uno("INSERT INTO cart_inventory (cart_id, product_id, min_stock) VALUES (%s, %s, 0) RETURNING id", vecino, producto)
        ADMIN.uno("SELECT fn_inventory_adjust(%s, %s, 400, 'RESTOCK', 'Prueba')", vecino, producto)
    dos = (vende, vendedor(vecino))
    girado = lambda i: productos[i % 3 :] + productos[: i % 3]
    malas = []
    for vuelta in range(4):
        pagan = [con_compra(tienda, monedas=9) for _ in range(4)]
        pagados = [pedir(q, tienda, "STORE_COIN", lineas=[linea(p, 1, en_monedas(p), True) for p in girado(i)]) for i, q in enumerate(pagan)]
        codigos = [codigo_de(x) for x in pagados]
        for cliente in clientes[:24]:
            for abierto in cliente.filas("SELECT id FROM orders WHERE user_id = %s AND status = 'PENDING_CASH'", cliente.id):
                cliente.uno("SELECT fn_cancel_order(%s)", abierto[0])

        def cruzado(i, c):
            if i >= 24:
                return dos[i % 2].uno("SELECT status::text FROM fn_dispatch_order(%s, %s)", pagados[i - 24], codigos[i - 24], con=c[COMUN])
            if i % 8 == 0:
                TAREAS.filas("CALL sp_close_finished_shifts()", con=c[PANEL])
            return pedir(clientes[i], tienda, lineas=[linea(p) for p in girado(i)], con=c[COMUN])

        malas += [s for s in a_la_vez(28, cruzado) if isinstance(s, str) and s != "DELIVERED"]
    igual(malas, [], "96 pedidos y 16 entregas cruzadas")

    # Invitados: lo que se guarda de ellos y lo que ve el carrito.
    igual(
        dueno(
            "SELECT string_agg(column_name, ', ') FROM information_schema.columns WHERE table_name = 'orders' AND column_name ~ '(guest|customer|name|phone|email|cedula|address)'"
        ),
        None,
        "columnas con datos de un invitado",
    )
    invitado = pedir(Quien(), tienda, "DEUNA")
    validar(invitado)
    rechaza("AP007", lambda: vende.uno("SELECT fn_dispatch_order(%s, %s)", invitado, codigos[0]), "entregar lo de un invitado con el código de otro")
    igual(
        dueno(
            "SELECT string_agg(column_name, ', ') FROM information_schema.columns WHERE table_name = 'vw_vendor_active_orders' AND column_name IN ('pickup_code', 'qr_token', 'customer_cedula')"
        ),
        None,
        "el panel del carrito no muestra el código ni la cédula",
    )
    rechaza(
        "23514",
        lambda: Quien().uno(
            "SELECT id FROM fn_create_order('DEUNA', %s::jsonb, %s, %s, %s, 'http://img.invalid/x', %s)",
            json.dumps([linea(tienda.producto)]),
            secrets.token_hex(16),
            tienda.turno,
            tienda.dia,
            secrets.token_hex(32),
        ),
        "una captura que no es https",
    )
    cola = [f[0] for f in ADMIN.filas("SELECT created_at FROM vw_admin_pending_verifications")]
    ver(len(cola) > 1 and cola == sorted(cola), "los comprobantes por revisar, del más antiguo al más nuevo")

    # Devoluciones.
    pagado = pedir(eva, tienda, "DEUNA")
    validar(pagado)
    ADMIN.uno("SELECT fn_cancel_order(%s, 'OUT_OF_STOCK')", pagado)
    pendiente = lambda: ADMIN.uno("SELECT count(*) FROM vw_admin_pending_refunds WHERE order_id = %s", pagado)
    igual(pendiente(), 1, "un pagado y anulado está por devolver")
    rechaza(("AP007", "23514"), lambda: ADMIN.uno("SELECT fn_register_refund(%s, NULL)", pagado), "devolver sin referencia")
    ADMIN.uno("SELECT fn_register_refund(%s, 'R1')", pagado)
    igual(pendiente(), 0, "al registrarla sale de la lista")

    # Faltas: la tercera bloquea y desbloquear borra la cuenta.
    olvida = estudiante()
    for falta in range(1, 4):
        sin_reglas("UPDATE users SET cash_suspended_until = NULL WHERE id = %s", olvida.id)
        vencer(pedir(olvida, tienda))
        igual(faltas(olvida), falta, f"falta {falta}")
        if falta == 2:
            ver(dueno("SELECT cash_suspended_until > now() + interval '29 days' FROM users WHERE id = %s", olvida.id), "la segunda suspende el efectivo 30 días")
    rechaza("AP003", lambda: pedir(olvida, tienda, "DEUNA"), "la tercera bloquea la cuenta")
    ADMIN.uno("SELECT id FROM fn_unblock_user(%s)", olvida.id)
    igual((faltas(olvida), estado(pedir(olvida, tienda))), (0, "PENDING_CASH"), "tras el desbloqueo las anteriores no cuentan")

    # Lo que un vendedor no puede.
    ajeno, abierto = vendedor(Tienda(1).carrito), pedir(estudiante(), tienda)
    for tabla in ("users", "user_rewards", "coin_ledger"):
        igual(
            vende.uno(f"SELECT count(*) FROM {tabla} WHERE {'id' if tabla == 'users' else 'user_id'} <> %s", vende.id),
            0,
            f"filas ajenas de {tabla} que lee un vendedor",
        )
    igual(
        (
            ajeno.uno("SELECT count(*) FROM vw_vendor_active_orders WHERE order_id = %s", abierto),
            ajeno.uno("SELECT count(*) FROM fn_vendor_find_orders(p_code => %s)", codigo_de(abierto)),
        ),
        (0, 0),
        "uno de otro carrito no ve el pedido",
    )
    rechaza("AP010", lambda: ajeno.uno("SELECT fn_cancel_order(%s, 'OUT_OF_STOCK')", abierto), "ni lo anula")
    rechaza("AP010", lambda: vende.uno("SELECT fn_cancel_order(%s, 'INVALID_RECEIPT')", abierto), "anular con un motivo reservado")
    vencido = pedir(eva, tienda, "DEUNA")
    validar(vencido)
    sin_reglas("UPDATE orders SET pickup_until = now() - interval '1 minute' WHERE id = %s", vencido)
    rechaza("AP010", lambda: vende.uno("SELECT fn_cancel_order(%s, 'OUT_OF_STOCK')", vencido), "anular un pagado vencido")
    igual(eva.uno("SELECT count(*) FROM user_pass_progress WHERE user_id <> %s", eva.id), 0, "averiguar el Pase de otros")

    # Cerrar la caja.
    rechaza(("AP012", "AP010"), lambda: cerrar(caja, 0, quien=vende), "un vendedor la cierra antes de terminar el turno")
    sola = Tienda(5)
    caja = sola.caja()
    rechaza("AP013", lambda: cerrar(caja, 3), "cerrar con una diferencia y sin nota")
    cerrar(caja, 3, "Sobraron tres")
    igual(
        ADMIN.fila("SELECT difference::float, note FROM vw_cash_sessions WHERE cash_session_id = %s", caja), (3.0, "Sobraron tres"), "guarda la diferencia y su nota"
    )
    rechaza("AP001", lambda: cerrar(caja, 3), "cerrarla dos veces")


@seccion("Lo que faltaba de las monedas y los juegos (CP-25, CP-28, CP-41, CP-42, CP-47, CP-76, CP-100)")
def _():
    # El reglamento.
    temporada()
    encender("parejas")
    tienda = Tienda(100)
    parametro("games_require_purchase", "false")
    codigo = ADMIN.uno("SELECT fn_generate_physical_codes(NULL, 1, 1, NULL, 50, 'AMAI', 0.1)")
    pase = dueno("SELECT id FROM products WHERE type = 'PASS' AND is_active")
    usos = lambda quien: (
        ("pagar", lambda: pedir(quien, tienda, "STORE_COIN")),
        ("comprar el Pase", lambda: comprar_digital(quien, pase, "DEUNA")),
        ("jugar", lambda: empezar(quien)),
        ("girar", lambda: quien.fila("SELECT * FROM fn_spin_roulette(%s)", quien.id)),
        ("canjear", lambda: quien.fila("SELECT * FROM fn_redeem_code(%s, %s)", quien.id, codigo)),
    )
    aceptar = lambda quien, a=None: quien.uno("SELECT id FROM fn_accept_legal_document(%s, 'REGLAMENTO_MONEDAS')", (a or quien).id)
    publicar = lambda huella="b" * 64: ADMIN.uno(
        "SELECT version FROM fn_publish_legal_document('REGLAMENTO_MONEDAS', 'Reglamento', 'https://ejemplo.invalid/r', %s)", huella
    )
    try:
        ana, eva = estudiante(), estudiante(monedas=2)
        for que, hacer in usos(ana):
            rechaza("AP017", hacer, f"{que} sin aceptar el reglamento")
        rechaza("AP010", lambda: aceptar(eva, ana), "aceptarlo en nombre de otra")
        rechaza("AP007", lambda: publicar(None), "publicarlo sin su huella")
        publicar()
        rechaza("AP017", lambda: pedir(eva, tienda, "STORE_COIN"), "una versión nueva se acepta otra vez")
        aceptar(eva)
        igual(estado(pedir(eva, tienda, "STORE_COIN")), "VERIFIED", "al aceptarla")
        sin_reglas("UPDATE legal_documents SET code = 'GUARDADO' WHERE code = 'REGLAMENTO_MONEDAS'")
        try:
            texto = rechaza("AP017", lambda: pedir(eva, tienda, "STORE_COIN"), "sin un reglamento publicado")
            ver("se publique" in texto, "el mensaje dice por qué")
            borrador = ADMIN.uno("SELECT id FROM fn_admin_create_pass_season('Sin reglamento')")
            rechaza(
                "AP017",
                lambda: ADMIN.uno("SELECT id FROM fn_admin_schedule_pass_season(%s, %s)", borrador, HOY + timedelta(days=200)),
                "ni se programa una temporada del Pase",
            )
        finally:
            sin_reglas("UPDATE legal_documents SET code = 'REGLAMENTO_MONEDAS' WHERE code = 'GUARDADO'")
    finally:
        parametro("games_require_purchase", "true")

    # Lo que solo cambia el administrador, y lo que ni él.
    vende = vendedor(tienda.carrito)
    for quien in (eva, vende):
        for consulta in ("UPDATE app_settings SET value = 'false' WHERE key = 'heart_sales_enabled'", "UPDATE games SET is_active = TRUE WHERE code = 'bloques'"):
            rechaza(("AP010", "42501"), lambda: Quien(quien.id, PANEL).filas(consulta), consulta[:45])
    igual(dueno("SELECT value FROM app_settings WHERE key = 'heart_sales_enabled'"), "true", "la venta de corazones nace encendida")
    igual(
        dueno("SELECT column_default FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'games' AND column_name = 'is_active'"),
        "false",
        "un juego nace apagado",
    )
    igual(
        conexion(DUENO)
        .execute(
            "SELECT count(*), sum(g.ranking_reward_quantity * p.digital_amount), max(g.ranking_reward_tc)::float FROM games g JOIN products p ON p.id = g.ranking_reward_product_id"
            " WHERE g.code = ANY (%s) AND p.type = 'DIGITAL_HEART'",
            (list(JUEGOS),),
        )
        .fetchone(),
        (3, 9, 0.0),
        "tres juegos, con 3 corazones de premio para su podio y sin monedas",
    )

    # Pagos a la vez.
    barato = tienda.nuevo_producto(20, "0.75", "Jugo")
    una = estudiante(monedas=1)
    salidas = a_la_vez(10, lambda i, c: pedir(una, tienda, "STORE_COIN", lineas=[linea(barato, 1, "0.681818", True)], con=c[COMUN]))
    igual((sum(not isinstance(s, str) for s in salidas), round(saldo(una), 6)), (1, 0.318182), f"10 pagos de 0,75 USD a la vez con 1 TC ({salidas})")

    # Códigos.
    generar = lambda usos_=1, prefijo="AMAI", vence=None, monedas=0.1, producto=None: ADMIN.uno(
        "SELECT fn_generate_physical_codes(%s, 1, 1, %s::timestamptz, %s, %s, %s::numeric)", producto, vence, usos_, prefijo, monedas
    )
    canjear = lambda quien, cual, con=None: quien.fila("SELECT * FROM fn_redeem_code(%s, %s)", quien.id, cual, con=con) and "sí"
    gente = [estudiante(monedas=0.000001) for _ in range(20)]
    for usos_ in (1, 3):
        cual = generar(usos_)
        salidas = a_la_vez(20, lambda i, c: canjear(gente[i], cual, con=c[COMUN]))
        igual((salidas.count("sí"), salidas.count("AP004")), (usos_, 20 - usos_), f"un código de {usos_}, 20 personas a la vez")
    campana = generar(100)
    igual(a_la_vez(10, lambda i, c: canjear(gente[0], campana, con=c[COMUN])).count("sí"), 1, "el mismo código 10 veces una persona")
    for que, malo in (
        ("vencido", {"vence": "2020-01-01"}),
        ("sin premio", {"monedas": None}),
        ("con dos premios", {"producto": pase}),
        ("con un prefijo imposible", {"prefijo": "á-é"}),
    ):
        rechaza("AP007", lambda: generar(**malo), f"un lote {que}")

    # Votar bloqueado, referidos fuera de plazo y el tope de premios del mes.
    sin_reglas("UPDATE users SET is_blocked = TRUE, blocked_at = now() WHERE id = %s", gente[1].id)
    rechaza(
        "AP005",
        lambda: gente[1].filas("INSERT INTO avatar_votes (voter_id, target_user_id) VALUES (%s, %s)", gente[1].id, gente[2].id),
        "votar con la cuenta bloqueada",
    )
    tienda.caja()
    padrino = estudiante(monedas=0.000001)
    invitacion = dueno("SELECT referral_code FROM users WHERE id = %s", padrino.id)
    invitar = lambda quien: quien.uno("SELECT id FROM fn_set_referrer(%s, %s)", quien.id, invitacion)
    premios = lambda quien: dueno("SELECT count(*) FROM coin_ledger WHERE user_id = %s AND reason = 'REFERRAL_BONUS'", quien.id)
    vieja = estudiante()
    sin_reglas("UPDATE users SET created_at = now() - interval '8 days' WHERE id = %s", vieja.id)
    rechaza("AP014", lambda: invitar(vieja), "un código a los 8 días de registrarse")
    con_monedas = estudiante(monedas=5)
    invitar(con_monedas)
    entregar(tienda, pedir(con_monedas, tienda, "STORE_COIN", 3))
    igual(premios(con_monedas), 0, "lo pagado con TiendaCoin no premia")
    entregar(tienda, pedir(con_monedas, tienda, cantidad=3))
    igual((premios(con_monedas), premios(padrino)), (1, 1), "ni cuenta como primera compra")
    amigos = [estudiante(monedas=0.000001) for _ in range(8)]
    listos = []
    for amigo in amigos:
        invitar(amigo)
        listos.append(pedir(amigo, tienda, cantidad=2))
    a_la_vez(8, lambda i, c: ADMIN.uno("SELECT status::text FROM fn_dispatch_order(%s)", listos[i], con=c[PANEL]))
    igual((sum(premios(a) for a in amigos), premios(padrino)), (8, 5), "8 amigos retiran a la vez: cada uno cobra y quien invitó, hasta 5 al mes")


# ------------------------------------------------------------------------------------------------ lo que cruza todo


@seccion("Recorrido por los requisitos sin caso propio (CP-99)")
def _():
    encender("parejas")
    tienda = Tienda(60)
    ana = estudiante(monedas=5)
    vende = vendedor(tienda.carrito)
    tienda.caja()

    # Cuentas.
    igual(dueno("SELECT count(*) FROM users WHERE role = 'ADMIN' AND lower(email) = %s", CORREO_ADMIN), 1, "el primer administrador lo crea la migración V2")
    quieta = estudiante()
    pedido = pedir(quieta, tienda, "DEUNA")
    ADMIN.uno("SELECT id FROM fn_admin_set_user_active(%s, FALSE)", quieta.id)
    for que, hacer in (
        ("pide", lambda: pedir(quieta, tienda)),
        ("anula", lambda: quieta.uno("SELECT fn_cancel_order(%s)", pedido)),
        ("reclama", lambda: quieta.uno("SELECT id FROM fn_open_receipt_claim(%s, 'TX1')", pedido)),
        ("acepta un documento", lambda: quieta.uno("SELECT id FROM fn_accept_legal_document(%s, 'REGLAMENTO_MONEDAS')", quieta.id)),
        ("cambia su alias", lambda: quieta.filas("UPDATE users SET display_name = 'Otra' WHERE id = %s", quieta.id)),
    ):
        rechaza(("AP003", "AP010"), hacer, f"una cuenta inactiva {que}")
    igual(
        dueno("SELECT actor_id FROM audit_log WHERE table_name = 'users' AND row_key = %s AND changes ? 'is_active' ORDER BY id DESC LIMIT 1", str(quieta.id)),
        ADMIN.id,
        "quién la desactivó queda en la bitácora",
    )
    PUERTA.fila("SELECT * FROM fn_auth_register_login_failure(%s, '10.0.0.1', 'Navegador')", "nadie" + unico())
    igual(dueno("SELECT count(*) FROM login_attempts WHERE email_hash LIKE '%%@%%' OR length(email_hash) <> 64"), 0, "los intentos guardan el correo como hash")
    enlace = PUERTA.uno("SELECT verify_token FROM fn_auth_register_local(%s, 'Ana Prueba')", unico())
    ver(
        len(enlace) >= 43 and dueno("SELECT count(*) FROM auth_tokens WHERE token_hash = %s", enlace) == 0,
        "un enlace lleva 256 bits y en la base queda solo su hash",
    )
    ver(
        "gen_random_bytes" in dueno("SELECT prosrc || COALESCE(pg_get_functiondef(oid), '') FROM pg_proc WHERE proname = 'fn_random_uniform'"),
        "la ruleta usa pgcrypto",
    )

    # El catálogo.
    filas = lambda: {
        f[0]: f
        for f in ana.filas("SELECT product_id, product_name, price, points_reward, available_stock, is_special FROM fn_get_active_catalog(%s)", tienda.escuela)
    }
    nombres = {
        "normal": tienda.producto,
        "agotado": tienda.nuevo_producto(0),
        "inactivo": tienda.nuevo_producto(5),
        "exclusivo": tienda.nuevo_producto(5),
        "de promoción": tienda.nuevo_producto(5),
        "especial": tienda.nuevo_producto(5),
    }
    for cual, cambio in (
        ("inactivo", "is_active = FALSE"),
        ("exclusivo", "is_exclusive = TRUE"),
        ("de promoción", "requires_promotion = TRUE"),
        ("especial", "is_special = TRUE, coin_price = 1"),
    ):
        ADMIN.filas(f"UPDATE products SET {cambio} WHERE id = %s", nombres[cual])
    vistos = filas()
    igual({n for n, i in nombres.items() if i in vistos}, {"normal", "especial"}, "lo que sale en el catálogo del carrito")
    igual(
        (vistos[nombres["normal"]][1:], vistos[nombres["especial"]][5]),
        (("Agua", vistos[nombres["normal"]][2], 10, tienda.stock(), False), True),
        "con su nombre, precio, puntos, stock y si es especial",
    )
    prenda = lambda **mas: digital("Prenda", "AVATAR_ITEM", avatar_slot="HAT", avatar_asset_key="p_" + uuid.uuid4().hex[:8], **mas)
    suya, limitada, exclusiva = prenda(), prenda(max_supply=3), prenda(is_exclusive=True)
    igual(estado(comprar_digital(ana, suya)), "DELIVERED", "lo digital pagado con TiendaCoin se entrega al instante")
    comprar_digital(ana, prenda(max_supply=3)), comprar_digital(estudiante(monedas=2), limitada)
    ofrece = {f[0]: f for f in ana.filas("SELECT product_id, supply_left, rarity::text FROM fn_get_digital_catalog()")}
    igual(
        (suya in ofrece, exclusiva in ofrece, ofrece[limitada][1:]),
        (False, False, (2, "COMMON")),
        "oculta lo que ya tiene y lo exclusivo, y dice las copias que quedan",
    )
    rechaza("AP007", lambda: comprar_digital(ana, exclusiva), "comprar algo exclusivo")
    rechaza("AP007", lambda: comprar_digital(ana, suya), "comprar dos veces una prenda")

    # Un pedido, de principio a fin.
    eva = con_compra(tienda, monedas=3)
    ADMIN.uno("SELECT fn_admin_grant_reward(%s, %s, 1, 'Prueba')", eva.id, tienda.producto)
    premio = dueno("SELECT id FROM user_rewards WHERE user_id = %s", eva.id)
    ver(
        dueno("SELECT expires_at BETWEEN now() + interval '6 days 23 hours' AND now() + interval '7 days 1 hour' FROM user_rewards WHERE id = %s", premio),
        "un premio espera 7 días",
    )
    pedido = pedir(eva, tienda, lineas=[linea(tienda.producto, 2), {"product_id": str(tienda.producto), "quantity": 1, "reward_id": str(premio)}])
    codigo, qr, secreto = conexion(DUENO).execute("SELECT order_code, qr_token, pickup_code FROM orders WHERE id = %s", (pedido,)).fetchone()
    ver(
        re.fullmatch(r"ORD-\d+", codigo) and len(qr) >= 22 and re.fullmatch(r"[A-HJ-NP-Z2-9]{6}", secreto),
        f"su código, su QR y su código secreto ({codigo}, {len(qr)}, {secreto})",
    )
    igual(dueno("SELECT status::text FROM user_rewards WHERE id = %s", premio), "RESERVED", "el premio queda reservado")
    ADMIN.filas("UPDATE products SET name = 'Agua con gas', price = 1.50 WHERE id = %s", tienda.producto)
    igual(
        conexion(DUENO).execute("SELECT product_name, unit_price::float FROM order_items WHERE order_id = %s AND NOT is_free_reward", (pedido,)).fetchone(),
        ("Agua", 1.0),
        "la línea guarda el nombre y el precio de ese momento",
    )
    ADMIN.filas("UPDATE products SET name = 'Agua', price = 1.00 WHERE id = %s", tienda.producto)
    prendidos = dueno("SELECT count(*) FROM games WHERE is_active")
    entregar(tienda, pedido, vende)
    libro = lambda cual, moneda: dueno("SELECT COALESCE(sum(delta), 0) FROM wallet_ledger WHERE order_id = %s AND currency = %s::wallet_currency_enum", cual, moneda)
    monedas = lambda cual: float(dueno("SELECT COALESCE(sum(amount) FILTER (WHERE amount > 0), 0) FROM coin_ledger WHERE order_id = %s", cual))
    igual(
        (libro(pedido, "POINTS"), libro(pedido, "HEARTS"), monedas(pedido), dueno("SELECT status::text FROM user_rewards WHERE id = %s", premio)),
        (20, prendidos, 0.036363, "CLAIMED"),
        "al entregar: puntos, un corazón por juego, monedas y el premio reclamado",
    )
    con_monedas = pedir(eva, tienda, "STORE_COIN")
    entregar(tienda, con_monedas)
    igual((monedas(con_monedas), libro(con_monedas, "POINTS")), (0.0, 0), "lo pagado con TiendaCoin no da monedas ni puntos")
    historia = conexion(DUENO).execute("SELECT to_status::text, changed_by FROM order_status_history WHERE order_id = %s ORDER BY id", (pedido,)).fetchall()
    igual(historia, [("PENDING_CASH", eva.id), ("DELIVERED", vende.id)], "cada cambio de estado con su responsable")
    for que, consulta in (
        ("reescribe el historial", "UPDATE order_status_history SET changed_by = NULL"),
        ("borra un pedido", "DELETE FROM orders"),
        ("cambia quién lo entregó", f"UPDATE orders SET dispatched_by = NULL WHERE id = '{pedido}'"),
        ("cambia cuándo", f"UPDATE orders SET dispatched_at = now() WHERE id = '{pedido}'"),
        ("edita la billetera", "UPDATE wallet_ledger SET delta = 9"),
        ("borra monedas", "DELETE FROM coin_ledger"),
        ("edita el inventario", "UPDATE inventory_movements SET delta = 9"),
        ("borra la bitácora", "DELETE FROM audit_log"),
    ):
        rechaza(("AP002", "AP001"), lambda: dueno(consulta), f"el propietario {que}")
    for hacer in (lambda: ADMIN.uno("SELECT fn_cancel_order(%s, 'ADMIN')", pedido), lambda: entregar(tienda, pedido)):
        rechaza("AP001", hacer, "cambiar un pedido entregado")
    TAREAS.filas("CALL sp_close_finished_shifts()")
    igual((estado(pedido), monedas(pedido)), ("DELIVERED", 0.036363), "revisar los turnos otra vez no cambia nada")
    for quien, nombre in ((vende, "un vendedor"), (Quien(ADMIN.id, PANEL), "un administrador")):
        rechaza(("AP010", "AP003"), lambda: pedir(quien, tienda), f"{nombre} crea un pedido")
    rechaza(
        ("AP007", "23514"),
        lambda: ana.uno("SELECT id FROM fn_create_order('CASH', %s::jsonb, %s)", json.dumps([linea(tienda.producto)]), uuid.uuid4().hex),
        "efectivo sin franja de retiro",
    )

    # Ingresos reales: lo pagado con TiendaCoin va aparte.
    ingreso_ = lambda pago: ADMIN.fila(
        "SELECT total_orders_delivered, goods_revenue::float, real_revenue::float FROM vw_admin_real_revenue WHERE cart_id = %s AND payment_method = %s::payment_method_enum",
        tienda.carrito,
        pago,
    )
    igual((ingreso_("CASH"), ingreso_("STORE_COIN")), ((2, 3.0, 3.0), (1, 1.0, 0.0)), "pedidos, ventas e ingreso real por carrito")
    ver(ADMIN.uno("SELECT count(*) FROM vw_admin_real_revenue WHERE cart_name = 'Venta digital'") >= 1, "lo digital sin carrito va aparte")

    # Billetera.
    rechaza("AP006", lambda: dar_corazones(ana, -500), "dejar los corazones en negativo")
    rechaza("AP006", lambda: ADMIN.uno("SELECT fn_admin_wallet_adjust(%s, 'SPINS', -5, 'Prueba')", ana.id), "dejar los giros en negativo")
    rechaza("AP013", lambda: ADMIN.uno("SELECT fn_coin_admin_adjust(%s, 1, ' ', 'ADMIN_GRANT')", ana.id), "regalar monedas sin nota")
    clave, habia = uuid.uuid4().hex, saldo(ana)
    a_la_vez(5, lambda i, c: ADMIN.uno("SELECT fn_coin_admin_adjust(%s, 1, 'Prueba', 'ADMIN_GRANT', %s)", ana.id, clave, con=c[PANEL]))
    igual(round(saldo(ana) - habia, 6), 1.0, "el mismo ajuste enviado 5 veces a la vez")
    ver(
        all(
            x is not None
            for x in ana.fila(
                "SELECT balance, game_earned_today, game_daily_cap, coins_expire_at, has_pin, pin_locked, terms_accepted FROM vw_user_wallet WHERE user_id = %s",
                ana.id,
            )
        ),
        "su billetera",
    )
    igual(
        ana.uno("SELECT count(*) FROM vw_user_coin_history WHERE user_id = %s", ana.id),
        dueno("SELECT count(*) FROM coin_ledger WHERE user_id = %s", ana.id),
        "su historial de monedas",
    )

    # Juegos y códigos.
    encender("parejas")
    parametro("games_require_purchase", "false")
    try:
        sin_reglamento, girar = estudiante(), "SELECT prize_label FROM fn_spin_roulette(%s)"
        for hacer, que in ((lambda: empezar(sin_reglamento), "jugar"), (lambda: sin_reglamento.uno(girar, sin_reglamento.id), "girar")):
            rechaza("AP017", hacer, f"{que} sin aceptar el reglamento")
        ana.fila("SELECT id FROM fn_pause_gamification(%s, 1)", ana.id)
        rechaza("AP003", lambda: empezar(ana), "jugar en pausa")
        ADMIN.fila("SELECT id FROM fn_pause_gamification(%s, 0)", ana.id)
        rechaza("AP003", lambda: vende.uno(girar, vende.id), "un vendedor gira")
    finally:
        parametro("games_require_purchase", "true")
    generar = lambda producto, cuantos=1, monedas_=None: [
        f[0] for f in ADMIN.filas("SELECT fn_generate_physical_codes(%s, %s::int, 1, NULL, 1, 'AC', %s::numeric)", producto, cuantos, monedas_)
    ]
    codigos = generar(None, 50, 0.1)
    ver(
        len(set(codigos)) == 50 and all(re.fullmatch(r"AC-[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}", c) for c in codigos),
        f"un lote de 50 códigos, sin caracteres ambiguos ({codigos[0]})",
    )
    canjear = lambda quien, cual: quien.fila("SELECT * FROM fn_redeem_code(%s, %s)", quien.id, cual)
    ver(canjear(ana, " " + codigos[0].lower().replace("-", " ") + " "), "se canjea en minúsculas y con espacios")
    rechaza("AP004", lambda: canjear(ana, codigos[0]), "canjearlo dos veces")
    vencido = generar(None, 1, 0.1)[0]
    sin_reglas("UPDATE physical_codes SET expires_at = now() - interval '1 day' WHERE code = %s", vencido)
    rechaza("AP004", lambda: canjear(ana, vencido), "un código vencido")
    rechaza("AP004", lambda: canjear(ana, generar(suya)[0]), "un código con una prenda que ya tiene")
    rechaza(("AP007", "23514"), lambda: generar(tienda.producto), "un código que da un producto físico")
    ver(ana.uno("SELECT count(*) FROM vw_weekly_leaderboard") >= 1, "el ranking de la semana en vivo")

    # Carritos, franjas, inventario y promociones.
    franja = lambda dia, inicio, fin: ADMIN.uno(
        "INSERT INTO schedules (cart_id, location_id, slot_name, day_of_week, start_time, end_time) VALUES (%s, %s, 'X', %s, %s, %s) RETURNING id",
        ADMIN.uno("INSERT INTO carts (name) VALUES ('Otro') RETURNING id"),
        tienda.escuela,
        dia,
        inicio,
        fin,
    )
    for datos in ((0, "10:00", "11:00"), (8, "10:00", "11:00"), (1, "11:00", "10:00")):
        rechaza("23514", lambda: franja(*datos), f"una franja {datos}")
    igual(
        dueno(
            "SELECT count(*) FROM audit_log WHERE table_name = 'cart_staff' AND actor_id = %s AND changes::text || COALESCE(detail::text, '') || row_key IS NOT NULL",
            ADMIN.id,
        )
        >= 1,
        True,
        "asignar un vendedor queda en la bitácora",
    )
    for motivo_ in ("ORDER_RESERVED", "ORDER_RELEASED", "DIRECT_SALE"):
        rechaza(
            "AP002",
            lambda: ADMIN.uno("SELECT fn_inventory_adjust(%s, %s, 1, %s::inventory_reason_enum, 'x')", tienda.carrito, tienda.producto, motivo_),
            f"un movimiento {motivo_} a mano",
        )
    rechaza(
        ("23503", "23514", "AP007"),
        lambda: ADMIN.uno("INSERT INTO cart_inventory (cart_id, product_id, min_stock) VALUES (%s, %s, 0) RETURNING id", tienda.carrito, suya),
        "algo digital en el inventario",
    )
    rechaza("AP014", lambda: promocion(dueno("SELECT id FROM products WHERE type = 'PASS' LIMIT 1"), 1), "una promoción con el Pase")
    rechaza("AP014", lambda: promocion(exclusiva, 1), "una promoción con algo exclusivo")
    rechaza("23514", lambda: promocion(tienda.producto, 0), "una promoción a cero")
    vencer(pedir(ana, tienda))
    igual(ana.uno("SELECT missed_pickups FROM vw_user_game_profile WHERE user_id = %s", ana.id), 1, "sus faltas en el perfil")

    # Lo que se inspecciona en el catálogo de la base.
    igual(
        dueno(
            "SELECT string_agg(relname, ', ') FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r', 'v') AND obj_description(oid, 'pg_class') IS NULL"
        ),
        None,
        "tablas y vistas sin comentario",
    )
    igual(
        dueno(
            "SELECT string_agg(table_name || '.' || column_name, ', ') FROM information_schema.columns WHERE table_schema = 'public' AND data_type IN ('real', 'double precision', 'money')"
        ),
        None,
        "importes con coma flotante",
    )
    igual(
        dueno(
            "SELECT count(*) FROM audit_log WHERE table_name IS DISTINCT FROM 'legal_documents' AND COALESCE(changes::text, '') || COALESCE(detail::text, '') ~* '(argon2|\"[0-9a-f]{64}\"|10\\.0\\.0\\.1|@gmail|@ejemplo)'"
        ),
        0,
        "hashes, IP o correos en la bitácora",
    )
    igual(Quien(ana.id, PANEL).uno("SELECT count(*) FROM audit_log"), 0, "un estudiante no lee la bitácora")


@seccion("Todo a la vez, sin interbloqueos (CP-110, CP-125)")
def _():
    sin_bloqueo = lambda salidas, que: igual(
        [s for s in salidas if isinstance(s, str) and not re.fullmatch(r"AP0\d\d|[A-Z_]+", s) or s in ("40P01", "55P03")], [], que
    )
    for _ in range(4):
        tienda = Tienda(100)
        ana, padrino = con_compra(tienda, monedas=30), estudiante(monedas=20)
        vecino = ADMIN.uno("INSERT INTO carts (name) VALUES ('Vecino') RETURNING id")
        tienda.franja(tienda.dia, vecino)
        ADMIN.uno("INSERT INTO cart_inventory (cart_id, product_id, min_stock) VALUES (%s, %s, 0) RETURNING id", vecino, tienda.producto)
        ADMIN.uno("SELECT fn_inventory_adjust(%s, %s, 50, 'RESTOCK', 'Prueba')", vecino, tienda.producto)
        otro = vendedor(vecino)
        pagado, vencido = pedir(ana, tienda, "STORE_COIN"), pedir(ana, tienda, "STORE_COIN")
        sin_reglas("UPDATE orders SET pickup_until = now() - interval '1 minute' WHERE id = %s", vencido)
        nuevos = [estudiante(monedas=0.000001) for _ in range(3)]
        listos = []
        for nuevo in nuevos:
            nuevo.uno("SELECT id FROM fn_set_referrer(%s, %s)", nuevo.id, dueno("SELECT referral_code FROM users WHERE id = %s", padrino.id))
            listos.append(pedir(nuevo, tienda, cantidad=2))
        secreto = codigo_de(pagado)
        tareas = [
            lambda c: otro.uno("SELECT status::text FROM fn_dispatch_order(%s, %s)", pagado, secreto, con=c[COMUN]),
            lambda c: TAREAS.filas("CALL sp_close_finished_shifts()", con=c[PANEL]) and None,
            lambda c: pedir(ana, tienda, "STORE_COIN", con=c[COMUN]),
            lambda c: pedir(ana, tienda, con=c[COMUN]),
            lambda c: pedir(padrino, tienda, "STORE_COIN", con=c[COMUN]),
            lambda c: pedir(padrino, tienda, con=c[COMUN]),
        ]
        tareas += [lambda c, x=x: ADMIN.uno("SELECT status::text FROM fn_dispatch_order(%s)", x, con=c[PANEL]) for x in listos]
        sin_bloqueo(a_la_vez(len(tareas), lambda i, c: tareas[i](c)), "entregar en otro carrito, vencer, pedir y premiar referidos")

        # Desactivar una franja mientras entran pedidos.
        gente = [estudiante() for _ in range(8)]

        def cruce(i, c):
            if i == 0:
                return ADMIN.filas("UPDATE schedules SET is_active = FALSE WHERE id = %s", tienda.turno, con=c[PANEL]) and None
            return pedir(gente[i - 1], tienda, con=c[COMUN])

        sin_bloqueo(a_la_vez(9, cruce), "desactivar una franja mientras entran pedidos")
        igual(dueno("SELECT count(*) FROM orders WHERE schedule_id = %s AND status = 'PENDING_CASH'", tienda.turno), 0, "ningún pedido queda abierto")

    # Un carrito que atiende dos escuelas.
    una, dos = Tienda(50), Tienda(1)
    dia = HOY + timedelta(days=1)
    en_dos = ADMIN.uno(
        "INSERT INTO schedules (cart_id, location_id, slot_name, day_of_week, start_time, end_time) VALUES (%s, %s, 'Salida', %s, '12:00', '13:00') RETURNING id",
        una.carrito,
        dos.escuela,
        dia.isoweekday(),
    )
    gente = [estudiante() for _ in range(8)]
    with con_anticipacion():
        hechos = [pedir(g, una) if i % 2 else pedir(g, una, turno=en_dos, dia=dia) for i, g in enumerate(gente)]
    tardios = [estudiante() for _ in range(5)]

    def apagar(i, c):
        if i == 0:
            return ADMIN.filas("UPDATE carts SET is_active = FALSE WHERE id = %s", una.carrito, con=c[PANEL]) and None
        return pedir(tardios[i - 1], una, con=c[COMUN])

    sin_bloqueo(a_la_vez(6, apagar), "desactivar un carrito que atiende dos escuelas")
    igual({motivo(h) for h in hechos}, {"CANCELLED NO_SERVICE"}, "sus pedidos en efectivo se anulan")

    # Terminar una partida mientras se elimina la cuenta.
    encender("parejas")
    tienda = Tienda(50)
    for _ in range(5):
        ana = con_compra(tienda, monedas=1)
        partida = empezar(ana)
        pasaron(partida, 60)
        salidas = a_la_vez(
            2,
            lambda i, c: (
                terminar(ana, partida, con=c[COMUN])["estado"] if i else ADMIN.uno("SELECT fn_anonymize_user(%s, 'Prueba')", ana.id, con=c[PANEL]) or "BORRADA"
            ),
        )
        sin_bloqueo(salidas, f"terminar una partida mientras se elimina la cuenta ({salidas})")
    ana = estudiante(monedas=2)
    prenda = digital("Prenda", "AVATAR_ITEM", avatar_slot="HAT", avatar_asset_key="p_" + uuid.uuid4().hex[:8])
    pedido = ana.uno(
        "SELECT id FROM fn_create_order('STORE_COIN', %s::jsonb, %s, NULL, %s)",
        json.dumps([linea(prenda, 1, en_monedas(prenda), True)]),
        uuid.uuid4().hex,
        HOY + timedelta(days=7),
    )
    igual(dueno("SELECT service_date FROM orders WHERE id = %s", pedido), HOY, "algo digital pedido para otro día queda con la fecha de hoy")


@seccion("El canal común no llega a lo del administrador (CP-146)")
def _():
    tienda = Tienda(5)
    colado = Quien(ADMIN.id, COMUN)  # la petición dice ser el administrador
    propias = (
        "SELECT p.proname, p.prokind::text, (SELECT string_agg('NULL::' || format_type(t, NULL), ', ' ORDER BY n) FROM unnest(p.proargtypes) WITH ORDINALITY x (t, n))"
        " FROM pg_proc p WHERE pronamespace = 'public'::regnamespace AND proname ~ '^(fn_admin_|fn_auth_|fn_session_|fn_purge_|sp_|fn_coin_admin|fn_anonymize|fn_generate|fn_publish|fn_unblock)'"
    )
    funciones = conexion(DUENO).execute(propias).fetchall()
    abiertas = []
    for nombre, clase, valores in funciones:
        try:
            colado.filas(f"{'CALL' if clase == 'p' else 'SELECT'} {nombre}({valores or ''})")
            abiertas.append(nombre)
        except psycopg.Error as error:
            if error.sqlstate not in ("42501", "AP010"):
                abiertas.append(f"{nombre} {error.sqlstate}")
    igual((abiertas, len(funciones) > 40), ([], True), f"{len(funciones)} funciones del administrador por el canal común")
    for tabla in ("products", "app_settings", "schedules", "carts", "locations", "games", "game_levels", "roulette_prizes", "promotions", "physical_codes"):
        columna = {"app_settings": "value", "game_levels": "round_seconds", "roulette_prizes": "label", "schedules": "slot_name", "physical_codes": "code"}.get(
            tabla, "name"
        )
        rechaza(("42501", "AP010"), lambda: colado.filas(f"UPDATE {tabla} SET {columna} = {columna}"), f"escribir en {tabla}")
    for consulta in (
        "SELECT password_hash FROM user_credentials",
        "SELECT refresh_hash FROM user_sessions",
        "SELECT token_hash FROM auth_tokens",
        "INSERT INTO login_attempts (email_hash, method, success) VALUES (repeat('a', 64), 'GOOGLE', TRUE)",
    ):
        rechaza("42501", lambda: colado.filas(consulta), consulta[:40])
    con = conectar(COMUN)
    for sentencia in (f"SET ROLE {PANEL}", "SET ROLE amaicoin_admin", f"SET ROLE {DUENO}", "SET session_replication_role = replica"):
        rechaza("42501", lambda: con.execute(sentencia), sentencia)
    con.close()
    igual(colado.uno("SELECT fn_app_is_admin()"), False, "no es administrador")
    # Lo suyo funciona igual, y por el otro canal nadie sube de rol.
    ana, vende = estudiante(monedas=2), vendedor(tienda.carrito)
    igual(
        vende.uno("SELECT count(*) FROM vw_vendor_active_orders WHERE order_id = %s", pedir(ana, tienda, "STORE_COIN")), 1, "el estudiante pide y el vendedor lo ve"
    )
    por_panel = Quien(ana.id, PANEL)
    igual(
        (por_panel.uno("SELECT fn_app_is_admin()"), por_panel.uno("SELECT count(*) FROM users WHERE id <> %s", ana.id)),
        (False, 0),
        "por el canal del panel, un estudiante sigue siendo estudiante",
    )
    rechaza(("AP010", "42501"), lambda: por_panel.filas("UPDATE products SET price = 0"), "y no cambia precios")


@seccion("Datos absurdos a todas las funciones (CP-141)")
def _():
    azar = random.Random(141)  # siempre los mismos, para poder repetir una falla
    tienda = Tienda(20)
    ana, vende = con_compra(tienda, monedas=3), vendedor(tienda.carrito)
    pedido = pedir(ana, tienda, "STORE_COIN")
    ids = [str(x) for x in (ana.id, vende.id, ADMIN.id, pedido, tienda.turno, tienda.carrito, tienda.producto, tienda.escuela, uuid.uuid4())]
    textos = [
        "",
        " ",
        "x",
        "x" * 5000,
        "'; DROP TABLE users; --",
        "ñandú 🐈",
        "0",
        "-1",
        "NaN",
        "null",
        "parejas",
        "TX1",
        "a@b.co",
        "REGLAMENTO_MONEDAS",
        codigo_de(pedido),
    ] + ids[:3]
    lineas = [
        "null",
        "[]",
        "{}",
        '"x"',
        "7",
        "[null]",
        "[[]]",
        '[{"quantity": "muchos"}]',
        '[{"product_id": "x"}]',
        json.dumps([linea(tienda.producto)]),
        json.dumps([linea(tienda.producto, -5)]),
        json.dumps([linea(tienda.producto, 10**12)]),
        json.dumps([linea(tienda.producto) | {"promotion_id": ids[0]}]),
        json.dumps(linea(tienda.producto)),
    ]
    enteros = ["0", "1", "-1", "2", "60", "400", "2147483647", "-2147483648"]
    valores = {
        "uuid": ids,
        "text": textos,
        "varchar": textos,
        "int4": enteros,
        "int8": enteros + ["9223372036854775807"],
        "bool": ["true", "false"],
        "jsonb": lineas,
        "numeric": ["0", "1", "-1", "0.000001", "0.5", "NaN", "1e30", "-1e30", "99999999999999.99"],
        "date": ["today", "1900-01-01", "9999-12-31", "infinity", "-infinity"],
        "timestamptz": ["now", "1900-01-01", "9999-12-31", "infinity", "-infinity"],
        "timestamp": ["now", "infinity"],
        "inet": ["10.0.0.1", "::1"],
        "time": ["00:00", "24:00"],
        "_uuid": ["{}", "{" + ids[0] + "}", "{NULL}"],
        "_text": ["{}", "{ADMIN}", "{NULL}"],
        "_date": ["{}"],
    }
    con = conexion(DUENO)
    for tipo, etiquetas in con.execute("SELECT t.typname, array_agg(e.enumlabel::text) FROM pg_type t JOIN pg_enum e ON e.enumtypid = t.oid GROUP BY 1").fetchall():
        valores[tipo] = etiquetas
    funciones = con.execute(
        "SELECT p.proname, p.prokind::text, p.provariadic <> 0, ARRAY(SELECT t.typname::text FROM unnest(p.proargtypes) WITH ORDINALITY x (o, n) JOIN pg_type t ON t.oid = x.o ORDER BY n),"
        " has_function_privilege(%s, p.oid, 'EXECUTE'), has_function_privilege(%s, p.oid, 'EXECUTE') FROM pg_proc p WHERE pronamespace = 'public'::regnamespace"
        " AND prorettype <> 'trigger'::regtype AND NOT EXISTS (SELECT 1 FROM pg_depend d WHERE d.objid = p.oid AND d.deptype = 'e') ORDER BY 1",
        (COMUN, PANEL),
    ).fetchall()
    conocidos = re.compile(r"AP0(0[1-9]|1\d|2[0-2])|42501|2350[235]|23514|22...")
    raros, llamadas, probadas = {}, 0, 0
    for nombre, clase, variable, tipos, comun, panel in funciones:
        canales = [c for c, puede in ((COMUN, comun), (PANEL, panel)) if puede]
        if not canales:
            continue
        probadas += 1
        for _ in range(60):
            canal = azar.choice(canales)
            quien = azar.choice([None, ana.id, vende.id] + ([ADMIN.id] if canal == PANEL else []))
            datos = [None if azar.random() < 0.15 or t not in valores else azar.choice(valores[t]) for t in tipos]
            partes = ["%s::text::" + (t[1:] + "[]" if t.startswith("_") else t) if t in valores else "NULL::" + t for t in tipos]
            if variable:
                partes[-1] = "VARIADIC " + partes[-1]
            llamada = f"{'CALL' if clase == 'p' else 'SELECT * FROM'} {nombre}({', '.join(partes)})"
            datos = [d for d, t in zip(datos, tipos) if t in valores]
            c = conexion(canal)
            c.execute("SELECT set_config('app.user_id', %s, false)", (str(quien or ""),))
            llamadas += 1
            try:
                with c.transaction(force_rollback=True):
                    c.execute(llamada, datos)
            except psycopg.Error as error:
                if not conocidos.fullmatch(error.sqlstate or ""):
                    raros.setdefault((nombre, error.sqlstate), (str(datos)[:160], str(error).splitlines()[0]))
    igual(raros, {}, f"{llamadas} llamadas a {probadas} funciones: errores sin traducir")
    igual(dueno("SELECT count(*) FROM vw_ledger_mismatches"), 0, "y no quedó nada a medias")


@seccion("Agregar una migración (CP-94, CP-107, CP-152)")
def _():
    seguridad = sorted(MIGRACIONES.glob("R__*.sql"))[0]
    rls = lambda tabla: dueno("SELECT relrowsecurity FROM pg_class WHERE oid = %s::regclass", tabla)
    # Flyway tiene abierta su tabla mientras aplica la sección de seguridad.
    dueno("CREATE TABLE IF NOT EXISTS flyway_schema_history (installed_rank int PRIMARY KEY, version text)")
    abierta = conectar(DUENO)
    try:
        abierta.execute("BEGIN")
        abierta.execute("LOCK TABLE flyway_schema_history IN SHARE UPDATE EXCLUSIVE MODE")
        antes = time.monotonic()
        aplicar(seguridad)
        ver(time.monotonic() - antes < 10, "la sección de seguridad no se bloquea con la tabla de Flyway")
        abierta.execute("ROLLBACK")
        igual(rls("flyway_schema_history"), False, "ni le activa la seguridad por filas")
        for rol in (COMUN, PANEL, "anon", "authenticated"):
            con = conectar(rol)
            rechaza("42501", lambda: con.execute("SELECT 1 FROM flyway_schema_history"), f"{rol} lee el historial de migraciones")
            con.close()

        # Una migración nueva: una tabla, una función reemplazada sin su search_path y una función del administrador.
        original = dueno("SELECT pg_get_functiondef('fn_setting_text(text)'::regprocedure)")
        nueva = (
            "CREATE TABLE prueba_nueva (id int PRIMARY KEY);\n" + re.sub(r"\n SET search_path[^\n]*", "", original) + ";\n"
            "CREATE FUNCTION fn_admin_prueba() RETURNS int LANGUAGE sql SECURITY DEFINER AS 'SELECT 1';\n"
        )
        conexion(DUENO).execute(nueva)
        fija = lambda: dueno("SELECT proconfig IS NOT NULL FROM pg_proc WHERE proname = 'fn_setting_text'")
        igual((rls("prueba_nueva"), fija()), (False, False), "sin repetir la sección quedarían abiertas")
        for rol in (COMUN, PANEL, "anon", "authenticated", "service_role"):
            igual(dueno("SELECT has_table_privilege(%s, 'prueba_nueva', 'SELECT')", rol), False, f"lo nuevo nace cerrado para {rol}")
        aplicar(seguridad)
        canal = lambda rol: dueno("SELECT has_function_privilege(%s, 'fn_admin_prueba()', 'EXECUTE')", rol)
        igual(
            (rls("prueba_nueva"), fija(), canal(COMUN), canal(PANEL)),
            (True, True, False, True),
            "al repetirla: con RLS, con su search_path y solo en el canal del administrador",
        )
    finally:
        abierta.close()
        for limpiar_ in ("DROP FUNCTION IF EXISTS fn_admin_prueba()", "DROP TABLE IF EXISTS prueba_nueva", "DROP TABLE IF EXISTS flyway_schema_history"):
            dueno(limpiar_)

    # Y la comprobación automática nota si alguien agrega una migración y olvida regenerar la sección.
    raiz = Path(__file__).resolve().parent.parent
    with tempfile.TemporaryDirectory() as carpeta:
        copia = Path(carpeta)
        shutil.copytree(raiz / "database", copia / "database", ignore=shutil.ignore_patterns("__pycache__"))
        shutil.copytree(MIGRACIONES, copia / MIGRACIONES.relative_to(raiz))
        revisar = lambda *mas: subprocess.run([sys.executable, str(copia / "database/generar_migraciones.py"), *mas], capture_output=True, text=True).returncode
        igual(revisar("--revisar"), 0, "las migraciones del repositorio están al día")
        ultima = max(int(re.match(r"V(\d+)", f.name)[1]) for f in MIGRACIONES.glob("V*.sql"))
        (copia / MIGRACIONES.relative_to(raiz) / f"V{ultima + 1}__prueba.sql").write_text("CREATE TABLE prueba_nueva (id int PRIMARY KEY);\n", encoding="utf-8")
        ver(revisar("--revisar") != 0, "detecta la huella vieja")
        revisar()
        igual(revisar("--revisar"), 0, "y queda al día al regenerarla")


# ------------------------------------------------------------------------------------------------ apartar, transferir y confirmar por sesión

def apartar(quien, tienda, cantidad=1, con=None, columna="id", clave=None):
    """El primer paso de un pago con DeUna: el pedido, todavía sin captura."""
    return quien.uno(f"SELECT {columna} FROM fn_create_order('DEUNA', %s::jsonb, %s, %s, %s)", json.dumps([linea(tienda.producto, cantidad)]),
                     clave or uuid.uuid4().hex, tienda.turno, tienda.dia, con=con)


def una_huella():
    return secrets.token_hex(32)


def enviar_captura(quien, pedido=None, qr=None, captura=None, numero=None, con=None):
    """El segundo paso. Devuelve (pedido, dirección guardada, si llegó tarde)."""
    return quien.fila("SELECT * FROM fn_submit_deuna_receipt(%s, %s, %s, %s, %s)", f"https://img.invalid/{uuid.uuid4()}", captura or una_huella(),
                      numero or "TX" + uuid.uuid4().hex[:12], pedido, qr, con=con)


def vencer_apartado(pedido):
    sin_reglas("UPDATE orders SET receipt_due_at = now() - interval '1 second' WHERE id = %s", pedido)


def ya_no_cambia(*pedidos):
    """Pasan los minutos en que el cliente puede cambiar su captura: ya la ve el administrador."""
    sin_reglas("UPDATE orders SET receipt_retry_until = now() - interval '1 second' WHERE id = ANY (%s)", list(pedidos))


SOLTAR = "CALL sp_expire_receipt_holds()"
POR_DEVOLVER = "SELECT receipt_was_late FROM vw_admin_pending_refunds WHERE order_id = %s"


@seccion("Apartar antes de transferir (CP-191)")
def _():
    # El caso que dejaba a alguien sin su dinero: dos personas ven la última unidad. Ahora la segunda se entera antes de transferir.
    tienda = Tienda(1)
    ana, eva = con_compra(Tienda(2)), con_compra(Tienda(2))
    igual([q.uno("SELECT reservable_units FROM fn_get_active_catalog(%s)", tienda.escuela) for q in (ana, eva)], [1, 1], "las dos ven la última")
    pedido = apartar(ana, tienda)
    rechaza("AP008", lambda: apartar(eva, tienda), "apartar lo que ya no queda, sin haber transferido")
    igual(conexion(DUENO).execute("SELECT status::text, receipt_sha256, receipt_due_at > now() + interval '9 minutes', receipt_sent_at FROM orders WHERE id = %s",
                                  (pedido,)).fetchone(), ("PENDING_VERIFICATION", None, True, None), "queda apartado 10 minutos")
    clave = uuid.uuid4().hex
    tienda = Tienda(100)
    igual(apartar(ana, tienda, clave=clave), apartar(ana, tienda, clave=clave), "repetir la solicitud no aparta dos veces")

    # Mientras no llegue la captura, no hay nada que revisar, entregar ni devolver.
    cola = "SELECT claimed_reference, minutes_waiting, reference_repeated FROM vw_admin_pending_verifications WHERE order_id = %s"
    igual(ADMIN.fila(cola, pedido), None, "la cola del administrador")
    rechaza("AP001", lambda: ADMIN.uno("SELECT fn_validate_deuna_payment(%s, 'TX-1')", pedido), "validar sin captura")
    rechaza("AP001", lambda: ADMIN.uno("SELECT fn_reject_deuna_receipt(%s, FALSE)", pedido), "rechazar sin captura")
    captura, numero = una_huella(), "TX " + uuid.uuid4().hex[:10]
    esperada = "SELECT fn_receipt_expected(%s, %s, %s)"
    igual(ana.uno(esperada, captura, pedido, None), True, "se espera su captura")
    rechaza("AP010", lambda: eva.uno(esperada, captura, pedido, None), "enviar la captura de un pedido ajeno")
    rechaza("AP010", lambda: Quien().uno(esperada, captura, pedido, None), "enviarla sin sesión")
    rechaza("AP007", lambda: ana.fila("SELECT * FROM fn_submit_deuna_receipt('https://img.invalid/x', %s, '  ', %s)", captura, pedido), "sin número de transacción")
    rechaza("AP007", lambda: ana.fila("SELECT * FROM fn_submit_deuna_receipt('https://img.invalid/x', NULL, 'TX', %s)", pedido), "sin captura")
    primera = enviar_captura(ana, pedido, captura=captura, numero=numero)
    igual(primera[2], False, "llegó a tiempo")
    igual(ana.uno(esperada, captura.upper(), pedido, None), False, "reintentar con la misma captura no la sube otra vez")
    igual(enviar_captura(ana, pedido, captura=captura, numero=numero)[1], primera[1], "y conserva la primera")
    igual(ADMIN.fila(cola, pedido), None, "mientras la pueda cambiar, el administrador no la ve")
    sin_reglas("UPDATE orders SET receipt_retry_until = now() - interval '1 second' WHERE id = %s", pedido)
    rechaza("AP001", lambda: enviar_captura(ana, pedido), "cambiar la captura cuando ya pasó el tiempo")
    igual(ADMIN.fila(cola, pedido), (numero, 0, False), "el administrador ve el número que escribió el cliente")

    # El mismo número en dos pedidos se señala, también si ya se validó uno. No se rechaza: puede que el equivocado sea el otro.
    repetido = apartar(eva, tienda)
    enviar_captura(eva, repetido, numero=numero.lower().replace(" ", "-"))
    ya_no_cambia(repetido)
    igual((ADMIN.fila(cola, pedido)[2], ADMIN.fila(cola, repetido)[2]), (True, True), "un número repetido")
    rechaza("AP021", lambda: ADMIN.uno("SELECT fn_validate_deuna_payment(%s, %s)", pedido, numero), "validar sin confirmar un número que otro pedido también dice")
    ADMIN.uno("SELECT fn_validate_deuna_payment(%s, %s, TRUE)", pedido, numero)
    igual(estado(pedido), "VERIFIED", "validado")
    tercero = apartar(eva, tienda)
    rechaza("23505", lambda: enviar_captura(eva, tercero, captura=captura), "una captura de otro pedido")
    igual(enviar_captura(eva, tercero, numero=numero)[2], False, "después del error envía la correcta, y se recibe aunque su número ya se validó en otro")
    ya_no_cambia(tercero)
    igual(ADMIN.fila(cola, tercero), (numero, 0, True), "y se señala")
    rechaza("23505", lambda: ADMIN.uno("SELECT fn_validate_deuna_payment(%s, %s, TRUE)", tercero, numero), "validar dos pedidos con el mismo número, aunque lo confirme")
    ajeno, leo = "TX" + uuid.uuid4().hex[:12], con_compra(Tienda(2))
    mal_validado = pedir(con_compra(Tienda(2)), tienda, "DEUNA")
    ADMIN.uno("SELECT fn_validate_deuna_payment(%s, %s)", mal_validado, ajeno)      # el administrador copió el número de otra transferencia
    el_dueno = apartar(leo, tienda)
    enviar_captura(leo, el_dueno, numero=ajeno.lower())
    ya_no_cambia(el_dueno)
    igual(ADMIN.fila(cola, el_dueno), (ajeno.lower(), 0, True), "quien sí lo transfirió no se queda sin rastro")
    rechaza(("AP002", "42501"), lambda: dueno("UPDATE orders SET claimed_reference = 'OTRO' WHERE id = %s RETURNING id", tercero), "cambiar el número ya enviado")
    rechaza("AP007", lambda: enviar_captura(ana, pedir(ana, tienda)), "una captura para un pedido en efectivo")

    # El invitado hace lo mismo con su QR.
    qr = apartar(Quien(), tienda, columna="qr_token")
    ficha = "SELECT receipt_due_at > now(), receipt_sent FROM fn_guest_order(%s)"
    igual(Quien().fila(ficha, qr), (True, False), "el invitado ve hasta cuándo tiene")
    rechaza("AP010", lambda: enviar_captura(Quien(), qr="no-existe"), "un QR inventado")
    rechaza("AP010", lambda: enviar_captura(ana, qr=qr), "un estudiante con el QR de un invitado")
    igual(enviar_captura(Quien(), qr=qr)[2], False, "envía su captura con el QR")
    igual(Quien().fila(ficha, qr), (None, True), "y ve que ya llegó")


@seccion("Un pago nunca se queda sin rastro (CP-192)")
def _():
    with con_parametros(deuna_max_unpaid_holds=100):                     # la misma persona aparta muchas veces; el tope lo prueba CP-212
        capturas_y_vencimientos()


def capturas_y_vencimientos():
    tienda = Tienda(10)
    ana = con_compra(Tienda(2))
    pedido = apartar(ana, tienda, 2)
    TAREAS.filas(SOLTAR)
    igual(estado(pedido), "PENDING_VERIFICATION", "la tarea no toca lo que sigue vigente")
    vencer_apartado(pedido)
    TAREAS.filas(SOLTAR)
    TAREAS.filas(SOLTAR)
    igual(conexion(DUENO).execute("SELECT status::text, cancel_reason::text FROM orders WHERE id = %s", (pedido,)).fetchone(), ("CANCELLED", "NOT_PAID"), "venció")
    igual((tienda.stock(), faltas(ana)), (10, 0), "vuelve el stock y no cuenta una falta")
    igual(ADMIN.fila(POR_DEVOLVER, pedido), None, "sin captura no hay nada que devolver")

    # Transfirió, pero la captura llegó tarde: el pedido no revive y el dinero queda por revisar.
    igual(enviar_captura(ana, pedido)[2], True, "la captura tardía se recibe")
    igual((estado(pedido), tienda.stock()), ("CANCELLED", 10), "el pedido no revive")
    igual(ADMIN.fila(POR_DEVOLVER, pedido), (True,), "entra en devoluciones, señalada como tardía")
    igual(ADMIN.uno("SELECT count(*) FROM fn_receipts_to_purge(1000) x WHERE x.order_id = %s", pedido), 0, "su captura no se borra mientras tanto")
    ADMIN.uno("SELECT fn_register_refund(%s, 'DEV-1')", pedido)
    igual(ADMIN.fila(POR_DEVOLVER, pedido), None, "al devolver, sale")
    # Tardía y con un número que ya se validó en otro pedido: también queda, señalada para no devolver dos veces la misma transferencia.
    numero, validado, repetido = "TX" + uuid.uuid4().hex[:12], pedir(ana, tienda, "DEUNA"), apartar(ana, tienda)
    ADMIN.uno("SELECT fn_validate_deuna_payment(%s, %s)", validado, numero)
    vencer_apartado(repetido)
    TAREAS.filas(SOLTAR)
    igual(enviar_captura(ana, repetido, numero=numero)[2], True, "una captura tardía con un número ya validado se recibe")
    senal = "SELECT reference_repeated FROM vw_admin_pending_refunds WHERE order_id = %s"
    igual(ADMIN.uno(senal, repetido), True, "y el administrador ve que el número es de otro pedido")
    # Si el administrador dice que no llegó, todavía puede reclamar.
    otro = apartar(ana, tienda)
    vencer_apartado(otro)
    TAREAS.filas(SOLTAR)
    enviar_captura(ana, otro)
    igual(ADMIN.uno(senal, otro), False, "un número que nadie más usó no se señala")
    ADMIN.uno("SELECT fn_mark_payment_missing(%s, 'No está en la cuenta', FALSE)", otro)
    igual(ana.uno("SELECT status::text FROM fn_open_receipt_claim(%s, 'TX-9', 'Sí pagué')", otro), "OPEN", "reclamar por una captura tardía")
    # Un invitado, igual; y pasados los días, hay que hablar con el administrador.
    qr = apartar(Quien(), tienda, columna="qr_token")
    de_invitado = dueno("SELECT id FROM orders WHERE qr_token = %s", qr)
    vencer_apartado(de_invitado)
    TAREAS.filas(SOLTAR)
    sin_reglas("UPDATE orders SET cancelled_at = now() - interval '8 days' WHERE id = %s", de_invitado)
    rechaza("AP012", lambda: enviar_captura(Quien(), qr=qr), "una captura 8 días después")
    sin_reglas("UPDATE orders SET cancelled_at = now() - interval '6 days' WHERE id = %s", de_invitado)
    igual(enviar_captura(Quien(), qr=qr)[2], True, "a los 6 días todavía se recibe")
    igual(ADMIN.fila(POR_DEVOLVER, de_invitado), (True,), "y queda por devolver")

    # Quien aparta puede arrepentirse mientras no envíe la captura.
    libre = apartar(ana, tienda)
    ana.uno("SELECT fn_cancel_order(%s)", libre)
    igual(ADMIN.fila(POR_DEVOLVER, libre), None, "anular lo apartado no deja una devolución")
    igual(enviar_captura(ana, libre)[2], True, "si en realidad ya había transferido, su captura también se recibe")
    enviado = apartar(ana, tienda)
    enviar_captura(ana, enviado)
    rechaza("AP010", lambda: ana.uno("SELECT fn_cancel_order(%s)", enviado), "anular después de enviarla")

    # La captura y el vencimiento a la vez: gane quien gane, el pago queda con su captura en algún lado.
    carrera = Tienda(100)
    for vuelta in range(12):
        quien = con_compra(Tienda(2))
        pedido = apartar(quien, carrera)
        vencer_apartado(pedido)
        salidas = a_la_vez(4, lambda i, c: enviar_captura(quien, pedido, captura="a" * 63 + format(vuelta, "x"), con=c[COMUN]) if i % 2 else TAREAS.filas(SOLTAR, con=c[PANEL]))
        a_tiempo = ADMIN.uno("SELECT count(*) FROM vw_admin_pending_verifications WHERE order_id = %s", pedido)
        tarde = ADMIN.uno("SELECT count(*) FROM vw_admin_pending_refunds WHERE order_id = %s", pedido)
        if a_tiempo + tarde != 1 or [s for s in salidas if isinstance(s, str)]:
            ver(False, f"una captura que llega justo al vencer: {a_tiempo} por validar, {tarde} por devolver, {salidas}")
    ver(True, "12 capturas que llegan justo al vencer")


@seccion("Capturas que esperan al administrador (CP-193)")
def _():
    contar = lambda quien=TAREAS: quien.fila("SELECT * FROM fn_receipts_waiting()")
    base = contar()
    tienda, lejos = Tienda(20), Tienda(20, dias=3)
    ana = con_compra(Tienda(2))
    apartar(ana, tienda)
    igual(contar(), base, "un apartado sin captura no cuenta")
    with con_parametros(max_preorder_days=7, deuna_max_unpaid_holds=10):
        cerca, despues = apartar(ana, tienda), apartar(ana, lejos)
    enviar_captura(ana, cerca), enviar_captura(ana, despues)
    igual(contar(), base, "mientras se puedan cambiar, tampoco")
    ya_no_cambia(cerca, despues)
    igual((contar()[0] - base[0], contar()[2] - base[2]), (2, 0), "dos esperan, y todavía no urgen")
    sin_reglas("UPDATE orders SET receipt_sent_at = now() - interval '11 minutes' WHERE id = ANY (%s)", [cerca, despues])
    igual((contar(ADMIN)[0] - base[0], contar(ADMIN)[2] - base[2]), (2, 1), "a los 11 minutos urge la del turno de hoy, no la de otro día")
    antes = parametro("receipt_alert_minutes", 0)
    igual(contar()[2], 0, "con 0 no se avisa")
    parametro("receipt_alert_minutes", antes)
    rechaza("AP010", lambda: contar(Quien(ana.id, PANEL)), "un estudiante")
    rechaza("42501", lambda: contar(ana), "el canal común")
    igual(TAREAS.uno("SELECT count(*) FROM fn_admin_alert_recipients()"), 1, "la tarea sabe a quién escribir")


@seccion("El tope de las cuentas nuevas, el primer día (CP-194)")
def _():
    antes = parametro("unproven_cap_from_buyers", 3)
    try:
        tienda = Tienda(20)
        for _ in range(14):
            pedir(estudiante(), tienda)
        igual(tienda.stock(), 6, "sin clientes todavía, las cuentas nuevas apartan más del 60 %")
        for _ in range(6):
            pedir(Quien(), tienda, "DEUNA") if tienda.stock() > 0 else None
        igual(tienda.stock(), 0, "y los invitados, dentro de su 30 %")
        tienda = Tienda(23)
        clientes = [con_compra(tienda) for _ in range(2)]
        for _ in range(13):
            pedir(estudiante(), tienda)
        igual(tienda.stock(), 8, "con 2 clientes, todavía no rige")
        entregar(tienda, pedir(clientes[0], tienda))
        pedir(estudiante(), tienda)
        ver(True, "dos compras de la misma persona cuentan una vez")
        con_compra(tienda)
        rechaza("AP013", lambda: pedir(estudiante(), tienda), "con el tercer cliente, el resto se guarda para ellos")
        igual(estado(pedir(clientes[1], tienda)), "PENDING_CASH", "que sí pueden pedir")
        rechaza("AP013", lambda: pedir(estudiante(), Tienda(50), cantidad=4), "el tope de cada cuenta rige siempre")
    finally:
        parametro("unproven_cap_from_buyers", antes)


@seccion("Confirmar en una sesión no habilita otra (CP-195)")
def _():
    ana = estudiante()
    regalar = lambda quien: quien.uno("SELECT fn_coin_admin_adjust(%s, 1, 'Prueba', 'ADMIN_GRANT')", ana.id)
    viejo = Quien(ADMIN.id, PANEL, con_sesion(ADMIN).sesion)               # el panel que quedó abierto en la escuela
    sin_reglas("UPDATE login_attempts SET created_at = created_at - interval '1 hour' WHERE user_id = %s", ADMIN.id)
    ingresar_admin()                                                     # el dueño entra en su casa y confirma su PIN
    regalar(ADMIN)
    ver("Google" in rechaza("AP018", lambda: regalar(viejo), "el panel viejo, con el dueño recién ingresado en otro equipo"), "le pide ingresar")
    rechaza("AP018", lambda: regalar(Quien(ADMIN.id, PANEL)), "sin decir desde qué sesión")
    rechaza("AP018", lambda: regalar(Quien(ADMIN.id, PANEL, uuid.uuid4())), "desde una sesión inventada")
    rechaza("AP018", lambda: regalar(Quien(ADMIN.id, PANEL, con_sesion(ana).sesion)), "desde la sesión de otra persona")
    # Quien está frente al panel puede tocar «Entrar con Google», pero no sabe el PIN.
    intruso = con_sesion(ADMIN)
    ver("PIN" in rechaza("AP018", lambda: regalar(intruso), "recién ingresado y sin el PIN"), "le pide el PIN")
    igual(intruso.fila("SELECT has_pin, step_up_until FROM fn_wallet_security_status(%s)", ADMIN.id), (True, None), "el PIN confirmado en otro equipo no sale como suyo")
    igual((intruso.uno("SELECT fn_auth_my_recent_login()"), viejo.uno("SELECT fn_auth_my_recent_login()")), (True, False), "quién ingresó hace poco")
    rechaza("AP018", lambda: intruso.uno("SELECT fn_auth_set_pin(%s, %s)", ADMIN.id, HASH), "cambiar el PIN sin confirmar el actual")
    correo = dueno("SELECT email FROM users WHERE id = %s", ADMIN.id)
    igual(PUERTA.uno("SELECT token FROM fn_auth_request_link(%s, 'PIN_RESET')", correo), None, "el PIN de un administrador no se recupera por correo")
    rechaza("AP010", lambda: intruso.uno("SELECT fn_admin_clear_pin(%s)", ADMIN.id), "quitarse el PIN")
    fallar = "SELECT attempts_left, locked, unlock_token FROM fn_auth_register_pin_failure(%s)"
    igual([intruso.fila(fallar, ADMIN.id) for _ in range(4)], [(2, False, None), (1, False, None), (0, True, None), (0, True, None)], "tres PIN equivocados")
    rechaza("AP010", lambda: intruso.uno("SELECT fn_admin_unlock_credentials(%s)", ADMIN.id), "desbloquearse a sí mismo")
    ver("minutos" in rechaza("AP019", lambda: ADMIN.uno("SELECT fn_auth_register_pin_success(%s)", ADMIN.id), "el PIN correcto durante el bloqueo"), "dice cuánto esperar")
    rechaza("AP019", lambda: regalar(ADMIN), "y las operaciones delicadas")
    sin_reglas("UPDATE user_credentials SET pin_locked_at = now() - interval '16 minutes' WHERE user_id = %s", ADMIN.id)
    igual(ADMIN.fila("SELECT status, attempts_left FROM fn_auth_pin_material(%s)", ADMIN.id), ("OK", 3), "a los 15 minutos se levanta solo")
    igual(intruso.fila(fallar, ADMIN.id), (2, False, None), "y se cuenta desde cero")
    ingresar_admin()
    regalar(ADMIN)
    sin_reglas("UPDATE user_sessions SET revoked_at = now(), revoke_reason = 'LOGOUT_ALL' WHERE family_id = %s", ADMIN.sesion)
    rechaza("AP018", lambda: regalar(ADMIN), "con la sesión cerrada, aunque su JWT siga vigente")
    ingresar_admin()

    # Otro administrador le quita el PIN a quien lo olvidó; el propietario de la base, al único que haya.
    leo = estudiante()
    con_sesion(leo).uno("SELECT fn_auth_set_pin(%s, %s)", leo.id, HASH)
    ADMIN.uno("SELECT id FROM fn_admin_set_user_role(%s, 'ADMIN')", leo.id)
    igual(dueno("SELECT pin_hash FROM user_credentials WHERE user_id = %s", leo.id), None, "al ascender pierde el PIN de estudiante")
    jefe = con_sesion(leo)
    ver("Crea" in rechaza("AP018", lambda: regalar(jefe), "un administrador que no ha creado su PIN"), "le pide crearlo")
    jefe.uno("SELECT fn_auth_set_pin(%s, %s)", leo.id, HASH)
    rechaza("AP018", lambda: regalar(jefe), "crearlo no es confirmarlo")
    jefe.uno("SELECT fn_auth_register_pin_success(%s)", leo.id)
    regalar(jefe)
    ADMIN.uno("SELECT fn_admin_clear_pin(%s)", leo.id)
    rechaza("AP018", lambda: regalar(jefe), "con el PIN quitado")
    rechaza("AP007", lambda: ADMIN.uno("SELECT fn_admin_clear_pin(%s)", ana.id), "quitarle el PIN a un estudiante")
    rechaza("AP010", lambda: Quien(ana.id, PANEL).uno("SELECT fn_admin_clear_pin(%s)", leo.id), "un estudiante")
    dueno("SELECT fn_admin_clear_pin(%s)", ADMIN.id)
    igual(dueno("SELECT count(*) FROM audit_log WHERE action = 'PIN_CLEARED' AND subject_user_id = %s", ADMIN.id), 1, "el propietario, y queda en la bitácora")
    ingresar_admin()                                                     # crea otra vez el suyo
    ADMIN.uno("SELECT id FROM fn_admin_set_user_role(%s, 'STUDENT')", leo.id)

    # El PIN de la billetera tampoco pasa de un teléfono a otro.
    tienda, eva = Tienda(50), estudiante(monedas=20)
    uno, dos = con_sesion(eva), con_sesion(eva)
    uno.uno("SELECT fn_auth_set_pin(%s, %s)", eva.id, HASH)
    uno.uno("SELECT fn_auth_register_pin_success(%s)", eva.id)
    rechaza("AP018", lambda: pedir(Quien(eva.id, COMUN, dos.sesion), tienda, "STORE_COIN", 6), "un pago alto desde el otro teléfono")
    # Tampoco pagando de a poco: mientras dura esa confirmación, el otro teléfono sigue sumando lo gastado en el día.
    otro = Quien(eva.id, COMUN, dos.sesion)
    pedido = pedir(otro, tienda, "STORE_COIN", 5)
    igual(estado(pedido), "VERIFIED", "hasta 5 TC no hace falta")
    rechaza("AP018", lambda: pedir(otro, tienda, "STORE_COIN", 1), "un pago chico más, con el PIN confirmado en el primero")
    igual(estado(pedir(Quien(eva.id, COMUN, uno.sesion), tienda, "STORE_COIN", 6)), "VERIFIED", "desde el que confirmó, sí")
    tienda.caja()
    entregar(tienda, pedido)                                             # solo caben 3 pedidos abiertos
    sin_reglas("UPDATE coin_ledger SET created_at = created_at - interval '2 minutes' WHERE user_id = %s", eva.id)
    sin_reglas("UPDATE user_credentials SET step_up_until = now() - interval '1 minute' WHERE user_id = %s", eva.id)
    igual(estado(pedir(otro, tienda, "STORE_COIN", 5)), "VERIFIED", "cuando esa confirmación termina, la suma vuelve a empezar para todos")
    rechaza("AP018", lambda: pedir(otro, tienda, "STORE_COIN", 1), "y otra vez hasta 5 TC")


@seccion("Anular con el turno empezado (CP-200)")
def _():
    # Apartar todo el recreo y anular al final no costaba nada: el producto ya no le servía a nadie.
    faltas = lambda quien: dueno("SELECT fn_missed_pickups(%s)", quien.id)
    anular = lambda quien, cual: quien.uno("SELECT status::text FROM fn_cancel_order(%s)", cual)
    pasar_gracia = lambda *cuales: sin_reglas("UPDATE orders SET free_cancel_until = now() - interval '1 second' WHERE id = ANY (%s)", list(cuales))
    tienda = Tienda(100)
    tienda.caja()
    ana = estudiante()
    recien = pedir(ana, tienda)
    igual(dueno("SELECT free_cancel_until BETWEEN now() + interval '110 seconds' AND now() + interval '2 minutes' FROM orders WHERE id = %s", recien), True,
          "con el turno empezado hay 2 minutos para arrepentirse")
    igual((anular(ana, recien), faltas(ana)), ("CANCELLED", 0), "dentro de esos 2 minutos no es una falta")
    tarde = pedir(ana, tienda, cantidad=3)
    antes = tienda.stock()
    pasar_gracia(tarde)
    igual((anular(ana, tarde), faltas(ana), tienda.stock() - antes), ("CANCELLED", 1, 3), "después sí, y el producto vuelve igual")
    igual(ADMIN.fila("SELECT late_cancelled_at = cancelled_at, cancel_reason::text FROM vw_admin_orders_audit WHERE order_id = %s", tarde),
          (True, "CUSTOMER_REQUEST"), "la auditoría lo dice")
    igual(ana.uno("SELECT missed_pickups FROM vw_user_game_profile WHERE user_id = %s", ana.id), 1, "y ella lo ve en su perfil")
    segundo = pedir(ana, tienda)
    pasar_gracia(segundo)
    anular(ana, segundo)
    rechaza("AP003", lambda: pedir(ana, tienda), "a la segunda, 30 días sin efectivo")
    igual(dueno("SELECT abandoned_orders_count FROM users WHERE id = %s", ana.id), 2, "se cuentan las dos")
    ADMIN.uno("SELECT id FROM fn_unblock_user(%s)", ana.id)
    igual(faltas(ana), 0, "desbloquear también borra estas")

    # Antes del turno, para otro día, si lo anula el personal o si nadie abrió la caja: no es culpa de nadie.
    manana = Tienda(20, dias=1)
    with con_anticipacion():
        futuro = pedir(ana, manana)
    igual(dueno("SELECT o.free_cancel_until = (o.service_date + s.start_time) AT TIME ZONE fn_app_tz() FROM orders o JOIN schedules s ON s.id = o.schedule_id"
                " WHERE o.id = %s", futuro), True, "antes del turno, hasta que empiece")
    anular(ana, futuro)
    sin_producto = pedir(ana, tienda)
    pasar_gracia(sin_producto)
    ADMIN.uno("SELECT status FROM fn_cancel_order(%s, 'OUT_OF_STOCK')", sin_producto)
    del_admin = pedir(ana, tienda)
    pasar_gracia(del_admin)
    ADMIN.uno("SELECT status FROM fn_cancel_order(%s, 'ADMIN')", del_admin)
    cerrada = Tienda(5)
    sin_atencion = pedir(ana, cerrada)
    pasar_gracia(sin_atencion)
    anular(ana, sin_atencion)
    gorra = comprar_digital(ana, digital("Gorra", "AVATAR_ITEM", avatar_slot="HAT", avatar_asset_key="gorra_" + uuid.uuid4().hex[:8]), "CASH", tienda)
    pasar_gracia(gorra)
    anular(ana, gorra)
    monedas = estudiante(monedas=3)
    con_monedas = pedir(monedas, tienda, "STORE_COIN")
    anular(monedas, con_monedas)
    igual((faltas(ana), faltas(monedas)), (0, 0), "nada de eso es una falta")

    # Si el turno cambia de hora, cambia el plazo. Y lo decide la base: el estudiante no lo puede tocar.
    with con_anticipacion():
        futuro = pedir(ana, manana)
    ADMIN.filas("UPDATE schedules SET start_time = '05:00' WHERE id = %s", manana.turno)
    igual(dueno("SELECT (free_cancel_until AT TIME ZONE fn_app_tz())::time::text FROM orders WHERE id = %s", futuro), "05:00:00", "mover el turno mueve el plazo")
    rechaza(("AP002", "42501"), lambda: ana.filas("UPDATE orders SET free_cancel_until = now() + interval '1 day' WHERE id = %s", futuro), "alargar su plazo")
    rechaza("AP002", lambda: dueno("UPDATE orders SET late_cancelled_at = NULL WHERE id = %s RETURNING id", tarde), "borrar una falta de un pedido cerrado")

    # A la vez que la tarea lo vence: una sola falta.
    leo = estudiante()
    disputado = pedir(leo, tienda)
    pasar_gracia(disputado)
    a_la_vez(4, lambda i, c: anular_con(leo, disputado, c[COMUN]))
    igual((faltas(leo), dueno("SELECT abandoned_orders_count FROM users WHERE id = %s", leo.id)), (1, 1), "anular 4 veces a la vez es una falta")


def anular_con(quien, pedido, con):
    return quien.uno("SELECT status::text FROM fn_cancel_order(%s)", pedido, con=con)


@seccion("Nadie se lleva todo (CP-201)")
def _():
    # El ejemplo del negocio: de 10 chupetes, la primera compra lleva 6; los 4 que quedan son el 100 % para la siguiente.
    libre = lambda quien, donde: quien.uno("SELECT units FROM fn_reservable_units(%s)", donde.carrito)
    tienda, usado = Tienda(10), Tienda(100)
    ana, eva, leo, sol = (con_compra(usado, monedas=100) for _ in range(4))
    igual(libre(ana, tienda), 6, "el catálogo ofrece 6 de 10")
    texto = rechaza("AP013", lambda: pedir(ana, tienda, cantidad=7), "7 de 10")
    ver("hasta 6" in texto and "Agua" in texto, "el mensaje dice cuántas puede llevar")
    pedir(ana, tienda, cantidad=6)
    igual((tienda.stock(), libre(ana, tienda), libre(eva, tienda)), (4, 0, 3), "quedan 4: para otra persona, 3; para ella, ninguna")
    texto = rechaza("AP013", lambda: pedir(ana, tienda, "STORE_COIN", 1), "completar los 10 en otro pedido, con otro medio de pago")
    ver("Ya apartaste" in texto, "el mensaje dice por qué")
    pedir(eva, tienda, "STORE_COIN", 3)
    igual(libre(leo, tienda), 1, "la última unidad sí se vende")
    pedir(leo, tienda, "DEUNA", 1)
    igual(tienda.stock(), 0, "se vendió todo, entre tres personas")
    rechaza("AP008", lambda: pedir(sol, tienda, cantidad=1), "cuando no queda nada, es falta de stock")

    # Dos líneas del mismo producto y agregar después suman lo mismo; quitar o anular lo devuelve.
    otra = Tienda(10)
    rechaza("AP013", lambda: pedir(ana, otra, "DEUNA", lineas=[linea(otra.producto, 4), linea(otra.producto, 3)]), "7 en dos líneas")
    igual(otra.stock(), 10, "el pedido rechazado no reserva nada")
    pedido = pedir(eva, otra, cantidad=5)                                # el suyo de antes fue con TiendaCoin
    rechaza("AP013", lambda: eva.uno("SELECT status FROM fn_add_order_item(%s, %s::jsonb)", pedido, json.dumps(linea(otra.producto, 2))), "agregar 2 a los 5")
    eva.uno("SELECT status FROM fn_add_order_item(%s, %s::jsonb)", pedido, json.dumps(linea(otra.producto, 1)))
    igual(libre(eva, otra), 0, "con 6 de 10 llegó a su máximo")
    eva.uno("SELECT status FROM fn_cancel_order(%s)", pedido)
    igual(libre(eva, otra), 6, "al anular recupera su parte")

    # Un premio no cuenta, la venta directa del carrito tampoco, y con 100 no hay límite.
    ADMIN.uno("SELECT fn_admin_grant_reward(%s, %s, 1, 'Prueba')", sol.id, otra.producto)
    premio = dueno("SELECT id FROM user_rewards WHERE user_id = %s AND status = 'AVAILABLE'", sol.id)
    pedir(sol, otra, lineas=[{"product_id": str(otra.producto), "quantity": 1, "reward_id": str(premio)}])
    igual(libre(sol, otra), 6, "de los 9 que quedan, 6: el premio no le resta")
    caja = otra.caja()
    vendedor(otra.carrito).filas("SELECT * FROM fn_register_direct_sale(%s, %s::jsonb, 'todo')", caja, json.dumps([{"product_id": str(otra.producto), "quantity": 9}]))
    igual(otra.stock(), 0, "en el carrito se vende lo que haya")
    antes = parametro("person_stock_pct", 100)
    entero = Tienda(10)
    pedir(ana, entero, "DEUNA", 10)
    igual(entero.stock(), 0, "con 100 no hay límite")
    parametro("person_stock_pct", antes)

    # A la vez: desde tres teléfonos tampoco se pasa.
    carrera = Tienda(10)
    tres = con_compra(usado)
    salidas = a_la_vez(3, lambda i, c: pedir(tres, carrera, "DEUNA", 3, con=c[COMUN]))
    igual((sum(not isinstance(s, str) for s in salidas), salidas.count("AP013"), carrera.stock()), (2, 1, 4), "la misma persona en tres teléfonos")


@seccion("Cambiar una captura equivocada (CP-202)")
def _():
    tienda = Tienda(100)
    ana, eva = con_compra(tienda), con_compra(tienda)
    fila = lambda cual: conexion(DUENO).execute("SELECT receipt_image_url, receipt_sha256, claimed_reference, receipt_retry_until > now(), discarded_receipt_url,"
                                                " receipt_sent_at FROM orders WHERE id = %s", (cual,)).fetchone()
    cola = "SELECT claimed_reference FROM vw_admin_pending_verifications WHERE order_id = %s"
    pedido, foto_del_perro, buena = apartar(ana, tienda), una_huella(), una_huella()
    primera = enviar_captura(ana, pedido, captura=foto_del_perro, numero="TX-MAL")
    llego = fila(pedido)
    igual((llego[3], llego[4], primera[3]), (True, None, None), "puede cambiarla")
    igual(ADMIN.uno(cola, pedido), None, "mientras tanto no está en la cola")
    for que, texto in (("SELECT fn_validate_deuna_payment(%s, 'TX-MAL', TRUE)", "validarla"), ("SELECT fn_reject_deuna_receipt(%s, TRUE)", "rechazarla")):
        ver("todavía puede cambiar" in rechaza("AP001", lambda: ADMIN.uno(que, pedido), texto + " mientras se puede cambiar"), "el mensaje dice por qué")
    igual(ana.uno("SELECT fn_receipt_expected(%s, %s)", buena, pedido), True, "se espera otra")
    segunda = enviar_captura(ana, pedido, captura=buena, numero="TX-BIEN")
    ahora = fila(pedido)
    igual((ahora[0], ahora[1], ahora[2], ahora[3], ahora[4]), (segunda[1], buena, "TX-BIEN", None, primera[1]), "queda la segunda, y la primera por borrar")
    igual((segunda[3], ahora[5] == llego[5]), (primera[1], True), "Java sabe cuál borrar, y conserva su lugar en la cola")
    igual(ADMIN.uno(cola, pedido), "TX-BIEN", "ya la ve el administrador, sin esperar más")
    rechaza("AP001", lambda: enviar_captura(ana, pedido), "una tercera")
    igual(dueno("SELECT detail ->> 'previous_sha256' FROM audit_log WHERE action = 'RECEIPT_REPLACED' AND subject_user_id = %s", ana.id), foto_del_perro, "queda en la bitácora")

    # Lo que falta borrar no se pierde aunque Cloudinary no responda, y solo se olvida la que se borró.
    igual(TAREAS.fila("SELECT * FROM fn_admin_discarded_receipts() WHERE order_id = %s", pedido), (pedido, primera[1]), "la tarea sabe cuál falta borrar")
    ana.filas("SELECT fn_forget_discarded_receipt(%s, 'https://img.invalid/otra')", pedido)
    igual(fila(pedido)[4], primera[1], "con otra dirección no se olvida")
    ana.filas("SELECT fn_forget_discarded_receipt(%s, %s)", pedido, primera[1])
    igual(fila(pedido)[4], None, "borrada")
    rechaza("42501", lambda: ana.filas("SELECT * FROM fn_admin_discarded_receipts()"), "un estudiante pide las capturas por borrar")

    # La imagen equivocada pudo ser la de otro pedido suyo: ahí sí sirve.
    otro = apartar(ana, tienda)
    igual(enviar_captura(ana, otro, captura=foto_del_perro, numero="TX-OTRO")[2], False, "la huella que se cambió queda libre")
    # Solo el número: la misma captura no se sube otra vez.
    igual(ana.uno("SELECT fn_receipt_expected(%s, %s)", foto_del_perro, otro), False, "no hay que subirla de nuevo")
    igual(enviar_captura(ana, otro, captura=foto_del_perro, numero="TX-OTRO-2")[3], None, "corregir solo el número no descarta la imagen")
    igual((fila(otro)[2], fila(otro)[3]), ("TX-OTRO-2", None), "y gasta su intento")
    igual(enviar_captura(ana, otro, captura=foto_del_perro, numero="TX-OTRO-3")[0], otro, "repetir ya no cambia nada")
    igual(fila(otro)[2], "TX-OTRO-2", "ni el número")

    # Fuera de tiempo, ajena, de invitado y tardía.
    lento = apartar(eva, tienda)
    enviar_captura(eva, lento)
    ya_no_cambia(lento)
    rechaza("AP001", lambda: enviar_captura(eva, lento), "pasados los 2 minutos")
    rechaza("AP010", lambda: enviar_captura(ana, lento), "cambiar la de otra persona")
    rechaza("23505", lambda: cambiar_por(eva, tienda, buena), "cambiarla por la captura de otro pedido")
    qr = apartar(Quien(), tienda, columna="qr_token")
    enviar_captura(Quien(), qr=qr)
    igual(Quien().uno("SELECT receipt_retry_until > now() FROM fn_guest_order(%s)", qr), True, "el invitado ve hasta cuándo puede cambiarla")
    ver(enviar_captura(Quien(), qr=qr)[3] is not None, "y la cambia con su QR")
    igual(Quien().uno("SELECT receipt_retry_until FROM fn_guest_order(%s)", qr), None, "una sola vez")
    tardia = apartar(eva, tienda)
    vencer_apartado(tardia)
    TAREAS.filas("CALL sp_expire_receipt_holds()")
    igual(enviar_captura(eva, tardia)[2], True, "una que llega tarde")
    rechaza("AP001", lambda: enviar_captura(eva, tardia), "no se cambia: ya está en devoluciones, y se aclara con un reclamo")
    antes = parametro("receipt_retry_minutes", 0)
    firme = apartar(eva, tienda)
    enviar_captura(eva, firme, numero="TX-FIRME")
    igual((ADMIN.uno(cola, firme), fila(firme)[3]), ("TX-FIRME", None), "con 0 llega directo a la cola")
    parametro("receipt_retry_minutes", antes)

    # A la vez: un solo cambio.
    doble = apartar(con_compra(tienda), tienda)
    dueno_doble = Quien(dueno("SELECT user_id FROM orders WHERE id = %s", doble))
    enviar_captura(dueno_doble, doble)
    salidas = a_la_vez(5, lambda i, c: enviar_captura(dueno_doble, doble, con=c[COMUN]))
    igual((sum(not isinstance(s, str) for s in salidas), salidas.count("AP001")), (1, 4), "cinco cambios a la vez")


def cambiar_por(quien, tienda, captura):
    pedido = apartar(quien, tienda)
    enviar_captura(quien, pedido)
    return enviar_captura(quien, pedido, captura=captura)


@seccion("Corregir una validación equivocada (CP-203)")
def _():
    tienda = Tienda(100)
    numero = lambda: "TX" + uuid.uuid4().hex[:12]
    valida = lambda cual, ref, seguro=False: ADMIN.uno("SELECT status::text FROM fn_validate_deuna_payment(%s, %s, %s)", cual, ref, seguro)
    corrige = lambda cual, nota="Era el pago de otro", ref=None, quien=ADMIN: quien.uno("SELECT status::text FROM fn_admin_fix_validation(%s, %s, %s)", cual, nota, ref)

    def con_captura(ref):
        quien = con_compra(tienda)
        cual = apartar(quien, tienda)
        enviar_captura(quien, cual, numero=ref)
        ya_no_cambia(cual)
        return quien, cual

    suyo, ajeno = numero(), numero()
    (ana, de_ana), (beto, de_beto) = con_captura(suyo), con_captura(ajeno)
    texto = rechaza("AP021", lambda: valida(de_ana, ajeno), "validar a Ana con el número que escribió Beto")
    ver(dueno("SELECT order_code FROM orders WHERE id = %s", de_beto) in texto, "el mensaje dice de qué pedido es")
    rechaza("AP021", lambda: valida(de_ana, numero()), "con un número que no escribió nadie")
    igual(estado(de_ana), "PENDING_VERIFICATION", "nada cambia hasta confirmarlo")
    igual(valida(de_ana, ajeno, True), "VERIFIED", "al confirmar se valida igual")
    rechaza("23505", lambda: valida(de_beto, ajeno), "y el pago de Beto ya no se puede validar")

    # Se corrige: Ana vuelve a la cola y Beto recupera su pago.
    rechaza("AP013", lambda: corrige(de_ana, "  "), "corregir sin decir por qué")
    rechaza("AP010", lambda: corrige(de_ana, quien=Quien(ana.id, PANEL)), "que lo corrija la estudiante")
    rechaza("42501", lambda: corrige(de_ana, quien=ana), "por el canal común")
    rechaza("AP018", lambda: corrige(de_ana, quien=Quien(ADMIN.id, PANEL)), "sin ingreso reciente ni PIN")
    igual(corrige(de_ana), "PENDING_VERIFICATION", "vuelve a la cola")
    igual(conexion(DUENO).execute("SELECT deuna_reference, validated_at, validated_by, validation_fixed_at IS NOT NULL, pickup_until > now() + interval '59 minutes'"
                                  " FROM orders WHERE id = %s", (de_ana,)).fetchone(), (None, None, None, True, True), "como si no se hubiera validado, con tiempo para resolverlo")
    igual(ADMIN.uno("SELECT claimed_reference FROM vw_admin_pending_verifications WHERE order_id = %s", de_ana), suyo, "con el número que ella escribió")
    igual((valida(de_beto, ajeno), valida(de_ana, suyo)), ("VERIFIED", "VERIFIED"), "cada uno con su pago")
    igual(dueno("SELECT array_agg(to_status::text ORDER BY id) FROM order_status_history WHERE order_id = %s", de_ana),
          ["PENDING_VERIFICATION", "VERIFIED", "PENDING_VERIFICATION", "VERIFIED"], "la historia cuenta los cuatro pasos")
    igual(dueno("SELECT detail ->> 'previous_reference' FROM audit_log WHERE action = 'VALIDATION_FIXED' AND subject_user_id = %s", ana.id), ajeno, "y la bitácora, el número anterior")

    # Solo el número: el pago sí era suyo.
    otro = numero()
    igual((corrige(de_ana, ref=otro), dueno("SELECT deuna_reference FROM orders WHERE id = %s", de_ana)), ("VERIFIED", otro), "sigue validado, con el número correcto")
    rechaza("23505", lambda: corrige(de_ana, ref=ajeno.lower()), "ponerle el de otro pedido")
    igual(entregar(tienda, de_ana), "DELIVERED", "se entrega")
    rechaza("AP001", lambda: corrige(de_ana), "lo entregado no vuelve a la cola")
    igual(corrige(de_ana, ref=suyo), "DELIVERED", "pero sí se corrige su número")

    # Uno que ya se había anulado deja de figurar como pagado: así no hay que inventar una devolución.
    _, tercero = con_captura(numero())
    valida(tercero, numero(), True)
    ADMIN.uno("SELECT status FROM fn_cancel_order(%s, 'ADMIN')", tercero)
    revision = "SELECT refund_check FROM vw_admin_pending_refunds WHERE order_id = %s"
    igual(ADMIN.uno(revision, tercero), "PAGO CONFIRMADO", "anulado y pagado")
    rechaza("AP001", lambda: ADMIN.uno("SELECT status FROM fn_mark_payment_missing(%s, 'No llegó', FALSE)", tercero), "no se podía descartar")
    corrige(tercero)
    igual(ADMIN.uno(revision, tercero), "REVISAR SI LLEGÓ EL DINERO", "corregido")
    ADMIN.uno("SELECT status FROM fn_mark_payment_missing(%s, 'No llegó', FALSE)", tercero)
    igual(ADMIN.uno(revision, tercero), None, "y ya se puede descartar")

    # Lo que no tiene una validación por corregir, y nadie más puede tocarla.
    rechaza("AP001", lambda: corrige(pedir(estudiante(), tienda)), "un pedido en efectivo")
    rechaza("AP001", lambda: corrige(con_captura(numero())[1]), "uno sin validar")
    _, devuelto = con_captura(numero())
    valida(devuelto, numero(), True)
    ADMIN.uno("SELECT status FROM fn_cancel_order(%s, 'ADMIN')", devuelto)
    ADMIN.uno("SELECT status FROM fn_register_refund(%s, 'REC-1')", devuelto)
    rechaza("AP001", lambda: corrige(devuelto), "uno con el dinero ya devuelto")
    rechaza(("AP002", "AP010"), lambda: dueno("UPDATE orders SET deuna_reference = 'X1' WHERE id = %s RETURNING id", de_beto), "cambiar el número por otro camino")
    rechaza(("AP002", "AP010"), lambda: dueno("UPDATE orders SET deuna_reference = 'X1', validation_fixed_at = now() WHERE id = %s RETURNING id", de_beto), "sin un administrador")


@seccion("Regalar pide el PIN y las cajas olvidadas (CP-204)")
def _():
    tienda, ana = Tienda(100), estudiante()
    sin_pin = Quien(ADMIN.id, PANEL)
    antes = dueno("SELECT count(*) FROM user_rewards WHERE user_id = %s", ana.id)
    for texto, orden, valores in (
        ("un producto", "SELECT fn_admin_grant_reward(%s, %s, 20, 'Regalo')", (ana.id, tienda.producto)),
        ("el Pase", "SELECT fn_admin_grant_pass(%s, 'Regalo')", (ana.id,)),
        ("puntos del ranking", "SELECT fn_admin_wallet_adjust(%s, 'POINTS', 10000, 'Regalo')", (ana.id,)),
        ("giros", "SELECT fn_admin_wallet_adjust(%s, 'SPINS', 5, 'Regalo')", (ana.id,)),
    ):
        rechaza("AP018", lambda: sin_pin.uno(orden, *valores), f"regalar {texto} con un panel abierto, sin ingreso reciente ni PIN")
    igual(dueno("SELECT count(*) FROM user_rewards WHERE user_id = %s", ana.id), antes, "no llegó nada")
    igual(ADMIN.uno("SELECT fn_admin_grant_reward(%s, %s, 1, 'Regalo')", ana.id, tienda.producto), True, "con el PIN, sí")

    olvidada, vende = tienda.caja(), vendedor(tienda.carrito)
    vender = lambda clave: vende.filas("SELECT * FROM fn_register_direct_sale(%s, %s::jsonb, %s)", olvidada, json.dumps([{"product_id": str(tienda.producto)}]), clave)
    igual(len(vender("hoy")), 1, "la caja de hoy vende")
    abiertas = "SELECT service_date FROM fn_admin_forgotten_cash_sessions() WHERE cart_name = %s"
    ADMIN.filas("UPDATE carts SET name = 'Carrito olvidado' WHERE id = %s", tienda.carrito)
    igual(TAREAS.uno(abiertas, "Carrito olvidado"), None, "la de un turno que no termina no es olvidada")
    sin_reglas("UPDATE cash_sessions SET service_date = service_date - 7 WHERE id = %s", olvidada)
    ver("ciérrala" in rechaza("AP012", lambda: vender("tarde"), "vender hoy en la caja de hace una semana"), "el mensaje dice qué hacer")
    igual(len(vender("hoy")), 1, "reintentar la que ya se registró responde igual")
    igual(TAREAS.uno(abiertas, "Carrito olvidado"), HOY - timedelta(days=7), "la tarea la encuentra")
    cerrar(olvidada, 1, quien=vende)
    igual(TAREAS.uno(abiertas, "Carrito olvidado"), None, "al cerrarla deja de avisar")
    rechaza("42501", lambda: ana.filas("SELECT * FROM fn_admin_forgotten_cash_sessions()"), "un estudiante")


@seccion("La cola no recorre la historia (CP-205)")
def _():
    # Con 60.000 pedidos ya cerrados, cada captura por revisar leía los 60.000. Otros 3.000 esperan a que los retiren. Se cuentan las páginas y no los segundos, que dependen del equipo.
    tienda, ana, fiel = Tienda(50), con_compra(Tienda(5)), estudiante()
    sin_reglas("INSERT INTO orders (user_id, cart_id, location_id, schedule_id, total_amount, payment_method, status, receipt_sha256, receipt_image_url,"
               " receipt_sent_at, claimed_reference, deuna_reference, validated_by, validated_at, dispatched_by, dispatched_at, pickup_code, pickup_until)"
               " SELECT %s, %s, %s, %s, 1, 'DEUNA', CASE WHEN n > 3000 THEN 'DELIVERED' ELSE 'VERIFIED' END::order_status_enum, encode(sha256(('viejo' || n)::bytea), 'hex'), 'https://img.invalid/' || n, now(), 'V-' || n, 'V-' || n,"
               " %s, now(), CASE WHEN n > 3000 THEN %s::uuid END, CASE WHEN n > 3000 THEN now() END, 'V' || n, now() + interval '1 hour'"
               " FROM generate_series(1, 63000) n", fiel.id, tienda.carrito, tienda.escuela, tienda.turno, ADMIN.id, ADMIN.id)
    viejos = "SELECT id FROM orders WHERE pickup_code LIKE 'V%%' AND claimed_reference LIKE 'V-%%' AND receipt_image_url LIKE 'https://img.invalid/%%'"
    sin_reglas("INSERT INTO order_items (order_id, product_id, product_name, unit_price) SELECT id, %s, 'Viejo', 1 FROM (" + viejos + ") v", tienda.producto)
    conexion(None).execute("ANALYZE orders, order_items")
    try:
        mia, repetida = apartar(ana, tienda), apartar(ana, tienda)
        enviar_captura(ana, mia, numero="UNICA-" + uuid.uuid4().hex[:8]), enviar_captura(ana, repetida, numero="v 777")
        ya_no_cambia(mia, repetida)
        cola = "SELECT * FROM vw_admin_pending_verifications"
        ver(leidas(cola) < 3000, f"la cola lee {leidas(cola)} páginas; la tabla tiene {dueno('SELECT relpages FROM pg_class WHERE relname = %s', 'orders')}")
        ver(leidas("SELECT * FROM vw_admin_pending_refunds LIMIT 50") < 6000, "las devoluciones, igual")
        pedir(estudiante(), tienda)
        ver(filas_de("order_items", "SELECT * FROM vw_vendor_active_orders") < 10000, "el panel del vendedor no lee las líneas de los pedidos viejos")
        ver(leidas("SELECT fn_missed_pickups(%s)" % f"'{fiel.id}'") < 50, "contar las faltas de quien compró todo eso, igual")
        por_id = "SELECT reference_repeated FROM vw_admin_pending_verifications WHERE order_id = %s"
        igual((ADMIN.uno(por_id, mia), ADMIN.uno(por_id, repetida)), (False, True), "y encuentra el número repetido")
    finally:
        sin_reglas("DELETE FROM order_items WHERE order_id IN (" + viejos + ")")
        sin_reglas("DELETE FROM orders WHERE id IN (" + viejos + ")")
        conexion(None).execute("VACUUM ANALYZE orders, order_items")


def explicar(consulta):
    """El plan de una consulta del administrador, ya ejecutada."""
    con = conectar(PANEL)
    con.execute("SELECT set_config('app.user_id', %s, false)", (str(ADMIN.id),))
    con.execute(consulta)                                              # la primera vez también lee el catálogo de la base
    plan = con.execute("EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) " + consulta).fetchone()[0][0]["Plan"]
    con.close()
    return plan


def leidas(consulta):
    """Páginas que toca, contando las de sus funciones."""
    plan = explicar(consulta)
    return plan["Shared Hit Blocks"] + plan["Shared Read Blocks"]


def filas_de(tabla, consulta):
    """Cuántas filas de esa tabla lee."""
    pasos, total = [explicar(consulta)], 0
    while pasos:
        paso = pasos.pop()
        pasos += paso.get("Plans", [])
        if paso.get("Relation Name") == tabla:
            total += paso["Actual Rows"] * paso["Actual Loops"]
    return total


@seccion("Los juegos devuelven una parte de lo comprado (CP-207)")
def _():
    encender("parejas")
    tienda = Tienda(200)
    facil = lambda quien: ronda(quien, cual="EASY")
    ana = con_compra(tienda, monedas=9)                                  # retiró 1,00 USD: 5 % son 0,05 USD, que son 0,045454 TC
    igual(puede_ganar(ana), 0.045454, "el 5 % de lo que compró, en monedas")
    dar_corazones(ana, 40)
    pagos = [facil(ana)["monedas"] for _ in range(11)]
    igual((round(sum(pagos), 6), pagos[8], pagos[9:]), (0.045454, 0.005, [0.000454, 0.0]), "gana hasta ahí, y después juega sin ganar")
    igual((puede_ganar(ana), facil(ana)["gana"]), (0.0, True), "la PWA lo sabe antes de jugar, y la victoria igual cuenta")
    igual(
        [float(x) for x in ana.fila("SELECT game_earned_today, game_daily_cap FROM vw_user_wallet WHERE user_id = %s", ana.id)],
        [0.045454, 0.045454],
        "y su billetera muestra ese tope, no el general",
    )

    # Qué compras cuentan: las que retiró y pagó con dinero. El Pase, no.
    entregar(tienda, pedir(ana, tienda, "STORE_COIN", 2))
    pendiente = pedir(ana, tienda, cantidad=2)
    igual(puede_ganar(ana), 0.0, "ni lo pagado con TiendaCoin ni lo que no ha retirado")
    entregar(tienda, pendiente)
    igual(puede_ganar(ana), 0.054546, "al retirar 2,00 USD más, vuelve a ganar: lo que falta para el tope del día")
    corazones_ = digital("Corazones", "DIGITAL_HEART", "1.00", digital_amount=3, game_code="parejas")
    leo = con_compra(tienda, monedas=1)
    validar(comprar_digital(leo, corazones_, "DEUNA"))
    igual(puede_ganar(leo), 0.090909, "lo digital pagado por transferencia también suma")
    temporada()
    validar(comprar_digital(leo, dueno("SELECT id FROM products WHERE type = 'PASS' AND is_active"), "DEUNA"))
    igual(puede_ganar(leo), 0.090909, "el Pase, no")

    # Los días que se miran: pasan la compra y lo ganado.
    hace = lambda quien, dias: sin_reglas("UPDATE orders SET dispatched_at = dispatched_at - make_interval(days => %s) WHERE user_id = %s", dias, quien.id)
    hace(leo, 29)
    igual(puede_ganar(leo), 0.090909, "a los 29 días todavía cuenta")
    hace(leo, 2)
    igual((puede_ganar(leo), facil(leo)["monedas"]), (0.0, 0.0), "a los 31, ya no")
    entregar(tienda, pedir(leo, tienda))
    igual(puede_ganar(leo), 0.045454, "y una compra nueva lo abre otra vez")
    antes = parametro("game_coin_spend_pct", "0")
    igual(puede_ganar(leo), 0.0, "con 0 % los juegos no dan monedas")
    parametro("game_coin_spend_pct", "100")
    igual(puede_ganar(leo), 0.1, "con 100 % manda el tope del día")
    parametro("game_coin_spend_pct", antes)
    rechaza("AP016", lambda: parametro("game_coin_spend_pct", "101"), "más de lo que compró")

    # En dos teléfonos no pasa del tope.
    eva = con_compra(tienda, monedas=1)
    dar_corazones(eva, 20)
    [facil(eva) for _ in range(9)]
    partida = empezar(eva, cual="EASY")
    pasaron(partida, 60)
    a_la_vez(4, lambda i, c: terminar(eva, partida, con=c[COMUN]))
    igual(float(dueno("SELECT sum(amount) FROM coin_ledger WHERE user_id = %s AND reason = 'GAME_REWARD'", eva.id)), 0.045454, "ni terminándola 4 veces a la vez")

    regla = lambda: {f["rule_no"]: (f["status"], f["current_value"]) for f in reporte("guardarrailes")}[8]
    igual(regla()[0], "OK", f"el guardarraíl de los juegos ({regla()})")
    antes = parametro("game_coin_spend_pct", "0.01")
    igual(regla()[0], "ALERTA", f"avisa si pagan de más ({regla()})")
    parametro("game_coin_spend_pct", antes)


@seccion("Terminar otra vez la misma partida (CP-208)")
def _():
    encender("parejas")
    tienda = Tienda(20)
    ana = con_compra(tienda, monedas=1)
    primera = ronda(ana)
    otra = terminar(ana, primera["id"], False, 1, 0)
    igual(otra | {"id": primera["id"]}, primera, "el mismo resultado, aunque la segunda diga otra cosa")
    igual(avance(ana), ("EASY", 1), "la racha no cambia")
    igual(ana.uno("SELECT status::text FROM fn_game_abandon(%s, %s)", primera["id"], ana.id), "FINISHED", "salir de una que ya terminó no la cambia")
    partida = empezar(ana)
    abandonar = lambda: ana.uno("SELECT status::text FROM fn_game_abandon(%s, %s)", partida, ana.id)
    igual([abandonar(), abandonar()], ["ABANDONED"] * 2, "salir dos veces")
    ver("Saliste" in rechaza("AP015", lambda: terminar(ana, partida), "terminar la que abandonó"), "y dice por qué")
    dar_corazones(ana, 3)
    partida = empezar(ana)
    sin_reglas("UPDATE game_sessions SET started_at = started_at - interval '1 hour', expires_at = now() - interval '1 second' WHERE id = %s", partida)
    igual([terminar(ana, partida)["estado"] for _ in range(2)], ["EXPIRED"] * 2, "la vencida, dos veces")
    rechaza("AP015", lambda: terminar(estudiante(monedas=1), partida, puntaje=600), "la de otra persona")


@seccion("Lo que un invitado ve y no puede comprar (CP-209)")
def _():
    tienda = Tienda(20)
    invitado, ana = Quien(), con_compra(tienda, monedas=9)
    especial, en_promo, solo_promo = (tienda.nuevo_producto(10, nombre=n) for n in ("Peluche", "Chupetín", "Tarjeta"))
    ADMIN.filas("UPDATE products SET coin_price = 2, is_special = TRUE WHERE id = %s", especial)
    ADMIN.filas("UPDATE products SET requires_promotion = TRUE WHERE id = %s", solo_promo)
    gorra = digital("Gorra dorada", "AVATAR_ITEM", avatar_slot="HAT", avatar_asset_key="g_" + uuid.uuid4().hex[:8], is_special=True, coin_price=1)
    comun = digital("Gorra común", "AVATAR_ITEM", avatar_slot="HAT", avatar_asset_key="g_" + uuid.uuid4().hex[:8])
    de_miembros = digital("Gorra de miembros", "AVATAR_ITEM", avatar_slot="HAT", avatar_asset_key="g_" + uuid.uuid4().hex[:8], is_special=True, coin_price=1,
                          members_only=True)
    promo, promo_solo = promocion(en_promo, "0.5", por_persona=2), promocion(solo_promo, "0.25")
    exclusiva = promocion(en_promo, "0.1")
    ADMIN.filas("UPDATE promotions SET members_only = TRUE WHERE id = %s", exclusiva)

    promociones = lambda quien: {str(f[0]): (float(f[1]), f[2]) for f in quien.filas("SELECT promotion_id, coin_price, units_left_for_user FROM fn_get_promotions()")}
    vistas = promociones(invitado)
    igual((vistas.get(str(promo)), vistas.get(str(promo_solo)), str(exclusiva) in vistas), ((0.5, None), (0.25, None), False), "ve las promociones, menos las del Pase")
    igual(promociones(ana)[str(promo)], (0.5, 2), "la estudiante ve además cuántas le quedan")
    igual(invitado.fila("SELECT is_special, coin_price::float FROM fn_get_active_catalog(%s) WHERE product_id = %s", tienda.escuela, especial), (True, 2.0), "ve el producto especial")
    suyos = {f[0] for f in invitado.filas("SELECT product_id FROM fn_get_digital_catalog()")}
    igual((gorra in suyos, comun in suyos, de_miembros in suyos), (True, False, False), "y de lo digital, solo lo especial")

    habia = {p_: tienda.stock(p_) for p_ in (especial, en_promo, solo_promo)}
    en_monedas_ = lambda producto, precio, **mas: linea(producto, 1, precio, True) | {k: str(v) for k, v in mas.items()}
    intentos = {
        "la promoción, en monedas": ("STORE_COIN", [en_monedas_(en_promo, 0.5, promotion_id=promo)], "Chupetín"),
        "la promoción, por transferencia": ("DEUNA", [linea(en_promo) | {"promotion_id": str(promo)}], "Chupetín"),
        "el especial, en monedas": ("STORE_COIN", [en_monedas_(especial, 2)], "Peluche"),
        "el especial, por transferencia": ("DEUNA", [linea(especial)], "Peluche"),
        "lo que solo sale en promoción": ("DEUNA", [linea(solo_promo)], "Tarjeta"),
        "el especial junto a algo normal": ("DEUNA", [linea(tienda.producto), linea(especial)], "Peluche"),
        "una prenda especial": ("STORE_COIN", [en_monedas_(gorra, 1)], "Gorra dorada"),
    }
    for que, (pago, lineas, nombre) in intentos.items():
        dice = rechaza("AP022", lambda: pedir(invitado, tienda, pago, lineas=lineas), que)
        ver(f'Crea una cuenta para comprar "{nombre}"' in dice, f"{que}: el mensaje no lo explica ({dice})")
    igual({p_: tienda.stock(p_) for p_ in habia}, habia, "y no aparta nada")
    igual(estado(pedir(invitado, tienda, "DEUNA")), "PENDING_VERIFICATION", "lo normal lo pide como siempre")
    rechaza("AP007", lambda: comprar_digital(invitado, comun, "DEUNA"), "algo digital y común")

    # Con su cuenta, las dos cosas.
    igual(estado(pedir(ana, tienda, "STORE_COIN", lineas=[en_monedas_(en_promo, 0.5, promotion_id=promo), en_monedas_(especial, 2)])), "VERIFIED", "la estudiante sí")
    for pago in ("CASH", "DEUNA"):
        rechaza("AP014", lambda: pedir(ana, tienda, pago, lineas=[linea(especial)]), f"pero solo con monedas, no con {pago}")


@seccion("El pedido completo en la misma sentencia (CP-210)")
def _():
    tienda = Tienda(50)
    otro = tienda.nuevo_producto(50, "0.50", "Zumo")
    ana, leo = con_compra(tienda, monedas=9), con_compra(tienda, monedas=9)
    leer = "SELECT d.* FROM {} r CROSS JOIN LATERAL fn_order_detail(r.{}) d"

    def filas(quien, llamada, columna, *valores):
        con = conexion(COMUN)
        con.execute("SELECT set_config('app.user_id', %s, false), set_config('app.session_id', '', false)", (str(quien.id or ""),))
        cursor = con.execute(leer.format(llamada, columna), valores)
        return [dict(zip([c.name for c in cursor.description], f)) for f in cursor.fetchall()]

    clave = uuid.uuid4().hex
    crear = lambda: filas(ana, "fn_create_order('CASH', %s::jsonb, %s, %s, %s)", "id", json.dumps([linea(tienda.producto, 2), linea(otro, 1, "0.50")]), clave,
                          tienda.turno, tienda.dia)
    nuevo = crear()
    igual([(f["product_name"], f["quantity"], float(f["line_total"])) for f in nuevo], [("Agua", 2, 2.0), ("Zumo", 1, 0.5)], "ve las líneas que acaba de crear")
    uno = nuevo[0]
    igual((float(uno["total_amount"]), uno["status"], uno["cart_name"], uno["slot_name"], uno["location_name"]), (2.5, "PENDING_CASH", "Carrito", "Entrada", "Escuela"), "y el pedido")
    ver(uno["free_cancel_until"] and not uno["receipt_due_at"] and not uno["receipt_retry_until"] and len(uno["pickup_code"]) == 6 and len(uno["qr_token"]) == 32, "con sus plazos y sus códigos")
    igual(crear(), nuevo, "repetir la clave devuelve lo mismo")
    igual(filas(leo, "(SELECT %s::uuid AS id)", "id", uno["order_id"]), [], "el de otra persona no se ve")
    igual(len(Quien(ADMIN.id, PANEL).filas("SELECT 1 FROM fn_order_detail(%s)", uno["order_id"])), 0, "tampoco para un administrador: tiene su panel")

    pedido = uno["order_id"]
    mas = filas(ana, "fn_add_order_item(%s, %s::jsonb)", "order_id", pedido, json.dumps(linea(otro, 2, "0.50")))
    igual((len(mas), float(mas[0]["total_amount"])), (3, 3.5), "agregar una línea")
    menos = filas(ana, "fn_remove_order_item(%s)", "order_id", next(f["item_id"] for f in mas if f["quantity"] == 1))
    igual((len(menos), float(menos[0]["total_amount"])), (2, 3.0), "quitar otra")
    igual({f["status"] for f in filas(ana, "fn_cancel_order(%s)", "order_id", pedido)}, {"CANCELLED"}, "anularlo")
    apartado = filas(ana, "fn_create_order('DEUNA', %s::jsonb, %s, %s, %s)", "id", json.dumps([linea(tienda.producto)]), uuid.uuid4().hex, tienda.turno, tienda.dia)[0]
    ver(apartado["receipt_due_at"] and not apartado["receipt_sent_at"], "uno por DeUna, hasta cuándo se aparta")
    gorra = digital("Gorra", "AVATAR_ITEM", avatar_slot="HAT", avatar_asset_key="g_" + uuid.uuid4().hex[:8])
    solo_digital = filas(ana, "fn_create_order('STORE_COIN', %s::jsonb, %s)", "id", json.dumps([linea(gorra, 1, en_monedas(gorra), True)]), uuid.uuid4().hex)[0]
    igual((solo_digital["status"], solo_digital["slot_name"], float(solo_digital["total_coins"])), ("DELIVERED", None, 0.909091), "uno solo digital no tiene dónde retirarse")

    invitado = Quien().fila("SELECT r.qr_token, d.status::text, d.items_summary, d.receipt_due_at IS NOT NULL FROM fn_create_order('DEUNA', %s::jsonb, %s, %s, %s) r"
                            " CROSS JOIN LATERAL fn_guest_order(r.qr_token) d", json.dumps([linea(tienda.producto, 3)]), uuid.uuid4().hex, tienda.turno, tienda.dia)
    igual((len(invitado[0]), invitado[1:]), (32, ("PENDING_VERIFICATION", "3x Agua", True)), "el de un invitado, también")


@seccion("Nadie agota los correos de recuperación (CP-211)")
def _():
    # El ataque: pedir enlaces para restablecer la contraseña de muchas cuentas, sin ingresar. Agotaba los correos del día de todos.
    pedir_enlace = lambda correo, para="PASSWORD_RESET", con=None: PUERTA.uno("SELECT token FROM fn_auth_request_link(%s, %s::auth_token_purpose_enum)", correo, para, con=con)
    enviados = lambda: dueno("SELECT count(*) FROM auth_tokens WHERE purpose <> 'EMAIL_VERIFY' AND created_at > now() - interval '24 hours'")
    igual([dueno("SELECT fn_setting_int(%s)", k) for k in ("registration_emails_per_day", "recovery_emails_per_day", "auth_token_max_per_day")], [200, 70, 5],
          "entre registro y recuperación se envían 270 de los 300 correos del plan")
    correos = [unico("ejemplo.com") for _ in range(6)]
    for correo in correos:
        registrar(correo)
    con_clave = unico("ejemplo.com")
    confirmar(registrar(con_clave)[1])
    with con_parametros(recovery_emails_per_day=enviados() + 4):
        igual([bool(pedir_enlace(c)) for c in correos[:4]], [True] * 4, "los primeros salen")
        for correo in (correos[4], correos[0], unico()):                 # lo mismo, exista o no la cuenta: no revela nada
            texto = rechaza("AP014", lambda: pedir_enlace(correo), "con el cupo lleno")
            ver("Google" in texto, "el mensaje dice cómo entrar")
        rechaza("AP014", lambda: pedir_enlace(con_clave, "ACCOUNT_UNLOCK"), "tampoco uno para desbloquear")
        # Bloquear cuentas ajenas también enviaba un correo por cada una.
        fallar = "SELECT locked, unlock_token IS NOT NULL FROM fn_auth_register_login_failure(%s)"
        igual([PUERTA.fila(fallar, con_clave) for _ in range(3)][-1], (True, False), "la cuenta se bloquea igual, sin gastar un correo")
        ver(registrar(unico())[1] is not None, "registrarse sigue funcionando: su cupo es otro")
        ver(pedir_enlace(correos[5], "EMAIL_VERIFY") is not None, "y pedir otro enlace de confirmación")
    with con_parametros(registration_emails_per_day=1):
        ver(pedir_enlace(correos[5]) is not None, "con el registro lleno, recuperar la contraseña funciona")
    # Una sola cuenta tampoco puede: 3 por hora y 5 al día.
    una = unico("ejemplo.com")
    registrar(una)
    with con_parametros(recovery_emails_per_day=enviados() + 50):
        primeros = [bool(pedir_enlace(una)) for _ in range(4)]
        sin_reglas("UPDATE auth_tokens SET created_at = created_at - interval '2 hours' WHERE user_id = (SELECT id FROM users WHERE email = %s)", una)
        igual((primeros, [bool(pedir_enlace(una)) for _ in range(3)]), ([True, True, True, False], [True, True, False]), "3 en una hora y 5 en un día")
        sin_reglas("UPDATE auth_tokens SET created_at = created_at - interval '1 day' WHERE user_id = (SELECT id FROM users WHERE email = %s)", una)
        ver(pedir_enlace(una) is not None, "al otro día, otra vez")


@seccion("Apartar sin pagar, dos veces al día (CP-212)")
def _():
    # El ataque: encadenar apartados de 10 minutos dejaba un producto fuera de la venta todo el turno, sin pagar nada.
    def soltar(cual):
        vencer_apartado(cual)
        TAREAS.filas(SOLTAR)

    tienda = Tienda(100)
    leo = con_compra(Tienda(2), monedas=3)
    for _ in range(2):
        soltar(apartar(leo, tienda))
    ver("mañana" in rechaza("AP003", lambda: apartar(leo, tienda), "un tercer apartado sin pagar en el día"), "el mensaje dice hasta cuándo")
    sin_reglas("UPDATE orders SET created_at = GREATEST(created_at - interval '2 hours', fn_local_midnight(fn_local_today())) WHERE user_id = %s", leo.id)
    rechaza("AP003", lambda: apartar(leo, tienda), "dos horas después, el mismo día")
    igual(faltas(leo), 0, "no cuenta como una falta")
    igual((estado(pedir(leo, tienda)), estado(pedir(leo, tienda, "STORE_COIN"))), ("PENDING_CASH", "VERIFIED"), "en efectivo y con TiendaCoin, sí")
    sin_reglas("UPDATE orders SET created_at = created_at - interval '1 day' WHERE user_id = %s", leo.id)
    igual(estado(apartar(leo, tienda)), "PENDING_VERIFICATION", "al otro día, otra vez")

    # Los que siguen esperando su captura también cuentan: si no, escalonándolos se ganaba otro turno.
    ana = con_compra(Tienda(2))
    primero, segundo = apartar(ana, tienda), apartar(ana, tienda)
    ver("captura" in rechaza("AP003", lambda: apartar(ana, tienda), "un tercero con dos por pagar"), "le pide pagar lo que apartó")
    enviar_captura(ana, primero)
    igual(estado(apartar(ana, tienda)), "PENDING_VERIFICATION", "al enviar una captura puede apartar otro")
    # Anularlo uno mismo es lo mismo que dejarlo vencer. Si lo anula el personal o llega la captura tarde, no cuenta.
    eva = con_compra(Tienda(2))
    eva.uno("SELECT fn_cancel_order(%s)", apartar(eva, tienda))
    ADMIN.uno("SELECT fn_cancel_order(%s, 'OUT_OF_STOCK')", apartar(eva, tienda))
    tarde = apartar(eva, tienda)
    rechaza("AP003", lambda: apartar(eva, tienda), "uno anulado por ella y otro por pagar")
    soltar(tarde)
    rechaza("AP003", lambda: apartar(eva, tienda), "dos sin pagar")
    enviar_captura(eva, tarde)
    igual(estado(apartar(eva, tienda)), "PENDING_VERIFICATION", "pagó aunque tarde: ese ya no cuenta")
    ocho = con_compra(Tienda(2))
    salidas = a_la_vez(8, lambda i, c: apartar(ocho, tienda, con=c[COMUN]))
    igual((sum(not isinstance(s, str) for s in salidas), salidas.count("AP003")), (2, 6), "ocho a la vez")


@seccion("Se pide solo para el mismo día (CP-213)")
def _():
    # Un pedido para la otra semana dejaba sin vender lo que hoy está en el carrito.
    manana = Tienda(10, dias=1)
    ana = con_compra(Tienda(2), monedas=5)
    for quien, pago in ((ana, "CASH"), (ana, "DEUNA"), (ana, "STORE_COIN"), (Quien(), "DEUNA")):
        ver("hoy" in rechaza("AP007", lambda: pedir(quien, manana, pago), f"para mañana con {pago}"), "el mensaje lo explica")
    igual(manana.stock(), 10, "el stock queda para quien compra hoy")
    texto = rechaza("AP010", lambda: ADMIN.filas("UPDATE app_settings SET value = '7' WHERE key = 'max_preorder_days'"), "el administrador lo cambia desde el panel")
    ver("migración" in texto, "está bloqueado")
    # Lo que pasa a otro día es el retiro de lo ya pagado: si el siguiente es feriado, al que sigue.
    escuela = ADMIN.uno("INSERT INTO locations (name) VALUES ('Feriado') RETURNING id")
    carrito = ADMIN.uno("INSERT INTO carts (name) VALUES ('Carrito') RETURNING id")
    jueves = HOY + timedelta(days=(3 - HOY.weekday()) % 7 + 7)
    turnos = [ADMIN.uno("INSERT INTO schedules (cart_id, location_id, slot_name, day_of_week, start_time, end_time)"
                        " VALUES (%s, %s, 'Salida', %s, '17:30', '18:30') RETURNING id", carrito, escuela, dia) for dia in range(1, 6)]
    hasta = lambda como: dueno("SELECT (fn_pickup_until(%s, %s, %s::order_status_enum) AT TIME ZONE fn_app_tz())::date", turnos[3], jueves, como)
    igual(hasta("VERIFIED"), jueves + timedelta(days=1), "pagado el jueves: hasta el viernes")
    ADMIN.uno("INSERT INTO service_exceptions (service_day, location_id, reason) VALUES (%s, %s, 'Feriado') RETURNING id", jueves + timedelta(days=1), escuela)
    igual((hasta("VERIFIED"), hasta("PENDING_CASH")), (jueves + timedelta(days=4), jueves), "con feriado el viernes: hasta el lunes, y en efectivo solo ese jueves")


@seccion("TiendaCoin con el turno empezado (CP-214)")
def _():
    anular = lambda quien, cual: quien.uno("SELECT status::text FROM fn_cancel_order(%s)", cual)
    empezo = lambda *cuales: sin_reglas("UPDATE orders SET free_cancel_until = now() - interval '1 second' WHERE id = ANY (%s)", list(cuales))
    tienda = Tienda(50)
    tienda.caja()
    ana = estudiante(monedas=10)
    recien = pedir(ana, tienda, "STORE_COIN")
    igual(ana.uno("SELECT DISTINCT free_cancel_until > now() FROM fn_order_detail(%s)", recien), True, "ve hasta cuándo puede anular")
    igual((anular(ana, recien), saldo(ana)), ("CANCELLED", 10.0), "en los 2 primeros minutos anula y recupera sus monedas")
    guardado = pedir(ana, tienda, "STORE_COIN", 3)
    empezo(guardado)
    stock, monedas = tienda.stock(), saldo(ana)
    ver("se te guarda" in rechaza("AP012", lambda: anular(ana, guardado), "anular con el turno empezado"), "el mensaje dice qué pasa")
    igual((estado(guardado), tienda.stock(), saldo(ana)), ("VERIFIED", stock, monedas), "no cambia nada")
    igual(entregar(tienda, guardado, vendedor(tienda.carrito)), "DELIVERED", "y lo retira")
    # El personal sí puede, y si el carrito no atendió, él también: nadie recibe una falta.
    otro = pedir(ana, tienda, "STORE_COIN")
    empezo(otro)
    ADMIN.uno("SELECT fn_cancel_order(%s, 'ADMIN')", otro)
    cerrada = Tienda(5)
    sin_atender = pedir(ana, cerrada, "STORE_COIN")
    empezo(sin_atender)
    igual((anular(ana, sin_atender), faltas(ana), saldo(ana)), ("CANCELLED", 0, monedas), "si nadie abrió la caja, puede anular")


@seccion("TiendaCoin sin retirar es una falta (CP-215)")
def _():
    # Apartar con monedas y no ir no costaba nada: el producto quedaba guardado hasta dos días y las monedas volvían.
    tienda = Tienda(50)
    tienda.caja()
    ana = estudiante(monedas=10)
    for falta in (1, 2, 3):
        olvidado = pedir(ana, tienda, "STORE_COIN")
        vencer(olvidado)
        igual((estado(olvidado), faltas(ana), saldo(ana)), ("ABANDONED", falta, 10.0), f"la número {falta}: vuelven sus monedas y cuenta")
        vencer(olvidado)
        igual((faltas(ana), saldo(ana)), (falta, 10.0), "repetir la tarea no la cuenta otra vez")
        if falta == 2:
            rechaza("AP003", lambda: pedir(ana, tienda), "a la segunda, sin efectivo")
    igual(dueno("SELECT is_blocked FROM users WHERE id = %s", ana.id), True, "a la tercera, la cuenta se bloquea")
    ADMIN.uno("SELECT id FROM fn_unblock_user(%s)", ana.id)
    igual(faltas(ana), 0, "desbloquear también borra estas")
    # Las del efectivo y las de TiendaCoin se suman.
    eva = estudiante(monedas=5)
    vencer(pedir(eva, tienda))
    vencer(pedir(eva, tienda, "STORE_COIN"))
    igual(faltas(eva), 2, "una de cada una son dos")
    # No es su culpa si el último día no abrió ningún carrito de la escuela, ni si lo anula el personal, ni si pagó por DeUna.
    leo, cerrada = estudiante(monedas=5), Tienda(5)
    solo = pedir(leo, cerrada, "STORE_COIN")
    vencer(solo)
    igual((motivo(solo), faltas(leo), saldo(leo)), ("CANCELLED NO_SERVICE", 0, 5.0), "sin atención: vuelven sus monedas, sin falta")
    segundo = cerrada.franja(cerrada.dia, ADMIN.uno("INSERT INTO carts (name) VALUES ('Otro') RETURNING id"))
    ADMIN.uno("SELECT id FROM fn_open_cash_session(%s, 0)", segundo)
    con_otro = pedir(leo, cerrada, "STORE_COIN")
    vencer(con_otro)
    igual((estado(con_otro), faltas(leo)), ("ABANDONED", 1), "si atendió otro carrito de esa escuela, podía retirarlo ahí")
    pagado = pedir(leo, tienda, "DEUNA")
    validar(pagado)
    vencer(pagado)
    igual((estado(pagado), faltas(leo)), ("VERIFIED", 1), "lo pagado por DeUna lo resuelve el administrador, sin falta")


@seccion("Quitar productos con el turno empezado (CP-216)")
def _():
    # Apartar 3, quitar 2 a última hora y retirar 1 era anular tarde sin la falta.
    tienda = Tienda(50)
    jugo, tarde = tienda.nuevo_producto(20, nombre="Jugo"), "UPDATE orders SET free_cancel_until = now() - interval '1 second' WHERE id = %s"
    ana = con_compra(tienda)
    pedido = pedir(ana, tienda, lineas=[linea(tienda.producto, 3), linea(jugo)])
    quitar = lambda producto, cual=pedido: ana.uno(
        "SELECT status::text FROM fn_remove_order_item((SELECT id FROM order_items WHERE order_id = %s AND product_id = %s))", cual, producto)
    agregar = lambda *que: ana.uno("SELECT status::text FROM fn_add_order_item(%s, %s::jsonb)", pedido, json.dumps(linea(*que)))
    igual(quitar(jugo), "PENDING_CASH", "en los 2 primeros minutos sí")
    agregar(jugo)
    sin_reglas("UPDATE order_items SET created_at = now() - interval '10 minutes' WHERE order_id = %s", pedido)
    sin_reglas(tarde, pedido)
    habia = tienda.stock()
    rechaza("AP012", lambda: quitar(tienda.producto), "quitar con el turno empezado")
    igual((tienda.stock(), float(dueno("SELECT total_amount FROM orders WHERE id = %s", pedido))), (habia, 4.0), "no cambia nada")
    galleta = tienda.nuevo_producto(20, nombre="Galleta")
    igual(agregar(galleta), "PENDING_CASH", "agregar sí puede")
    igual(quitar(galleta), "PENDING_CASH", "y arrepentirse de eso durante 2 minutos")
    entregar(tienda, pedido)
    # Sin nadie en el carrito, o si es algo digital que nadie guardó, no le quita nada a nadie.
    cerrada = Tienda(5)
    otro_jugo = cerrada.nuevo_producto(5, nombre="Jugo")
    libre = pedir(ana, cerrada, lineas=[linea(cerrada.producto), linea(otro_jugo)])
    sin_reglas("UPDATE order_items SET created_at = now() - interval '10 minutes' WHERE order_id = %s", libre)
    sin_reglas(tarde, libre)
    igual(quitar(otro_jugo, libre), "PENDING_CASH", "si nadie abrió la caja, puede")
    ana.uno("SELECT fn_cancel_order(%s)", libre)
    prenda = digital("Gorra", "AVATAR_ITEM", avatar_slot="HAT", avatar_asset_key="gorra_" + uuid.uuid4().hex[:8])
    mixto = pedir(ana, tienda, lineas=[linea(tienda.producto), linea(prenda)])
    sin_reglas("UPDATE order_items SET created_at = now() - interval '10 minutes' WHERE order_id = %s", mixto)
    sin_reglas(tarde, mixto)
    igual(quitar(prenda, mixto), "PENDING_CASH", "una prenda, sí")


@seccion("Cuántas unidades aparta quien es nuevo (CP-217)")
def _():
    # Tres cuentas recién creadas dejaban sin vender las 10 unidades de un producto.
    igual([dueno("SELECT fn_setting_int(%s)", k) for k in ("new_account_max_units", "guest_max_units")], [3, 3], "3 cada una")
    tienda = Tienda(10)
    ana = estudiante()
    igual(ana.uno("SELECT units FROM fn_reservable_units(%s) WHERE product_id = %s", tienda.carrito, tienda.producto), 3, "el catálogo lo dice")
    ver("primera compra" in rechaza("AP013", lambda: pedir(ana, tienda, cantidad=4), "4 unidades"), "y el mensaje explica por qué")
    pedir(ana, tienda, cantidad=3)
    pedir(estudiante(), tienda, "DEUNA", 3)
    pedir(estudiante(), tienda, cantidad=3)
    igual(tienda.stock(), 1, "tres cuentas nuevas ya no vacían las 10")
    rechaza("AP013", lambda: pedir(Quien(), Tienda(50), "DEUNA", 4), "un invitado, 4 unidades")
    igual(estado(pedir(con_compra(Tienda(2)), Tienda(50), cantidad=10)), "PENDING_CASH", "quien ya retiró una compra pide más")


@seccion("Las anulaciones de gracia se acaban (CP-218)")
def _():
    # Apartar y anular cada 2 minutos dejaba un producto fuera de la venta todo el turno, y sin una sola falta.
    anular = lambda quien, cual: quien.uno("SELECT status::text FROM fn_cancel_order(%s)", cual)
    gracia = lambda cual: dueno("SELECT has_cancel_grace AND free_cancel_until > now() FROM orders WHERE id = %s", cual)
    tienda = Tienda(60)
    tienda.caja()
    ana = con_compra(tienda)
    for vez in (1, 2):
        pedido = pedir(ana, tienda, cantidad=6)
        igual((gracia(pedido), anular(ana, pedido), faltas(ana)), (True, "CANCELLED", 0), f"la vez {vez} se arrepiente sin falta")
    tercero = pedir(ana, tienda, cantidad=6)
    igual(gracia(tercero), False, "la tercera vez pide igual, pero sin minutos de gracia")
    igual(ana.uno("SELECT DISTINCT free_cancel_until <= now() FROM fn_order_detail(%s)", tercero), True, "y el pedido se lo dice")
    igual((anular(ana, tercero), faltas(ana)), ("CANCELLED", 1), "anularlo ya es una falta")
    anular(ana, pedir(ana, tienda, cantidad=6))
    rechaza("AP003", lambda: pedir(ana, tienda), "a la segunda falta, sin efectivo: la cadena se corta")

    # TiendaCoin gasta las mismas, y al final ya no se anula. Un pedido que está en sus 2 minutos también cuenta.
    eva = estudiante(monedas=10)
    anular(eva, pedir(eva, tienda))
    uno, dos = pedir(eva, tienda, "STORE_COIN"), pedir(eva, tienda, "STORE_COIN")
    igual((gracia(uno), gracia(dos)), (True, False), "con dos pedidos a la vez no pasa el tope")
    rechaza("AP012", lambda: anular(eva, dos), "anular con TiendaCoin sin gracia")
    igual((anular(eva, uno), faltas(eva)), ("CANCELLED", 0), "el otro sí")

    # Agregar y quitar sin parar es lo mismo que pedir y anular.
    leo = con_compra(tienda)
    jugo = tienda.nuevo_producto(40, nombre="Jugo")
    abierto = pedir(leo, tienda)
    sin_reglas("UPDATE orders SET free_cancel_until = now() - interval '1 second' WHERE id = %s", abierto)
    agregar = lambda: leo.uno("SELECT status::text FROM fn_add_order_item(%s, %s::jsonb)", abierto, json.dumps(linea(jugo, 5)))
    quitar = lambda: leo.uno("SELECT status::text FROM fn_remove_order_item((SELECT id FROM order_items WHERE order_id = %s AND product_id = %s))", abierto, jugo)
    for vez in (1, 2):
        agregar()
        igual(quitar(), "PENDING_CASH", f"quitar lo recién agregado, vez {vez}")
    agregar()
    rechaza("AP012", quitar, "quitarlo una tercera vez")
    igual(dueno("SELECT fn_graces_left(%s)", leo.id), 0, "y ya no le quedan para otro pedido")

    # No gasta la gracia lo que no le quita nada a nadie: antes del turno, si el carrito no abrió o si es algo digital.
    noa, cerrada, manana = estudiante(), Tienda(20), Tienda(20, dias=1)
    for _ in range(3):
        anular(noa, pedir(noa, cerrada))
        with con_anticipacion():
            anular(noa, pedir(noa, manana))
        gorra = digital("Gorra", "AVATAR_ITEM", avatar_slot="HAT", avatar_asset_key="gorra_" + uuid.uuid4().hex[:8])
        anular(noa, comprar_digital(noa, gorra, "CASH", tienda))
    igual((dueno("SELECT fn_graces_left(%s)", noa.id), faltas(noa)), (2, 0), "le quedan las dos")

    # Al otro día vuelven; el administrador las cambia; y mover la franja no las devuelve.
    sin_reglas("UPDATE orders SET service_date = service_date - 1 WHERE user_id = %s AND status = 'CANCELLED'", eva.id)
    igual(dueno("SELECT fn_graces_left(%s)", eva.id), 2, "al día siguiente vuelve a tener dos")
    with con_parametros(cancel_grace_per_day=0):
        mia = pedir(noa, tienda)
        igual(gracia(mia), False, "con 0, nadie tiene minutos de gracia")
    ADMIN.filas("UPDATE schedules SET end_time = '23:59:58' WHERE id = %s", tienda.turno)
    igual(gracia(mia), False, "cambiar la franja no se los devuelve")
    rechaza(("AP002", "42501"), lambda: noa.filas("UPDATE orders SET has_cancel_grace = TRUE WHERE id = %s", mia), "dárselos uno mismo")

    # Cinco anulaciones a la vez del mismo pedido gastan una sola.
    sol = estudiante()
    disputado = pedir(sol, tienda)
    a_la_vez(5, lambda i, c: anular_con(sol, disputado, c[COMUN]))
    igual((dueno("SELECT grace_uses FROM orders WHERE id = %s", disputado), dueno("SELECT fn_graces_left(%s)", sol.id)), (1, 1), "5 a la vez gastan una")


@seccion("Se pide desde una hora antes del turno (CP-219)")
def _():
    # El mismo carrito atiende la mañana y la tarde con un solo stock: tres cuentas apartaban todo para la tarde y la mañana no vendía.
    abre = lambda turno: dueno("SELECT to_char(fn_orders_open_at(%s, %s) AT TIME ZONE fn_app_tz(), 'YYYY-MM-DD HH24:MI')", turno, HOY)
    escuela = Tienda(1)
    otro_carrito = lambda: ADMIN.uno("INSERT INTO carts (name) VALUES ('Reloj') RETURNING id")
    a_las = lambda hora: escuela.franja(HOY, otro_carrito(), inicio=hora, fin="23:59")
    for hora, desde in (("06:20", "05:20"), ("12:00", "11:00"), ("17:30", "16:30"), ("00:30", "00:00")):
        igual(abre(a_las(hora)), f"{HOY} {desde}", f"para el turno de las {hora}")
    with con_parametros(order_window_minutes=30):
        igual(abre(a_las("06:20")), f"{HOY} 05:50", "el administrador cambia los minutos")
    rechaza("AP016", lambda: ADMIN.filas("UPDATE app_settings SET value = '0' WHERE key = 'order_window_minutes'"), "sin ventana")

    # El ataque: con un turno abierto y otro del mismo carrito más tarde. La hora se pone según el reloj, para probar a cualquier hora.
    minutos = lambda n: dueno("SELECT CASE WHEN fn_local_now() + make_interval(mins => %s) < fn_local_today() + time '23:58' THEN"
                              " to_char(fn_local_now() + make_interval(mins => %s), 'HH24:MI') END", n, n)
    if minutos(62):
        tienda = Tienda(10)
        tienda.caja()
        ADMIN.filas("UPDATE schedules SET end_time = %s WHERE id = %s", minutos(1), tienda.turno)
        tarde = tienda.franja(HOY, inicio=minutos(62), fin="23:59")
        ana = con_compra(Tienda(2), monedas=5)
        for quien, pago in ((ana, "CASH"), (ana, "DEUNA"), (ana, "STORE_COIN"), (Quien(), "DEUNA")):
            texto = rechaza("AP007", lambda: pedir(quien, tienda, pago, turno=tarde), f"para la tarde, desde la mañana, con {pago}")
            ver(f"desde las {abre(tarde)[-5:]}" in str(texto), "el mensaje dice desde cuándo")
        igual(tienda.stock(), 10, "todo el stock queda para el turno que atiende")
        ADMIN.filas("UPDATE schedules SET start_time = %s WHERE id = %s", minutos(58), tarde)
        igual(estado(pedir(ana, tienda, turno=tarde)), "PENDING_CASH", "a menos de una hora, sí")
        igual(estado(pedir(ana, tienda, "STORE_COIN")), "VERIFIED", "y durante el turno también")
    # Lo pagado que no se retiró no depende de la ventana: se entrega en cualquier turno de la escuela.
    guarda, vecino = Tienda(5), otro_carrito()
    eva = estudiante(monedas=5)
    pagado = pedir(eva, guarda, "STORE_COIN")
    ADMIN.uno("INSERT INTO cart_inventory (cart_id, product_id, min_stock) VALUES (%s, %s, 0) RETURNING id", vecino, guarda.producto)
    ADMIN.uno("SELECT fn_inventory_adjust(%s, %s, 5, 'RESTOCK', 'Prueba')", vecino, guarda.producto)
    guarda.franja(HOY, vecino)
    igual(vendedor(vecino).uno("SELECT status::text FROM fn_dispatch_order(%s, %s)", pagado, codigo_de(pagado)), "DELIVERED",
          "lo retira en otro carrito y otro turno")


@seccion("Un vendedor no anula (CP-220)")
def _():
    # Cobraba uno en efectivo, lo anulaba y se quedaba con el dinero: la caja cuadraba y nada lo decía.
    tienda = Tienda(30)
    vende = vendedor(tienda.carrito)
    caja = tienda.caja()
    ana, eva = estudiante(), con_compra(tienda, monedas=5)
    pagado = pedir(eva, tienda, "DEUNA")
    validar(pagado)
    suyos = [pedir(ana, tienda, cantidad=3), pagado, pedir(eva, tienda, "STORE_COIN"), pedir(Quien(), tienda, "DEUNA")]
    for pedido in suyos:
        for motivo_ in ("CUSTOMER_REQUEST", "OUT_OF_STOCK", "ADMIN"):
            texto = rechaza("AP010", lambda: vende.uno("SELECT fn_cancel_order(%s, %s::cancel_reason_enum)", pedido, motivo_), f"el vendedor anula con {motivo_}")
    ver("Un vendedor no anula" in texto, "el mensaje dice quién puede")
    igual([estado(p) for p in suyos], ["PENDING_CASH", "VERIFIED", "VERIFIED", "PENDING_VERIFICATION"], "todos siguen igual")
    # Si lo cobra y no lo entrega en el sistema, no pasa inadvertido: al estudiante le sale una falta y a la caja le sobra el dinero.
    rechaza("AP012", lambda: cerrar(caja, 0), "cerrar con ese pedido sin resolver")
    vencer(suyos[0])
    igual((estado(suyos[0]), faltas(ana)), ("ABANDONED", 1), "el estudiante recibe una falta que no merece, y reclama")
    igual(ana.uno("SELECT status::text FROM fn_cancel_order(%s)", pedir(ana, tienda)), "CANCELLED", "el cliente sí anula el suyo")
    igual(ADMIN.uno("SELECT status::text FROM fn_cancel_order(%s, 'OUT_OF_STOCK')", pagado), "CANCELLED", "y el administrador, si no hay producto")


@seccion("Contar los productos al cerrar la caja (CP-221)")
def _():
    tienda = Tienda(20)
    jugo, agotado = tienda.nuevo_producto(10, nombre="Jugo"), tienda.nuevo_producto(0, nombre="Pan")
    vende, caja = vendedor(tienda.carrito), tienda.caja()
    agua = str(tienda.producto)
    # Lo apartado y no entregado ya salió del stock, pero sigue en el carrito: hay que contarlo.
    eva = estudiante(monedas=5)
    guardado = pedir(eva, tienda, "STORE_COIN", 2)
    igual(tienda.stock(), 18, "el pedido bajó el stock")
    igual({str(p): n for p, n in conexion(DUENO).execute("SELECT product_id, units FROM fn_cart_physical_units(%s)", (tienda.carrito,)).fetchall()},
          {agua: 20, str(jugo): 10, str(agotado): 0}, "lo que debe haber en el carrito")
    hoja = vende.filas("SELECT * FROM fn_stock_to_count(%s)", caja)
    igual([f[1] for f in hoja], ["Agua", "Jugo", "Pan"], "la lista para contar")
    igual(len(hoja[0]), 3, "no dice cuántos se esperan")
    rechaza("42501", lambda: vende.filas("SELECT * FROM fn_cart_physical_units(%s)", tienda.carrito), "averiguarlo antes de contar")
    rechaza("AP010", lambda: vendedor(Tienda(1).carrito).filas("SELECT * FROM fn_stock_to_count(%s)", caja), "la lista de otro carrito")
    rechaza("AP010", lambda: eva.filas("SELECT * FROM fn_stock_to_count(%s)", caja), "un estudiante")

    todo = lambda **otro: conteo(caja, **otro)
    for texto, productos in (("sin contar", "null"), ("con otra cosa", "{}"), ("sin las unidades", json.dumps([{"product_id": agua}])),
                             ("con unidades negativas", todo(**{agua: -1})), ("con demasiadas", todo(**{agua: 10000}))):
        rechaza("AP013", lambda: cerrar(caja, 0, productos=productos), f"cerrar {texto}")
    rechaza("AP007", lambda: cerrar(caja, 0, productos=todo(**{str(Tienda(1).producto): 1})), "un producto de otro carrito")
    rechaza("AP007", lambda: cerrar(caja, 0, productos=json.dumps(json.loads(todo()) * 2)), "cada producto dos veces")
    texto = rechaza("AP013", lambda: cerrar(caja, 0, productos=json.dumps([{"product_id": agua, "units": 20}])), "contar solo uno")
    ver("Falta contar: Jugo, Pan" in texto, "dice cuáles faltan, no cuántos hay")
    igual(dueno("SELECT count(*) FROM stock_counts WHERE cash_session_id = %s", caja), 0, "nada quedó a medias")

    # Vendió 3 aguas y 1 jugo sin registrar y no lo dijo: el dinero cuadra, los productos no.
    igual(len(vende.filas("SELECT * FROM fn_register_direct_sale(%s, %s::jsonb, 'legal')", caja, json.dumps([{"product_id": agua, "quantity": 4}]))), 1, "una venta sí registrada")
    sin_reglas("UPDATE cash_sessions SET service_date = service_date - 7 WHERE id = %s", caja)     # su turno ya terminó
    cerrar(caja, 4, quien=vende, productos=todo(**{agua: 13, str(jugo): 9}))
    igual(sorted(ADMIN.filas("SELECT product_name, expected_units, counted_units, difference, difference_amount::float, stock_now, counted_by_name"
                             " FROM vw_admin_stock_counts WHERE cash_session_id = %s", caja)),
          [("Agua", 16, 13, -3, -3.0, 14, "Vende Prueba"), ("Jugo", 10, 9, -1, -1.0, 10, "Vende Prueba"), ("Pan", 0, 0, 0, 0.0, 0, "Vende Prueba")],
          "el administrador ve qué falta, cuánto dinero es y quién contó")
    igual(float(ADMIN.uno("SELECT difference FROM vw_cash_sessions WHERE cash_session_id = %s", caja)), 0.0, "aunque el dinero cuadre")
    igual(vende.uno("SELECT count(*) FROM stock_counts"), 0, "quien contó no ve cuánto se esperaba")
    igual(tienda.stock(), 14, "el conteo no cambia el stock: lo decide el administrador")
    ADMIN.uno("SELECT fn_inventory_adjust(%s, %s, -3, 'ADJUSTMENT', 'Faltaban en el conteo')", tienda.carrito, tienda.producto)
    igual((tienda.stock(), dueno("SELECT units FROM fn_cart_physical_units(%s) WHERE product_id = %s", tienda.carrito, agua)), (11, 13), "y con el ajuste cuadra")
    rechaza("AP002", lambda: dueno("UPDATE stock_counts SET counted_units = 16 WHERE cash_session_id = %s RETURNING id", caja), "arreglar un conteo después")
    rechaza("AP002", lambda: dueno("DELETE FROM stock_counts WHERE cash_session_id = %s RETURNING id", caja), "borrarlo")
    igual(entregar(tienda, guardado), "DELIVERED", "lo guardado se entrega igual")
    igual(dueno("SELECT units FROM fn_cart_physical_units(%s) WHERE product_id = %s", tienda.carrito, agua), 11, "y sale de la cuenta al entregarse")

    vacia = ADMIN.uno("INSERT INTO carts (name) VALUES ('Sin productos') RETURNING id")
    sin_nada = ADMIN.uno("SELECT id FROM fn_open_cash_session(%s, 0)", tienda.franja(HOY, vacia))
    ver(cerrar(sin_nada, 0, productos="[]") == sin_nada, "un carrito sin productos se cierra sin contar nada")


@seccion("Al final, todo cuadra (CP-31, CP-62)")
def _():
    igual(dueno("SELECT count(*) FROM vw_ledger_mismatches"), 0, "diferencias entre saldos y libros")
    igual(dueno("SELECT count(*) FROM coin_balances WHERE balance < 0"), 0, "saldos negativos")
    igual(dueno("SELECT count(*) FROM cart_inventory WHERE stock < 0"), 0, "stock negativo")
    igual(dueno("SELECT count(*) FROM orders o WHERE total_amount <> (SELECT COALESCE(sum(line_total) FILTER (WHERE NOT is_free_reward), 0)"
                " FROM order_items i WHERE i.order_id = o.id)"), 0, "pedidos cuyo total no es el de sus líneas")
    igual(dueno("SELECT count(*) FROM (SELECT email_key FROM users WHERE email_key IS NOT NULL GROUP BY 1 HAVING count(*) > 1) x"), 0,
          "buzones con dos cuentas")
    TAREAS.filas("CALL sp_expire_rewards()")
    TAREAS.filas("CALL sp_expire_inactive_coins()")
    TAREAS.filas("SELECT fn_purge_security_data(5000)")
    TAREAS.filas("SELECT fn_purge_unverified_accounts(200)")
    igual(dueno("SELECT count(*) FROM vw_ledger_mismatches"), 0, "y después de las tareas de cada noche")


# ------------------------------------------------------------------------------------------------ arranque

HASH = "{argon2@prueba}$argon2id$v=19$m=19456,t=2,p=1$cHJ1ZWJh$cHJ1ZWJh"
ADMIN = Quien(None, PANEL)
PUERTA = Quien(None, PANEL)                                              # ingresar: el canal del panel, sin nadie todavía
TAREAS = Quien(None, PANEL)
HOY = date.today()


def aplicar(archivo):
    """Una migración en su propia transacción y con los marcadores ya puestos, como Flyway."""
    texto = archivo.read_text(encoding="utf-8").replace("${admin_email}", CORREO_ADMIN).replace("${admin_name}", "Admin Prueba")
    con = conectar(DUENO)
    try:
        with con.transaction():
            con.execute(texto.encode())
    finally:
        con.close()


def encender_docker(version):
    nombre = "amaicoin-suite-" + secrets.token_hex(4)
    clave = secrets.token_hex(12)
    hecho = subprocess.run(["docker", "run", "-d", "--rm", "--name", nombre, "-e", f"POSTGRES_PASSWORD={clave}", "-p", "127.0.0.1::5432",
                            f"postgres:{version}-alpine", "-c", "max_connections=200", "-c", "fsync=off"], capture_output=True, text=True)
    if hecho.returncode:
        sys.exit("Docker no pudo encender PostgreSQL. Enciéndelo, o usa --url:\n" + hecho.stderr.strip())
    puerto = subprocess.run(["docker", "port", nombre, "5432/tcp"], capture_output=True, text=True).stdout.split(":")[-1].strip()
    return nombre, f"postgresql://postgres:{clave}@127.0.0.1:{puerto}/postgres"


def esperar():
    for _ in range(60):
        try:
            with psycopg.connect(url, connect_timeout=2) as con:
                return con.info.server_version
        except psycopg.OperationalError as error:
            ultimo = error
            time.sleep(1)
    sys.exit(f"PostgreSQL no respondió: {ultimo}")


def preparar():
    """La base vacía, su propietario y los roles, como en Supabase. Devuelve los roles que hubo que crear."""
    creados = []
    with psycopg.connect(url, autocommit=True) as con:
        if not con.execute("SELECT rolsuper FROM pg_roles WHERE rolname = current_user").fetchone()[0]:
            sys.exit("Hace falta un superusuario, como postgres: la prueba crea su propia base y actúa con varios roles")
        con.execute(f"DROP DATABASE IF EXISTS {BASE} WITH (FORCE)")
        for rol, opciones in ((DUENO, "NOLOGIN CREATEROLE"), ("amaicoin_app", "NOLOGIN"), ("amaicoin_admin", "NOLOGIN"),
                              (COMUN, "LOGIN IN ROLE amaicoin_app"), (PANEL, "LOGIN IN ROLE amaicoin_admin"),
                              ("anon", "NOLOGIN"), ("authenticated", "NOLOGIN"), ("service_role", "NOLOGIN BYPASSRLS")):
            if not con.execute("SELECT 1 FROM pg_roles WHERE rolname = %s", (rol,)).fetchone():
                con.execute(f"CREATE ROLE {rol} {opciones}")
                creados.append(rol)
        con.execute(f"GRANT amaicoin_app, amaicoin_admin, {COMUN}, {PANEL} TO {DUENO} WITH ADMIN OPTION")
        con.execute(f"CREATE DATABASE {BASE} OWNER {DUENO}")
    return creados


def limpiar(creados):
    for con in _conexiones.values():
        con.close()
    with psycopg.connect(url, autocommit=True) as con:
        con.execute(f"DROP DATABASE IF EXISTS {BASE} WITH (FORCE)")
        # CASCADE: si los roles son nuevos, fue este propietario quien puso amaicoin_admin dentro de amaicoin_app.
        con.execute(f"REVOKE amaicoin_app, amaicoin_admin, {COMUN}, {PANEL} FROM {DUENO} CASCADE")
        for rol in reversed([DUENO] + creados):
            con.execute(f"DROP ROLE IF EXISTS {rol}")


def principal():
    global url, actual, HOY
    opciones = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    opciones.add_argument("--url", help="un PostgreSQL ya encendido, con un superusuario")
    opciones.add_argument("--version", default="16", help="la versión de PostgreSQL en Docker")
    opciones.add_argument("--solo", default="", help="parte del nombre de una sección")
    pedido = opciones.parse_args()
    contenedor, url = (None, pedido.url) if pedido.url else encender_docker(pedido.version)
    creados = None
    try:
        version = esperar()
        creados = preparar()
        actual = "Instalación"
        for archivo in sorted(MIGRACIONES.glob("V*.sql"), key=lambda f: int(re.match(r"V(\d+)", f.name)[1])) + sorted(MIGRACIONES.glob("R__*.sql")):
            aplicar(archivo)
        ADMIN.id = dueno("SELECT id FROM users WHERE role = 'ADMIN'")
        PUERTA.uno("SELECT user_id FROM fn_auth_google_login('google-del-admin', %s, TRUE, 'Admin Prueba')", CORREO_ADMIN)
        ingresar_admin()
        ADMIN.uno("SELECT id FROM fn_publish_legal_document('REGLAMENTO_MONEDAS', 'Reglamento', 'https://ejemplo.invalid/r', repeat('a', 64))")
        HOY = dueno("SELECT fn_local_today()")
        print(f"PostgreSQL {version // 10000}, migraciones aplicadas. Probando:")
        for nombre, prueba in SECCIONES:
            if pedido.solo.lower() not in nombre.lower():
                continue
            actual, antes, inicio, previas = nombre, len(FALLAS), time.monotonic(), aprobadas
            ingresar_admin()                                             # la confirmación dura 5 minutos; la prueba, a veces más
            try:
                prueba()
            except Exception as error:
                donde = [m.lineno for m in traceback.extract_tb(error.__traceback__) if m.name == "_"][-1]
                FALLAS.append((nombre, f"se detuvo en la línea {donde}: {type(error).__name__}: {str(error).splitlines()[0]}"))
            print(f"  {'✔' if len(FALLAS) == antes else '✖'} {nombre}: {aprobadas - previas} en {time.monotonic() - inicio:.1f} s")
            for _, texto in FALLAS[antes:]:
                print(f"      {texto}")
        print(f"\nComprobaciones aprobadas: {aprobadas}   Fallas: {len(FALLAS)}")
    finally:
        if contenedor:                                                   # con él se va todo
            subprocess.run(["docker", "rm", "-f", contenedor], capture_output=True)
        elif creados is not None:
            limpiar(creados)
    sys.exit(1 if FALLAS or not aprobadas else 0)


if __name__ == "__main__":
    principal()
