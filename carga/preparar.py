#!/usr/bin/env python3
"""Prepara una base DE PRUEBAS para medir la carga con JMeter (RNF-REN-01) y la revisa al terminar.

    pip install "psycopg[binary]" cryptography argon2-cffi
    python3 carga/preparar.py --url postgresql://postgres:clave@servidor:5432/postgres
    python3 carga/preparar.py --url ... --topes-reales   con los límites por persona de producción: crea cinco veces más cuentas
    python3 carga/preparar.py --url ... --revisar        después de medir: ¿cuadra todo?

--url es la conexión directa del propietario a una base aparte, que ya tenga las migraciones. Nunca la de producción: los
pedidos y los libros no se pueden borrar. Si encuentra cuentas de verdad, se detiene sin escribir nada.

Crea una escuela que atiende mañana todo el día, 10 productos y las cuentas que hagan falta, y sube los topes de esa base: así
bastan menos cuentas. En carga/salida deja:
    claves.env    JWT_PRIVATE_KEY y JWT_PUBLIC_KEY: el backend que se mide debe arrancar con ellas
    cuentas.csv   una sesión por cuenta, ya firmada, para JMeter. Vale unas horas
    sesiones.csv  las que cada persona de JMeter va renovando. Al medir se gastan: prepara otra vez antes de repetir
Las cuentas tienen contraseña, para medir también el ingreso. Repetirlo renueva las sesiones y mueve la escuela a mañana.
"""
import argparse
import base64
import csv
import hashlib
import json
import math
import secrets
import sys
import time
import uuid
from pathlib import Path

try:
    import psycopg
    from argon2 import PasswordHasher
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import padding, rsa
except ImportError:
    sys.exit('Faltan dependencias:  pip install "psycopg[binary]" cryptography argon2-cffi')

SALIDA = Path(__file__).resolve().parent / "salida"
DOMINIO = "carga.invalid"                                    # un dominio que no existe: nunca saldrá un correo
CLAVE = "un cuy azul en la mitad del mundo"                  # la escribe también amaicoin.jmx
VUELTAS_POR_CUENTA = 10                                      # con los topes altos caben 20 pedidos abiertos por cuenta: así hace unos 5
VUELTAS_CON_TOPES_REALES = 2                                 # con los de producción, 3 y uno solo en efectivo: así hace uno
SESIONES = 1000                                              # personas a la vez que pueden renovar la suya
LOTE = 200
PRODUCTOS = 10
STOCK = 1_000_000
TOPES = ("max_open_orders_per_user", "20"), ("max_open_cash_orders", "20"), ("student_max_units", "1500"), ("new_account_max_units", "1500"), \
        ("deuna_max_unpaid_holds", "100"), ("unproven_stock_pct", "100"), ("person_stock_pct", "100"), ("wallet_pin_threshold_tc", "1000")

CREAR_CUENTAS = """
DO $$
DECLARE v_admin text := current_setting('app.user_id'); v_id uuid;
BEGIN
    INSERT INTO login_attempts (user_id, email_hash, method, success) VALUES (v_admin::uuid, repeat('0', 64), 'GOOGLE', TRUE);   -- regalar monedas pide un ingreso reciente
    FOR n IN %d..%d LOOP
        INSERT INTO users (email, full_name, email_verified_at) VALUES ('carga' || n || '@%s', 'Cuenta Carga', now()) RETURNING id INTO v_id;
        INSERT INTO user_credentials (user_id, password_hash, password_updated_at) VALUES (v_id, '%s', now());
        PERFORM set_config('app.user_id', v_id::text, true);
        PERFORM fn_accept_legal_document(v_id, 'DECLARACION_EDAD');
        PERFORM fn_accept_legal_document(v_id, 'REGLAMENTO_MONEDAS');
        PERFORM set_config('app.user_id', v_admin, true);
        PERFORM fn_coin_admin_adjust(v_id, 1000, 'Prueba de carga', 'ADMIN_GRANT');
    END LOOP;
END $$"""


def uno(con, consulta, *valores):
    cursor = con.execute(consulta, valores)
    fila = cursor.fetchone() if cursor.description else None
    return fila[0] if fila else None


def comprobar_que_es_de_pruebas(con):
    if not uno(con, "SELECT to_regclass('public.orders') IS NOT NULL"):
        sys.exit("Esa base no tiene las tablas: aplica antes las migraciones (README, Publicar)")
    reales = uno(con, "SELECT count(*) FROM users WHERE role <> 'ADMIN' AND email NOT LIKE %s", "%@" + DOMINIO)
    ajenos = uno(con, "SELECT count(*) FROM orders o LEFT JOIN users u ON u.id = o.user_id WHERE u.email IS NULL OR u.email NOT LIKE %s",
                 "%@" + DOMINIO)
    if reales or ajenos:
        sys.exit(f"Me detengo: esa base tiene {reales} cuentas y {ajenos} pedidos de verdad. Usa una aparte, solo para pruebas")


def cuantas_cuentas(peticiones, topes_reales):
    """El plan repite su mezcla cada 100 vueltas. Con un número de cuentas múltiplo de 2 o de 5, a unas les tocaría siempre pedir y a
    otras siempre consultar."""
    cuantas = math.ceil(peticiones / (VUELTAS_CON_TOPES_REALES if topes_reales else VUELTAS_POR_CUENTA))
    while math.gcd(cuantas, 20) != 1:
        cuantas += 1
    return cuantas


def poner_topes(con, reales):
    """Los guarda antes de subirlos, para poder volver a los de producción en la misma base."""
    con.execute("CREATE TABLE IF NOT EXISTS carga_topes (key text PRIMARY KEY, value text NOT NULL)")
    con.execute("ALTER TABLE carga_topes ENABLE ROW LEVEL SECURITY")
    for clave, valor in TOPES:
        con.execute("INSERT INTO carga_topes SELECT key, value FROM app_settings WHERE key = %s ON CONFLICT DO NOTHING", (clave,))
        nuevo = uno(con, "SELECT value FROM carga_topes WHERE key = %s", clave) if reales else valor
        con.execute("UPDATE app_settings SET value = %s WHERE key = %s AND value <> %s", (nuevo, clave, nuevo))


def preparar_tienda(con):
    if not uno(con, "SELECT count(*) FROM legal_documents WHERE code = 'REGLAMENTO_MONEDAS'"):
        con.execute("SELECT fn_publish_legal_document('REGLAMENTO_MONEDAS', 'Reglamento', 'https://carga.invalid/r', repeat('a', 64))")
    dia = uno(con, "SELECT fn_local_today() + 1")
    escuela = uno(con, "SELECT id FROM locations WHERE name = 'Escuela de carga'") \
        or uno(con, "INSERT INTO locations (name) VALUES ('Escuela de carga') RETURNING id")
    carrito = uno(con, "SELECT id FROM carts WHERE name = 'Carrito de carga'") \
        or uno(con, "INSERT INTO carts (name) VALUES ('Carrito de carga') RETURNING id")
    turno = uno(con, "SELECT id FROM schedules WHERE cart_id = %s AND day_of_week = %s", carrito, dia.isoweekday()) \
        or uno(con, "INSERT INTO schedules (cart_id, location_id, slot_name, day_of_week, start_time, end_time)"
                    " VALUES (%s, %s, 'Todo el día', %s, '00:00', '23:59:59') RETURNING id", carrito, escuela, dia.isoweekday())
    productos = [f[0] for f in con.execute("SELECT id FROM products WHERE name LIKE 'Carga %%' ORDER BY name").fetchall()]
    for n in range(len(productos), PRODUCTOS):
        producto = uno(con, "INSERT INTO products (name, price, unit_cost, type) VALUES (%s, 1.10, 0.40, 'PHYSICAL') RETURNING id", f"Carga {n:02}")
        con.execute("INSERT INTO cart_inventory (cart_id, product_id, min_stock) VALUES (%s, %s, 0)", (carrito, producto))
        con.execute("SELECT fn_inventory_adjust(%s, %s, %s, 'RESTOCK', 'Prueba de carga')", (carrito, producto, STOCK))
        productos.append(producto)
    a_las = uno(con, "SELECT to_char((%s::date + time '12:00') AT TIME ZONE fn_app_tz() AT TIME ZONE 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS\"Z\"')", dia)
    return escuela, turno, dia, a_las, productos


def preparar_cuentas(con, cuantas):
    # Los mismos parámetros que PasswordConfig. Todas comparten el hash: calcular miles tardaría más que la medición.
    clave = "{argon2}" + PasswordHasher(time_cost=2, memory_cost=19_456, parallelism=1, hash_len=32, salt_len=16).hash(CLAVE)
    hechas = uno(con, "SELECT count(*) FROM users WHERE email LIKE %s", "%@" + DOMINIO)
    for desde in range(hechas + 1, cuantas + 1, LOTE):
        hasta = min(desde + LOTE - 1, cuantas)
        con.execute(CREAR_CUENTAS % (desde, hasta, DOMINIO, clave))
        print(f"\r  cuentas: {hasta} de {cuantas}", end="", flush=True)
    print()
    con.execute("UPDATE user_credentials c SET password_hash = %s, password_updated_at = now(), password_failed_count = 0, password_locked_until = NULL"
                " FROM users u WHERE u.id = c.user_id AND u.email LIKE %s", (clave, "%@" + DOMINIO))
    return con.execute("SELECT id, email FROM users WHERE email LIKE %s ORDER BY created_at, id LIMIT %s", ("%@" + DOMINIO, cuantas)).fetchall()


def sesiones_que_se_renuevan(con, cuentas):
    """Nacen de un ingreso, como las de verdad. La base guarda solo el hash de cada token."""
    tokens = []
    for cuenta in cuentas[:SESIONES]:
        token = secrets.token_urlsafe(32)
        con.execute("WITH ingreso AS (INSERT INTO login_attempts (user_id, email_hash, method, success)"
                    " VALUES (%(u)s, repeat('0', 64), 'GOOGLE', TRUE) RETURNING id)"
                    " INSERT INTO user_sessions (user_id, family_id, login_attempt_id, refresh_hash, expires_at)"
                    " SELECT %(u)s, gen_random_uuid(), id, %(h)s, now() + interval '30 days' FROM ingreso",
                    {"u": cuenta, "h": hashlib.sha256(token.encode()).hexdigest()})
        tokens.append(token)
    return tokens


def guardar(archivo, filas):
    archivo.touch(mode=0o600)
    with archivo.open("w", newline="", encoding="utf-8") as salida:
        csv.writer(salida, lineterminator="\n").writerows(filas)


def claves():
    """Un par propio de la prueba: así las sesiones de carga no sirven en ningún otro backend."""
    pem = SALIDA / "jwt-privada.pem"
    if not pem.exists():
        nueva = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        pem.touch(mode=0o600)
        pem.write_bytes(nueva.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))
    privada = serialization.load_pem_private_key(pem.read_bytes(), None)
    publica = privada.public_key().public_bytes(serialization.Encoding.PEM, serialization.PublicFormat.SubjectPublicKeyInfo).decode()
    en_una_linea = lambda texto: "".join(l for l in texto.splitlines() if not l.startswith("-----"))
    variables = SALIDA / "claves.env"
    variables.touch(mode=0o600)
    variables.write_text(f"JWT_PRIVATE_KEY={en_una_linea(pem.read_text())}\nJWT_PUBLIC_KEY={en_una_linea(publica)}\n")
    return privada


def sesion(privada, usuario, vence):
    """El mismo JWT que emite JwtService."""
    parte = lambda datos: base64.urlsafe_b64encode(datos).rstrip(b"=")
    datos = {"iss": "amaicoin", "aud": ["amaicoin-api"], "sub": str(usuario), "role": "STUDENT", "sid": str(uuid.uuid4()),
             "iat": int(time.time()), "exp": vence}
    texto = parte(b'{"alg":"RS256"}') + b"." + parte(json.dumps(datos).encode())
    return (texto + b"." + parte(privada.sign(texto, padding.PKCS1v15(), hashes.SHA256()))).decode()


def revisar(con):
    print("Pedidos por estado y forma de pago:")
    for estado, pago, cuantos in con.execute("SELECT status::text, payment_method::text, count(*) FROM orders GROUP BY 1, 2 ORDER BY 1, 2").fetchall():
        print(f"  {estado:22} {pago:12} {cuantos}")
    fallas = {
        "saldos que no cuadran con su libro": "SELECT count(*) FROM vw_ledger_mismatches",
        "productos con stock negativo": "SELECT count(*) FROM cart_inventory WHERE stock < 0",
        "productos cuyo stock no es lo repuesto menos lo pedido":
            "SELECT count(*) FROM cart_inventory ci WHERE stock <> (SELECT COALESCE(sum(delta), 0) FROM inventory_movements m"
            " WHERE m.cart_id = ci.cart_id AND m.product_id = ci.product_id)",
        "pedidos repetidos con la misma clave": "SELECT count(*) FROM (SELECT 1 FROM orders GROUP BY user_id, request_key HAVING count(*) > 1) x"}
    mal = 0
    for que, consulta in fallas.items():
        cuantos = uno(con, consulta)
        mal += cuantos
        print(f"  {'✖' if cuantos else '✔'} {que}: {cuantos}")
    sys.exit(1 if mal else 0)


def principal():
    opciones = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    opciones.add_argument("--url", required=True, help="la conexión del propietario a la base de pruebas")
    opciones.add_argument("--peticiones", type=int, default=81_000, help="cuántas hará JMeter: 45 por segundo en 30 minutos son 81.000")
    opciones.add_argument("--horas", type=float, default=4, help="cuánto valen las sesiones")
    opciones.add_argument("--topes-reales", action="store_true", help="no sube los límites por persona: los deja como en producción")
    opciones.add_argument("--revisar", action="store_true", help="no prepara nada: comprueba cómo quedó la base")
    pedido = opciones.parse_args()
    with psycopg.connect(pedido.url, autocommit=True, prepare_threshold=None) as con:
        comprobar_que_es_de_pruebas(con)
        con.execute("SELECT set_config('app.user_id', (SELECT id::text FROM users WHERE role = 'ADMIN' AND is_active ORDER BY created_at LIMIT 1), false)")
        if pedido.revisar:
            revisar(con)
        SALIDA.mkdir(exist_ok=True)
        poner_topes(con, pedido.topes_reales)
        escuela, turno, dia, a_las, productos = preparar_tienda(con)
        cuentas = preparar_cuentas(con, cuantas_cuentas(pedido.peticiones, pedido.topes_reales))
        guardar(SALIDA / "sesiones.csv", [["renovacion"]] + [[token] for token in sesiones_que_se_renuevan(con, [c for c, _ in cuentas])])
    privada, vence = claves(), int(time.time() + pedido.horas * 3600)
    guardar(SALIDA / "cuentas.csv", [("token", "correo", "producto", "turno", "dia", "escuela", "alas")] + [
        (sesion(privada, cuenta, vence), correo, productos[n % len(productos)], turno, dia, escuela, a_las) for n, (cuenta, correo) in enumerate(cuentas)])
    print(f"Listo: {len(cuentas)} cuentas en {SALIDA}\nArranca el backend que vas a medir con {SALIDA / 'claves.env'} y el perfil carga")


if __name__ == "__main__":
    principal()
