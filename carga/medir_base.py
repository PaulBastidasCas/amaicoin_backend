#!/usr/bin/env python3
"""Mide solo la base con pgbench, o la somete a operaciones al azar y a la vez. No hace falta el backend.

    pip install "psycopg[binary]"          y pgbench, que viene con PostgreSQL
    python3 carga/medir_base.py --url postgresql://postgres:clave@localhost:5432/postgres
    python3 carga/medir_base.py --url ... --historia 200000     con esos pedidos ya entregados (CP-126 y CP-205)
    python3 carga/medir_base.py --url ... --estres 180          en lugar de medir, operaciones al azar esos segundos (CP-142, CP-156)

--url es un superusuario de un PostgreSQL de pruebas. Igual que database/probar_base.py, crea y borra la base amaicoin_suite y no
toca otra. Mide como amaicoin_backend, con RLS por actor: a la tasa del RNF-REN-01 y, después, sin límite. El tiempo de cada
transacción lleva todas sus idas y vueltas. Lo que tarde la red o Spring Boot lo mide el plan de JMeter (preparar.py).
Termina con código 1 si algo falla o si al final los saldos no cuadran con sus libros.
"""

import argparse
import collections
import json
import random
import secrets
import subprocess
import sys
import tempfile
import threading
import time
import uuid
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "database"))
import probar_base as p  # noqa: E402

PERSONAS, PRODUCTOS, PARTIDAS = 2000, 10, 60_000
TASA, LIMITE_MS = 45, 350  # RNF-REN-01
TOPES = {
    "max_open_orders_per_user": "20",
    "max_open_cash_orders": "20",
    "student_max_units": "1500",
    "new_account_max_units": "1500",
    "deuna_max_unpaid_holds": "100",
    "unproven_stock_pct": "100",
    "person_stock_pct": "100",
    "wallet_pin_threshold_tc": "1000",
    "game_max_sessions_per_day": "100",
}

# Lo que en producción hace Java: elegir a la persona, poner su identidad y llamar a la función.
APOYO = """
CREATE SCHEMA carga;
CREATE TABLE carga.personas (n int PRIMARY KEY, id uuid);
CREATE TABLE carga.productos (n int PRIMARY KEY, id uuid);
CREATE TABLE carga.tienda (escuela uuid, turno uuid, vende uuid);
CREATE FUNCTION carga.entrar(p_n bigint) RETURNS text LANGUAGE sql AS
    $$SELECT set_config('app.user_id', (SELECT id::text FROM carga.personas WHERE n = p_n), true)$$;
CREATE FUNCTION carga.pedir(p_pago text, p_lineas bigint, p_desde bigint) RETURNS uuid LANGUAGE sql AS $$
    SELECT id FROM fn_create_order(p_pago::payment_method_enum,
        (SELECT jsonb_agg(jsonb_build_object('product_id', x.id, 'quantity', 1,
                                             CASE WHEN p_pago = 'STORE_COIN' THEN 'unit_coins' ELSE 'unit_price' END,
                                             CASE WHEN p_pago = 'STORE_COIN' THEN 1 ELSE 1.10 END) ORDER BY (x.n * (p_desde + 7)) % 11)
           FROM generate_series(0, p_lineas - 1) g JOIN carga.productos x ON x.n = (p_desde + g) % (SELECT count(*) FROM carga.productos)),
        gen_random_uuid()::text, (SELECT turno FROM carga.tienda), fn_local_today())$$;
CREATE FUNCTION carga.enviar_captura(p_pedido uuid) RETURNS uuid LANGUAGE sql AS $$
    SELECT order_id FROM fn_submit_deuna_receipt('https://img.invalid/' || p_pedido, encode(sha256(p_pedido::text::bytea), 'hex'), 'TX' || p_pedido, p_pedido)$$;
CREATE FUNCTION carga.codigo(p_pedido uuid) RETURNS text LANGUAGE sql SECURITY DEFINER SET search_path = public AS
    $$SELECT pickup_code FROM orders WHERE id = p_pedido$$;
CREATE FUNCTION carga.entregar(p_pedido uuid) RETURNS text LANGUAGE sql AS $$
    SELECT set_config('app.user_id', (SELECT vende::text FROM carga.tienda), true);
    SELECT status::text FROM fn_dispatch_order(p_pedido, carga.codigo(p_pedido))$$;
GRANT USAGE ON SCHEMA carga TO amaicoin_backend;
GRANT SELECT ON ALL TABLES IN SCHEMA carga TO amaicoin_backend;
GRANT EXECUTE ON ALL FUNCTIONS IN SCHEMA carga TO amaicoin_backend;
"""
CANAL = "SET SESSION AUTHORIZATION amaicoin_backend;\n"
EMPIEZA = f"\\set n random(1, {PERSONAS})\n\\set k random(1, 4)\n\\set d random(0, {PRODUCTOS - 1})\n" + CANAL + "BEGIN;\nSELECT carga.entrar(:n);\n"
GUIONES = {
    "efectivo": EMPIEZA + "SELECT carga.pedir('CASH', :k, :d);\nCOMMIT;\n",
    "monedas": EMPIEZA + "SELECT carga.pedir('STORE_COIN', :k, :d);\nCOMMIT;\n",
    # Los dos pasos de DeUna, cada uno en su transacción: su tiempo es el de los dos juntos.
    "deuna": EMPIEZA + "SELECT carga.pedir('DEUNA', :k, :d) AS pedido \\gset\nCOMMIT;\nBEGIN;\nSELECT carga.entrar(:n);\n"
    "SELECT carga.enviar_captura(':pedido');\nCOMMIT;\n",
    "lecturas": EMPIEZA + "SELECT count(*) FROM fn_get_active_catalog((SELECT escuela FROM carga.tienda));\n"
    "SELECT id, status, total_amount FROM orders WHERE user_id = fn_app_user_id() ORDER BY created_at DESC LIMIT 20;\n"
    "SELECT * FROM vw_user_wallet WHERE user_id = fn_app_user_id();\nCOMMIT;\n",
    "juegos": EMPIEZA + "SELECT * FROM fn_get_games();\nSELECT * FROM fn_get_game_levels('parejas');\nCOMMIT;\n",
    "partida": EMPIEZA + "SELECT status FROM fn_game_finish((SELECT id FROM fn_game_start(fn_app_user_id(), 'parejas')), fn_app_user_id(), FALSE, 0, 0);\nCOMMIT;\n",
    "ranking": EMPIEZA + "SELECT * FROM vw_game_leaderboard WHERE game_code = 'parejas';\nSELECT * FROM fn_my_game_week('parejas');\nCOMMIT;\n",
    "pase": EMPIEZA + "SELECT * FROM fn_get_pass();\nSELECT * FROM fn_get_pass_missions();\nSELECT * FROM fn_get_pass_rewards();\nCOMMIT;\n",
    "historia": EMPIEZA + "SELECT carga.entregar(carga.pedir('CASH', :k, :d));\nCOMMIT;\n",
}
PEDIDOS = {"efectivo": 9, "monedas": 9, "deuna": 2, "lecturas": 20}
MEZCLAS = (("Pedidos y lecturas (CP-32)", PEDIDOS), ("Juegos (CP-106)", {"juegos": 1, "partida": 1, "ranking": 1}), ("La pantalla del Pase (CP-106)", {"pase": 1}))


# ------------------------------------------------------------------------------------------------ la base


def instalar():
    """La base de probar_base.py, recién hecha. Devuelve los roles que hubo que crear."""
    creados = p.preparar()
    for archivo in sorted(p.MIGRACIONES.glob("V*.sql"), key=lambda f: int(f.name[1:].split("__")[0])) + sorted(p.MIGRACIONES.glob("R__*.sql")):
        p.aplicar(archivo)
    p.ADMIN.id = p.dueno("SELECT id FROM users WHERE role = 'ADMIN'")
    p.HOY = p.dueno("SELECT fn_local_today()")
    p.PUERTA.uno("SELECT user_id FROM fn_auth_google_login('google-del-admin', %s, TRUE, 'Admin Prueba')", p.CORREO_ADMIN)
    p.ingresar_admin()
    p.ADMIN.uno("SELECT id FROM fn_publish_legal_document('REGLAMENTO_MONEDAS', 'Reglamento', 'https://ejemplo.invalid/r', repeat('a', 64))")
    p.temporada()
    p.encender("parejas")
    return creados


def llenar():
    for clave, valor in TOPES.items():
        p.parametro(clave, valor)
    tienda = p.Tienda(0)
    tienda.caja()
    vende = p.vendedor(tienda.carrito)
    p.conexion(None).execute(APOYO)
    p.conexion(None).execute("INSERT INTO carga.tienda VALUES (%s, %s, %s)", (tienda.escuela, tienda.turno, vende.id))
    for n in range(PRODUCTOS):  # a 1 TC: 1,10 USD
        producto = p.ADMIN.uno("INSERT INTO products (name, price, unit_cost, type) VALUES (%s, 1.10, 0.40, 'PHYSICAL') RETURNING id", f"Producto {n}")
        p.ADMIN.uno("INSERT INTO cart_inventory (cart_id, product_id, min_stock) VALUES (%s, %s, 0) RETURNING id", tienda.carrito, producto)
        p.ADMIN.uno("SELECT fn_inventory_adjust(%s, %s, 1000000, 'RESTOCK', 'Carga')", tienda.carrito, producto)
        p.conexion(None).execute("INSERT INTO carga.productos VALUES (%s, %s)", (n, producto))
    for n in range(1, PERSONAS + 1):
        quien = p.estudiante(monedas=900)
        p.dar_corazones(quien, 1000)
        p.conexion(None).execute("INSERT INTO carga.personas VALUES (%s, %s)", (n, quien.id))
    p.parametro("games_require_purchase", "false")
    p.sin_reglas(
        """INSERT INTO game_sessions (user_id, game_code, level, status, round_hearts, free_hearts, started_at, expires_at, round_seconds, min_seconds, goal_score,
                                               max_score, max_score_per_second, reward_tc, wins_to_level_up, offer_quantity, offer_max_per_week, finished_at, won, hearts_left, score,
                                               reward_store_coin, flagged)
                    SELECT q.id, 'parejas', 'EASY', 'FINISHED', 3, 3, x.a, x.a + interval '3 minutes', 60, 10, 0, 1000, 100, 0.005, 10, 1, 1, x.a + interval '1 minute', FALSE, 0,
                           1 + floor(random() * 900)::int, 0, FALSE
                      FROM generate_series(1, %s) g JOIN carga.personas q ON q.n = g %% %s + 1
                     CROSS JOIN LATERAL (SELECT now() - interval '1 day' * (1 + 60 * random() + 0 * g) AS a) x""",
        PARTIDAS,
        PERSONAS,
    )
    p.sin_reglas("""INSERT INTO user_game_progress (user_id, game_code, week_start, best_score, best_level, best_score_at, week_score, week_level, week_score_at)
                    SELECT s.user_id, 'parejas', fn_game_week_start(fn_local_today()), max(s.score), 'EASY', max(s.finished_at),
                           COALESCE(max(s.score) FILTER (WHERE s.started_at >= fn_local_midnight(fn_game_week_start(fn_local_today()))), 0),
                           CASE WHEN COALESCE(max(s.score) FILTER (WHERE s.started_at >= fn_local_midnight(fn_game_week_start(fn_local_today()))), 0) > 0 THEN 'EASY'::game_level_enum END,
                           max(s.finished_at) FILTER (WHERE s.started_at >= fn_local_midnight(fn_game_week_start(fn_local_today())) AND s.score > 0)
                      FROM game_sessions s GROUP BY s.user_id
                    ON CONFLICT (user_id, game_code) DO UPDATE SET best_score = EXCLUDED.best_score, best_level = EXCLUDED.best_level, best_score_at = EXCLUDED.best_score_at,
                           week_score = EXCLUDED.week_score, week_level = EXCLUDED.week_level, week_score_at = EXCLUDED.week_score_at""")
    p.conexion(None).execute("VACUUM ANALYZE")


# ------------------------------------------------------------------------------------------------ pgbench


def pgbench(carpeta, mezcla, clientes, segundos, tasa=None, transacciones=None):
    """Corre la mezcla y devuelve cuántas transacciones hubo, las que fallaron y lo que tardó cada una, en ms."""
    for viejo in carpeta.glob("tiempos*"):
        viejo.unlink()
    orden = ["pgbench", "-n", "-c", str(clientes), "-j", "2", "-l", "--log-prefix", str(carpeta / "tiempos")]
    orden += ["-t", str(transacciones)] if transacciones else ["-T", str(segundos)]
    orden += ["-R", str(tasa)] if tasa else []
    for guion, peso in mezcla.items():
        (carpeta / f"{guion}.sql").write_text(GUIONES[guion], encoding="utf-8")
        orden += ["-f", f"{carpeta / guion}.sql@{peso}"]
    entorno = {"PGOPTIONS": "-c statement_timeout=5s -c lock_timeout=2s -c jit=off", "PATH": "/usr/bin:/bin:/usr/local/bin"}
    hecho = subprocess.run(orden + [p.psycopg.conninfo.make_conninfo(p.url, dbname=p.BASE)], capture_output=True, text=True, env=entorno)
    # Con tasa, la espera hasta su turno va aparte: la quinta columna es la duración sin ella.
    filas = [linea.split() for archivo in carpeta.glob("tiempos*") for linea in archivo.read_text().splitlines()]
    tiempos = sorted((int(f[2]) - (int(f[6]) if tasa else 0)) / 1000 for f in filas if f[2].isdigit())
    if hecho.returncode or not tiempos:
        sys.exit("pgbench falló:\n" + hecho.stderr[-2000:])
    return len(tiempos), hecho.stderr.count("aborted"), tiempos


def informe(nombre, resultado, segundos=None):
    cuantas, fallidas, t = resultado
    en = lambda parte: t[min(len(t) - 1, int(len(t) * parte))]
    ritmo = f" ({cuantas / segundos:.0f} por segundo)" if segundos else ""
    print(
        f"  {nombre}: {cuantas}{ritmo}, media {sum(t) / len(t):.2f} ms, p95 {en(0.95):.2f}, p99 {en(0.99):.2f}, máximo {t[-1]:.2f}; fallidas {fallidas}", flush=True
    )
    return fallidas


def medir_panel(capturas=60, veces=40):
    """Lo que el administrador tiene abierto todo el turno. La mitad de la historia pasa a ser de DeUna: ahí buscaba números repetidos."""
    p.sin_reglas("""UPDATE orders SET payment_method = 'DEUNA', receipt_sha256 = encode(sha256(id::text::bytea), 'hex'), receipt_image_url = 'https://img.invalid/' || id,
                           receipt_sent_at = created_at, claimed_reference = 'H' || order_code, deuna_reference = 'H' || order_code, validated_by = dispatched_by, validated_at = created_at
                     WHERE status = 'DELIVERED' AND payment_method = 'CASH' AND hashtext(id::text) %% 2 = 0""")
    tienda = p.Tienda(1000)
    for _ in range(capturas):
        quien = p.estudiante()
        p.enviar_captura(quien, p.apartar(quien, tienda))
    p.sin_reglas("UPDATE orders SET receipt_retry_until = now() WHERE receipt_retry_until IS NOT NULL")
    p.conexion(None).execute("VACUUM ANALYZE")
    malas = 0
    for nombre, consulta in (
        ("la cola de capturas", "SELECT * FROM vw_admin_pending_verifications LIMIT 20"),
        ("cuántas esperan", "SELECT * FROM fn_receipts_waiting()"),
        ("las devoluciones", "SELECT * FROM vw_admin_pending_refunds LIMIT 20"),
        ("los pedidos por retirar", "SELECT * FROM vw_vendor_active_orders LIMIT 50"),
        ("la auditoría de pedidos", "SELECT * FROM vw_admin_orders_audit ORDER BY created_at DESC, order_id LIMIT 20"),
    ):
        tiempos = []
        for _ in range(veces):
            inicio = time.perf_counter()
            p.ADMIN.filas(consulta)
            tiempos.append((time.perf_counter() - inicio) * 1000)
        malas += informe(nombre, (veces, sum(t > LIMITE_MS for t in tiempos), sorted(tiempos)))
    return malas


def medir(historia, segundos):
    malas = 0
    with tempfile.TemporaryDirectory() as temporal:
        carpeta = Path(temporal)
        # Nunca se mide con la tabla vacía: PostgreSQL elegiría planes para cero pedidos y los guardaría.
        guardados = historia or PERSONAS
        print(f"Guardando {guardados} pedidos entregados…", flush=True)
        pgbench(carpeta, {"historia": 1}, 8, None, transacciones=guardados // 8)
        p.sin_reglas(
            "UPDATE orders SET created_at = created_at - x.d, dispatched_at = dispatched_at - x.d, service_date = service_date - extract(day FROM x.d)::int"
            " FROM (SELECT id, make_interval(days => 1 + floor(random() * 900)::int) AS d FROM orders WHERE status = 'DELIVERED') x WHERE x.id = orders.id"
        )
        p.conexion(None).execute("VACUUM ANALYZE")
        mezclas = ((f"Pedidos y lecturas con {historia} pedidos guardados (CP-126)", PEDIDOS),) if historia else MEZCLAS
        for nombre, mezcla in mezclas:
            print(nombre)
            resultado = pgbench(carpeta, mezcla, 8, segundos, tasa=TASA)
            malas += informe(f"a {TASA} por segundo", resultado)
            lentas = sum(x > LIMITE_MS for x in resultado[2])
            print(f"    sobre {LIMITE_MS} ms: {lentas}")
            malas += lentas > len(resultado[2]) * 0.05
            malas += informe("sin límite", pgbench(carpeta, mezcla, 10, segundos * 2 // 3), segundos * 2 // 3)
        print("El panel del administrador, con 60 capturas por revisar (CP-205)")
        malas += medir_panel()
    return malas


# ------------------------------------------------------------------------------------------------ estrés

INVARIANTES = {
    "saldos, puntos, corazones y stock iguales a sus libros": "SELECT count(*) FROM vw_ledger_mismatches",
    "pagos por DeUna sin pedido vigente ni devolución": "SELECT count(*) FROM orders o WHERE o.status = 'CANCELLED' AND o.receipt_sent_at > o.cancelled_at"
    " AND o.refunded_at IS NULL AND o.payment_missing_at IS NULL AND NOT fn_refund_pending(o)",
    "pedidos validados sin captura": "SELECT count(*) FROM orders WHERE payment_method = 'DEUNA' AND receipt_sha256 IS NULL AND status NOT IN ('PENDING_VERIFICATION', 'CANCELLED')",
    "saldos negativos": "SELECT count(*) FROM coin_balances WHERE balance < 0",
    "stock negativo": "SELECT count(*) FROM cart_inventory WHERE stock < 0",
    "pedidos cuyo total no es el de sus líneas": "SELECT count(*) FROM orders o WHERE total_amount <> (SELECT COALESCE(sum(line_total) FILTER (WHERE NOT is_free_reward), 0) FROM order_items i WHERE i.order_id = o.id)",
    "stock apartado que no es el de los pedidos abiertos": "SELECT count(*) FROM (SELECT order_id FROM inventory_movements WHERE order_id IS NOT NULL AND delta <> 0 GROUP BY order_id HAVING sum(delta) > 0) x",
    "monedas de un pedido acreditadas dos veces": "SELECT count(*) FROM (SELECT 1 FROM coin_ledger WHERE order_id IS NOT NULL GROUP BY order_id, reason, user_id HAVING count(*) > 1) x",
    "premios reservados sin un pedido abierto": "SELECT count(*) FROM user_rewards r LEFT JOIN orders o ON o.id = r.claimed_order_id WHERE r.status = 'RESERVED' AND (o.id IS NULL OR o.status IN ('DELIVERED', 'CANCELLED', 'ABANDONED'))",
    "ediciones limitadas vendidas de más": "SELECT count(*) FROM products p WHERE max_supply < (SELECT count(*) FROM user_avatar_items i WHERE i.product_id = p.id)",
    "dos partidas en curso": "SELECT count(*) FROM (SELECT 1 FROM game_sessions WHERE status = 'STARTED' GROUP BY user_id HAVING count(*) > 1) x",
    "estudiantes sin personaje o con dos": "SELECT count(*) FROM users u WHERE role = 'STUDENT' AND anonymized_at IS NULL AND (SELECT count(*) FROM user_avatar_equipped e WHERE e.user_id = u.id AND e.slot = 'CHARACTER') <> 1",
    "canjes que no coinciden con su código": "SELECT count(*) FROM physical_codes c WHERE redemptions_count <> (SELECT count(*) FROM code_redemptions r WHERE r.code_id = c.id)",
    "faltas que no se contaron": "SELECT count(*) FROM users u WHERE anonymized_at IS NULL AND abandoned_orders_count <> (SELECT count(*) FROM orders o WHERE o.user_id = u.id"
    " AND o.payment_method IN ('CASH', 'STORE_COIN') AND (o.total_amount > 0 OR o.total_coins > 0) AND (o.status = 'ABANDONED' OR o.late_cancelled_at IS NOT NULL))",
    "un cambio de captura sin cerrar": "SELECT count(*) FROM orders WHERE discarded_receipt_url IS NOT NULL AND receipt_retry_until IS NOT NULL",
    "efectivo por cobrar en una caja cerrada": "SELECT count(*) FROM orders o JOIN cash_sessions c ON c.schedule_id = o.schedule_id AND c.service_date = o.service_date WHERE c.closed_at IS NOT NULL AND o.status = 'PENDING_CASH' AND o.total_amount > 0",
}


def estresar(segundos, conexiones, cuentas=14):
    """Muchas conexiones hacen a la vez y al azar todo lo que se puede hacer, sobre pocas cuentas y productos escasos."""
    COMUN, PANEL, ADMIN = p.COMUN, p.PANEL, p.ADMIN
    p.parametro("games_require_purchase", "false")
    tienda = p.Tienda(30)
    productos = [tienda.producto, tienda.nuevo_producto(8), tienda.nuevo_producto(3)]
    vecino = ADMIN.uno("INSERT INTO carts (name) VALUES ('Vecino') RETURNING id")
    tienda.franja(tienda.dia, vecino)
    for producto in productos:
        ADMIN.uno("INSERT INTO cart_inventory (cart_id, product_id, min_stock) VALUES (%s, %s, 0) RETURNING id", vecino, producto)
    vendedores = [p.vendedor(tienda.carrito), p.vendedor(vecino)]
    caja = tienda.caja()
    prenda = lambda **mas: p.digital("Prenda", "AVATAR_ITEM", "0.20", avatar_slot="HAT", avatar_asset_key="p_" + uuid.uuid4().hex[:8], **mas)
    digitales = [
        prenda(),
        prenda(max_supply=3),
        p.digital("Corazones", "DIGITAL_HEART", "0.10", digital_amount=2, game_code="parejas"),
        p.dueno("SELECT id FROM products WHERE type = 'PASS' AND is_active"),
        p.dueno("SELECT id FROM products WHERE type = 'CHARACTER_CHANGE' AND is_active LIMIT 1"),
    ]
    personajes = [f[0] for f in p.conexion(p.DUENO).execute("SELECT p.id FROM products p WHERE p.is_active AND fn_is_starter_character(p)").fetchall()]
    codigos = [f[0] for f in ADMIN.filas("SELECT fn_generate_physical_codes(NULL, 40, 1, NULL, 5, 'AMAI', 0.1)")]
    gente = [p.estudiante(monedas=20) for _ in range(cuentas)]
    precios = {x: (float(p.dueno("SELECT price FROM products WHERE id = %s", x)), float(p.en_monedas(x))) for x in productos + digitales}
    cuenta, raros, candado, fin = collections.Counter(), collections.Counter(), threading.Lock(), time.monotonic() + segundos

    def hilo(numero):
        azar = random.Random(numero)
        with p.conectar(COMUN) as comun, p.conectar(PANEL) as panel, p.conectar() as libre:
            uno = lambda quien, consulta, *v: quien.uno(consulta, *v, con=panel if quien.canal == PANEL else comun)
            de = lambda *estados: next(
                iter(libre.execute("SELECT id FROM orders WHERE status::text = ANY (%s) ORDER BY random() LIMIT 1", (list(estados),)).fetchall()), (uuid.uuid4(),)
            )[0]
            busca = lambda consulta, *v: next(iter(libre.execute(consulta, v).fetchall()), (uuid.uuid4(),))[0]
            alguien = lambda: azar.choice(gente)

            def lineas(pago, de_donde):
                elegidos = azar.sample(de_donde, azar.randint(1, min(3, len(de_donde))))
                return [p.linea(x, 1, precios[x][pago == "STORE_COIN"], pago == "STORE_COIN") for x in elegidos]

            def pedir(pago, invitado=False, de_donde=productos):
                return p.pedir(p.Quien() if invitado else alguien(), tienda, pago, lineas=lineas(pago, de_donde), clave=secrets.token_hex(16), con=comun)

            def propio(consulta, *estados):
                pedido = de(*estados)
                return uno(p.Quien(busca("SELECT user_id FROM orders WHERE id = %s", pedido)), consulta, pedido)

            def jugar():
                quien = alguien()
                partida = uno(quien, "SELECT id FROM fn_game_start(%s, 'parejas')", quien.id)
                return uno(quien, "SELECT status::text FROM fn_game_finish(%s, %s, FALSE, %s, 0)", partida, quien.id, 0)

            def eliminar():
                """Una cuenta se elimina y otra persona se registra en su lugar."""
                puesto = azar.randrange(cuentas)
                uno(ADMIN, "SELECT fn_anonymize_user(%s, 'Prueba')", gente[puesto].id)
                correo = uuid.uuid4().hex
                nueva = p.Quien(uno(p.PUERTA, "SELECT user_id FROM fn_auth_google_login(%s, %s, TRUE, 'Ana Prueba')", correo, correo + "@gmail.com"))
                for documento in ("DECLARACION_EDAD", "REGLAMENTO_MONEDAS"):
                    uno(nueva, "SELECT id FROM fn_accept_legal_document(%s, %s)", nueva.id, documento)
                uno(ADMIN, "SELECT fn_coin_admin_adjust(%s, 20, 'Prueba', 'ADMIN_GRANT')", nueva.id)
                gente[puesto] = nueva

            def vencer():
                libre.execute("SET session_replication_role = replica")
                libre.execute(
                    "UPDATE orders SET pickup_until = now() - interval '1 second' WHERE id = %s", (de("PENDING_CASH", "PENDING_VERIFICATION", "VERIFIED"),)
                )
                libre.execute("SET session_replication_role = origin")
                p.TAREAS.filas("CALL sp_close_finished_shifts()", con=panel)

            referencia = lambda: "TX" + secrets.token_hex(6)

            def enviar_captura():
                """La de un pedido apartado o ya vencido; a veces dos personas envían la misma, o alguien la envía dos veces."""
                pedido, cliente, qr = next(
                    iter(
                        libre.execute(
                            "SELECT id, user_id, qr_token FROM orders WHERE payment_method = 'DEUNA' AND (receipt_sha256 IS NULL OR receipt_retry_until > now() OR random() < 0.1) ORDER BY random() LIMIT 1"
                        ).fetchall()
                    ),
                    (uuid.uuid4(), None, "no-existe"),
                )
                captura = secrets.token_hex(32) if azar.random() < 0.9 else "a" * 64
                return uno(
                    p.Quien(cliente),
                    "SELECT order_id FROM fn_submit_deuna_receipt('https://img.invalid/x', %s, %s, %s, %s)",
                    captura,
                    referencia(),
                    pedido if cliente else None,
                    None if cliente else qr,
                )

            def pasar_gracia():
                """Ya no se puede cambiar la captura ni anular sin falta. Salta los pedidos en uso: dos de estos a la vez no se esperan."""
                libre.execute("SET session_replication_role = replica")
                libre.execute(
                    "UPDATE orders SET receipt_retry_until = CASE WHEN receipt_retry_until IS NOT NULL THEN now() - interval '1 second' END,"
                    " free_cancel_until = CASE WHEN free_cancel_until IS NOT NULL THEN now() - interval '1 second' END"
                    " WHERE id IN (SELECT id FROM orders WHERE id = ANY (%s) ORDER BY id FOR UPDATE SKIP LOCKED)",
                    ([de("PENDING_CASH", "PENDING_VERIFICATION") for _ in range(6)],),
                )
                libre.execute("SET session_replication_role = origin")

            def soltar():
                libre.execute("SET session_replication_role = replica")
                libre.execute(
                    "UPDATE orders SET receipt_due_at = now() - interval '1 second' WHERE id = (SELECT id FROM orders WHERE status = 'PENDING_VERIFICATION'"
                    " AND receipt_sha256 IS NULL ORDER BY random() LIMIT 1)"
                )
                libre.execute("SET session_replication_role = origin")
                p.TAREAS.filas("CALL sp_expire_receipt_holds()", con=panel)

            def con_quien(consulta, *v, admin=False):
                quien = alguien()
                return uno(ADMIN if admin else quien, consulta, quien.id, *v)

            operaciones = {
                "pedir en efectivo": (6, lambda: pedir("CASH")),
                "pedir por transferencia": (6, lambda: pedir("DEUNA")),
                "apartar para transferir": (6, lambda: p.apartar(alguien() if azar.random() < 0.7 else p.Quien(), tienda, con=comun, clave=secrets.token_hex(16))),
                "enviar la captura": (8, enviar_captura),
                "soltar lo que no se pagó": (3, soltar),
                "pedir con monedas": (6, lambda: pedir("STORE_COIN")),
                "pedir como invitado": (3, lambda: pedir("DEUNA", True)),
                "comprar algo digital": (4, lambda: pedir(azar.choice(["STORE_COIN", "DEUNA", "CASH"]), de_donde=digitales)),
                "agregar una línea": (3, lambda: propio(f"SELECT fn_add_order_item(%s, '{json.dumps(p.linea(azar.choice(productos)))}'::jsonb)", "PENDING_CASH")),
                "quitar una línea": (2, lambda: propio("SELECT fn_remove_order_item((SELECT id FROM order_items WHERE order_id = %s LIMIT 1))", "PENDING_CASH")),
                "anular": (4, lambda: propio("SELECT fn_cancel_order(%s)", "PENDING_CASH", "VERIFIED", "PENDING_VERIFICATION")),
                "anular desde el panel": (2, lambda: uno(ADMIN, "SELECT fn_cancel_order(%s, 'OUT_OF_STOCK')", de("PENDING_CASH", "VERIFIED"))),
                "validar un pago": (6, lambda: uno(ADMIN, "SELECT fn_validate_deuna_payment(%s, %s, %s)", de("PENDING_VERIFICATION"), referencia(), azar.random() < 0.9)),
                "corregir una validación": (
                    2,
                    lambda: uno(
                        ADMIN,
                        "SELECT fn_admin_fix_validation(%s, 'Prueba', %s)",
                        busca("SELECT id FROM orders WHERE validated_at IS NOT NULL AND payment_method = 'DEUNA' ORDER BY random() LIMIT 1"),
                        azar.choice([None, None, referencia()]),
                    ),
                ),
                "dejar pasar los minutos de gracia": (4, pasar_gracia),
                "rechazar un comprobante": (3, lambda: uno(ADMIN, "SELECT fn_reject_deuna_receipt(%s, %s)", de("PENDING_VERIFICATION"), azar.random() < 0.3)),
                "levantar un bloqueo": (3, lambda: con_quien("SELECT id FROM fn_unblock_user(%s)", admin=True)),
                "entregar": (8, lambda: uno(ADMIN, "SELECT fn_dispatch_order(%s)", de("PENDING_CASH", "VERIFIED"))),
                "entregar con su código": (
                    8,
                    lambda: uno(
                        azar.choice(vendedores),
                        "SELECT fn_dispatch_order(p_code => %s)",
                        str(busca("SELECT pickup_code FROM orders WHERE status IN ('VERIFIED', 'PENDING_CASH') ORDER BY random() LIMIT 1")),
                    ),
                ),
                "registrar una devolución": (
                    2,
                    lambda: uno(ADMIN, "SELECT fn_register_refund((SELECT order_id FROM vw_admin_pending_refunds ORDER BY random() LIMIT 1), 'R')"),
                ),
                "reclamar": (2, lambda: propio("SELECT id FROM fn_open_receipt_claim(%s, 'TX1')", "CANCELLED")),
                "responder un reclamo": (
                    2,
                    lambda: uno(
                        ADMIN, "SELECT id FROM fn_resolve_receipt_claim((SELECT id FROM receipt_claims WHERE status = 'OPEN' LIMIT 1), 'HONEST_MISTAKE', 'Prueba')"
                    ),
                ),
                "vender sin pedido": (
                    3,
                    lambda: uno(
                        vendedores[0],
                        "SELECT id FROM fn_register_direct_sale(%s, %s::jsonb, %s)",
                        caja,
                        json.dumps([{"product_id": str(azar.choice(productos)), "quantity": 1}]),
                        uuid.uuid4().hex,
                    ),
                ),
                "anular una venta": (
                    1,
                    lambda: uno(vendedores[0], "SELECT id FROM fn_void_direct_sale(%s, 'Prueba')", busca("SELECT id FROM direct_sales ORDER BY random() LIMIT 1")),
                ),
                "reponer stock": (
                    5,
                    lambda: uno(
                        ADMIN,
                        "SELECT fn_inventory_adjust(%s, %s, %s, 'RESTOCK', 'Prueba')",
                        azar.choice([tienda.carrito, vecino]),
                        azar.choice(productos),
                        azar.randint(1, 6),
                    ),
                ),
                "registrar una merma": (1, lambda: uno(ADMIN, "SELECT fn_inventory_adjust(%s, %s, -1, 'SHRINKAGE', 'Prueba')", vecino, azar.choice(productos))),
                "girar": (3, lambda: con_quien("SELECT prize_label FROM fn_spin_roulette(%s, %s)", azar.random() < 0.7)),
                "jugar": (5, jugar),
                "canjear un código": (2, lambda: con_quien("SELECT code FROM fn_redeem_code(%s, %s)", azar.choice(codigos))),
                "cambiar de personaje": (
                    2,
                    lambda: con_quien("SELECT paid_tc FROM fn_change_character(%s, %s, %s::numeric)", azar.choice(personajes), azar.choice([0, 0.25])),
                ),
                "regalar monedas": (2, lambda: con_quien("SELECT fn_coin_admin_adjust(%s, 2, 'Prueba', 'ADMIN_GRANT')", admin=True)),
                "regalar giros": (2, lambda: con_quien("SELECT fn_admin_wallet_adjust(%s, 'SPINS', 3, 'Prueba')", admin=True)),
                "regalar un premio": (2, lambda: con_quien("SELECT fn_admin_grant_reward(%s, %s, 1, 'Prueba')", azar.choice(productos), admin=True)),
                "regalar el Pase": (1, lambda: con_quien("SELECT fn_admin_grant_pass(%s, 'Prueba')", admin=True)),
                "dejar vencer un plazo": (3, vencer),
                "eliminar una cuenta": (0.3, eliminar),
            }
            nombres, pesos = list(operaciones), [peso for peso, _ in operaciones.values()]
            while time.monotonic() < fin:
                nombre = azar.choices(nombres, pesos)[0]
                try:
                    operaciones[nombre][1]()
                    salida = "aceptadas"
                except p.psycopg.Error as error:
                    salida = (
                        "rechazadas"
                        if (error.sqlstate or "").startswith("AP0") or error.sqlstate in ("23505", "23514", "42501")
                        else f"{nombre}: {error.sqlstate} {str(error).splitlines()[0][:120]}"
                    )
                with candado:
                    (cuenta if salida in ("aceptadas", "rechazadas") else raros)[salida] += 1

    def renovar_ingreso():
        while time.monotonic() < fin:  # el panel pide un ingreso y el PIN cada 5 minutos para regalar monedas
            p.ingresar_admin()
            time.sleep(min(60, max(0, fin - time.monotonic())))

    hilos = [threading.Thread(target=hilo, args=(i,)) for i in range(conexiones)] + [threading.Thread(target=renovar_ingreso)]
    [h.start() for h in hilos]
    [h.join() for h in hilos]
    print(
        f"{sum(cuenta.values()) + sum(raros.values())} operaciones en {segundos} segundos con {conexiones} conexiones: {cuenta['aceptadas']} aceptadas, {cuenta['rechazadas']} rechazadas con su motivo"
    )
    for que, veces in raros.most_common(20):
        print(f"  sin traducir, {veces}: {que}")
    rotos = {nombre: cuantos for nombre, consulta in INVARIANTES.items() if (cuantos := p.dueno(consulta))}
    print(f"Invariantes: {len(INVARIANTES) - len(rotos)} de {len(INVARIANTES)}" + "".join(f"\n  {n}: {c}" for n, c in rotos.items()))
    return len(raros) + len(rotos)


def principal():
    opciones = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    opciones.add_argument("--url", required=True, help="un PostgreSQL de pruebas, con un superusuario")
    opciones.add_argument("--segundos", type=int, default=30, help="cuánto dura cada medición a la tasa del RNF-REN-01")
    opciones.add_argument("--historia", type=int, default=0, help="pedidos ya entregados antes de medir")
    opciones.add_argument("--estres", type=int, default=0, help="segundos de operaciones al azar, en lugar de medir")
    opciones.add_argument("--conexiones", type=int, default=24, help="cuántas a la vez en el estrés")
    pedido = opciones.parse_args()
    p.url, p.actual = pedido.url, "Medición"
    print(f"PostgreSQL {p.esperar() // 10000}. Instalando la base…", flush=True)
    creados = None
    try:
        creados = instalar()
        if pedido.estres:
            malas = estresar(pedido.estres, pedido.conexiones)
        else:
            llenar()
            malas = medir(pedido.historia, pedido.segundos)
            descuadres = p.dueno("SELECT count(*) FROM vw_ledger_mismatches")
            print(f"Diferencias entre saldos y libros: {descuadres}")
            malas += descuadres
    finally:
        if creados is not None:
            p.limpiar(creados)
    sys.exit(1 if malas or p.FALLAS else 0)


if __name__ == "__main__":
    principal()
