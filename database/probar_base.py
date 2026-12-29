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
import re
import secrets
import subprocess
import sys
import threading
import time
import traceback
import uuid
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
    """Alguien que usa la aplicación: por qué canal entra y con qué identidad."""

    def __init__(self, usuario=None, canal=COMUN):
        self.id, self.canal = usuario, canal

    def filas(self, consulta, *valores, con=None):
        con = con or conexion(self.canal)
        con.execute("SELECT set_config('app.user_id', %s, false)", (str(self.id or ""),))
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
    return (quien or ADMIN).uno("SELECT status::text FROM fn_dispatch_order(%s)", pedido)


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
                "fn_audit_security", "fn_unpaid_limits", "fn_find_account", "fn_email_key", "fn_registration_emails_left"]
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
    ana = estudiante()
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
    rechaza("AP013", lambda: pedir(invitado, tienda, "DEUNA", 11), "un invitado pide 11")

    # 12 personas, 5 unidades, todas con alguna compra ya retirada: nadie más que el stock las frena.
    pequena = Tienda(5)
    clientes = [con_compra(tienda) for _ in range(12)]
    salidas = a_la_vez(12, lambda i, c: pedir(clientes[i], pequena, "CASH", 1, con=c[COMUN]))
    igual((sum(not isinstance(s, str) for s in salidas), salidas.count("AP008"), pequena.stock()), (5, 7, 0), "12 a la vez por 5 unidades")


@seccion("Stock apartado sin pagar")
def _():
    # El ataque que vaciaba un producto: tres pedidos con capturas inventadas desde una cuenta recién creada.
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
    igual(cliente.uno("SELECT units FROM fn_reservable_units(%s)", tienda.carrito), 20, "lo que el catálogo le ofrece a un cliente")
    ADMIN.uno("SELECT fn_inventory_adjust(%s, %s, 20, 'RESTOCK', 'Prueba')", tienda.carrito, tienda.producto)
    pedir(cliente, tienda, "DEUNA", 12)
    rechaza("AP013", lambda: pedir(cliente, tienda, "DEUNA", 9), "21 unidades en dos pedidos")
    segundo = pedir(cliente, tienda, "DEUNA", 8)
    igual(tienda.stock(), 20, "un cliente aparta hasta 20")
    # Validar el pago libera su cupo: ya no es stock sin pagar.
    ADMIN.uno("SELECT fn_validate_deuna_payment(%s, %s)", segundo, "TX" + uuid.uuid4().hex[:12])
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
    igual(con_compra(otra).fila(catalogo, diez.escuela), (4, 4), "el de un cliente que ya retiró una compra")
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
    rechaza("AP007", lambda: entregar(tienda, invitado, vende), "entregar lo de un invitado sin su código")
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
    pedido = pedir(ana, tienda, cantidad=4)
    rechaza("AP012", lambda: entregar(tienda, pedido, vende), "cobrar sin caja")
    rechaza("AP010", lambda: ajeno.uno("SELECT fn_open_cash_session(%s, 0)", tienda.turno), "abrir la caja de otro carrito")
    salidas = a_la_vez(5, lambda i, c: vende.uno("SELECT id FROM fn_open_cash_session(%s, 10)", tienda.turno, con=c[COMUN]))
    igual(dueno("SELECT count(*) FROM cash_sessions WHERE schedule_id = %s", tienda.turno), 1, f"abrir la caja 5 veces a la vez ({salidas})")
    rechaza("AP010", lambda: entregar(tienda, pedido, ajeno), "entregar lo de otro carrito")
    salidas = a_la_vez(6, lambda i, c: vende.uno("SELECT status::text FROM fn_dispatch_order(%s)", pedido, con=c[COMUN]))
    igual((salidas.count("DELIVERED"), salidas.count("AP001")), (1, 5), "entregarlo 6 veces a la vez")
    # 4,00 USD al 2 % y a 1,10 USD cada TC.
    igual(round(saldo(ana), 6), round(0.000001 + 0.072727, 6), "monedas por la compra")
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
    cuenta = Quien(eva.id, PANEL)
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

    def jugar(puntaje):
        partida = leo.uno(empezar, leo.id)
        sin_reglas("UPDATE game_sessions SET started_at = started_at - interval '40 seconds' WHERE id = %s", partida)
        return leo.fila(terminar, partida, leo.id, puntaje)
    igual(jugar(100), (True, 0.005, False), "ganar en fácil")
    igual(jugar(99_999_999)[0::2], (False, True), "un puntaje imposible no gana y queda marcado")
    igual(round(saldo(leo) - antes, 6), 0.005, "lo que se ganó")
    sin_reglas("UPDATE games SET daily_hearts = 20 WHERE code = 'parejas'")
    ganado = sum(jugar(100)[1] for _ in range(19) if saldo(leo) < antes + 0.1)
    ver(ganado + 0.005 <= 0.100001, f"el tope diario de monedas: {ganado + 0.005:.3f}")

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

    PUERTA.uno("SELECT user_id FROM fn_auth_google_login('google-del-admin', %s, TRUE, 'Admin Prueba')", CORREO_ADMIN)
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
    PUERTA.uno("SELECT user_id FROM fn_auth_google_login('google-del-admin', %s, TRUE, 'Admin Prueba')", CORREO_ADMIN)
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
        ADMIN.uno("SELECT id FROM fn_publish_legal_document('REGLAMENTO_MONEDAS', 'Reglamento', 'https://ejemplo.invalid/r', repeat('a', 64))")
        HOY = dueno("SELECT fn_local_today()")
        print(f"PostgreSQL {version // 10000}, migraciones aplicadas. Probando:")
        for nombre, prueba in SECCIONES:
            if pedido.solo.lower() not in nombre.lower():
                continue
            actual, antes, inicio, previas = nombre, len(FALLAS), time.monotonic(), aprobadas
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
