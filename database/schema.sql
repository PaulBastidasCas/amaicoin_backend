-- ============================================================================
--  AMAICOIN · ESQUEMA (PostgreSQL 15 o superior; probado en PostgreSQL 15 a 18)
-- ============================================================================
--  AmaiCoin (amai = dulce, en japonés). Es la primera versión que se instala: no hay datos previos que migrar.
--  Tienda con pre-pedidos para carritos que venden a la entrada y a la salida de escuelas, juego y una sola moneda.
--
--  QUÉ HACE LA BASE Y QUÉ HACE JAVA
--    Base: restricciones, stock, dinero, pedidos, premios, credenciales y qué filas ve
--          cada quien (RLS). No confía en que el backend no tenga errores.
--    Java: sesiones, correos, avatar, reportes, simulador, guardarraíles e indicadores
--          (consultas_reportes.sql) y las tareas programadas.
--
--  REGLAS QUE NO SE NEGOCIAN
--    · Dinero, pedidos y premios solo cambian por funciones; la aplicación no tiene
--      INSERT ni UPDATE en esas tablas. Quién actuó es siempre app.user_id.
--    · Los libros (stock, corazones y giros, monedas) son de solo inserción, también para
--      el propietario, y los saldos son su caché.
--    · Una sola moneda: TiendaCoin (TC). Se gana en fragmentos con las compras y el
--      juego, y solo sirve dentro de AmaiCoin: no se retira, no se convierte en
--      dinero, no se transfiere entre estudiantes. No existe ninguna función para eso.
--    · TC no se vende. Es un programa de fidelización: ningún producto, función ni
--      parámetro permite comprarlo con dinero.
--    · 1 TC equivale a 1,10 USD siempre, al ganarlo y al gastarlo.
--    · Con TC se paga cualquier producto. Las promociones y los productos especiales se
--      pagan solo con TC y tienen su propio precio en TC.
--    · Lo pagado con dinero se devuelve en dinero; lo pagado con TC vuelve en TC.
--    · Invitado: solo transferencia DeUna, sin cédula ni otro dato personal. Retira con
--      el QR o con un código secreto que la base genera. Ve las promociones y los productos especiales; para
--      comprarlos crea una cuenta.
--    · Con cuenta: efectivo, transferencia DeUna o TiendaCoin.
--    · Transferir va en dos pasos: primero se aparta el pedido (10 minutos) y después se transfiere y se envía la
--      captura. La que llega tarde no revive el pedido, pero deja la devolución por revisar. Quien en un día aparta dos
--      y no los paga, no paga por transferencia hasta el siguiente.
--    · Nadie vacía un producto: hay topes para quien no ha pagado, para las cuentas nuevas y los invitados, y una
--      persona lleva hasta el 60 % de lo que queda (sección 9.5.1).
--    · Lo pagado y no retirado se guarda hasta el último turno del siguiente día de clases y se
--      entrega en cualquier carrito de esa escuela. Después lo resuelve un administrador.
--    · Se pide solo para el mismo día, con cualquier medio de pago: el stock es uno por carrito, y un pedido para
--      otro día dejaría sin vender lo de hoy. Lo que pasa a otro día es solo el retiro de lo ya pagado.
--    · Lo no pagado (efectivo) se libera 5 minutos después del turno y se penaliza:
--      1 aviso, 2 suspende el efectivo 30 días, 3 bloquea la cuenta. Vencido el plazo, ni el
--      estudiante ni el vendedor lo anulan: así nadie esquiva la falta. Anularlo con el turno empezado también cuenta,
--      y ya no se le quitan productos.
--    · Lo pagado con TC no lo anula el estudiante con el turno empezado: se le guarda. Si no lo retira en todo su
--      plazo, las monedas vuelven y cuenta como una falta.
--    · El premio por referido lo activa solo la primera compra con dinero del invitado.
--    · Un solo orden de bloqueo para todo (sección 8.6): sin interbloqueos.
--    · Cada turno abre y cierra su caja; sin caja abierta no se cobra en efectivo. Si nadie la
--      abrió, el carrito no atendió: lo pedido en efectivo se anula sin falta.
--    · Suspender un día o cambiar una franja, un carrito o una escuela recalcula solo los pedidos
--      abiertos: nadie recibe una falta por un turno que el negocio no atendió.
--    · Lo digital (prendas, personajes, corazones, Pase, cambio de personaje) se compra con TC, por
--      DeUna o en efectivo en un carrito: el vendedor cobra, despacha y llega al instante. Si no se
--      paga se anula sin falta, salvo que le guardara una copia de una edición limitada.
--    · Comprobantes DeUna falsos: el primero avisa y el segundo suspende la transferencia 30 días. Quien
--      sí pagó reclama durante 30 días y el ADMIN vuelve a revisar la captura ya subida: si el dinero
--      está, se le devuelve, deja de contar y la suspensión se levanta sola.
--    · Parámetros bloqueados (solo los cambia una migración del propietario):
--      el valor del TC, los días de anticipación (ninguno) y la venta de giros, que nace apagada: la suerte no se compra.
--    · La ruleta nunca entrega TC, ni promete más premios físicos de los que hay en stock.
--    · Personajes (espacio CHARACTER): al registrarse a cada estudiante le toca uno de los iniciales,
--      perro o gato, al azar. El primer cambio es gratis y los siguientes cuestan TC. Los personajes
--      nuevos se venden como cualquier ítem de avatar, y ponerse uno comprado no cuesta.
--    · Cada juego (games) tiene tres niveles (game_levels): fácil, medio y difícil. Cada nivel fija su
--      duración, los corazones de la ronda, el puntaje creíble y el premio, que nunca baja al subir. Diez
--      victorias seguidas abren el siguiente. Encima rigen tres topes comunes: partidas por día, TC por día y, en 30
--      días, el 5 % de lo que el estudiante compró con dinero: sin comprar se juega, pero no se ganan monedas.
--    · Cada domingo a las 00:00 todos vuelven al nivel fácil y empieza el ranking de juegos de la semana.
--    · Corazones y vidas son lo mismo. Son de cada juego: los gratis vuelven cada día a las 00:00; los
--      extra se compran o se ganan, no vencen y se gastan después. Una ronda se juega con los del nivel
--      (3, 3 y 2). Si pierde alguno pero no todos, los recupera todos; si los pierde todos, abandona o la
--      deja vencer, se gastan.
--    · Los corazones extra se venden desde el inicio con TC, por transferencia o en efectivo
--      (heart_sales_enabled lo apaga). También se ganan comprando en el carrito, en la ruleta, en el Pase
--      y en los rankings. Son juegos de habilidad con premios fijos: con dinero no se compran giros.
--    · Pase AmaiCoin: temporadas de tres meses con 10 niveles que se suben con misiones (jugar, ganar o
--      comprar) y siempre se pueden completar sin gastar. Cada nivel tiene un premio gratuito y otro para
--      quien compró el Pase. Los marcos no se venden ni se regalan: solo salen en el nivel 10 comprado.
--    · Una partida se juzga con las reglas que el juego tenía al empezarla, aunque después cambien.
--    · Quién ganó y el puntaje los dice la PWA y se pueden falsear: por eso los límites, la revisión
--      del ADMIN (fn_admin_void_game_session, fn_admin_reset_game_progress) y que los rankings de
--      juegos premien solo con corazones.
--    · Dos canales de conexión. El común (amaicoin_backend) atiende a estudiantes, vendedores e invitados;
--      el de administración (amaicoin_backend_admin), al ADMIN, el ingreso, las sesiones y las credenciales. En
--      el común nadie es ADMIN, aunque declare su identificador: ni una inyección SQL acredita monedas.
--    · Un ADMIN entra solo con Google, con la verificación en dos pasos activada en su cuenta de Google.
--    · La contraseña se define al abrir el enlace del correo, nunca al registrarse: quien registra un correo
--      ajeno no deja ninguna clave puesta.
--    · Tres contraseñas malas bloquean por un rato que crece (5, 10, 20, 40 y 60 minutos). El PIN, de 4 a 6
--      dígitos, se bloquea hasta definir otro con el enlace del correo; el de un ADMIN, 15 minutos.
--    · El PIN y el ingreso reciente valen solo para la sesión que los confirmó. Un ADMIN necesita los dos para lo
--      que mueve dinero o da permisos.
--    · Una sesión dura como mucho 90 días desde el ingreso, por más que se renueve.
--    · Sin reglamento publicado (con su hash) no hay monedas, Pase, ruleta ni juego: el ADMIN lo
--      publica con fn_publish_legal_document.
--
--  INSTALACIÓN
--    La carga el propietario (en Supabase, postgres, que NO es superusuario). Con Flyway:
--    V1 = secciones 1 a 18 y 20, V2 = primer ADMIN, R = sección 19 (repetible). La sección 19 no
--    toca flyway_schema_history: Flyway la tiene en uso mientras migra y se bloquearían. Desde la
--    sección 1 lo que se crea nace cerrado para PUBLIC y los roles de la API de Supabase: si la
--    sección 19 no llegara a aplicarse, nada queda expuesto.
--    Cada migración nueva (V3, V4…) obliga a repetir la sección 19: generar_migraciones.py escribe en R la
--    huella de todas las V, así R cambia y Flyway la vuelve a aplicar en el mismo despliegue.
--
--  Códigos de error propios (SQLSTATE) para mapear en el backend:
--    AP001 transición de estado inválida      AP012 turno, caja o plazo de retiro
--    AP002 dato inmutable o fuera del ledger  AP013 límite, ajuste o devolución inválida
--    AP003 cliente bloqueado o no elegible    AP014 promoción, Pase o canal de pago
--    AP004 código físico inválido             AP015 partida del juego inválida
--    AP005 voto inválido                      AP016 configuración inválida
--    AP006 saldo insuficiente                 AP017 falta aceptar o publicar el reglamento
--    AP007 pedido/producto inconsistente      AP018 falta el PIN, confirmarlo o volver a ingresar
--    AP008 stock insuficiente                 AP019 contraseña o PIN bloqueados
--    AP009 ruleta: giro no disponible         AP020 token o sesión inválidos
--    AP010 actor no autorizado                AP021 falta confirmar un número que no coincide
--    AP011 premio o edición no disponible     AP022 eso solo se compra con una cuenta
--    42501 (de PostgreSQL) permiso denegado: la aplicación intentó escribir fuera de la API
--
--  Tareas programadas (hora de Ecuador; Java las llama sin actor):
--    cada minuto     CALL sp_expire_receipt_holds();    -- apartados sin captura
--    cada 5 min      CALL sp_close_finished_shifts();   -- pedidos con plazo vencido y
--                                                       -- partidas abandonadas
--    diario 00:10    CALL sp_expire_rewards();
--    diario 00:20    CALL sp_expire_inactive_coins();   -- TC, 180 días sin actividad
--    diario 03:00    fn_purge_security_data() y fn_purge_unverified_accounts(), por lotes   -- intentos, enlaces,
--                                                       -- sesiones viejas y cuentas sin confirmar
--    lunes 00:05     CALL sp_close_ranking('WEEKLY_POINTS');
--    domingo 00:30   CALL sp_close_ranking('WEEKLY_GAME');      -- un podio por cada juego; los tres
--                                                       -- cierres recuperan periodos pendientes
--    diario 00:40    CALL sp_roll_pass_season();        -- siguiente temporada del Pase
--    día 1, 00:10    CALL sp_close_ranking('MONTHLY_AVATAR');
--    diario 03:30    fn_receipts_to_purge() y fn_mark_receipts_purged()   -- capturas de
--                                                       -- más de 90 días (Java las borra en Cloudinary)
--
--  Qué usuario usa el backend: amaicoin_backend_admin si el JWT es de un ADMIN, si la ruta es de ingreso
--  o de cuenta (/api/auth, /api/account) o si es una tarea programada; amaicoin_backend en todo lo demás.
--
--  El backend declara en cada transacción quién actúa y desde qué sesión:
--  SELECT set_config('app.user_id', '<uuid>', true), set_config('app.session_id', '<uuid>', true)
--  (equivale a SET LOCAL; con el pooler de Supabase en modo transacción, nunca un SET de sesión).
--  Sin ese dato la base trata la petición como anónima: RLS no muestra filas
--  privadas y las operaciones de dinero responden AP010.
-- ============================================================================


-- ============================================================================
-- 1. EXTENSIONES, ZONA HORARIA Y UTILIDADES BASE
-- ============================================================================
-- Antes de crear nada: los objetos de este esquema nacen sin permisos para PUBLIC ni para los
-- roles de la API REST de Supabase, que por defecto los recibirían todos. El permiso de
-- PUBLIC sobre las funciones es global: solo se retira sin IN SCHEMA.
ALTER DEFAULT PRIVILEGES REVOKE EXECUTE ON ROUTINES FROM PUBLIC;
DO $$
DECLARE v_role text;
BEGIN
    FOREACH v_role IN ARRAY ARRAY['anon', 'authenticated', 'service_role'] LOOP
        CONTINUE WHEN NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = v_role);
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON TABLES FROM %I', v_role);
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON SEQUENCES FROM %I', v_role);
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON ROUTINES FROM %I', v_role);
        -- Flyway creó su historial antes de esta migración, con los permisos por defecto.
        IF to_regclass('public.flyway_schema_history') IS NOT NULL THEN
            EXECUTE format('REVOKE ALL ON public.flyway_schema_history FROM %I', v_role);
        END IF;
    END LOOP;
END $$;

CREATE EXTENSION IF NOT EXISTS pgcrypto;
CREATE EXTENSION IF NOT EXISTS btree_gist;   -- para EXCLUDE con uuid/smallint

-- Zona horaria del negocio. Si algún día cambia, se modifica solo aquí.
-- Las funciones con RETURN son una sola expresión: PostgreSQL la resuelve al crearlas (no dependen del
-- search_path) y la incorpora en la consulta que la usa, sin costo de llamada. Las que leen tablas
-- están en plpgsql, que guarda su plan en la sesión; en SQL se volverían a planificar cada vez.
CREATE FUNCTION fn_app_tz() RETURNS text
LANGUAGE sql IMMUTABLE PARALLEL SAFE RETURN 'America/Guayaquil'::text;

-- Identificador nuevo (UUID versión 7): empieza por la hora, así que lo reciente queda junto en los índices
-- y guardar un pedido no toca páginas repartidas por toda la historia. users, user_sessions y auth_tokens
-- usan uno del todo aleatorio: el de un estudiante es público y no debe decir cuándo se registró.
CREATE FUNCTION fn_new_id() RETURNS uuid
LANGUAGE sql VOLATILE PARALLEL SAFE
RETURN encode(set_bit(set_bit(overlay(uuid_send(gen_random_uuid())
              PLACING substring(int8send((extract(epoch FROM clock_timestamp()) * 1000)::bigint) FROM 3) FROM 1 FOR 6),
              52, 1), 53, 1), 'hex')::uuid;

CREATE FUNCTION fn_local_now() RETURNS timestamp
LANGUAGE sql STABLE PARALLEL SAFE RETURN now() AT TIME ZONE fn_app_tz();

CREATE FUNCTION fn_local_today() RETURNS date
LANGUAGE sql STABLE PARALLEL SAFE RETURN (now() AT TIME ZONE fn_app_tz())::date;

-- Instante (timestamptz) en que empieza un día local.
CREATE FUNCTION fn_local_midnight(p_date date) RETURNS timestamptz
LANGUAGE sql IMMUTABLE PARALLEL SAFE RETURN p_date::timestamp AT TIME ZONE fn_app_tz();

CREATE FUNCTION fn_week_start(p_date date) RETURNS date   -- lunes ISO: ranking de puntos
LANGUAGE sql IMMUTABLE PARALLEL SAFE RETURN date_trunc('week', p_date::timestamp)::date;

CREATE FUNCTION fn_game_week_start(p_date date) RETURNS date   -- domingo: niveles y rankings de los juegos
LANGUAGE sql IMMUTABLE PARALLEL SAFE RETURN p_date - extract(dow FROM p_date)::int;

CREATE FUNCTION fn_month_start(p_date date) RETURNS date
LANGUAGE sql IMMUTABLE PARALLEL SAFE RETURN date_trunc('month', p_date::timestamp)::date;

-- Usuario autenticado que el backend declara con SET LOCAL app.user_id. Un valor que no es un
-- identificador detiene la operación (22P02): no se trata como una petición anónima.
CREATE FUNCTION fn_app_user_id() RETURNS uuid
LANGUAGE sql STABLE PARALLEL SAFE RETURN NULLIF(current_setting('app.user_id', true), '')::uuid;

-- La sesión desde la que actúa: su familia (sid del JWT), que Java declara junto al usuario. Lo que se confirma con el PIN
-- o con un ingreso reciente vale solo para ella.
CREATE FUNCTION fn_app_session_id() RETURNS uuid
LANGUAGE sql STABLE PARALLEL SAFE RETURN NULLIF(current_setting('app.session_id', true), '')::uuid;

-- Cédula ecuatoriana: 10 dígitos, provincia 01-24 o 30, tercer dígito < 6, módulo 10.
CREATE FUNCTION fn_cedula_ec_valida(p text) RETURNS boolean
LANGUAGE sql IMMUTABLE PARALLEL SAFE AS $$
  SELECT CASE
    WHEN p IS NULL OR p !~ '^\d{10}$' THEN FALSE
    WHEN NOT (substr(p,1,2)::int BETWEEN 1 AND 24 OR substr(p,1,2) = '30') THEN FALSE
    WHEN substr(p,3,1)::int >= 6 THEN FALSE
    ELSE (SELECT (10 - SUM(CASE WHEN d > 9 THEN d - 9 ELSE d END) % 10) % 10 = substr(p,10,1)::int
          FROM (SELECT substr(p,i,1)::int * CASE WHEN i % 2 = 1 THEN 2 ELSE 1 END AS d
                FROM generate_series(1,9) AS i) x)
  END
$$;

-- Enmascara un texto dejando visibles sus últimos p_keep caracteres.
CREATE FUNCTION fn_mask_tail(p text, p_keep int DEFAULT 4) RETURNS text
LANGUAGE sql IMMUTABLE PARALLEL SAFE RETURN repeat('*', greatest(length(p) - p_keep, 0)) || right(p, p_keep);

CREATE FUNCTION fn_mask_cedula(p text) RETURNS text
LANGUAGE sql IMMUTABLE PARALLEL SAFE RETURN fn_mask_tail(p, 4);

-- Nombre público para rankings: alias o "Nombre I." (no expone el nombre completo).
CREATE FUNCTION fn_public_name(p_full_name text, p_display_name text) RETURNS text
LANGUAGE sql IMMUTABLE PARALLEL SAFE
RETURN COALESCE(NULLIF(trim(p_display_name), ''),
                trim(split_part(trim(p_full_name), ' ', 1) || ' ' ||
                     CASE WHEN split_part(trim(p_full_name), ' ', 2) <> ''
                          THEN left(split_part(trim(p_full_name), ' ', 2), 1) || '.' ELSE '' END));

-- Número uniforme en (0, 1] con el generador criptográfico de pgcrypto.
-- La ruleta entrega premios con valor monetario: random() no se usa porque su
-- secuencia es reproducible si se conoce la semilla del proceso.
CREATE FUNCTION fn_random_uniform() RETURNS double precision
LANGUAGE sql VOLATILE PARALLEL SAFE
RETURN ((('x' || encode(gen_random_bytes(7), 'hex'))::bit(56)::bigint) + 1)::double precision / 72057594037927936.0;

-- updated_at genérico.
CREATE FUNCTION fn_touch_updated_at() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    NEW.updated_at := now();
    RETURN NEW;
END $$;

-- updated_at + version. Si el UPDATE no cambió version (no vino de Hibernate,
-- p. ej. un trigger o un procedimiento), la incrementa para que JPA detecte
-- que su entidad quedó obsoleta (OptimisticLockException en vez de pisar datos).
CREATE FUNCTION fn_touch_versioned() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    NEW.updated_at := now();
    IF NEW.version = OLD.version THEN
        NEW.version := OLD.version + 1;
    END IF;
    RETURN NEW;
END $$;

-- Tablas de solo inserción (libros e historiales). Sin excepciones ni modo
-- mantenimiento: ni la aplicación ni el propietario modifican un movimiento con
-- una sentencia normal. Sirve también para bloquear TRUNCATE.
CREATE FUNCTION fn_forbid_modification() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION USING ERRCODE = 'AP002',
        MESSAGE = format('La tabla %s es de solo inserción: registra un movimiento compensatorio', TG_TABLE_NAME);
END $$;

-- ¿El rol actual es (miembro de) el propietario de la tabla del trigger?
CREATE FUNCTION fn_is_table_owner(p_rel oid) RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN pg_has_role(current_user, (SELECT relowner FROM pg_class WHERE oid = p_rel), 'MEMBER');
END $$;

-- Contexto privilegiado: el propietario de la base (migraciones) o una función
-- SECURITY DEFINER de este esquema, que ya validó al actor. Las guardas de
-- autorización de los triggers solo se saltan en este contexto; las reglas de
-- negocio (máquinas de estado, saldos) se aplican siempre.
CREATE FUNCTION fn_is_privileged() RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN pg_has_role(current_user, (SELECT proowner FROM pg_proc WHERE oid = 'public.fn_is_privileged()'::regprocedure), 'MEMBER');
END $$;

-- Quien se conecta como propietario no tiene sesión y ya puede todo: lo que se confirma por sesión no es para él. INTERNA.
CREATE FUNCTION fn_is_owner_connection() RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN pg_has_role(session_user, (SELECT proowner FROM pg_proc WHERE oid = 'public.fn_is_owner_connection()'::regprocedure), 'MEMBER');
END $$;

-- SHA-256 en hexadecimal (64 caracteres). Los tokens de sesión, de desbloqueo
-- y de verificación solo se guardan así: quien lea la base no puede usarlos.
CREATE FUNCTION fn_sha256_hex(p text) RETURNS varchar
LANGUAGE sql IMMUTABLE PARALLEL SAFE RETURN encode(digest(p, 'sha256'), 'hex')::varchar;

-- El buzón al que llega un correo: sin lo que sigue a un «+» y, en Gmail, sin puntos.
CREATE FUNCTION fn_email_key(p_email text) RETURNS text
LANGUAGE sql IMMUTABLE PARALLEL SAFE
RETURN (SELECT CASE WHEN d IN ('gmail.com', 'googlemail.com') THEN replace(l, '.', '') || '@gmail.com' ELSE l || '@' || d END
          FROM (SELECT COALESCE(NULLIF(split_part(split_part(e, '@', 1), '+', 1), ''), split_part(e, '@', 1)) AS l, split_part(e, '@', 2) AS d
                  FROM (SELECT lower(trim(p_email)) AS e) x) y);

-- Un número de transacción sin mayúsculas, espacios ni guiones: así lo compara uq_orders_deuna_reference.
CREATE FUNCTION fn_reference_key(p_reference text) RETURNS text
LANGUAGE sql IMMUTABLE PARALLEL SAFE RETURN upper(regexp_replace(p_reference, '[^A-Za-z0-9]', '', 'g'));

-- Token aleatorio de 256 bits en base64url (43 caracteres), para enlaces de
-- correo y refresh tokens. Se devuelve una sola vez y nunca se guarda en claro.
CREATE FUNCTION fn_random_token() RETURNS text
LANGUAGE sql VOLATILE PARALLEL SAFE
RETURN rtrim(translate(encode(gen_random_bytes(32), 'base64'), '+/', '-_'), '=');

-- Código corto legible sin 0/O/1/I (referidos).
CREATE FUNCTION fn_random_code(p_len int DEFAULT 8) RETURNS varchar
LANGUAGE plpgsql VOLATILE PARALLEL SAFE AS $$
DECLARE b bytea := gen_random_bytes(p_len); v text := '';
BEGIN
    FOR i IN 0 .. p_len - 1 LOOP
        v := v || substr('ABCDEFGHJKLMNPQRSTUVWXYZ23456789', get_byte(b, i) % 32 + 1, 1);
    END LOOP;
    RETURN v;
END $$;


-- ============================================================================
-- 2. TIPOS ENUMERADOS
-- ============================================================================
CREATE TYPE user_role_enum AS ENUM (
    'STUDENT',   -- cliente registrado: pide, juega y usa monedas
    'VENDOR',    -- vendedor: cobra y despacha en los carritos que tiene asignados
    'ADMIN'      -- administrador: catálogo, pagos y auditoría
);

CREATE TYPE ranking_kind_enum AS ENUM (
    'WEEKLY_POINTS',   -- puntos por compras
    'MONTHLY_AVATAR',  -- votos del concurso de avatares
    'WEEKLY_GAME'      -- mejor puntaje de la semana, uno por juego
);

CREATE TYPE product_type_enum AS ENUM (
    'PHYSICAL',        -- Dulces, alimentos y bebidas (se retiran en el carrito)
    'DIGITAL_HEART',   -- Corazones extra de un juego o, sin game_code, de todos los encendidos (digital_amount por unidad)
    'DIGITAL_SPIN',    -- Paquete de giros (digital_amount = giros por unidad)
    'AVATAR_ITEM',     -- Personaje, prenda, accesorio, mascota, efecto o fondo
    'PASS',            -- Pase AmaiCoin: abre los premios comprados de la temporada en curso
    'CHARACTER_CHANGE' -- Cambio de personaje comprado (digital_amount = cambios por unidad)
);

CREATE TYPE avatar_rarity_enum AS ENUM ('COMMON', 'UNCOMMON', 'RARE', 'EPIC', 'LEGENDARY');

CREATE TYPE payment_method_enum AS ENUM (
    'DEUNA',       -- Transferencia con comprobante validado por el Admin
    'CASH',        -- Efectivo al retirar en el carrito
    'STORE_COIN'   -- TiendaCoin: se debita al crear el pedido
);

CREATE TYPE order_status_enum AS ENUM (
    'PENDING_VERIFICATION', -- DeUna: comprobante subido, falta validación del Admin
    'PENDING_CASH',         -- Efectivo: se cobra al entregar
    'VERIFIED',             -- Pago confirmado (DeUna validado o TiendaCoin debitado)
    'DELIVERED',            -- Entregado (cierra la venta y dispara recompensas)
    'CANCELLED',            -- Anulado (ver cancel_reason)
    'ABANDONED'             -- No retirado al cierre del turno
);

CREATE TYPE cancel_reason_enum AS ENUM (
    'INVALID_RECEIPT',       -- Comprobante DeUna inválido (Admin)
    'CUSTOMER_REQUEST',      -- El cliente lo anuló
    'OUT_OF_STOCK',          -- No se pudo surtir
    'NOT_VERIFIED_IN_TIME',  -- Se venció sin validar el pago (revisar reembolso)
    'NO_SERVICE',            -- El carrito no atendió ese turno (feriado, cambio de franja o caja sin abrir)
    'UNCLAIMED',             -- Pagado y nunca retirado: el administrador cerró el caso
    'NOT_PAID',              -- Solo digital en efectivo que nadie pagó en su turno (sin falta)
    'ADMIN'                  -- Otra decisión administrativa
);

CREATE TYPE refund_method_enum AS ENUM (
    'DEUNA',       -- dinero devuelto por DeUna (exige referencia)
    'CASH',        -- dinero devuelto en efectivo (exige número de recibo)
    'STORE_COIN'   -- TiendaCoin devuelto solo, únicamente si el pedido se pagó con TiendaCoin
);

CREATE TYPE receipt_claim_status_enum AS ENUM (
    'OPEN',            -- el cliente pidió que se revise otra vez su captura
    'PAYMENT_FOUND',   -- el dinero sí llegó: la marca se quita y se le devuelve
    'HONEST_MISTAKE',  -- no llegó, pero fue un error sin mala fe: deja de contar como falso
    'REJECTED'         -- la captura no era de un pago: todo queda como estaba
);

CREATE TYPE reward_source_enum AS ENUM (
    'DEFAULT', 'PURCHASE', 'DAILY_ROULETTE', 'WEEKLY_RANKING',
    'MONTHLY_AVATAR_RANKING', 'GAME_RANKING', 'PHYSICAL_CODE', 'ADMIN_GRANT', 'GAME',
    'PASS'               -- premio de un nivel del Pase
);

CREATE TYPE reward_status_enum AS ENUM ('AVAILABLE', 'RESERVED', 'CLAIMED', 'EXPIRED');

CREATE TYPE wallet_currency_enum AS ENUM ('POINTS', 'HEARTS', 'SPINS', 'CHARACTER_CHANGES');   -- HEARTS: siempre con game_code

CREATE TYPE ledger_reason_enum AS ENUM (
    'ORDER_DELIVERED',        -- puntos por compra despachada
    'ORDER_BONUS',            -- corazones extra de regalo por una compra física
    'PURCHASE',               -- corazones, giros o cambios de personaje comprados
    'DAILY_ROULETTE', 'WEEKLY_RANKING', 'MONTHLY_AVATAR_RANKING', 'GAME_RANKING', 'PHYSICAL_CODE', 'GAME',
    'PASS',                   -- premio de un nivel del Pase
    'SPIN_USED', 'HEART_USED',
    'HEART_RETURNED',         -- no perdió la ronda: recupera los que puso
    'CHARACTER_CHANGE_USED',  -- usó un cambio de personaje comprado
    'ADMIN_GRANT', 'ADMIN_ADJUSTMENT'
);

CREATE TYPE inventory_reason_enum AS ENUM (
    'RESTOCK', 'ORDER_RESERVED', 'ORDER_RELEASED', 'ADJUSTMENT', 'SHRINKAGE',
    'DIRECT_SALE',        -- (−) vendido en el carrito sin pedido
    'DIRECT_SALE_VOID'    -- (+) venta directa anulada
);

-- TiendaCoin.
CREATE TYPE coin_reason_enum AS ENUM (
    'PURCHASE_CASHBACK',      -- (+) fragmentos por compra pagada con dinero
    'PASS_BONUS',             -- (+) fragmentos extra del Pase AmaiCoin
    'PASS_REWARD',            -- (+) premio de un nivel del Pase
    'REFERRAL_BONUS',         -- (+) premio por referir o ser referido
    'GAME_REWARD',            -- (+) partida de un juego
    'WEEKLY_RANKING',         -- (+) premio del ranking semanal
    'MONTHLY_AVATAR_RANKING', -- (+) premio del concurso de avatares
    'GAME_RANKING',           -- (+) premio del ranking semanal de un juego
    'PHYSICAL_CODE',          -- (+) código físico canjeado
    'ORDER_PAYMENT',          -- (−) pago de un pedido
    'ORDER_PAYMENT_REFUND',   -- (+) devolución de un pedido pagado con TiendaCoin
    'CHARACTER_CHANGE',       -- (−) cambio de personaje después del gratuito
    'EXPIRED',                -- (−) vencimiento por inactividad
    'ADMIN_GRANT',            -- (+) regalo del administrador
    'ADMIN_ADJUSTMENT'        -- (±) corrección del administrador
);

-- Dificultad, de menor a mayor: el orden del enumerado es el de los niveles.
CREATE TYPE game_level_enum AS ENUM ('EASY', 'MEDIUM', 'HARD');

CREATE TYPE game_session_status_enum AS ENUM (
    'STARTED',    -- en curso
    'FINISHED',   -- terminó con un puntaje
    'ABANDONED',  -- el estudiante salió: sin puntaje ni premio, y puede empezar otra
    'EXPIRED'     -- superó la duración máxima
);

-- Pase de temporada.
CREATE TYPE pass_track_enum AS ENUM (
    'FREE',       -- para todos los estudiantes
    'PREMIUM'     -- solo para quien compró el Pase
);

CREATE TYPE pass_mission_enum AS ENUM (
    'PLAY_GAMES',     -- jugar rondas, ganadas o perdidas
    'WIN_GAMES',      -- ganar rondas
    'BUY_ORDERS',     -- compras de al menos min_order_usd
    'BUY_PRODUCTS'    -- unidades de un producto o, sin producto, de cualquiera del carrito
);

-- Seguridad y autenticación.
CREATE TYPE auth_token_purpose_enum AS ENUM (
    'EMAIL_VERIFY',    -- confirmar el correo de una cuenta con contraseña
    'ACCOUNT_UNLOCK',  -- desbloquear la contraseña tras los intentos fallidos
    'PASSWORD_RESET',  -- restablecer la contraseña olvidada
    'PIN_RESET'        -- definir un PIN nuevo: lo olvidó o lo bloqueó por intentos fallidos
);

CREATE TYPE login_method_enum AS ENUM ('GOOGLE', 'PASSWORD');

CREATE TYPE audit_category_enum AS ENUM (
    'DATA',       -- cambio de un dato administrativo (precio, rol, premio, horario...)
    'SECURITY'    -- evento de seguridad (bloqueo, reutilización de token, sesión revocada...)
);


-- ============================================================================
-- 3. CONFIGURACIÓN DEL NEGOCIO
-- ============================================================================
-- Cada parámetro declara su tipo y, si es un número, su rango. Un trigger valida el valor
-- antes de guardarlo y exige rol ADMIN para cambiarlo. Los bloqueados solo cambian con una migración
-- del propietario. Todo cambio queda en audit_log con su autor.
CREATE TABLE app_settings (
    key          VARCHAR(60) PRIMARY KEY CHECK (key ~ '^[a-z0-9_]+$'),
    value        TEXT NOT NULL,
    value_type   VARCHAR(10) NOT NULL DEFAULT 'TEXT' CHECK (value_type IN ('INT', 'NUMERIC', 'BOOL', 'TEXT', 'UUID')),
    min_value    NUMERIC,                          -- rango admitido; el panel lo muestra junto al campo
    max_value    NUMERIC,
    is_sensitive BOOLEAN NOT NULL DEFAULT FALSE,   -- mueve dinero o seguridad: se audita y se resalta en el panel
    is_locked    BOOLEAN NOT NULL DEFAULT FALSE,   -- solo lo cambia el propietario (migración)
    description  VARCHAR(250),
    updated_by   UUID,                               -- FK a users (sección 4)
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_setting_range CHECK (
        CASE WHEN value_type IN ('INT', 'NUMERIC') THEN min_value IS NOT NULL AND max_value IS NOT NULL AND min_value <= max_value
             ELSE min_value IS NULL AND max_value IS NULL END)
);


CREATE FUNCTION fn_setting_text(p_key text) RETURNS text
LANGUAGE plpgsql STABLE AS $$
DECLARE v text;
BEGIN
    SELECT value INTO v FROM app_settings WHERE key = p_key;
    IF v IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = format('Falta la configuración "%s" en app_settings', p_key);
    END IF;
    RETURN v;
END $$;

CREATE FUNCTION fn_setting_int(p_key text) RETURNS int
LANGUAGE sql STABLE RETURN fn_setting_text(p_key)::int;

CREATE FUNCTION fn_setting_numeric(p_key text) RETURNS numeric
LANGUAGE sql STABLE RETURN fn_setting_text(p_key)::numeric;

CREATE FUNCTION fn_setting_bool(p_key text) RETURNS boolean
LANGUAGE sql STABLE RETURN fn_setting_text(p_key)::boolean;

-- UUID opcional ('' = sin valor), p. ej. el producto premio del ranking semanal.
CREATE FUNCTION fn_setting_uuid(p_key text) RETURNS uuid
LANGUAGE sql STABLE RETURN NULLIF(fn_setting_text(p_key), '')::uuid;

CREATE FUNCTION fn_app_settings_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_num   numeric;
    v_actor uuid := fn_app_user_id();
    v_owner boolean := fn_is_table_owner(TG_RELID);
    v_other numeric;
BEGIN
    IF TG_OP = 'INSERT' AND NOT v_owner THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'Solo el propietario de la base crea parámetros nuevos';
    END IF;
    IF TG_OP = 'UPDATE' AND NOT v_owner
       AND (NEW.key <> OLD.key OR NEW.value_type <> OLD.value_type OR NEW.is_sensitive <> OLD.is_sensitive
            OR NEW.is_locked <> OLD.is_locked
            OR NEW.min_value IS DISTINCT FROM OLD.min_value OR NEW.max_value IS DISTINCT FROM OLD.max_value) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'Solo el propietario cambia el tipo, el rango o la protección de un parámetro';
    END IF;

    -- El valor debe corresponder a su tipo.
    BEGIN
        CASE NEW.value_type
            WHEN 'INT'     THEN v_num := NEW.value::int;
            WHEN 'NUMERIC' THEN v_num := NEW.value::numeric;
            WHEN 'BOOL'    THEN NEW.value := (NEW.value::boolean)::text;   -- normaliza a true/false
            WHEN 'UUID'    THEN NEW.value := COALESCE(NULLIF(trim(NEW.value), '')::uuid::text, '');
            ELSE NULL;
        END CASE;
    EXCEPTION WHEN invalid_text_representation OR numeric_value_out_of_range THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016',
            MESSAGE = format('El valor "%s" no es válido para %s (%s)', NEW.value, NEW.key, NEW.value_type);
    END;

    -- Rango declarado. NaN e Infinity son números válidos para PostgreSQL y quedan fuera.
    IF NEW.value_type IN ('INT', 'NUMERIC') AND NOT (v_num BETWEEN NEW.min_value AND NEW.max_value) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016',
            MESSAGE = format('%s admite de %s a %s', NEW.key, trim_scale(NEW.min_value), trim_scale(NEW.max_value));
    END IF;
    IF NEW.key = 'store_coin_name' AND trim(NEW.value) = '' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'El nombre de la moneda no puede quedar vacío';
    END IF;
    -- Una clave mal escrita dejaría sin avatar inicial a los estudiantes nuevos.
    IF NEW.key = 'default_avatar_items' AND TG_OP = 'UPDATE' AND EXISTS (
           SELECT 1 FROM unnest(string_to_array(NEW.value, ',')) k
            WHERE NOT EXISTS (SELECT 1 FROM products p WHERE p.avatar_asset_key = k AND p.price = 0 AND p.avatar_slot <> 'CHARACTER'
                                 AND p.is_active AND NOT p.is_exclusive AND NOT p.members_only AND NOT p.requires_promotion)) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'Cada ítem inicial debe ser una prenda gratuita y activa, no un personaje (claves separadas por comas)';
    END IF;
    IF NEW.key = 'google_allowed_domains' AND lower(replace(NEW.value, ' ', '')) !~ '^([a-z0-9-]+(\.[a-z0-9-]+)+(,|$))*$' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'Escribe dominios como utn.edu.ec, separados por comas, o deja el campo vacío';
    END IF;
    -- Sin arbitraje: los dos premios por referido, el de quien invita y el del invitado, no pueden sumar más de
    -- la mitad de la compra mínima que los activa, en dólares (si no, fabricar cuentas daría saldo gratis).
    IF NEW.key IN ('referral_bonus_tc', 'referral_min_order_usd') THEN
        SELECT value::numeric INTO v_other FROM app_settings
         WHERE key = CASE NEW.key WHEN 'referral_bonus_tc' THEN 'referral_min_order_usd' ELSE 'referral_bonus_tc' END;
        IF v_other IS NOT NULL AND
           (CASE NEW.key WHEN 'referral_bonus_tc' THEN v_num ELSE v_other END)
           * 2 * (SELECT value::numeric FROM app_settings WHERE key = 'store_coin_usd_value')
           > (CASE NEW.key WHEN 'referral_bonus_tc' THEN v_other ELSE v_num END) / 2 THEN
            RAISE EXCEPTION USING ERRCODE = 'AP016',
                MESSAGE = 'Los dos premios por referido juntos no pueden superar la mitad de la compra mínima que los activa';
        END IF;
    END IF;

    -- Pares que deben guardar un orden.
    SELECT value::numeric INTO v_other FROM app_settings
     WHERE key = CASE NEW.key WHEN 'abandon_cash_threshold' THEN 'abandon_block_threshold'
                              WHEN 'login_lockout_minutes'  THEN 'login_lockout_max_minutes'
                              WHEN 'session_refresh_days'   THEN 'session_absolute_days' END;
    IF FOUND AND v_num > v_other THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = format('%s no puede superar %s', NEW.key, trim_scale(v_other));
    END IF;
    SELECT value::numeric INTO v_other FROM app_settings
     WHERE key = CASE NEW.key WHEN 'abandon_block_threshold'   THEN 'abandon_cash_threshold'
                              WHEN 'login_lockout_max_minutes' THEN 'login_lockout_minutes'
                              WHEN 'session_absolute_days'     THEN 'session_refresh_days' END;
    IF FOUND AND v_num < v_other THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = format('%s no puede ser menor que %s', NEW.key, trim_scale(v_other));
    END IF;
    -- Una partida no puede prometer más de lo que se gana en todo el día (la otra mitad de esta
    -- regla está en fn_game_levels_guard).
    IF NEW.key = 'game_daily_coin_cap' AND TG_OP = 'UPDATE' THEN
        SELECT max(reward_tc) INTO v_other FROM game_levels;
        IF v_num < v_other THEN
            RAISE EXCEPTION USING ERRCODE = 'AP016',
                MESSAGE = format('%s no puede ser menor que %s, lo que paga una victoria del nivel más generoso', NEW.key, trim_scale(v_other));
        END IF;
    END IF;
    -- Un premio mal configurado impediría cerrar el ranking.
    IF NEW.key IN ('weekly_ranking_reward_product_id', 'monthly_avatar_reward_item_id') AND NEW.value <> ''
       AND NOT EXISTS (SELECT 1 FROM products p WHERE p.id = NEW.value::uuid AND NOT p.pass_only
                          AND CASE NEW.key WHEN 'monthly_avatar_reward_item_id' THEN p.type = 'AVATAR_ITEM' ELSE p.type <> 'PASS' END) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016',
            MESSAGE = 'El premio debe ser un producto existente que no sea exclusivo del Pase: el mensual, un ítem de avatar; el semanal, cualquiera menos el Pase';
    END IF;

    -- Los parámetros bloqueados solo se cambian con una migración del propietario.
    IF TG_OP = 'UPDATE' AND NEW.is_locked AND NEW.value IS DISTINCT FROM OLD.value AND NOT v_owner THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010',
            MESSAGE = format('%s está bloqueado: solo se cambia con una migración revisada', NEW.key);
    END IF;
    -- Cualquier parámetro lo cambia solo un administrador (o el propietario).
    IF TG_OP = 'UPDATE' AND NEW.value IS DISTINCT FROM OLD.value
       AND NOT v_owner AND NOT fn_user_has_role(v_actor, 'ADMIN') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010',
            MESSAGE = format('Solo un administrador cambia %s', NEW.key);
    END IF;

    NEW.updated_by := v_actor;
    NEW.updated_at := now();
    RETURN NEW;
END $$;

CREATE TRIGGER trg_10_app_settings_guard
    BEFORE INSERT OR UPDATE ON app_settings
    FOR EACH ROW EXECUTE FUNCTION fn_app_settings_guard();
CREATE TRIGGER trg_app_settings_no_delete
    BEFORE DELETE ON app_settings
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();

-- La PWA muestra estos datos a quien va a transferir (RF-PAG-01.13). El administrador los escribe en el panel; mientras falten
-- el celular y el QR, la PWA no ofrece ese medio de pago.
CREATE FUNCTION fn_payment_settings_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    NEW.value := trim(NEW.value);
    IF NEW.key = 'deuna_account_name' AND length(NEW.value) > 120 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'El nombre de la cuenta admite hasta 120 caracteres';
    END IF;
    IF NEW.key = 'deuna_phone' AND NEW.value !~ '^(09[0-9]{8})?$' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'Escribe un celular de 10 dígitos, como 0991234567, o deja el campo vacío';
    END IF;
    IF NEW.key = 'deuna_qr_url' AND (length(NEW.value) > 500 OR NEW.value !~ '^(https://\S+)?$') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'La imagen del QR debe ser una dirección https, o deja el campo vacío';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_05_payment_settings_guard
    BEFORE INSERT OR UPDATE ON app_settings
    FOR EACH ROW WHEN (NEW.key IN ('deuna_account_name', 'deuna_phone', 'deuna_qr_url'))
    EXECUTE FUNCTION fn_payment_settings_guard();


-- ============================================================================
-- 4. USUARIOS, ESTADÍSTICAS DE JUEGO Y SALDO DE TIENDACOIN
-- ============================================================================

CREATE TABLE users (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    role                   user_role_enum NOT NULL DEFAULT 'STUDENT',
    email                  VARCHAR(255) NOT NULL CHECK (email ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$'),
    google_sub             VARCHAR(255) UNIQUE,
    full_name              VARCHAR(120) NOT NULL CHECK (trim(full_name) <> ''),
    display_name           VARCHAR(40),          -- alias público para rankings
    cedula                 VARCHAR(10) UNIQUE CHECK (cedula IS NULL OR fn_cedula_ec_valida(cedula)),
    is_active              BOOLEAN NOT NULL DEFAULT TRUE,
    is_blocked             BOOLEAN NOT NULL DEFAULT FALSE,
    blocked_at             TIMESTAMPTZ,
    blocked_reason         VARCHAR(200),
    unblocked_at           TIMESTAMPTZ,          -- los abandonos anteriores ya no cuentan
    abandoned_orders_count INT NOT NULL DEFAULT 0 CHECK (abandoned_orders_count >= 0),  -- estadística histórica
    cash_suspended_until   TIMESTAMPTZ,          -- sin pago en efectivo por no retirar pedidos
    deuna_suspended_until  TIMESTAMPTZ,          -- sin transferencia por enviar comprobantes falsos
    gamification_paused_until TIMESTAMPTZ,       -- autoexclusión de ruleta y juego
    email_verified_at      TIMESTAMPTZ,          -- Google lo confirma; con contraseña, el enlace del correo
    last_login_at          TIMESTAMPTZ,
    referral_code          VARCHAR(12) NOT NULL UNIQUE DEFAULT fn_random_code(8)
                           CHECK (referral_code ~ '^[A-Z0-9]{6,12}$'),   -- código para invitar amigos
    referred_by            UUID REFERENCES users(id) ON DELETE RESTRICT,  -- quién lo invitó (una sola vez)
    referred_at            TIMESTAMPTZ,
    referral_rewarded_at   TIMESTAMPTZ,          -- cuándo se pagó el premio del referido (idempotencia)
    anonymized_at          TIMESTAMPTZ,
    version                BIGINT NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    email_key              VARCHAR(255),         -- el buzón al que llega su correo: no caben dos cuentas en el mismo

    CONSTRAINT chk_users_blocked_at CHECK (is_blocked = (blocked_at IS NOT NULL)),
    CONSTRAINT chk_users_referral CHECK ((referred_by IS NULL) = (referred_at IS NULL)
                                         AND referred_by IS DISTINCT FROM id
                                         AND (referral_rewarded_at IS NULL OR referred_by IS NOT NULL)),
    -- Un alias no lleva enlaces ni teléfonos. Es la segunda barrera: Java revisa además las letras y las palabras
    -- reservadas, y explica qué está mal (PublicName).
    CONSTRAINT chk_users_display_name CHECK (display_name !~ '[/:@\\<>]|\.\S|(\d\D*){5}')
);
CREATE UNIQUE INDEX uq_users_email_lower ON users (lower(email));
CREATE UNIQUE INDEX uq_users_email_key ON users (email_key);

COMMENT ON COLUMN users.display_name IS 'Alias que se muestra en rankings; si es NULL se usa "Nombre I."';
COMMENT ON COLUMN users.email_key IS 'Buzón al que llega el correo, para no crear dos cuentas con el mismo. Vacío si la cuenta se eliminó o si la regla estaba apagada';

ALTER TABLE app_settings         ADD CONSTRAINT fk_app_settings_user FOREIGN KEY (updated_by) REFERENCES users(id) ON DELETE RESTRICT;

-- Contadores de juego separados de la identidad (menos conflictos con JPA).
CREATE TABLE user_game_stats (
    user_id             UUID PRIMARY KEY REFERENCES users(id) ON DELETE RESTRICT,
    spins_count         INT NOT NULL DEFAULT 0 CHECK (spins_count >= 0),
    last_free_spin_date DATE,
    daily_streak        INT NOT NULL DEFAULT 0 CHECK (daily_streak >= 0),
    best_streak         INT NOT NULL DEFAULT 0 CHECK (best_streak >= 0),
    base_character_id   UUID,                                  -- su personaje inicial; volver a él no cuesta
    character_changes   INT NOT NULL DEFAULT 0 CHECK (character_changes >= 0),
    character_credits   INT NOT NULL DEFAULT 0 CHECK (character_credits >= 0),   -- cambios comprados sin usar
    version             BIGINT NOT NULL DEFAULT 0,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now()
) WITH (fillfactor = 80);
COMMENT ON TABLE user_game_stats IS
  'Saldos de giros y cambios de personaje: caché de wallet_ledger. Solo cambian insertando en wallet_ledger. Los corazones son de cada juego: user_game_progress.';

-- Saldo de TiendaCoin: caché de coin_ledger.
CREATE TABLE coin_balances (
    user_id    UUID PRIMARY KEY REFERENCES users(id) ON DELETE RESTRICT,
    balance    NUMERIC(18, 6) NOT NULL DEFAULT 0 CHECK (balance >= 0 AND balance <> 'NaN'),
    version    BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
) WITH (fillfactor = 80);
-- Las funciones que consultan a otros usuarios son SECURITY DEFINER: la fila
-- del usuario consultado puede no ser visible para el actor por RLS (sección 19).

-- ¿Esta conexión es del canal de administración? Lo decide el usuario con el que se conectó el backend
-- (session_user), que ninguna sentencia SQL puede cambiar: ni SET ROLE, ni app.user_id, ni una inyección.
CREATE FUNCTION fn_is_admin_channel() RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN EXISTS (SELECT 1 FROM pg_roles r WHERE r.rolname = 'amaicoin_admin' AND pg_has_role(session_user, r.oid, 'MEMBER'))
        OR pg_has_role(session_user, (SELECT proowner FROM pg_proc WHERE oid = 'public.fn_is_admin_channel()'::regprocedure), 'MEMBER');
END $$;

-- El rol ADMIN solo vale por el canal de administración: en el común, un ADMIN no es nadie.
CREATE FUNCTION fn_user_has_role(p_user_id uuid, VARIADIC p_roles text[]) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
DECLARE v_role user_role_enum;
BEGIN
    SELECT u.role INTO v_role FROM users u WHERE u.id = p_user_id AND u.is_active AND u.role::text = ANY (p_roles);
    RETURN FOUND AND (v_role <> 'ADMIN' OR fn_is_admin_channel());
END $$;

CREATE FUNCTION fn_assert_eligible_student(p_user_id uuid) RETURNS void
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM users u
        WHERE u.id = p_user_id AND u.role = 'STUDENT' AND u.is_active AND NOT u.is_blocked)
    THEN
        RAISE EXCEPTION USING ERRCODE = 'AP003',
            MESSAGE = 'El usuario no existe, no es estudiante, está inactivo o bloqueado';
    END IF;
END $$;

-- Operaciones de dinero: el backend debe declarar el usuario autenticado y debe
-- ser el dueño de la cuenta o un administrador (evita mover el saldo de otro).
CREATE FUNCTION fn_assert_money_actor(p_user_id uuid) RETURNS uuid
LANGUAGE plpgsql STABLE AS $$
DECLARE v_actor uuid := fn_app_user_id();
BEGIN
    IF v_actor IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010',
            MESSAGE = 'Operación de dinero sin usuario autenticado (SET LOCAL app.user_id)';
    END IF;
    IF v_actor <> p_user_id AND NOT fn_user_has_role(v_actor, 'ADMIN') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'No puedes operar el saldo de otro usuario';
    END IF;
    RETURN v_actor;
END $$;

-- Para las políticas RLS: ¿el actor declarado es personal (vendedor o admin)?
CREATE FUNCTION fn_app_is_staff() RETURNS boolean
LANGUAGE sql STABLE RETURN fn_user_has_role(fn_app_user_id(), 'VENDOR', 'ADMIN');

CREATE FUNCTION fn_app_is_admin() RETURNS boolean
LANGUAGE sql STABLE RETURN fn_user_has_role(fn_app_user_id(), 'ADMIN');

-- Guarda de las tablas administrativas (catálogo, horarios, premios, promociones,
-- códigos, documentos): solo un ADMIN las escribe, salvo el contexto privilegiado.
CREATE FUNCTION fn_require_admin_writer() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NOT fn_is_privileged() AND NOT fn_user_has_role(fn_app_user_id(), 'ADMIN') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010',
            MESSAGE = format('Solo un administrador modifica %s', TG_TABLE_NAME);
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END $$;

-- Operaciones personales que ni un administrador hace por otro (PIN, voto, giro):
-- el actor declarado debe ser el propio usuario y su cuenta seguir activa: el JWT de una cuenta
-- desactivada o eliminada vale todavía unos minutos.
CREATE FUNCTION fn_assert_self(p_user_id uuid) RETURNS uuid
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
DECLARE v_actor uuid := fn_app_user_id();
BEGIN
    IF v_actor IS NULL OR v_actor IS DISTINCT FROM p_user_id THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Esta operación solo la hace el propio usuario con su sesión';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM users WHERE id = v_actor AND is_active) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP003', MESSAGE = 'Tu cuenta no está activa';
    END IF;
    RETURN v_actor;
END $$;

CREATE FUNCTION fn_assert_actor_role(VARIADIC p_roles text[]) RETURNS uuid
LANGUAGE plpgsql STABLE AS $$
DECLARE v_actor uuid := fn_app_user_id();
BEGIN
    IF v_actor IS NULL OR NOT fn_user_has_role(v_actor, VARIADIC p_roles) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010',
            MESSAGE = format('Operación reservada al rol %s', array_to_string(p_roles, ' o '));
    END IF;
    RETURN v_actor;
END $$;


-- 4.1 Documentos publicados (reglamento, privacidad y casilla del registro) y su aceptación.
CREATE TABLE legal_documents (
    id             UUID PRIMARY KEY DEFAULT fn_new_id(),
    code           VARCHAR(40) NOT NULL CHECK (code ~ '^[A-Z_]{3,40}$'),
    version        INT NOT NULL CHECK (version > 0),
    title          VARCHAR(150) NOT NULL,
    url            TEXT NOT NULL CHECK (url ~ '^https://[^[:space:]]+$'),       -- texto publicado
    content_sha256 VARCHAR(64) NOT NULL CHECK (content_sha256 ~ '^[0-9a-f]{64}$'),   -- qué texto exacto se aceptó
    published_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by     UUID REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT uq_legal_document_version UNIQUE (code, version)
);

CREATE TABLE user_consents (
    id          UUID PRIMARY KEY DEFAULT fn_new_id(),
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    document_id UUID NOT NULL REFERENCES legal_documents(id) ON DELETE RESTRICT,
    accepted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_user_consent UNIQUE (user_id, document_id)
);

CREATE TRIGGER trg_legal_documents_immutable
    BEFORE UPDATE OR DELETE ON legal_documents
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();
CREATE TRIGGER trg_user_consents_immutable
    BEFORE UPDATE OR DELETE ON user_consents
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();

CREATE FUNCTION fn_current_document_version(p_code text) RETURNS int
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (SELECT max(version) FROM legal_documents WHERE code = p_code AND published_at <= now());
END $$;
CREATE FUNCTION fn_current_document_id(p_code text) RETURNS uuid
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (SELECT id FROM legal_documents WHERE code = p_code AND published_at <= now() ORDER BY version DESC LIMIT 1);
END $$;

-- ¿Aceptó la versión vigente? Con los permisos de quien llama.
CREATE FUNCTION fn_has_consent(p_user_id uuid, p_code text) RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN EXISTS (SELECT 1 FROM user_consents WHERE user_id = p_user_id AND document_id = fn_current_document_id(p_code));
END $$;

-- AP017 si el usuario no aceptó la versión vigente del documento, o si todavía no hay
-- ninguna publicada: sin reglamento nadie usa monedas ni juega. El reglamento de
-- monedas exige además la casilla del registro (DECLARACION_EDAD): tener 15 años o
-- más, o la autorización del representante.
CREATE FUNCTION fn_assert_consent(p_user_id uuid, p_code text DEFAULT 'REGLAMENTO_MONEDAS') RETURNS void
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
DECLARE v_doc uuid := fn_current_document_id(p_code);
BEGIN
    IF p_code = 'REGLAMENTO_MONEDAS' THEN
        PERFORM fn_assert_consent(p_user_id, 'DECLARACION_EDAD');
    END IF;
    IF v_doc IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP017', MESSAGE = 'Esta función se habilita cuando se publique el reglamento';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM user_consents WHERE user_id = p_user_id AND document_id = v_doc) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP017',
            MESSAGE = (SELECT format('Debes aceptar "%s" (versión %s) para continuar', title, version) FROM legal_documents WHERE id = v_doc);
    END IF;
END $$;

-- Acepta la versión vigente. Nadie acepta por otro, tampoco un administrador.
CREATE FUNCTION fn_accept_legal_document(p_user_id uuid, p_code text) RETURNS user_consents
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_c user_consents%ROWTYPE; v_doc uuid;
BEGIN
    PERFORM fn_assert_self(p_user_id);
    SELECT id INTO v_doc FROM legal_documents WHERE code = p_code AND version = fn_current_document_version(p_code);
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = format('No hay una versión publicada de %s', p_code);
    END IF;
    INSERT INTO user_consents (user_id, document_id) VALUES (p_user_id, v_doc) ON CONFLICT DO NOTHING;
    SELECT * INTO v_c FROM user_consents WHERE user_id = p_user_id AND document_id = v_doc;
    RETURN v_c;
END $$;

-- Publica una nueva versión de un documento (solo ADMIN). Las versiones
-- son inmutables: corregir un texto es publicar la versión siguiente, y todos
-- deben volver a aceptarla.
CREATE FUNCTION fn_publish_legal_document(p_code text, p_title text, p_url text, p_sha256 text)
RETURNS legal_documents
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_admin uuid := fn_assert_actor_role('ADMIN'); v_d legal_documents%ROWTYPE;
BEGIN
    IF lower(COALESCE(p_sha256, '')) !~ '^[0-9a-f]{64}$' OR COALESCE(p_url, '') !~ '^https://[^[:space:]]+$' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Publica el documento con su dirección https y el SHA-256 de su texto';
    END IF;
    PERFORM pg_advisory_xact_lock(hashtextextended('legal:' || p_code, 0));
    INSERT INTO legal_documents (code, version, title, url, content_sha256, created_by)
    VALUES (p_code, COALESCE((SELECT max(version) FROM legal_documents WHERE code = p_code), 0) + 1,
            p_title, p_url, lower(p_sha256), v_admin)
    RETURNING * INTO v_d;
    RETURN v_d;
END $$;

-- Puede jugar (ruleta y juegos): estudiante habilitado, sin autoexclusión
-- vigente y con el reglamento aceptado.
CREATE FUNCTION fn_assert_can_play(p_user_id uuid) RETURNS void
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
DECLARE v_until timestamptz;
BEGIN
    PERFORM fn_assert_eligible_student(p_user_id);
    SELECT gamification_paused_until INTO v_until FROM users WHERE id = p_user_id;
    IF v_until > now() THEN
        RAISE EXCEPTION USING ERRCODE = 'AP003',
            MESSAGE = format('Pausaste los juegos hasta el %s', to_char(v_until AT TIME ZONE fn_app_tz(), 'DD/MM/YYYY HH24:MI'));
    END IF;
    PERFORM fn_assert_consent(p_user_id, 'REGLAMENTO_MONEDAS');
END $$;

-- Autoexclusión: el estudiante pausa ruleta y juego; solo un Admin la levanta antes.
CREATE FUNCTION fn_pause_gamification(p_user_id uuid, p_days int) RETURNS users
LANGUAGE plpgsql AS $$
DECLARE v_actor uuid := fn_assert_money_actor(p_user_id); v_u users%ROWTYPE;
BEGIN
    IF p_days IS NULL OR p_days < 0 OR p_days > 365 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'La pausa va de 1 a 365 días (0 la levanta un administrador)';
    END IF;
    IF p_days = 0 THEN
        IF NOT fn_user_has_role(v_actor, 'ADMIN') THEN
            RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Solo un administrador levanta una pausa antes de tiempo';
        END IF;
        UPDATE users SET gamification_paused_until = NULL WHERE id = p_user_id RETURNING * INTO v_u;
    ELSE
        UPDATE users
           SET gamification_paused_until = GREATEST(COALESCE(gamification_paused_until, now()),
                                                    now() + make_interval(days => p_days))
         WHERE id = p_user_id
        RETURNING * INTO v_u;
    END IF;
    RETURN v_u;
END $$;

-- ============================================================================
-- 4.2 AUTENTICACIÓN, SESIONES, GUARDA DE CUENTAS Y AUDITORÍA DE SEGURIDAD
-- ============================================================================
--  Todo lo de esta sección se llama por el canal de administración (amaicoin_backend_admin): por el
--  común no se puede leer un hash, emitir un enlace, confirmar un PIN ni abrir una sesión.
--  Reparto de responsabilidades:
--   · Java (Spring Security): verifica la contraseña o el PIN con Argon2id, valida
--     el ID token de Google, emite el JWT de acceso (15 min) y rota los refresh
--     tokens, envía los correos, limita por IP (Bucket4j) y responde lo mismo
--     exista o no el correo.
--   · Base: guarda solo hashes, cuenta los fallos y bloquea de forma atómica (dos
--     intentos simultáneos no se saltan el límite), emite enlaces de un solo uso
--     guardando su SHA-256 y registra todo en login_attempts y audit_log. Las
--     sesiones las escribe Java con JPA; la base impide fabricarlas o duplicarlas.
--   · La contraseña y el PIN nunca llegan a la base en claro.
--  Las funciones que registran un fallo DEVUELVEN su resultado en vez de lanzar un
--  error: un RAISE desharía el propio registro del fallo o del bloqueo.
-- ============================================================================

-- Formato de hash de Spring Security: "{id}hash", p. ej. "{bcrypt}$2a$10$..." o
-- "{argon2@SpringSecurity_v5_8}$argon2id$...". Un texto sin prefijo se rechaza:
-- así un error del backend no puede guardar una contraseña en claro.
CREATE TABLE user_credentials (
    user_id               UUID PRIMARY KEY REFERENCES users(id) ON DELETE RESTRICT,
    password_hash         VARCHAR(255) CHECK (password_hash ~ '^\{[A-Za-z0-9@_.-]+\}.{20,}$'),
    password_updated_at   TIMESTAMPTZ,
    password_failed_count INT NOT NULL DEFAULT 0 CHECK (password_failed_count >= 0),
    password_locked_at    TIMESTAMPTZ,          -- último bloqueo
    password_locked_until TIMESTAMPTZ,          -- hasta cuándo dura; se levanta solo
    password_lock_level   INT NOT NULL DEFAULT 0 CHECK (password_lock_level >= 0),   -- bloqueos seguidos: cada uno dura el doble
    pin_hash              VARCHAR(255) CHECK (pin_hash ~ '^\{[A-Za-z0-9@_.-]+\}.{20,}$'),
    pin_updated_at        TIMESTAMPTZ,
    pin_failed_count      INT NOT NULL DEFAULT 0 CHECK (pin_failed_count >= 0),
    pin_locked_at         TIMESTAMPTZ,          -- el de un estudiante no se levanta solo; el de un ADMIN, a los admin_pin_lockout_minutes
    step_up_until         TIMESTAMPTZ,          -- PIN confirmado hace poco: habilita operaciones de dinero
    lock_count            INT NOT NULL DEFAULT 0 CHECK (lock_count >= 0),   -- bloqueos históricos (señal de ataque)
    version               BIGINT NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    step_up_session       UUID,                 -- la sesión que confirmó el PIN: en otro dispositivo hay que confirmarlo otra vez

    CONSTRAINT chk_cred_password CHECK ((password_hash IS NULL) = (password_updated_at IS NULL)),
    CONSTRAINT chk_cred_lock     CHECK (password_locked_until IS NULL OR password_locked_at IS NOT NULL),
    CONSTRAINT chk_cred_pin      CHECK ((pin_hash IS NULL) = (pin_updated_at IS NULL))
);
COMMENT ON COLUMN user_credentials.step_up_session IS 'La sesión que confirmó el PIN: en otro dispositivo hay que confirmarlo otra vez';

-- Tokens de un solo uso que viajan por correo. Solo se guarda su SHA-256.
CREATE TABLE auth_tokens (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    purpose     auth_token_purpose_enum NOT NULL,
    token_hash  VARCHAR(64) NOT NULL UNIQUE CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    expires_at  TIMESTAMPTZ NOT NULL,
    used_at     TIMESTAMPTZ,
    revoked_at  TIMESTAMPTZ,        -- reemplazado por un token más nuevo del mismo propósito
    created_ip  INET,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_token_window CHECK (expires_at > created_at),
    CONSTRAINT chk_token_final  CHECK (used_at IS NULL OR revoked_at IS NULL)
);
-- Un solo token vivo por usuario y propósito: pedir otro invalida el anterior.
CREATE UNIQUE INDEX uq_auth_token_live ON auth_tokens (user_id, purpose) WHERE used_at IS NULL AND revoked_at IS NULL;

-- Intentos de inicio de sesión (éxitos y fallos). El correo se guarda como hash
-- (minimización, LOPDP) y se purga a los login_attempts_retention_days.
CREATE TABLE login_attempts (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id        UUID REFERENCES users(id) ON DELETE RESTRICT,
    email_hash     VARCHAR(64) CHECK (email_hash ~ '^[0-9a-f]{64}$'),
    method         login_method_enum NOT NULL,
    success        BOOLEAN NOT NULL,
    failure_reason VARCHAR(40),
    ip             INET,
    user_agent     VARCHAR(200),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    session_family_id UUID,        -- la sesión ya abierta desde la que se repitió la contraseña

    CONSTRAINT chk_attempt_reason CHECK (success = (failure_reason IS NULL))
);
COMMENT ON COLUMN login_attempts.session_family_id IS 'La sesión ya abierta desde la que se repitió la contraseña. Vacío en un ingreso: su sesión lo cita en user_sessions.login_attempt_id';

-- Sesiones: un refresh token rotativo por dispositivo. Solo se guarda su hash.
-- family_id agrupa las rotaciones de un mismo inicio de sesión: si un token ya
-- rotado vuelve a usarse pasados session_rotation_grace_seconds, alguien lo copió y se revoca
-- toda la familia. Antes de ese plazo es una respuesta que se perdió por mala señal: Java rota la sesión viva de la
-- familia y entrega otro token. La familia entera dura como mucho session_absolute_days.
CREATE TABLE user_sessions (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id          UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    family_id        UUID NOT NULL,
    login_attempt_id BIGINT REFERENCES login_attempts(id) ON DELETE RESTRICT,
    refresh_hash     VARCHAR(64) NOT NULL UNIQUE CHECK (refresh_hash ~ '^[0-9a-f]{64}$'),
    family_started_at TIMESTAMPTZ NOT NULL DEFAULT now(),   -- cuándo ingresó; la hereda cada rotación
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at       TIMESTAMPTZ NOT NULL,                  -- la base la recorta a la duración máxima
    last_used_at     TIMESTAMPTZ,
    rotated_at       TIMESTAMPTZ,
    replaced_by      UUID,               -- sesión que la reemplazó (sin FK: la purga borra en cualquier orden)
    revoked_at       TIMESTAMPTZ,
    revoke_reason    VARCHAR(40),
    ip               INET,
    user_agent       VARCHAR(200),

    CONSTRAINT chk_session_window   CHECK (expires_at > created_at),
    CONSTRAINT chk_session_rotation CHECK ((rotated_at IS NULL) = (replaced_by IS NULL)),
    CONSTRAINT chk_session_revoked  CHECK ((revoked_at IS NULL) = (revoke_reason IS NULL))
);
-- Un inicio de sesión registrado abre como mucho una sesión, y cada familia tiene
-- como mucho un refresh token vivo: dos renovaciones simultáneas no producen dos.
CREATE UNIQUE INDEX uq_session_login_attempt ON user_sessions (login_attempt_id) WHERE login_attempt_id IS NOT NULL;
CREATE UNIQUE INDEX uq_session_family_live ON user_sessions (family_id) WHERE rotated_at IS NULL AND revoked_at IS NULL;

-- Bitácora de auditoría: cambios de datos administrativos (precios, roles,
-- premios, horarios, códigos...) y eventos de seguridad. Solo inserción.
CREATE TABLE audit_log (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    category        audit_category_enum NOT NULL,
    action          VARCHAR(60) NOT NULL,
    actor_id        UUID,               -- sin FK: NULL = sistema o tarea programada
    subject_user_id UUID,               -- usuario afectado, si lo hay
    table_name      VARCHAR(63),
    row_key         TEXT,
    changes         JSONB,              -- {"columna": [antes, después]} sin hashes ni secretos
    detail          JSONB,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Los intentos no se editan; solo se borran cuando superan su plazo de
-- conservación (login_attempts_retention_days), que es lo que exige la LOPDP.
CREATE FUNCTION fn_login_attempts_purge_only() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.created_at >= now() - make_interval(days => fn_setting_int('login_attempts_retention_days')) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Un intento de ingreso solo se borra al vencer su plazo de conservación';
    END IF;
    RETURN OLD;
END $$;

CREATE TRIGGER trg_login_attempts_immutable
    BEFORE UPDATE ON login_attempts
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();
CREATE TRIGGER trg_login_attempts_purge
    BEFORE DELETE ON login_attempts
    FOR EACH ROW EXECUTE FUNCTION fn_login_attempts_purge_only();
CREATE TRIGGER trg_audit_log_immutable
    BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();
CREATE TRIGGER trg_90_user_credentials_touch
    BEFORE UPDATE ON user_credentials
    FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();

-- 4.2.1 Auditoría ---------------------------------------------------------------
-- Evento de seguridad. INTERNA (solo la usan funciones de esta base).
CREATE FUNCTION fn_audit_security(p_action text, p_user_id uuid, p_detail jsonb DEFAULT NULL) RETURNS void
LANGUAGE sql SECURITY DEFINER AS $$
  INSERT INTO audit_log (category, action, actor_id, subject_user_id, detail)
  VALUES ('SECURITY', p_action, fn_app_user_id(), p_user_id, p_detail)
$$;

-- Trigger genérico de auditoría de datos: guarda solo las columnas que cambiaron,
-- sin hashes, versiones ni marcas técnicas. De los datos personales registra QUE
-- cambiaron, nunca su valor ("***"), igual que de un código sin canjear: la bitácora es inmutable y, si los guardara,
-- anonimizar una cuenta no borraría nada. Tampoco registra el buzón del correo ni la sesión que confirmó el PIN.
CREATE FUNCTION fn_audit_row() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    v_old  jsonb := CASE WHEN TG_OP <> 'INSERT' THEN to_jsonb(OLD) END;
    v_new  jsonb := CASE WHEN TG_OP <> 'DELETE' THEN to_jsonb(NEW) END;
    v_skip text[] := ARRAY['updated_at', 'updated_by', 'version', 'password_hash', 'pin_hash', 'token_hash', 'refresh_hash',
                           'step_up_until', 'step_up_session', 'last_login_at', 'redemptions_count', 'stock', 'email_key'];
    v_pii  text[] := ARRAY['email', 'google_sub', 'full_name', 'display_name', 'cedula'];
    v_chg  jsonb;
    v_row  jsonb := COALESCE(v_new, v_old);
BEGIN
    SELECT jsonb_object_agg(k, CASE WHEN k = ANY (v_pii) OR (TG_TABLE_NAME = 'physical_codes' AND k = 'code') THEN '["***", "***"]'::jsonb
                                    ELSE jsonb_build_array(v_old -> k, v_new -> k) END)
      INTO v_chg
      FROM (SELECT jsonb_object_keys(COALESCE(v_new, v_old)) AS k) keys
     WHERE k <> ALL (v_skip)
       AND (v_old -> k) IS DISTINCT FROM (v_new -> k);
    IF v_chg IS NULL THEN
        RETURN NULL;
    END IF;
    INSERT INTO audit_log (category, action, actor_id, subject_user_id, table_name, row_key, changes)
    VALUES ('DATA', TG_OP, fn_app_user_id(),
            CASE WHEN TG_TABLE_NAME = 'users' THEN (v_row ->> 'id')::uuid
                 WHEN v_row ? 'user_id' THEN (v_row ->> 'user_id')::uuid END,
            TG_TABLE_NAME,
            COALESCE(v_row ->> 'id', v_row ->> 'key', v_row ->> 'code', v_row ->> 'user_id'),
            v_chg);
    RETURN NULL;
END $$;

-- El historial de parámetros es esta misma bitácora (valor anterior y nuevo).
CREATE TRIGGER trg_app_settings_audit
    AFTER UPDATE ON app_settings
    FOR EACH ROW EXECUTE FUNCTION fn_audit_row();

-- 4.2.2 Guarda de la cuenta (contra asignación masiva y escalada de privilegios)
-- Fuera del contexto privilegiado solo cambian nombre, alias, cédula (bajo
-- reglas) y la autoexclusión (solo se alarga); lo demás pasa por su función.
CREATE FUNCTION fn_users_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_actor uuid := fn_app_user_id();
    v_admin boolean;
BEGIN
    -- Regla de negocio (vale también en contexto privilegiado): siempre queda un ADMIN activo.
    IF TG_OP = 'UPDATE' AND OLD.is_active AND OLD.role = 'ADMIN'
       AND NOT (NEW.is_active AND NEW.role = 'ADMIN') THEN
        -- De a uno: sin este candado, dos ADMIN que se desactivan a la vez no se ven entre sí.
        PERFORM pg_advisory_xact_lock(hashtextextended('last-admin', 0));
        IF NOT EXISTS (SELECT 1 FROM users u WHERE u.role = 'ADMIN' AND u.is_active AND u.id <> OLD.id) THEN
            RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Debe quedar al menos un administrador activo';
        END IF;
    END IF;
    IF OLD.anonymized_at IS NOT NULL AND (NEW.is_active OR NEW.anonymized_at IS DISTINCT FROM OLD.anonymized_at) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Una cuenta eliminada no se reactiva: la persona puede registrarse de nuevo';
    END IF;
    -- Tampoco vuelve a guardar datos personales, ni con el JWT que tenía abierto (LOPDP).
    IF OLD.anonymized_at IS NOT NULL
       AND (NEW.full_name, NEW.display_name, NEW.email, NEW.google_sub, NEW.cedula)
           IS DISTINCT FROM (OLD.full_name, OLD.display_name, OLD.email, OLD.google_sub, OLD.cedula) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Una cuenta eliminada no vuelve a tener datos personales';
    END IF;
    IF fn_is_privileged() THEN
        RETURN NEW;
    END IF;

    IF NEW.id <> OLD.id OR NEW.created_at <> OLD.created_at
       OR NEW.role <> OLD.role OR NEW.is_active <> OLD.is_active
       OR NEW.email IS DISTINCT FROM OLD.email OR NEW.google_sub IS DISTINCT FROM OLD.google_sub
       OR NEW.is_blocked <> OLD.is_blocked OR NEW.blocked_at IS DISTINCT FROM OLD.blocked_at
       OR NEW.blocked_reason IS DISTINCT FROM OLD.blocked_reason OR NEW.unblocked_at IS DISTINCT FROM OLD.unblocked_at
       OR NEW.abandoned_orders_count <> OLD.abandoned_orders_count
       OR NEW.cash_suspended_until IS DISTINCT FROM OLD.cash_suspended_until
       OR NEW.deuna_suspended_until IS DISTINCT FROM OLD.deuna_suspended_until
       OR NEW.email_verified_at IS DISTINCT FROM OLD.email_verified_at
       OR NEW.last_login_at IS DISTINCT FROM OLD.last_login_at
       OR NEW.referral_code <> OLD.referral_code OR NEW.referred_by IS DISTINCT FROM OLD.referred_by
       OR NEW.referred_at IS DISTINCT FROM OLD.referred_at
       OR NEW.referral_rewarded_at IS DISTINCT FROM OLD.referral_rewarded_at
       OR NEW.anonymized_at IS DISTINCT FROM OLD.anonymized_at THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010',
            MESSAGE = 'Rol, estado, correo, bloqueo y referidos solo cambian con su función (fn_admin_*, fn_auth_*, fn_unblock_user, fn_set_referrer)';
    END IF;

    v_admin := fn_user_has_role(v_actor, 'ADMIN');
    IF NOT v_admin AND (v_actor IS DISTINCT FROM OLD.id OR NOT OLD.is_active) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'No puedes modificar la cuenta de otro usuario ni una inactiva';
    END IF;

    IF NEW.cedula IS DISTINCT FROM OLD.cedula THEN
        IF OLD.cedula IS NOT NULL AND NOT v_admin THEN
            RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Solo un administrador corrige una cédula ya registrada';
        END IF;
    END IF;

    IF NEW.gamification_paused_until IS DISTINCT FROM OLD.gamification_paused_until
       AND NEW.gamification_paused_until > now() + interval '366 days' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'La pausa es de hasta 365 días';
    END IF;
    IF NEW.gamification_paused_until IS DISTINCT FROM OLD.gamification_paused_until AND NOT v_admin
       AND OLD.gamification_paused_until > now()
       AND (NEW.gamification_paused_until IS NULL OR NEW.gamification_paused_until < OLD.gamification_paused_until) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Una autoexclusión vigente solo la acorta un administrador';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_10_users_guard
    BEFORE UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION fn_users_guard();

-- Una cuenta por buzón (RF-AUT-01, RF-AUT-03): ana+1@gmail.com y a.na@gmail.com llegan a ana@gmail.com.
CREATE FUNCTION fn_users_email_key() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'UPDATE' AND lower(NEW.email) = lower(OLD.email) AND NEW.anonymized_at IS NOT DISTINCT FROM OLD.anonymized_at THEN
        RETURN NEW;                                      -- es el mismo correo: conserva lo que tenía
    END IF;
    NEW.email_key := CASE WHEN NEW.anonymized_at IS NULL AND fn_setting_bool('one_account_per_mailbox') THEN fn_email_key(NEW.email) END;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_05_users_email_key
    BEFORE INSERT OR UPDATE OF email, anonymized_at ON users
    FOR EACH ROW EXECUTE FUNCTION fn_users_email_key();

-- La cuenta de ese correo: la que lo tiene escrito igual o, si no hay, la de ese buzón. INTERNA.
CREATE FUNCTION fn_find_account(p_email text) RETURNS uuid
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
DECLARE v_id uuid;
BEGIN
    SELECT id INTO v_id FROM users WHERE lower(email) = lower(trim(p_email));
    IF NOT FOUND AND fn_setting_bool('one_account_per_mailbox') THEN
        SELECT id INTO v_id FROM users WHERE email_key = fn_email_key(p_email);
    END IF;
    RETURN v_id;
END $$;

-- 4.2.3 Tokens de un solo uso (INTERNAS) -----------------------------------------
-- ¿El usuario acaba de demostrar quién es, y en esta sesión? Un ingreso correcto (con ese método, si se indica) en los
-- últimos recent_login_minutes: el que abrió esta sesión, o la contraseña escrita desde ella, y la sesión debe seguir
-- abierta. Renovarla no cuenta: un teléfono abierto no basta. Tampoco el ingreso de la misma persona en otro equipo.
CREATE FUNCTION fn_auth_recent_login(p_user_id uuid, p_method login_method_enum DEFAULT NULL) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
DECLARE v_session uuid := fn_app_session_id();
BEGIN
    RETURN EXISTS (SELECT 1 FROM user_sessions s
                    WHERE s.family_id = v_session AND s.user_id = p_user_id AND s.rotated_at IS NULL AND s.revoked_at IS NULL)
       AND EXISTS (SELECT 1 FROM login_attempts a
                    WHERE a.user_id = p_user_id AND a.success AND (p_method IS NULL OR a.method = p_method)
                      AND a.created_at > now() - make_interval(mins => fn_setting_int('recent_login_minutes'))
                      AND (a.session_family_id = v_session
                           OR a.id IN (SELECT s.login_attempt_id FROM user_sessions s WHERE s.family_id = v_session)));
END $$;

-- Emite un token y devuelve el valor en claro UNA vez (el backend lo envía por
-- correo). Devuelve NULL si esa cuenta llegó a su tope por hora o por día (auth_token_max_per_hour y
-- auth_token_max_per_day: evita usar el sistema para bombardear un correo) o si se acabaron los correos de
-- recuperación de hoy.
CREATE FUNCTION fn_auth_issue_token(p_user_id uuid, p_purpose auth_token_purpose_enum, p_ip inet DEFAULT NULL)
RETURNS text
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_raw text;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended('auth:' || p_user_id, 0));
    IF (SELECT count(*) FROM auth_tokens
         WHERE user_id = p_user_id AND purpose = p_purpose AND created_at > now() - interval '1 hour')
       >= fn_setting_int('auth_token_max_per_hour')
       OR (SELECT count(*) FROM auth_tokens
            WHERE user_id = p_user_id AND purpose = p_purpose AND created_at > now() - interval '24 hours')
       >= fn_setting_int('auth_token_max_per_day')
       OR (p_purpose <> 'EMAIL_VERIFY' AND fn_recovery_emails_left() <= 0) THEN
        RETURN NULL;
    END IF;
    UPDATE auth_tokens SET revoked_at = now()
     WHERE user_id = p_user_id AND purpose = p_purpose AND used_at IS NULL AND revoked_at IS NULL;
    v_raw := fn_random_token();
    INSERT INTO auth_tokens (user_id, purpose, token_hash, expires_at, created_ip)
    VALUES (p_user_id, p_purpose, fn_sha256_hex(v_raw),
            now() + make_interval(mins => fn_setting_int('auth_token_ttl_minutes')), p_ip);
    RETURN v_raw;
END $$;

-- Consume un token válido (no usado, no reemplazado, no vencido) y devuelve su
-- usuario. Atómico: de dos usos simultáneos, uno solo gana.
CREATE FUNCTION fn_auth_consume_token(p_raw text, p_purpose auth_token_purpose_enum) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_user uuid;
BEGIN
    UPDATE auth_tokens SET used_at = now()
     WHERE token_hash = fn_sha256_hex(COALESCE(p_raw, '')) AND purpose = p_purpose
       AND used_at IS NULL AND revoked_at IS NULL AND expires_at > now()
    RETURNING user_id INTO v_user;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP020', MESSAGE = 'El enlace no es válido o ya venció: pide uno nuevo';
    END IF;
    RETURN v_user;
END $$;

-- Revoca todas las sesiones vivas de un usuario. INTERNA.
CREATE FUNCTION fn_sessions_revoke_user(p_user_id uuid, p_reason text, p_keep_family uuid DEFAULT NULL) RETURNS int
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_n int;
BEGIN
    UPDATE user_sessions SET revoked_at = now(), revoke_reason = left(p_reason, 40)
     WHERE user_id = p_user_id AND revoked_at IS NULL AND family_id IS DISTINCT FROM p_keep_family;
    GET DIAGNOSTICS v_n = ROW_COUNT;
    RETURN v_n;
END $$;

-- 4.2.4 Inicio de sesión con Google ---------------------------------------------
-- El backend valida la firma del ID token de Google y llama a esta función con
-- sus datos. Crea la cuenta de estudiante en el primer ingreso o la vincula a la
-- que ya tiene ese correo, y registra el intento. Si esa cuenta nunca confirmó su
-- correo, quien la registró no demostró ser su dueño: se borran su contraseña, su
-- PIN, sus enlaces y sus sesiones antes de vincularla (evita que alguien registre
-- el correo de otro y espere a que el dueño entre con Google).
-- Google solo responde por un correo si es de Gmail o de Google Workspace (dato hd del ID token). Con
-- cualquier otro, no une una cuenta que ya existe: devuelve LINK_REQUIRED y el dueño la une con
-- fn_auth_link_google después de entrar con su contraseña. Al unirla, la cuenta se queda con el correo que Google confirmó.
-- Devuelve status OK | INACTIVE | DOMAIN | UNVERIFIED | CONFLICT | LINK_REQUIRED.
CREATE FUNCTION fn_auth_google_login(
    p_google_sub text, p_email text, p_email_verified boolean, p_full_name text,
    p_ip inet DEFAULT NULL, p_user_agent text DEFAULT NULL, p_hosted_domain text DEFAULT NULL
) RETURNS TABLE (status text, user_id uuid, user_role user_role_enum, is_new boolean, login_attempt_id bigint)
LANGUAGE plpgsql SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE
    v_email   text := lower(trim(p_email));
    v_domains text := lower(replace(fn_setting_text('google_allowed_domains'), ' ', ''));
    u         users%ROWTYPE;
    v_new     boolean := FALSE;
    v_att     bigint;
    v_status  text := 'OK';
BEGIN
    IF NULLIF(trim(p_google_sub), '') IS NULL OR v_email IS NULL OR v_email !~ '^[^@\s]+@[^@\s]+\.[^@\s]+$' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Datos de Google incompletos';
    END IF;
    -- De a uno por cuenta: un doble toque en el primer ingreso reconoce la cuenta recién creada.
    PERFORM pg_advisory_xact_lock(hashtextextended('login-google:' || trim(p_google_sub), 0));
    PERFORM pg_advisory_xact_lock(hashtextextended('login-email:' || fn_email_key(v_email), 0));
    IF NOT COALESCE(p_email_verified, FALSE) THEN
        v_status := 'UNVERIFIED';
    ELSIF v_domains <> '' AND split_part(v_email, '@', 2) <> ALL (string_to_array(v_domains, ',')) THEN
        v_status := 'DOMAIN';
    ELSE
        SELECT * INTO u FROM users WHERE google_sub = p_google_sub FOR UPDATE;
        IF NOT FOUND THEN
            SELECT * INTO u FROM users WHERE id = fn_find_account(v_email) FOR UPDATE;
            IF FOUND AND u.google_sub IS NOT NULL THEN
                v_status := 'CONFLICT';              -- ese correo ya está unido a otra cuenta de Google
            ELSIF FOUND AND v_email !~ '@(gmail|googlemail)\.com$' AND NULLIF(trim(p_hosted_domain), '') IS NULL THEN
                v_status := 'LINK_REQUIRED';         -- Google no garantiza que ese correo siga siendo suyo
            ELSIF FOUND THEN
                IF u.email_verified_at IS NULL THEN
                    UPDATE user_credentials
                       SET password_hash = NULL, password_updated_at = NULL, password_failed_count = 0,
                           password_locked_until = NULL, password_lock_level = 0,
                           pin_hash = NULL, pin_updated_at = NULL, pin_failed_count = 0, pin_locked_at = NULL, step_up_until = NULL
                     WHERE user_id = u.id;
                    UPDATE auth_tokens SET revoked_at = now() WHERE user_id = u.id AND used_at IS NULL AND revoked_at IS NULL;
                    PERFORM fn_sessions_revoke_user(u.id, 'UNVERIFIED_LINKED');
                    PERFORM fn_audit_security('UNVERIFIED_ACCOUNT_LINKED', u.id);
                    UPDATE users SET full_name = left(COALESCE(NULLIF(trim(p_full_name), ''), split_part(v_email, '@', 1)), 120),
                                     display_name = NULL
                     WHERE id = u.id;
                END IF;
                UPDATE users SET google_sub = p_google_sub, email = v_email, email_verified_at = COALESCE(email_verified_at, now())
                 WHERE id = u.id RETURNING * INTO u;
            ELSE
                INSERT INTO users (email, google_sub, full_name, email_verified_at)
                VALUES (v_email, p_google_sub,
                        left(COALESCE(NULLIF(trim(p_full_name), ''), split_part(v_email, '@', 1)), 120), now())
                RETURNING * INTO u;
                v_new := TRUE;
            END IF;
        ELSIF lower(u.email) <> v_email AND COALESCE(fn_find_account(v_email), u.id) = u.id THEN
            UPDATE users SET email = v_email WHERE id = u.id RETURNING * INTO u;   -- cambió su correo en Google
        END IF;
        IF v_status = 'OK' AND (NOT u.is_active OR u.anonymized_at IS NOT NULL) THEN
            v_status := 'INACTIVE';
        END IF;
    END IF;

    INSERT INTO login_attempts (user_id, email_hash, method, success, failure_reason, ip, user_agent)
    VALUES (u.id, fn_sha256_hex(v_email), 'GOOGLE', v_status = 'OK', NULLIF(v_status, 'OK'), p_ip, left(p_user_agent, 200))
    RETURNING id INTO v_att;
    IF v_status = 'OK' THEN
        UPDATE users SET last_login_at = now() WHERE id = u.id;
        RETURN QUERY SELECT v_status, u.id, u.role, v_new, v_att;
    ELSE
        RETURN QUERY SELECT v_status, NULL::uuid, NULL::user_role_enum, FALSE, v_att;
    END IF;
END $$;

-- Une una cuenta de Google a la propia, desde la sesión y tras entrar con la contraseña hace poco. El backend
-- ya validó el ID token.
CREATE FUNCTION fn_auth_link_google(p_user_id uuid, p_google_sub text, p_email text, p_email_verified boolean) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE u users%ROWTYPE; v_sub text := NULLIF(trim(p_google_sub), '');
BEGIN
    PERFORM fn_assert_self(p_user_id);
    IF v_sub IS NULL OR NOT COALESCE(p_email_verified, FALSE) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Datos de Google incompletos o correo sin verificar';
    END IF;
    PERFORM pg_advisory_xact_lock(hashtextextended('login-google:' || v_sub, 0));
    SELECT * INTO u FROM users WHERE id = p_user_id FOR UPDATE;
    IF u.google_sub = v_sub THEN
        RETURN;                                       -- ya estaba unida
    END IF;
    IF NOT fn_auth_recent_login(p_user_id, 'PASSWORD') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP018', MESSAGE = 'Escribe otra vez tu contraseña para unir tu cuenta de Google';
    END IF;
    IF u.google_sub IS NOT NULL OR fn_email_key(u.email) IS DISTINCT FROM fn_email_key(p_email)
       OR EXISTS (SELECT 1 FROM users WHERE google_sub = v_sub) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Esa cuenta de Google no se puede unir a la tuya';
    END IF;
    UPDATE users SET google_sub = v_sub WHERE id = p_user_id;
    PERFORM fn_audit_security('GOOGLE_LINKED', p_user_id);
END $$;

-- 4.2.5 Inicio de sesión con contraseña -----------------------------------------
-- Alta con correo y nombre, sin contraseña (opcional: local_login_enabled). La contraseña la define quien abre
-- el enlace, con fn_auth_verify_email. Devuelve el token para enviarlo por correo, o NULL si ese correo ya tiene
-- una cuenta o se llegó al tope por hora: el backend responde lo mismo en todos los casos. Si la cuenta existe y
-- nadie la confirmó, reenvía el enlace y se queda con el último correo y el último nombre que se escribieron: el enlace
-- va a ese correo, y lo primero pudo escribirlo otra persona. El de un vendedor no cambia, porque lo escribió el ADMIN.
CREATE FUNCTION fn_auth_register_local(p_email text, p_full_name text, p_ip inet DEFAULT NULL)
RETURNS TABLE (user_id uuid, verify_token text)
LANGUAGE plpgsql SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE v_email text := lower(trim(p_email)); u users%ROWTYPE;
BEGIN
    IF NOT fn_setting_bool('local_login_enabled') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP003', MESSAGE = 'El ingreso con contraseña está desactivado: usa Google';
    END IF;
    -- Antes de mirar si la cuenta existe: así el aviso no dice nada de ella.
    IF fn_registration_emails_left() <= 0 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP014',
            MESSAGE = 'Hoy ya se enviaron muchos correos de confirmación: entra con Google o vuelve a intentarlo mañana';
    END IF;
    PERFORM pg_advisory_xact_lock(hashtextextended('login-email:' || COALESCE(fn_email_key(v_email), ''), 0));
    SELECT * INTO u FROM users WHERE id = fn_find_account(v_email);
    IF NOT FOUND THEN
        INSERT INTO users (email, full_name) VALUES (v_email, left(trim(p_full_name), 120)) RETURNING * INTO u;
    ELSIF u.role = 'ADMIN' OR u.email_verified_at IS NOT NULL OR NOT u.is_active THEN
        RETURN QUERY SELECT NULL::uuid, NULL::text; RETURN;
    ELSIF u.role = 'STUDENT' AND (u.full_name, u.email) IS DISTINCT FROM (left(trim(p_full_name), 120), v_email) THEN
        UPDATE users SET full_name = left(trim(p_full_name), 120), email = v_email WHERE id = u.id;
    END IF;
    RETURN QUERY SELECT u.id, fn_auth_issue_token(u.id, 'EMAIL_VERIFY', p_ip);
END $$;

-- Cuántos correos de confirmación se pueden enviar todavía hoy: el plan del proveedor es uno solo para todos los correos, y
-- quien lo agota registrando correos ajenos dejaría a los demás sin recuperar su contraseña o su PIN. INTERNA.
CREATE FUNCTION fn_registration_emails_left() RETURNS int
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
BEGIN
    RETURN fn_setting_int('registration_emails_per_day')
         - (SELECT count(*)::int FROM auth_tokens WHERE purpose = 'EMAIL_VERIFY' AND created_at > now() - interval '24 hours');
END $$;

-- Lo mismo para los demás enlaces: restablecer la contraseña, desbloquearla o definir otro PIN. Tienen su propio cupo porque
-- cualquiera los pide para cualquier correo, sin ingresar: sin él, unas decenas de cuentas agotaban los correos de todos, también
-- los avisos a los administradores. Registro y recuperación no se quitan cupo entre sí. INTERNA.
CREATE FUNCTION fn_recovery_emails_left() RETURNS int
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
BEGIN
    RETURN fn_setting_int('recovery_emails_per_day')
         - (SELECT count(*)::int FROM auth_tokens WHERE purpose <> 'EMAIL_VERIFY' AND created_at > now() - interval '24 hours');
END $$;

-- Guarda una contraseña nueva: sin fallos ni bloqueos. Un ADMIN no tiene contraseña. INTERNA.
CREATE FUNCTION fn_auth_store_password(p_user_id uuid, p_hash text) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    IF p_hash IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Falta la contraseña';
    END IF;
    IF EXISTS (SELECT 1 FROM users WHERE id = p_user_id AND role = 'ADMIN') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP003', MESSAGE = 'Un administrador entra solo con Google';
    END IF;
    INSERT INTO user_credentials (user_id, password_hash, password_updated_at)
    VALUES (p_user_id, p_hash, now())
    ON CONFLICT (user_id) DO UPDATE
       SET password_hash = EXCLUDED.password_hash, password_updated_at = now(),
           password_failed_count = 0, password_locked_until = NULL, password_lock_level = 0;
END $$;

-- Datos para que el backend verifique la contraseña. status: OK | NO_ACCOUNT |
-- NO_PASSWORD | GOOGLE_ONLY (un ADMIN) | LOCKED | UNVERIFIED | INACTIVE. Solo con OK devuelve el hash.
-- El backend compara igual un hash ficticio cuando no es OK (mismo tiempo de
-- respuesta) y contesta siempre "correo o contraseña incorrectos".
CREATE FUNCTION fn_auth_password_login_material(p_email text)
RETURNS TABLE (status text, user_id uuid, password_hash varchar, attempts_left int)
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE u users%ROWTYPE; c user_credentials%ROWTYPE; v_status text;
BEGIN
    SELECT * INTO u FROM users WHERE id = fn_find_account(p_email);
    IF NOT FOUND THEN
        RETURN QUERY SELECT 'NO_ACCOUNT', NULL::uuid, NULL::varchar, NULL::int; RETURN;
    END IF;
    SELECT * INTO c FROM user_credentials WHERE user_id = u.id;
    v_status := CASE WHEN NOT u.is_active OR u.anonymized_at IS NOT NULL THEN 'INACTIVE'
                     WHEN u.role = 'ADMIN' THEN 'GOOGLE_ONLY'
                     WHEN c.password_hash IS NULL OR NOT fn_setting_bool('local_login_enabled') THEN 'NO_PASSWORD'
                     WHEN c.password_locked_until > now() THEN 'LOCKED'
                     WHEN u.email_verified_at IS NULL THEN 'UNVERIFIED'
                     ELSE 'OK' END;
    RETURN QUERY SELECT v_status, u.id, CASE WHEN v_status = 'OK' THEN c.password_hash END,
        GREATEST(fn_setting_int('login_max_failed_attempts') - COALESCE(c.password_failed_count, 0), 0);
END $$;

-- Registra una contraseña incorrecta. Al llegar a login_max_failed_attempts
-- (3 por defecto) bloquea la contraseña por un rato: login_lockout_minutes la primera vez y
-- el doble en cada bloqueo seguido, hasta login_lockout_max_minutes. Así adivinar se vuelve
-- inútil y nadie deja a otro sin entrar con solo fallar tres veces. La serie se olvida al
-- entrar bien, al cambiar la contraseña o a las 24 horas. El primer bloqueo de una serie emite además un
-- enlace para no esperar; los siguientes no envían correos (se puede pedir otro).
-- Serializa por usuario: dos fallos simultáneos no pueden contarse como uno. No bloquea el
-- ingreso con Google ni cierra las sesiones abiertas (un atacante no puede echar a la víctima).
CREATE FUNCTION fn_auth_register_login_failure(
    p_email text, p_ip inet DEFAULT NULL, p_user_agent text DEFAULT NULL, p_reason text DEFAULT 'BAD_PASSWORD'
) RETURNS TABLE (attempts_left int, locked boolean, unlock_token text, user_id uuid)
LANGUAGE plpgsql SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE
    v_email text := lower(trim(p_email));
    v_uid   uuid;
    c       user_credentials%ROWTYPE;
    v_max   int := fn_setting_int('login_max_failed_attempts');
    v_count int;
    v_level int;
    v_mins  int;
    v_tok   text;
BEGIN
    v_uid := fn_find_account(v_email);
    INSERT INTO login_attempts (user_id, email_hash, method, success, failure_reason, ip, user_agent)
    VALUES (v_uid, fn_sha256_hex(v_email), 'PASSWORD', FALSE, left(COALESCE(p_reason, 'BAD_PASSWORD'), 40),
            p_ip, left(p_user_agent, 200));
    IF v_uid IS NULL THEN
        RETURN QUERY SELECT NULL::int, FALSE, NULL::text, NULL::uuid; RETURN;
    END IF;
    SELECT * INTO c FROM user_credentials WHERE user_id = v_uid FOR UPDATE;
    IF NOT FOUND OR c.password_hash IS NULL THEN
        RETURN QUERY SELECT NULL::int, FALSE, NULL::text, v_uid; RETURN;
    END IF;
    IF c.password_locked_until > now() THEN
        RETURN QUERY SELECT 0, TRUE, NULL::text, v_uid; RETURN;     -- ya bloqueada: ni alarga el plazo ni envía otro correo
    END IF;
    v_count := CASE WHEN c.password_locked_until IS NOT NULL THEN 0 ELSE c.password_failed_count END + 1;   -- venció: empieza de cero
    IF v_count >= v_max THEN
        v_level := CASE WHEN c.password_locked_at > now() - interval '24 hours' THEN c.password_lock_level ELSE 0 END + 1;
        v_mins  := LEAST(fn_setting_int('login_lockout_minutes') * 2 ^ LEAST(v_level - 1, 15), fn_setting_int('login_lockout_max_minutes'))::int;
        UPDATE user_credentials
           SET password_failed_count = v_count, password_locked_at = now(), password_locked_until = now() + make_interval(mins => v_mins),
               password_lock_level = v_level, lock_count = lock_count + 1
         WHERE user_id = v_uid;
        IF v_level = 1 THEN
            v_tok := fn_auth_issue_token(v_uid, 'ACCOUNT_UNLOCK', p_ip);
        END IF;
        PERFORM fn_audit_security('PASSWORD_LOCKED', v_uid,
                                  jsonb_build_object('failures', v_count, 'minutes', v_mins));   -- la IP, solo en login_attempts (se purga)
        RETURN QUERY SELECT 0, TRUE, v_tok, v_uid;
    ELSE
        UPDATE user_credentials SET password_failed_count = v_count, password_locked_until = NULL WHERE user_id = v_uid;
        RETURN QUERY SELECT v_max - v_count, FALSE, NULL::text, v_uid;
    END IF;
END $$;

-- Registra un ingreso correcto con contraseña (el backend ya verificó el hash): reinicia el contador, anota desde qué
-- sesión se repitió, si ya había una, y devuelve el intento con el que se abre la sesión.
CREATE FUNCTION fn_auth_register_login_success(p_user_id uuid, p_ip inet DEFAULT NULL, p_user_agent text DEFAULT NULL)
RETURNS TABLE (login_attempt_id bigint, user_role user_role_enum)
LANGUAGE plpgsql SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE u users%ROWTYPE; c user_credentials%ROWTYPE; v_att bigint;
BEGIN
    SELECT * INTO u FROM users WHERE id = p_user_id;
    SELECT * INTO c FROM user_credentials WHERE user_id = p_user_id FOR UPDATE;
    IF NOT FOUND OR c.password_hash IS NULL OR u.id IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP020', MESSAGE = 'Inicio de sesión no válido';
    END IF;
    IF c.password_locked_until > now() THEN
        RAISE EXCEPTION USING ERRCODE = 'AP019',
            MESSAGE = 'Tu contraseña está bloqueada por intentos fallidos: espera unos minutos o usa el enlace que enviamos a tu correo';
    END IF;
    IF NOT u.is_active OR u.anonymized_at IS NOT NULL OR u.email_verified_at IS NULL OR u.role = 'ADMIN' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP003', MESSAGE = 'La cuenta no está habilitada, falta confirmar el correo o entra solo con Google';
    END IF;
    UPDATE user_credentials SET password_failed_count = 0, password_locked_until = NULL, password_lock_level = 0 WHERE user_id = p_user_id;
    UPDATE users SET last_login_at = now() WHERE id = p_user_id;
    INSERT INTO login_attempts (user_id, email_hash, method, success, ip, user_agent, session_family_id)
    VALUES (p_user_id, fn_sha256_hex(lower(u.email)), 'PASSWORD', TRUE, p_ip, left(p_user_agent, 200), fn_app_session_id())
    RETURNING id INTO v_att;
    RETURN QUERY SELECT v_att, u.role;
END $$;

-- Enlaces del correo. El de confirmación define la contraseña y confirma el correo en un solo paso: la elige
-- quien recibe el enlace, no quien escribió el correo en el registro.
CREATE FUNCTION fn_auth_verify_email(p_token text, p_password_hash text) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_user uuid := fn_auth_consume_token(p_token, 'EMAIL_VERIFY');
BEGIN
    PERFORM fn_auth_store_password(v_user, p_password_hash);
    UPDATE users SET email_verified_at = COALESCE(email_verified_at, now()) WHERE id = v_user;
    RETURN v_user;
END $$;

CREATE FUNCTION fn_auth_unlock_account(p_token text) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_user uuid := fn_auth_consume_token(p_token, 'ACCOUNT_UNLOCK');
BEGIN
    -- La serie de bloqueos sigue en pie hasta entrar bien: si vuelven a fallar, el siguiente dura más.
    UPDATE user_credentials SET password_failed_count = 0, password_locked_until = NULL WHERE user_id = v_user;
    PERFORM fn_audit_security('PASSWORD_UNLOCKED', v_user, jsonb_build_object('via', 'EMAIL'));
    RETURN v_user;
END $$;

-- Pide un enlace por correo: verificar el correo, desbloquear la contraseña,
-- restablecerla o definir un PIN nuevo. Devuelve el token para enviarlo, o NULL si
-- no corresponde (sin cuenta, nada que verificar o desbloquear, un ADMIN o el tope de esa cuenta):
-- el backend responde lo mismo en todos los casos. Si se acabaron los de hoy, lo dice antes de mirar si la cuenta existe.
CREATE FUNCTION fn_auth_request_link(p_email text, p_purpose auth_token_purpose_enum, p_ip inet DEFAULT NULL)
RETURNS TABLE (user_id uuid, token text)
LANGUAGE plpgsql SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE u users%ROWTYPE; c user_credentials%ROWTYPE;
BEGIN
    IF p_purpose <> 'EMAIL_VERIFY' AND fn_recovery_emails_left() <= 0 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP014',
            MESSAGE = 'Hoy ya se enviaron muchos enlaces: entra con Google o vuelve a intentarlo mañana';
    END IF;
    SELECT * INTO u FROM users WHERE id = fn_find_account(p_email);
    IF NOT FOUND OR NOT u.is_active OR u.anonymized_at IS NOT NULL THEN
        RETURN QUERY SELECT NULL::uuid, NULL::text; RETURN;
    END IF;
    SELECT * INTO c FROM user_credentials WHERE user_id = u.id;
    IF NOT (CASE p_purpose
               WHEN 'EMAIL_VERIFY'   THEN u.email_verified_at IS NULL AND u.role <> 'ADMIN' AND fn_setting_bool('local_login_enabled')
                                      AND (u.role <> 'STUDENT' OR fn_registration_emails_left() > 0)
               WHEN 'ACCOUNT_UNLOCK' THEN COALESCE(c.password_locked_until > now(), FALSE)
               WHEN 'PASSWORD_RESET' THEN u.role <> 'ADMIN' AND fn_setting_bool('local_login_enabled')
               WHEN 'PIN_RESET'      THEN c.pin_hash IS NOT NULL AND u.role <> 'ADMIN' END) THEN
        RETURN QUERY SELECT NULL::uuid, NULL::text; RETURN;
    END IF;
    RETURN QUERY SELECT u.id, fn_auth_issue_token(u.id, p_purpose, p_ip);
END $$;

-- Restablece la contraseña con el enlace: también la desbloquea, confirma el
-- correo (quien abrió el enlace lo controla) y cierra todas las sesiones.
CREATE FUNCTION fn_auth_reset_password(p_token text, p_new_hash text) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_user uuid := fn_auth_consume_token(p_token, 'PASSWORD_RESET');
BEGIN
    PERFORM fn_auth_store_password(v_user, p_new_hash);
    UPDATE users SET email_verified_at = COALESCE(email_verified_at, now()) WHERE id = v_user;
    PERFORM fn_sessions_revoke_user(v_user, 'PASSWORD_RESET');
    PERFORM fn_audit_security('PASSWORD_RESET', v_user);
    RETURN v_user;
END $$;

-- Cambio de contraseña con sesión (el backend ya comprobó la actual). Cierra
-- las demás sesiones y conserva la del dispositivo actual (p_keep_session_id). Solo la
-- propia: un administrador desbloquea o hace que pida el enlace, pero no fija contraseñas.
CREATE FUNCTION fn_auth_change_password(p_user_id uuid, p_new_hash text, p_keep_session_id uuid DEFAULT NULL)
RETURNS void
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    PERFORM fn_assert_self(p_user_id);
    PERFORM fn_auth_store_password(p_user_id, p_new_hash);
    PERFORM fn_sessions_revoke_user(p_user_id, 'PASSWORD_CHANGED',
                                    (SELECT family_id FROM user_sessions WHERE id = p_keep_session_id AND user_id = p_user_id));
    PERFORM fn_audit_security('PASSWORD_CHANGED', p_user_id);
END $$;

-- 4.2.6 PIN de la billetera (confirmación reforzada, "step-up") ------------------
-- Pagar con TiendaCoin más de wallet_pin_threshold_tc en 24 horas pide confirmar un PIN de 4 a 6 dígitos: protege el
-- saldo si el teléfono queda desbloqueado o prestado. La confirmación vale solo para la sesión que la hizo. Tres PIN
-- incorrectos bloquean las operaciones de dinero hasta definir otro con el enlace del correo; el de un ADMIN se bloquea
-- unos minutos y no se recupera por correo. El hash lo genera el backend. Crear el primero exige haber ingresado hace
-- poco (recent_login_minutes): quien toma un teléfono abierto no puede ponerle un PIN y gastar.
CREATE FUNCTION fn_auth_set_pin(p_user_id uuid, p_pin_hash text) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE c user_credentials%ROWTYPE;
BEGIN
    PERFORM fn_assert_self(p_user_id);
    SELECT * INTO c FROM user_credentials WHERE user_id = p_user_id FOR UPDATE;
    IF c.pin_hash IS NOT NULL
       AND NOT fn_step_up_active(c) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP018', MESSAGE = 'Confirma tu PIN actual antes de cambiarlo';
    END IF;
    IF c.pin_hash IS NULL AND NOT fn_auth_recent_login(p_user_id) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP018', MESSAGE = 'Escribe otra vez tu contraseña o entra con Google para crear tu PIN';
    END IF;
    INSERT INTO user_credentials (user_id, pin_hash, pin_updated_at)
    VALUES (p_user_id, p_pin_hash, now())
    ON CONFLICT (user_id) DO UPDATE
       SET pin_hash = EXCLUDED.pin_hash, pin_updated_at = now(), pin_failed_count = 0, pin_locked_at = NULL,
           step_up_until = NULL, step_up_session = NULL;          -- el nuevo también se confirma
    PERFORM fn_audit_security('PIN_SET', p_user_id);
END $$;

-- status: OK | NO_PIN | LOCKED. Solo con OK devuelve el hash.
CREATE FUNCTION fn_auth_pin_material(p_user_id uuid)
RETURNS TABLE (status text, pin_hash varchar, attempts_left int)
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE c user_credentials%ROWTYPE;
BEGIN
    PERFORM fn_assert_self(p_user_id);
    SELECT * INTO c FROM user_credentials WHERE user_id = p_user_id;
    RETURN QUERY SELECT
        CASE WHEN c.pin_hash IS NULL THEN 'NO_PIN' WHEN fn_pin_locked(c) THEN 'LOCKED' ELSE 'OK' END,
        CASE WHEN NOT fn_pin_locked(c) THEN c.pin_hash END,
        GREATEST(fn_setting_int('pin_max_failed_attempts') - CASE WHEN c.pin_locked_at IS NULL OR fn_pin_locked(c) THEN COALESCE(c.pin_failed_count, 0) ELSE 0 END, 0);
END $$;

CREATE FUNCTION fn_auth_register_pin_failure(p_user_id uuid, p_ip inet DEFAULT NULL)
RETURNS TABLE (attempts_left int, locked boolean, unlock_token text)
LANGUAGE plpgsql SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE c user_credentials%ROWTYPE; v_max int := fn_setting_int('pin_max_failed_attempts'); v_count int; v_tok text;
BEGIN
    PERFORM fn_assert_self(p_user_id);
    SELECT * INTO c FROM user_credentials WHERE user_id = p_user_id FOR UPDATE;
    IF NOT FOUND OR c.pin_hash IS NULL THEN
        RETURN QUERY SELECT NULL::int, FALSE, NULL::text; RETURN;
    END IF;
    IF fn_pin_locked(c) THEN
        RETURN QUERY SELECT 0, TRUE, NULL::text; RETURN;
    END IF;
    v_count := CASE WHEN c.pin_locked_at IS NULL THEN c.pin_failed_count + 1 ELSE 1 END;     -- al vencer un bloqueo se empieza otra vez
    IF v_count >= v_max THEN
        UPDATE user_credentials
           SET pin_failed_count = v_count, pin_locked_at = now(), step_up_until = NULL, lock_count = lock_count + 1
         WHERE user_id = p_user_id;
        -- El correo de un ADMIN suele estar abierto en el mismo navegador que el panel: a él no se le envía un enlace.
        IF NOT fn_user_has_role(p_user_id, 'ADMIN') THEN
            v_tok := fn_auth_issue_token(p_user_id, 'PIN_RESET', p_ip);
        END IF;
        PERFORM fn_audit_security('PIN_LOCKED', p_user_id, jsonb_build_object('failures', v_count));
        RETURN QUERY SELECT 0, TRUE, v_tok;
    ELSE
        UPDATE user_credentials SET pin_failed_count = v_count, pin_locked_at = NULL, step_up_until = NULL
         WHERE user_id = p_user_id;
        RETURN QUERY SELECT v_max - v_count, FALSE, NULL::text;
    END IF;
END $$;

-- PIN correcto: habilita las operaciones de dinero por wallet_step_up_minutes.
CREATE FUNCTION fn_auth_register_pin_success(p_user_id uuid) RETURNS timestamptz
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE c user_credentials%ROWTYPE; v_until timestamptz;
BEGIN
    PERFORM fn_assert_self(p_user_id);
    SELECT * INTO c FROM user_credentials WHERE user_id = p_user_id FOR UPDATE;
    IF NOT FOUND OR c.pin_hash IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP018', MESSAGE = 'Primero crea tu PIN';
    END IF;
    PERFORM fn_assert_pin_unlocked(c);
    IF fn_app_session_id() IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP018', MESSAGE = 'Ingresa otra vez para confirmar tu PIN';
    END IF;
    v_until := now() + make_interval(mins => fn_setting_int('wallet_step_up_minutes'));
    UPDATE user_credentials SET pin_failed_count = 0, pin_locked_at = NULL, step_up_until = v_until, step_up_session = fn_app_session_id()
     WHERE user_id = p_user_id;
    RETURN v_until;
END $$;

-- Define un PIN nuevo con el enlace del correo (olvidado o bloqueado).
CREATE FUNCTION fn_auth_reset_pin(p_token text, p_new_hash text) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_user uuid := fn_auth_consume_token(p_token, 'PIN_RESET');
BEGIN
    IF EXISTS (SELECT 1 FROM users WHERE id = v_user AND role = 'ADMIN') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'El PIN de un administrador lo quita otro administrador';
    END IF;
    UPDATE user_credentials
       SET pin_hash = p_new_hash, pin_updated_at = now(), pin_failed_count = 0, pin_locked_at = NULL, step_up_until = NULL
     WHERE user_id = v_user;
    PERFORM fn_audit_security('PIN_RESET', v_user, jsonb_build_object('via', 'EMAIL'));
    RETURN v_user;
END $$;

-- El PIN confirmado hace poco, y desde esta sesión. INTERNA.
CREATE FUNCTION fn_step_up_active(c user_credentials) RETURNS boolean
LANGUAGE sql STABLE RETURN COALESCE(c.step_up_until > now() AND c.step_up_session = fn_app_session_id(), FALSE);

-- El de un estudiante se bloquea hasta que define otro con el enlace de su correo; el de un ADMIN, unos minutos. INTERNA.
CREATE FUNCTION fn_pin_locked(c user_credentials) RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN c.pin_locked_at IS NOT NULL
       AND (c.pin_locked_at > now() - make_interval(mins => fn_setting_int('admin_pin_lockout_minutes'))
            OR NOT EXISTS (SELECT 1 FROM users u WHERE u.id = c.user_id AND u.role = 'ADMIN'));
END $$;

CREATE FUNCTION fn_assert_pin_unlocked(c user_credentials) RETURNS void
LANGUAGE plpgsql STABLE AS $$
BEGIN
    IF fn_pin_locked(c) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP019',
            MESSAGE = CASE WHEN EXISTS (SELECT 1 FROM users u WHERE u.id = c.user_id AND u.role = 'ADMIN')
                THEN format('Tu PIN está bloqueado por intentos fallidos: espera %s minutos o pide a otro administrador que lo desbloquee', fn_setting_int('admin_pin_lockout_minutes'))
                ELSE 'Tu PIN está bloqueado: usa el enlace que enviamos a tu correo' END;
    END IF;
END $$;

-- Exigida por la API monetaria: AP018 si falta el PIN o no se confirmó en los
-- últimos wallet_step_up_minutes; AP019 si está bloqueado.
CREATE FUNCTION fn_assert_step_up(p_user_id uuid) RETURNS void
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
DECLARE c user_credentials%ROWTYPE;
BEGIN
    IF NOT fn_setting_bool('wallet_pin_required') THEN
        RETURN;
    END IF;
    SELECT * INTO c FROM user_credentials WHERE user_id = p_user_id;
    IF c.pin_hash IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP018', MESSAGE = 'Crea el PIN de tu billetera para pagar montos altos con TiendaCoin';
    END IF;
    PERFORM fn_assert_pin_unlocked(c);
    IF NOT fn_step_up_active(c) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP018', MESSAGE = 'Confirma tu PIN para continuar';
    END IF;
END $$;

-- ¿Esta sesión ingresó hace poco? Con eso la PWA sabe, ante un AP018, si pedir Google o el PIN.
CREATE FUNCTION fn_auth_my_recent_login() RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
BEGIN
    RETURN fn_auth_recent_login(fn_app_user_id());
END $$;

-- Lo que puede desviar dinero o dar permisos exige las dos cosas: haber ingresado hace poco en esta sesión y el PIN del
-- administrador (RF-AUT-02.13). Google no vuelve a pedir la contraseña si su sesión sigue abierta en ese navegador; el PIN
-- sí hay que saberlo. INTERNA.
CREATE FUNCTION fn_assert_recent_login(p_action text) RETURNS void
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
DECLARE c user_credentials%ROWTYPE;
BEGIN
    IF fn_is_owner_connection() THEN
        RETURN;
    END IF;
    IF NOT fn_auth_recent_login(fn_app_user_id()) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP018', MESSAGE = format('Entra otra vez con Google para %s', p_action);
    END IF;
    SELECT * INTO c FROM user_credentials WHERE user_id = fn_app_user_id();
    IF c.pin_hash IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP018', MESSAGE = format('Crea tu PIN de administrador para %s', p_action);
    END IF;
    PERFORM fn_assert_pin_unlocked(c);
    IF NOT fn_step_up_active(c) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP018', MESSAGE = format('Confirma tu PIN para %s', p_action);
    END IF;
END $$;

-- Los parámetros de dinero o de seguridad (is_sensitive), entre ellos la cuenta DeUna que recibe los pagos: cambiarla desvía
-- el dinero de todos. Va después de trg_10, que revisa quién es, el rango y si el parámetro está bloqueado.
CREATE FUNCTION fn_sensitive_settings_recent_login() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    PERFORM fn_assert_recent_login('cambiar este parámetro');
    RETURN NEW;
END $$;

CREATE TRIGGER trg_20_sensitive_settings_recent_login
    BEFORE UPDATE ON app_settings
    FOR EACH ROW WHEN (NEW.is_sensitive AND NEW.value IS DISTINCT FROM OLD.value)
    EXECUTE FUNCTION fn_sensitive_settings_recent_login();

-- 4.2.7 Sesiones con refresh token rotativo (las escribe Java con JPA) ------------
-- La renovación llega sin usuario: solo trae la cookie. Esta función entrega la
-- sesión dueña de ese token y la bloquea; con su user_id, Java declara el actor y
-- sigue con JPA (rotar, revocar la familia si hubo reuso, limitar dispositivos). Las renovaciones
-- de una misma familia entran de a una: dos reintentos a la vez no dejan dos sesiones vivas.
CREATE FUNCTION fn_session_lookup(p_refresh_hash text) RETURNS user_sessions
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_s user_sessions%ROWTYPE;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended('session:' || family_id, 0)) FROM user_sessions WHERE refresh_hash = p_refresh_hash;
    SELECT * INTO v_s FROM user_sessions WHERE refresh_hash = p_refresh_hash FOR UPDATE;
    RETURN v_s;
END $$;

-- Aunque la escriba Java, una sesión no se puede fabricar: nace de un ingreso
-- registrado hace menos de 2 minutos o de rotar otra de la misma familia. Y un
-- token rotado o revocado no revive. El vencimiento lo recorta la base: ni pasa de
-- session_refresh_days ni la familia de session_absolute_days desde el ingreso.
CREATE FUNCTION fn_user_sessions_guard() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_start timestamptz;
BEGIN
    IF TG_OP = 'INSERT' THEN
        NEW.created_at := now();
        IF NEW.rotated_at IS NOT NULL OR NEW.revoked_at IS NOT NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP020', MESSAGE = 'Una sesión nueva no puede nacer cerrada';
        END IF;
        IF NOT EXISTS (SELECT 1 FROM users WHERE id = NEW.user_id AND is_active AND anonymized_at IS NULL) THEN
            RAISE EXCEPTION USING ERRCODE = 'AP020', MESSAGE = 'La cuenta no está activa';
        END IF;
        IF NEW.login_attempt_id IS NOT NULL THEN
            IF NOT EXISTS (SELECT 1 FROM login_attempts a WHERE a.id = NEW.login_attempt_id AND a.user_id = NEW.user_id
                              AND a.success AND a.created_at >= now() - interval '2 minutes')
               OR EXISTS (SELECT 1 FROM user_sessions WHERE family_id = NEW.family_id) THEN
                RAISE EXCEPTION USING ERRCODE = 'AP020', MESSAGE = 'Inicio de sesión no válido o vencido';
            END IF;
            v_start := now();
        ELSE
            SELECT o.family_started_at INTO v_start FROM user_sessions o
             WHERE o.family_id = NEW.family_id AND o.user_id = NEW.user_id
               AND o.replaced_by = NEW.id AND o.rotated_at IS NOT NULL AND o.revoked_at IS NULL;
            IF NOT FOUND THEN
                RAISE EXCEPTION USING ERRCODE = 'AP020', MESSAGE = 'La sesión no viene de un ingreso ni de una rotación';
            END IF;
        END IF;
        NEW.family_started_at := v_start;
        NEW.expires_at := LEAST(NEW.expires_at, now() + make_interval(days => fn_setting_int('session_refresh_days')),
                                v_start + make_interval(days => fn_setting_int('session_absolute_days')));
        IF NEW.expires_at <= now() THEN
            RAISE EXCEPTION USING ERRCODE = 'AP020', MESSAGE = 'La sesión llegó a su duración máxima: vuelve a ingresar';
        END IF;
        RETURN NEW;
    END IF;
    IF NEW.id <> OLD.id OR NEW.user_id <> OLD.user_id OR NEW.family_id <> OLD.family_id OR NEW.refresh_hash <> OLD.refresh_hash
       OR NEW.expires_at <> OLD.expires_at OR NEW.family_started_at <> OLD.family_started_at OR NEW.login_attempt_id IS DISTINCT FROM OLD.login_attempt_id
       OR (OLD.rotated_at IS NOT NULL AND (NEW.rotated_at IS DISTINCT FROM OLD.rotated_at OR NEW.replaced_by IS DISTINCT FROM OLD.replaced_by))
       OR (OLD.revoked_at IS NOT NULL AND (NEW.revoked_at IS DISTINCT FROM OLD.revoked_at OR NEW.revoke_reason IS DISTINCT FROM OLD.revoke_reason)) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Una sesión rotada o revocada no se modifica';
    END IF;
    IF OLD.revoked_at IS NULL AND NEW.revoke_reason = 'TOKEN_REUSE' THEN
        PERFORM fn_audit_security('REFRESH_TOKEN_REUSE', NEW.user_id, jsonb_build_object('family', NEW.family_id));
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_10_user_sessions_guard
    BEFORE INSERT OR UPDATE ON user_sessions
    FOR EACH ROW EXECUTE FUNCTION fn_user_sessions_guard();

-- 4.2.8 Administración de cuentas (solo ADMIN) ------------------------------------
-- Dar permisos exige el ingreso reciente y el PIN (fn_assert_recent_login).
CREATE FUNCTION fn_admin_create_user(p_email text, p_full_name text, p_role user_role_enum DEFAULT 'VENDOR')
RETURNS users
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_u users%ROWTYPE;
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    PERFORM fn_assert_recent_login('crear una cuenta del personal');
    INSERT INTO users (role, email, full_name) VALUES (p_role, lower(trim(p_email)), trim(p_full_name))
    RETURNING * INTO v_u;
    PERFORM fn_audit_security('USER_CREATED', v_u.id, jsonb_build_object('role', p_role));
    RETURN v_u;
END $$;

CREATE FUNCTION fn_admin_set_user_role(p_user_id uuid, p_role user_role_enum) RETURNS users
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_u users%ROWTYPE;
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    PERFORM fn_assert_recent_login('cambiar el rol de una cuenta');
    PERFORM fn_lock_accounts(ARRAY[p_user_id]);             -- puede recibir sus prendas iniciales (8.6)
    UPDATE users SET role = p_role WHERE id = p_user_id RETURNING * INTO v_u;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El usuario no existe';
    END IF;
    RETURN v_u;
END $$;

-- También volver a activar a alguien del personal: un administrador anterior recuperaría su acceso.
CREATE FUNCTION fn_admin_set_user_active(p_user_id uuid, p_active boolean) RETURNS users
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_u users%ROWTYPE;
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    IF p_active AND EXISTS (SELECT 1 FROM users WHERE id = p_user_id AND role <> 'STUDENT') THEN
        PERFORM fn_assert_recent_login('activar una cuenta del personal');       -- desactivarla es una urgencia: no espera
    END IF;
    PERFORM fn_lock_accounts(ARRAY[p_user_id]);             -- puede recibir sus prendas iniciales (8.6)
    UPDATE users SET is_active = p_active WHERE id = p_user_id RETURNING * INTO v_u;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El usuario no existe';
    END IF;
    RETURN v_u;
END $$;

-- Desbloqueo manual de contraseña y PIN (p. ej. el estudiante perdió su correo). Nadie se desbloquea a sí mismo: con el
-- panel abierto se podría probar PIN tras PIN.
CREATE FUNCTION fn_admin_unlock_credentials(p_user_id uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    IF p_user_id = fn_app_user_id() THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Tu propio PIN lo desbloquea otro administrador, o se desbloquea solo en unos minutos';
    END IF;
    UPDATE user_credentials
       SET password_failed_count = 0, password_locked_until = NULL, password_lock_level = 0, pin_failed_count = 0, pin_locked_at = NULL
     WHERE user_id = p_user_id;
    PERFORM fn_audit_security('CREDENTIALS_UNLOCKED', p_user_id, jsonb_build_object('via', 'ADMIN'));
END $$;

-- El PIN de un ADMIN no se recupera por correo, que suele estar abierto en el mismo navegador. Lo quita otro ADMIN, y el dueño
-- crea otro. Si hay un solo ADMIN, lo quita el propietario de la base (README, Administrar las cuentas).
CREATE FUNCTION fn_admin_clear_pin(p_user_id uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    IF NOT fn_is_owner_connection() THEN
        PERFORM fn_assert_actor_role('ADMIN');
        IF p_user_id = fn_app_user_id() THEN
            RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Tu propio PIN lo quita otro administrador; si lo sabes, cámbialo';
        END IF;
        PERFORM fn_assert_recent_login('quitar el PIN de otro administrador');
    END IF;
    IF NOT EXISTS (SELECT 1 FROM users WHERE id = p_user_id AND role = 'ADMIN') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Solo se quita el PIN de un administrador: los demás lo recuperan con su correo';
    END IF;
    UPDATE user_credentials SET pin_hash = NULL, pin_updated_at = NULL, pin_failed_count = 0, pin_locked_at = NULL,
           step_up_until = NULL, step_up_session = NULL WHERE user_id = p_user_id;
    PERFORM fn_audit_security('PIN_CLEARED', p_user_id);
END $$;

-- Cambio de rol, desactivación o anonimización: se cierran sus sesiones (el JWT
-- con el rol anterior caduca en minutos y el refresh ya no sirve). Al ascender a alguien, su PIN de estudiante no le
-- sirve como administrador.
CREATE FUNCTION fn_users_after_update() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    IF NEW.role <> OLD.role OR (OLD.is_active AND NOT NEW.is_active)
       OR (OLD.anonymized_at IS NULL AND NEW.anonymized_at IS NOT NULL) THEN
        PERFORM fn_sessions_revoke_user(NEW.id, CASE WHEN NEW.role <> OLD.role THEN 'ROLE_CHANGED'
                                                     ELSE 'ACCOUNT_DISABLED' END);
    END IF;
    -- Un ADMIN entra solo con Google: al ascender pierde su contraseña, el PIN que usaba como estudiante
    -- (el de un ADMIN se crea en su primer ingreso) y los enlaces que los cambiarían.
    IF NEW.role = 'ADMIN' AND OLD.role <> 'ADMIN' THEN
        UPDATE user_credentials SET password_hash = NULL, password_updated_at = NULL, password_failed_count = 0,
               password_locked_until = NULL, password_lock_level = 0, pin_hash = NULL, pin_updated_at = NULL, pin_failed_count = 0,
               pin_locked_at = NULL, step_up_until = NULL, step_up_session = NULL
         WHERE user_id = NEW.id AND (password_hash IS NOT NULL OR pin_hash IS NOT NULL);
        UPDATE auth_tokens SET revoked_at = now()
         WHERE user_id = NEW.id AND used_at IS NULL AND revoked_at IS NULL;
    END IF;
    -- Quien pasa a ser estudiante, o vuelve a estar activo, recibe lo gratuito que le falte.
    IF NEW.role = 'STUDENT' AND NEW.is_active AND (OLD.role <> 'STUDENT' OR NOT OLD.is_active) THEN
        PERFORM fn_student_starter_items(NEW.id);
    END IF;
    RETURN NULL;
END $$;

CREATE TRIGGER trg_users_after_update
    AFTER UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION fn_users_after_update();
CREATE TRIGGER trg_users_no_delete
    BEFORE DELETE ON users
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();   -- una cuenta se anonimiza, no se borra
CREATE TRIGGER trg_users_audit
    AFTER INSERT OR UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION fn_audit_row();
CREATE TRIGGER trg_user_credentials_audit
    AFTER INSERT OR UPDATE ON user_credentials
    FOR EACH ROW EXECUTE FUNCTION fn_audit_row();

-- ============================================================================
-- 5. OPERACIÓN: ESCUELAS, CARRITOS, HORARIOS, AVATAR, PRODUCTOS E INVENTARIO
-- ============================================================================
CREATE TABLE locations (
    id         UUID PRIMARY KEY DEFAULT fn_new_id(),
    name       VARCHAR(120) NOT NULL,
    address    VARCHAR(255),
    is_active  BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    version    BIGINT NOT NULL DEFAULT 0   -- sube con cada cambio: quien guarda sobre una vieja recibe 409
);
COMMENT ON COLUMN locations.version IS 'Versión para el bloqueo optimista: sube con cada cambio';

CREATE TABLE carts (
    id         UUID PRIMARY KEY DEFAULT fn_new_id(),
    name       VARCHAR(100) NOT NULL,
    is_active  BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    version    BIGINT NOT NULL DEFAULT 0   -- sube con cada cambio: quien guarda sobre una vieja recibe 409
);
COMMENT ON COLUMN carts.version IS 'Versión para el bloqueo optimista: sube con cada cambio';

-- Vendedores asignados a cada carrito: un vendedor solo ve, despacha y cobra
-- lo de sus carritos.
CREATE TABLE cart_staff (
    id         UUID PRIMARY KEY DEFAULT fn_new_id(),
    cart_id    UUID NOT NULL REFERENCES carts(id) ON DELETE RESTRICT,
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_cart_staff UNIQUE (cart_id, user_id)
);

CREATE FUNCTION fn_cart_staff_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NOT fn_user_has_role(NEW.user_id, 'VENDOR') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Solo se asignan vendedores activos a un carrito';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_cart_staff_guard
    BEFORE INSERT ON cart_staff
    FOR EACH ROW EXECUTE FUNCTION fn_cart_staff_guard();

-- ¿El actor atiende ese carrito? El administrador, todos.
CREATE FUNCTION fn_app_operates_cart(p_cart_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
DECLARE v_actor uuid := fn_app_user_id();
BEGIN
    RETURN fn_user_has_role(v_actor, 'ADMIN')
        OR (EXISTS (SELECT 1 FROM cart_staff WHERE cart_id = p_cart_id AND user_id = v_actor) AND fn_user_has_role(v_actor, 'VENDOR'));
END $$;

-- Una fila por franja y día de la semana (1 = lunes ... 7 = domingo, ISO).
CREATE TABLE schedules (
    id          UUID PRIMARY KEY DEFAULT fn_new_id(),
    cart_id     UUID NOT NULL REFERENCES carts(id) ON DELETE RESTRICT,
    location_id UUID NOT NULL REFERENCES locations(id) ON DELETE RESTRICT,
    slot_name   VARCHAR(60) NOT NULL,
    day_of_week SMALLINT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    start_time  TIME NOT NULL,
    end_time    TIME NOT NULL,
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    version     BIGINT NOT NULL DEFAULT 0,   -- sube con cada cambio: quien guarda sobre una vieja recibe 409

    CONSTRAINT chk_schedule_times CHECK (end_time > start_time),
    CONSTRAINT uq_schedule_cart_location UNIQUE (id, cart_id, location_id),
    -- Un carrito no puede estar en dos lugares a la vez el mismo día.
    -- (la fecha es solo un ancla: un tipo de rango propio no lo podría administrar el
    -- propietario en Supabase, porque PostgreSQL deja sus funciones a nombre del superusuario)
    CONSTRAINT ex_schedule_cart_overlap EXCLUDE USING gist (
        cart_id WITH =,
        day_of_week WITH =,
        tsrange(DATE '2000-01-01' + start_time, DATE '2000-01-01' + end_time, '[)') WITH &&
    ) WHERE (is_active)
);
COMMENT ON COLUMN schedules.version IS 'Versión para el bloqueo optimista: sube con cada cambio';

-- Días o turnos en que no se atiende (feriados, vacaciones, un carrito que no va). Sin
-- escuela ni horario, aplica a todos. Los plazos de retiro se saltan estos días.
CREATE TABLE service_exceptions (
    id          UUID PRIMARY KEY DEFAULT fn_new_id(),
    service_day DATE NOT NULL,
    location_id UUID REFERENCES locations(id) ON DELETE RESTRICT,   -- toda la escuela
    schedule_id UUID REFERENCES schedules(id) ON DELETE RESTRICT,   -- solo ese turno
    reason      VARCHAR(120) NOT NULL CHECK (length(trim(reason)) > 0),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_exception_scope CHECK (num_nonnulls(location_id, schedule_id) <= 1),
    CONSTRAINT uq_service_exception UNIQUE NULLS NOT DISTINCT (service_day, location_id, schedule_id)
);

-- ¿Ese turno atiende ese día?
CREATE FUNCTION fn_schedule_serves(p_schedule_id uuid, p_day date) RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (
    SELECT EXISTS (
      SELECT 1 FROM schedules s JOIN carts c ON c.id = s.cart_id JOIN locations l ON l.id = s.location_id
       WHERE s.id = p_schedule_id AND s.is_active AND c.is_active AND l.is_active
         AND s.day_of_week = extract(isodow FROM p_day)
         AND NOT EXISTS (SELECT 1 FROM service_exceptions e
                          WHERE e.service_day = p_day
                            AND (e.schedule_id = s.id OR e.location_id = s.location_id
                                 OR (e.schedule_id IS NULL AND e.location_id IS NULL)))));
END $$;

-- Hasta cuándo se guarda un pedido con retiro:
--   por cobrar en efectivo: el fin de su turno más pickup_grace_minutes;
--   DeUna sin validar: el fin del siguiente turno en esa escuela (tiempo para validarlo);
--   pagado: el fin del último turno del siguiente día de clases.
CREATE FUNCTION fn_pickup_until(p_schedule_id uuid, p_service_date date, p_status order_status_enum) RETURNS timestamptz
LANGUAGE plpgsql STABLE AS $$
DECLARE
    v_loc   uuid;
    v_own   timestamptz;
    v_end   timestamptz;
    v_grace interval := make_interval(mins => fn_setting_int('pickup_grace_minutes'));
BEGIN
    SELECT location_id, (p_service_date + end_time) AT TIME ZONE fn_app_tz() INTO v_loc, v_own FROM schedules WHERE id = p_schedule_id;
    IF p_status = 'PENDING_CASH' THEN
        RETURN v_own + v_grace;
    END IF;
    FOR i IN 0 .. 180 LOOP                                  -- cubre las vacaciones más largas
        CONTINUE WHEN i = 0 AND p_status = 'VERIFIED';
        SELECT CASE WHEN p_status = 'VERIFIED' THEN max(x.ends_at) ELSE min(x.ends_at) FILTER (WHERE x.ends_at > v_own) END
          INTO v_end
          FROM (SELECT (p_service_date + i + s.end_time) AT TIME ZONE fn_app_tz() AS ends_at
                  FROM schedules s
                 WHERE s.location_id = v_loc AND s.is_active
                   AND s.day_of_week = extract(isodow FROM p_service_date + i)
                   AND fn_schedule_serves(s.id, p_service_date + i)) x;
        EXIT WHEN v_end IS NOT NULL;
    END LOOP;
    RETURN COALESCE(v_end, v_own + interval '30 days') + v_grace;     -- escuela sin más turnos: 30 días
END $$;

-- Caja de un turno: se abre con el efectivo inicial y se cierra contando el dinero.
CREATE TABLE cash_sessions (
    id                  UUID PRIMARY KEY DEFAULT fn_new_id(),
    schedule_id         UUID NOT NULL REFERENCES schedules(id) ON DELETE RESTRICT,
    cart_id             UUID NOT NULL REFERENCES carts(id) ON DELETE RESTRICT,
    service_date        DATE NOT NULL,
    opening_amount      NUMERIC(10, 2) NOT NULL CHECK (opening_amount >= 0 AND opening_amount <> 'NaN'),
    opened_by           UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    opened_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    app_cash_amount     NUMERIC(10, 2) CHECK (app_cash_amount >= 0),       -- pedidos de la app cobrados en efectivo
    direct_sales_amount NUMERIC(10, 2) CHECK (direct_sales_amount >= 0 AND direct_sales_amount <> 'NaN'),   -- ventas sin la app, registradas producto por producto
    counted_amount      NUMERIC(10, 2) CHECK (counted_amount >= 0 AND counted_amount <> 'NaN'),        -- lo que se contó al cerrar
    difference          NUMERIC(10, 2) GENERATED ALWAYS AS
                        (counted_amount - opening_amount - app_cash_amount - direct_sales_amount) STORED,
    note                VARCHAR(200),
    closed_by           UUID REFERENCES users(id) ON DELETE RESTRICT,
    closed_at           TIMESTAMPTZ,

    CONSTRAINT uq_cash_session UNIQUE (schedule_id, service_date),
    CONSTRAINT chk_cash_closed CHECK (
        num_nonnulls(app_cash_amount, direct_sales_amount, counted_amount, closed_by, closed_at) IN (0, 5))
);

-- Espacios del avatar (inspirados en Roblox). Son datos, no un ENUM: el
-- administrador puede agregar un espacio nuevo sin cambiar el esquema.
-- max_items > 1 permite varios ítems a la vez (p. ej. 3 accesorios).
CREATE TABLE avatar_slots (
    code              VARCHAR(20) PRIMARY KEY CHECK (code ~ '^[A-Z_]{2,20}$'),
    name              VARCHAR(40) NOT NULL,
    max_items         SMALLINT NOT NULL DEFAULT 1 CHECK (max_items BETWEEN 1 AND 10),
    default_asset_key VARCHAR(80),            -- se dibuja si no hay nada equipado
    sort_order        SMALLINT NOT NULL DEFAULT 0,  -- orden de las capas al dibujar
    is_active         BOOLEAN NOT NULL DEFAULT TRUE,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),

    -- Todo estudiante tiene siempre un personaje, y solo uno.
    CONSTRAINT chk_character_slot CHECK (code <> 'CHARACTER' OR (is_active AND max_items = 1))
);

CREATE TABLE products (
    id                 UUID PRIMARY KEY DEFAULT fn_new_id(),
    name               VARCHAR(120) NOT NULL,
    description        TEXT,
    image_url          TEXT,
    price              NUMERIC(8, 2) NOT NULL CHECK (price >= 0 AND price <> 'NaN'),       -- en USD (en un especial lo calcula el trigger)
    coin_price         NUMERIC(8, 2) CHECK (coin_price > 0 AND coin_price <> 'NaN'),            -- precio en TiendaCoin (solo especiales)
    unit_cost          NUMERIC(8, 2) CHECK (unit_cost >= 0 AND unit_cost <> 'NaN'),  -- costo para el negocio (rentabilidad)
    points_reward      INT CHECK (points_reward >= 0),                  -- NULL = automático (points_per_usd)
    type               product_type_enum NOT NULL DEFAULT 'PHYSICAL',
    digital_amount     INT,                                             -- corazones, giros o cambios de personaje por unidad
    game_code          VARCHAR(30),                                     -- corazones de ese juego; NULL = de todos los encendidos
    avatar_slot        VARCHAR(20) REFERENCES avatar_slots(code) ON UPDATE CASCADE ON DELETE RESTRICT,
    avatar_asset_key   VARCHAR(80) UNIQUE,
    rarity             avatar_rarity_enum,                              -- solo ítems de avatar
    max_supply         INT CHECK (max_supply > 0),                      -- edición limitada numerada
    is_exclusive       BOOLEAN NOT NULL DEFAULT FALSE,                  -- solo se obtiene como premio
    is_special         BOOLEAN NOT NULL DEFAULT FALSE,                  -- producto especial: solo con TiendaCoin
    requires_promotion BOOLEAN NOT NULL DEFAULT FALSE,                  -- solo se vende dentro de una promoción
    members_only       BOOLEAN NOT NULL DEFAULT FALSE,                  -- solo lo compran quienes tienen el Pase
    pass_only          BOOLEAN NOT NULL DEFAULT FALSE,                  -- solo se gana en el Pase comprado; los marcos, siempre
    is_active          BOOLEAN NOT NULL DEFAULT TRUE,
    version            BIGINT NOT NULL DEFAULT 0,                       -- @Version
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),

    -- Claves para FKs compuestas que garantizan el tipo de producto referenciado.
    CONSTRAINT uq_products_id_type UNIQUE (id, type),
    CONSTRAINT uq_products_id_slot UNIQUE (id, avatar_slot),
    CONSTRAINT chk_avatar_metadata CHECK (
        (type = 'AVATAR_ITEM' AND avatar_slot IS NOT NULL AND avatar_asset_key IS NOT NULL AND rarity IS NOT NULL)
     OR (type <> 'AVATAR_ITEM' AND avatar_slot IS NULL AND avatar_asset_key IS NULL
         AND rarity IS NULL AND max_supply IS NULL)),
    CONSTRAINT chk_avatar_key_format CHECK (avatar_asset_key ~ '^[a-z0-9_]+$'),
    -- Se exige que no sea NULL aparte: NULL > 0 es desconocido, y un CHECK solo rechaza lo falso.
    CONSTRAINT chk_digital_amount CHECK (
        (digital_amount IS NOT NULL) = (type IN ('DIGITAL_HEART', 'DIGITAL_SPIN', 'CHARACTER_CHANGE'))
        AND COALESCE(digital_amount, 1) > 0),
    CONSTRAINT chk_product_game CHECK (game_code IS NULL OR type = 'DIGITAL_HEART'),
    CONSTRAINT chk_pass_product CHECK (type <> 'PASS' OR (price > 0 AND NOT is_exclusive AND NOT members_only)),
    -- Nadie tiene un marco gratis ni lo compra suelto: es el premio del nivel 10 del Pase.
    CONSTRAINT chk_pass_only CHECK ((NOT pass_only OR (type = 'AVATAR_ITEM' AND is_exclusive AND max_supply IS NULL))
        AND (avatar_slot IS DISTINCT FROM 'FRAME' OR pass_only)),
    -- Un especial se paga solo con TiendaCoin y su precio se fija en TiendaCoin.
    CONSTRAINT chk_special_coin_price CHECK (is_special = (coin_price IS NOT NULL)
        AND NOT (is_special AND (is_exclusive OR requires_promotion OR type IN ('PASS', 'CHARACTER_CHANGE')))),
    -- Un ítem gratuito se entrega a todos: no puede ser de edición limitada.
    CONSTRAINT chk_limited_not_free CHECK (max_supply IS NULL OR price > 0 OR is_exclusive),
    -- Gratis solo hay prendas y premios: un producto en 0 reservaría stock sin pagar ni penalizar.
    CONSTRAINT chk_free_only_avatar CHECK (price > 0 OR type = 'AVATAR_ITEM' OR is_exclusive),
    CONSTRAINT chk_product_image CHECK (image_url ~ '^https://[^[:space:]]+$')
);
COMMENT ON COLUMN products.points_reward IS
  'Puntos por unidad. NULL = floor(precio × points_per_usd). 0 = no da puntos.';
COMMENT ON COLUMN products.is_special IS
  'Producto especial: se paga solo con TiendaCoin, al precio de coin_price. El resto se paga con efectivo, DeUna o TiendaCoin.';

COMMENT ON COLUMN products.pass_only IS
  'Prenda exclusiva del Pase comprado: no sale en la ruleta, los códigos, los rankings, los juegos ni los regalos. Los marcos (FRAME) siempre lo son.';
CREATE UNIQUE INDEX uq_products_one_pass ON products (type) WHERE type = 'PASS' AND is_active;   -- un solo Pase a la venta

ALTER TABLE user_game_stats ADD CONSTRAINT fk_stats_character FOREIGN KEY (base_character_id) REFERENCES products(id) ON DELETE RESTRICT;

-- Personaje inicial: gratuito, para todos y sin venta. Con otro precio o exclusivo, es de los que se
-- compran o se ganan.
CREATE FUNCTION fn_is_starter_character(p products) RETURNS boolean
LANGUAGE sql IMMUTABLE
RETURN p.avatar_slot IS NOT DISTINCT FROM 'CHARACTER' AND p.price = 0
   AND NOT (p.is_exclusive OR p.members_only OR p.requires_promotion);

-- Valores por defecto, precio de los especiales y del cambio de personaje, y personajes.
CREATE FUNCTION fn_products_before_write() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.type = 'AVATAR_ITEM' AND NEW.rarity IS NULL THEN
        NEW.rarity := 'COMMON';
    END IF;
    -- El precio de un especial manda en TiendaCoin; en dólares es solo la equivalencia.
    IF NEW.is_special AND NEW.coin_price IS NOT NULL THEN
        NEW.price := round(NEW.coin_price * fn_setting_numeric('store_coin_usd_value'), 2);
    END IF;
    IF TG_OP = 'UPDATE' AND NEW.type <> OLD.type THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'El tipo de un producto no se cambia: crea otro producto';
    END IF;
    IF TG_OP = 'UPDATE' AND NEW.game_code IS DISTINCT FROM OLD.game_code THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'El juego de unos corazones no se cambia: crea otro producto';
    END IF;
    -- Un premio de la temporada en curso entrega lo que se publicó, también si lo que se edita es el producto.
    IF TG_OP = 'UPDATE' AND (NEW.digital_amount, NEW.max_supply) IS DISTINCT FROM (OLD.digital_amount, OLD.max_supply)
       AND EXISTS (SELECT 1 FROM pass_rewards r JOIN pass_seasons s ON s.id = r.season_id
                    WHERE r.product_id = OLD.id AND fn_local_today() BETWEEN s.starts_on AND s.ends_on) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Es un premio de la temporada del Pase en curso: su cantidad y sus copias no cambian. Crea otro producto';
    END IF;
    IF NEW.avatar_slot = 'FRAME' AND TG_OP = 'INSERT' THEN
        NEW.pass_only := TRUE;
        NEW.is_exclusive := TRUE;
    END IF;
    IF TG_OP = 'UPDATE' AND NEW.pass_only <> OLD.pass_only THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Lo exclusivo del Pase no cambia después: crea otro producto';
    END IF;
    -- El cambio de personaje tiene un solo precio, el parámetro en TiendaCoin; en dólares es su equivalencia.
    IF NEW.type = 'CHARACTER_CHANGE' THEN
        NEW.price := GREATEST(round(NEW.digital_amount * fn_setting_numeric('character_change_price_tc')
                                    * fn_setting_numeric('store_coin_usd_value'), 2), 0.01);
    END IF;
    IF TG_OP = 'UPDATE' AND NEW.avatar_slot IS DISTINCT FROM OLD.avatar_slot AND 'CHARACTER' IN (NEW.avatar_slot, OLD.avatar_slot) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Una prenda no pasa a ser personaje, ni al revés: crea otro producto';
    END IF;
    -- Sin ningún personaje inicial activo, quien se registre se quedaría sin avatar.
    IF TG_OP = 'UPDATE' AND OLD.is_active AND fn_is_starter_character(OLD) AND NOT (NEW.is_active AND fn_is_starter_character(NEW)) THEN
        PERFORM pg_advisory_xact_lock(hashtextextended('starter-characters', 0));   -- dos ADMIN a la vez
        IF NOT EXISTS (SELECT 1 FROM products p WHERE p.id <> OLD.id AND p.is_active AND fn_is_starter_character(p)) THEN
            RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'Debe quedar al menos un personaje inicial activo';
        END IF;
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_05_products_before_write
    BEFORE INSERT OR UPDATE ON products
    FOR EACH ROW EXECUTE FUNCTION fn_products_before_write();

-- Si cambia el parámetro, el producto recalcula su precio en dólares.
CREATE FUNCTION fn_character_price_changed() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    UPDATE products SET updated_at = now() WHERE type = 'CHARACTER_CHANGE';
    RETURN NULL;
END $$;

CREATE TRIGGER trg_app_settings_character_price
    AFTER UPDATE ON app_settings
    FOR EACH ROW WHEN (NEW.key = 'character_change_price_tc' AND NEW.value <> OLD.value)
    EXECUTE FUNCTION fn_character_price_changed();

-- Stock por carrito (solo productos físicos, garantizado por la FK compuesta).
CREATE TABLE cart_inventory (
    id           UUID PRIMARY KEY DEFAULT fn_new_id(),
    cart_id      UUID NOT NULL REFERENCES carts(id) ON DELETE RESTRICT,
    product_id   UUID NOT NULL,
    product_type product_type_enum NOT NULL DEFAULT 'PHYSICAL' CHECK (product_type = 'PHYSICAL'),
    stock        INT NOT NULL DEFAULT 0 CHECK (stock >= 0),
    min_stock    INT NOT NULL DEFAULT 0 CHECK (min_stock >= 0),   -- alerta de reposición
    version      BIGINT NOT NULL DEFAULT 0,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_cart_product UNIQUE (cart_id, product_id),
    CONSTRAINT fk_cart_inventory_product FOREIGN KEY (product_id, product_type)
        REFERENCES products (id, type) ON DELETE RESTRICT
);
ALTER TABLE cart_inventory SET (fillfactor = 80);
COMMENT ON COLUMN cart_inventory.stock IS
  'Caché de inventory_movements. Para cambiarlo usa fn_inventory_adjust().';


-- ============================================================================
-- 6. PEDIDOS Y PROMOCIONES
-- ============================================================================
CREATE SEQUENCE order_display_seq START 1;

CREATE TABLE orders (
    id                  UUID PRIMARY KEY DEFAULT fn_new_id(),
    order_code          VARCHAR(20) NOT NULL UNIQUE DEFAULT ('ORD-' || nextval('order_display_seq')),
    user_id             UUID REFERENCES users(id) ON DELETE RESTRICT,   -- NULL = invitado (sin datos personales)
    -- Carrito/escuela/horario: obligatorios si hay productos físicos o pago en efectivo.
    cart_id             UUID REFERENCES carts(id) ON DELETE RESTRICT,
    location_id         UUID REFERENCES locations(id) ON DELETE RESTRICT,
    schedule_id         UUID,
    service_date        DATE NOT NULL DEFAULT fn_local_today(),  -- día de retiro (hora local)
    total_amount        NUMERIC(10, 2) NOT NULL CHECK (total_amount >= 0),  -- USD (con TiendaCoin, su equivalencia)
    total_coins         NUMERIC(18, 6) CHECK (total_coins >= 0),  -- lo que se debita si se paga con TiendaCoin
    payment_method      payment_method_enum NOT NULL,
    status              order_status_enum NOT NULL,   -- si llega NULL, el trigger pone el inicial
    receipt_image_url   TEXT CHECK (receipt_image_url ~ '^https://[^[:space:]]+$'),
    receipt_purged_at   TIMESTAMPTZ,                   -- la captura se borró al vencer su plazo
    receipt_sha256      VARCHAR(64) UNIQUE CHECK (receipt_sha256 ~ '^[0-9a-f]{64}$'),
    deuna_reference     VARCHAR(40) CHECK (deuna_reference ~ '[A-Za-z0-9]'),   -- nº de transacción DeUna
    qr_token            VARCHAR(64) NOT NULL UNIQUE DEFAULT encode(gen_random_bytes(16), 'hex'),
    pickup_code         VARCHAR(8) NOT NULL DEFAULT fn_random_code(6),   -- código secreto para retirar sin el QR
    pickup_until        TIMESTAMPTZ,                   -- hasta cuándo se guarda (fn_pickup_until); NULL = solo digital
    dispatch_cart_id    UUID REFERENCES carts(id) ON DELETE RESTRICT,   -- carrito que lo entregó
    validated_by        UUID REFERENCES users(id) ON DELETE RESTRICT,
    validated_at        TIMESTAMPTZ,
    dispatched_by       UUID REFERENCES users(id) ON DELETE RESTRICT,
    dispatched_at       TIMESTAMPTZ,
    cancelled_by        UUID REFERENCES users(id) ON DELETE RESTRICT,
    cancelled_at        TIMESTAMPTZ,
    cancel_reason       cancel_reason_enum,
    abandoned_at        TIMESTAMPTZ,
    refund_method       refund_method_enum,
    refunded_by         UUID REFERENCES users(id) ON DELETE RESTRICT,
    refunded_at         TIMESTAMPTZ,
    refund_reference    VARCHAR(60),
    payment_missing_by  UUID REFERENCES users(id) ON DELETE RESTRICT,   -- el ADMIN comprobó que el dinero nunca llegó
    payment_missing_at  TIMESTAMPTZ,
    payment_missing_note VARCHAR(200),
    receipt_is_fake     BOOLEAN NOT NULL DEFAULT FALSE,  -- el ADMIN comprobó que ese comprobante no era de un pago
    request_key         VARCHAR(80),                   -- idempotencia: reintentar no duplica el pedido ni el cobro
    member_at_order     BOOLEAN NOT NULL DEFAULT FALSE, -- tenía el Pase al pedir (copia histórica de beneficios)
    version             BIGINT NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- Transferencia en dos pasos: primero se aparta el pedido y después llega la captura.
    receipt_due_at        TIMESTAMPTZ,
    receipt_sent_at       TIMESTAMPTZ,
    claimed_reference     VARCHAR(40) CHECK (claimed_reference ~ '[A-Za-z0-9]'),
    free_cancel_until     TIMESTAMPTZ,
    has_cancel_grace      BOOLEAN NOT NULL DEFAULT TRUE,
    grace_uses            INT NOT NULL DEFAULT 0 CHECK (grace_uses >= 0),
    late_cancelled_at     TIMESTAMPTZ,
    receipt_retry_until   TIMESTAMPTZ,
    discarded_receipt_url TEXT,
    validation_fixed_at   TIMESTAMPTZ,

    CONSTRAINT uq_orders_request_key UNIQUE (user_id, request_key),
    CONSTRAINT chk_request_key CHECK (request_key IS NULL OR request_key ~ '^[A-Za-z0-9_.:-]{8,80}$'),
    -- El invitado paga solo por transferencia: sin cuenta no hay a quién cobrar ni penalizar.
    CONSTRAINT chk_guest_only_deuna CHECK (user_id IS NOT NULL OR payment_method = 'DEUNA'),
    -- Carrito, escuela y horario van juntos y deben coincidir con el horario.
    CONSTRAINT chk_place_all_or_none CHECK (
        (cart_id IS NULL AND location_id IS NULL AND schedule_id IS NULL)
     OR (cart_id IS NOT NULL AND location_id IS NOT NULL AND schedule_id IS NOT NULL)),
    CONSTRAINT fk_orders_schedule FOREIGN KEY (schedule_id, cart_id, location_id)
        REFERENCES schedules (id, cart_id, location_id) ON DELETE RESTRICT,
    CONSTRAINT chk_cash_needs_place CHECK (payment_method <> 'CASH' OR schedule_id IS NOT NULL),
    CONSTRAINT chk_coin_total CHECK ((payment_method = 'STORE_COIN') = (total_coins IS NOT NULL)),
    -- Coherencia de pago.
    CONSTRAINT chk_status_vs_payment CHECK (
        (payment_method = 'CASH'       AND status IN ('PENDING_CASH', 'DELIVERED', 'CANCELLED', 'ABANDONED'))
     OR (payment_method = 'DEUNA'      AND status <> 'PENDING_CASH')
     OR (payment_method = 'STORE_COIN' AND status IN ('VERIFIED', 'DELIVERED', 'CANCELLED', 'ABANDONED'))),
    -- Un DeUna tiene su captura o todavía está apartado sin ella (receipt_due_at).
    CONSTRAINT chk_deuna_receipt CHECK (payment_method <> 'DEUNA'
        OR (receipt_sha256 IS NOT NULL AND receipt_sent_at IS NOT NULL AND (receipt_image_url IS NULL) = (receipt_purged_at IS NOT NULL))
        OR (num_nonnulls(receipt_sha256, receipt_image_url, receipt_purged_at, receipt_sent_at, claimed_reference, deuna_reference) = 0
            AND receipt_due_at IS NOT NULL AND status IN ('PENDING_VERIFICATION', 'CANCELLED'))),
    CONSTRAINT chk_receipt_only_deuna CHECK (payment_method = 'DEUNA'
        OR (receipt_image_url IS NULL AND receipt_sha256 IS NULL AND deuna_reference IS NULL)),
    -- Auditoría obligatoria por estado.
    CONSTRAINT chk_validation_audit CHECK (
        NOT (payment_method = 'DEUNA' AND status IN ('VERIFIED', 'DELIVERED'))
        OR (validated_by IS NOT NULL AND validated_at IS NOT NULL AND deuna_reference IS NOT NULL)),
    CONSTRAINT chk_coin_paid_audit CHECK (payment_method <> 'STORE_COIN' OR validated_at IS NOT NULL),
    CONSTRAINT chk_delivered_audit CHECK (status <> 'DELIVERED'
        OR (dispatched_by IS NOT NULL AND dispatched_at IS NOT NULL)),
    CONSTRAINT chk_cancelled_audit CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL AND cancel_reason IS NOT NULL)),
    CONSTRAINT chk_abandoned_audit CHECK ((status = 'ABANDONED') = (abandoned_at IS NOT NULL)),
    -- Lo pagado con dinero vuelve en dinero, con referencia, y lo registra un ADMIN (pedido
    -- DeUna no entregado). Lo pagado con TC vuelve solo en TC.
    CONSTRAINT chk_refund_fields CHECK ((refunded_at IS NULL) = (refund_method IS NULL)),
    CONSTRAINT chk_refund CHECK (refunded_at IS NULL
        OR (payment_method = 'STORE_COIN' AND refund_method = 'STORE_COIN' AND status IN ('CANCELLED', 'ABANDONED'))
        OR (refund_method <> 'STORE_COIN' AND refunded_by IS NOT NULL AND refund_reference IS NOT NULL
            AND payment_method = 'DEUNA' AND status IN ('CANCELLED', 'ABANDONED'))),
    -- «No llegó el dinero» cierra la revisión de un DeUna anulado sin validar.
    CONSTRAINT chk_payment_missing CHECK (num_nonnulls(payment_missing_by, payment_missing_at, payment_missing_note) = 0
        OR (num_nonnulls(payment_missing_by, payment_missing_at, payment_missing_note) = 3
            AND payment_method = 'DEUNA' AND status = 'CANCELLED' AND validated_at IS NULL)),
    CONSTRAINT chk_fake_receipt CHECK (NOT receipt_is_fake
        OR (payment_method = 'DEUNA' AND status = 'CANCELLED' AND validated_at IS NULL)),
    CONSTRAINT chk_receipt_steps_only_deuna CHECK (payment_method = 'DEUNA'
        OR num_nonnulls(receipt_due_at, receipt_sent_at, claimed_reference) = 0),
    CONSTRAINT chk_receipt_retry CHECK (num_nonnulls(receipt_retry_until, discarded_receipt_url) = 0
        OR (payment_method = 'DEUNA' AND receipt_sha256 IS NOT NULL)),
    CONSTRAINT chk_late_cancel CHECK (late_cancelled_at IS NULL OR (status = 'CANCELLED' AND payment_method = 'CASH'))
);
COMMENT ON COLUMN orders.receipt_due_at IS 'DeUna: hasta cuándo se aparta el pedido mientras llega la captura. Vacío si nació con ella';
COMMENT ON COLUMN orders.receipt_sent_at IS 'DeUna: cuándo llegó la captura. Después de cancelled_at: el apartado ya había vencido y hay que devolver el dinero';
COMMENT ON COLUMN orders.claimed_reference IS 'DeUna: número de transacción que escribió el cliente. El comprobado por el ADMIN es deuna_reference';
COMMENT ON COLUMN orders.free_cancel_until IS 'Efectivo: hasta cuándo se anula sin falta. TiendaCoin: hasta cuándo lo anula el estudiante. El inicio del turno, o cancel_grace_minutes después de pedir si ya había empezado';
COMMENT ON COLUMN orders.has_cancel_grace IS 'Efectivo y TiendaCoin: si le tocan los cancel_grace_minutes. Falso si ese día el estudiante ya gastó los suyos (cancel_grace_per_day)';
COMMENT ON COLUMN orders.grace_uses IS 'Veces que el estudiante anuló este pedido, o le quitó un producto, dentro de los minutos de gracia y con el turno empezado';
COMMENT ON COLUMN orders.late_cancelled_at IS 'Efectivo: cuándo lo anuló el estudiante, si el turno ya había empezado. Cuenta como un pedido no retirado';
COMMENT ON COLUMN orders.receipt_retry_until IS 'DeUna: hasta cuándo el cliente puede cambiar su captura. Vacío si ya la cambió. Mientras no pase, el ADMIN no la ve';
COMMENT ON COLUMN orders.discarded_receipt_url IS 'DeUna: la captura que se cambió, hasta que Cloudinary confirme que la borró';
COMMENT ON COLUMN orders.validation_fixed_at IS 'DeUna: cuándo corrigió un ADMIN una validación equivocada. El motivo está en audit_log';
-- La misma transacción escrita con otras mayúsculas, espacios o guiones sigue siendo la misma.
CREATE UNIQUE INDEX uq_orders_deuna_reference ON orders (upper(regexp_replace(deuna_reference, '[^A-Za-z0-9]', '', 'g')));

-- El invitado también tiene idempotencia: su clave es un secreto largo de la PWA.
CREATE UNIQUE INDEX uq_orders_guest_request_key ON orders (request_key) WHERE user_id IS NULL;
-- El código secreto no se repite entre los pedidos abiertos.
CREATE UNIQUE INDEX uq_orders_pickup_code_open ON orders (pickup_code)
    WHERE status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED');

-- ¿Está apartado y todavía espera su captura? Sigue en PENDING_VERIFICATION: aparta stock y cuenta en los topes como cualquiera
-- sin pagar. Lo distingue receipt_sha256 vacío, y vence en receipt_due_at, no en pickup_until, que es el plazo para validarlo.
CREATE FUNCTION fn_awaits_receipt(o orders) RETURNS boolean
LANGUAGE sql STABLE
RETURN o.payment_method = 'DEUNA' AND o.status = 'PENDING_VERIFICATION' AND o.receipt_sha256 IS NULL;

-- ¿Se puede cambiar todavía una captura equivocada? Una sola vez y en los primeros minutos, mientras el pedido siga por validar
-- (RF-PAG-01.21).
CREATE FUNCTION fn_receipt_can_change(o orders) RETURNS boolean
LANGUAGE sql STABLE
RETURN COALESCE(o.status = 'PENDING_VERIFICATION' AND o.receipt_retry_until > now(), FALSE);

CREATE TABLE order_status_history (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id    UUID NOT NULL REFERENCES orders(id) ON DELETE RESTRICT,
    from_status order_status_enum,
    to_status   order_status_enum NOT NULL,
    changed_by  UUID REFERENCES users(id) ON DELETE RESTRICT,
    changed_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Reclamos de comprobantes rechazados: el cliente pide que se vuelva a revisar la captura que ya subió. Uno
-- por pedido; la respuesta la da un ADMIN y no se cambia.
CREATE TABLE receipt_claims (
    id                UUID PRIMARY KEY DEFAULT fn_new_id(),
    order_id          UUID NOT NULL UNIQUE REFERENCES orders(id) ON DELETE RESTRICT,
    claimed_reference VARCHAR(40) CHECK (claimed_reference ~ '[A-Za-z0-9]'),   -- nº de transacción que ve el cliente en su DeUna
    message           VARCHAR(300),                    -- lo que explica; un invitado no escribe nada
    was_fake          BOOLEAN NOT NULL,                -- contaba como falso al reclamar
    status            receipt_claim_status_enum NOT NULL DEFAULT 'OPEN',
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_by       UUID REFERENCES users(id) ON DELETE RESTRICT,
    resolved_at       TIMESTAMPTZ,
    answer            VARCHAR(300),                    -- la respuesta que lee el cliente

    CONSTRAINT chk_claim_answer CHECK (num_nonnulls(resolved_by, resolved_at, answer) = CASE status WHEN 'OPEN' THEN 0 ELSE 3 END)
);

-- Ventas en el carrito sin pedido, producto por producto: bajan el stock y cuadran la caja. Solo se
-- registran y se anulan con la caja abierta.
CREATE TABLE direct_sales (
    id              UUID PRIMARY KEY DEFAULT fn_new_id(),
    cash_session_id UUID NOT NULL REFERENCES cash_sessions(id) ON DELETE RESTRICT,
    product_id      UUID NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    quantity        INT NOT NULL CHECK (quantity BETWEEN 1 AND 100),
    unit_price      NUMERIC(8, 2) NOT NULL CHECK (unit_price > 0),    -- el del catálogo en ese momento
    unit_cost       NUMERIC(8, 2) CHECK (unit_cost >= 0),             -- copia del costo (rentabilidad)
    line_total      NUMERIC(10, 2) GENERATED ALWAYS AS (quantity * unit_price) STORED,
    request_key     VARCHAR(100) NOT NULL,                            -- un doble toque no la registra dos veces
    created_by      UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    voided_by       UUID REFERENCES users(id) ON DELETE RESTRICT,
    voided_at       TIMESTAMPTZ,
    void_note       VARCHAR(200),

    CONSTRAINT uq_direct_sale_request UNIQUE (cash_session_id, request_key, product_id),
    CONSTRAINT chk_direct_sale_void CHECK (num_nonnulls(voided_by, voided_at, void_note) IN (0, 3))
);

-- Lo que el vendedor contó en el carrito al cerrar cada caja, producto por producto. Es lo único que descubre una venta que nadie
-- registró: el dinero cuadra, pero falta el producto. No cambia el stock: eso lo decide el administrador.
CREATE TABLE stock_counts (
    id              UUID PRIMARY KEY DEFAULT fn_new_id(),
    cash_session_id UUID NOT NULL REFERENCES cash_sessions(id) ON DELETE RESTRICT,
    product_id      UUID NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    expected_units  INT NOT NULL CHECK (expected_units >= 0),          -- lo disponible y lo apartado que sigue en el carrito
    counted_units   INT NOT NULL CHECK (counted_units BETWEEN 0 AND 9999),
    difference      INT GENERATED ALWAYS AS (counted_units - expected_units) STORED,
    unit_price      NUMERIC(8, 2) NOT NULL,                            -- el del catálogo en ese momento, para saber cuánto dinero falta
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_stock_count UNIQUE (cash_session_id, product_id)
);

-- Movimientos de inventario (ledger del stock).
CREATE TABLE inventory_movements (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    cart_id    UUID NOT NULL REFERENCES carts(id) ON DELETE RESTRICT,
    product_id UUID NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    delta      INT NOT NULL CHECK (delta <> 0),
    reason     inventory_reason_enum NOT NULL,
    order_id   UUID REFERENCES orders(id) ON DELETE RESTRICT,
    direct_sale_id UUID REFERENCES direct_sales(id) ON DELETE RESTRICT,
    request_key VARCHAR(100) UNIQUE,                 -- un doble clic del ADMIN no repone dos veces
    note       VARCHAR(200),
    created_by UUID REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_movement_order CHECK ((reason IN ('ORDER_RESERVED', 'ORDER_RELEASED')) = (order_id IS NOT NULL)),
    CONSTRAINT chk_movement_sale CHECK ((reason IN ('DIRECT_SALE', 'DIRECT_SALE_VOID')) = (direct_sale_id IS NOT NULL)),
    CONSTRAINT chk_movement_sign CHECK (
        (reason IN ('RESTOCK', 'ORDER_RELEASED', 'DIRECT_SALE_VOID') AND delta > 0)
     OR (reason IN ('ORDER_RESERVED', 'SHRINKAGE', 'DIRECT_SALE') AND delta < 0)
     OR reason = 'ADJUSTMENT')
);

-- Promociones especiales (p. ej. San Valentín): productos con precio en
-- TiendaCoin, ventana de fechas y límite por estudiante. Solo se pagan con TC.
CREATE TABLE promotions (
    id          UUID PRIMARY KEY DEFAULT fn_new_id(),
    code        VARCHAR(40) NOT NULL UNIQUE CHECK (code ~ '^[A-Z0-9_-]{3,40}$'),
    name        VARCHAR(120) NOT NULL,
    description TEXT,
    image_url   TEXT CHECK (image_url ~ '^https://[^[:space:]]+$'),
    starts_at   TIMESTAMPTZ NOT NULL,
    ends_at     TIMESTAMPTZ NOT NULL,
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    members_only BOOLEAN NOT NULL DEFAULT FALSE,   -- campaña exclusiva del Pase AmaiCoin
    created_by  UUID REFERENCES users(id) ON DELETE RESTRICT,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    version     BIGINT NOT NULL DEFAULT 0,   -- sube con cada cambio: quien guarda sobre una vieja recibe 409

    CONSTRAINT chk_promotion_window CHECK (ends_at > starts_at)
);
COMMENT ON COLUMN promotions.version IS 'Versión para el bloqueo optimista: sube con cada cambio';

CREATE TABLE promotion_products (
    id                 UUID PRIMARY KEY DEFAULT fn_new_id(),
    promotion_id       UUID NOT NULL REFERENCES promotions(id) ON DELETE RESTRICT,
    product_id         UUID NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    coin_price         NUMERIC(8, 2) NOT NULL CHECK (coin_price > 0 AND coin_price <> 'NaN'),   -- precio en TiendaCoin
    max_units_per_user INT CHECK (max_units_per_user > 0),
    max_units_total    INT CHECK (max_units_total > 0),
    CONSTRAINT uq_promotion_product UNIQUE (promotion_id, product_id)
);

CREATE FUNCTION fn_promotion_products_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE p products%ROWTYPE;
BEGIN
    SELECT * INTO p FROM products WHERE id = NEW.product_id;
    IF p.type = 'PASS' OR p.is_exclusive THEN
        RAISE EXCEPTION USING ERRCODE = 'AP014',
            MESSAGE = 'Una promoción no incluye el Pase ni ítems exclusivos (solo premio)';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_promotion_products_guard
    BEFORE INSERT OR UPDATE ON promotion_products
    FOR EACH ROW EXECUTE FUNCTION fn_promotion_products_guard();


-- ============================================================================
-- 7. GAMIFICACIÓN Y ECONOMÍA MONETARIA (TABLAS)
-- ============================================================================

-- 7.1 Gamificación -----------------------------------------------------------

-- Ledger de puntos, corazones extra de cada juego, giros y cambios de personaje. Puntos semanales = suma por rango de fechas.
CREATE TABLE wallet_ledger (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    currency        wallet_currency_enum NOT NULL,
    delta           INT NOT NULL CHECK (delta <> 0),
    reason          ledger_reason_enum NOT NULL,
    order_id        UUID REFERENCES orders(id) ON DELETE RESTRICT,
    game_code       VARCHAR(30),                    -- juego de los corazones
    idempotency_key VARCHAR(150) NOT NULL UNIQUE,   -- p. ej. 'ORDER:<id>:POINTS'
    note            VARCHAR(200),
    created_by      UUID REFERENCES users(id) ON DELETE RESTRICT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_wallet_game CHECK ((currency = 'HEARTS') = (game_code IS NOT NULL))
);

-- Premios físicos pendientes de retiro (los digitales se acreditan al instante).
CREATE TABLE user_rewards (
    id               UUID PRIMARY KEY DEFAULT fn_new_id(),
    user_id          UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    product_id       UUID NOT NULL,
    product_type     product_type_enum NOT NULL DEFAULT 'PHYSICAL' CHECK (product_type = 'PHYSICAL'),
    source           reward_source_enum NOT NULL CHECK (source NOT IN ('DEFAULT', 'PURCHASE')),
    status           reward_status_enum NOT NULL DEFAULT 'AVAILABLE',
    grant_key        VARCHAR(160) UNIQUE,
    claimed_order_id UUID REFERENCES orders(id) ON DELETE RESTRICT,
    claimed_at       TIMESTAMPTZ,
    expires_at       TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT fk_user_rewards_product FOREIGN KEY (product_id, product_type)
        REFERENCES products (id, type) ON DELETE RESTRICT,
    CONSTRAINT chk_reward_order CHECK ((status IN ('RESERVED', 'CLAIMED')) = (claimed_order_id IS NOT NULL)),
    CONSTRAINT chk_reward_claimed CHECK ((status = 'CLAIMED') = (claimed_at IS NOT NULL))
);

CREATE TABLE order_items (
    id                 UUID PRIMARY KEY DEFAULT fn_new_id(),
    order_id           UUID NOT NULL REFERENCES orders(id) ON DELETE RESTRICT,
    product_id         UUID NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    product_name       VARCHAR(120) NOT NULL,                -- copia histórica (la llena el trigger)
    quantity           INT NOT NULL DEFAULT 1 CHECK (quantity > 0),
    unit_price         NUMERIC(8, 2) NOT NULL CHECK (unit_price >= 0),  -- la llena el trigger si es NULL
    unit_coins         NUMERIC(18, 6) CHECK (unit_coins >= 0),          -- precio en TiendaCoin (solo si se paga con TiendaCoin)
    line_total         NUMERIC(10, 2) GENERATED ALWAYS AS (quantity * unit_price) STORED,
    is_free_reward     BOOLEAN NOT NULL DEFAULT FALSE,
    reward_id          UUID REFERENCES user_rewards(id) ON DELETE RESTRICT,
    promotion_id       UUID,
    points_each        INT NOT NULL DEFAULT 0 CHECK (points_each >= 0),       -- copia histórica de los puntos
    reward_amount_each INT CHECK (reward_amount_each > 0),                    -- copia: corazones, giros o cambios por unidad
    unit_cost          NUMERIC(8, 2) CHECK (unit_cost >= 0),                  -- copia del costo (rentabilidad)
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_free_reward_link CHECK (is_free_reward = (reward_id IS NOT NULL)),
    CONSTRAINT chk_free_reward_line CHECK (NOT is_free_reward
        OR (unit_price = 0 AND quantity = 1 AND promotion_id IS NULL AND points_each = 0)),
    CONSTRAINT fk_order_items_promotion FOREIGN KEY (promotion_id, product_id)
        REFERENCES promotion_products (promotion_id, product_id) ON DELETE RESTRICT
);

CREATE TABLE user_avatar_items (
    id            UUID PRIMARY KEY DEFAULT fn_new_id(),
    user_id       UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    product_id    UUID NOT NULL,
    product_type  product_type_enum NOT NULL DEFAULT 'AVATAR_ITEM' CHECK (product_type = 'AVATAR_ITEM'),
    acquired_via  reward_source_enum NOT NULL,
    serial_number INT CHECK (serial_number > 0),     -- n.º de copia en ediciones limitadas (#7 de 50)
    acquired_at   TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_user_avatar_item UNIQUE (user_id, product_id),
    CONSTRAINT uq_avatar_serial UNIQUE (product_id, serial_number),
    CONSTRAINT fk_user_avatar_items_product FOREIGN KEY (product_id, product_type)
        REFERENCES products (id, type) ON DELETE RESTRICT
);

-- El personaje y lo que lleva puesto. Las FKs garantizan que el usuario posee el
-- ítem y que el ítem corresponde al espacio; el trigger limita cuántos caben.
CREATE TABLE user_avatar_equipped (
    id          UUID PRIMARY KEY DEFAULT fn_new_id(),
    user_id     UUID NOT NULL,
    product_id  UUID NOT NULL,
    slot        VARCHAR(20) NOT NULL,
    equipped_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),

    CONSTRAINT uq_avatar_equipped UNIQUE (user_id, product_id),
    CONSTRAINT fk_equipped_owned FOREIGN KEY (user_id, product_id)
        REFERENCES user_avatar_items (user_id, product_id) ON DELETE RESTRICT,
    CONSTRAINT fk_equipped_slot FOREIGN KEY (product_id, slot)
        REFERENCES products (id, avatar_slot) ON UPDATE CASCADE ON DELETE RESTRICT
);

-- Pase AmaiCoin por temporadas. Cada una dura pass_season_months meses y tiene 10 niveles con sus
-- misiones y dos premios por nivel: el gratuito, para todos, y el del Pase comprado. Sin fechas es un
-- borrador que el ADMIN puede preparar con calma.
CREATE TABLE pass_seasons (
    id         UUID PRIMARY KEY DEFAULT fn_new_id(),
    number     INT NOT NULL UNIQUE CHECK (number > 0),
    name       VARCHAR(60) NOT NULL CHECK (trim(name) <> ''),
    starts_on  DATE,                                       -- primer día (hora local)
    ends_on    DATE,                                       -- último día, incluido
    created_by UUID REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_season_window CHECK (num_nonnulls(starts_on, ends_on) = 0 OR (num_nonnulls(starts_on, ends_on) = 2 AND ends_on > starts_on)),
    CONSTRAINT ex_season_overlap EXCLUDE USING gist (daterange(starts_on, ends_on, '[]') WITH &&) WHERE (starts_on IS NOT NULL)
);

CREATE TABLE pass_levels (
    id                UUID PRIMARY KEY DEFAULT fn_new_id(),
    season_id         UUID NOT NULL REFERENCES pass_seasons(id) ON DELETE CASCADE,
    level             INT NOT NULL CHECK (level BETWEEN 1 AND 10),
    missions_required INT NOT NULL DEFAULT 2 CHECK (missions_required BETWEEN 1 AND 5),   -- cuántas de sus misiones hay que cumplir
    CONSTRAINT uq_pass_level UNIQUE (season_id, level)
);

-- Misiones de un nivel. Solo cuenta lo que se hace mientras se está en ese nivel.
CREATE TABLE pass_missions (
    id            UUID PRIMARY KEY DEFAULT fn_new_id(),
    season_id     UUID NOT NULL,
    level         INT NOT NULL,
    title         VARCHAR(100) NOT NULL CHECK (trim(title) <> ''),        -- lo que lee el estudiante
    kind          pass_mission_enum NOT NULL,
    target        INT NOT NULL CHECK (target BETWEEN 1 AND 1000),         -- rondas, compras o unidades
    game_code     VARCHAR(30),                                            -- NULL = cualquier juego
    game_level    game_level_enum,                                        -- ese nivel de dificultad o uno mayor
    product_id    UUID REFERENCES products(id) ON DELETE RESTRICT,        -- NULL = cualquier producto del carrito
    min_order_usd NUMERIC(8, 2) CHECK (min_order_usd > 0 AND min_order_usd <> 'NaN'),   -- compra mínima en productos
    sort_order    SMALLINT NOT NULL DEFAULT 0,

    CONSTRAINT fk_mission_level FOREIGN KEY (season_id, level) REFERENCES pass_levels(season_id, level) ON DELETE CASCADE,
    CONSTRAINT chk_mission_shape CHECK (CASE kind
        WHEN 'BUY_ORDERS'   THEN min_order_usd IS NOT NULL AND num_nonnulls(game_code, game_level, product_id) = 0
        WHEN 'BUY_PRODUCTS' THEN num_nonnulls(game_code, game_level, min_order_usd) = 0
        ELSE num_nonnulls(product_id, min_order_usd) = 0 END)
);

-- Un premio por nivel y por pista: un producto o, en la gratuita, también TiendaCoin.
CREATE TABLE pass_rewards (
    id         UUID PRIMARY KEY DEFAULT fn_new_id(),
    season_id  UUID NOT NULL,
    level      INT NOT NULL,
    track      pass_track_enum NOT NULL,
    product_id UUID REFERENCES products(id) ON DELETE RESTRICT,
    quantity   INT NOT NULL DEFAULT 1 CHECK (quantity BETWEEN 1 AND 20),
    store_coin NUMERIC(10, 6) CHECK (store_coin > 0 AND store_coin <= 5),

    CONSTRAINT uq_pass_reward UNIQUE (season_id, level, track),
    CONSTRAINT fk_reward_level FOREIGN KEY (season_id, level) REFERENCES pass_levels(season_id, level) ON DELETE CASCADE,
    CONSTRAINT chk_pass_reward CHECK (num_nonnulls(product_id, store_coin) > 0),
    CONSTRAINT chk_pass_no_coin CHECK (track = 'FREE' OR store_coin IS NULL)      -- TiendaCoin no se vende, tampoco dentro del Pase
);

-- Avance de cada estudiante en una temporada. Nace con su primera misión o al comprar el Pase.
CREATE TABLE user_pass_progress (
    id               UUID PRIMARY KEY DEFAULT fn_new_id(),
    user_id          UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    season_id        UUID NOT NULL REFERENCES pass_seasons(id) ON DELETE RESTRICT,
    level            INT NOT NULL DEFAULT 0 CHECK (level BETWEEN 0 AND 10),   -- niveles completados
    premium_at       TIMESTAMPTZ,                                              -- desde cuándo tiene el Pase comprado
    premium_order_id UUID UNIQUE REFERENCES orders(id) ON DELETE RESTRICT,     -- NULL con premium_at = regalo del ADMIN
    version          BIGINT NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_user_pass UNIQUE (user_id, season_id),
    CONSTRAINT chk_pass_premium CHECK (premium_order_id IS NULL OR premium_at IS NOT NULL)
) WITH (fillfactor = 80);

CREATE TABLE user_pass_missions (
    id           UUID PRIMARY KEY DEFAULT fn_new_id(),
    user_id      UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    mission_id   UUID NOT NULL REFERENCES pass_missions(id) ON DELETE RESTRICT,
    progress     INT NOT NULL CHECK (progress > 0),
    completed_at TIMESTAMPTZ,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_user_mission UNIQUE (user_id, mission_id)
) WITH (fillfactor = 80);

-- Premios del Pase ya entregados, una sola vez cada uno.
CREATE TABLE user_pass_rewards (
    id           UUID PRIMARY KEY DEFAULT fn_new_id(),
    user_id      UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    reward_id    UUID NOT NULL REFERENCES pass_rewards(id) ON DELETE RESTRICT,
    duplicate_tc NUMERIC(10, 6) CHECK (duplicate_tc >= 0),    -- ya tenía la prenda: recibió esto a cambio
    granted_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_user_pass_reward UNIQUE (user_id, reward_id)
);

-- Códigos físicos (O2O). Entregan un bien digital o fragmentos de
-- TiendaCoin; nunca productos físicos.
CREATE TABLE physical_codes (
    id                  UUID PRIMARY KEY DEFAULT fn_new_id(),
    code                VARCHAR(30) NOT NULL UNIQUE CHECK (code ~ '^[A-Z0-9-]{4,30}$'),
    reward_product_id   UUID,
    reward_product_type product_type_enum,             -- lo llena el trigger
    reward_quantity     INT NOT NULL DEFAULT 1 CHECK (reward_quantity > 0),
    reward_store_coin   NUMERIC(18, 6) CHECK (reward_store_coin > 0 AND reward_store_coin <> 'NaN'),
    max_redemptions     INT NOT NULL DEFAULT 1 CHECK (max_redemptions > 0),
    redemptions_count   INT NOT NULL DEFAULT 0,
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    expires_at          TIMESTAMPTZ,
    created_by          UUID REFERENCES users(id) ON DELETE RESTRICT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_code_one_reward CHECK ((reward_product_id IS NULL) <> (reward_store_coin IS NULL)),
    CONSTRAINT chk_code_type_filled CHECK ((reward_product_id IS NULL) = (reward_product_type IS NULL)),
    -- Regla de segregación: un código físico NUNCA entrega productos físicos.
    CONSTRAINT chk_code_digital_only CHECK (reward_product_type IS NULL
        OR reward_product_type IN ('DIGITAL_HEART', 'DIGITAL_SPIN', 'AVATAR_ITEM', 'CHARACTER_CHANGE')),
    CONSTRAINT chk_code_avatar_qty CHECK (reward_product_type IS DISTINCT FROM 'AVATAR_ITEM' OR reward_quantity = 1),
    CONSTRAINT chk_code_redemptions CHECK (redemptions_count BETWEEN 0 AND max_redemptions),
    CONSTRAINT fk_physical_codes_product FOREIGN KEY (reward_product_id, reward_product_type)
        REFERENCES products (id, type) ON DELETE RESTRICT
);

-- El canje ignora mayúsculas, espacios y guiones: el código se compara sin ellos.
CREATE UNIQUE INDEX uq_physical_codes_plain ON physical_codes (replace(code, '-', ''));

CREATE TABLE code_redemptions (
    id          UUID PRIMARY KEY DEFAULT fn_new_id(),
    code_id     UUID NOT NULL REFERENCES physical_codes(id) ON DELETE RESTRICT,
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    redeemed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_code_redemption UNIQUE (code_id, user_id)
);

-- Ruleta: premios con peso. Un producto (físico, corazones, giros o prenda) o
-- "sigue participando" (product_id NULL). La ruleta NO entrega TiendaCoin ni nada
-- canjeable por dinero: es un juego promocional gratuito.
CREATE TABLE roulette_prizes (
    id                UUID PRIMARY KEY DEFAULT fn_new_id(),
    label             VARCHAR(100) NOT NULL,
    tier              VARCHAR(30),
    product_id        UUID REFERENCES products(id) ON DELETE RESTRICT,
    quantity          INT NOT NULL DEFAULT 1 CHECK (quantity > 0),
    weight            NUMERIC(8, 3) NOT NULL CHECK (weight > 0 AND weight <> 'NaN'),
    is_active         BOOLEAN NOT NULL DEFAULT TRUE,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE FUNCTION fn_roulette_prizes_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM products WHERE id = NEW.product_id AND (type = 'PASS' OR pass_only)) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007',
            MESSAGE = 'La ruleta no sortea el Pase ni sus premios exclusivos: solo productos, corazones, giros o prendas';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_roulette_prizes_guard
    BEFORE INSERT OR UPDATE ON roulette_prizes
    FOR EACH ROW EXECUTE FUNCTION fn_roulette_prizes_guard();

-- Todos los giros, gratis y extra, con su resultado. El índice parcial permite un
-- solo giro gratis por usuario y día local (elimina la carrera de doble giro).
CREATE TABLE roulette_spins (
    id          UUID PRIMARY KEY DEFAULT fn_new_id(),
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    spin_date   DATE NOT NULL,
    is_free     BOOLEAN NOT NULL,
    prize_id    UUID NOT NULL REFERENCES roulette_prizes(id) ON DELETE RESTRICT,
    prize_label VARCHAR(100) NOT NULL,          -- copia: el premio puede cambiar después
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_roulette_free_spin ON roulette_spins (user_id, spin_date) WHERE is_free;

-- Juegos: cada fila es un videojuego de la PWA. La PWA lo reconoce por su código; el ADMIN lo
-- enciende, lo apaga y lo calibra. Nace apagado: un juego sin pantalla publicada sería una puerta
-- para enviar resultados sin jugar.
CREATE TABLE games (
    code                      VARCHAR(30) PRIMARY KEY CHECK (code ~ '^[a-z0-9_]{2,30}$'),
    name                      VARCHAR(60) NOT NULL CHECK (trim(name) <> ''),
    description               VARCHAR(250),
    image_url                 TEXT CHECK (image_url ~ '^https://[^[:space:]]+$'),
    sort_order                SMALLINT NOT NULL DEFAULT 0,
    is_active                 BOOLEAN NOT NULL DEFAULT FALSE,
    daily_hearts              INT NOT NULL DEFAULT 3 CHECK (daily_hearts BETWEEN 0 AND 20),  -- corazones gratis cada día: a medianoche vuelve a tenerlos
    max_sessions_per_day      INT CHECK (max_sessions_per_day BETWEEN 1 AND 100),   -- NULL = solo el tope común
    -- Ranking semanal del juego: gana el mejor puntaje. 0 puestos = sin ranking
    ranking_top_n             INT NOT NULL DEFAULT 3 CHECK (ranking_top_n BETWEEN 0 AND 50),
    ranking_reward_product_id UUID REFERENCES products(id) ON DELETE RESTRICT,
    ranking_reward_quantity   INT NOT NULL DEFAULT 1 CHECK (ranking_reward_quantity BETWEEN 1 AND 10),
    ranking_reward_tc         NUMERIC(10, 6) NOT NULL DEFAULT 0 CHECK (ranking_reward_tc BETWEEN 0 AND 10),
    version                   BIGINT NOT NULL DEFAULT 0,             -- @Version
    created_at                TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at                TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE products      ADD CONSTRAINT fk_products_game FOREIGN KEY (game_code) REFERENCES games(code) ON DELETE RESTRICT;
ALTER TABLE wallet_ledger ADD CONSTRAINT fk_wallet_game   FOREIGN KEY (game_code) REFERENCES games(code) ON DELETE RESTRICT;
ALTER TABLE pass_missions ADD CONSTRAINT fk_mission_game FOREIGN KEY (game_code) REFERENCES games(code) ON DELETE RESTRICT;

-- Los tres niveles de cada juego. Se crean solos con el juego, sin premio, y el ADMIN los calibra.
-- Gana quien llega al final de la ronda con corazones y con el puntaje pedido.
CREATE TABLE game_levels (
    id                   UUID PRIMARY KEY DEFAULT fn_new_id(),
    game_code            VARCHAR(30) NOT NULL REFERENCES games(code) ON DELETE RESTRICT,
    level                game_level_enum NOT NULL,
    round_seconds        INT NOT NULL CHECK (round_seconds BETWEEN 10 AND 900),        -- lo que dura la ronda
    round_hearts         INT NOT NULL CHECK (round_hearts BETWEEN 1 AND 10),            -- con cuántos corazones se juega la ronda
    min_seconds          INT NOT NULL DEFAULT 10 CHECK (min_seconds BETWEEN 1 AND 900),    -- nadie gana antes
    goal_score           INT NOT NULL DEFAULT 0 CHECK (goal_score >= 0),               -- puntaje para ganar (0 = basta aguantar)
    -- Puntaje creíble: por encima, la partida queda marcada, sin premio y fuera del ranking
    max_score            INT NOT NULL DEFAULT 100000 CHECK (max_score BETWEEN 1 AND 100000000),
    max_score_per_second INT NOT NULL DEFAULT 1000 CHECK (max_score_per_second BETWEEN 1 AND 100000),
    reward_tc            NUMERIC(10, 6) NOT NULL DEFAULT 0 CHECK (reward_tc BETWEEN 0 AND 5),   -- por victoria
    wins_to_level_up     INT NOT NULL DEFAULT 10 CHECK (wins_to_level_up BETWEEN 1 AND 100),    -- seguidas
    -- Premio extra al completar esas victorias seguidas (también en el nivel más alto, cada vez)
    bonus_product_id     UUID REFERENCES products(id) ON DELETE RESTRICT,
    bonus_quantity       INT NOT NULL DEFAULT 1 CHECK (bonus_quantity BETWEEN 1 AND 10),
    bonus_max_per_week   INT NOT NULL DEFAULT 1 CHECK (bonus_max_per_week BETWEEN 1 AND 50),    -- por estudiante; la semana empieza el domingo
    difficulty           JSONB NOT NULL DEFAULT '{}',                 -- lo que lee la PWA: obstáculos por minuto, velocidad...
    version              BIGINT NOT NULL DEFAULT 0,                   -- @Version
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_game_level UNIQUE (game_code, level),
    CONSTRAINT chk_level_time CHECK (min_seconds <= round_seconds),
    CONSTRAINT chk_level_goal CHECK (goal_score <= max_score AND goal_score <= round_seconds::bigint * max_score_per_second),
    CONSTRAINT chk_level_difficulty CHECK (jsonb_typeof(difficulty) = 'object' AND octet_length(difficulty::text) <= 2000)
);

CREATE FUNCTION fn_games_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'UPDATE' AND NEW.code <> OLD.code THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'El código de un juego no cambia: la PWA y sus partidas lo usan';
    END IF;
    -- Un premio mal configurado impediría cerrar el ranking.
    IF NEW.ranking_reward_product_id IS NOT NULL
       AND EXISTS (SELECT 1 FROM products WHERE id = NEW.ranking_reward_product_id AND (type IN ('PASS', 'DIGITAL_SPIN') OR pass_only)) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'El premio del ranking puede ser cualquier producto menos los giros, el Pase y sus premios exclusivos';
    END IF;
    IF NEW.ranking_top_n = 0 AND (NEW.ranking_reward_product_id IS NOT NULL OR NEW.ranking_reward_tc > 0) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'Un juego sin ranking no puede tener premio de ranking';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_10_games_guard
    BEFORE INSERT OR UPDATE ON games
    FOR EACH ROW EXECUTE FUNCTION fn_games_guard();
CREATE TRIGGER trg_games_no_delete
    BEFORE DELETE ON games
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();
CREATE TRIGGER trg_90_games_touch
    BEFORE UPDATE ON games
    FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();

CREATE FUNCTION fn_games_create_levels() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    INSERT INTO game_levels (game_code, level, round_seconds, round_hearts)
    VALUES (NEW.code, 'EASY', 60, 3), (NEW.code, 'MEDIUM', 90, 3), (NEW.code, 'HARD', 120, 2);
    RETURN NULL;
END $$;

CREATE TRIGGER trg_games_create_levels
    AFTER INSERT ON games
    FOR EACH ROW EXECUTE FUNCTION fn_games_create_levels();

CREATE FUNCTION fn_game_levels_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE v_cap numeric := fn_setting_numeric('game_daily_coin_cap');
BEGIN
    IF TG_OP = 'UPDATE' AND (NEW.game_code, NEW.level) IS DISTINCT FROM (OLD.game_code, OLD.level) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Un nivel no cambia de juego ni de dificultad';
    END IF;
    IF NEW.reward_tc > v_cap THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016',
            MESSAGE = format('Una victoria no puede pagar más que el tope diario (%s)', trim_scale(v_cap));
    END IF;
    -- Un giro como premio haría que comprar corazones fuera comprar suerte.
    IF NEW.bonus_product_id IS NOT NULL
       AND EXISTS (SELECT 1 FROM products WHERE id = NEW.bonus_product_id AND (type IN ('PASS', 'DIGITAL_SPIN') OR pass_only)) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'El premio extra puede ser cualquier producto menos los giros, el Pase y sus premios exclusivos';
    END IF;
    RETURN NEW;
END $$;

-- Se comprueba al confirmar: el ADMIN puede guardar los tres niveles juntos en cualquier orden.
CREATE FUNCTION fn_game_levels_check_rewards() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM game_levels a JOIN game_levels b ON b.game_code = a.game_code AND b.level > a.level
                WHERE a.game_code = NEW.game_code AND b.reward_tc < a.reward_tc) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'Un nivel más difícil no puede pagar menos que uno más fácil';
    END IF;
    RETURN NULL;
END $$;

CREATE TRIGGER trg_10_game_levels_guard
    BEFORE INSERT OR UPDATE ON game_levels
    FOR EACH ROW EXECUTE FUNCTION fn_game_levels_guard();
CREATE CONSTRAINT TRIGGER trg_game_levels_rewards
    AFTER UPDATE OF reward_tc ON game_levels
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION fn_game_levels_check_rewards();
CREATE TRIGGER trg_game_levels_no_delete
    BEFORE DELETE ON game_levels
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();
CREATE TRIGGER trg_90_game_levels_touch
    BEFORE UPDATE ON game_levels
    FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();

-- Avance de cada estudiante en cada juego. Nace con su primera partida o con sus primeros corazones extra.
--   · Cada día a las 00:00 vuelve a tener los corazones gratis del juego (games.daily_hearts) y cada
--     domingo a las 00:00 vuelve al nivel fácil. No hace falta ninguna tarea: lo usado hoy vale solo si
--     hearts_day es hoy, y lo semanal, solo si week_start es la semana en curso.
--   · hearts son los corazones extra (comprados o ganados): no vencen y se gastan después de los gratis.
--   · Los puntajes son una caché de game_sessions: el ranking en vivo sale de aquí.
CREATE TABLE user_game_progress (
    id             UUID PRIMARY KEY DEFAULT fn_new_id(),
    user_id        UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    game_code      VARCHAR(30) NOT NULL REFERENCES games(code) ON DELETE RESTRICT,
    hearts         INT NOT NULL DEFAULT 0 CHECK (hearts >= 0),          -- extra: caché de wallet_ledger
    hearts_day     DATE CHECK (hearts_day IS NOT NULL OR hearts_used = 0),   -- día al que pertenece hearts_used
    hearts_used    INT NOT NULL DEFAULT 0 CHECK (hearts_used >= 0),     -- gratis gastados o en juego ese día
    week_start     DATE NOT NULL CHECK (extract(dow FROM week_start) = 0),   -- domingo
    unlocked_level game_level_enum NOT NULL DEFAULT 'EASY',             -- el más alto que abrió esa semana
    win_streak     INT NOT NULL DEFAULT 0 CHECK (win_streak >= 0),      -- victorias seguidas en ese nivel
    week_score     INT NOT NULL DEFAULT 0 CHECK (week_score >= 0),      -- mejor puntaje de esa semana (0 = ninguno)
    week_level     game_level_enum,
    week_score_at  TIMESTAMPTZ,
    best_score     INT NOT NULL DEFAULT 0 CHECK (best_score >= 0),      -- su récord
    best_level     game_level_enum,
    best_score_at  TIMESTAMPTZ,
    version        BIGINT NOT NULL DEFAULT 0,                           -- @Version
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_user_game UNIQUE (user_id, game_code),
    CONSTRAINT chk_progress_scores CHECK ((week_score > 0) = (num_nonnulls(week_level, week_score_at) = 2)
                                      AND (best_score > 0) = (num_nonnulls(best_level, best_score_at) = 2))
) WITH (fillfactor = 80);

-- Corazones gratis que le quedan ese día: si lo gastado es de otro día, los tiene todos.
CREATE FUNCTION fn_free_hearts(p user_game_progress, p_daily int, p_day date) RETURNS int
LANGUAGE sql IMMUTABLE RETURN GREATEST(p_daily - CASE WHEN p.hearts_day = p_day THEN p.hearts_used ELSE 0 END, 0);

-- Nivel que un avance permite jugar en una semana, y su racha: si es de otra semana, fácil y desde cero.
CREATE FUNCTION fn_week_level(p user_game_progress, p_week date) RETURNS game_level_enum
LANGUAGE sql IMMUTABLE RETURN CASE WHEN p.week_start = p_week THEN p.unlocked_level ELSE 'EASY'::game_level_enum END;
CREATE FUNCTION fn_week_streak(p user_game_progress, p_week date) RETURNS int
LANGUAGE sql IMMUTABLE RETURN CASE WHEN p.week_start = p_week THEN p.win_streak ELSE 0 END;

-- Partidas (rondas): se juegan con los corazones del nivel, o con los que queden. Se descuentan al
-- empezar y vuelven todos si no los perdió todos en la ronda, aunque haya perdido alguno. Las reglas se
-- copian del nivel al empezar, igual que el precio en una línea de pedido.
CREATE TABLE game_sessions (
    id                   UUID PRIMARY KEY DEFAULT fn_new_id(),
    user_id              UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    game_code            VARCHAR(30) NOT NULL,
    level                game_level_enum NOT NULL,
    status               game_session_status_enum NOT NULL DEFAULT 'STARTED',
    round_hearts         INT NOT NULL CHECK (round_hearts BETWEEN 1 AND 10),   -- corazones con los que juega la ronda
    free_hearts          INT NOT NULL CHECK (free_hearts BETWEEN 0 AND round_hearts),   -- de esos, los gratis de ese día
    started_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at           TIMESTAMPTZ NOT NULL,              -- inicio + ronda + game_grace_seconds
    round_seconds        INT NOT NULL,                      -- copia de las reglas (las llena fn_game_start)
    min_seconds          INT NOT NULL,
    goal_score           INT NOT NULL,
    max_score            INT NOT NULL,
    max_score_per_second INT NOT NULL,
    reward_tc            NUMERIC(10, 6) NOT NULL,
    wins_to_level_up     INT NOT NULL,
    offer_product_id     UUID REFERENCES products(id) ON DELETE RESTRICT,   -- premio extra que ofrecía el nivel
    offer_quantity       INT NOT NULL,
    offer_max_per_week   INT NOT NULL,
    finished_at          TIMESTAMPTZ,
    won                  BOOLEAN,                           -- terminó la ronda con corazones y con el puntaje pedido
    hearts_left          INT CHECK (hearts_left BETWEEN 0 AND round_hearts),   -- con cuántos terminó; 0 = los perdió todos
    score                INT CHECK (score >= 0),
    reward_store_coin    NUMERIC(18, 6) CHECK (reward_store_coin >= 0),
    unlocked_level       game_level_enum,                   -- nivel que abrió con esta victoria
    bonus_product_id     UUID REFERENCES products(id) ON DELETE RESTRICT,   -- premio extra que ganó
    flagged              BOOLEAN NOT NULL DEFAULT FALSE,    -- puntaje imposible: sin premio ni ranking, para revisión
    details              JSONB,                             -- lo propio de cada juego: líneas, pares, movimientos...
    voided_by            UUID REFERENCES users(id) ON DELETE RESTRICT,
    voided_at            TIMESTAMPTZ,                       -- un ADMIN la sacó del ranking
    void_note            VARCHAR(200),

    CONSTRAINT fk_session_level FOREIGN KEY (game_code, level) REFERENCES game_levels(game_code, level) ON DELETE RESTRICT,
    CONSTRAINT chk_game_window CHECK (expires_at > started_at),
    CONSTRAINT chk_game_finished CHECK ((status = 'FINISHED')
        = (finished_at IS NOT NULL AND won IS NOT NULL AND score IS NOT NULL AND hearts_left IS NOT NULL AND reward_store_coin IS NOT NULL)),
    CONSTRAINT chk_game_won CHECK (won IS NOT TRUE OR hearts_left > 0),
    CONSTRAINT chk_game_prize CHECK (won IS TRUE
        OR (COALESCE(reward_store_coin, 0) = 0 AND unlocked_level IS NULL AND bonus_product_id IS NULL)),
    CONSTRAINT chk_game_flagged CHECK (NOT (flagged AND won IS TRUE)),
    CONSTRAINT chk_game_details CHECK (details IS NULL
        OR (status = 'FINISHED' AND jsonb_typeof(details) = 'object' AND octet_length(details::text) <= 2000)),
    CONSTRAINT chk_game_voided CHECK (num_nonnulls(voided_by, voided_at, void_note) = 0
        OR (num_nonnulls(voided_by, voided_at, void_note) = 3 AND status = 'FINISHED'))
);
CREATE UNIQUE INDEX uq_game_one_active ON game_sessions (user_id) WHERE status = 'STARTED';


CREATE TABLE avatar_votes (
    id             UUID PRIMARY KEY DEFAULT fn_new_id(),
    voter_id       UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    target_user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    period_month   DATE NOT NULL,     -- primer día del mes; lo llena el trigger
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_no_self_vote CHECK (voter_id <> target_user_id),
    CONSTRAINT chk_vote_month CHECK (extract(day FROM period_month) = 1),
    CONSTRAINT uq_vote_target_month UNIQUE (voter_id, target_user_id, period_month)
);

-- Un cierre por periodo (y por juego): la restricción única los hace idempotentes y serializados.
CREATE TABLE ranking_closures (
    id           UUID PRIMARY KEY DEFAULT fn_new_id(),
    kind         ranking_kind_enum NOT NULL,
    period_start DATE NOT NULL,                  -- lunes (puntos), domingo (juegos) o primer día del mes
    game_code    VARCHAR(30) REFERENCES games(code) ON DELETE RESTRICT,   -- solo en WEEKLY_GAME
    closed_by    UUID REFERENCES users(id) ON DELETE RESTRICT,   -- NULL = tarea programada
    closed_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ranking_closure UNIQUE NULLS NOT DISTINCT (kind, period_start, game_code),
    CONSTRAINT chk_ranking_game CHECK ((kind = 'WEEKLY_GAME') = (game_code IS NOT NULL)),
    CONSTRAINT chk_ranking_period CHECK (
        (kind = 'WEEKLY_POINTS' AND extract(isodow FROM period_start) = 1)
     OR (kind = 'WEEKLY_GAME' AND extract(isodow FROM period_start) = 7)
     OR (kind = 'MONTHLY_AVATAR' AND extract(day FROM period_start) = 1))
);

-- Podio de cada cierre (semanal por puntos, mensual por votos o semanal de un juego).
CREATE TABLE ranking_results (
    id                UUID PRIMARY KEY DEFAULT fn_new_id(),
    closure_id        UUID NOT NULL REFERENCES ranking_closures(id) ON DELETE RESTRICT,
    user_id           UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    rank_position     INT NOT NULL CHECK (rank_position > 0),
    score             INT NOT NULL CHECK (score >= 0),            -- puntos, votos o puntaje
    reward_product_id UUID REFERENCES products(id) ON DELETE RESTRICT,
    reward_quantity   INT CHECK (reward_quantity > 0),
    reward_store_coin NUMERIC(18, 6) CHECK (reward_store_coin > 0),
    CONSTRAINT uq_ranking_result_user UNIQUE (closure_id, user_id),
    CONSTRAINT uq_ranking_result_position UNIQUE (closure_id, rank_position)
);


-- 7.2 TiendaCoin ---------------------------------------------------------------

-- Libro de TiendaCoin (6 decimales: se gana en fragmentos).
CREATE TABLE coin_ledger (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    amount          NUMERIC(18, 6) NOT NULL CHECK (amount <> 0 AND amount <> 'NaN'),
    reason          coin_reason_enum NOT NULL,
    order_id        UUID REFERENCES orders(id) ON DELETE RESTRICT,
    game_session_id UUID REFERENCES game_sessions(id) ON DELETE RESTRICT,
    idempotency_key VARCHAR(160) NOT NULL UNIQUE,
    note            VARCHAR(200),
    created_by      UUID REFERENCES users(id) ON DELETE RESTRICT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_coin_sign CHECK (
        reason = 'ADMIN_ADJUSTMENT'
     OR (reason IN ('ORDER_PAYMENT', 'CHARACTER_CHANGE', 'EXPIRED')) = (amount < 0)),
    -- Cada movimiento apunta a la operación que lo explica.
    CONSTRAINT chk_coin_links CHECK (
        (reason IN ('PURCHASE_CASHBACK', 'PASS_BONUS', 'REFERRAL_BONUS',
                    'ORDER_PAYMENT', 'ORDER_PAYMENT_REFUND')) = (order_id IS NOT NULL)
    AND (reason = 'GAME_REWARD') = (game_session_id IS NOT NULL))
);


-- ============================================================================
-- 8. LEDGERS: STOCK, BILLETERA DE JUEGO Y MONEDAS
-- ============================================================================

-- 8.1 Stock: aplicar movimiento con bloqueo de fila (sin carreras).
CREATE FUNCTION fn_inventory_movements_apply() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    PERFORM set_config('app.inventory_sync', 'on', true);
    IF NEW.delta > 0 THEN
        INSERT INTO cart_inventory (cart_id, product_id, stock)
        VALUES (NEW.cart_id, NEW.product_id, NEW.delta)
        ON CONFLICT (cart_id, product_id) DO UPDATE SET stock = cart_inventory.stock + EXCLUDED.stock;
    ELSE
        UPDATE cart_inventory
           SET stock = stock + NEW.delta
         WHERE cart_id = NEW.cart_id AND product_id = NEW.product_id
           AND stock + NEW.delta >= 0;
        IF NOT FOUND THEN
            RAISE EXCEPTION USING ERRCODE = 'AP008',
                MESSAGE = format('Stock insuficiente de "%s" en el carrito',
                                 (SELECT name FROM products WHERE id = NEW.product_id));
        END IF;
    END IF;
    PERFORM set_config('app.inventory_sync', 'off', true);
    RETURN NULL;
END $$;

CREATE TRIGGER trg_inventory_movements_apply
    AFTER INSERT ON inventory_movements
    FOR EACH ROW EXECUTE FUNCTION fn_inventory_movements_apply();
CREATE TRIGGER trg_inventory_movements_immutable
    BEFORE UPDATE OR DELETE ON inventory_movements
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();

-- El stock solo cambia si el UPDATE lo hace el trigger del ledger
-- (pg_trigger_depth() > 1): un SET de sesión ya no basta para saltarse la guarda.
CREATE FUNCTION fn_cart_inventory_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NOT (pg_trigger_depth() > 1 AND current_setting('app.inventory_sync', true) = 'on')
       AND ((TG_OP = 'INSERT' AND NEW.stock <> 0) OR (TG_OP = 'UPDATE' AND NEW.stock <> OLD.stock)) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002',
            MESSAGE = 'El stock solo cambia con movimientos: usa fn_inventory_adjust()';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_10_cart_inventory_guard
    BEFORE INSERT OR UPDATE ON cart_inventory
    FOR EACH ROW EXECUTE FUNCTION fn_cart_inventory_guard();
CREATE TRIGGER trg_90_cart_inventory_touch
    BEFORE UPDATE ON cart_inventory
    FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();

-- API de inventario: reponer, ajustar o registrar mermas. Solo ADMIN, siempre con
-- una nota que explique el movimiento.
CREATE FUNCTION fn_inventory_adjust(
    p_cart_id uuid, p_product_id uuid, p_delta int, p_reason inventory_reason_enum, p_note text,
    p_request_key text DEFAULT NULL
) RETURNS int
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_stock int; v_actor uuid := fn_assert_actor_role('ADMIN');
BEGIN
    IF p_reason IN ('ORDER_RESERVED', 'ORDER_RELEASED', 'DIRECT_SALE', 'DIRECT_SALE_VOID') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Los movimientos de pedidos y de ventas los genera el sistema';
    END IF;
    IF p_reason IS NULL OR COALESCE(p_delta, 0) = 0 OR (p_reason = 'RESTOCK' AND p_delta < 0) OR (p_reason = 'SHRINKAGE' AND p_delta > 0) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Una reposición suma y una merma resta: revisa el motivo y la cantidad, que no puede ser 0';
    END IF;
    IF NULLIF(trim(p_note), '') IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Escribe una nota que explique el movimiento';
    END IF;
    INSERT INTO inventory_movements (cart_id, product_id, delta, reason, request_key, note, created_by)
    VALUES (p_cart_id, p_product_id, p_delta, p_reason, CASE WHEN p_request_key IS NOT NULL THEN fn_admin_key('STOCK', p_request_key) END,
            trim(p_note), v_actor)
    ON CONFLICT (request_key) DO NOTHING;
    SELECT stock INTO v_stock FROM cart_inventory WHERE cart_id = p_cart_id AND product_id = p_product_id;
    RETURN v_stock;
END $$;

-- 8.2 Billetera de juego: giros y cambios de personaje en user_game_stats; los corazones extra, en el
--     avance de su juego; los puntos, solo en el ledger.
CREATE FUNCTION fn_wallet_ledger_apply() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.currency = 'POINTS' THEN
        RETURN NULL;
    END IF;
    PERFORM set_config('app.wallet_sync', 'on', true);
    IF NEW.currency = 'HEARTS' THEN
        PERFORM 1 FROM user_game_stats WHERE user_id = NEW.user_id FOR UPDATE;     -- la cuenta antes que el avance (8.6)
        UPDATE user_game_progress SET hearts = hearts + NEW.delta
         WHERE user_id = NEW.user_id AND game_code = NEW.game_code AND hearts + NEW.delta >= 0;
        IF NOT FOUND AND NEW.delta > 0 THEN                                        -- sus primeros corazones en ese juego
            INSERT INTO user_game_progress (user_id, game_code, week_start, hearts)
            VALUES (NEW.user_id, NEW.game_code, fn_game_week_start(fn_local_today()), NEW.delta);
        END IF;
    ELSIF NEW.currency = 'SPINS' THEN
        UPDATE user_game_stats SET spins_count = spins_count + NEW.delta
         WHERE user_id = NEW.user_id AND spins_count + NEW.delta >= 0;
    ELSE
        UPDATE user_game_stats SET character_credits = character_credits + NEW.delta
         WHERE user_id = NEW.user_id AND character_credits + NEW.delta >= 0;
    END IF;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP006',
            MESSAGE = format('Saldo insuficiente de %s', CASE NEW.currency WHEN 'HEARTS' THEN 'corazones' WHEN 'SPINS' THEN 'giros' ELSE 'cambios de personaje' END);
    END IF;
    PERFORM set_config('app.wallet_sync', 'off', true);
    RETURN NULL;
END $$;

CREATE TRIGGER trg_wallet_ledger_apply
    AFTER INSERT ON wallet_ledger
    FOR EACH ROW EXECUTE FUNCTION fn_wallet_ledger_apply();
CREATE TRIGGER trg_wallet_ledger_immutable
    BEFORE UPDATE OR DELETE ON wallet_ledger
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();

CREATE FUNCTION fn_user_game_stats_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NOT (pg_trigger_depth() > 1 AND current_setting('app.wallet_sync', true) = 'on')
       AND (NEW.spins_count, NEW.character_credits) IS DISTINCT FROM (OLD.spins_count, OLD.character_credits) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002',
            MESSAGE = 'Corazones, giros y cambios de personaje solo cambian con movimientos del ledger (fn_admin_wallet_adjust)';
    END IF;
    -- La racha y el último giro gratis solo los cambia la ruleta.
    IF NOT fn_is_privileged()
       AND (NEW.daily_streak <> OLD.daily_streak OR NEW.best_streak <> OLD.best_streak
            OR NEW.last_free_spin_date IS DISTINCT FROM OLD.last_free_spin_date) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'La racha solo cambia al girar la ruleta';
    END IF;
    IF NOT fn_is_privileged()
       AND (NEW.base_character_id IS DISTINCT FROM OLD.base_character_id OR NEW.character_changes <> OLD.character_changes) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'El personaje se cambia con fn_change_character';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_10_user_game_stats_guard
    BEFORE UPDATE ON user_game_stats
    FOR EACH ROW EXECUTE FUNCTION fn_user_game_stats_guard();
CREATE TRIGGER trg_90_user_game_stats_touch
    BEFORE UPDATE ON user_game_stats
    FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();

-- Los corazones de un juego, igual: solo por el ledger. El nivel y la racha, solo al jugar.
CREATE FUNCTION fn_user_game_progress_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF pg_trigger_depth() > 1 AND current_setting('app.wallet_sync', true) = 'on' THEN
        RETURN NEW;
    END IF;
    IF NEW.hearts <> (CASE WHEN TG_OP = 'UPDATE' THEN OLD.hearts ELSE 0 END) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Los corazones extra solo cambian con movimientos del ledger (fn_admin_wallet_adjust)';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_10_user_game_progress_guard
    BEFORE INSERT OR UPDATE ON user_game_progress
    FOR EACH ROW EXECUTE FUNCTION fn_user_game_progress_guard();
CREATE TRIGGER trg_90_user_game_progress_touch
    BEFORE UPDATE ON user_game_progress
    FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();

-- Movimiento idempotente: si la clave ya existe, no hace nada y devuelve FALSE.
-- INTERNA: el ajuste manual es fn_admin_wallet_adjust.
CREATE FUNCTION fn_wallet_apply(
    p_user_id uuid, p_currency wallet_currency_enum, p_delta int, p_reason ledger_reason_enum,
    p_idempotency_key text DEFAULT NULL, p_order_id uuid DEFAULT NULL, p_note text DEFAULT NULL, p_game_code text DEFAULT NULL
) RETURNS boolean
LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO wallet_ledger (user_id, currency, delta, reason, order_id, game_code, idempotency_key, note, created_by)
    VALUES (p_user_id, p_currency, p_delta, p_reason, p_order_id, p_game_code, p_idempotency_key, p_note, fn_app_user_id())
    ON CONFLICT (idempotency_key) DO NOTHING;
    RETURN FOUND;
END $$;

-- Suma corazones extra en un juego o, sin juego, esa cantidad en cada juego encendido (si no hay ninguno,
-- en todos: el regalo no se pierde). FALSE si ya se habían dado. INTERNA.
CREATE FUNCTION fn_give_hearts(p_user_id uuid, p_game_code text, p_quantity int, p_reason ledger_reason_enum, p_key text,
                               p_order_id uuid DEFAULT NULL) RETURNS boolean
LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO wallet_ledger (user_id, currency, delta, reason, order_id, game_code, idempotency_key, created_by)
    SELECT p_user_id, 'HEARTS', p_quantity, p_reason, p_order_id, g.code, p_key || ':' || g.code, fn_app_user_id()
      FROM games g
     WHERE g.code = p_game_code
        OR (p_game_code IS NULL AND (g.is_active OR NOT EXISTS (SELECT 1 FROM games WHERE is_active)))
     ORDER BY g.code                                      -- siempre en el mismo orden
    ON CONFLICT (idempotency_key) DO NOTHING;
    RETURN FOUND;
END $$;

-- Saldo de la billetera que sube con cada producto digital.
CREATE FUNCTION fn_digital_currency(p_type product_type_enum) RETURNS wallet_currency_enum
LANGUAGE sql IMMUTABLE
RETURN CASE p_type WHEN 'DIGITAL_HEART' THEN 'HEARTS'::wallet_currency_enum WHEN 'DIGITAL_SPIN' THEN 'SPINS'::wallet_currency_enum
                   WHEN 'CHARACTER_CHANGE' THEN 'CHARACTER_CHANGES'::wallet_currency_enum END;


-- 8.3 TiendaCoin.
CREATE FUNCTION fn_coin_name() RETURNS text
LANGUAGE sql STABLE RETURN fn_setting_text('store_coin_name');

-- Dólares -> TiendaCoin (1 TC = store_coin_usd_value USD).
CREATE FUNCTION fn_usd_to_store_coin(p_usd numeric) RETURNS numeric
LANGUAGE sql STABLE RETURN round(p_usd / fn_setting_numeric('store_coin_usd_value'), 6);

CREATE FUNCTION fn_coin_ledger_apply() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    PERFORM set_config('app.coin_sync', 'on', true);
    UPDATE coin_balances SET balance = balance + NEW.amount
     WHERE user_id = NEW.user_id AND balance + NEW.amount >= 0;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP006', MESSAGE = format('Saldo insuficiente de %s', fn_coin_name());
    END IF;
    PERFORM set_config('app.coin_sync', 'off', true);
    RETURN NULL;
END $$;

CREATE TRIGGER trg_coin_ledger_apply
    AFTER INSERT ON coin_ledger
    FOR EACH ROW EXECUTE FUNCTION fn_coin_ledger_apply();
CREATE TRIGGER trg_coin_ledger_immutable
    BEFORE UPDATE OR DELETE ON coin_ledger
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();

-- PIN de la billetera (RF-MON-08.2, RF-AUT-05.7). Cuenta lo gastado en 24 horas, desde que venció la última confirmación del PIN: si
-- mirara cada pago por separado, bastaría con partirlo en varios. Mientras la confirmación de otra sesión sigue vigente, en
-- esta cuentan las 24 horas completas. Un pedido anulado no cuenta, porque sus monedas volvieron.
CREATE FUNCTION fn_coin_ledger_pin_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE c user_credentials%ROWTYPE; v_spent numeric;
BEGIN
    SELECT * INTO c FROM user_credentials WHERE user_id = NEW.user_id;
    IF fn_step_up_active(c) THEN
        RETURN NEW;                                      -- acaba de confirmarlo
    END IF;
    SELECT COALESCE(-SUM(l.amount), 0) INTO v_spent FROM coin_ledger l
     WHERE l.user_id = NEW.user_id AND l.reason IN ('ORDER_PAYMENT', 'CHARACTER_CHANGE')
       AND l.created_at > GREATEST(now() - interval '24 hours', CASE WHEN c.step_up_until <= now() THEN c.step_up_until ELSE '-infinity' END)
       AND NOT EXISTS (SELECT 1 FROM coin_ledger r WHERE r.order_id = l.order_id AND r.reason = 'ORDER_PAYMENT_REFUND');
    IF v_spent - NEW.amount > fn_setting_numeric('wallet_pin_threshold_tc') THEN
        PERFORM fn_assert_step_up(NEW.user_id);
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_05_coin_ledger_pin_guard
    BEFORE INSERT ON coin_ledger
    FOR EACH ROW WHEN (NEW.reason IN ('ORDER_PAYMENT', 'CHARACTER_CHANGE'))
    EXECUTE FUNCTION fn_coin_ledger_pin_guard();

CREATE FUNCTION fn_coin_balances_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF pg_trigger_depth() > 1 AND current_setting('app.coin_sync', true) = 'on' THEN
        RETURN NEW;
    END IF;
    IF (TG_OP = 'INSERT' AND NEW.balance <> 0)
       OR (TG_OP = 'UPDATE' AND NEW.balance <> OLD.balance) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002',
            MESSAGE = 'El saldo de monedas solo cambia con movimientos de coin_ledger';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_10_coin_balances_guard
    BEFORE INSERT OR UPDATE ON coin_balances
    FOR EACH ROW EXECUTE FUNCTION fn_coin_balances_guard();
CREATE TRIGGER trg_90_coin_balances_touch
    BEFORE UPDATE ON coin_balances
    FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();

-- Movimiento de monedas idempotente. INTERNA: la aplicación no puede
-- ejecutarla (sección 19); solo la usan las funciones de la API y los triggers.
CREATE FUNCTION fn_coin_post(
    p_user_id uuid, p_amount numeric, p_reason coin_reason_enum, p_key text,
    p_order_id uuid DEFAULT NULL, p_game_session_id uuid DEFAULT NULL, p_note text DEFAULT NULL
) RETURNS boolean
LANGUAGE plpgsql AS $$
BEGIN
    IF p_amount IS NULL OR trunc(p_amount, 6) = 0 THEN
        RETURN FALSE;
    END IF;
    INSERT INTO coin_ledger (user_id, amount, reason, order_id, game_session_id, idempotency_key, note, created_by)
    VALUES (p_user_id, trunc(p_amount, 6), p_reason, p_order_id, p_game_session_id, p_key, p_note, fn_app_user_id())
    ON CONFLICT (idempotency_key) DO NOTHING;
    RETURN FOUND;
END $$;

-- TC ganado hoy (hora local) en todos los juegos, la única mecánica con tope
-- diario (la ruleta no entrega TiendaCoin).
-- Con los permisos de quien llama: desde el backend solo cuenta
-- las filas que el actor ve por RLS; dentro de las funciones de la API, todo.
CREATE FUNCTION fn_game_coin_earned_today(p_user_id uuid) RETURNS numeric
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (
    SELECT COALESCE(SUM(amount), 0) FROM coin_ledger
     WHERE user_id = p_user_id AND reason = 'GAME_REWARD'
       AND created_at >= fn_local_midnight(fn_local_today()));
END $$;

-- Lo que ese estudiante puede ganar todavía jugando, sin pasar del día (game_daily_coin_cap) ni de lo que compra: en
-- game_coin_spend_days días, los juegos le devuelven hasta game_coin_spend_pct % de lo que retiró pagado con dinero, sin el Pase, igual
-- que los fragmentos (RF-GAM-06.13, RN-77). Sin compras en ese plazo juega y compite, pero no gana monedas: los juegos premian a quien
-- compra, y jugar todos los días sin comprar no cuesta nada al negocio.
CREATE FUNCTION fn_game_coin_cap_left(p_user_id uuid) RETURNS numeric
LANGUAGE plpgsql STABLE AS $$
DECLARE
    v_since timestamptz := now() - make_interval(days => fn_setting_int('game_coin_spend_days'));
    v_today numeric     := fn_setting_numeric('game_daily_coin_cap') - fn_game_coin_earned_today(p_user_id);
BEGIN
    IF v_today <= 0 THEN
        RETURN 0;
    END IF;
    RETURN GREATEST(LEAST(v_today,
        trunc(fn_usd_to_store_coin((SELECT COALESCE(SUM(oi.line_total), 0)
                                      FROM orders o JOIN order_items oi ON oi.order_id = o.id JOIN products p ON p.id = oi.product_id
                                     WHERE o.user_id = p_user_id AND o.status = 'DELIVERED' AND o.payment_method IN ('CASH', 'DEUNA')
                                       AND o.total_amount > 0 AND o.dispatched_at >= v_since AND p.type <> 'PASS'))
              * fn_setting_numeric('game_coin_spend_pct') / 100, 6)
        - (SELECT COALESCE(SUM(c.amount), 0) FROM coin_ledger c
            WHERE c.user_id = p_user_id AND c.reason = 'GAME_REWARD' AND c.created_at >= v_since)), 0);
END $$;

-- Acredita TC ganado. Con p_apply_daily_cap recorta a lo que todavía puede ganar jugando
-- (serializado por usuario). Devuelve lo acreditado. INTERNA.
CREATE FUNCTION fn_award_store_coin(
    p_user_id uuid, p_amount numeric, p_reason coin_reason_enum, p_key text,
    p_apply_daily_cap boolean DEFAULT FALSE, p_order_id uuid DEFAULT NULL,
    p_game_session_id uuid DEFAULT NULL, p_note text DEFAULT NULL
) RETURNS numeric
LANGUAGE plpgsql AS $$
DECLARE v_amount numeric := trunc(p_amount, 6);
BEGIN
    IF v_amount IS NULL OR v_amount <= 0 THEN
        RETURN 0;
    END IF;
    PERFORM 1 FROM coin_balances WHERE user_id = p_user_id FOR UPDATE;
    IF p_key IS NOT NULL AND EXISTS (SELECT 1 FROM coin_ledger WHERE idempotency_key = p_key) THEN
        RETURN 0;
    END IF;
    IF p_apply_daily_cap THEN
        v_amount := LEAST(v_amount, fn_game_coin_cap_left(p_user_id));
        IF v_amount <= 0 THEN
            RETURN 0;
        END IF;
    END IF;
    IF fn_coin_post(p_user_id, v_amount, p_reason, p_key,
                    p_order_id => p_order_id, p_game_session_id => p_game_session_id, p_note => p_note) THEN
        RETURN v_amount;
    END IF;
    RETURN 0;
END $$;

-- Débito de TC para pagar un pedido. INTERNA.
CREATE FUNCTION fn_store_coin_spend(p_user_id uuid, p_amount numeric, p_order_id uuid) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE v_balance numeric;
BEGIN
    IF p_amount IS NULL OR p_amount <= 0 THEN
        RETURN;
    END IF;
    SELECT balance INTO v_balance FROM coin_balances WHERE user_id = p_user_id FOR UPDATE;
    IF NOT FOUND OR v_balance < p_amount THEN
        RAISE EXCEPTION USING ERRCODE = 'AP006',
            MESSAGE = format('Saldo insuficiente: tienes %s %s y el pedido cuesta %s',
                             trim_scale(COALESCE(v_balance, 0)), fn_coin_name(), trim_scale(p_amount));
    END IF;
    PERFORM fn_coin_post(p_user_id, -p_amount, 'ORDER_PAYMENT', 'ORDER:' || p_order_id || ':PAY', p_order_id);
END $$;

-- Devuelve el TC con el que se pagó un pedido. INTERNA.
CREATE FUNCTION fn_store_coin_refund_order(p_order_id uuid) RETURNS numeric
LANGUAGE plpgsql AS $$
DECLARE v_user uuid; v_paid numeric;
BEGIN
    SELECT user_id, -SUM(amount) INTO v_user, v_paid
      FROM coin_ledger WHERE order_id = p_order_id AND reason = 'ORDER_PAYMENT' GROUP BY user_id;
    IF fn_coin_post(v_user, v_paid, 'ORDER_PAYMENT_REFUND', 'ORDER:' || p_order_id || ':REFUND', p_order_id) THEN
        RETURN v_paid;
    END IF;
    RETURN 0;
END $$;


-- 8.4 Ítems de avatar: entrega única con control de ediciones limitadas.

-- Copias usadas de un ítem: las que ya tienen dueño + las reservadas en
-- pedidos abiertos (para no vender más de max_supply).
-- De una edición limitada hay pocas líneas: se buscan por producto y cada pedido por su llave. El plan se fija
-- (plan_cache_mode) porque prepararlo de nuevo en cada giro de la ruleta costaba diez veces más que ejecutarlo.
CREATE FUNCTION fn_avatar_supply_used(p_product_id uuid, p_exclude_order uuid DEFAULT NULL) RETURNS int
LANGUAGE plpgsql STABLE SECURITY DEFINER SET plan_cache_mode = force_generic_plan AS $$
BEGIN
    RETURN (
    SELECT (SELECT count(*) FROM user_avatar_items WHERE product_id = p_product_id)::int
         + (SELECT COALESCE(SUM(oi.quantity), 0)
              FROM order_items oi
             WHERE oi.product_id = p_product_id
               AND (SELECT o.status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED') AND o.id IS DISTINCT FROM p_exclude_order
                      FROM orders o WHERE o.id = oi.order_id))::int);
END $$;

-- Entrega un ítem de avatar. Devuelve FALSE si ya lo tenía o si una edición
-- limitada está agotada (con p_strict, agotada lanza AP011).
CREATE FUNCTION fn_give_avatar_item(
    p_user_id uuid, p_product_id uuid, p_via reward_source_enum,
    p_order_id uuid DEFAULT NULL, p_strict boolean DEFAULT FALSE
) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_p products%ROWTYPE; v_serial int;
BEGIN
    SELECT * INTO v_p FROM products WHERE id = p_product_id AND type = 'AVATAR_ITEM';
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'No es un ítem de avatar';
    END IF;
    IF EXISTS (SELECT 1 FROM user_avatar_items WHERE user_id = p_user_id AND product_id = p_product_id) THEN
        RETURN FALSE;
    END IF;
    -- Si ya la está comprando no la recibe además como premio: así nunca paga por
    -- algo que ya tiene.
    IF p_via NOT IN ('DEFAULT', 'PURCHASE') THEN
        PERFORM 1 FROM user_game_stats WHERE user_id = p_user_id FOR UPDATE;
        IF EXISTS (SELECT 1 FROM order_items oi JOIN orders o ON o.id = oi.order_id
                    WHERE o.user_id = p_user_id AND oi.product_id = p_product_id
                      AND o.status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED')) THEN
            RETURN FALSE;
        END IF;
    END IF;
    IF v_p.max_supply IS NOT NULL THEN
        PERFORM 1 FROM products WHERE id = p_product_id FOR NO KEY UPDATE;   -- serializa las copias
        IF fn_avatar_supply_used(p_product_id, p_order_id) >= v_p.max_supply THEN
            IF p_strict THEN
                RAISE EXCEPTION USING ERRCODE = 'AP011',
                    MESSAGE = format('La edición limitada "%s" está agotada', v_p.name);
            END IF;
            RETURN FALSE;
        END IF;
        SELECT COALESCE(MAX(serial_number), 0) + 1 INTO v_serial
          FROM user_avatar_items WHERE product_id = p_product_id;
    END IF;
    INSERT INTO user_avatar_items (user_id, product_id, acquired_via, serial_number)
    VALUES (p_user_id, p_product_id, p_via, v_serial)
    ON CONFLICT (user_id, product_id) DO NOTHING;
    RETURN FOUND;
END $$;


-- 8.5 Entrega genérica de premios: físico -> user_rewards, corazones, giros o cambios -> ledger,
--     avatar -> armario. Idempotente por p_grant_key. Los premios en TiendaCoin
--     usan fn_award_store_coin.
CREATE FUNCTION fn_grant_reward(
    p_user_id uuid, p_product_id uuid, p_quantity int, p_source reward_source_enum, p_grant_key text
) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    v_p       products%ROWTYPE;
    v_granted boolean := FALSE;
    i         int;
BEGIN
    IF p_quantity IS NULL OR p_quantity <= 0 OR p_grant_key IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Premio sin cantidad o sin clave de idempotencia';
    END IF;
    IF p_source IN ('DEFAULT', 'PURCHASE') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Origen de premio inválido';
    END IF;
    SELECT * INTO v_p FROM products WHERE id = p_product_id;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El producto del premio no existe';
    END IF;
    IF v_p.pass_only AND p_source <> 'PASS' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = format('"%s" solo se gana en el Pase', v_p.name);
    END IF;

    IF v_p.type = 'PHYSICAL' THEN
        FOR i IN 1 .. p_quantity LOOP
            INSERT INTO user_rewards (user_id, product_id, source, grant_key, expires_at)
            VALUES (p_user_id, p_product_id, p_source, p_grant_key || ':' || i,
                    now() + make_interval(days => fn_setting_int('reward_expiry_days')))
            ON CONFLICT (grant_key) DO NOTHING;
            v_granted := v_granted OR FOUND;
        END LOOP;
    ELSIF v_p.type = 'DIGITAL_HEART' THEN
        v_granted := fn_give_hearts(p_user_id, v_p.game_code, p_quantity * v_p.digital_amount, p_source::text::ledger_reason_enum, p_grant_key);
    ELSIF fn_digital_currency(v_p.type) IS NOT NULL THEN
        v_granted := fn_wallet_apply(p_user_id, fn_digital_currency(v_p.type), p_quantity * v_p.digital_amount,
                                     p_source::text::ledger_reason_enum, p_grant_key);
    ELSIF v_p.type = 'AVATAR_ITEM' THEN
        v_granted := fn_give_avatar_item(p_user_id, p_product_id, p_source);
    ELSE
        RAISE EXCEPTION USING ERRCODE = 'AP007',
            MESSAGE = 'El Pase no se regala como producto (usa fn_admin_grant_pass)';
    END IF;

    RETURN v_granted;
END $$;


-- 8.6 Orden único de bloqueo. Dos operaciones que toman las mismas filas en distinto orden se
--     interbloquean (40P01). Todas las de este esquema siguen este orden, y dentro de cada paso, el
--     de su identificador:
--       1. cambios de atención (candado compartido al pedir, exclusivo al suspender o cambiar)
--       2. pedidos   3. cuentas (user_game_stats y luego coin_balances) y, con ellas tomadas, su partida,
--       su progreso en el juego y su fila de users   4. ediciones limitadas   5. stock (carrito y producto)
--     Por eso las funciones toman sus candados al empezar, antes del primer cambio. INTERNAS.
CREATE FUNCTION fn_lock_accounts(p_user_ids uuid[]) RETURNS void
LANGUAGE plpgsql SET plan_cache_mode = force_generic_plan AS $$
BEGIN
    PERFORM 1 FROM user_game_stats WHERE user_id = ANY (p_user_ids) ORDER BY user_id FOR UPDATE;
    PERFORM 1 FROM coin_balances   WHERE user_id = ANY (p_user_ids) ORDER BY user_id FOR UPDATE;
END $$;

CREATE FUNCTION fn_lock_editions(p_product_ids uuid[]) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    PERFORM 1 FROM products WHERE id = ANY (p_product_ids) AND max_supply IS NOT NULL ORDER BY id FOR NO KEY UPDATE;
END $$;

CREATE FUNCTION fn_lock_order_stock(p_order_ids uuid[]) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    PERFORM 1 FROM cart_inventory ci
      WHERE (ci.cart_id, ci.product_id) IN (SELECT o.cart_id, oi.product_id FROM orders o JOIN order_items oi ON oi.order_id = o.id
                                             WHERE o.id = ANY (p_order_ids))
      ORDER BY ci.cart_id, ci.product_id FOR NO KEY UPDATE;
END $$;

-- Quien recibe algo al entregarse un pedido: su dueño y, si falta pagarle, quien lo invitó.
CREATE FUNCTION fn_lock_order_accounts(p_user_id uuid) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    PERFORM fn_lock_accounts(ARRAY[p_user_id, (SELECT referred_by FROM users WHERE id = p_user_id AND referral_rewarded_at IS NULL)]);
END $$;


-- ============================================================================
-- 9. CICLO DE VIDA DEL PEDIDO
-- ============================================================================

-- Precio de una unidad en TiendaCoin: el de la promoción, el del especial, el del cambio de personaje
-- (el parámetro) o la equivalencia del precio en dólares.
CREATE FUNCTION fn_line_unit_coins(p_product_id uuid, p_promotion_id uuid DEFAULT NULL) RETURNS numeric
LANGUAGE plpgsql STABLE AS $$
DECLARE p record;
BEGIN
    IF p_promotion_id IS NOT NULL THEN
        RETURN (SELECT coin_price FROM promotion_products WHERE promotion_id = p_promotion_id AND product_id = p_product_id);
    END IF;
    SELECT type, digital_amount, coin_price, price INTO p FROM products WHERE id = p_product_id;
    RETURN CASE WHEN p.type = 'CHARACTER_CHANGE' THEN p.digital_amount * fn_setting_numeric('character_change_price_tc')
                ELSE COALESCE(p.coin_price, fn_usd_to_store_coin(p.price)) END;
END $$;

-- Precio de una unidad en dólares (lo pagado con TiendaCoin, a su equivalencia).
CREATE FUNCTION fn_line_unit_price(p_product_id uuid, p_promotion_id uuid DEFAULT NULL) RETURNS numeric
LANGUAGE plpgsql STABLE AS $$
BEGIN
    IF p_promotion_id IS NOT NULL THEN
        RETURN round(fn_line_unit_coins(p_product_id, p_promotion_id) * fn_setting_numeric('store_coin_usd_value'), 2);
    END IF;
    RETURN (SELECT price FROM products WHERE id = p_product_id);
END $$;

-- ¿El carrito de ese turno atendió ese día? Atender es abrir la caja. INTERNA.
CREATE FUNCTION fn_turn_was_served(p_schedule_id uuid, p_day date) RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN EXISTS (SELECT 1 FROM cash_sessions WHERE schedule_id = p_schedule_id AND service_date = p_day);
END $$;

-- Faltas que todavía cuentan para la penalización: un pedido en efectivo no retirado o anulado con el turno ya empezado, o uno pagado
-- con TiendaCoin que no se retiró en todo su plazo.
CREATE FUNCTION fn_missed_pickups(p_user_id uuid) RETURNS int
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (
    SELECT count(*)::int FROM orders o JOIN users u ON u.id = o.user_id
     WHERE o.user_id = p_user_id AND (o.status = 'ABANDONED' OR o.late_cancelled_at IS NOT NULL) AND o.payment_method IN ('CASH', 'STORE_COIN')
       AND (o.total_amount > 0 OR o.total_coins > 0)
       AND o.service_date >= fn_local_today() - fn_setting_int('abandon_lookback_days')
       AND (u.unblocked_at IS NULL OR COALESCE(o.abandoned_at, o.late_cancelled_at) > u.unblocked_at));
END $$;

-- Comprobantes falsos que todavía cuentan para suspender la transferencia. La marca se quita si el dinero
-- apareció o si un reclamo se resolvió a favor del cliente.
CREATE FUNCTION fn_fake_receipts(p_user_id uuid) RETURNS int
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (
    SELECT count(*)::int FROM orders o JOIN users u ON u.id = o.user_id
     WHERE o.user_id = p_user_id AND o.receipt_is_fake
       AND o.cancelled_at >= now() - make_interval(days => fn_setting_int('abandon_lookback_days'))
       AND (u.unblocked_at IS NULL OR COALESCE(o.payment_missing_at, o.cancelled_at) > u.unblocked_at));
END $$;

-- ¿Puede reservar en efectivo? No, si está suspendido por no retirar o si ya tiene
-- un pedido por cobrar. INTERNA.
CREATE FUNCTION fn_assert_cash_allowed(p_user_id uuid, p_except_order uuid DEFAULT NULL) RETURNS void
LANGUAGE plpgsql STABLE AS $$
DECLARE v_until timestamptz;
BEGIN
    SELECT cash_suspended_until INTO v_until FROM users WHERE id = p_user_id;
    IF v_until > now() THEN
        RAISE EXCEPTION USING ERRCODE = 'AP003',
            MESSAGE = format('No retiraste tus pedidos: hasta el %s paga con DeUna o %s',
                             to_char(v_until AT TIME ZONE fn_app_tz(), 'DD/MM/YYYY'), fn_coin_name());
    END IF;
    IF (SELECT count(*) FROM orders
         WHERE user_id = p_user_id AND status = 'PENDING_CASH' AND total_amount > 0 AND id IS DISTINCT FROM p_except_order)
       >= fn_setting_int('max_open_cash_orders') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP003',
            MESSAGE = 'Ya tienes un pedido por pagar en efectivo: retíralo o anúlalo antes de pedir otro';
    END IF;
END $$;

-- Desde cuándo se puede pedir para un turno: order_window_minutes antes de que empiece, y siempre el mismo día (RF-PED-01.25). Un carrito
-- atiende varios turnos con un solo stock: si se pudiera pedir a cualquier hora, lo apartado para la tarde dejaría sin vender a la
-- mañana. La usan el trigger de abajo y la lista de turnos que ve el cliente.
-- max_preorder_days está bloqueado en 0. Si una migración lo abriera, se pediría desde el comienzo de ese día, sin la ventana.
CREATE FUNCTION fn_orders_open_at(p_schedule_id uuid, p_service_date date) RETURNS timestamptz
LANGUAGE plpgsql STABLE AS $$
DECLARE v_days int := fn_setting_int('max_preorder_days');
BEGIN
    IF v_days > 0 THEN
        RETURN fn_local_midnight(p_service_date - v_days);
    END IF;
    RETURN (SELECT GREATEST((p_service_date + s.start_time) AT TIME ZONE fn_app_tz() - make_interval(mins => fn_setting_int('order_window_minutes')),
                            fn_local_midnight(p_service_date))
              FROM schedules s WHERE s.id = p_schedule_id);
END $$;

-- 9.1 Validaciones al crear el pedido.
CREATE FUNCTION fn_orders_before_insert() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_s     record;
    v_until timestamptz;
BEGIN
    -- Si un ADMIN está suspendiendo un día o cambiando una franja, espera y aplica lo nuevo.
    PERFORM pg_advisory_xact_lock_shared(hashtextextended('service-changes', 0));
    -- Estado inicial según método de pago.
    IF NEW.status IS NULL THEN
        NEW.status := CASE NEW.payment_method WHEN 'DEUNA' THEN 'PENDING_VERIFICATION'
                                              WHEN 'CASH'  THEN 'PENDING_CASH'
                                              ELSE 'VERIFIED' END;
    ELSIF NOT ((NEW.payment_method = 'DEUNA'      AND NEW.status = 'PENDING_VERIFICATION')
            OR (NEW.payment_method = 'CASH'       AND NEW.status = 'PENDING_CASH')
            OR (NEW.payment_method = 'STORE_COIN' AND NEW.status = 'VERIFIED')) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001',
            MESSAGE = format('Un pedido %s no puede nacer en estado %s', NEW.payment_method, NEW.status);
    END IF;

    IF COALESCE(NEW.validated_by, NEW.dispatched_by, NEW.cancelled_by, NEW.refunded_by) IS NOT NULL
       OR COALESCE(NEW.validated_at, NEW.dispatched_at, NEW.cancelled_at, NEW.abandoned_at, NEW.refunded_at) IS NOT NULL
       OR NEW.deuna_reference IS NOT NULL OR NEW.cancel_reason IS NOT NULL OR NEW.refund_method IS NOT NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001',
            MESSAGE = 'Un pedido nuevo no puede venir validado, despachado, anulado ni reembolsado';
    END IF;
    NEW.created_at := now();
    IF NEW.user_id IS NULL AND NEW.payment_method <> 'DEUNA' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP014',
            MESSAGE = format('Como invitado pagas por transferencia; con una cuenta también con efectivo o %s', fn_coin_name());
    END IF;

    -- Pago con TiendaCoin: queda pagado al crearse (el débito lo hace el trigger
    -- AFTER INSERT) y exige el reglamento aceptado.
    IF NEW.payment_method = 'STORE_COIN' THEN
        PERFORM fn_assert_consent(NEW.user_id, 'REGLAMENTO_MONEDAS');
        NEW.validated_at := now();
    END IF;

    -- Cliente habilitado y sin acaparar pedidos abiertos (nadie reserva todo el
    -- stock de un turno).
    NEW.member_at_order := NEW.user_id IS NOT NULL AND fn_pass_active(NEW.user_id);
    IF NEW.user_id IS NOT NULL THEN
        -- Serializa al cliente antes de comprobar nada: si su cuenta se está eliminando, espera y la ve cerrada.
        PERFORM 1 FROM user_game_stats WHERE user_id = NEW.user_id FOR UPDATE;
        PERFORM fn_assert_eligible_student(NEW.user_id);
        IF NEW.payment_method <> 'STORE_COIN' THEN                       -- el reglamento, arriba, ya la incluye
            PERFORM fn_assert_consent(NEW.user_id, 'DECLARACION_EDAD');
        END IF;
        IF NEW.payment_method = 'DEUNA' THEN
            SELECT deuna_suspended_until INTO v_until FROM users WHERE id = NEW.user_id;
            IF v_until > now() THEN
                RAISE EXCEPTION USING ERRCODE = 'AP003',
                    MESSAGE = format('Enviaste comprobantes que no eran de un pago: hasta el %s paga en efectivo o con %s. Si sí pagaste, reclama en tus comprobantes rechazados',
                                     to_char(v_until AT TIME ZONE fn_app_tz(), 'DD/MM/YYYY'), fn_coin_name());
            END IF;
        END IF;
        IF NEW.payment_method = 'CASH' AND NEW.total_amount > 0 THEN     -- solo premios (total 0): no es efectivo
            PERFORM fn_assert_cash_allowed(NEW.user_id);
            -- El candado compartido hace esperar a quien esté cerrando esa caja.
            PERFORM 1 FROM cash_sessions WHERE schedule_id = NEW.schedule_id AND service_date = NEW.service_date FOR SHARE;
            IF EXISTS (SELECT 1 FROM cash_sessions WHERE schedule_id = NEW.schedule_id AND service_date = NEW.service_date
                          AND closed_at IS NOT NULL) THEN
                RAISE EXCEPTION USING ERRCODE = 'AP012',
                    MESSAGE = format('La caja de ese turno ya se cerró: paga con DeUna o %s, o elige otro turno', fn_coin_name());
            END IF;
        END IF;
        IF (SELECT count(*) FROM orders
             WHERE user_id = NEW.user_id AND status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED')
               AND (pickup_until IS NULL OR pickup_until > now()))
           >= fn_setting_int('max_open_orders_per_user') THEN
            RAISE EXCEPTION USING ERRCODE = 'AP003',
                MESSAGE = format('Tienes %s pedidos abiertos: retira o anula uno antes de pedir otro',
                                 fn_setting_int('max_open_orders_per_user'));
        END IF;
    END IF;

    -- Lugar y horario.
    IF NEW.schedule_id IS NOT NULL THEN
        SELECT s.cart_id, s.location_id, s.day_of_week, s.end_time,
               (s.is_active AND c.is_active AND l.is_active) AS all_active
          INTO v_s
          FROM schedules s JOIN carts c ON c.id = s.cart_id JOIN locations l ON l.id = s.location_id
         WHERE s.id = NEW.schedule_id;
        IF NOT FOUND THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El horario no existe';
        END IF;
        NEW.cart_id     := COALESCE(NEW.cart_id, v_s.cart_id);
        NEW.location_id := COALESCE(NEW.location_id, v_s.location_id);
        IF NOT v_s.all_active THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El horario, carrito o escuela no está activo';
        END IF;
        IF v_s.day_of_week <> extract(isodow FROM NEW.service_date) THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Ese horario no atiende el día elegido';
        END IF;
        IF NOT fn_schedule_serves(NEW.schedule_id, NEW.service_date) THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Ese día no se atiende ese turno (feriado o suspensión)';
        END IF;
        IF NEW.service_date < fn_local_today()
           OR NEW.service_date > fn_local_today() + fn_setting_int('max_preorder_days') THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = CASE WHEN fn_setting_int('max_preorder_days') = 0
                THEN 'Los pedidos son solo para hoy: elige un turno de hoy' ELSE 'Fecha de retiro fuera del rango permitido' END;
        END IF;
        IF ((NEW.service_date + v_s.end_time) AT TIME ZONE fn_app_tz()) <= now() THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Ese turno ya terminó';
        END IF;
        IF fn_orders_open_at(NEW.schedule_id, NEW.service_date) > now() THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007',
                MESSAGE = format('Todavía no: para ese turno se pide desde las %s',
                                 to_char(fn_orders_open_at(NEW.schedule_id, NEW.service_date) AT TIME ZONE fn_app_tz(), 'HH24:MI'));
        END IF;
        NEW.pickup_until := fn_pickup_until(NEW.schedule_id, NEW.service_date, NEW.status);
    ELSIF NEW.cart_id IS NOT NULL OR NEW.location_id IS NOT NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Indica el horario (schedule_id) del retiro';
    ELSE
        NEW.service_date := fn_local_today();                -- solo digital: no hay día de retiro que elegir
    END IF;

    RETURN NEW;
END $$;

-- 9.1.1 Pedidos de invitado (RF-PED-02.7). No hay cuenta que suspender y la captura puede ser inventada: hasta que un administrador
--       la valide, entre todos los invitados apartan solo una parte de cada producto de un carrito (guest_stock_pct).
CREATE FUNCTION fn_orders_guest_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NOT fn_setting_bool('guest_orders_enabled') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP014', MESSAGE = 'Por ahora solo se pide con una cuenta: ingresa o regístrate';
    END IF;
    RETURN NEW;
END $$;

-- 9.1.2 Apartar primero, transferir después (RF-PED-01.22, RF-PAG-01.16 a RF-PAG-01.19): así nadie transfiere sin saber si queda
--       producto. Va después de trg_10, que toma la cuenta: dos pedidos a la vez no pasan juntos el límite.
CREATE FUNCTION fn_orders_receipt_hold() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_max     int := fn_setting_int('deuna_max_unpaid_holds');
    v_lost    int;                                       -- los que hoy soltó sin pagar
    v_waiting int;                                       -- los que todavía esperan su captura
BEGIN
    IF NEW.receipt_sha256 IS NOT NULL THEN
        NEW.receipt_due_at  := NULL;
        NEW.receipt_sent_at := now();
        RETURN NEW;
    END IF;
    -- Apartar no cuesta nada: quien lo repetía sin pagar dejaba un producto fuera de la venta todo el turno. Por eso se cuenta por
    -- día, y cuentan también los que siguen esperando su captura. No cuenta el que anuló el personal ni el de un turno que no atendió.
    -- A los invitados los limita Java por IP, y a todos, los cupos.
    IF NEW.user_id IS NOT NULL THEN
        SELECT count(*) FILTER (WHERE o.status = 'CANCELLED' AND (o.cancel_reason = 'NOT_PAID' OR o.cancelled_by = o.user_id)),
               count(*) FILTER (WHERE o.status = 'PENDING_VERIFICATION')
          INTO v_lost, v_waiting
          FROM orders o
         WHERE o.user_id = NEW.user_id AND o.created_at >= fn_local_midnight(fn_local_today())
           AND o.payment_method = 'DEUNA' AND o.receipt_sha256 IS NULL;
        IF v_lost >= v_max THEN
            RAISE EXCEPTION USING ERRCODE = 'AP003',
                MESSAGE = format('Hoy apartaste %s pedidos por transferencia y no los pagaste: hasta mañana paga en efectivo o con %s', v_lost, fn_coin_name());
        ELSIF v_lost + v_waiting >= v_max THEN
            RAISE EXCEPTION USING ERRCODE = 'AP003',
                MESSAGE = 'Envía la captura de lo que ya apartaste antes de apartar otro pedido por transferencia';
        END IF;
    END IF;
    NEW.receipt_due_at  := now() + make_interval(mins => fn_setting_int('deuna_hold_minutes'));
    NEW.receipt_sent_at := NULL;
    RETURN NEW;
END $$;

-- 9.1.3 Anular con el turno empezado es no retirar (RF-PED-03.9, RF-TUR-01.4). Antes del turno, anular libera el producto para otro
--       estudiante y no cuesta nada. Después ya no le sirve a nadie. Va después de trg_10, que pone la hora del pedido.
--       Los minutos de gracia son para quien se equivocó, y se acaban: apartar y anular una y otra vez dejaba un producto fuera de la
--       venta todo el turno, sin una sola falta (RF-PED-03.11). Cada estudiante tiene cancel_grace_per_day al día, entre efectivo y
--       TiendaCoin. Después puede seguir pidiendo, pero sin gracia.
CREATE FUNCTION fn_free_cancel_until(p_schedule_id uuid, p_service_date date, p_created_at timestamptz, p_grace boolean) RETURNS timestamptz
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (SELECT GREATEST((p_service_date + s.start_time) AT TIME ZONE fn_app_tz(),
                            CASE WHEN p_grace THEN p_created_at + make_interval(mins => fn_setting_int('cancel_grace_minutes')) END)
              FROM schedules s WHERE s.id = p_schedule_id);
END $$;
-- Cuántas veces puede arrepentirse todavía hoy con el turno empezado. Cuenta las que ya usó y los pedidos que ahora mismo están en sus
-- minutos de gracia: si no, con tres pedidos abiertos a la vez pasaría el tope. INTERNA.
CREATE FUNCTION fn_graces_left(p_user_id uuid) RETURNS int
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (
    SELECT GREATEST(fn_setting_int('cancel_grace_per_day') - COALESCE(SUM(o.grace_uses), 0)
                    - count(*) FILTER (WHERE o.has_cancel_grace AND o.free_cancel_until > now() AND (o.service_date + s.start_time) AT TIME ZONE fn_app_tz() <= now()
                                         AND o.status IN ('PENDING_CASH', 'VERIFIED')), 0)::int
      FROM orders o JOIN schedules s ON s.id = o.schedule_id
     WHERE o.user_id = p_user_id AND o.service_date = fn_local_today() AND o.payment_method IN ('CASH', 'STORE_COIN'));
END $$;
-- ¿Ese pedido guarda algo que le quita a otro? Un producto del carrito o una copia de una edición limitada. INTERNA.
CREATE FUNCTION fn_order_holds_stock(p_order_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN EXISTS (SELECT 1 FROM order_items oi JOIN products p ON p.id = oi.product_id
                    WHERE oi.order_id = p_order_id AND (p.type = 'PHYSICAL' OR p.max_supply IS NOT NULL));
END $$;
CREATE FUNCTION fn_orders_free_cancel() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    NEW.has_cancel_grace  := fn_graces_left(NEW.user_id) > 0;
    NEW.free_cancel_until := fn_free_cancel_until(NEW.schedule_id, NEW.service_date, NEW.created_at, NEW.has_cancel_grace);
    RETURN NEW;
END $$;

-- 9.2 Máquina de estados, campos inmutables, reembolsos y auditoría. Quién validó,
--     despachó, anuló o reembolsó es SIEMPRE el actor de la transacción
--     (app.user_id): el valor que traiga la fila se ignora. Admite la captura que llega tarde, cambiarla una vez a tiempo, que el
--     estudiante anule lo que apartó y todavía no pagó, y que un administrador corrija una validación.
CREATE FUNCTION fn_orders_before_update() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_pending boolean := OLD.status IN ('PENDING_VERIFICATION', 'PENDING_CASH');
    v_final   boolean := OLD.status IN ('DELIVERED', 'CANCELLED', 'ABANDONED');
    v_actor   uuid    := fn_app_user_id();
    v_admin   boolean;
    -- Una captura que llega cuando el apartado ya venció: el pedido no revive, pero el pago queda por revisar.
    v_late    boolean := OLD.status = 'CANCELLED' AND OLD.payment_method = 'DEUNA' AND OLD.receipt_sha256 IS NULL AND NEW.receipt_sha256 IS NOT NULL;
    v_retry   boolean := fn_receipt_can_change(OLD) AND NEW.status = OLD.status AND NEW.receipt_retry_until IS NULL;     -- usa su segundo intento
    v_fix     boolean := NEW.validation_fixed_at IS DISTINCT FROM OLD.validation_fixed_at;
BEGIN
    -- Campos inmutables.
    IF NEW.order_code <> OLD.order_code OR NEW.qr_token <> OLD.qr_token OR NEW.pickup_code <> OLD.pickup_code OR NEW.created_at <> OLD.created_at
       OR NEW.user_id IS DISTINCT FROM OLD.user_id
       OR NEW.cart_id IS DISTINCT FROM OLD.cart_id OR NEW.location_id IS DISTINCT FROM OLD.location_id
       OR NEW.schedule_id IS DISTINCT FROM OLD.schedule_id OR NEW.service_date <> OLD.service_date
       OR NEW.payment_method <> OLD.payment_method OR NEW.total_coins IS DISTINCT FROM OLD.total_coins
       OR (NOT v_pending AND (NEW.total_amount <> OLD.total_amount
                              OR (NOT v_late AND NEW.receipt_image_url IS DISTINCT FROM OLD.receipt_image_url AND NEW.receipt_purged_at IS NULL)
                              OR (NOT v_late AND NEW.receipt_sha256 IS DISTINCT FROM OLD.receipt_sha256)))
       -- Hasta cuándo se apartó no cambia; cuándo llegó la captura y el número que escribió el cliente, tampoco.
       OR NEW.receipt_due_at IS DISTINCT FROM OLD.receipt_due_at
       OR (OLD.receipt_sha256 IS NOT NULL AND (NEW.receipt_sent_at IS DISTINCT FROM OLD.receipt_sent_at
                                               OR (NOT v_retry AND (NEW.claimed_reference IS DISTINCT FROM OLD.claimed_reference
                                                                    OR NEW.receipt_sha256 IS DISTINCT FROM OLD.receipt_sha256))
                                               OR NEW.receipt_retry_until > OLD.receipt_retry_until
                                               OR (OLD.receipt_retry_until IS NULL AND NEW.receipt_retry_until IS NOT NULL)))
       OR (OLD.deuna_reference IS NOT NULL AND NOT v_fix AND NEW.deuna_reference IS DISTINCT FROM OLD.deuna_reference)
       OR (OLD.validated_at IS NOT NULL AND NOT v_fix AND (NEW.validated_at IS DISTINCT FROM OLD.validated_at
                                             OR NEW.validated_by IS DISTINCT FROM OLD.validated_by))
       -- En un pedido cerrado no se reescribe quién validó, despachó o anuló.
       OR (v_final AND (NEW.dispatched_by IS DISTINCT FROM OLD.dispatched_by
                        OR NEW.dispatched_at IS DISTINCT FROM OLD.dispatched_at
                        OR NEW.dispatch_cart_id IS DISTINCT FROM OLD.dispatch_cart_id
                        OR NEW.cancelled_by IS DISTINCT FROM OLD.cancelled_by
                        OR NEW.cancelled_at IS DISTINCT FROM OLD.cancelled_at
                        OR NEW.cancel_reason IS DISTINCT FROM OLD.cancel_reason
                        OR NEW.late_cancelled_at IS DISTINCT FROM OLD.late_cancelled_at
                        OR NEW.abandoned_at IS DISTINCT FROM OLD.abandoned_at))
       OR (OLD.refund_method IS NOT NULL AND (NEW.refund_method IS DISTINCT FROM OLD.refund_method
                                              OR NEW.refunded_at IS DISTINCT FROM OLD.refunded_at
                                              OR NEW.refunded_by IS DISTINCT FROM OLD.refunded_by
                                              OR NEW.refund_reference IS DISTINCT FROM OLD.refund_reference))
       OR (OLD.payment_missing_at IS NOT NULL AND (NEW.payment_missing_at IS DISTINCT FROM OLD.payment_missing_at
                                                   OR NEW.payment_missing_by IS DISTINCT FROM OLD.payment_missing_by
                                                   OR NEW.payment_missing_note IS DISTINCT FROM OLD.payment_missing_note))
       -- La marca de falso solo se quita al devolver el dinero o al responder un reclamo.
       OR (OLD.receipt_is_fake AND NOT NEW.receipt_is_fake
           AND NOT EXISTS (SELECT 1 FROM receipt_claims c WHERE c.order_id = OLD.id AND c.status = 'OPEN'))
    THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002',
            MESSAGE = format('El pedido %s tiene campos que ya no se pueden modificar', OLD.order_code);
    END IF;

    -- Devolución en dinero (solo Admin, con referencia): un pedido DeUna que no se entregó.
    IF OLD.refund_method IS NULL AND (NEW.refund_method IS NOT NULL OR NEW.refunded_by IS NOT NULL) THEN
        IF NOT fn_user_has_role(v_actor, 'ADMIN') THEN
            RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Solo un administrador registra devoluciones';
        END IF;
        IF OLD.payment_method = 'STORE_COIN' OR NEW.refund_method = 'STORE_COIN' THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007',
                MESSAGE = 'Lo pagado con dinero se devuelve en dinero; lo pagado con TiendaCoin vuelve solo';
        END IF;
        IF NULLIF(trim(NEW.refund_reference), '') IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Registra la referencia o el recibo de la devolución';
        END IF;
        NEW.refunded_by := v_actor;
        NEW.refunded_at := now();
        NEW.receipt_is_fake := FALSE;                -- el dinero apareció: no era falso
    END IF;

    -- «No llegó el dinero» (solo Admin); el autor y la fecha los pone la base.
    IF OLD.payment_missing_at IS NULL AND num_nonnulls(NEW.payment_missing_by, NEW.payment_missing_at, NEW.payment_missing_note) > 0 THEN
        IF NOT fn_user_has_role(v_actor, 'ADMIN') THEN
            RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Solo un administrador descarta una devolución';
        END IF;
        NEW.payment_missing_by := v_actor;
        NEW.payment_missing_at := now();
    END IF;
    IF v_fix AND NOT fn_user_has_role(v_actor, 'ADMIN') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Solo un administrador corrige una validación';
    END IF;
    IF (NEW.receipt_is_fake <> OLD.receipt_is_fake OR (v_final AND NEW.deuna_reference IS DISTINCT FROM OLD.deuna_reference))
       AND NOT fn_user_has_role(v_actor, 'ADMIN') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Solo un administrador decide si un comprobante era de un pago';
    END IF;

    IF NEW.status = OLD.status THEN
        RETURN NEW;
    END IF;

    -- Transiciones permitidas (DELIVERED, CANCELLED y ABANDONED son finales).
    IF NOT (
           (OLD.status = 'PENDING_VERIFICATION' AND NEW.status IN ('VERIFIED', 'CANCELLED'))
        OR (OLD.status = 'PENDING_CASH'         AND NEW.status IN ('DELIVERED', 'CANCELLED', 'ABANDONED'))
        OR (OLD.status = 'VERIFIED'             AND NEW.status IN ('DELIVERED', 'CANCELLED', 'ABANDONED'))
        OR (OLD.status = 'VERIFIED'             AND NEW.status = 'PENDING_VERIFICATION' AND v_fix)
    ) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001',
            MESSAGE = format('Transición inválida %s -> %s (pedido %s)', OLD.status, NEW.status, OLD.order_code);
    END IF;

    CASE NEW.status
    WHEN 'VERIFIED' THEN
        NEW.validated_by := v_actor;
        IF NOT fn_user_has_role(v_actor, 'ADMIN') THEN
            RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Solo un administrador valida pagos DeUna';
        END IF;
        IF NEW.deuna_reference IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Registra el número de transacción DeUna al validar';
        END IF;
        NEW.validated_at := now();
        IF NEW.schedule_id IS NOT NULL THEN                -- ya está pagado: se guarda más tiempo
            NEW.pickup_until := GREATEST(fn_pickup_until(NEW.schedule_id, NEW.service_date, 'VERIFIED'), NEW.pickup_until);
        END IF;
        -- Pedido 100 % digital: no hay nada que retirar, se entrega al validar.
        IF NOT EXISTS (SELECT 1 FROM order_items oi JOIN products p ON p.id = oi.product_id
                        WHERE oi.order_id = NEW.id AND p.type = 'PHYSICAL') THEN
            NEW.status        := 'DELIVERED';
            NEW.dispatched_by := v_actor;
            NEW.dispatched_at := now();
        END IF;

    WHEN 'DELIVERED' THEN
        NEW.dispatched_by := v_actor;
        -- Autoservicio: un pedido digital pagado con TC lo "entrega" el propio estudiante.
        IF NOT COALESCE(OLD.payment_method = 'STORE_COIN' AND v_actor = NEW.user_id
                        AND NOT EXISTS (SELECT 1 FROM order_items oi JOIN products p ON p.id = oi.product_id
                                         WHERE oi.order_id = NEW.id AND p.type = 'PHYSICAL'), FALSE)
           AND NOT fn_user_has_role(v_actor, 'VENDOR', 'ADMIN') THEN
            RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Solo un vendedor o administrador despacha pedidos';
        END IF;
        NEW.dispatched_at := now();

    WHEN 'CANCELLED' THEN
        IF NEW.cancel_reason IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Indica el motivo de anulación (cancel_reason)';
        END IF;
        NEW.cancelled_by := v_actor;                 -- NULL = plazo vencido (tarea programada)
        v_admin := fn_user_has_role(NEW.cancelled_by, 'ADMIN');
        IF NEW.cancel_reason = 'INVALID_RECEIPT' AND (OLD.payment_method <> 'DEUNA' OR NOT v_admin) THEN
            RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Solo un administrador rechaza comprobantes DeUna';
        END IF;
        IF NEW.cancelled_by IS NOT NULL AND NOT v_admin THEN
            IF NEW.cancelled_by IS DISTINCT FROM NEW.user_id THEN
                RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'No autorizado para anular este pedido';
            END IF;
            IF NEW.cancel_reason <> 'CUSTOMER_REQUEST' THEN
                RAISE EXCEPTION USING ERRCODE = 'AP010',
                    MESSAGE = 'El cliente solo puede anular con el motivo CUSTOMER_REQUEST';
            END IF;
            IF OLD.payment_method = 'DEUNA' AND OLD.receipt_sha256 IS NOT NULL THEN
                RAISE EXCEPTION USING ERRCODE = 'AP010',
                    MESSAGE = 'Ya transferiste: tu pedido se guarda para que lo retires. Para anularlo, habla con el administrador';
            END IF;
        END IF;
        NEW.cancelled_at := now();
        -- Con el turno empezado cuenta como no retirarlo, salvo que el carrito no haya atendido o no hubiera nada guardado. Dentro de los
        -- minutos de gracia no es una falta, pero gasta una de las del día.
        IF OLD.payment_method IN ('CASH', 'STORE_COIN') AND NEW.total_amount > 0 AND NEW.cancelled_by = NEW.user_id
            AND now() > (SELECT (NEW.service_date + s.start_time) AT TIME ZONE fn_app_tz() FROM schedules s WHERE s.id = NEW.schedule_id)
            AND fn_turn_was_served(NEW.schedule_id, NEW.service_date) AND fn_order_holds_stock(NEW.id) THEN
            IF now() <= OLD.free_cancel_until THEN
                NEW.grace_uses := OLD.grace_uses + 1;
            ELSIF OLD.payment_method = 'CASH' THEN
                NEW.late_cancelled_at := NEW.cancelled_at;
            END IF;
        END IF;

    WHEN 'ABANDONED' THEN
        NEW.abandoned_at := now();

    ELSE
        NULL;
    END CASE;

    -- Un pedido pagado con TC que no termina en entrega se devuelve en TC al instante.
    IF OLD.payment_method = 'STORE_COIN' AND NEW.status IN ('CANCELLED', 'ABANDONED') THEN
        NEW.refund_method    := 'STORE_COIN';
        NEW.refund_reference := 'AUTO';
        NEW.refunded_at      := now();
    END IF;

    RETURN NEW;
END $$;

-- 9.3 Efectos de un cambio de estado. El trigger solo dice en qué orden; lo que hace cada módulo está en su propia función, todas
--     INTERNAS y en la misma transacción: o se aplica todo o nada.
--       commerce:      fn_order_log_status, fn_order_release
--       security:      fn_order_count_missed (las faltas son de la cuenta)
--       gamification:  fn_order_claim_rewards, fn_order_grant_play
--       economy:       fn_order_grant_coins, fn_order_track_pass
--       avatar y lo digital de los demás: fn_order_deliver_digital
--     El trigger es SECURITY DEFINER: es la única vía (junto con la API monetaria) que escribe coin_ledger; la aplicación no tiene
--     INSERT sobre esa tabla.

-- Historial. El pedido digital validado registra los dos pasos.
CREATE FUNCTION fn_order_log_status(o orders, p_from order_status_enum) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    IF p_from IS NULL THEN
        INSERT INTO order_status_history (order_id, from_status, to_status, changed_by)
        VALUES (o.id, NULL, o.status, COALESCE(fn_app_user_id(), o.user_id));
    ELSIF p_from = 'PENDING_VERIFICATION' AND o.status = 'DELIVERED' THEN
        INSERT INTO order_status_history (order_id, from_status, to_status, changed_by)
        VALUES (o.id, p_from, 'VERIFIED', o.validated_by),
               (o.id, 'VERIFIED', 'DELIVERED', o.dispatched_by);
    ELSE
        INSERT INTO order_status_history (order_id, from_status, to_status, changed_by)
        VALUES (o.id, p_from, o.status,
                COALESCE(fn_app_user_id(),
                         CASE o.status WHEN 'VERIFIED'  THEN o.validated_by
                                       WHEN 'DELIVERED' THEN o.dispatched_by
                                       WHEN 'CANCELLED' THEN o.cancelled_by END));
    END IF;
END $$;

-- Un pedido que no se entregó suelta su stock y sus premios.
CREATE FUNCTION fn_order_release(o orders) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO inventory_movements (cart_id, product_id, delta, reason, order_id)
    SELECT o.cart_id, oi.product_id, SUM(oi.quantity), 'ORDER_RELEASED', o.id
      FROM order_items oi JOIN products p ON p.id = oi.product_id
     WHERE oi.order_id = o.id AND p.type = 'PHYSICAL'
     GROUP BY oi.product_id ORDER BY oi.product_id;           -- siempre en el mismo orden: sin interbloqueos

    UPDATE user_rewards
       SET status = CASE WHEN expires_at IS NOT NULL AND expires_at <= now()
                         THEN 'EXPIRED'::reward_status_enum ELSE 'AVAILABLE'::reward_status_enum END,
           claimed_order_id = NULL
     WHERE claimed_order_id = o.id AND status = 'RESERVED';
END $$;

-- Penalización gradual por no retirar un pedido en efectivo o con TiendaCoin, o por anular tarde uno en efectivo. Lo pagado por DeUna
-- no penaliza: ese dinero ya llegó.
CREATE FUNCTION fn_order_count_missed(o orders) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE v_recent int;
BEGIN
    IF NOT ((o.status = 'ABANDONED' OR o.late_cancelled_at IS NOT NULL) AND o.payment_method IN ('CASH', 'STORE_COIN')
            AND (o.total_amount > 0 OR COALESCE(o.total_coins, 0) > 0)) THEN
        RETURN;
    END IF;
    PERFORM 1 FROM users WHERE id = o.user_id FOR NO KEY UPDATE;     -- dos faltas a la vez se cuentan las dos
    v_recent := fn_missed_pickups(o.user_id);
    UPDATE users
       SET abandoned_orders_count = abandoned_orders_count + 1,
           cash_suspended_until = CASE WHEN v_recent >= fn_setting_int('abandon_cash_threshold')
                                       THEN GREATEST(cash_suspended_until, now() + make_interval(days => fn_setting_int('cash_suspension_days')))
                                       ELSE cash_suspended_until END,
           blocked_reason = CASE WHEN NOT is_blocked AND v_recent >= fn_setting_int('abandon_block_threshold')
                                 THEN format('Bloqueo automático: %s pedidos no retirados o anulados tarde en %s días',
                                             v_recent, fn_setting_int('abandon_lookback_days'))
                                 ELSE blocked_reason END,
           blocked_at     = CASE WHEN NOT is_blocked AND v_recent >= fn_setting_int('abandon_block_threshold')
                                 THEN now() ELSE blocked_at END,
           is_blocked     = is_blocked OR v_recent >= fn_setting_int('abandon_block_threshold')
     WHERE id = o.user_id;
END $$;

-- Los premios físicos que iban en el pedido ya se entregaron.
CREATE FUNCTION fn_order_claim_rewards(o orders) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    UPDATE user_rewards SET status = 'CLAIMED', claimed_at = now()
     WHERE claimed_order_id = o.id AND status = 'RESERVED';
END $$;

-- Puntos del ranking y corazones de regalo.
CREATE FUNCTION fn_order_grant_play(o orders) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE
    v_points int;
    v_goods  boolean;                    -- lleva algún producto del carrito que no es un premio
    v_bonus  int;
BEGIN
    -- Los puntos, de la copia guardada en cada línea al crear el pedido.
    SELECT COALESCE(SUM(oi.points_each * oi.quantity), 0), COALESCE(bool_or(p.type = 'PHYSICAL'), FALSE)
      INTO v_points, v_goods
      FROM order_items oi JOIN products p ON p.id = oi.product_id
     WHERE oi.order_id = o.id AND NOT oi.is_free_reward;
    -- El Pase multiplica los puntos (estado copiado al pedir: member_at_order).
    IF o.member_at_order THEN
        v_points := floor(v_points * fn_setting_numeric('pass_points_multiplier'))::int;
    END IF;
    IF v_points > 0 AND (o.payment_method IN ('CASH', 'DEUNA') OR fn_setting_bool('points_on_store_coin_orders')) THEN
        PERFORM fn_wallet_apply(o.user_id, 'POINTS', v_points, 'ORDER_DELIVERED', 'ORDER:' || o.id || ':POINTS', o.id);
    END IF;
    -- Corazones extra de regalo por comprar en el carrito, en cada juego: más si tiene el Pase.
    IF v_goods THEN
        v_bonus := fn_setting_int('hearts_per_order')
                 + CASE WHEN o.member_at_order THEN fn_setting_int('pass_hearts_per_order') ELSE 0 END;
        IF v_bonus > 0 THEN
            PERFORM fn_give_hearts(o.user_id, NULL, v_bonus, 'ORDER_BONUS', 'ORDER:' || o.id || ':HEARTS', o.id);
        END IF;
    END IF;
END $$;

-- Fragmentos de TiendaCoin por una compra pagada con dinero real, y el premio por referido.
CREATE FUNCTION fn_order_grant_coins(o orders) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE v_coins numeric;                 -- a cuántas monedas equivale todo menos el Pase, que no da monedas por comprarlo
BEGIN
    SELECT fn_usd_to_store_coin(SUM(oi.line_total)) INTO v_coins
      FROM order_items oi JOIN products p ON p.id = oi.product_id
     WHERE oi.order_id = o.id AND p.type <> 'PASS' AND NOT oi.is_free_reward;
    PERFORM fn_award_store_coin(o.user_id, trunc(v_coins * fn_setting_numeric('cashback_pct') / 100, 6),
                                'PURCHASE_CASHBACK', 'ORDER:' || o.id || ':CASHBACK', FALSE, o.id);
    IF o.member_at_order THEN            -- fragmentos extra del Pase
        PERFORM fn_award_store_coin(o.user_id, trunc(v_coins * fn_setting_numeric('pass_cashback_bonus_pct') / 100, 6),
                                    'PASS_BONUS', 'ORDER:' || o.id || ':PASS_BONUS', FALSE, o.id);
    END IF;
    PERFORM fn_referral_reward(o.id);    -- primera compra pagada con dinero
END $$;

-- Entrega de los productos digitales comprados (cantidades copiadas al pedir): cada tipo lo entrega la función de su módulo.
CREATE FUNCTION fn_order_deliver_digital(o orders) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE r record;
BEGIN
    FOR r IN SELECT oi.id AS item_id, oi.quantity, oi.reward_amount_each, p.id AS product_id, p.type, p.game_code
               FROM order_items oi JOIN products p ON p.id = oi.product_id
              WHERE oi.order_id = o.id AND p.type <> 'PHYSICAL'
    LOOP
        IF r.type = 'AVATAR_ITEM' THEN
            -- No puede tenerlo ya: ni se vende a quien lo tiene ni se regala a quien lo
            -- está comprando. Si aun así pasara, el pedido no se entrega y se reembolsa.
            IF NOT fn_give_avatar_item(o.user_id, r.product_id, 'PURCHASE', o.id, TRUE) THEN
                RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El cliente ya tiene ese ítem: anula y reembolsa el pedido';
            END IF;
        ELSIF r.type = 'PASS' THEN
            IF NOT fn_pass_activate(o.user_id, o.id) THEN
                RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El cliente ya tiene el Pase de esta temporada: anula y reembolsa el pedido';
            END IF;
        ELSIF r.type = 'DIGITAL_HEART' THEN
            PERFORM fn_give_hearts(o.user_id, r.game_code, r.quantity * r.reward_amount_each, 'PURCHASE',
                                   'ORDER:' || o.id || ':ITEM:' || r.item_id, o.id);
        ELSE
            PERFORM fn_wallet_apply(o.user_id, fn_digital_currency(r.type), r.quantity * r.reward_amount_each, 'PURCHASE',
                                    'ORDER:' || o.id || ':ITEM:' || r.item_id, o.id);
        END IF;
    END LOOP;
END $$;

-- Misiones de compra del Pase: solo cuentan los productos del carrito pagados con dinero.
CREATE FUNCTION fn_order_track_pass(o orders) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM order_items oi JOIN products p ON p.id = oi.product_id
                WHERE oi.order_id = o.id AND p.type = 'PHYSICAL' AND NOT oi.is_free_reward) THEN
        PERFORM fn_pass_track(o.user_id, p_order_id => o.id);
    END IF;
END $$;

CREATE FUNCTION fn_orders_after_status_change() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        PERFORM fn_order_log_status(NEW, NULL);
        IF NEW.payment_method = 'STORE_COIN' THEN
            PERFORM fn_store_coin_spend(NEW.user_id, NEW.total_coins, NEW.id);
        END IF;
        RETURN NULL;
    END IF;

    PERFORM fn_order_log_status(NEW, OLD.status);
    IF NEW.status = 'DELIVERED' THEN
        PERFORM fn_order_claim_rewards(NEW);
        IF NEW.user_id IS NOT NULL THEN                      -- un invitado no gana nada
            PERFORM fn_order_grant_play(NEW);
            IF NEW.payment_method IN ('CASH', 'DEUNA') THEN
                PERFORM fn_order_grant_coins(NEW);
            END IF;
            PERFORM fn_order_deliver_digital(NEW);
            IF NEW.payment_method IN ('CASH', 'DEUNA') THEN
                PERFORM fn_order_track_pass(NEW);
            END IF;
        END IF;
    ELSIF NEW.status IN ('CANCELLED', 'ABANDONED') THEN
        PERFORM fn_order_release(NEW);
        PERFORM fn_order_count_missed(NEW);
    END IF;
    RETURN NULL;
END $$;

-- 9.3.1 Comprobante falso: el primero es un aviso y desde el segundo (deuna_fake_threshold) no puede
--       pagar por transferencia unos días. A un invitado no hay a quién suspender: lo limita Java por IP.
CREATE FUNCTION fn_orders_after_fake_receipt() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_count int; v_until timestamptz;
BEGIN
    IF NEW.user_id IS NULL THEN
        RETURN NULL;
    END IF;
    PERFORM 1 FROM users WHERE id = NEW.user_id FOR NO KEY UPDATE;             -- dos rechazos a la vez se cuentan los dos
    v_count := fn_fake_receipts(NEW.user_id);
    IF v_count >= fn_setting_int('deuna_fake_threshold') THEN
        UPDATE users SET deuna_suspended_until = GREATEST(deuna_suspended_until, now() + make_interval(days => fn_setting_int('deuna_suspension_days')))
         WHERE id = NEW.user_id RETURNING deuna_suspended_until INTO v_until;
        PERFORM fn_audit_security('DEUNA_SUSPENDED', NEW.user_id,
                                  jsonb_build_object('order', NEW.order_code, 'fake_receipts', v_count, 'until', v_until));
    END IF;
    RETURN NULL;
END $$;

-- 9.3.2 Ya no cuenta como falso (el dinero apareció o el reclamo se resolvió a su favor): la suspensión se
--       levanta sola si no quedan bastantes falsos que la sostengan.
CREATE FUNCTION fn_orders_after_fake_cleared() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    IF NEW.user_id IS NULL THEN
        RETURN NULL;
    END IF;
    PERFORM 1 FROM users WHERE id = NEW.user_id FOR NO KEY UPDATE;
    IF fn_fake_receipts(NEW.user_id) < fn_setting_int('deuna_fake_threshold') THEN
        UPDATE users SET deuna_suspended_until = NULL WHERE id = NEW.user_id AND deuna_suspended_until > now();
        IF FOUND THEN
            PERFORM fn_audit_security('DEUNA_SUSPENSION_LIFTED', NEW.user_id, jsonb_build_object('order', NEW.order_code));
        END IF;
    END IF;
    RETURN NULL;
END $$;

-- 9.4 Efectos de una devolución: la de TiendaCoin vuelve sola al saldo.
CREATE FUNCTION fn_orders_after_refund() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    PERFORM fn_store_coin_refund_order(NEW.id);
    RETURN NULL;
END $$;

-- 9.5 Líneas del pedido: precio oficial, promociones, puntos, stock y premios reservados.
CREATE FUNCTION fn_order_items_before_insert() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    o       orders%ROWTYPE;
    p       products%ROWTYPE;
    pr      promotions%ROWTYPE;
    pp      promotion_products%ROWTYPE;
    v_price numeric;
    v_coins numeric;
    v_used  int;
BEGIN
    SELECT * INTO o FROM orders WHERE id = NEW.order_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El pedido no existe';
    END IF;
    -- Un pedido por cobrar en efectivo, o uno que se está armando en esta misma
    -- transacción. Lo ya transferido o pagado con monedas no cambia de total.
    IF NOT (o.status = 'PENDING_CASH' OR o.created_at = now()) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Solo se cambian productos en pedidos por cobrar en efectivo';
    END IF;

    SELECT * INTO p FROM products WHERE id = NEW.product_id;
    IF NOT FOUND OR (NOT p.is_active AND NEW.reward_id IS NULL) THEN       -- un premio ya ganado se entrega igual
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Producto no disponible';
    END IF;
    NEW.product_name       := p.name;
    NEW.points_each        := 0;
    NEW.reward_amount_each := p.digital_amount;
    NEW.unit_cost          := p.unit_cost;

    -- Los giros no se venden: la suerte no se compra.
    IF p.type = 'DIGITAL_SPIN' AND NOT fn_setting_bool('spin_sales_enabled') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP014',
            MESSAGE = 'Los giros no se venden: se ganan con la racha diaria, los códigos y los rankings';
    END IF;
    -- Corazones: con TiendaCoin siempre; con dinero, mientras el ADMIN no lo apague. Quien pausó los
    -- juegos no los compra, y nadie compra para un juego apagado.
    IF p.type = 'DIGITAL_HEART' THEN
        IF o.payment_method <> 'STORE_COIN' AND NOT fn_setting_bool('heart_sales_enabled') THEN
            RAISE EXCEPTION USING ERRCODE = 'AP014',
                MESSAGE = format('"%s" se paga por ahora solo con %s', p.name, fn_coin_name());
        END IF;
        IF p.game_code IS NOT NULL AND NOT EXISTS (SELECT 1 FROM games WHERE code = p.game_code AND is_active) THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Ese juego no está disponible por ahora';
        END IF;
        IF o.user_id IS NOT NULL THEN                                   -- a un invitado se le rechaza más abajo
            PERFORM fn_assert_can_play(o.user_id);
        END IF;
    END IF;
    IF p.type = 'CHARACTER_CHANGE' AND fn_setting_numeric('character_change_price_tc') = 0 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Cambiar de personaje es gratis por ahora: hazlo en tu perfil';
    END IF;

    IF NEW.is_free_reward OR NEW.reward_id IS NOT NULL THEN
        NEW.is_free_reward := TRUE;
        NEW.unit_price     := 0;
        NEW.unit_coins     := CASE WHEN o.payment_method = 'STORE_COIN' THEN 0 END;
        IF o.user_id IS NULL OR NEW.reward_id IS NULL OR NEW.promotion_id IS NOT NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP011', MESSAGE = 'Un ítem gratis debe canjear un premio del cliente';
        END IF;
        UPDATE user_rewards SET status = 'RESERVED', claimed_order_id = NEW.order_id
         WHERE id = NEW.reward_id AND user_id = o.user_id AND product_id = NEW.product_id
           AND status = 'AVAILABLE' AND (expires_at IS NULL OR expires_at > now());
        IF NOT FOUND THEN
            RAISE EXCEPTION USING ERRCODE = 'AP011', MESSAGE = 'El premio no está disponible para este pedido';
        END IF;
    ELSE
        IF p.is_exclusive THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = format('"%s" es exclusivo y no se vende', p.name);
        END IF;
        IF fn_is_starter_character(p) THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = format('"%s" es un personaje inicial: se cambia en el perfil', p.name);
        END IF;

        IF NEW.promotion_id IS NOT NULL THEN
            SELECT * INTO pr FROM promotions WHERE id = NEW.promotion_id;
            SELECT * INTO pp FROM promotion_products
             WHERE promotion_id = NEW.promotion_id AND product_id = NEW.product_id
               FOR UPDATE;                                   -- serializa los cupos de la promoción
            IF pp.promotion_id IS NULL OR NOT pr.is_active OR now() < pr.starts_at OR now() >= pr.ends_at THEN
                RAISE EXCEPTION USING ERRCODE = 'AP014',
                    MESSAGE = format('La promoción de "%s" no está vigente', p.name);
            END IF;
            IF o.payment_method <> 'STORE_COIN' THEN
                RAISE EXCEPTION USING ERRCODE = 'AP014',
                    MESSAGE = format('Las promociones se pagan con %s', fn_coin_name());
            END IF;
            IF pr.members_only AND NOT o.member_at_order THEN
                RAISE EXCEPTION USING ERRCODE = 'AP014', MESSAGE = 'Esta promoción es exclusiva del Pase AmaiCoin';
            END IF;
            IF pp.max_units_per_user IS NOT NULL
               AND (SELECT COALESCE(SUM(oi.quantity), 0) FROM order_items oi JOIN orders o2 ON o2.id = oi.order_id
                     WHERE oi.promotion_id = NEW.promotion_id AND oi.product_id = NEW.product_id
                       AND o2.user_id = o.user_id AND o2.status NOT IN ('CANCELLED', 'ABANDONED'))
                   + NEW.quantity > pp.max_units_per_user THEN
                RAISE EXCEPTION USING ERRCODE = 'AP014',
                    MESSAGE = format('Puedes comprar hasta %s de "%s" en esta promoción', pp.max_units_per_user, p.name);
            END IF;
            IF pp.max_units_total IS NOT NULL
               AND (SELECT COALESCE(SUM(oi.quantity), 0) FROM order_items oi JOIN orders o2 ON o2.id = oi.order_id
                     WHERE oi.promotion_id = NEW.promotion_id AND oi.product_id = NEW.product_id
                       AND o2.status NOT IN ('CANCELLED', 'ABANDONED'))
                   + NEW.quantity > pp.max_units_total THEN
                RAISE EXCEPTION USING ERRCODE = 'AP014',
                    MESSAGE = format('Se agotaron los cupos de "%s" en esta promoción', p.name);
            END IF;
            v_price := fn_line_unit_price(NEW.product_id, NEW.promotion_id);
        ELSE
            IF p.requires_promotion THEN
                RAISE EXCEPTION USING ERRCODE = 'AP014',
                    MESSAGE = format('"%s" solo se vende dentro de una promoción', p.name);
            END IF;
            v_price := p.price;
        END IF;
        v_coins := CASE WHEN o.payment_method = 'STORE_COIN' THEN fn_line_unit_coins(NEW.product_id, NEW.promotion_id) END;

        IF p.members_only AND NOT o.member_at_order THEN
            RAISE EXCEPTION USING ERRCODE = 'AP014',
                MESSAGE = format('"%s" es exclusivo del Pase AmaiCoin', p.name);
        END IF;
        IF p.type = 'PASS' AND o.user_id IS NOT NULL THEN       -- a un invitado se le rechaza más abajo
            PERFORM fn_assert_consent(o.user_id, 'REGLAMENTO_MONEDAS');
            PERFORM 1 FROM user_game_stats WHERE user_id = o.user_id FOR UPDATE;   -- serializa al comprador
            IF NOT EXISTS (SELECT 1 FROM pass_seasons
                            WHERE id = fn_pass_season_id() AND ends_on - fn_setting_int('pass_sales_close_days') >= fn_local_today()) THEN
                RAISE EXCEPTION USING ERRCODE = 'AP014', MESSAGE = 'El Pase no está a la venta: espera a que empiece la siguiente temporada';
            END IF;
            IF NEW.quantity <> 1 OR fn_pass_active(o.user_id) OR EXISTS (
                   SELECT 1 FROM order_items oi JOIN orders o2 ON o2.id = oi.order_id
                    WHERE o2.user_id = o.user_id AND oi.product_id = p.id
                      AND o2.status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED')) THEN
                RAISE EXCEPTION USING ERRCODE = 'AP007',
                    MESSAGE = 'El Pase se compra una vez por temporada: ya lo tienes o está en otro pedido tuyo';
            END IF;
        END IF;
        IF p.is_special AND o.payment_method <> 'STORE_COIN' THEN
            RAISE EXCEPTION USING ERRCODE = 'AP014',
                MESSAGE = format('"%s" es un producto especial: solo se paga con %s', p.name, fn_coin_name());
        END IF;

        -- El cliente confirma el precio que vio, en la moneda con la que paga.
        IF NEW.unit_price <> v_price OR NEW.unit_coins <> v_coins THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007',
                MESSAGE = format('El precio de "%s" cambió: ahora es %s', p.name,
                                 CASE WHEN v_coins IS NULL THEN v_price || ' USD' ELSE trim_scale(v_coins) || ' ' || fn_coin_name() END);
        END IF;
        NEW.unit_price := v_price;
        NEW.unit_coins := v_coins;

        -- Puntos por unidad: los del producto o points_per_usd por dólar.
        NEW.points_each := COALESCE(p.points_reward, floor(NEW.unit_price * fn_setting_int('points_per_usd'))::int);
    END IF;

    IF p.type = 'PHYSICAL' THEN
        IF o.cart_id IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Los productos físicos requieren carrito y horario';
        END IF;
        INSERT INTO inventory_movements (cart_id, product_id, delta, reason, order_id)
        VALUES (o.cart_id, p.id, -NEW.quantity, 'ORDER_RESERVED', o.id);
    ELSE
        IF o.user_id IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Los invitados no pueden comprar productos digitales';
        END IF;
        IF p.type = 'AVATAR_ITEM' THEN
            IF NEW.quantity <> 1 THEN
                RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Un ítem de avatar se compra de a uno';
            END IF;
            PERFORM 1 FROM user_game_stats WHERE user_id = o.user_id FOR UPDATE;   -- serializa al comprador
            IF EXISTS (SELECT 1 FROM user_avatar_items WHERE user_id = o.user_id AND product_id = p.id) THEN
                RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = format('Ya tienes "%s"', p.name);
            END IF;
            IF EXISTS (SELECT 1 FROM order_items oi JOIN orders o2 ON o2.id = oi.order_id
                        WHERE o2.user_id = o.user_id AND oi.product_id = p.id
                          AND o2.status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED')) THEN
                RAISE EXCEPTION USING ERRCODE = 'AP007',
                    MESSAGE = format('"%s" ya está en otro pedido tuyo pendiente', p.name);
            END IF;
            IF p.max_supply IS NOT NULL THEN
                PERFORM 1 FROM products WHERE id = p.id FOR NO KEY UPDATE;
                v_used := fn_avatar_supply_used(p.id);
                IF v_used + 1 > p.max_supply THEN
                    RAISE EXCEPTION USING ERRCODE = 'AP011',
                        MESSAGE = format('La edición limitada "%s" está agotada (%s de %s)', p.name, v_used, p.max_supply);
                END IF;
            END IF;
        END IF;
    END IF;

    RETURN NEW;
END $$;

CREATE FUNCTION fn_order_items_before_delete() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE o orders%ROWTYPE;
BEGIN
    SELECT * INTO o FROM orders WHERE id = OLD.order_id FOR UPDATE;
    IF o.status <> 'PENDING_CASH' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Solo se cambian productos en pedidos por cobrar en efectivo';
    END IF;
    IF EXISTS (SELECT 1 FROM products WHERE id = OLD.product_id AND type = 'PHYSICAL') THEN
        INSERT INTO inventory_movements (cart_id, product_id, delta, reason, order_id)
        VALUES (o.cart_id, OLD.product_id, OLD.quantity, 'ORDER_RELEASED', o.id);
    END IF;
    IF OLD.reward_id IS NOT NULL THEN
        UPDATE user_rewards SET status = 'AVAILABLE', claimed_order_id = NULL
         WHERE id = OLD.reward_id AND status = 'RESERVED';
    END IF;
    RETURN OLD;
END $$;

CREATE FUNCTION fn_order_items_forbid_update() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION USING ERRCODE = 'AP002',
        MESSAGE = 'Las líneas de pedido no se editan: elimina la línea y vuelve a agregarla';
END $$;

-- 9.5.1 Lo que puede apartar cada quien (RF-PED-01, RF-PED-02.7, RF-PED-01.21, RF-PED-01.23)
-- Un pedido en efectivo o con la captura sin validar aparta stock sin que haya llegado dinero. Hay tres límites:
--   · Por cuenta: student_max_units en total, sumando todos sus pedidos abiertos. Quien todavía no ha retirado ninguna
--     compra, new_account_max_units.
--   · Entre todos los que no han retirado ninguna compra, invitados incluidos: unproven_stock_pct de cada producto del
--     carrito. Rige desde que unproven_cap_from_buyers clientes ya retiraron una compra ahí: el primer día todos son nuevos.
--     Dentro de eso, los invitados conservan su propio tope, guest_stock_pct.
--   · Nadie se lleva todo: person_stock_pct de lo que queda. De 10, una persona lleva hasta 6. Quedan 4, que son el 100 % para
--     la siguiente. Rige para todos y con cualquier medio de pago, y cuenta lo que esa persona ya tiene por retirar: si no, en
--     tres pedidos se llevaría los 10. Se redondea hacia arriba, porque si no la última unidad no se vendería nunca.
-- Los premios no cuentan. Lo pagado con TiendaCoin y lo ya validado, solo en el tercero.

-- Cuánto puede apartar todavía esa persona de cada producto de un carrito. Un límite vacío no se le aplica. Es la única
-- definición: la usan el catálogo, para avisar antes de que alguien transfiera, y el trigger de abajo. INTERNA.
-- Se llama por cada línea de cada pedido, así que cuenta de una sola vez lo de esa persona, no mira los pedidos de los demás si
-- su tope no rige, y no vuelve a planear la consulta en cada llamada. Va siempre por índice: el primer día la tabla está vacía, y un plan
-- hecho para cero pedidos se quedaría guardado mientras llegan los primeros miles.
CREATE FUNCTION fn_unpaid_limits(p_user_id uuid, p_cart_id uuid, p_product_id uuid DEFAULT NULL, p_order_id uuid DEFAULT NULL)
RETURNS TABLE (product_id uuid, stock int, account_max int, account_left int, shared_left int, guest_left int, person_left int)
LANGUAGE plpgsql STABLE SET plan_cache_mode = force_generic_plan SET enable_seqscan = off AS $$
#variable_conflict use_column
DECLARE
    v_new    boolean := p_user_id IS NULL OR NOT fn_has_money_purchase(p_user_id);
    v_guest  boolean := p_user_id IS NULL;
    v_max    int     := fn_setting_int(CASE WHEN p_user_id IS NULL THEN 'guest_max_units' ELSE 'student_max_units' END);
    v_person numeric := fn_setting_int('person_stock_pct') / 100.0;
    v_shared numeric;
    v_guests numeric;
    v_from   int;
    v_cap    boolean := FALSE;                           -- ¿ya hay a quién guardarle el resto del stock?
    v_open   uuid[];                                     -- los pedidos por retirar de esa persona
    v_mine   int;                                        -- cuántas unidades suyas están sin pagar, en cualquier carrito
    my_ids   uuid[]; my_units int[];                     -- lo suyo en este carrito, por producto
    new_ids  uuid[]; new_units int[]; guest_units int[]; -- lo de todas las cuentas nuevas y los invitados
BEGIN
    IF v_new THEN
        IF NOT v_guest THEN
            v_max := LEAST(v_max, fn_setting_int('new_account_max_units'));
        END IF;
        v_from := fn_setting_int('unproven_cap_from_buyers');
        v_cap := (SELECT count(*) FROM (SELECT DISTINCT y.user_id FROM orders y
                                         WHERE y.cart_id = p_cart_id AND y.user_id IS NOT NULL AND y.status = 'DELIVERED'
                                           AND y.payment_method IN ('CASH', 'DEUNA') AND y.total_amount > 0
                                         LIMIT v_from) b) >= v_from;
        v_shared := fn_setting_int('unproven_stock_pct') / 100.0;
        v_guests := fn_setting_int('guest_stock_pct') / 100.0;
    END IF;
    IF NOT v_guest THEN
        v_open := ARRAY(SELECT o.id FROM orders o
                         WHERE o.user_id = p_user_id AND o.status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED')
                           AND (o.pickup_until IS NULL OR o.pickup_until > now()));
    ELSIF p_order_id IS NOT NULL THEN
        v_open := ARRAY[p_order_id];                     -- de un invitado solo se conoce el pedido que está haciendo
    END IF;
    IF cardinality(v_open) > 0 THEN
        SELECT SUM(x.unpaid), array_agg(x.product_id) FILTER (WHERE x.here > 0), array_agg(x.here) FILTER (WHERE x.here > 0)
          INTO v_mine, my_ids, my_units
          FROM (SELECT oi.product_id, SUM(oi.quantity) FILTER (WHERE o.status <> 'VERIFIED')::int AS unpaid,
                       SUM(oi.quantity) FILTER (WHERE o.cart_id = p_cart_id)::int AS here
                  FROM orders o JOIN order_items oi ON oi.order_id = o.id JOIN products p ON p.id = oi.product_id
                 WHERE o.id = ANY (v_open) AND p.type = 'PHYSICAL' AND NOT oi.is_free_reward
                 GROUP BY oi.product_id) x;
    END IF;
    IF v_cap OR v_guest THEN
        SELECT array_agg(x.product_id), array_agg(x.units), array_agg(x.guests) INTO new_ids, new_units, guest_units
          FROM (SELECT oi.product_id, SUM(oi.quantity)::int AS units,
                       COALESCE(SUM(oi.quantity) FILTER (WHERE o.user_id IS NULL), 0)::int AS guests
                  FROM orders o JOIN order_items oi ON oi.order_id = o.id
                 WHERE o.cart_id = p_cart_id AND o.status IN ('PENDING_VERIFICATION', 'PENDING_CASH')
                   AND NOT oi.is_free_reward AND (p_product_id IS NULL OR oi.product_id = p_product_id)
                   -- la condición de fn_has_money_purchase, para todos los pedidos de una vez
                   AND NOT EXISTS (SELECT 1 FROM orders y WHERE y.user_id = o.user_id AND y.status = 'DELIVERED'
                                      AND y.payment_method IN ('CASH', 'DEUNA') AND y.total_amount > 0)
                 GROUP BY oi.product_id) x;
    END IF;
    RETURN QUERY
    SELECT ci.product_id, ci.stock, v_max, GREATEST(v_max - COALESCE(v_mine, 0), 0),
           CASE WHEN v_cap THEN GREATEST(ceil((ci.stock + h.units) * v_shared)::int - h.units, 0) END,
           CASE WHEN v_guest THEN GREATEST(ceil((ci.stock + h.units) * v_guests)::int - h.guests, 0) END,
           GREATEST(ceil((ci.stock + m.units) * v_person)::int - m.units, 0)
      FROM cart_inventory ci
     CROSS JOIN LATERAL (SELECT COALESCE(my_units[array_position(my_ids, ci.product_id)], 0) AS units) m
     CROSS JOIN LATERAL (SELECT COALESCE(new_units[array_position(new_ids, ci.product_id)], 0) AS units,
                                COALESCE(guest_units[array_position(new_ids, ci.product_id)], 0) AS guests) h
     WHERE ci.cart_id = p_cart_id AND (p_product_id IS NULL OR ci.product_id = p_product_id);
END $$;

-- Lo mismo para quien consulta el catálogo, en un solo número por producto.
CREATE FUNCTION fn_reservable_units(p_cart_id uuid) RETURNS TABLE (product_id uuid, units int)
LANGUAGE sql STABLE SECURITY DEFINER AS $$
  SELECT l.product_id, LEAST(l.stock, l.account_left, l.shared_left, l.guest_left, l.person_left)
    FROM fn_unpaid_limits(fn_app_user_id(), p_cart_id) l
$$;

-- Va antes que trg_order_items_before_insert, que descuenta el stock. Bloquea la cuenta y después la fila del inventario, el
-- mismo orden de todo el esquema: dos pedidos a la vez no pasan juntos el tope.
CREATE FUNCTION fn_order_items_unpaid_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    o      record;
    l      record;
    v_name text;
BEGIN
    IF NEW.is_free_reward OR NEW.reward_id IS NOT NULL THEN
        RETURN NEW;
    END IF;
    SELECT x.user_id, x.cart_id, x.status IN ('PENDING_VERIFICATION', 'PENDING_CASH') AS unpaid INTO o FROM orders x
     WHERE x.id = NEW.order_id AND x.cart_id IS NOT NULL;
    IF NOT FOUND THEN
        RETURN NEW;                                      -- le falta el horario y lo dice el siguiente
    END IF;
    SELECT name INTO v_name FROM products WHERE id = NEW.product_id AND type = 'PHYSICAL';
    IF NOT FOUND THEN
        RETURN NEW;
    END IF;
    PERFORM 1 FROM user_game_stats WHERE user_id = o.user_id FOR UPDATE;
    PERFORM 1 FROM cart_inventory WHERE cart_id = o.cart_id AND product_id = NEW.product_id FOR UPDATE;
    SELECT * INTO l FROM fn_unpaid_limits(o.user_id, o.cart_id, NEW.product_id, NEW.order_id);
    IF NOT FOUND OR l.stock < NEW.quantity THEN
        RETURN NEW;                                      -- no hay tantos: AP008, como a cualquiera
    END IF;
    IF NEW.quantity > l.person_left THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013',
            MESSAGE = CASE WHEN l.person_left = 0
                THEN format('Ya apartaste lo máximo de "%s": el resto queda para los demás', v_name)
                ELSE format('Puedes llevar hasta %s de "%s": el resto queda para los demás', l.person_left, v_name) END;
    END IF;
    IF NOT o.unpaid THEN
        RETURN NEW;
    END IF;
    IF o.user_id IS NOT NULL AND NEW.quantity > l.account_left THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013',
            MESSAGE = CASE WHEN l.account_max < fn_setting_int('student_max_units')
                THEN format('Hasta retirar tu primera compra puedes tener apartadas %s unidades', l.account_max)
                ELSE format('Puedes tener apartadas hasta %s unidades entre todos tus pedidos sin pagar', l.account_max) END;
    END IF;
    IF NEW.quantity > l.guest_left THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013',
            MESSAGE = format('Sin una cuenta no se pueden apartar más unidades de "%s" por ahora: pide menos o ingresa', v_name);
    END IF;
    IF NEW.quantity > l.shared_left THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013',
            MESSAGE = format('Por ahora no se pueden apartar más unidades de "%s": pide menos o cómpralo en el carrito', v_name);
    END IF;
    RETURN NEW;
END $$;

-- 9.6 Al confirmar la transacción: el pedido tiene líneas, el total cuadra y,
--     si se pagó con TC, el débito coincide con el total.
-- SECURITY DEFINER: corre al confirmar, cuando ya no hay contexto de la API; sin
-- él, RLS ocultaría los pedidos de invitados y la comprobación se saltaría.
CREATE FUNCTION fn_check_order_consistency() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    v_order_id uuid;
    v_total    numeric;
    v_method   payment_method_enum;
    v_sum      numeric;
    v_count    int;
    v_paid     numeric;
    v_coins    numeric;
    v_coin_sum numeric;
    v_new      boolean;
BEGIN
    IF TG_TABLE_NAME = 'orders' THEN
        v_order_id := NEW.id;
    ELSIF TG_OP = 'DELETE' THEN
        v_order_id := OLD.order_id;
    ELSE
        v_order_id := NEW.order_id;
    END IF;

    SELECT total_amount, total_coins, payment_method, created_at = now() INTO v_total, v_coins, v_method, v_new FROM orders WHERE id = v_order_id;
    -- Si el pedido nació en esta misma transacción, ya lo revisa una vez el trigger de orders: no hace
    -- falta repetirlo por cada línea.
    IF NOT FOUND OR (v_new AND TG_TABLE_NAME = 'order_items') THEN
        RETURN NULL;
    END IF;
    SELECT count(*), COALESCE(SUM(line_total) FILTER (WHERE NOT is_free_reward), 0), COALESCE(SUM(quantity * unit_coins), 0)
      INTO v_count, v_sum, v_coin_sum
      FROM order_items WHERE order_id = v_order_id;

    IF v_count = 0 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El pedido no tiene productos';
    END IF;
    IF v_sum <> v_total THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007',
            MESSAGE = format('total_amount (%s) no coincide con la suma del detalle (%s)', v_total, v_sum);
    END IF;
    IF v_method = 'STORE_COIN' THEN
        SELECT COALESCE(-SUM(amount), 0) INTO v_paid
          FROM coin_ledger WHERE order_id = v_order_id AND reason = 'ORDER_PAYMENT';
        IF v_paid <> v_coins OR v_coins <> v_coin_sum THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007',
                MESSAGE = format('El pago en TiendaCoin (%s) no coincide con el total (%s) o el detalle (%s)', v_paid, v_coins, v_coin_sum);
        END IF;
    END IF;
    RETURN NULL;
END $$;

-- Triggers de orders (el prefijo numérico fija el orden de ejecución).
CREATE TRIGGER trg_05_orders_guest_guard
    BEFORE INSERT ON orders
    FOR EACH ROW WHEN (NEW.user_id IS NULL)
    EXECUTE FUNCTION fn_orders_guest_guard();
CREATE TRIGGER trg_10_orders_before_insert
    BEFORE INSERT ON orders
    FOR EACH ROW EXECUTE FUNCTION fn_orders_before_insert();
CREATE TRIGGER trg_20_orders_receipt_hold
    BEFORE INSERT ON orders
    FOR EACH ROW WHEN (NEW.payment_method = 'DEUNA')
    EXECUTE FUNCTION fn_orders_receipt_hold();
CREATE TRIGGER trg_20_orders_free_cancel
    BEFORE INSERT ON orders
    FOR EACH ROW WHEN (NEW.payment_method IN ('CASH', 'STORE_COIN'))
    EXECUTE FUNCTION fn_orders_free_cancel();
CREATE TRIGGER trg_10_orders_before_update
    BEFORE UPDATE ON orders
    FOR EACH ROW EXECUTE FUNCTION fn_orders_before_update();
CREATE TRIGGER trg_90_orders_touch
    BEFORE UPDATE ON orders
    FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();
CREATE TRIGGER trg_orders_after_insert
    AFTER INSERT ON orders
    FOR EACH ROW EXECUTE FUNCTION fn_orders_after_status_change();
-- WHEN en lugar de "UPDATE OF status": también dispara si el estado lo cambió
-- un trigger BEFORE (p. ej. la entrega automática de un pedido digital).
CREATE TRIGGER trg_orders_after_fake_receipt
    AFTER UPDATE ON orders
    FOR EACH ROW WHEN (NEW.receipt_is_fake AND NOT OLD.receipt_is_fake)
    EXECUTE FUNCTION fn_orders_after_fake_receipt();
CREATE TRIGGER trg_orders_after_fake_cleared
    AFTER UPDATE ON orders
    FOR EACH ROW WHEN (OLD.receipt_is_fake AND NOT NEW.receipt_is_fake)
    EXECUTE FUNCTION fn_orders_after_fake_cleared();
CREATE TRIGGER trg_orders_after_refund
    AFTER UPDATE ON orders
    FOR EACH ROW WHEN (OLD.refund_method IS NULL AND NEW.refund_method = 'STORE_COIN')
    EXECUTE FUNCTION fn_orders_after_refund();
CREATE TRIGGER trg_orders_after_status
    AFTER UPDATE ON orders
    FOR EACH ROW WHEN (OLD.status IS DISTINCT FROM NEW.status)
    EXECUTE FUNCTION fn_orders_after_status_change();
CREATE CONSTRAINT TRIGGER trg_orders_consistency
    AFTER INSERT OR UPDATE OF total_amount ON orders
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION fn_check_order_consistency();
CREATE TRIGGER trg_orders_no_delete
    BEFORE DELETE ON orders
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();

CREATE TRIGGER trg_05_order_items_unpaid_guard
    BEFORE INSERT ON order_items
    FOR EACH ROW EXECUTE FUNCTION fn_order_items_unpaid_guard();
CREATE TRIGGER trg_order_items_before_insert
    BEFORE INSERT ON order_items
    FOR EACH ROW EXECUTE FUNCTION fn_order_items_before_insert();
CREATE TRIGGER trg_order_items_before_delete
    BEFORE DELETE ON order_items
    FOR EACH ROW EXECUTE FUNCTION fn_order_items_before_delete();
CREATE TRIGGER trg_order_items_no_update
    BEFORE UPDATE ON order_items
    FOR EACH ROW EXECUTE FUNCTION fn_order_items_forbid_update();
CREATE CONSTRAINT TRIGGER trg_order_items_consistency
    AFTER INSERT OR DELETE ON order_items
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION fn_check_order_consistency();

CREATE TRIGGER trg_order_status_history_immutable
    BEFORE UPDATE OR DELETE ON order_status_history
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();

-- 9.7 Premios físicos: máquina de estados (un premio reclamado no revive).
CREATE FUNCTION fn_user_rewards_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.user_id <> OLD.user_id OR NEW.product_id <> OLD.product_id OR NEW.source <> OLD.source
       OR NEW.grant_key IS DISTINCT FROM OLD.grant_key OR NEW.created_at <> OLD.created_at
       OR (NEW.expires_at IS DISTINCT FROM OLD.expires_at
           AND NOT (NEW.expires_at > COALESCE(OLD.expires_at, '-infinity') AND OLD.status IN ('AVAILABLE', 'EXPIRED'))) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Datos del premio inmutables (solo se puede extender su plazo)';
    END IF;
    IF NEW.status <> OLD.status AND NOT (
           (OLD.status = 'AVAILABLE' AND NEW.status IN ('RESERVED', 'EXPIRED'))
        OR (OLD.status = 'RESERVED'  AND NEW.status IN ('AVAILABLE', 'CLAIMED', 'EXPIRED'))
        OR (OLD.status = 'EXPIRED'   AND NEW.status = 'AVAILABLE' AND NEW.expires_at > now())) THEN   -- plazo nuevo del ADMIN
        RAISE EXCEPTION USING ERRCODE = 'AP002',
            MESSAGE = format('Un premio %s no puede pasar a %s', OLD.status, NEW.status);
    END IF;
    IF NEW.status = 'CLAIMED' AND NEW.claimed_order_id IS DISTINCT FROM OLD.claimed_order_id THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'El premio se reclama en el pedido que lo reservó';
    END IF;
    NEW.updated_at := now();
    RETURN NEW;
END $$;

CREATE TRIGGER trg_10_user_rewards_guard
    BEFORE UPDATE ON user_rewards
    FOR EACH ROW EXECUTE FUNCTION fn_user_rewards_guard();

-- 9.8 API: crear un pedido completo en una sola llamada (calcula el total).
--     p_items con dinero:     [{"product_id": "...", "quantity": 2, "unit_price": 0.75}, {"reward_id": "..."}]
--             con TiendaCoin: [{"product_id": "...", "promotion_id": "...", "unit_coins": 0.50}]
--     Es obligatorio mandar el precio que VIO el cliente, en dólares o en monedas según
--     cómo paga: si ya no es el vigente, el pedido se rechaza con AP007 y el precio nuevo.
--     El cliente es el actor (app.user_id) y debe ser un estudiante; sin actor, es
--     un invitado, que solo paga por DeUna y no da datos. Nadie pide en nombre de otro.
--     Con STORE_COIN el TC se debita al crear; si no hay físicos, se entrega ya.
--     p_request_key hace el pedido idempotente, también para invitados: si la PWA
--     reintenta por mala señal, recibe el mismo pedido y no se cobra dos veces.
CREATE FUNCTION fn_create_order(
    p_payment_method    payment_method_enum,
    p_items             jsonb,
    p_request_key       text,
    p_schedule_id       uuid    DEFAULT NULL,
    p_service_date      date    DEFAULT NULL,
    p_receipt_image_url text    DEFAULT NULL,
    p_receipt_sha256    text    DEFAULT NULL
) RETURNS orders
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    v_order orders%ROWTYPE;
    v_total numeric(10, 2) := 0;
    v_coins numeric(18, 6) := 0;
    v_coin  boolean := p_payment_method = 'STORE_COIN';
    v_price numeric;
    v_qty   int;
    v_user  uuid := fn_app_user_id();
    v_units int  := 0;
    v_only  text;                                        -- lo que un invitado ve, pero solo se compra con una cuenta
    it      jsonb;
BEGIN
    IF p_items IS NULL OR jsonb_typeof(p_items) <> 'array' OR jsonb_array_length(p_items) = 0 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El pedido debe tener al menos un producto';
    END IF;
    IF jsonb_array_length(p_items) > 30 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Un pedido admite hasta 30 líneas';
    END IF;
    IF p_request_key IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Falta la clave de la solicitud (request_key)';
    END IF;

    -- Quién pide: un estudiante con su sesión, o un invitado sin sesión.
    -- Una cuenta inactiva o bloqueada la rechaza después el trigger del pedido (AP003).
    IF v_user IS NOT NULL AND NOT EXISTS (SELECT 1 FROM users WHERE id = v_user AND role = 'STUDENT') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Solo un estudiante pide con su cuenta; un invitado pide sin sesión';
    END IF;
    IF v_user IS NULL AND length(p_request_key) < 16 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'La clave de la solicitud de un invitado debe ser un secreto de 16 caracteres o más';
    END IF;
    -- Las promociones y los productos especiales también se le muestran a un invitado, pero se pagan solo con TiendaCoin, que se gana y
    -- se guarda en una cuenta. Va antes de mirar el medio de pago y el precio: así la PWA lo lleva a crearla (RF-PED-02.11, RN-78).
    IF v_user IS NULL THEN
        SELECT COALESCE(p.name, 'esta promoción') INTO v_only
          FROM jsonb_array_elements(p_items) e LEFT JOIN products p ON p.id = (e.value ->> 'product_id')::uuid
         WHERE e.value ->> 'promotion_id' IS NOT NULL OR p.is_special OR p.requires_promotion LIMIT 1;
        IF FOUND THEN
            RAISE EXCEPTION USING ERRCODE = 'AP022',
                MESSAGE = format('Crea una cuenta para comprar "%s": solo se paga con %s, que ganas con tus compras', v_only, fn_coin_name());
        END IF;
    END IF;

    -- Idempotencia: la misma clave del mismo cliente devuelve el pedido ya creado.
    PERFORM pg_advisory_xact_lock(hashtextextended('order-key:' || COALESCE(v_user::text, 'guest') || ':' || p_request_key, 0));
    SELECT * INTO v_order FROM orders
     WHERE request_key = p_request_key AND (user_id = v_user OR (v_user IS NULL AND user_id IS NULL));
    IF FOUND THEN
        RETURN v_order;
    END IF;

    FOR it IN SELECT value FROM jsonb_array_elements(p_items) LOOP
        CONTINUE WHEN it ->> 'reward_id' IS NOT NULL;
        v_price := fn_line_unit_price((it ->> 'product_id')::uuid, (it ->> 'promotion_id')::uuid);
        IF v_price IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Producto o promoción inexistente en el pedido';
        END IF;
        IF it ->> (CASE WHEN v_coin THEN 'unit_coins' ELSE 'unit_price' END) IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007',
                MESSAGE = format('Falta el precio que vio el cliente (%s)', CASE WHEN v_coin THEN 'unit_coins' ELSE 'unit_price' END);
        END IF;
        v_qty := COALESCE((it ->> 'quantity')::int, 1);
        IF v_qty NOT BETWEEN 1 AND 50 THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'La cantidad por línea va de 1 a 50';
        END IF;
        v_total := v_total + v_price * v_qty;
        v_units := v_units + v_qty;
        IF v_coin THEN
            v_coins := v_coins + fn_line_unit_coins((it ->> 'product_id')::uuid, (it ->> 'promotion_id')::uuid) * v_qty;
        END IF;
    END LOOP;

    -- Nadie acapara el stock con una captura falsa o un efectivo que no piensa retirar. A los
    -- invitados, además, Java los limita por IP.
    IF v_user IS NULL AND v_units > fn_setting_int('guest_max_units') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013',
            MESSAGE = format('Un invitado puede pedir hasta %s unidades; con una cuenta, más', fn_setting_int('guest_max_units'));
    ELSIF v_user IS NOT NULL AND v_units > fn_setting_int('student_max_units') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = format('Un pedido admite hasta %s unidades', fn_setting_int('student_max_units'));
    END IF;

    -- Confirmación reforzada (PIN) para pagos grandes con TiendaCoin.
    IF v_coin AND v_user IS NOT NULL AND v_coins > fn_setting_numeric('wallet_pin_threshold_tc') THEN
        PERFORM fn_assert_step_up(v_user);
    END IF;

    INSERT INTO orders (user_id, schedule_id, service_date, total_amount, total_coins,
                        payment_method, receipt_image_url, receipt_sha256, request_key)
    VALUES (v_user, p_schedule_id, COALESCE(p_service_date, fn_local_today()), v_total, CASE WHEN v_coin THEN v_coins END,
            p_payment_method, p_receipt_image_url, lower(p_receipt_sha256), p_request_key)
    RETURNING * INTO v_order;

    PERFORM fn_lock_editions(ARRAY(SELECT (e.value ->> 'product_id')::uuid FROM jsonb_array_elements(p_items) e));
    -- Las líneas se reservan siempre en orden de producto: dos pedidos con los mismos productos
    -- en distinto orden esperan su turno en vez de bloquearse entre sí (40P01).
    FOR it IN SELECT e.value FROM jsonb_array_elements(p_items) e
              ORDER BY COALESCE((SELECT r.product_id FROM user_rewards r WHERE r.id = (e.value ->> 'reward_id')::uuid),
                                (e.value ->> 'product_id')::uuid), e.value ->> 'promotion_id', e.value ->> 'reward_id'
    LOOP
        PERFORM fn_insert_order_item(v_order.id, v_user, it);
    END LOOP;

    IF p_payment_method = 'STORE_COIN' AND NOT EXISTS (
           SELECT 1 FROM order_items oi JOIN products p ON p.id = oi.product_id
            WHERE oi.order_id = v_order.id AND p.type = 'PHYSICAL') THEN
        UPDATE orders SET status = 'DELIVERED' WHERE id = v_order.id RETURNING * INTO v_order;
    END IF;
    RETURN v_order;
END $$;

-- Inserta una línea (producto, promoción o premio). El trigger de order_items
-- comprueba el precio, los cupos y el stock; aquí, la cantidad. INTERNA.
CREATE FUNCTION fn_insert_order_item(p_order_id uuid, p_user_id uuid, p_item jsonb) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    IF p_item ->> 'reward_id' IS NOT NULL THEN
        INSERT INTO order_items (order_id, product_id, quantity, is_free_reward, reward_id)
        SELECT p_order_id, r.product_id, 1, TRUE, r.id
          FROM user_rewards r WHERE r.id = (p_item ->> 'reward_id')::uuid AND r.user_id = p_user_id;
        IF NOT FOUND THEN
            RAISE EXCEPTION USING ERRCODE = 'AP011', MESSAGE = 'El premio no existe';
        END IF;
    ELSE
        IF COALESCE((p_item ->> 'quantity')::int, 1) NOT BETWEEN 1 AND 50 THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'La cantidad por línea va de 1 a 50';
        END IF;
        INSERT INTO order_items (order_id, product_id, quantity, unit_price, unit_coins, promotion_id)
        VALUES (p_order_id, (p_item ->> 'product_id')::uuid, COALESCE((p_item ->> 'quantity')::int, 1),
                (p_item ->> 'unit_price')::numeric, (p_item ->> 'unit_coins')::numeric, (p_item ->> 'promotion_id')::uuid);
    END IF;
END $$;

-- 9.8.1 API de transiciones. La aplicación NO tiene UPDATE sobre orders: el estado
--       solo cambia aquí, y quién actuó sale de app.user_id. Devuelven un resumen
--       (order_ticket) sin datos personales ni códigos, porque también lo recibe el vendedor.
CREATE TYPE order_ticket AS (
    order_id uuid, order_code varchar, status order_status_enum, total_amount numeric, total_coins numeric, payment_method payment_method_enum
);

-- Pedido al que pertenece un QR o un código secreto (este, solo entre los abiertos). INTERNA.
CREATE FUNCTION fn_order_by_code(p_code text) RETURNS uuid
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (
    SELECT COALESCE((SELECT id FROM orders WHERE qr_token = trim(p_code)),
                    (SELECT id FROM orders WHERE pickup_code = upper(trim(p_code))
                        AND status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED'))));
END $$;

CREATE FUNCTION fn_order_ticket(p_order_id uuid) RETURNS order_ticket
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (
    SELECT ROW(id, order_code, status, total_amount, total_coins, payment_method)::order_ticket FROM orders WHERE id = p_order_id);
END $$;

-- Número de transacción DeUna tal como se guarda, o un error que se entiende. INTERNA.
CREATE FUNCTION fn_deuna_reference(p_reference text) RETURNS text
LANGUAGE plpgsql IMMUTABLE AS $$
DECLARE v text := NULLIF(trim(p_reference), '');
BEGIN
    IF length(v) > 40 OR v !~ '[A-Za-z0-9]' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Escribe el número de transacción de DeUna: letras y números, hasta 40 caracteres';
    END IF;
    RETURN v;
END $$;

-- La captura (RF-PAG-01.16 a RF-PAG-01.21) ------------------------------------
-- El pedido del que habla quien envía una captura, ya bloqueado: el estudiante, con su sesión; el invitado, con su QR. INTERNA.
CREATE FUNCTION fn_receipt_order(p_order_id uuid, p_qr_token text) RETURNS orders
LANGUAGE plpgsql AS $$
DECLARE o orders%ROWTYPE; v_actor uuid := fn_app_user_id();
BEGIN
    IF v_actor IS NULL THEN
        SELECT * INTO o FROM orders WHERE user_id IS NULL AND qr_token = trim(p_qr_token) FOR UPDATE;
    ELSE
        SELECT * INTO o FROM orders WHERE user_id = v_actor AND id = p_order_id FOR UPDATE;
    END IF;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'No encontramos ese pedido entre los tuyos';
    END IF;
    IF v_actor IS NOT NULL THEN
        PERFORM fn_lock_accounts(ARRAY[v_actor]);            -- si la cuenta se está eliminando, espera y la ve cerrada
        PERFORM fn_assert_self(v_actor);
    END IF;
    RETURN o;
END $$;

-- ¿Se recibe esa captura? Falso si es la misma que ya está guardada, porque el cliente reintentó. INTERNA.
CREATE FUNCTION fn_receipt_accepted(o orders, p_receipt_sha256 text) RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
BEGIN
    IF o.payment_method <> 'DEUNA' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = format('El pedido %s no se paga por transferencia', o.order_code);
    END IF;
    IF o.receipt_sha256 = lower(p_receipt_sha256) THEN
        RETURN FALSE;
    ELSIF fn_receipt_can_change(o) THEN
        RETURN TRUE;                                     -- la cambia
    ELSIF o.receipt_sha256 IS NOT NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = format('Ya recibimos la captura del pedido %s', o.order_code);
    END IF;
    IF NOT fn_awaits_receipt(o) AND o.cancelled_at < now() - make_interval(days => fn_setting_int('late_receipt_days')) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP012',
            MESSAGE = format('El pedido %s se anuló hace mucho: si transferiste, habla con el administrador', o.order_code);
    END IF;
    RETURN TRUE;
END $$;

-- Antes de guardar la imagen en Cloudinary: si no se va a recibir, no se sube.
CREATE FUNCTION fn_receipt_expected(p_receipt_sha256 text, p_order_id uuid DEFAULT NULL, p_qr_token text DEFAULT NULL) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    RETURN fn_receipt_accepted(fn_receipt_order(p_order_id, p_qr_token), p_receipt_sha256);
END $$;

-- Guarda la captura y el número de transacción. Con el apartado vigente, el pedido pasa a la cola del ADMIN. Si ya venció, el
-- pedido no revive, porque su producto pudo venderse: queda en devoluciones por revisar (is_late), con la captura como prueba.
-- Un número ya validado en otro pedido no la rechaza: se guarda y se señala, igual que uno repetido, porque el equivocado puede
-- ser el otro pedido y solo el ADMIN lo ve en su cuenta. Validar dos con el mismo número es imposible (uq_orders_deuna_reference, RN-11).
-- Una captura equivocada se cambia una sola vez, en los primeros minutos; también sirve para corregir solo el número. La anterior se
-- borra de Cloudinary enseguida; si no responde, queda anotada y se reintenta cada minuto. Su huella se libera: esa imagen pudo ser
-- la de otro pedido suyo.
CREATE FUNCTION fn_submit_deuna_receipt(p_receipt_image_url text, p_receipt_sha256 text, p_reference text,
                                        p_order_id uuid DEFAULT NULL, p_qr_token text DEFAULT NULL)
RETURNS TABLE (order_id uuid, receipt_image_url text, is_late boolean, discarded_url text)
LANGUAGE plpgsql SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE
    o         orders%ROWTYPE := fn_receipt_order(p_order_id, p_qr_token);
    v_ref     text           := fn_deuna_reference(p_reference);
    v_minutes int            := fn_setting_int('receipt_retry_minutes');
    v_new     boolean        := fn_receipt_accepted(o, p_receipt_sha256);
    v_change  boolean        := o.receipt_sha256 IS NOT NULL AND (v_new OR (fn_receipt_can_change(o) AND v_ref IS DISTINCT FROM o.claimed_reference));
BEGIN
    IF (v_new OR v_change) AND (v_ref IS NULL OR p_receipt_sha256 IS NULL OR (v_new AND p_receipt_image_url IS NULL)) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Envía la captura y el número de transacción que muestra DeUna';
    END IF;
    IF v_change THEN
        -- Cuándo llegó no cambia: su lugar en la cola es el de la primera.
        PERFORM fn_audit_security('RECEIPT_REPLACED', o.user_id, jsonb_build_object('order', o.order_code, 'previous_sha256', o.receipt_sha256,
                                                                                    'previous_reference', o.claimed_reference));
        UPDATE orders SET receipt_image_url = CASE WHEN v_new THEN p_receipt_image_url ELSE o.receipt_image_url END,
               receipt_sha256 = lower(p_receipt_sha256), claimed_reference = v_ref, receipt_retry_until = NULL,
               discarded_receipt_url = CASE WHEN v_new THEN o.receipt_image_url END
         WHERE id = o.id RETURNING * INTO o;
    ELSIF v_new THEN
        UPDATE orders SET receipt_image_url = p_receipt_image_url, receipt_sha256 = lower(p_receipt_sha256), receipt_sent_at = now(),
               claimed_reference = v_ref,
               receipt_retry_until = CASE WHEN o.status = 'PENDING_VERIFICATION' AND v_minutes > 0 THEN now() + make_interval(mins => v_minutes) END
         WHERE id = o.id RETURNING * INTO o;
    END IF;
    RETURN QUERY SELECT o.id, o.receipt_image_url, COALESCE(o.receipt_sent_at > o.cancelled_at, FALSE), o.discarded_receipt_url;
END $$;

-- Cloudinary ya la borró. La dirección lleva un número al azar que nadie más conoce: es lo que prueba de cuál se habla.
CREATE FUNCTION fn_forget_discarded_receipt(p_order_id uuid, p_url text) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    UPDATE orders SET discarded_receipt_url = NULL WHERE id = p_order_id AND discarded_receipt_url = p_url;
END $$;

-- Las que Cloudinary no confirmó. No espera a quien está enviando una en ese instante.
CREATE FUNCTION fn_admin_discarded_receipts(p_limit int DEFAULT 50) RETURNS TABLE (order_id uuid, url text)
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
BEGIN
    IF fn_app_user_id() IS NOT NULL THEN
        PERFORM fn_assert_actor_role('ADMIN');
    END IF;
    RETURN QUERY SELECT o.id, o.discarded_receipt_url FROM orders o WHERE o.discarded_receipt_url IS NOT NULL ORDER BY o.id LIMIT p_limit;
END $$;

-- Cuántas capturas esperan y cuántas son urgentes: llevan receipt_alert_minutes y su turno ya empezó o empieza en 2 horas. Las
-- mismas que el ADMIN ve en la cola: la que todavía se puede cambiar no espera a nadie.
CREATE FUNCTION fn_receipts_waiting() RETURNS TABLE (waiting int, oldest_minutes int, urgent int)
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
BEGIN
    IF fn_app_user_id() IS NOT NULL THEN
        PERFORM fn_assert_actor_role('ADMIN');
    END IF;
    RETURN QUERY
    SELECT count(*)::int, COALESCE((extract(epoch FROM now() - min(o.receipt_sent_at)) / 60)::int, 0),
           count(*) FILTER (WHERE fn_setting_int('receipt_alert_minutes') > 0
                              AND o.receipt_sent_at <= now() - make_interval(mins => fn_setting_int('receipt_alert_minutes'))
                              AND (s.id IS NULL OR (o.service_date + s.start_time) AT TIME ZONE fn_app_tz() <= now() + interval '2 hours'))::int
      FROM orders o LEFT JOIN schedules s ON s.id = o.schedule_id
     WHERE o.status = 'PENDING_VERIFICATION' AND o.receipt_sha256 IS NOT NULL AND NOT fn_receipt_can_change(o);
END $$;

-- Validar (con el número de transacción) o rechazar un comprobante DeUna que ya llegó. Solo ADMIN. Rechazar cuenta como comprobante
-- falso; con p_fake = FALSE no (foto equivocada o borrosa). Validar avisa con AP021 si el número no es el que escribió ese cliente, o si
-- otro pedido dice ese mismo: hay que confirmarlo (RF-PAG-01.22). Uno ya validado en otro pedido se rechaza siempre.
CREATE FUNCTION fn_validate_deuna_payment(p_order_id uuid, p_deuna_reference text, p_confirmed boolean DEFAULT FALSE) RETURNS order_ticket
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE o orders%ROWTYPE; v_ref text := fn_deuna_reference(p_deuna_reference); v_other text;
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    SELECT * INTO o FROM orders WHERE id = p_order_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El pedido no existe';
    END IF;
    IF o.status <> 'PENDING_VERIFICATION' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = format('El pedido %s ya no está por validar (%s)', o.order_code, o.status);
    END IF;
    IF o.receipt_sha256 IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = format('El cliente del pedido %s todavía no envía su captura', o.order_code);
    END IF;
    IF fn_receipt_can_change(o) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = format('El cliente del pedido %s todavía puede cambiar su captura: espera un momento', o.order_code);
    END IF;
    IF NOT COALESCE(p_confirmed, FALSE) THEN
        SELECT string_agg(x.order_code, ', ' ORDER BY x.created_at) INTO v_other FROM orders x
         WHERE x.id <> o.id AND fn_reference_key(x.claimed_reference) = fn_reference_key(v_ref) AND x.deuna_reference IS NULL
           AND (x.status = 'PENDING_VERIFICATION' OR fn_refund_pending(x));
        IF v_other IS NOT NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP021',
                MESSAGE = format('Ese número también lo escribió otro pedido (%s): confirma que el pago es de %s', v_other, o.order_code);
        ELSIF fn_reference_key(o.claimed_reference) <> fn_reference_key(v_ref) THEN
            RAISE EXCEPTION USING ERRCODE = 'AP021',
                MESSAGE = format('El cliente de %s escribió el número %s, no %s: confirma que es su pago', o.order_code, o.claimed_reference, v_ref);
        END IF;
    END IF;
    PERFORM fn_lock_order_accounts(o.user_id);
    PERFORM fn_lock_editions(ARRAY(SELECT product_id FROM order_items WHERE order_id = o.id));
    UPDATE orders SET status = 'VERIFIED', deuna_reference = v_ref WHERE id = p_order_id;
    RETURN fn_order_ticket(p_order_id);
END $$;

CREATE FUNCTION fn_reject_deuna_receipt(p_order_id uuid, p_fake boolean DEFAULT TRUE) RETURNS order_ticket
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE o orders%ROWTYPE;
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    SELECT * INTO o FROM orders WHERE id = p_order_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El pedido no existe';
    END IF;
    IF o.status <> 'PENDING_VERIFICATION' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = format('El pedido %s ya no está por validar (%s)', o.order_code, o.status);
    END IF;
    IF o.receipt_sha256 IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = format('El cliente del pedido %s todavía no envía su captura', o.order_code);
    END IF;
    IF fn_receipt_can_change(o) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = format('El cliente del pedido %s todavía puede cambiar su captura: espera un momento', o.order_code);
    END IF;
    -- Un comprobante falso marca la cuenta y además devuelve stock: la cuenta va antes (8.6).
    PERFORM fn_lock_accounts(ARRAY[o.user_id]);
    UPDATE orders SET status = 'CANCELLED', cancel_reason = 'INVALID_RECEIPT', receipt_is_fake = COALESCE(p_fake, TRUE) WHERE id = p_order_id;
    RETURN fn_order_ticket(p_order_id);
END $$;

-- Corregir una validación equivocada (RF-PAG-01.23). Con p_reference, el pago sí era suyo y solo cambia el número. Sin él, el dinero era
-- de otro: el pedido vuelve a la cola, con una hora por lo menos para resolverlo, y uno ya anulado deja de figurar como pagado. Lo que
-- ya se entregó no vuelve: solo se corrige su número.
CREATE FUNCTION fn_admin_fix_validation(p_order_id uuid, p_note text, p_reference text DEFAULT NULL) RETURNS order_ticket
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE o orders%ROWTYPE; v_ref text := fn_deuna_reference(p_reference);
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    PERFORM fn_assert_recent_login('corregir una validación');
    SELECT * INTO o FROM orders WHERE id = p_order_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El pedido no existe';
    END IF;
    IF o.payment_method <> 'DEUNA' OR o.validated_at IS NULL OR o.deuna_reference IS NULL OR o.refunded_at IS NOT NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = format('El pedido %s no tiene una validación por corregir', o.order_code);
    END IF;
    IF NULLIF(trim(p_note), '') IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Escribe qué comprobaste antes de corregir la validación';
    END IF;
    IF v_ref IS NULL AND o.status = 'DELIVERED' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = format('El pedido %s ya se entregó: escribe el número de su propio pago', o.order_code);
    END IF;
    IF v_ref IS NOT NULL THEN
        UPDATE orders SET deuna_reference = v_ref, validation_fixed_at = clock_timestamp() WHERE id = o.id;
    ELSE
        UPDATE orders SET deuna_reference = NULL, validated_by = NULL, validated_at = NULL, validation_fixed_at = clock_timestamp(),
               status = CASE WHEN o.status = 'VERIFIED' THEN 'PENDING_VERIFICATION' ELSE o.status END,
               pickup_until = CASE WHEN o.status = 'VERIFIED' AND o.schedule_id IS NOT NULL
                                   THEN GREATEST(fn_pickup_until(o.schedule_id, o.service_date, 'PENDING_VERIFICATION'), now() + interval '1 hour')
                                   ELSE o.pickup_until END
         WHERE id = o.id;
    END IF;
    PERFORM fn_audit_security('VALIDATION_FIXED', o.user_id,
                              jsonb_strip_nulls(jsonb_build_object('order', o.order_code, 'previous_reference', o.deuna_reference,
                                                                   'reference', v_ref, 'note', left(trim(p_note), 300))));
    RETURN fn_order_ticket(o.id);
END $$;

-- ¿Otro pedido dice ese mismo número? Dentro de una función del propietario se usa el índice idx_orders_claimed_reference; en la vista,
-- con RLS, PostgreSQL recorrería todos los pedidos por cada captura (RNF-REN-06).
CREATE FUNCTION fn_admin_reference_repeated(p_order_id uuid, p_reference text) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
BEGIN
    RETURN EXISTS (SELECT 1 FROM orders x WHERE x.id <> p_order_id AND fn_reference_key(x.claimed_reference) = fn_reference_key(p_reference))
        OR EXISTS (SELECT 1 FROM orders x WHERE x.id <> p_order_id AND fn_reference_key(x.deuna_reference) = fn_reference_key(p_reference));
END $$;

-- Carrito que entrega: el del pedido o, si ya está pagado, cualquier otro que atienda hoy
-- esa escuela. Entre los del actor, primero el que está en turno. INTERNA.
CREATE FUNCTION fn_dispatch_cart(p_order_id uuid, p_cart_id uuid DEFAULT NULL) RETURNS uuid
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (
    SELECT x.cart_id
      FROM orders o
      CROSS JOIN LATERAL (
          SELECT o.cart_id, FALSE AS on_turn, TRUE AS own
          UNION ALL
          SELECT s.cart_id, (now() AT TIME ZONE fn_app_tz())::time BETWEEN s.start_time AND s.end_time, s.cart_id = o.cart_id
            FROM schedules s
           WHERE s.location_id = o.location_id AND (s.cart_id = o.cart_id OR o.payment_method <> 'CASH')
             AND fn_schedule_serves(s.id, fn_local_today())
      ) x
     WHERE o.id = p_order_id AND (p_cart_id IS NULL OR x.cart_id = p_cart_id) AND fn_app_operates_cart(x.cart_id)
     ORDER BY x.on_turn DESC, x.own DESC
     LIMIT 1);
END $$;

-- Despacho por id (desde el panel) o por el código que muestra el cliente: su QR o su código secreto. Toda compra se entrega con su
-- código, también en efectivo (RF-DSP-01.11, RN-71): así nadie recibe, ni suma puntos y monedas, por el pedido de otro. La cédula solo
-- sirve para encontrarlo.
--   · Efectivo: en su carrito, el día del retiro y con la caja abierta.
--   · Pagado: en cualquier carrito de la escuela, desde su turno hasta pickup_until. Si lo
--     entrega otro carrito, el stock reservado vuelve al original y sale del que entrega.
-- Un administrador puede entregar fuera de fecha y sin código, por ejemplo si el cliente perdió su teléfono, y queda en la bitácora.
CREATE FUNCTION fn_dispatch_order(p_order_id uuid DEFAULT NULL, p_code text DEFAULT NULL, p_cart_id uuid DEFAULT NULL)
RETURNS order_ticket
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    o       orders%ROWTYPE;
    v_actor uuid    := fn_assert_actor_role('VENDOR', 'ADMIN');
    v_admin boolean := fn_user_has_role(v_actor, 'ADMIN');
    v_code  text    := NULLIF(trim(p_code), '');
    v_id    uuid    := COALESCE(p_order_id, fn_order_by_code(p_code));
    v_cart  uuid;
    v_start timestamptz;
    v_paid  boolean;                                     -- no queda nada por cobrar
BEGIN
    SELECT * INTO o FROM orders WHERE id = v_id FOR UPDATE;
    IF NOT FOUND OR (v_code IS NOT NULL AND v_code <> o.qr_token AND upper(v_code) <> o.pickup_code) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'No hay un pedido con ese código';
    END IF;
    IF o.schedule_id IS NOT NULL THEN
        v_cart := fn_dispatch_cart(o.id, p_cart_id);
        IF v_cart IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Ese pedido es de otro carrito';
        END IF;
    ELSIF NOT v_admin THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Ese pedido no se retira en un carrito';
    END IF;
    IF o.status NOT IN ('VERIFIED', 'PENDING_CASH') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = format('El pedido %s no está por entregar (%s)', o.order_code, o.status);
    END IF;
    v_paid := NOT (o.payment_method = 'CASH' AND o.total_amount > 0);
    IF NOT v_admin THEN
        IF v_code IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Pide al cliente su QR o su código secreto';
        END IF;
        SELECT (o.service_date + start_time) AT TIME ZONE fn_app_tz() INTO v_start FROM schedules WHERE id = o.schedule_id;
        IF o.service_date > fn_local_today() OR (v_cart <> o.cart_id AND v_start > now()) THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007',
                MESSAGE = format('El pedido %s se entrega desde el %s', o.order_code, to_char(v_start AT TIME ZONE fn_app_tz(), 'DD/MM/YYYY HH24:MI'));
        END IF;
        IF o.pickup_until <= now() THEN
            RAISE EXCEPTION USING ERRCODE = 'AP012',
                MESSAGE = format('El plazo de retiro venció el %s: lo resuelve el administrador',
                                 to_char(o.pickup_until AT TIME ZONE fn_app_tz(), 'DD/MM/YYYY HH24:MI'));
        END IF;
    END IF;
    PERFORM fn_lock_order_accounts(o.user_id);
    PERFORM fn_lock_editions(ARRAY(SELECT product_id FROM order_items WHERE order_id = o.id));
    IF NOT v_paid THEN
        PERFORM 1 FROM cash_sessions
          WHERE schedule_id = o.schedule_id AND service_date = o.service_date AND closed_at IS NULL FOR SHARE;
        IF NOT FOUND THEN
            RAISE EXCEPTION USING ERRCODE = 'AP012', MESSAGE = 'Abre la caja del turno antes de cobrar en efectivo';
        END IF;
    END IF;
    IF v_cart <> o.cart_id THEN
        INSERT INTO inventory_movements (cart_id, product_id, delta, reason, order_id, note)
        SELECT m.cart_id, i.product_id, m.sign * i.units, m.reason, o.id, m.note
          FROM (SELECT oi.product_id, SUM(oi.quantity)::int AS units
                  FROM order_items oi JOIN products p ON p.id = oi.product_id
                 WHERE oi.order_id = o.id AND p.type = 'PHYSICAL' GROUP BY oi.product_id) i
          CROSS JOIN (VALUES (o.cart_id, 1, 'ORDER_RELEASED'::inventory_reason_enum, 'Lo entrega otro carrito'),
                             (v_cart, -1, 'ORDER_RESERVED', 'Entrega un pedido de otro carrito')) m(cart_id, sign, reason, note)
         ORDER BY m.cart_id, i.product_id;
    END IF;
    UPDATE orders SET status = 'DELIVERED', dispatch_cart_id = v_cart WHERE id = o.id;
    IF v_code IS NULL THEN                               -- solo un administrador llega aquí: queda quién fue
        PERFORM fn_audit_security('DISPATCHED_WITHOUT_CODE', NULL, jsonb_build_object('order_code', o.order_code));
    END IF;
    RETURN fn_order_ticket(o.id);
END $$;

-- Anular: el estudiante su pedido (si no transfirió) y el administrador todos. El vendedor, ninguno: podía cobrar uno en efectivo,
-- anularlo y quedarse con el dinero, y la caja cuadraba (RF-PED-03.12). Pedirle el código del cliente no lo impediría, porque el cliente
-- se lo muestra para recibir su compra. Si cobra y no lo entrega en el sistema, al estudiante le sale una falta y reclama.
-- Motivos del estudiante: CUSTOMER_REQUEST. Del administrador, además: OUT_OF_STOCK, ADMIN, INVALID_RECEIPT, NO_SERVICE y UNCLAIMED (un
-- DeUna pagado con el plazo vencido). NOT_VERIFIED_IN_TIME y NOT_PAID los pone el sistema. Vencido el plazo de retiro, solo el
-- administrador anula: si no, bastaría anular antes de la revisión de cada 5 minutos para
-- esquivar la falta.
-- El estudiante anula también lo que apartó por DeUna y todavía no pagó; y en efectivo, con el turno empezado, cuenta como una falta.
-- Lo que pagó con TiendaCoin ya no lo anula con el turno empezado: se le guarda, igual que lo pagado por DeUna. Si el carrito no
-- atendió ese turno, sí.
-- Por eso la cuenta se toma antes que el stock, en el orden de siempre (8.6).
CREATE FUNCTION fn_cancel_order(p_order_id uuid, p_reason cancel_reason_enum DEFAULT 'CUSTOMER_REQUEST') RETURNS order_ticket
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    o         orders%ROWTYPE;
    v_actor   uuid    := fn_app_user_id();
    v_admin   boolean := fn_app_is_admin();
    v_overdue boolean;                       -- venció su plazo de retiro
BEGIN
    SELECT * INTO o FROM orders WHERE id = p_order_id FOR UPDATE;
    IF NOT FOUND OR v_actor IS NULL OR NOT (o.user_id IS NOT DISTINCT FROM v_actor OR v_admin) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010',
            MESSAGE = CASE WHEN fn_app_is_staff() THEN 'Un vendedor no anula pedidos: lo hace el cliente desde su teléfono, o un administrador'
                           ELSE 'No puedes anular este pedido' END;
    END IF;
    PERFORM fn_assert_self(v_actor);                         -- una cuenta inactiva no opera (AP003)
    IF o.status IN ('DELIVERED', 'CANCELLED', 'ABANDONED') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = format('El pedido %s ya está cerrado (%s)', o.order_code, o.status);
    END IF;
    IF p_reason IN ('NOT_VERIFIED_IN_TIME', 'NOT_PAID') OR (NOT v_admin AND p_reason <> 'CUSTOMER_REQUEST') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = format('No puedes anular con el motivo %s', p_reason);
    END IF;
    IF p_reason = 'INVALID_RECEIPT' AND o.status = 'PENDING_VERIFICATION' THEN
        RETURN fn_reject_deuna_receipt(p_order_id);          -- una sola vía: también cuenta como comprobante falso
    END IF;
    v_overdue := COALESCE(o.pickup_until <= now(), FALSE);
    IF p_reason = 'UNCLAIMED' AND NOT (v_overdue AND o.status = 'VERIFIED' AND o.payment_method = 'DEUNA') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = 'Ese motivo es solo para un pedido pagado por DeUna con el plazo de retiro vencido';
    END IF;
    IF v_overdue AND NOT v_admin THEN
        RAISE EXCEPTION USING ERRCODE = 'AP012', MESSAGE = 'El plazo de retiro de este pedido ya venció: ya no se puede anular';
    END IF;
    IF o.payment_method = 'STORE_COIN' AND o.total_coins > 0 AND o.user_id = v_actor AND now() > o.free_cancel_until
       AND fn_turn_was_served(o.schedule_id, o.service_date) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP012',
            MESSAGE = format('El turno ya empezó: tu pedido está pagado y se te guarda hasta el %s',
                             to_char(o.pickup_until AT TIME ZONE fn_app_tz(), 'DD/MM/YYYY HH24:MI'));
    END IF;
    PERFORM fn_lock_accounts(ARRAY[o.user_id]);
    UPDATE orders SET status = 'CANCELLED', cancel_reason = p_reason WHERE id = p_order_id;
    RETURN fn_order_ticket(p_order_id);
END $$;

-- Cambiar un pedido propio por cobrar en efectivo, mientras su plazo siga vigente: agregar o
-- quitar una línea. Las líneas no se editan: se quita una y se agrega otra. Con el turno empezado se agrega, pero no se quita lo que
-- el carrito tiene guardado: valdría lo mismo que anular tarde, sin la falta. Quedan cancel_grace_minutes desde que se agregó, y
-- arrepentirse así gasta una de las gracias del día: si no, agregar y quitar sin parar serviría igual que pedir y anular.
CREATE FUNCTION fn_assert_editable_order(p_order_id uuid) RETURNS orders
LANGUAGE plpgsql AS $$
DECLARE o orders%ROWTYPE;
BEGIN
    SELECT * INTO o FROM orders WHERE id = p_order_id FOR UPDATE;
    IF NOT FOUND OR o.user_id IS DISTINCT FROM fn_app_user_id() OR o.user_id IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'No puedes modificar este pedido';
    END IF;
    PERFORM fn_assert_self(o.user_id);                       -- una cuenta inactiva no opera (AP003)
    IF o.status <> 'PENDING_CASH' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Solo se cambian productos en pedidos por cobrar en efectivo';
    END IF;
    IF o.pickup_until <= now() THEN
        RAISE EXCEPTION USING ERRCODE = 'AP012', MESSAGE = 'El plazo de retiro de ese pedido ya venció';
    END IF;
    RETURN o;
END $$;

CREATE FUNCTION fn_add_order_item(p_order_id uuid, p_item jsonb) RETURNS order_ticket
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE o orders%ROWTYPE := fn_assert_editable_order(p_order_id);
BEGIN
    PERFORM fn_assert_eligible_student(o.user_id);          -- agregar es pedir: bloqueado o inactivo, no
    IF p_item ->> 'reward_id' IS NULL THEN
        IF p_item ->> 'unit_price' IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Falta el precio que vio el cliente (unit_price)';
        END IF;
        PERFORM fn_assert_cash_allowed(o.user_id, o.id);
        -- Un pedido solo de premios no pasa por la caja; al sumarle algo pagado, sí.
        PERFORM 1 FROM cash_sessions WHERE schedule_id = o.schedule_id AND service_date = o.service_date FOR SHARE;
        IF EXISTS (SELECT 1 FROM cash_sessions WHERE schedule_id = o.schedule_id AND service_date = o.service_date
                      AND closed_at IS NOT NULL) THEN
            RAISE EXCEPTION USING ERRCODE = 'AP012',
                MESSAGE = format('La caja de ese turno ya se cerró: haz otro pedido con DeUna o %s', fn_coin_name());
        END IF;
    END IF;
    IF (SELECT count(*) FROM order_items WHERE order_id = o.id) >= 30 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Un pedido admite hasta 30 líneas';
    END IF;
    PERFORM fn_insert_order_item(o.id, o.user_id, p_item);
    IF (SELECT SUM(quantity) FROM order_items WHERE order_id = o.id AND NOT is_free_reward) > fn_setting_int('student_max_units') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = format('Un pedido admite hasta %s unidades', fn_setting_int('student_max_units'));
    END IF;
    UPDATE orders SET total_amount = (SELECT COALESCE(SUM(line_total) FILTER (WHERE NOT is_free_reward), 0)
                                        FROM order_items WHERE order_id = o.id) WHERE id = o.id;
    RETURN fn_order_ticket(o.id);
END $$;

CREATE FUNCTION fn_remove_order_item(p_order_item_id uuid) RETURNS order_ticket
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE o orders%ROWTYPE; v_order uuid; v_added timestamptz; v_kept boolean; v_grace boolean;
BEGIN
    SELECT i.order_id, i.created_at, p.type = 'PHYSICAL' OR p.max_supply IS NOT NULL INTO v_order, v_added, v_kept
      FROM order_items i JOIN products p ON p.id = i.product_id WHERE i.id = p_order_item_id;
    o := fn_assert_editable_order(v_order);
    IF (SELECT count(*) FROM order_items WHERE order_id = o.id) = 1 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Es el único producto: anula el pedido en su lugar';
    END IF;
    v_grace := v_kept AND now() > o.free_cancel_until AND fn_turn_was_served(o.schedule_id, o.service_date);
    IF v_grace THEN
        PERFORM fn_lock_accounts(ARRAY[o.user_id]);          -- dos a la vez no gastan la misma
        IF now() > v_added + make_interval(mins => fn_setting_int('cancel_grace_minutes')) OR fn_graces_left(o.user_id) = 0 THEN
            RAISE EXCEPTION USING ERRCODE = 'AP012', MESSAGE = 'El turno ya empezó: ya no puedes quitar productos de este pedido';
        END IF;
    END IF;
    DELETE FROM order_items WHERE id = p_order_item_id;
    UPDATE orders SET total_amount = (SELECT COALESCE(SUM(line_total) FILTER (WHERE NOT is_free_reward), 0)
                                        FROM order_items WHERE order_id = o.id),
           grace_uses = grace_uses + v_grace::int
     WHERE id = o.id;
    RETURN fn_order_ticket(o.id);
END $$;

-- 9.8.2 El pedido propio, completo: una fila por línea, con lo del pedido repetido en todas. Se lee en la misma sentencia que lo crea o lo
--       cambia: SELECT d.* FROM fn_create_order(...) r CROSS JOIN LATERAL fn_order_detail(r.id) d. Así el stock queda bloqueado solo
--       mientras se confirma, y no durante los viajes de cada lectura (RNF-REN-01). Es VOLATILE a propósito: si no, usaría la foto de los
--       datos de antes de esa sentencia y no vería el pedido. Con los permisos de quien llama.
CREATE FUNCTION fn_order_detail(p_order_id uuid)
RETURNS TABLE (order_id uuid, order_code varchar, status order_status_enum, payment_method payment_method_enum, total_amount numeric,
               total_coins numeric, qr_token varchar, pickup_code varchar, created_at timestamptz, service_date date,
               pickup_until timestamptz, location_name varchar, cart_name varchar, slot_name varchar, start_time time, end_time time,
               cancel_reason cancel_reason_enum, refunded_at timestamptz, receipt_due_at timestamptz, receipt_sent_at timestamptz,
               receipt_retry_until timestamptz, free_cancel_until timestamptz, item_id uuid, product_id uuid, product_name varchar,
               quantity int, unit_price numeric, unit_coins numeric, line_total numeric, is_free_reward boolean)
LANGUAGE plpgsql VOLATILE ROWS 5 AS $$
#variable_conflict use_column
BEGIN
    RETURN QUERY
    SELECT o.id, o.order_code, o.status, o.payment_method, o.total_amount, o.total_coins, o.qr_token, o.pickup_code, o.created_at,
           o.service_date, o.pickup_until, l.name, c.name, s.slot_name, s.start_time, s.end_time, o.cancel_reason, o.refunded_at,
           CASE WHEN fn_awaits_receipt(o) THEN o.receipt_due_at END, o.receipt_sent_at,
           CASE WHEN o.status = 'PENDING_VERIFICATION' THEN o.receipt_retry_until END,
           CASE WHEN o.status = 'PENDING_CASH' OR (o.status = 'VERIFIED' AND o.payment_method = 'STORE_COIN') THEN o.free_cancel_until END,
           i.id, i.product_id, i.product_name, i.quantity, i.unit_price, i.unit_coins, i.line_total, i.is_free_reward
      FROM orders o
      JOIN order_items i ON i.order_id = o.id
      LEFT JOIN schedules s ON s.id = o.schedule_id
      LEFT JOIN locations l ON l.id = o.location_id
      LEFT JOIN carts c ON c.id = o.cart_id
     WHERE o.id = p_order_id AND o.user_id = fn_app_user_id()
     ORDER BY i.product_name, i.id;
END $$;

-- 9.9 API de devoluciones en dinero (solo ADMIN).
-- Pedido DeUna que se cobró y no se entregó: se devuelve por DeUna o en efectivo.
CREATE FUNCTION fn_register_refund(p_order_id uuid, p_reference text, p_method refund_method_enum DEFAULT 'DEUNA')
RETURNS order_ticket
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE o orders%ROWTYPE;
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    SELECT * INTO o FROM orders WHERE id = p_order_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El pedido no existe';
    END IF;
    IF o.refunded_at IS NOT NULL OR o.status NOT IN ('CANCELLED', 'ABANDONED') OR o.payment_method <> 'DEUNA' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = 'Solo se devuelve un pedido DeUna anulado o no retirado, y una sola vez';
    END IF;
    IF EXISTS (SELECT 1 FROM receipt_claims WHERE order_id = o.id AND status = 'OPEN') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = 'Ese pedido tiene un reclamo abierto: respóndelo antes de devolver el dinero';
    END IF;
    UPDATE orders SET refund_method = p_method, refund_reference = p_reference WHERE id = p_order_id;
    RETURN fn_order_ticket(p_order_id);
END $$;

-- ¿Ese pedido DeUna tiene una devolución por resolver? Sí, si no se entregó y el dinero llegó o
-- pudo llegar; no, si ya se devolvió, si el comprobante era inválido o si se comprobó que el
-- dinero nunca llegó, salvo que un reclamo lo encontrara después (queda su número de transacción). Única
-- definición: la usan la lista, el borrado de capturas y la anonimización.
-- Un apartado que venció sin captura no tiene nada que devolver.
CREATE FUNCTION fn_refund_pending(o orders) RETURNS boolean
LANGUAGE sql STABLE
RETURN o.payment_method = 'DEUNA' AND o.status IN ('CANCELLED', 'ABANDONED')
   AND o.refunded_at IS NULL AND o.receipt_sha256 IS NOT NULL
   AND (o.deuna_reference IS NOT NULL OR (o.payment_missing_at IS NULL AND o.cancel_reason IS DISTINCT FROM 'INVALID_RECEIPT'));

-- El administrador revisó su cuenta DeUna y el dinero de un pedido anulado sin validar nunca
-- llegó: cierra la revisión con una nota. Si apareciera después, fn_register_refund sigue disponible.
CREATE FUNCTION fn_mark_payment_missing(p_order_id uuid, p_note text, p_fake boolean DEFAULT TRUE) RETURNS order_ticket
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE o orders%ROWTYPE;
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    SELECT * INTO o FROM orders WHERE id = p_order_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El pedido no existe';
    END IF;
    IF NOT fn_refund_pending(o) OR o.deuna_reference IS NOT NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = 'Solo se descarta un DeUna anulado sin validar y pendiente de revisión';
    END IF;
    IF NULLIF(trim(p_note), '') IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Escribe qué comprobaste antes de descartar la devolución';
    END IF;
    UPDATE orders SET payment_missing_note = left(trim(p_note), 200), receipt_is_fake = COALESCE(p_fake, TRUE) WHERE id = p_order_id;
    RETURN fn_order_ticket(p_order_id);
END $$;

-- 9.9.1 Reclamos de comprobantes. Hasta cuándo se puede pedir que se revise otra vez la captura: solo si el
--       pedido se anuló por un comprobante rechazado o porque el dinero no llegó, y la captura sigue
--       guardada. NULL = no se puede. Única definición: la usan la API, las vistas y el borrado de capturas.
CREATE FUNCTION fn_receipt_claim_until(o orders) RETURNS timestamptz
LANGUAGE sql STABLE
RETURN CASE WHEN o.payment_method = 'DEUNA' AND o.status = 'CANCELLED' AND o.deuna_reference IS NULL AND o.refunded_at IS NULL
                 AND o.receipt_image_url IS NOT NULL AND (o.cancel_reason = 'INVALID_RECEIPT' OR o.payment_missing_at IS NOT NULL)
            THEN COALESCE(o.payment_missing_at, o.cancelled_at) + make_interval(days => fn_setting_int('receipt_claim_days')) END;

-- Reclamar: el estudiante con su sesión (también bloqueado o suspendido) o el invitado con su QR. No se sube
-- otra imagen: se revisa la que ya está. Repetirlo mientras está abierto devuelve el mismo reclamo.
CREATE FUNCTION fn_open_receipt_claim(p_order_id uuid DEFAULT NULL, p_reference text DEFAULT NULL, p_message text DEFAULT NULL,
                                      p_qr_token text DEFAULT NULL) RETURNS receipt_claims
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    o       orders%ROWTYPE;
    v_claim receipt_claims%ROWTYPE;
    v_actor uuid := fn_app_user_id();
    v_until timestamptz;
BEGIN
    IF v_actor IS NULL THEN
        SELECT * INTO o FROM orders WHERE user_id IS NULL AND qr_token = trim(p_qr_token) FOR UPDATE;
    ELSE
        SELECT * INTO o FROM orders WHERE user_id = v_actor AND id = p_order_id FOR UPDATE;
    END IF;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'No puedes reclamar por ese pedido';
    END IF;
    IF v_actor IS NOT NULL THEN
        PERFORM fn_lock_accounts(ARRAY[v_actor]);            -- si la cuenta se está eliminando, espera y la ve cerrada
        PERFORM fn_assert_self(v_actor);
    END IF;
    SELECT * INTO v_claim FROM receipt_claims WHERE order_id = o.id;
    IF FOUND AND v_claim.status = 'OPEN' THEN
        RETURN v_claim;
    ELSIF FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = format('El reclamo del pedido %s ya se respondió: %s', o.order_code, v_claim.answer);
    END IF;
    v_until := fn_receipt_claim_until(o);
    IF v_until IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = 'Solo se reclama por un comprobante rechazado que todavía tiene su captura';
    END IF;
    IF v_until <= now() THEN
        RAISE EXCEPTION USING ERRCODE = 'AP012',
            MESSAGE = format('El plazo para reclamar venció el %s', to_char(v_until AT TIME ZONE fn_app_tz(), 'DD/MM/YYYY'));
    END IF;
    IF v_actor IS NULL AND NULLIF(trim(p_message), '') IS NOT NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Como invitado reclamas solo con el número de transacción: no guardamos datos tuyos';
    END IF;
    INSERT INTO receipt_claims (order_id, claimed_reference, message, was_fake)
    VALUES (o.id, fn_deuna_reference(p_reference), left(NULLIF(trim(p_message), ''), 300), o.receipt_is_fake)
    RETURNING * INTO v_claim;
    RETURN v_claim;
END $$;

-- Responder (solo ADMIN), después de mirar otra vez la captura y la cuenta DeUna:
--   · PAYMENT_FOUND: el dinero sí llegó. Exige su número de transacción; el pedido pasa a devoluciones
--     pendientes como pago confirmado, porque su producto ya se liberó.
--   · HONEST_MISTAKE: no llegó, pero no hubo mala fe. Solo deja de contar como falso.
--   · REJECTED: se mantiene lo decidido.
-- Los dos primeros quitan la marca y, si era la que sostenía la suspensión, la levantan.
CREATE FUNCTION fn_resolve_receipt_claim(p_claim_id uuid, p_outcome receipt_claim_status_enum, p_answer text, p_reference text DEFAULT NULL)
RETURNS receipt_claims
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    o       orders%ROWTYPE;
    v_claim receipt_claims%ROWTYPE;
    v_actor uuid := fn_assert_actor_role('ADMIN');
    v_ref   text := fn_deuna_reference(p_reference);
BEGIN
    SELECT * INTO o FROM orders WHERE id = (SELECT order_id FROM receipt_claims WHERE id = p_claim_id) FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El reclamo no existe';
    END IF;
    SELECT * INTO v_claim FROM receipt_claims WHERE id = p_claim_id;
    IF v_claim.status <> 'OPEN' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = format('El reclamo del pedido %s ya se respondió', o.order_code);
    END IF;
    IF p_outcome IS NULL OR p_outcome = 'OPEN' OR NULLIF(trim(p_answer), '') IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Elige qué encontraste y escribe la respuesta para el cliente';
    END IF;
    IF p_outcome = 'PAYMENT_FOUND' AND v_ref IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Registra el número de transacción con el que encontraste el pago';
    END IF;
    IF p_outcome <> 'REJECTED' THEN
        UPDATE orders SET receipt_is_fake = FALSE,
               deuna_reference = CASE WHEN p_outcome = 'PAYMENT_FOUND' THEN v_ref END
         WHERE id = o.id;
    END IF;
    UPDATE receipt_claims SET status = p_outcome, answer = left(trim(p_answer), 300), resolved_by = v_actor, resolved_at = now()
     WHERE id = p_claim_id RETURNING * INTO v_claim;
    PERFORM fn_audit_security('RECEIPT_CLAIM_RESOLVED', o.user_id, jsonb_build_object('order', o.order_code, 'outcome', p_outcome));
    RETURN v_claim;
END $$;

-- Un reclamo respondido no cambia; al anonimizar la cuenta se borra solo lo que escribió el cliente.
CREATE FUNCTION fn_receipt_claims_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.id, NEW.order_id, NEW.claimed_reference, NEW.was_fake, NEW.created_at) IS DISTINCT FROM (OLD.id, OLD.order_id, OLD.claimed_reference, OLD.was_fake, OLD.created_at)
       OR (NEW.message IS DISTINCT FROM OLD.message AND NEW.message IS NOT NULL)
       OR (OLD.status <> 'OPEN' AND (NEW.status, NEW.resolved_by, NEW.resolved_at, NEW.answer) IS DISTINCT FROM (OLD.status, OLD.resolved_by, OLD.resolved_at, OLD.answer)) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Un reclamo no se reescribe: se responde una sola vez';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_receipt_claims_guard     BEFORE UPDATE ON receipt_claims FOR EACH ROW EXECUTE FUNCTION fn_receipt_claims_guard();
CREATE TRIGGER trg_receipt_claims_no_delete BEFORE DELETE ON receipt_claims FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();

-- 9.10 Pagado y no retirado: el administrador da un plazo nuevo (o anula con UNCLAIMED y
--      devuelve el dinero con fn_register_refund).
CREATE FUNCTION fn_admin_extend_pickup(p_order_id uuid, p_day date, p_note text) RETURNS order_ticket
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE o orders%ROWTYPE; v_end timestamptz;
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    SELECT * INTO o FROM orders WHERE id = p_order_id FOR UPDATE;
    IF NOT FOUND OR o.status <> 'VERIFIED' OR o.schedule_id IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = 'Solo se amplía el plazo de un pedido pagado y por retirar';
    END IF;
    IF NULLIF(trim(p_note), '') IS NULL OR p_day > fn_local_today() + 60 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Escribe el motivo y elige un día dentro de los próximos 60';
    END IF;
    SELECT max((p_day + s.end_time) AT TIME ZONE fn_app_tz()) INTO v_end
      FROM schedules s WHERE s.location_id = o.location_id AND fn_schedule_serves(s.id, p_day);
    IF v_end IS NULL OR v_end <= now() THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Ese día no hay turnos por atender en la escuela';
    END IF;
    v_end := v_end + make_interval(mins => fn_setting_int('pickup_grace_minutes'));
    IF v_end <= o.pickup_until THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = format('Ese pedido ya se guarda hasta el %s: elige un día posterior',
                                 to_char(o.pickup_until AT TIME ZONE fn_app_tz(), 'DD/MM/YYYY HH24:MI'));
    END IF;
    UPDATE orders SET pickup_until = v_end WHERE id = o.id;
    PERFORM fn_audit_security('PICKUP_EXTENDED', o.user_id, jsonb_build_object('order', o.order_code, 'day', p_day, 'note', p_note));
    RETURN fn_order_ticket(o.id);
END $$;

-- 9.11 Un invitado consulta su pedido sin sesión: el QR es un secreto de 128 bits. Ve también hasta cuándo tiene para enviar su
--      captura, si ya llegó y hasta cuándo puede cambiarla. Es VOLATILE para leer el pedido en la misma sentencia que lo crea (9.8.2).
CREATE FUNCTION fn_guest_order(p_qr_token text)
RETURNS TABLE (order_code varchar, status order_status_enum, cancel_reason cancel_reason_enum, total_amount numeric,
               pickup_code varchar, service_date date, slot_name varchar, start_time time, end_time time,
               location_name varchar, cart_name varchar, pickup_until timestamptz, refunded_at timestamptz, items_summary text,
               claim_until timestamptz, claim_status receipt_claim_status_enum, claim_answer varchar,
               receipt_due_at timestamptz, receipt_sent boolean, receipt_retry_until timestamptz)
LANGUAGE plpgsql VOLATILE SECURITY DEFINER ROWS 1 AS $$
#variable_conflict use_column
BEGIN
  RETURN QUERY
  SELECT o.order_code, o.status, o.cancel_reason, o.total_amount, o.pickup_code, o.service_date,
         s.slot_name, s.start_time, s.end_time, l.name, c.name, o.pickup_until, o.refunded_at,
         (SELECT string_agg(oi.quantity || 'x ' || oi.product_name, ', ' ORDER BY oi.product_name)
            FROM order_items oi WHERE oi.order_id = o.id),
         CASE WHEN rc.id IS NULL THEN fn_receipt_claim_until(o) END, rc.status, rc.answer,
         CASE WHEN fn_awaits_receipt(o) THEN o.receipt_due_at END, o.receipt_sha256 IS NOT NULL,
         CASE WHEN fn_receipt_can_change(o) THEN o.receipt_retry_until END
    FROM orders o JOIN schedules s ON s.id = o.schedule_id JOIN locations l ON l.id = o.location_id JOIN carts c ON c.id = o.cart_id
    LEFT JOIN receipt_claims rc ON rc.order_id = o.id
   WHERE o.user_id IS NULL AND o.qr_token = trim(p_qr_token);
END $$;

-- 9.12 Caja de cada turno -----------------------------------------------------
-- Abrir: el vendedor del carrito, el día del turno y antes de que termine.
CREATE FUNCTION fn_open_cash_session(p_schedule_id uuid, p_opening_amount numeric) RETURNS cash_sessions
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE s schedules%ROWTYPE; v_c cash_sessions%ROWTYPE; v_actor uuid := fn_assert_actor_role('VENDOR', 'ADMIN');
BEGIN
    SELECT * INTO s FROM schedules WHERE id = p_schedule_id;
    IF NOT FOUND OR NOT fn_app_operates_cart(s.cart_id) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Ese turno no es de tu carrito';
    END IF;
    IF NOT fn_schedule_serves(s.id, fn_local_today()) OR (fn_local_today() + s.end_time) AT TIME ZONE fn_app_tz() <= now() THEN
        RAISE EXCEPTION USING ERRCODE = 'AP012', MESSAGE = 'Ese turno no atiende hoy o ya terminó';
    END IF;
    IF p_opening_amount IS NULL OR p_opening_amount NOT BETWEEN 0 AND 99999 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Escribe con cuánto efectivo abres la caja (0 si no hay)';
    END IF;
    INSERT INTO cash_sessions (schedule_id, cart_id, service_date, opening_amount, opened_by)
    VALUES (s.id, s.cart_id, fn_local_today(), p_opening_amount, v_actor)
    ON CONFLICT (schedule_id, service_date) DO NOTHING RETURNING * INTO v_c;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = 'La caja de ese turno ya se abrió';
    END IF;
    RETURN v_c;
END $$;

-- Vender en el carrito sin pedido: baja el stock y suma a la caja abierta del turno. El precio es el del
-- catálogo. Lo que es solo para miembros se vende por la app, que sabe quién tiene el Pase.
-- p_items: [{"product_id": "...", "quantity": 2}]. Repetir la misma clave devuelve la misma venta.
-- Una caja que nadie cerró ya no vende al día siguiente: mezclaría el dinero de dos días.
CREATE FUNCTION fn_register_direct_sale(p_session_id uuid, p_items jsonb, p_request_key text) RETURNS SETOF direct_sales
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE c cash_sessions%ROWTYPE; d direct_sales%ROWTYPE; it record; v_actor uuid := fn_assert_actor_role('VENDOR', 'ADMIN');
BEGIN
    IF COALESCE(jsonb_typeof(p_items), '') <> 'array' OR jsonb_array_length(p_items) NOT BETWEEN 1 AND 30 OR NULLIF(trim(p_request_key), '') IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Una venta lleva de 1 a 30 productos y la clave de la solicitud';
    END IF;
    SELECT * INTO c FROM cash_sessions WHERE id = p_session_id FOR SHARE;                -- quien cierra la caja espera
    IF NOT FOUND OR NOT fn_app_operates_cart(c.cart_id) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Esa caja no es de tu carrito';
    END IF;
    PERFORM pg_advisory_xact_lock(hashtextextended('direct-sale:' || p_session_id || ':' || p_request_key, 0));
    IF NOT EXISTS (SELECT 1 FROM direct_sales WHERE cash_session_id = c.id AND request_key = p_request_key) THEN
        IF c.closed_at IS NOT NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = 'Esa caja ya se cerró';
        END IF;
        IF c.service_date < fn_local_today() THEN
            RAISE EXCEPTION USING ERRCODE = 'AP012',
                MESSAGE = format('Esa caja es del %s y nadie la cerró: ciérrala y vende en la de hoy', to_char(c.service_date, 'DD/MM/YYYY'));
        END IF;
        FOR it IN SELECT (e ->> 'product_id')::uuid AS product_id, SUM(COALESCE((e ->> 'quantity')::int, 1))::int AS units, p.id, p.price, p.unit_cost
                    FROM jsonb_array_elements(p_items) e
                    LEFT JOIN products p ON p.id = (e ->> 'product_id')::uuid AND p.type = 'PHYSICAL' AND p.is_active
                                        AND NOT (p.is_exclusive OR p.is_special OR p.requires_promotion OR p.members_only)
                   GROUP BY 1, p.id ORDER BY 1 LOOP                                      -- el stock, siempre en el mismo orden
            IF it.id IS NULL OR it.units NOT BETWEEN 1 AND 100 THEN
                RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Se vende de 1 a 100 unidades de un producto activo que se pague con dinero y no sea solo para miembros';
            END IF;
            INSERT INTO direct_sales (cash_session_id, product_id, quantity, unit_price, unit_cost, request_key, created_by)
            VALUES (c.id, it.id, it.units, it.price, it.unit_cost, p_request_key, v_actor) RETURNING * INTO d;
            INSERT INTO inventory_movements (cart_id, product_id, delta, reason, direct_sale_id)
            VALUES (c.cart_id, it.id, -it.units, 'DIRECT_SALE', d.id);
        END LOOP;
    END IF;
    RETURN QUERY SELECT * FROM direct_sales WHERE cash_session_id = c.id AND request_key = p_request_key ORDER BY product_id;
END $$;

-- Anular una venta directa mal registrada: el producto vuelve al stock. Solo con la caja abierta.
CREATE FUNCTION fn_void_direct_sale(p_sale_id uuid, p_note text) RETURNS direct_sales
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE c cash_sessions%ROWTYPE; d direct_sales%ROWTYPE; v_actor uuid := fn_assert_actor_role('VENDOR', 'ADMIN');
BEGIN
    SELECT s.* INTO c FROM cash_sessions s WHERE s.id = (SELECT cash_session_id FROM direct_sales WHERE id = p_sale_id) FOR SHARE;
    IF NOT FOUND OR NOT fn_app_operates_cart(c.cart_id) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Esa venta no es de tu carrito';
    END IF;
    IF NULLIF(trim(p_note), '') IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Indica por qué se anula la venta';
    END IF;
    UPDATE direct_sales SET voided_by = v_actor, voided_at = now(), void_note = trim(p_note)
     WHERE id = p_sale_id AND voided_at IS NULL AND c.closed_at IS NULL RETURNING * INTO d;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = 'Esa venta ya se anuló o su caja ya se cerró';
    END IF;
    INSERT INTO inventory_movements (cart_id, product_id, delta, reason, direct_sale_id, note)
    VALUES (c.cart_id, d.product_id, d.quantity, 'DIRECT_SALE_VOID', d.id, trim(p_note));
    RETURN d;
END $$;

-- Cuántas unidades de cada producto deben estar físicamente en un carrito: las disponibles y las de los pedidos que todavía no se
-- entregan, que ya salieron del stock pero siguen ahí. INTERNA: el vendedor no debe saberlo antes de contar.
CREATE FUNCTION fn_cart_physical_units(p_cart_id uuid) RETURNS TABLE (product_id uuid, units int)
LANGUAGE plpgsql STABLE AS $$
#variable_conflict use_column
BEGIN
    RETURN QUERY
    SELECT ci.product_id, ci.stock + COALESCE(r.units, 0)
      FROM cart_inventory ci
      LEFT JOIN (SELECT oi.product_id, SUM(oi.quantity)::int AS units
                   FROM orders o JOIN order_items oi ON oi.order_id = o.id JOIN products p ON p.id = oi.product_id
                  WHERE o.cart_id = p_cart_id AND o.status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED') AND p.type = 'PHYSICAL'
                  GROUP BY oi.product_id) r ON r.product_id = ci.product_id
     WHERE ci.cart_id = p_cart_id;
END $$;

-- Lo que hay que contar para cerrar esa caja: los productos activos del carrito y los que aún guarda. No dice cuántos se esperan.
CREATE FUNCTION fn_stock_to_count(p_session_id uuid) RETURNS TABLE (product_id uuid, product_name varchar, image_url text)
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE v_cart uuid := (SELECT cart_id FROM cash_sessions WHERE id = p_session_id);
BEGIN
    PERFORM fn_assert_actor_role('VENDOR', 'ADMIN');
    IF v_cart IS NULL OR NOT fn_app_operates_cart(v_cart) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Esa caja no es de tu carrito';
    END IF;
    RETURN QUERY
    SELECT p.id, p.name, p.image_url
      FROM fn_cart_physical_units(v_cart) f JOIN products p ON p.id = f.product_id
     WHERE p.is_active OR f.units > 0 ORDER BY p.name, p.id;
END $$;

-- Guarda el conteo de los productos: [{"product_id": "...", "units": 7}]. Van todos los de fn_stock_to_count, con 0 si no queda ninguno.
-- Una diferencia no impide cerrar ni se le dice a quien contó: la ve el administrador (vw_admin_stock_counts). INTERNA.
CREATE FUNCTION fn_record_stock_count(c cash_sessions, p_counts jsonb) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE v_missing text;
BEGIN
    IF COALESCE(jsonb_typeof(p_counts), '') <> 'array' OR jsonb_array_length(p_counts) > 500 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Cuenta los productos que quedan en el carrito antes de cerrar';
    END IF;
    IF EXISTS (SELECT 1 FROM jsonb_array_elements(p_counts) e
                WHERE (e ->> 'units') IS NULL OR (e ->> 'units')::int NOT BETWEEN 0 AND 9999) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Escribe cuántas unidades contaste de cada producto (0 si no queda ninguna)';
    END IF;
    IF (SELECT count(*) <> count(DISTINCT (e ->> 'product_id')::uuid) FROM jsonb_array_elements(p_counts) e)
       OR EXISTS (SELECT 1 FROM jsonb_array_elements(p_counts) e
                   WHERE NOT EXISTS (SELECT 1 FROM cart_inventory ci WHERE ci.cart_id = c.cart_id AND ci.product_id = (e ->> 'product_id')::uuid)) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El conteo lleva una sola vez cada producto de ese carrito';
    END IF;
    SELECT string_agg(s.product_name, ', ' ORDER BY s.product_name) INTO v_missing FROM fn_stock_to_count(c.id) s
     WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(p_counts) e WHERE (e ->> 'product_id')::uuid = s.product_id);
    IF v_missing IS NOT NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = format('Falta contar: %s', left(v_missing, 200));
    END IF;
    INSERT INTO stock_counts (cash_session_id, product_id, expected_units, counted_units, unit_price)
    SELECT c.id, f.product_id, f.units, (e ->> 'units')::int, p.price
      FROM jsonb_array_elements(p_counts) e
      JOIN fn_cart_physical_units(c.cart_id) f ON f.product_id = (e ->> 'product_id')::uuid
      JOIN products p ON p.id = f.product_id;
END $$;
CREATE TRIGGER trg_stock_counts_immutable
    BEFORE UPDATE OR DELETE ON stock_counts
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();

-- Cerrar: al terminar el turno y sin pedidos por cobrar dentro de su tolerancia. La base suma lo cobrado por la app y las ventas
-- directas; ya no se declara un monto «sin registrar», que no bajaba el stock. Una diferencia de dinero exige una nota. Pide además
-- contar los productos (RF-TUR-02.10). No se vuelve a abrir.
CREATE FUNCTION fn_close_cash_session(p_session_id uuid, p_counted_amount numeric, p_counts jsonb, p_note text DEFAULT NULL)
RETURNS cash_sessions
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE c cash_sessions%ROWTYPE; v_app numeric; v_direct numeric; v_end timestamptz; v_actor uuid := fn_assert_actor_role('VENDOR', 'ADMIN');
BEGIN
    SELECT * INTO c FROM cash_sessions WHERE id = p_session_id FOR UPDATE;
    IF NOT FOUND OR NOT fn_app_operates_cart(c.cart_id) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Esa caja no es de tu carrito';
    END IF;
    IF c.closed_at IS NOT NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = 'Esa caja ya se cerró';
    END IF;
    IF p_counted_amount IS NULL OR p_counted_amount NOT BETWEEN 0 AND 99999 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Escribe cuánto efectivo contaste (0 si no hay)';
    END IF;
    SELECT (c.service_date + end_time) AT TIME ZONE fn_app_tz() INTO v_end FROM schedules WHERE id = c.schedule_id;
    IF v_end > now() AND NOT fn_user_has_role(v_actor, 'ADMIN') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP012', MESSAGE = 'La caja se cierra al terminar el turno';
    END IF;
    IF EXISTS (SELECT 1 FROM orders WHERE schedule_id = c.schedule_id AND service_date = c.service_date
                  AND status = 'PENDING_CASH' AND pickup_until > now()) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP012',
            MESSAGE = format('Quedan pedidos por cobrar: cierra después de las %s',
                             to_char((v_end + make_interval(mins => fn_setting_int('pickup_grace_minutes'))) AT TIME ZONE fn_app_tz(), 'HH24:MI'));
    END IF;
    SELECT COALESCE(SUM(total_amount), 0) INTO v_app FROM orders
     WHERE schedule_id = c.schedule_id AND service_date = c.service_date AND payment_method = 'CASH' AND status = 'DELIVERED';
    SELECT COALESCE(SUM(line_total), 0) INTO v_direct FROM direct_sales WHERE cash_session_id = c.id AND voided_at IS NULL;
    IF p_counted_amount - c.opening_amount - v_app - v_direct <> 0 AND NULLIF(trim(p_note), '') IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013',
            MESSAGE = format('La caja no cuadra: se esperaban %s USD. Explica la diferencia en una nota',
                             c.opening_amount + v_app + v_direct);
    END IF;
    PERFORM fn_record_stock_count(c, p_counts);
    UPDATE cash_sessions
       SET app_cash_amount = v_app, direct_sales_amount = v_direct, counted_amount = p_counted_amount,
           note = NULLIF(trim(p_note), ''), closed_by = v_actor, closed_at = now()
     WHERE id = c.id RETURNING * INTO c;
    RETURN c;
END $$;

-- Las que siguen abiertas una hora después de su turno, para avisar (RF-TUR-02.9).
CREATE FUNCTION fn_admin_forgotten_cash_sessions()
RETURNS TABLE (cart_name varchar, slot_name varchar, service_date date, opened_by_name varchar)
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
#variable_conflict use_column
BEGIN
    IF fn_app_user_id() IS NOT NULL THEN
        PERFORM fn_assert_actor_role('ADMIN');
    END IF;
    RETURN QUERY
    SELECT c.name, s.slot_name, cs.service_date, u.full_name
      FROM cash_sessions cs JOIN schedules s ON s.id = cs.schedule_id JOIN carts c ON c.id = cs.cart_id JOIN users u ON u.id = cs.opened_by
     WHERE cs.closed_at IS NULL AND (cs.service_date + s.end_time) AT TIME ZONE fn_app_tz() < now() - interval '1 hour'
     ORDER BY cs.service_date, c.name;
END $$;

CREATE TRIGGER trg_cash_sessions_closed
    BEFORE UPDATE ON cash_sessions
    FOR EACH ROW WHEN (OLD.closed_at IS NOT NULL) EXECUTE FUNCTION fn_forbid_modification();
CREATE TRIGGER trg_cash_sessions_no_delete
    BEFORE DELETE ON cash_sessions
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();
CREATE TRIGGER trg_cash_sessions_audit
    AFTER INSERT OR UPDATE ON cash_sessions
    FOR EACH ROW EXECUTE FUNCTION fn_audit_row();

-- 9.13 El negocio cambia un turno: feriado, suspensión, franja con otra hora o día, o franja,
--      carrito o escuela desactivados. Una sola función vuelve a revisar los pedidos abiertos:
--        en efectivo: se anula sin falta si ese turno ya no atiende; si solo cambió la hora, se
--                     ajusta su plazo y hasta cuándo se anula sin falta (y si la hora nueva
--                     ya pasó, también se anula sin falta);
--        pagado o por validar: el plazo solo se amplía, nunca se acorta.
--      INTERNA. Sin escuelas (NULL), revisa todas. Varias van juntas: por separado se bloquearían
--      pedidos después de stock, al revés que el resto.
CREATE FUNCTION fn_refresh_open_orders(p_location_ids uuid[] DEFAULT NULL) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_open uuid[]; v_cancel uuid[];
BEGIN
    SELECT array_agg(x.id) INTO v_open
      FROM (SELECT id FROM orders
             WHERE status IN ('PENDING_CASH', 'VERIFIED', 'PENDING_VERIFICATION') AND pickup_until IS NOT NULL
               AND (p_location_ids IS NULL OR location_id = ANY (p_location_ids))
             ORDER BY id FOR UPDATE) x;
    IF v_open IS NULL THEN
        RETURN;
    END IF;
    SELECT array_agg(o.id) INTO v_cancel FROM orders o
     WHERE o.id = ANY (v_open) AND o.status = 'PENDING_CASH'
       AND (NOT fn_schedule_serves(o.schedule_id, o.service_date)
            OR (o.pickup_until > now() AND fn_pickup_until(o.schedule_id, o.service_date, o.status) <= now()));
    PERFORM fn_lock_order_stock(v_cancel);
    UPDATE orders SET status = 'CANCELLED', cancel_reason = 'NO_SERVICE' WHERE id = ANY (v_cancel);
    UPDATE orders o SET pickup_until = fn_pickup_until(o.schedule_id, o.service_date, o.status)
     WHERE o.id = ANY (v_open) AND o.status = 'PENDING_CASH' AND o.pickup_until > now()
       AND o.pickup_until <> fn_pickup_until(o.schedule_id, o.service_date, o.status);
    UPDATE orders o SET free_cancel_until = fn_free_cancel_until(o.schedule_id, o.service_date, o.created_at, o.has_cancel_grace)
     WHERE o.id = ANY (v_open) AND (o.status = 'PENDING_CASH' OR (o.status = 'VERIFIED' AND o.payment_method = 'STORE_COIN'))
       AND o.free_cancel_until IS DISTINCT FROM fn_free_cancel_until(o.schedule_id, o.service_date, o.created_at, o.has_cancel_grace);
    UPDATE orders o SET pickup_until = fn_pickup_until(o.schedule_id, o.service_date, o.status)
     WHERE o.id = ANY (v_open) AND o.status IN ('VERIFIED', 'PENDING_VERIFICATION') AND o.pickup_until > now()
       AND o.pickup_until < fn_pickup_until(o.schedule_id, o.service_date, o.status);
END $$;

-- Espera a los pedidos que se están creando y detiene los nuevos hasta confirmar el cambio: así
-- ninguno queda vivo en un turno que ya no atiende.
CREATE FUNCTION fn_service_changes_lock() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended('service-changes', 0));
    RETURN NULL;
END $$;

CREATE TRIGGER trg_00_schedules_service_lock          BEFORE UPDATE ON schedules          FOR EACH STATEMENT EXECUTE FUNCTION fn_service_changes_lock();
CREATE TRIGGER trg_00_carts_service_lock              BEFORE UPDATE ON carts              FOR EACH STATEMENT EXECUTE FUNCTION fn_service_changes_lock();
CREATE TRIGGER trg_00_locations_service_lock          BEFORE UPDATE ON locations          FOR EACH STATEMENT EXECUTE FUNCTION fn_service_changes_lock();
CREATE TRIGGER trg_00_service_exceptions_service_lock BEFORE INSERT ON service_exceptions FOR EACH STATEMENT EXECUTE FUNCTION fn_service_changes_lock();

CREATE FUNCTION fn_service_changes_after_update() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    IF TG_TABLE_NAME = 'schedules' THEN
        PERFORM fn_refresh_open_orders(ARRAY[NEW.location_id]);
    ELSIF TG_TABLE_NAME = 'locations' THEN
        PERFORM fn_refresh_open_orders(ARRAY[NEW.id]);
    ELSE
        PERFORM fn_refresh_open_orders(ARRAY(SELECT DISTINCT location_id FROM schedules WHERE cart_id = NEW.id));
    END IF;
    RETURN NULL;
END $$;

CREATE TRIGGER trg_schedules_service_change
    AFTER UPDATE ON schedules
    FOR EACH ROW WHEN (OLD.is_active IS DISTINCT FROM NEW.is_active OR OLD.day_of_week IS DISTINCT FROM NEW.day_of_week
                       OR OLD.start_time IS DISTINCT FROM NEW.start_time OR OLD.end_time IS DISTINCT FROM NEW.end_time)
    EXECUTE FUNCTION fn_service_changes_after_update();
CREATE TRIGGER trg_locations_service_change
    AFTER UPDATE ON locations
    FOR EACH ROW WHEN (OLD.is_active IS DISTINCT FROM NEW.is_active)
    EXECUTE FUNCTION fn_service_changes_after_update();
CREATE TRIGGER trg_carts_service_change
    AFTER UPDATE ON carts
    FOR EACH ROW WHEN (OLD.is_active IS DISTINCT FROM NEW.is_active)
    EXECUTE FUNCTION fn_service_changes_after_update();

CREATE FUNCTION fn_service_exceptions_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.service_day < fn_local_today() THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'No se suspende un día que ya pasó';
    END IF;
    RETURN NEW;
END $$;

CREATE FUNCTION fn_service_exceptions_after_insert() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_location uuid := COALESCE(NEW.location_id, (SELECT location_id FROM schedules WHERE id = NEW.schedule_id));
BEGIN
    PERFORM fn_refresh_open_orders(CASE WHEN v_location IS NOT NULL THEN ARRAY[v_location] END);
    RETURN NULL;
END $$;

CREATE TRIGGER trg_10_service_exceptions_guard
    BEFORE INSERT ON service_exceptions
    FOR EACH ROW EXECUTE FUNCTION fn_service_exceptions_guard();
CREATE TRIGGER trg_service_exceptions_after_insert
    AFTER INSERT ON service_exceptions
    FOR EACH ROW EXECUTE FUNCTION fn_service_exceptions_after_insert();

-- 9.14 Las capturas de DeUna muestran el nombre de quien pagó: se borran al vencer su
--      plazo, y las de una cuenta anonimizada, en la siguiente corrida. Java las borra de
--      Cloudinary y luego confirma; queda solo el hash.
CREATE FUNCTION fn_receipts_to_purge(p_limit int DEFAULT 200) RETURNS TABLE (order_id uuid, receipt_image_url text)
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
BEGIN
    IF fn_app_user_id() IS NOT NULL THEN
        PERFORM fn_assert_actor_role('ADMIN');
    END IF;
    RETURN QUERY
    SELECT o.id, o.receipt_image_url FROM orders o LEFT JOIN users u ON u.id = o.user_id
     WHERE o.receipt_image_url IS NOT NULL AND o.status IN ('DELIVERED', 'CANCELLED', 'ABANDONED')
       AND (u.anonymized_at IS NOT NULL
            OR (COALESCE(o.refunded_at, o.payment_missing_at, o.dispatched_at, o.cancelled_at, o.abandoned_at)
                < now() - make_interval(days => fn_setting_int('receipt_retention_days'))
                AND (fn_receipt_claim_until(o) > now()) IS NOT TRUE))         -- todavía puede reclamar
       -- Con una devolución o un reclamo por resolver todavía hace falta.
       AND NOT fn_refund_pending(o)
       AND NOT EXISTS (SELECT 1 FROM receipt_claims c WHERE c.order_id = o.id AND c.status = 'OPEN')
     ORDER BY o.created_at LIMIT p_limit;
END $$;

CREATE FUNCTION fn_mark_receipts_purged(p_order_ids uuid[]) RETURNS int
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_n int;
BEGIN
    UPDATE orders SET receipt_image_url = NULL, receipt_purged_at = now()
     WHERE id IN (SELECT p.order_id FROM fn_receipts_to_purge(100000) p) AND id = ANY (p_order_ids);
    GET DIAGNOSTICS v_n = ROW_COUNT;
    RETURN v_n;
END $$;


-- ============================================================================
-- 10. ALTA DE USUARIOS, AVATAR, CÓDIGOS, RULETA, JUEGO Y VOTOS
-- ============================================================================

-- 10.1 Alta de usuario: estadísticas, saldos, ítems gratuitos y avatar inicial.
-- Entrega las prendas gratuitas que falten y, si no lleva ninguna, las iniciales; y le da su
-- personaje, uno de los iniciales al azar, una sola vez. Un espacio que el ADMIN haya apagado se
-- salta: no puede impedir que alguien se registre. INTERNA.
CREATE FUNCTION fn_student_starter_items(p_user_id uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_character uuid;
BEGIN
    INSERT INTO user_avatar_items (user_id, product_id, acquired_via)
    SELECT p_user_id, p.id, 'DEFAULT'
      FROM products p
     WHERE p.type = 'AVATAR_ITEM' AND p.avatar_slot <> 'CHARACTER' AND p.price = 0 AND NOT p.is_exclusive AND p.is_active
       AND NOT p.members_only AND NOT p.requires_promotion               -- solo para miembros o de una promoción: no es para todos
    ON CONFLICT (user_id, product_id) DO NOTHING;

    IF NOT EXISTS (SELECT 1 FROM user_avatar_equipped WHERE user_id = p_user_id AND slot <> 'CHARACTER') THEN
        INSERT INTO user_avatar_equipped (user_id, product_id, slot)
        SELECT DISTINCT ON (p.avatar_slot) p_user_id, p.id, p.avatar_slot
          FROM products p
          JOIN user_avatar_items ui ON ui.product_id = p.id AND ui.user_id = p_user_id
          JOIN avatar_slots sl ON sl.code = p.avatar_slot AND sl.is_active
         WHERE p.avatar_asset_key = ANY (string_to_array(fn_setting_text('default_avatar_items'), ','))
         ORDER BY p.avatar_slot, p.created_at
        ON CONFLICT DO NOTHING;
    END IF;

    IF EXISTS (SELECT 1 FROM user_game_stats WHERE user_id = p_user_id AND base_character_id IS NULL) THEN
        SELECT p.id INTO v_character FROM products p
         WHERE p.is_active AND fn_is_starter_character(p) ORDER BY fn_random_uniform() LIMIT 1;
        IF FOUND THEN
            INSERT INTO user_avatar_items (user_id, product_id, acquired_via) VALUES (p_user_id, v_character, 'DEFAULT')
            ON CONFLICT (user_id, product_id) DO NOTHING;
            INSERT INTO user_avatar_equipped (user_id, product_id, slot) VALUES (p_user_id, v_character, 'CHARACTER');
            UPDATE user_game_stats SET base_character_id = v_character WHERE user_id = p_user_id;
        END IF;
    END IF;
END $$;

CREATE FUNCTION fn_users_after_insert() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    INSERT INTO user_game_stats (user_id) VALUES (NEW.id);
    INSERT INTO coin_balances (user_id) VALUES (NEW.id);

    IF NEW.role = 'STUDENT' THEN
        PERFORM fn_student_starter_items(NEW.id);
    END IF;
    RETURN NULL;
END $$;

CREATE TRIGGER trg_users_after_insert
    AFTER INSERT ON users
    FOR EACH ROW EXECUTE FUNCTION fn_users_after_insert();
CREATE TRIGGER trg_90_users_touch
    BEFORE UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();

-- 10.2 Un ítem gratuito nuevo, o que pasa a serlo o se activa después, llega a los estudiantes
--      existentes, salvo a quien lo tenga en un pedido abierto. Los personajes no: cada quien tiene el suyo.
CREATE FUNCTION fn_products_after_write() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    IF NEW.type = 'AVATAR_ITEM' AND NEW.avatar_slot <> 'CHARACTER' AND NEW.price = 0 AND NOT NEW.is_exclusive AND NEW.is_active
       AND NOT NEW.members_only AND NOT NEW.requires_promotion THEN
        INSERT INTO user_avatar_items (user_id, product_id, acquired_via)
        SELECT u.id, NEW.id, 'DEFAULT'
          FROM users u
         WHERE u.role = 'STUDENT' AND u.is_active
           AND NOT EXISTS (SELECT 1 FROM order_items oi JOIN orders o ON o.id = oi.order_id
                            WHERE o.user_id = u.id AND oi.product_id = NEW.id
                              AND o.status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED'))
        ON CONFLICT (user_id, product_id) DO NOTHING;
    END IF;
    RETURN NULL;
END $$;

CREATE TRIGGER trg_products_after_write
    AFTER INSERT OR UPDATE OF price, is_active, is_exclusive, members_only, requires_promotion ON products
    FOR EACH ROW EXECUTE FUNCTION fn_products_after_write();
CREATE TRIGGER trg_90_products_touch
    BEFORE UPDATE ON products
    FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();

-- 10.3 Personaje. Cuánto le cuesta hoy a un estudiante ponerse uno: 0 si es el suyo de siempre, si
--      lo compró o lo ganó, o si le quedan cambios gratis o comprados (producto CHARACTER_CHANGE, que
--      se paga por transferencia, en efectivo o con TC); vacío si no lo puede usar todavía.
CREATE FUNCTION fn_character_change_price(p_user_id uuid, p_product_id uuid) RETURNS numeric
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (
    SELECT CASE WHEN s.base_character_id = p.id OR i.acquired_via <> 'DEFAULT' THEN 0
                WHEN i.id IS NULL AND NOT (p.is_active AND fn_is_starter_character(p)) THEN NULL
                WHEN s.character_changes < fn_setting_int('character_free_changes') OR s.character_credits > 0 THEN 0
                ELSE fn_setting_numeric('character_change_price_tc') END
      FROM products p
      JOIN user_game_stats s ON s.user_id = p_user_id
      LEFT JOIN user_avatar_items i ON i.user_id = s.user_id AND i.product_id = p.id
     WHERE p.id = p_product_id AND p.avatar_slot = 'CHARACTER');
END $$;

-- Los personajes que el estudiante ya puede usar, con lo que le cuesta cada uno. Los que están a la
-- venta salen en fn_get_digital_catalog.
CREATE FUNCTION fn_my_characters()
RETURNS TABLE (product_id uuid, character_name varchar, description text, image_url text, character_key varchar,
               is_current boolean, change_price_tc numeric)
LANGUAGE plpgsql STABLE AS $$
#variable_conflict use_column
BEGIN
    RETURN QUERY
    SELECT p.id, p.name, p.description, p.image_url, p.avatar_asset_key, e.id IS NOT NULL,
           CASE WHEN e.id IS NULL THEN fn_character_change_price(fn_app_user_id(), p.id) ELSE 0 END
      FROM products p
      LEFT JOIN user_avatar_equipped e ON e.product_id = p.id AND e.user_id = fn_app_user_id()
     WHERE p.avatar_slot = 'CHARACTER' AND (e.id IS NOT NULL OR fn_character_change_price(fn_app_user_id(), p.id) IS NOT NULL)
     ORDER BY e.id IS NULL, p.name;
END $$;

-- Cambiar de personaje. Recibe el precio que vio el estudiante: si ya no es ese (gastó el cambio
-- gratis en otro teléfono), se rechaza en lugar de cobrarle por sorpresa. Pedir el que ya lleva
-- puesto no hace nada: un doble toque no cobra dos veces.
CREATE FUNCTION fn_change_character(p_user_id uuid, p_product_id uuid, p_price_tc numeric)
RETURNS TABLE (character_key varchar, paid_tc numeric, balance numeric, character_changes int)
LANGUAGE plpgsql SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE
    v_current uuid;
    v_price   numeric := 0;
    s         user_game_stats%ROWTYPE;
    v_balance numeric;
BEGIN
    PERFORM fn_assert_self(p_user_id);
    PERFORM fn_lock_accounts(ARRAY[p_user_id]);
    PERFORM fn_assert_eligible_student(p_user_id);
    SELECT e.product_id INTO v_current FROM user_avatar_equipped e WHERE e.user_id = p_user_id AND e.slot = 'CHARACTER';

    IF v_current IS DISTINCT FROM p_product_id THEN
        SELECT * INTO s FROM user_game_stats g WHERE g.user_id = p_user_id;
        v_price := fn_character_change_price(p_user_id, p_product_id);
        IF v_price IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Ese personaje no está disponible: primero consíguelo en la tienda';
        END IF;
        IF p_price_tc IS DISTINCT FROM v_price THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007',
                MESSAGE = format('Este cambio cuesta %s %s: confírmalo', trim_scale(v_price), fn_coin_name());
        END IF;
        IF v_price > 0 THEN
            PERFORM fn_assert_consent(p_user_id, 'REGLAMENTO_MONEDAS');
            IF v_price > fn_setting_numeric('wallet_pin_threshold_tc') THEN
                PERFORM fn_assert_step_up(p_user_id);
            END IF;
            SELECT b.balance INTO v_balance FROM coin_balances b WHERE b.user_id = p_user_id;
            IF v_balance < v_price THEN
                RAISE EXCEPTION USING ERRCODE = 'AP006',
                    MESSAGE = format('Saldo insuficiente: tienes %s %s y el cambio cuesta %s', trim_scale(v_balance), fn_coin_name(), trim_scale(v_price));
            END IF;
            PERFORM fn_coin_post(p_user_id, -v_price, 'CHARACTER_CHANGE', 'CHARACTER:' || p_user_id || ':' || s.character_changes,
                                 p_note => (SELECT p.name FROM products p WHERE p.id = p_product_id));
        END IF;
        IF EXISTS (SELECT 1 FROM order_items oi JOIN orders o ON o.id = oi.order_id
                    WHERE o.user_id = p_user_id AND oi.product_id = p_product_id
                      AND o.status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED')) THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Ese personaje está en un pedido tuyo: podrás usarlo cuando se confirme el pago';
        END IF;
        INSERT INTO user_avatar_items (user_id, product_id, acquired_via) VALUES (p_user_id, p_product_id, 'DEFAULT')
        ON CONFLICT (user_id, product_id) DO NOTHING;
        -- Solo cuenta cambiar un inicial por otro; ponerse uno propio, no.
        IF p_product_id IS DISTINCT FROM s.base_character_id
           AND EXISTS (SELECT 1 FROM user_avatar_items i WHERE i.user_id = p_user_id AND i.product_id = p_product_id AND i.acquired_via = 'DEFAULT') THEN
            -- Primero los gratis, después los comprados y al final TiendaCoin.
            IF v_price = 0 AND s.character_changes >= fn_setting_int('character_free_changes') AND s.character_credits > 0 THEN
                PERFORM fn_wallet_apply(p_user_id, 'CHARACTER_CHANGES', -1, 'CHARACTER_CHANGE_USED', 'CHARACTER:' || p_user_id || ':' || s.character_changes);
            END IF;
            UPDATE user_game_stats g SET base_character_id = p_product_id, character_changes = g.character_changes + 1 WHERE g.user_id = p_user_id;
        END IF;
        DELETE FROM user_avatar_equipped e WHERE e.user_id = p_user_id AND e.slot = 'CHARACTER';
        INSERT INTO user_avatar_equipped (user_id, product_id, slot) VALUES (p_user_id, p_product_id, 'CHARACTER');
    END IF;

    RETURN QUERY SELECT p.avatar_asset_key, v_price, b.balance, g.character_changes
                   FROM products p, coin_balances b, user_game_stats g
                  WHERE p.id = p_product_id AND b.user_id = p_user_id AND g.user_id = p_user_id;
END $$;

-- 10.4 Avatar: cupo por espacio. Equipar y quitar lo hace Java con JPA (INSERT y
--      DELETE en user_avatar_equipped, solo filas propias por RLS); el JSON para
--      dibujarlo también lo arma Java con avatar_slots.sort_order. La base
--      garantiza que el ítem sea suyo, vaya en su espacio y no pase del cupo.
CREATE FUNCTION fn_user_avatar_equipped_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE v_max int; v_count int;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended('avatar:' || NEW.user_id || ':' || NEW.slot, 0));
    IF NEW.slot = 'CHARACTER' AND NOT fn_is_privileged() THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'El personaje se cambia con fn_change_character';
    END IF;
    SELECT max_items INTO v_max FROM avatar_slots WHERE code = NEW.slot AND is_active;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = format('El espacio %s no está disponible', NEW.slot);
    END IF;
    SELECT count(*) INTO v_count FROM user_avatar_equipped
     WHERE user_id = NEW.user_id AND slot = NEW.slot AND product_id <> NEW.product_id;
    IF v_count >= v_max THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007',
            MESSAGE = format('El espacio %s admite hasta %s ítem(s): quita uno primero', NEW.slot, v_max);
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_user_avatar_equipped_guard
    BEFORE INSERT OR UPDATE ON user_avatar_equipped
    FOR EACH ROW EXECUTE FUNCTION fn_user_avatar_equipped_guard();

-- 10.5 Códigos físicos: completar tipo, generar lotes y canjear.
CREATE FUNCTION fn_physical_codes_before_write() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    NEW.code := upper(trim(NEW.code));
    IF NEW.reward_product_id IS NULL THEN
        NEW.reward_product_type := NULL;
    ELSE
        SELECT type INTO NEW.reward_product_type FROM products WHERE id = NEW.reward_product_id AND NOT pass_only;
        IF NOT FOUND THEN
            RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'El producto no existe o solo se gana en el Pase';
        END IF;
    END IF;
    IF TG_OP = 'UPDATE' THEN
        IF NEW.redemptions_count < OLD.redemptions_count THEN
            RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'El contador de canjes no retrocede';
        END IF;
        NEW.updated_at := now();
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_physical_codes_before_write
    BEFORE INSERT OR UPDATE ON physical_codes
    FOR EACH ROW EXECUTE FUNCTION fn_physical_codes_before_write();

-- Genera códigos legibles tipo "AC-7KQ2-XH9D" (sin 0/O/1/I para evitar confusiones).
-- p_reward_product_id NULL + p_reward_store_coin = código de fragmentos de TC.
-- Un código con TiendaCoin es dinero: exige el ingreso reciente y el PIN, igual que ajustar monedas.
CREATE FUNCTION fn_generate_physical_codes(
    p_reward_product_id uuid, p_count int,
    p_reward_quantity int DEFAULT 1, p_expires_at timestamptz DEFAULT NULL,
    p_max_redemptions int DEFAULT 1, p_prefix text DEFAULT 'AC',
    p_reward_store_coin numeric DEFAULT NULL
) RETURNS SETOF varchar
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    v_alphabet constant text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';  -- 32 símbolos
    v_code  text;
    v_bytes bytea;
    v_made  int := 0;
    v_admin uuid := fn_assert_actor_role('ADMIN');
BEGIN
    IF p_reward_store_coin IS NOT NULL THEN
        PERFORM fn_assert_recent_login('crear códigos con TiendaCoin');
    END IF;
    IF p_count IS NULL OR p_count NOT BETWEEN 1 AND 5000 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Un lote tiene de 1 a 5000 códigos';
    END IF;
    IF (p_reward_product_id IS NULL) = (p_reward_store_coin IS NULL)
       OR (p_reward_product_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM products WHERE id = p_reward_product_id AND NOT pass_only
               AND type IN ('DIGITAL_HEART', 'DIGITAL_SPIN', 'AVATAR_ITEM', 'CHARACTER_CHANGE')
               AND (type <> 'AVATAR_ITEM' OR p_reward_quantity = 1))) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Un código da un producto digital (de una prenda, uno solo) o TiendaCoin, no los dos';
    END IF;
    IF COALESCE(p_reward_quantity, 0) < 1 OR COALESCE(p_max_redemptions, 0) < 1 OR COALESCE(p_prefix, '') !~* '^[A-Z0-9]{1,12}$'
       OR p_expires_at <= now() OR NOT (COALESCE(p_reward_store_coin, 1) BETWEEN 0.000001 AND 1000000) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007',
            MESSAGE = 'Revisa el lote: cantidad y canjes desde 1, prefijo de 1 a 12 letras o números y un vencimiento futuro';
    END IF;
    WHILE v_made < p_count LOOP
        v_bytes := gen_random_bytes(8);
        SELECT upper(p_prefix) || '-' || string_agg(substr(v_alphabet, get_byte(v_bytes, i) % 32 + 1, 1), ''
                                                    ORDER BY i) FILTER (WHERE i < 4)
               || '-' || string_agg(substr(v_alphabet, get_byte(v_bytes, i) % 32 + 1, 1), ''
                                    ORDER BY i) FILTER (WHERE i >= 4)
          INTO v_code
          FROM generate_series(0, 7) AS i;
        INSERT INTO physical_codes (code, reward_product_id, reward_quantity, reward_store_coin,
                                    max_redemptions, expires_at, created_by)
        VALUES (v_code, p_reward_product_id, p_reward_quantity, p_reward_store_coin,
                p_max_redemptions, p_expires_at, v_admin)
        ON CONFLICT (code) DO NOTHING;
        IF FOUND THEN
            v_made := v_made + 1;
            RETURN NEXT v_code;
        END IF;
    END LOOP;
END $$;

-- Canje atómico: dos canjes simultáneos del último uso no pueden ganar ambos.
CREATE FUNCTION fn_redeem_code(p_user_id uuid, p_code text)
RETURNS TABLE (code varchar, product_id uuid, product_name varchar, quantity int, store_coin numeric)
LANGUAGE plpgsql SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE
    v_code  physical_codes%ROWTYPE;
    v_coins numeric := 0;
    v_plain text := regexp_replace(upper(p_code), '[^A-Z0-9]', '', 'g');   -- sin espacios ni guiones
BEGIN
    PERFORM fn_assert_self(p_user_id);
    PERFORM fn_lock_accounts(ARRAY[p_user_id]);
    PERFORM fn_assert_eligible_student(p_user_id);
    PERFORM fn_assert_consent(p_user_id, 'REGLAMENTO_MONEDAS');

    UPDATE physical_codes pc
       SET redemptions_count = pc.redemptions_count + 1
     WHERE replace(pc.code, '-', '') = v_plain AND pc.is_active
       AND (pc.expires_at IS NULL OR pc.expires_at > now())
       AND pc.redemptions_count < pc.max_redemptions
    RETURNING pc.* INTO v_code;

    IF NOT FOUND THEN
        SELECT * INTO v_code FROM physical_codes pc WHERE replace(pc.code, '-', '') = v_plain;
        RAISE EXCEPTION USING ERRCODE = 'AP004', MESSAGE = CASE
            WHEN v_code.id IS NULL THEN 'El código no existe'
            WHEN NOT v_code.is_active THEN 'El código está desactivado'
            WHEN v_code.expires_at <= now() THEN 'El código expiró'
            ELSE 'El código ya fue utilizado' END;
    END IF;

    IF v_code.reward_product_type = 'AVATAR_ITEM' AND EXISTS (
           SELECT 1 FROM user_avatar_items ui
            WHERE ui.user_id = p_user_id AND ui.product_id = v_code.reward_product_id) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP004', MESSAGE = 'Ya tienes el ítem de este código';
    END IF;

    BEGIN
        INSERT INTO code_redemptions (code_id, user_id) VALUES (v_code.id, p_user_id);
    EXCEPTION WHEN unique_violation THEN
        RAISE EXCEPTION USING ERRCODE = 'AP004', MESSAGE = 'Ya canjeaste este código';
    END;

    IF v_code.reward_store_coin IS NOT NULL THEN
        v_coins := fn_award_store_coin(p_user_id, v_code.reward_store_coin, 'PHYSICAL_CODE',
                                       'CODE:' || v_code.id || ':' || p_user_id);
    ELSIF NOT fn_grant_reward(p_user_id, v_code.reward_product_id, v_code.reward_quantity,
                              'PHYSICAL_CODE', 'CODE:' || v_code.id || ':' || p_user_id) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP011', MESSAGE = 'El premio de este código ya no está disponible';
    END IF;

    RETURN QUERY
        SELECT v_code.code, v_code.reward_product_id,
               (SELECT p.name FROM products p WHERE p.id = v_code.reward_product_id),
               v_code.reward_quantity, v_coins;
END $$;

-- 10.6 Ruleta: giro gratis diario (hora local) o giro extra ganado.
--      · Sorteo ponderado Efraimidis-Spirakis con aleatoriedad criptográfica.
--      · Excluye prendas que ya tiene o tiene en un pedido, ediciones agotadas y productos cuyo
--        stock ya está prometido a otros ganadores: nunca anuncia lo que no puede entregar.
--      · No entrega TiendaCoin ni nada canjeable por dinero, y los giros no se
--        venden: nadie arriesga dinero ni gana dinero girando. Es un juego
--        promocional gratuito (premios: productos, corazones, giros, prendas).
--      · Cada giro, gratis o extra, queda en roulette_spins con su resultado.
--      · Cada streak_bonus_every_days días seguidos de giro gratis, +1 giro extra.
-- ¿Se puede entregar hoy ese premio? Vale para todos: la usan el sorteo y las probabilidades.
CREATE FUNCTION fn_prize_available(p_product_id uuid, p_quantity int) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
BEGIN
    RETURN (
    SELECT p_product_id IS NULL OR EXISTS (
      SELECT 1 FROM products p
       WHERE p.id = p_product_id AND p.is_active
         AND (p.max_supply IS NULL OR fn_avatar_supply_used(p.id) < p.max_supply)
         AND (p.type <> 'PHYSICAL' OR p_quantity
              + (SELECT count(*) FROM user_rewards r WHERE r.product_id = p.id AND r.status = 'AVAILABLE'
                                                       AND (r.expires_at IS NULL OR r.expires_at > now()))
              <= (SELECT COALESCE(SUM(ci.stock), 0) FROM cart_inventory ci JOIN carts c ON c.id = ci.cart_id
                   WHERE ci.product_id = p.id AND c.is_active))));
END $$;

CREATE FUNCTION fn_spin_roulette(p_user_id uuid, p_use_extra_spin boolean DEFAULT FALSE)
RETURNS TABLE (prize_id uuid, prize_label varchar, prize_tier varchar, product_id uuid,
               quantity int, used_free_spin boolean, daily_streak int)
LANGUAGE plpgsql SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE
    v_today    date := fn_local_today();
    v_stats    user_game_stats%ROWTYPE;
    v_prize    roulette_prizes%ROWTYPE;
    v_streak   int;
    v_spin     uuid := fn_new_id();
BEGIN
    PERFORM fn_assert_self(p_user_id);
    SELECT * INTO v_stats FROM user_game_stats s WHERE s.user_id = p_user_id FOR UPDATE;
    PERFORM fn_assert_can_play(p_user_id);

    -- Lo que se puede agotar se bloquea antes de sortear: la última copia la gana uno solo.
    PERFORM 1 FROM products p
     WHERE p.id IN (SELECT rp.product_id FROM roulette_prizes rp WHERE rp.is_active) AND (p.max_supply IS NOT NULL OR p.type = 'PHYSICAL')
     ORDER BY p.id FOR NO KEY UPDATE;
    SELECT rp.* INTO v_prize
      FROM roulette_prizes rp
      LEFT JOIN products p ON p.id = rp.product_id
     WHERE rp.is_active
       AND fn_prize_available(rp.product_id, rp.quantity)
       AND NOT COALESCE(p.type = 'AVATAR_ITEM' AND (
                EXISTS (SELECT 1 FROM user_avatar_items ui WHERE ui.user_id = p_user_id AND ui.product_id = p.id)
             OR EXISTS (SELECT 1 FROM order_items oi JOIN orders o ON o.id = oi.order_id
                         WHERE o.user_id = p_user_id AND oi.product_id = p.id
                           AND o.status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED'))), FALSE)
     ORDER BY -ln(fn_random_uniform()) / rp.weight
     LIMIT 1;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP009', MESSAGE = 'La ruleta no tiene premios configurados';
    END IF;

    IF p_use_extra_spin THEN
        PERFORM fn_wallet_apply(p_user_id, 'SPINS', -1, 'SPIN_USED', 'SPIN:' || v_spin);
        INSERT INTO roulette_spins (id, user_id, spin_date, is_free, prize_id, prize_label)
        VALUES (v_spin, p_user_id, v_today, FALSE, v_prize.id, v_prize.label);
        v_streak := v_stats.daily_streak;
    ELSE
        INSERT INTO roulette_spins (id, user_id, spin_date, is_free, prize_id, prize_label)
        VALUES (v_spin, p_user_id, v_today, TRUE, v_prize.id, v_prize.label)
        ON CONFLICT (user_id, spin_date) WHERE is_free DO NOTHING;
        IF NOT FOUND THEN
            RAISE EXCEPTION USING ERRCODE = 'AP009', MESSAGE = 'Ya usaste tu giro gratis de hoy';
        END IF;
        v_streak := CASE WHEN v_stats.last_free_spin_date = v_today - 1 THEN v_stats.daily_streak + 1 ELSE 1 END;
        UPDATE user_game_stats s
           SET last_free_spin_date = v_today,
               daily_streak = v_streak,
               best_streak = GREATEST(s.best_streak, v_streak)
         WHERE s.user_id = p_user_id;
        -- Premio a la constancia: los giros extra se ganan, no se compran.
        IF fn_setting_int('streak_bonus_every_days') > 0 AND v_streak % fn_setting_int('streak_bonus_every_days') = 0 THEN
            PERFORM fn_wallet_apply(p_user_id, 'SPINS', 1, 'DAILY_ROULETTE',
                                    'STREAK:' || p_user_id || ':' || v_today, NULL,
                                    format('Racha de %s días', v_streak));
        END IF;
    END IF;

    IF v_prize.product_id IS NOT NULL
       AND NOT fn_grant_reward(p_user_id, v_prize.product_id, v_prize.quantity, 'DAILY_ROULETTE', 'ROULETTE:' || v_spin) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP009', MESSAGE = 'Ese premio se acaba de agotar: gira otra vez, tu giro no se gastó';
    END IF;

    RETURN QUERY SELECT v_prize.id, v_prize.label, v_prize.tier, v_prize.product_id,
                        v_prize.quantity, NOT p_use_extra_spin, v_streak;
END $$;

-- 10.7 Juegos. Cada juego tiene sus corazones: los gratis, que vuelven cada día, y los extra, comprados
--      o ganados, que no vencen. Una ronda se juega con los del nivel (3, 3 y 2) o con los que queden,
--      primero los gratis. Si no los pierde todos, los recupera todos y la siguiente empieza completa;
--      si los pierde todos, abandona o deja vencer la ronda, se gastan. Quien gana cobra el premio del
--      nivel y suma una victoria seguida; quien no, corta su racha. Cada domingo todos vuelven a fácil.
--      El juego corre en la PWA, así que quién ganó y su puntaje son datos del cliente: aquí se
--      comprueba que sean creíbles, y los topes acotan cuánto puede ganar un tramposo.
CREATE FUNCTION fn_game_sessions_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_result text[] := ARRAY['status', 'finished_at', 'won', 'hearts_left', 'score', 'reward_store_coin', 'unlocked_level',
                             'bonus_product_id', 'flagged', 'details'];
    v_void   text[] := ARRAY['voided_by', 'voided_at', 'void_note'];
BEGIN
    -- En curso: se cierra una vez y solo cambia su resultado, nunca sus reglas.
    IF OLD.status = 'STARTED' AND NEW.status <> 'STARTED' AND to_jsonb(NEW) - v_result = to_jsonb(OLD) - v_result THEN
        RETURN NEW;
    END IF;
    -- Terminada: un ADMIN puede anularla una vez para el ranking; el puntaje no se toca.
    IF OLD.status = 'FINISHED' AND OLD.voided_at IS NULL AND NEW.voided_at IS NOT NULL
       AND to_jsonb(NEW) - v_void = to_jsonb(OLD) - v_void THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Una partida se cierra una sola vez y su resultado no se edita';
END $$;

-- Abandonar o dejar vencer una partida del nivel más alto corta la racha, como perderla. Si era de otra
-- semana da igual: esa racha ya no cuenta, y la de la nueva empieza con su primera ronda terminada.
CREATE FUNCTION fn_game_sessions_after_close() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    UPDATE user_game_progress SET win_streak = 0
     WHERE user_id = NEW.user_id AND game_code = NEW.game_code AND unlocked_level = NEW.level AND win_streak > 0;
    RETURN NULL;
END $$;

CREATE TRIGGER trg_game_sessions_guard
    BEFORE UPDATE ON game_sessions
    FOR EACH ROW EXECUTE FUNCTION fn_game_sessions_guard();
CREATE TRIGGER trg_game_sessions_after_close
    AFTER UPDATE ON game_sessions
    FOR EACH ROW WHEN (OLD.status = 'STARTED' AND NEW.status IN ('ABANDONED', 'EXPIRED'))
    EXECUTE FUNCTION fn_game_sessions_after_close();
CREATE TRIGGER trg_game_sessions_no_delete
    BEFORE DELETE ON game_sessions
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();

-- La primera compra abre los juegos (RF-GAM-06.12, RN-70): si no, bastaría con abrir varias cuentas para cobrar en cada una. ¿Le falta
-- esa compra a este estudiante? La misma condición que ya usan los referidos y los cupos sin pagar: un pedido entregado, en
-- efectivo o por DeUna, de más de 0. Lo digital pagado por transferencia se entrega al validar el comprobante, así que unos
-- corazones o el Pase también sirven como primera compra.
CREATE FUNCTION fn_games_need_purchase(p_user_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
BEGIN
    PERFORM fn_assert_self(p_user_id);
    RETURN fn_setting_bool('games_require_purchase') AND NOT fn_has_money_purchase(p_user_id);
END $$;

-- Empezar una ronda en un nivel ya abierto esta semana (sin nivel: el más alto que abrió).
-- Exige la primera compra solo aquí: una partida en curso se termina igual.
CREATE FUNCTION fn_game_start(p_user_id uuid, p_game_code text, p_level game_level_enum DEFAULT NULL) RETURNS game_sessions
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    v_g       games%ROWTYPE;
    v_l       game_levels%ROWTYPE;
    v_p       user_game_progress%ROWTYPE;
    v_s       game_sessions%ROWTYPE;
    v_open    game_level_enum;
    v_day     date := fn_local_today();
    v_free    int;                                       -- corazones gratis que le quedan hoy
    v_hearts  int;                                       -- con cuántos juega la ronda
    v_today   int;                                       -- rondas de hoy en todos los juegos
    v_here    int;                                       -- y en este
    v_max     int := fn_setting_int('game_max_sessions_per_day');
BEGIN
    PERFORM fn_assert_self(p_user_id);
    PERFORM 1 FROM user_game_stats WHERE user_id = p_user_id FOR UPDATE;           -- serializa al jugador
    PERFORM fn_assert_can_play(p_user_id);
    SELECT * INTO v_g FROM games WHERE code = lower(p_game_code) AND is_active;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP015', MESSAGE = 'Este juego no está disponible';
    END IF;
    IF fn_games_need_purchase(p_user_id) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP015',
            MESSAGE = 'Para jugar, primero retira una compra pagada en efectivo o por transferencia';
    END IF;
    SELECT count(*), count(*) FILTER (WHERE game_code = v_g.code) INTO v_today, v_here
      FROM game_sessions WHERE user_id = p_user_id AND started_at >= fn_local_midnight(v_day);
    IF v_today >= v_max THEN
        RAISE EXCEPTION USING ERRCODE = 'AP015', MESSAGE = format('Llegaste al máximo de %s partidas por día', v_max);
    END IF;
    IF v_here >= v_g.max_sessions_per_day THEN
        RAISE EXCEPTION USING ERRCODE = 'AP015',
            MESSAGE = format('Llegaste al máximo de %s partidas de %s por día', v_g.max_sessions_per_day, v_g.name);
    END IF;

    UPDATE game_sessions SET status = 'EXPIRED'
     WHERE user_id = p_user_id AND status = 'STARTED' AND expires_at <= now();
    IF EXISTS (SELECT 1 FROM game_sessions WHERE user_id = p_user_id AND status = 'STARTED') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP015', MESSAGE = 'Ya tienes una partida en curso: termínala o abandónala';
    END IF;

    SELECT * INTO v_p FROM user_game_progress WHERE user_id = p_user_id AND game_code = v_g.code;
    v_open := fn_week_level(v_p, fn_game_week_start(v_day));
    p_level := COALESCE(p_level, v_open);
    IF p_level > v_open THEN
        RAISE EXCEPTION USING ERRCODE = 'AP015',
            MESSAGE = 'Todavía no abres ese nivel esta semana: gana seguidas las partidas que pide el anterior';
    END IF;
    SELECT * INTO v_l FROM game_levels WHERE game_code = v_g.code AND level = p_level;
    v_free   := fn_free_hearts(v_p, v_g.daily_hearts, v_day);
    v_hearts := LEAST(v_l.round_hearts, v_free + COALESCE(v_p.hearts, 0));
    IF v_hearts = 0 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP006',
            MESSAGE = format('Te quedaste sin corazones en %s: mañana vuelves a tener %s, o consigue extra', v_g.name, v_g.daily_hearts);
    END IF;

    INSERT INTO game_sessions (user_id, game_code, level, round_hearts, free_hearts, expires_at, round_seconds, min_seconds,
                               goal_score, max_score, max_score_per_second, reward_tc,
                               wins_to_level_up, offer_product_id, offer_quantity, offer_max_per_week)
    VALUES (p_user_id, v_g.code, p_level, v_hearts, LEAST(v_hearts, v_free),
            now() + make_interval(secs => v_l.round_seconds + fn_setting_int('game_grace_seconds')), v_l.round_seconds, v_l.min_seconds,
            v_l.goal_score, v_l.max_score, v_l.max_score_per_second, v_l.reward_tc,
            v_l.wins_to_level_up, v_l.bonus_product_id, v_l.bonus_quantity, v_l.bonus_max_per_week)
    RETURNING * INTO v_s;
    IF v_s.free_hearts > 0 THEN
        INSERT INTO user_game_progress AS g (user_id, game_code, week_start, hearts_day, hearts_used)
        VALUES (p_user_id, v_g.code, fn_game_week_start(v_day), v_day, v_s.free_hearts)
        ON CONFLICT (user_id, game_code) DO UPDATE
           SET hearts_day = v_day, hearts_used = CASE WHEN g.hearts_day = v_day THEN g.hearts_used ELSE 0 END + EXCLUDED.hearts_used;
    END IF;
    IF v_hearts > v_s.free_hearts THEN
        PERFORM fn_wallet_apply(p_user_id, 'HEARTS', v_s.free_hearts - v_hearts, 'HEART_USED', 'GAME:' || v_s.id || ':USED',
                                p_game_code => v_g.code);
    END IF;
    RETURN v_s;
END $$;

-- Toma la partida del propio estudiante. Puede haber terminado ya: quien la llama decide qué hacer con ella. INTERNA.
CREATE FUNCTION fn_game_open_session(p_session_id uuid, p_user_id uuid) RETURNS game_sessions
LANGUAGE plpgsql AS $$
DECLARE v_s game_sessions%ROWTYPE;
BEGIN
    PERFORM fn_assert_self(p_user_id);
    PERFORM fn_lock_accounts(ARRAY[p_user_id]);              -- la cuenta antes que la partida, como en todo lo demás
    SELECT * INTO v_s FROM game_sessions WHERE id = p_session_id AND user_id = p_user_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP015', MESSAGE = 'La partida no existe';
    END IF;
    RETURN v_s;
END $$;

-- ¿Puede ganar ahora el premio extra de ese nivel? Queda, no lo tiene ya y no pasó el tope de la semana.
-- La PWA lo muestra antes de jugar: nadie persigue un premio que no le llegaría. p_week es la semana de la
-- ronda (la que cruza la medianoche del sábado cuenta en la que empezó); sin ella, la actual.
CREATE FUNCTION fn_game_bonus_available(p_user_id uuid, p_l game_levels, p_week date DEFAULT NULL) RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
DECLARE v_week date := COALESCE(p_week, fn_game_week_start(fn_local_today()));
BEGIN
    IF p_l.bonus_product_id IS NULL THEN
        RETURN FALSE;
    END IF;
    RETURN NOT EXISTS (SELECT 1 FROM user_avatar_items i WHERE i.user_id = p_user_id AND i.product_id = p_l.bonus_product_id)
       AND (SELECT count(*) FROM game_sessions s
             WHERE s.user_id = p_user_id AND s.game_code = p_l.game_code AND s.level = p_l.level AND s.bonus_product_id IS NOT NULL
               AND s.started_at >= fn_local_midnight(v_week) AND s.started_at < fn_local_midnight(v_week + 7)) < p_l.bonus_max_per_week
       AND fn_prize_available(p_l.bonus_product_id, p_l.bonus_quantity);
END $$;

-- Anota una ronda terminada en el avance: devuelve los corazones gratis si no los perdió y, en la semana
-- en que empezó, guarda la racha, el nivel y los mejores puntajes. Con las victorias seguidas que pide su
-- nivel más alto abre el siguiente y gana el premio extra, si está disponible para él. p_score es NULL si
-- el puntaje no es creíble. INTERNA.
CREATE FUNCTION fn_game_advance(p_s game_sessions, p_won boolean, p_kept boolean, p_score int, OUT unlocked game_level_enum, OUT bonus uuid)
LANGUAGE plpgsql AS $$
DECLARE
    v_day    date := (p_s.started_at AT TIME ZONE fn_app_tz())::date;
    v_week   date := fn_game_week_start(v_day);
    p        user_game_progress%ROWTYPE;
    v_l      game_levels%ROWTYPE;                         -- el premio extra que ofrecía al empezar
    v_level  game_level_enum;
    v_streak int;
    v_full   boolean := FALSE;                           -- completó la racha
BEGIN
    SELECT * INTO p FROM user_game_progress WHERE user_id = p_s.user_id AND game_code = p_s.game_code;   -- la cuenta ya está bloqueada
    v_level  := fn_week_level(p, v_week);
    v_streak := fn_week_streak(p, v_week);
    IF v_level = p_s.level THEN                          -- los niveles ya superados dan premio, pero no racha
        v_streak := CASE WHEN p_won THEN v_streak + 1 ELSE 0 END;
        IF p_won AND v_streak >= p_s.wins_to_level_up THEN
            v_full   := TRUE;
            v_streak := 0;
            unlocked := (SELECT min(l.level) FROM game_levels l WHERE l.game_code = p_s.game_code AND l.level > p_s.level);
            v_level  := COALESCE(unlocked, v_level);
        END IF;
    END IF;
    IF p.week_start IS DISTINCT FROM v_week THEN         -- semana nueva: los puntajes de la otra ya no cuentan
        p.week_score := 0; p.week_level := NULL; p.week_score_at := NULL;
    END IF;
    IF p_score > p.week_score THEN                       -- en un empate vale el que se logró primero
        p.week_score := p_score; p.week_level := p_s.level; p.week_score_at := now();
    END IF;
    IF p_score > COALESCE(p.best_score, 0) THEN
        p.best_score := p_score; p.best_level := p_s.level; p.best_score_at := now();
    END IF;
    INSERT INTO user_game_progress AS g (user_id, game_code, week_start, unlocked_level, win_streak, week_score, week_level, week_score_at,
                                         best_score, best_level, best_score_at)
    VALUES (p_s.user_id, p_s.game_code, v_week, v_level, v_streak, p.week_score, p.week_level, p.week_score_at,
            COALESCE(p.best_score, 0), p.best_level, p.best_score_at)
    ON CONFLICT (user_id, game_code) DO UPDATE
       SET hearts_used = g.hearts_used - CASE WHEN p_kept AND g.hearts_day = v_day THEN p_s.free_hearts ELSE 0 END,   -- si ya es otro día, los tiene todos
           week_start = EXCLUDED.week_start, unlocked_level = EXCLUDED.unlocked_level, win_streak = EXCLUDED.win_streak,
           week_score = EXCLUDED.week_score, week_level = EXCLUDED.week_level, week_score_at = EXCLUDED.week_score_at,
           best_score = EXCLUDED.best_score, best_level = EXCLUDED.best_level, best_score_at = EXCLUDED.best_score_at;

    IF v_full AND p_s.offer_product_id IS NOT NULL THEN
        v_l.game_code := p_s.game_code;  v_l.level := p_s.level;  v_l.bonus_product_id := p_s.offer_product_id;
        v_l.bonus_quantity := p_s.offer_quantity;  v_l.bonus_max_per_week := p_s.offer_max_per_week;
        -- La última unidad la gana uno solo, igual que en la ruleta.
        PERFORM 1 FROM products WHERE id = v_l.bonus_product_id AND (max_supply IS NOT NULL OR type = 'PHYSICAL') FOR NO KEY UPDATE;
        IF fn_game_bonus_available(p_s.user_id, v_l, v_week)
           AND fn_grant_reward(p_s.user_id, v_l.bonus_product_id, v_l.bonus_quantity, 'GAME', 'GAME:' || p_s.id || ':BONUS') THEN
            bonus := v_l.bonus_product_id;
        END IF;
    END IF;
END $$;

-- Terminar la ronda. p_won lo dice la PWA y aquí se exige lo mínimo para creerle: el tiempo de la
-- ronda, corazones y puntaje. p_hearts_left son los corazones con los que terminó. p_details guarda lo propio de
-- cada juego (líneas, pares, movimientos), sin datos personales. Repetirla devuelve el mismo resultado y no premia otra vez: con mala
-- señal, la PWA reintenta sin saber si la primera llegó. La que se abandonó ya no se puede terminar.
CREATE FUNCTION fn_game_finish(p_session_id uuid, p_user_id uuid, p_won boolean, p_score int,
                               p_hearts_left int DEFAULT NULL, p_details jsonb DEFAULT NULL)
RETURNS game_sessions
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    v_s       game_sessions%ROWTYPE := fn_game_open_session(p_session_id, p_user_id);
    v_elapsed numeric := extract(epoch FROM now() - v_s.started_at);
    v_credit  numeric := 0;
    v_flag    boolean;
    v_won     boolean;
    v_kept    boolean;                                   -- no perdió todos sus corazones: los recupera
    v_adv     record;
BEGIN
    IF v_s.status IN ('FINISHED', 'EXPIRED') THEN
        RETURN v_s;
    ELSIF v_s.status <> 'STARTED' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP015', MESSAGE = 'Saliste de esa partida: ya no se puede terminar';
    END IF;
    IF p_won IS NULL OR p_score IS NULL OR p_score < 0 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP015', MESSAGE = 'Falta si ganó o el puntaje es inválido';
    END IF;
    IF p_details IS NOT NULL AND (jsonb_typeof(p_details) <> 'object' OR octet_length(p_details::text) > 2000) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP015', MESSAGE = 'El detalle de la partida es un objeto de hasta 2.000 bytes';
    END IF;
    IF now() >= v_s.expires_at THEN
        UPDATE game_sessions SET status = 'EXPIRED' WHERE id = v_s.id RETURNING * INTO v_s;
        RETURN v_s;
    END IF;
    IF p_won AND v_elapsed < v_s.min_seconds THEN
        RAISE EXCEPTION USING ERRCODE = 'AP015', MESSAGE = 'La partida es demasiado corta para ganarla';
    END IF;
    IF p_won AND p_score < v_s.goal_score THEN
        RAISE EXCEPTION USING ERRCODE = 'AP015', MESSAGE = format('Para ganar se necesitan %s puntos', v_s.goal_score);
    END IF;
    IF p_won AND COALESCE(p_hearts_left, 0) NOT BETWEEN 1 AND v_s.round_hearts THEN
        RAISE EXCEPTION USING ERRCODE = 'AP015', MESSAGE = format('Para ganar deben quedar de 1 a %s corazones', v_s.round_hearts);
    END IF;

    -- Puntaje imposible para ese nivel o para el tiempo jugado: cuenta como perdida, sin premio.
    v_flag  := p_score > v_s.max_score OR p_score > v_elapsed * v_s.max_score_per_second;
    v_won   := p_won AND NOT v_flag;
    -- Los corazones se gastan solo si los perdió todos en la ronda. Si llegó al final con alguno, pero sin
    -- el puntaje pedido, no gana premio ni suma racha, y los recupera.
    v_kept  := v_won OR (NOT v_flag AND v_elapsed >= v_s.round_seconds - 2 AND COALESCE(p_hearts_left BETWEEN 1 AND v_s.round_hearts, FALSE));
    IF v_kept AND v_s.round_hearts > v_s.free_hearts THEN
        PERFORM fn_wallet_apply(p_user_id, 'HEARTS', v_s.round_hearts - v_s.free_hearts, 'HEART_RETURNED', 'GAME:' || v_s.id || ':RETURNED',
                                p_game_code => v_s.game_code);
    END IF;
    IF v_won THEN
        v_credit := fn_award_store_coin(p_user_id, v_s.reward_tc, 'GAME_REWARD', 'GAME:' || v_s.id || ':REWARD', TRUE, NULL, v_s.id);
    END IF;
    v_adv := fn_game_advance(v_s, v_won, v_kept, CASE WHEN NOT v_flag THEN p_score END);
    UPDATE game_sessions
       SET status = 'FINISHED', finished_at = now(), won = v_won, score = p_score, reward_store_coin = v_credit,
           hearts_left = CASE WHEN v_kept THEN p_hearts_left ELSE 0 END,
           unlocked_level = v_adv.unlocked, bonus_product_id = v_adv.bonus, flagged = v_flag, details = p_details
     WHERE id = v_s.id
    RETURNING * INTO v_s;
    IF NOT v_flag THEN
        PERFORM fn_pass_track(p_user_id, v_s.game_code, v_s.level, v_won);
    END IF;
    RETURN v_s;
END $$;

-- Salir de una partida sin terminarla: libera al estudiante para empezar otra. Cuenta como perdida y
-- en el tope del día. Si ya había terminado, la devuelve como quedó.
CREATE FUNCTION fn_game_abandon(p_session_id uuid, p_user_id uuid) RETURNS game_sessions
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_s game_sessions%ROWTYPE := fn_game_open_session(p_session_id, p_user_id);
BEGIN
    IF v_s.status = 'STARTED' THEN
        UPDATE game_sessions SET status = 'ABANDONED' WHERE id = v_s.id RETURNING * INTO v_s;
    END IF;
    RETURN v_s;
END $$;

-- El ADMIN saca del ranking una partida con trampa y recalcula sus mejores puntajes sin ella. No quita
-- las monedas ya ganadas (eso es fn_coin_admin_adjust) ni cambia un podio ya cerrado.
CREATE FUNCTION fn_admin_void_game_session(p_session_id uuid, p_note text) RETURNS game_sessions
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_admin uuid := fn_assert_actor_role('ADMIN'); v_s game_sessions%ROWTYPE;
BEGIN
    IF NULLIF(trim(p_note), '') IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Indica por qué se anula la partida';
    END IF;
    PERFORM fn_lock_accounts(ARRAY[(SELECT user_id FROM game_sessions WHERE id = p_session_id)]);
    UPDATE game_sessions SET voided_by = v_admin, voided_at = now(), void_note = trim(p_note)
     WHERE id = p_session_id AND status = 'FINISHED' AND voided_at IS NULL
    RETURNING * INTO v_s;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP015', MESSAGE = 'Solo se anula, una vez, una partida terminada';
    END IF;
    UPDATE user_game_progress g
       SET (week_score, week_level, week_score_at) = (SELECT COALESCE(max(x.score), 0), (array_agg(x.level))[1], max(x.finished_at)
              FROM (SELECT s.score, s.level, s.finished_at FROM game_sessions s
                     WHERE s.user_id = g.user_id AND s.game_code = g.game_code AND s.status = 'FINISHED' AND NOT s.flagged AND s.voided_at IS NULL
                       AND s.score > 0 AND s.started_at >= fn_local_midnight(g.week_start) AND s.started_at < fn_local_midnight(g.week_start + 7)
                     ORDER BY s.score DESC, s.finished_at LIMIT 1) x),
           (best_score, best_level, best_score_at) = (SELECT COALESCE(max(x.score), 0), (array_agg(x.level))[1], max(x.finished_at)
              FROM (SELECT s.score, s.level, s.finished_at FROM game_sessions s
                     WHERE s.user_id = g.user_id AND s.game_code = g.game_code AND s.status = 'FINISHED' AND NOT s.flagged AND s.voided_at IS NULL
                       AND s.score > 0
                     ORDER BY s.score DESC, s.finished_at LIMIT 1) x)
     WHERE g.user_id = v_s.user_id AND g.game_code = v_s.game_code;
    PERFORM fn_audit_security('GAME_SESSION_VOIDED', v_s.user_id,
                              jsonb_build_object('session', v_s.id, 'game', v_s.game_code, 'score', v_s.score, 'note', trim(p_note)));
    RETURN v_s;
END $$;

-- El ADMIN devuelve al nivel fácil, y sin racha, a quien hizo trampa en un juego, sin esperar al domingo.
-- Sus corazones, que pudo haber comprado, no se tocan.
CREATE FUNCTION fn_admin_reset_game_progress(p_user_id uuid, p_game_code text, p_note text) RETURNS user_game_progress
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_old user_game_progress%ROWTYPE; v_new user_game_progress%ROWTYPE;
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    IF NULLIF(trim(p_note), '') IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Indica por qué se reinicia su avance';
    END IF;
    PERFORM fn_lock_accounts(ARRAY[p_user_id]);
    SELECT * INTO v_old FROM user_game_progress WHERE user_id = p_user_id AND game_code = p_game_code FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP015', MESSAGE = 'Ese estudiante no tiene avance en ese juego';
    END IF;
    UPDATE user_game_progress SET unlocked_level = 'EASY', win_streak = 0
     WHERE user_id = p_user_id AND game_code = p_game_code RETURNING * INTO v_new;
    PERFORM fn_audit_security('GAME_PROGRESS_RESET', p_user_id,
                              jsonb_build_object('game', p_game_code, 'level', v_old.unlocked_level, 'streak', v_old.win_streak, 'note', trim(p_note)));
    RETURN v_new;
END $$;

-- 10.8 Votos del mejor avatar del mes. Solo se vota por quien sale en vw_public_profiles.
CREATE FUNCTION fn_avatar_votes_before_insert() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE v_month date := fn_month_start(fn_local_today());
BEGIN
    NEW.period_month := COALESCE(NEW.period_month, v_month);
    IF NOT fn_is_privileged() AND NEW.voter_id IS DISTINCT FROM fn_app_user_id() THEN
        RAISE EXCEPTION USING ERRCODE = 'AP005', MESSAGE = 'Solo puedes votar con tu propia cuenta';
    END IF;
    IF NEW.period_month <> v_month THEN
        RAISE EXCEPTION USING ERRCODE = 'AP005', MESSAGE = 'Solo se vota en el mes en curso';
    END IF;
    BEGIN
        PERFORM fn_assert_eligible_student(NEW.voter_id);
    EXCEPTION WHEN SQLSTATE 'AP003' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP005',
            MESSAGE = 'Votante y candidato deben ser estudiantes activos y no bloqueados';
    END;
    IF NOT EXISTS (SELECT 1 FROM vw_public_profiles WHERE user_id = NEW.target_user_id) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP005', MESSAGE = 'Ese estudiante no participa en el concurso';
    END IF;
    -- Serializa los votos del mismo votante para que el límite no tenga carreras
    -- (candado de transacción: no exige permisos sobre ninguna tabla).
    PERFORM pg_advisory_xact_lock(hashtextextended('vote:' || NEW.voter_id, 0));
    IF (SELECT count(*) FROM avatar_votes
         WHERE voter_id = NEW.voter_id AND period_month = NEW.period_month)
       >= fn_setting_int('max_avatar_votes_per_month') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP005', MESSAGE = 'Ya usaste tus votos de este mes';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_avatar_votes_before_insert
    BEFORE INSERT ON avatar_votes
    FOR EACH ROW EXECUTE FUNCTION fn_avatar_votes_before_insert();


-- 10.9 Pase AmaiCoin: temporadas de 10 niveles ---------------------------------
--      · Una temporada a la vez, de pass_season_months meses. Cada nivel tiene misiones: jugar, ganar o
--        comprar en el carrito. Siempre se puede completar sin gastar dinero.
--      · Cada nivel da su premio gratuito a todos y otro a quien compró el Pase; si lo compra después,
--        recibe juntos los de los niveles que ya completó. Los marcos solo salen en el nivel 10 comprado.
--      · Mientras dura la temporada, el Pase comprado también da puntos x pass_points_multiplier,
--        fragmentos y corazones extra por comprar, y lo exclusivo. Nunca da giros, y su lado comprado
--        tampoco da TiendaCoin: con el Pase no se compra suerte ni monedas.
--      · Empezada la temporada, sus premios no cambian y sus misiones solo se hacen más fáciles.
-- Temporada en curso ese día (vacío: ninguna).
CREATE FUNCTION fn_pass_season_id(p_day date DEFAULT NULL) RETURNS uuid
LANGUAGE plpgsql STABLE AS $$
DECLARE v_day date := COALESCE(p_day, fn_local_today());
BEGIN
    RETURN (SELECT id FROM pass_seasons WHERE starts_on <= v_day AND ends_on >= v_day);
END $$;

-- ¿Tiene comprado el Pase de la temporada de ese momento? Y hasta cuándo. Con los permisos de quien
-- llama: un estudiante no puede averiguar si otro tiene el Pase; dentro de la API ven todas las filas.
CREATE FUNCTION fn_pass_active(p_user_id uuid, p_at timestamptz DEFAULT now()) RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN EXISTS (SELECT 1 FROM user_pass_progress
                    WHERE user_id = p_user_id AND premium_at <= p_at AND season_id = fn_pass_season_id((p_at AT TIME ZONE fn_app_tz())::date));
END $$;

CREATE FUNCTION fn_pass_ends_at(p_user_id uuid) RETURNS timestamptz
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (SELECT fn_local_midnight(s.ends_on + 1) FROM pass_seasons s
             WHERE s.id = fn_pass_season_id() AND EXISTS (SELECT 1 FROM user_pass_progress p
                                                           WHERE p.user_id = p_user_id AND p.season_id = s.id AND p.premium_at IS NOT NULL));
END $$;

-- ¿Se puede cumplir hoy esa misión? No, si su juego está apagado o su producto dejó de venderse: esas no
-- se exigen, para que nadie quede atascado.
CREATE FUNCTION fn_mission_available(m pass_missions) RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
BEGIN
    IF m.kind IN ('PLAY_GAMES', 'WIN_GAMES') THEN
        RETURN EXISTS (SELECT 1 FROM games WHERE is_active AND (m.game_code IS NULL OR code = m.game_code));
    END IF;
    RETURN m.product_id IS NULL OR EXISTS (SELECT 1 FROM products p WHERE p.id = m.product_id AND p.is_active
                                              AND NOT (p.is_exclusive OR p.is_special OR p.requires_promotion));
END $$;

-- Entrega los premios de una pista entre dos niveles. Cada nivel se entrega una sola vez: al completarlo o,
-- si compró el Pase después, al activarlo (uq_user_pass_reward lo asegura). INTERNA.
CREATE FUNCTION fn_pass_give(p_user_id uuid, p_season_id uuid, p_from int, p_to int, p_track pass_track_enum) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE r pass_rewards%ROWTYPE; v_key text; v_dup numeric;
BEGIN
    FOR r IN SELECT * FROM pass_rewards
              WHERE season_id = p_season_id AND track = p_track AND level BETWEEN p_from AND p_to ORDER BY level LOOP
        v_key := 'PASS:' || r.id || ':' || p_user_id;
        v_dup := NULL;
        -- Si ya tiene la prenda (se repitió de otra temporada), recibe monedas a cambio.
        IF r.product_id IS NOT NULL AND NOT fn_grant_reward(p_user_id, r.product_id, r.quantity, 'PASS', v_key) THEN
            v_dup := fn_setting_numeric('pass_duplicate_tc');
        END IF;
        IF COALESCE(r.store_coin, 0) + COALESCE(v_dup, 0) > 0 THEN
            PERFORM fn_award_store_coin(p_user_id, COALESCE(r.store_coin, 0) + COALESCE(v_dup, 0), 'PASS_REWARD', v_key || ':TC',
                                        p_note => format('Nivel %s del Pase', r.level));
        END IF;
        INSERT INTO user_pass_rewards (user_id, reward_id, duplicate_tc) VALUES (p_user_id, r.id, v_dup);
    END LOOP;
END $$;

-- Activa el Pase comprado (o regalado) y entrega los premios de los niveles ya completados. Vale para la
-- temporada en curso o, entre dos temporadas, para la que viene. FALSE si ya lo tenía. INTERNA: quien la
-- llama ya bloqueó la cuenta.
CREATE FUNCTION fn_pass_activate(p_user_id uuid, p_order_id uuid DEFAULT NULL) RETURNS boolean
LANGUAGE plpgsql AS $$
DECLARE
    v_season uuid := COALESCE(fn_pass_season_id(), (SELECT id FROM pass_seasons WHERE starts_on > fn_local_today() ORDER BY starts_on LIMIT 1));
    v_level  int;
BEGIN
    IF v_season IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP014', MESSAGE = 'No hay una temporada del Pase en curso ni programada';
    END IF;
    INSERT INTO user_pass_progress AS p (user_id, season_id, premium_at, premium_order_id) VALUES (p_user_id, v_season, now(), p_order_id)
    ON CONFLICT (user_id, season_id) DO UPDATE SET premium_at = now(), premium_order_id = p_order_id WHERE p.premium_at IS NULL
    RETURNING level INTO v_level;
    IF NOT FOUND THEN
        RETURN FALSE;
    END IF;
    PERFORM fn_pass_give(p_user_id, v_season, 1, v_level, 'PREMIUM');
    RETURN TRUE;
END $$;

-- Suma a las misiones del nivel en curso una ronda terminada (p_game, p_level, p_won) o una compra
-- entregada (p_order_id). Al cumplir las que pide, completa el nivel, entrega sus premios y abre el
-- siguiente, cuyas misiones empiezan de cero. INTERNA: quien la llama ya bloqueó la cuenta.
CREATE FUNCTION fn_pass_track(p_user_id uuid, p_game text DEFAULT NULL, p_level game_level_enum DEFAULT NULL, p_won boolean DEFAULT NULL,
                              p_order_id uuid DEFAULT NULL) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE
    v_season uuid := fn_pass_season_id();
    p        user_pass_progress%ROWTYPE;
    v_usd    numeric;
    v_need   int;
    v_done   int;                                        -- misiones cumplidas del nivel
    v_open   int;                                        -- sin cumplir, pero que hoy se pueden cumplir
BEGIN
    IF v_season IS NULL THEN
        RETURN;
    END IF;
    SELECT * INTO p FROM user_pass_progress WHERE user_id = p_user_id AND season_id = v_season;
    IF NOT FOUND THEN
        INSERT INTO user_pass_progress (user_id, season_id) VALUES (p_user_id, v_season) RETURNING * INTO p;
    END IF;
    IF p.level = 10 THEN
        RETURN;
    END IF;

    IF p_order_id IS NULL THEN
        INSERT INTO user_pass_missions AS u (user_id, mission_id, progress, completed_at)
        SELECT p_user_id, m.id, 1, CASE WHEN m.target = 1 THEN now() END
          FROM pass_missions m
         WHERE m.season_id = v_season AND m.level = p.level + 1
           AND (m.kind = 'PLAY_GAMES' OR (m.kind = 'WIN_GAMES' AND p_won))
           AND (m.game_code IS NULL OR m.game_code = p_game) AND (m.game_level IS NULL OR p_level >= m.game_level)
        ON CONFLICT (user_id, mission_id) DO UPDATE
           SET progress = u.progress + 1, updated_at = now(),
               completed_at = CASE WHEN u.progress + 1 >= (SELECT target FROM pass_missions WHERE id = u.mission_id) THEN now() END
         WHERE u.completed_at IS NULL;
    ELSE
        SELECT SUM(oi.line_total) INTO v_usd FROM order_items oi JOIN products x ON x.id = oi.product_id
         WHERE oi.order_id = p_order_id AND x.type = 'PHYSICAL' AND NOT oi.is_free_reward;
        INSERT INTO user_pass_missions AS u (user_id, mission_id, progress, completed_at)
        SELECT p_user_id, m.id, LEAST(n.units, m.target), CASE WHEN n.units >= m.target THEN now() END
          FROM pass_missions m
         CROSS JOIN LATERAL (SELECT CASE m.kind WHEN 'BUY_ORDERS' THEN (v_usd >= m.min_order_usd)::int
                                    ELSE (SELECT SUM(oi.quantity)::int FROM order_items oi JOIN products x ON x.id = oi.product_id
                                           WHERE oi.order_id = p_order_id AND x.type = 'PHYSICAL' AND NOT oi.is_free_reward
                                             AND (m.product_id IS NULL OR oi.product_id = m.product_id)) END AS units) n
         WHERE m.season_id = v_season AND m.level = p.level + 1 AND m.kind IN ('BUY_ORDERS', 'BUY_PRODUCTS') AND n.units > 0
        ON CONFLICT (user_id, mission_id) DO UPDATE
           SET progress = LEAST(u.progress + EXCLUDED.progress, (SELECT target FROM pass_missions WHERE id = u.mission_id)), updated_at = now(),
               completed_at = CASE WHEN u.progress + EXCLUDED.progress >= (SELECT target FROM pass_missions WHERE id = u.mission_id) THEN now() END
         WHERE u.completed_at IS NULL;
    END IF;

    SELECT l.missions_required, count(u.completed_at), count(*) FILTER (WHERE u.completed_at IS NULL AND fn_mission_available(m))
      INTO v_need, v_done, v_open
      FROM pass_levels l
      JOIN pass_missions m ON m.season_id = l.season_id AND m.level = l.level
      LEFT JOIN user_pass_missions u ON u.mission_id = m.id AND u.user_id = p_user_id
     WHERE l.season_id = v_season AND l.level = p.level + 1
     GROUP BY l.missions_required;
    IF v_done >= GREATEST(LEAST(v_need, v_done + v_open), 1) THEN
        UPDATE user_pass_progress SET level = level + 1 WHERE id = p.id;
        PERFORM fn_pass_give(p_user_id, v_season, p.level + 1, p.level + 1, 'FREE');
        IF p.premium_at IS NOT NULL THEN
            PERFORM fn_pass_give(p_user_id, v_season, p.level + 1, p.level + 1, 'PREMIUM');
        END IF;
    END IF;
END $$;

-- El Pase no se quita ni baja de nivel.
CREATE FUNCTION fn_user_pass_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.user_id, NEW.season_id) IS DISTINCT FROM (OLD.user_id, OLD.season_id) OR NEW.level < OLD.level
       OR (OLD.premium_at IS NOT NULL AND (NEW.premium_at, NEW.premium_order_id) IS DISTINCT FROM (OLD.premium_at, OLD.premium_order_id)) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'El Pase no se quita ni baja de nivel';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_10_user_pass_guard
    BEFORE UPDATE ON user_pass_progress
    FOR EACH ROW EXECUTE FUNCTION fn_user_pass_guard();
CREATE TRIGGER trg_90_user_pass_touch
    BEFORE UPDATE ON user_pass_progress
    FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();
CREATE TRIGGER trg_user_pass_no_delete
    BEFORE DELETE ON user_pass_progress
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();
CREATE TRIGGER trg_user_pass_rewards_immutable
    BEFORE UPDATE OR DELETE ON user_pass_rewards
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();

-- Niveles, misiones y premios de una temporada. Mientras no empieza, el ADMIN los cambia libremente;
-- después, los premios quedan fijos y las misiones solo se hacen más fáciles.
CREATE FUNCTION fn_pass_config_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE v_starts date; p products%ROWTYPE; v_ok boolean;
BEGIN
    IF TG_OP = 'UPDATE' AND NEW.season_id <> OLD.season_id THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Un nivel, una misión o un premio no cambia de temporada';
    END IF;
    SELECT starts_on INTO v_starts FROM pass_seasons WHERE id = CASE WHEN TG_OP = 'DELETE' THEN OLD.season_id ELSE NEW.season_id END;
    IF v_starts <= fn_local_today() THEN
        v_ok := TG_OP = 'UPDATE' AND TG_TABLE_NAME <> 'pass_rewards';
        IF v_ok AND TG_TABLE_NAME = 'pass_levels' THEN
            v_ok := NEW.level = OLD.level AND NEW.missions_required <= OLD.missions_required;
        ELSIF v_ok THEN
            v_ok := to_jsonb(NEW) - ARRAY['title', 'sort_order', 'target', 'min_order_usd'] = to_jsonb(OLD) - ARRAY['title', 'sort_order', 'target', 'min_order_usd']
                    AND NEW.target <= OLD.target AND COALESCE(NEW.min_order_usd <= OLD.min_order_usd, TRUE);
        END IF;
        IF NOT v_ok THEN
            RAISE EXCEPTION USING ERRCODE = 'AP002',
                MESSAGE = 'La temporada ya empezó: sus premios no cambian y sus misiones solo se pueden hacer más fáciles';
        END IF;
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    IF TG_TABLE_NAME = 'pass_levels' THEN
        RETURN NEW;
    END IF;
    SELECT * INTO p FROM products WHERE id = NEW.product_id;
    IF NOT FOUND THEN                                    -- premio en monedas o misión sin producto
        RETURN NEW;
    END IF;
    IF TG_TABLE_NAME = 'pass_missions' THEN
        IF p.type <> 'PHYSICAL' OR p.is_exclusive OR p.is_special OR p.requires_promotion THEN
            RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'La misión de compra pide un producto del carrito que se pague con dinero';
        END IF;
        RETURN NEW;
    END IF;
    IF p.type IN ('PASS', 'DIGITAL_SPIN') OR p.max_supply IS NOT NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016',
            MESSAGE = 'El Pase no da giros, ediciones limitadas ni otro Pase';
    END IF;
    IF p.pass_only AND (NEW.track <> 'PREMIUM' OR (p.avatar_slot = 'FRAME' AND NEW.level <> 10)) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016',
            MESSAGE = 'Lo exclusivo del Pase va en los premios comprados, y un marco solo en el nivel 10';
    END IF;
    IF p.type = 'AVATAR_ITEM' AND (NEW.quantity <> 1 OR fn_is_starter_character(p)) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'Una prenda se gana de a una, y un personaje inicial no es un premio';
    END IF;
    RETURN NEW;
END $$;

-- Una temporada con fecha tiene sus 10 niveles completos: cada uno con premio para quien compró el Pase y
-- con misiones de juego suficientes para pasarlo sin comprar nada. INTERNA.
CREATE FUNCTION fn_pass_season_check(p_season_id uuid) RETURNS void
LANGUAGE plpgsql STABLE AS $$
DECLARE v_bad int;
BEGIN
    SELECT min(n) INTO v_bad
      FROM generate_series(1, 10) n
      LEFT JOIN pass_levels l ON l.season_id = p_season_id AND l.level = n
     WHERE l.id IS NULL
        OR l.missions_required > (SELECT count(*) FROM pass_missions m WHERE m.season_id = p_season_id AND m.level = n AND m.kind IN ('PLAY_GAMES', 'WIN_GAMES'))
        OR NOT EXISTS (SELECT 1 FROM pass_rewards r WHERE r.season_id = p_season_id AND r.level = n AND r.track = 'PREMIUM');
    IF v_bad IS NOT NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016',
            MESSAGE = format('El nivel %s está incompleto: necesita su premio comprado y misiones de juego suficientes para pasarlo sin comprar', v_bad);
    END IF;
END $$;

CREATE FUNCTION fn_pass_config_check() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_id uuid := CASE WHEN TG_OP = 'DELETE' THEN OLD.season_id ELSE NEW.season_id END;
BEGIN
    IF EXISTS (SELECT 1 FROM pass_seasons WHERE id = v_id AND starts_on IS NOT NULL) THEN
        PERFORM fn_pass_season_check(v_id);
    END IF;
    RETURN NULL;
END $$;

DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['pass_levels', 'pass_missions', 'pass_rewards'] LOOP
        EXECUTE format('CREATE TRIGGER trg_10_%s_guard BEFORE INSERT OR UPDATE OR DELETE ON %I
                        FOR EACH ROW EXECUTE FUNCTION fn_pass_config_guard()', t, t);
        EXECUTE format('CREATE CONSTRAINT TRIGGER trg_%s_check AFTER INSERT OR UPDATE OR DELETE ON %I
                        DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fn_pass_config_check()', t, t);
    END LOOP;
END $$;

-- Una temporada con fecha no se borra: antes se le quita la fecha, y solo si aún no empieza.
CREATE FUNCTION fn_pass_seasons_no_delete() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.starts_on IS NOT NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Solo se borra un borrador sin fechas';
    END IF;
    RETURN OLD;
END $$;

CREATE TRIGGER trg_10_pass_seasons_no_delete
    BEFORE DELETE ON pass_seasons
    FOR EACH ROW EXECUTE FUNCTION fn_pass_seasons_no_delete();

-- Copia la última temporada con fecha (o, si no hay, el último borrador) como borrador nuevo. Cada prenda exclusiva se cambia por otra del mismo espacio que
-- nunca se haya usado; si no queda ninguna, se repite, y quien ya la tenga recibirá pass_duplicate_tc.
-- INTERNA.
CREATE FUNCTION fn_pass_copy_season(p_name text DEFAULT NULL) RETURNS uuid
LANGUAGE plpgsql AS $$
DECLARE v_from pass_seasons%ROWTYPE; v_new uuid; v_number int; r record; v_item uuid;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended('pass-seasons', 0));
    SELECT * INTO v_from FROM pass_seasons ORDER BY starts_on DESC NULLS LAST, number DESC LIMIT 1;     -- la última con fecha
    v_number := (SELECT COALESCE(max(number), 0) + 1 FROM pass_seasons);
    INSERT INTO pass_seasons (number, name, created_by)
    VALUES (v_number, COALESCE(NULLIF(trim(p_name), ''), 'Temporada ' || v_number), fn_app_user_id())
    RETURNING id INTO v_new;
    INSERT INTO pass_levels (season_id, level, missions_required) SELECT v_new, level, missions_required FROM pass_levels WHERE season_id = v_from.id;
    INSERT INTO pass_missions (season_id, level, title, kind, target, game_code, game_level, product_id, min_order_usd, sort_order)
    SELECT v_new, level, title, kind, target, game_code, game_level, product_id, min_order_usd, sort_order FROM pass_missions WHERE season_id = v_from.id;
    FOR r IN SELECT w.*, p.pass_only, p.avatar_slot FROM pass_rewards w LEFT JOIN products p ON p.id = w.product_id
              WHERE w.season_id = v_from.id ORDER BY w.level, w.track LOOP
        v_item := r.product_id;
        IF r.pass_only THEN
            v_item := COALESCE((SELECT p.id FROM products p
                                 WHERE p.pass_only AND p.is_active AND p.avatar_slot = r.avatar_slot
                                   AND NOT EXISTS (SELECT 1 FROM pass_rewards x WHERE x.product_id = p.id)
                                 ORDER BY p.created_at, p.avatar_asset_key LIMIT 1), r.product_id);
        END IF;
        INSERT INTO pass_rewards (season_id, level, track, product_id, quantity, store_coin)
        VALUES (v_new, r.level, r.track, v_item, r.quantity, r.store_coin);
    END LOOP;
    RETURN v_new;
END $$;

-- El ADMIN crea la siguiente temporada, copiada de la última, para retocarla antes de darle fecha.
CREATE FUNCTION fn_admin_create_pass_season(p_name text DEFAULT NULL) RETURNS pass_seasons
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_s pass_seasons%ROWTYPE; v_id uuid;
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    v_id := fn_pass_copy_season(p_name);
    SELECT * INTO v_s FROM pass_seasons WHERE id = v_id;
    PERFORM fn_audit_security('PASS_SEASON_CREATED', NULL, jsonb_build_object('season', v_s.number, 'name', v_s.name));
    RETURN v_s;
END $$;

-- El ADMIN le da fecha a una temporada. Sin p_ends_on dura pass_season_months meses. Si aún no empieza se
-- puede mover, o quitarle la fecha (p_starts_on vacío); si ya empezó, solo alargar: hay Pases vendidos.
CREATE FUNCTION fn_admin_schedule_pass_season(p_season_id uuid, p_starts_on date, p_ends_on date DEFAULT NULL) RETURNS pass_seasons
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_s pass_seasons%ROWTYPE; v_today date := fn_local_today();
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    PERFORM pg_advisory_xact_lock(hashtextextended('pass-seasons', 0));
    SELECT * INTO v_s FROM pass_seasons WHERE id = p_season_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'La temporada no existe';
    END IF;
    p_ends_on := CASE WHEN p_starts_on IS NOT NULL
                      THEN COALESCE(p_ends_on, (p_starts_on + make_interval(months => fn_setting_int('pass_season_months')))::date - 1) END;
    IF v_s.starts_on <= v_today THEN
        IF v_s.ends_on < v_today OR p_starts_on IS DISTINCT FROM v_s.starts_on OR p_ends_on < v_s.ends_on THEN
            RAISE EXCEPTION USING ERRCODE = 'AP002', MESSAGE = 'Una temporada en curso solo se puede alargar';
        END IF;
    ELSIF p_starts_on < v_today THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'La temporada empieza hoy o después';
    END IF;
    IF p_starts_on IS NOT NULL THEN
        IF p_ends_on - p_starts_on < 29 THEN
            RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'Una temporada dura al menos 30 días';
        END IF;
        IF fn_current_document_version('REGLAMENTO_MONEDAS') IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP017', MESSAGE = 'Publica antes el reglamento de monedas';
        END IF;
        PERFORM fn_pass_season_check(p_season_id);
    END IF;
    BEGIN
        UPDATE pass_seasons SET starts_on = p_starts_on, ends_on = p_ends_on WHERE id = p_season_id RETURNING * INTO v_s;
    EXCEPTION WHEN exclusion_violation THEN
        RAISE EXCEPTION USING ERRCODE = 'AP016', MESSAGE = 'Esas fechas se cruzan con otra temporada';
    END;
    PERFORM fn_audit_security('PASS_SEASON_SCHEDULED', NULL, jsonb_build_object('season', v_s.number, 'from', p_starts_on, 'to', p_ends_on));
    RETURN v_s;
END $$;

-- Regalo del Pase de la temporada. Repetirlo no hace nada y devuelve FALSE: ya lo tiene.
CREATE FUNCTION fn_admin_grant_pass(p_user_id uuid, p_note text) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    PERFORM fn_assert_recent_login('regalar el Pase');
    IF NULLIF(trim(p_note), '') IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Indica el motivo del regalo';
    END IF;
    PERFORM fn_lock_accounts(ARRAY[p_user_id]);
    PERFORM fn_assert_account_open(p_user_id, TRUE);
    IF EXISTS (SELECT 1 FROM order_items oi JOIN orders o ON o.id = oi.order_id JOIN products p ON p.id = oi.product_id
                WHERE o.user_id = p_user_id AND p.type = 'PASS' AND o.status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED')) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Ya lo está comprando: resuelve antes ese pedido';
    END IF;
    IF NOT fn_pass_activate(p_user_id) THEN
        RETURN FALSE;
    END IF;
    PERFORM fn_audit_security('PASS_GRANTED', p_user_id, jsonb_build_object('note', trim(p_note)));
    RETURN TRUE;
END $$;

-- 10.10 Programa de referidos ------------------------------------------------------
--      El estudiante nuevo ingresa el código de quien lo invitó dentro de
--      referral_window_days y antes de su primera compra con dinero. Si esa primera compra,
--      al entregarse, es de al menos referral_min_order_usd, ambos reciben referral_bonus_tc. Las
--      siguientes no lo activan: el premio es por traer un cliente nuevo.
--      Quien invita cobra como mucho referral_max_per_month premios al mes.
-- ¿Ya retiró alguna compra pagada con dinero, además de p_except_order? INTERNA.
CREATE FUNCTION fn_has_money_purchase(p_user_id uuid, p_except_order uuid DEFAULT NULL) RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (
    SELECT EXISTS (SELECT 1 FROM orders
                    WHERE user_id = p_user_id AND status = 'DELIVERED' AND payment_method IN ('CASH', 'DEUNA')
                      AND total_amount > 0 AND id IS DISTINCT FROM p_except_order));
END $$;

CREATE FUNCTION fn_set_referrer(p_user_id uuid, p_referral_code text) RETURNS users
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE u users%ROWTYPE; r users%ROWTYPE;
BEGIN
    PERFORM fn_assert_self(p_user_id);
    IF NOT fn_setting_bool('referral_enabled') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP014', MESSAGE = 'El programa de referidos no está activo';
    END IF;
    SELECT * INTO u FROM users WHERE id = p_user_id FOR UPDATE;
    IF u.referred_by IS NOT NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP014', MESSAGE = 'Ya registraste quién te invitó';
    END IF;
    IF u.created_at < now() - make_interval(days => fn_setting_int('referral_window_days')) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP014',
            MESSAGE = format('El código de invitación se ingresa en los primeros %s días', fn_setting_int('referral_window_days'));
    END IF;
    IF fn_has_money_purchase(p_user_id) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP014', MESSAGE = 'El código de invitación se ingresa antes de tu primera compra';
    END IF;
    SELECT * INTO r FROM users WHERE referral_code = upper(trim(p_referral_code));
    IF NOT FOUND OR r.id = u.id OR r.referred_by = u.id OR NOT r.is_active OR r.is_blocked
       OR NOT fn_user_has_role(r.id, 'STUDENT') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP014', MESSAGE = 'El código de invitación no es válido';
    END IF;
    UPDATE users SET referred_by = r.id, referred_at = now() WHERE id = u.id RETURNING * INTO u;
    RETURN u;
END $$;

-- Paga el premio del referido si lo entregado es su primera compra con dinero. INTERNA
-- (la llama el trigger de entrega). Idempotente por referral_rewarded_at.
CREATE FUNCTION fn_referral_reward(p_order_id uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE o orders%ROWTYPE; u users%ROWTYPE; v_bonus numeric := fn_setting_numeric('referral_bonus_tc');
BEGIN
    IF NOT fn_setting_bool('referral_enabled') OR v_bonus <= 0 THEN
        RETURN;
    END IF;
    SELECT * INTO o FROM orders WHERE id = p_order_id;
    IF o.status <> 'DELIVERED' OR o.user_id IS NULL OR o.payment_method NOT IN ('CASH', 'DEUNA')
       OR o.total_amount < fn_setting_numeric('referral_min_order_usd')
       OR fn_has_money_purchase(o.user_id, o.id) THEN
        RETURN;
    END IF;
    SELECT * INTO u FROM users WHERE id = o.user_id FOR NO KEY UPDATE;
    IF u.referred_by IS NULL OR u.referral_rewarded_at IS NOT NULL THEN
        RETURN;
    END IF;
    PERFORM fn_award_store_coin(u.id, v_bonus, 'REFERRAL_BONUS', 'REFERRAL:' || u.id || ':REFEREE',
                                FALSE, o.id, NULL, 'Bienvenida por invitación');
    -- Un solo premio a la vez por quien invita: sin este candado, varias entregas simultáneas
    -- superarían el tope del mes. Se cuentan los premios cobrados, en el propio libro.
    PERFORM pg_advisory_xact_lock(hashtextextended('referral:' || u.referred_by, 0));
    IF EXISTS (SELECT 1 FROM users r WHERE r.id = u.referred_by AND r.is_active AND NOT r.is_blocked)
       AND (SELECT count(*) FROM coin_ledger
             WHERE user_id = u.referred_by AND reason = 'REFERRAL_BONUS' AND idempotency_key LIKE 'REFERRAL:%:REFERRER'
               AND created_at >= fn_local_midnight(fn_month_start(fn_local_today())))
           < fn_setting_int('referral_max_per_month') THEN
        PERFORM fn_award_store_coin(u.referred_by, v_bonus, 'REFERRAL_BONUS', 'REFERRAL:' || u.id || ':REFERRER',
                                    FALSE, o.id, NULL, 'Invitaste a un amigo');
    END IF;
    UPDATE users SET referral_rewarded_at = now() WHERE id = u.id;
END $$;

-- ============================================================================
-- 11. API ADMINISTRATIVA: AJUSTES, REGALOS Y DESBLOQUEO
-- ============================================================================
--  Todo lo de esta sección es SECURITY DEFINER y exige un ADMIN. La aplicación no
--  tiene INSERT ni UPDATE sobre los libros: cada ajuste queda con motivo, nota y autor.

-- Clave de idempotencia de un ajuste o regalo del ADMIN. La pantalla manda una por
-- intento (p_request_key): un doble clic o un reintento no lo aplica dos veces y la función
-- devuelve FALSE. Sin clave, cada llamada es un ajuste distinto. INTERNA.
CREATE FUNCTION fn_admin_key(p_kind text, p_request_key text) RETURNS text
LANGUAGE plpgsql AS $$
BEGIN
    IF p_request_key IS NOT NULL AND p_request_key !~ '^[A-Za-z0-9_:-]{8,80}$' THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'La clave de la solicitud tiene de 8 a 80 letras, números, guiones o dos puntos';
    END IF;
    RETURN 'ADMIN:' || p_kind || ':' || COALESCE(p_request_key, gen_random_uuid()::text);
END $$;

-- Una cuenta eliminada no se toca, y los regalos son solo para estudiantes: serían monedas que nadie
-- puede gastar y que cuentan como deuda. Quitar un saldo sí se puede en cualquier cuenta. Quien la llama
-- bloquea antes la cuenta (fn_lock_accounts). INTERNA.
CREATE FUNCTION fn_assert_account_open(p_user_id uuid, p_gift boolean) RETURNS void
LANGUAGE plpgsql STABLE AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM users WHERE id = p_user_id AND anonymized_at IS NULL AND (role = 'STUDENT' OR NOT p_gift)) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'La cuenta fue eliminada o no es de un estudiante';
    END IF;
END $$;

-- Regalo (ADMIN_GRANT) o corrección (ADMIN_ADJUSTMENT, ±) de TiendaCoin.
-- Ajustar o regalar algo que vale dinero exige el ingreso reciente y el PIN: con un panel abierto se podría hacer sin él.
CREATE FUNCTION fn_coin_admin_adjust(
    p_user_id uuid, p_amount numeric, p_note text,
    p_reason coin_reason_enum DEFAULT 'ADMIN_ADJUSTMENT', p_request_key text DEFAULT NULL
) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    PERFORM fn_assert_recent_login('ajustar o regalar monedas');
    IF p_reason NOT IN ('ADMIN_GRANT', 'ADMIN_ADJUSTMENT') OR NULLIF(trim(p_note), '') IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Un ajuste administrativo exige motivo y nota';
    END IF;
    PERFORM fn_lock_accounts(ARRAY[p_user_id]);                  -- si la cuenta se está eliminando, espera
    PERFORM fn_assert_account_open(p_user_id, p_amount > 0);
    IF NOT fn_coin_post(p_user_id, p_amount, p_reason, fn_admin_key('COIN', p_request_key), p_note => p_note) THEN
        RETURN FALSE;
    END IF;
    PERFORM fn_audit_security('COIN_ADJUSTED', p_user_id,
                              jsonb_build_object('amount', p_amount, 'reason', p_reason, 'note', p_note));
    RETURN TRUE;
END $$;

-- Ajuste manual de puntos, giros, cambios de personaje o corazones extra de un juego (p_game_code).
CREATE FUNCTION fn_admin_wallet_adjust(p_user_id uuid, p_currency wallet_currency_enum, p_delta int, p_note text,
                                       p_request_key text DEFAULT NULL, p_game_code text DEFAULT NULL)
RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    PERFORM fn_assert_recent_login('ajustar giros, corazones o puntos');
    IF NULLIF(trim(p_note), '') IS NULL OR p_delta IS NULL OR p_delta = 0 THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Un ajuste administrativo exige cantidad y nota';
    END IF;
    IF (p_currency = 'HEARTS') <> (p_game_code IS NOT NULL) OR (p_game_code IS NOT NULL AND NOT EXISTS (SELECT 1 FROM games WHERE code = p_game_code)) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Los corazones se ajustan en un juego que exista; lo demás, sin juego';
    END IF;
    PERFORM fn_lock_accounts(ARRAY[p_user_id]);
    PERFORM fn_assert_account_open(p_user_id, p_delta > 0);
    IF NOT fn_wallet_apply(p_user_id, p_currency, p_delta,
                           CASE WHEN p_delta > 0 THEN 'ADMIN_GRANT' ELSE 'ADMIN_ADJUSTMENT' END::ledger_reason_enum,
                           fn_admin_key('WALLET', p_request_key), NULL, p_note, p_game_code) THEN
        RETURN FALSE;
    END IF;
    PERFORM fn_audit_security('WALLET_ADJUSTED', p_user_id,
                              jsonb_strip_nulls(jsonb_build_object('currency', p_currency, 'game', p_game_code, 'delta', p_delta, 'note', p_note)));
    RETURN TRUE;
END $$;

-- Regalo manual de un producto (premio físico, corazones, giros o prenda).
CREATE FUNCTION fn_admin_grant_reward(p_user_id uuid, p_product_id uuid, p_quantity int, p_note text,
                                      p_request_key text DEFAULT NULL)
RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    PERFORM fn_assert_recent_login('regalar un premio');
    IF NULLIF(trim(p_note), '') IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Indica el motivo del regalo';
    END IF;
    PERFORM fn_lock_accounts(ARRAY[p_user_id]);
    PERFORM fn_assert_account_open(p_user_id, TRUE);
    IF NOT fn_grant_reward(p_user_id, p_product_id, p_quantity, 'ADMIN_GRANT', fn_admin_key('REWARD', p_request_key)) THEN
        RETURN FALSE;
    END IF;
    PERFORM fn_audit_security('REWARD_GRANTED', p_user_id,
                              jsonb_build_object('product', p_product_id, 'quantity', p_quantity, 'note', p_note));
    RETURN TRUE;
END $$;

-- Dar más plazo a un premio físico sin retirar, también si ya venció: el producto faltó, hubo
-- vacaciones o el carrito no fue.
CREATE FUNCTION fn_admin_extend_reward(p_reward_id uuid, p_days int, p_note text) RETURNS user_rewards
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_r user_rewards%ROWTYPE; v_until timestamptz;
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    IF p_days IS NULL OR p_days NOT BETWEEN 1 AND 90 OR NULLIF(trim(p_note), '') IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Indica de 1 a 90 días y el motivo';
    END IF;
    v_until := now() + make_interval(days => p_days);
    SELECT * INTO v_r FROM user_rewards WHERE id = p_reward_id FOR UPDATE;
    IF NOT FOUND OR v_r.status NOT IN ('AVAILABLE', 'EXPIRED') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP011', MESSAGE = 'Solo se amplía el plazo de un premio sin retirar';
    END IF;
    PERFORM fn_assert_account_open(v_r.user_id, FALSE);
    IF v_until <= v_r.expires_at THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Ese premio ya vence después: elige más días';
    END IF;
    UPDATE user_rewards SET status = 'AVAILABLE', expires_at = v_until WHERE id = p_reward_id RETURNING * INTO v_r;
    PERFORM fn_audit_security('REWARD_EXTENDED', v_r.user_id, jsonb_build_object('reward', v_r.id, 'days', p_days, 'note', trim(p_note)));
    RETURN v_r;
END $$;

-- Levanta el bloqueo y las dos suspensiones (efectivo y transferencia); lo anterior ya no cuenta.
CREATE FUNCTION fn_unblock_user(p_user_id uuid) RETURNS users
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_u users%ROWTYPE;
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    UPDATE users SET is_blocked = FALSE, blocked_at = NULL, blocked_reason = NULL, unblocked_at = now(), cash_suspended_until = NULL,
           deuna_suspended_until = NULL
     WHERE id = p_user_id
    RETURNING * INTO v_u;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El usuario no existe';
    END IF;
    RETURN v_u;
END $$;

-- A quién avisar de un cambio delicado o de las capturas que esperan: a todos los administradores activos, también al que lo hizo. La
-- llama también una tarea programada, que no tiene actor.
CREATE FUNCTION fn_admin_alert_recipients() RETURNS TABLE (email varchar, full_name varchar, is_actor boolean)
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
#variable_conflict use_column
BEGIN
    IF fn_app_user_id() IS NOT NULL THEN                 -- sin nadie: una tarea programada
        PERFORM fn_assert_actor_role('ADMIN');
    END IF;
    RETURN QUERY SELECT u.email, u.full_name, u.id = fn_app_user_id() FROM users u WHERE u.role = 'ADMIN' AND u.is_active ORDER BY u.created_at;
END $$;


-- ============================================================================
-- 12. RANKINGS (una sola fuente de verdad para vista y cierre)
-- ============================================================================
-- SECURITY DEFINER: el ranking es público (solo expone posiciones y puntos),
-- aunque RLS oculte el ledger de los demás.
CREATE FUNCTION fn_weekly_standings(p_week_start date)
RETURNS TABLE (rank_position int, user_id uuid, points int, last_point_at timestamptz)
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
#variable_conflict use_column
BEGIN
    RETURN QUERY
    SELECT (row_number() OVER (ORDER BY SUM(w.delta) DESC, MAX(w.created_at) ASC, w.user_id))::int,
           w.user_id, SUM(w.delta)::int, MAX(w.created_at)
      FROM wallet_ledger w
      JOIN users u ON u.id = w.user_id
     WHERE w.currency = 'POINTS'
       AND w.created_at >= fn_local_midnight(p_week_start)
       AND w.created_at <  fn_local_midnight(p_week_start + 7)
       AND u.role = 'STUDENT' AND u.is_active AND NOT u.is_blocked
     GROUP BY w.user_id
    HAVING SUM(w.delta) > 0;
END $$;

CREATE FUNCTION fn_monthly_avatar_standings(p_month date)
RETURNS TABLE (rank_position int, user_id uuid, total_votes int, last_vote_at timestamptz)
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
#variable_conflict use_column
BEGIN
    RETURN QUERY
    SELECT (row_number() OVER (ORDER BY count(*) DESC, MAX(v.created_at) ASC, v.target_user_id))::int,
           v.target_user_id, count(*)::int, MAX(v.created_at)
      FROM avatar_votes v
      JOIN users t  ON t.id = v.target_user_id
      JOIN users vo ON vo.id = v.voter_id
     WHERE v.period_month = p_month
       AND t.role = 'STUDENT' AND t.is_active AND NOT t.is_blocked
       AND vo.is_active AND NOT vo.is_blocked
     GROUP BY v.target_user_id;
END $$;

-- Mejor puntaje de cada estudiante en un juego: de una semana (de domingo a sábado, según cuándo empezó
-- la ronda) o, sin fecha, de siempre. Empate: gana quien lo logró primero. Un nivel más alto dura más y
-- permite más puntaje, así que pesa más sin otra regla. Cuentan también las partidas perdidas, no las
-- marcadas ni las anuladas por un ADMIN. La semana en curso y el récord salen del avance de cada
-- estudiante; una semana ya terminada, de sus partidas.
-- p_limit corta los primeros puestos: con el índice en ese orden no hay que recorrer a todos.
CREATE FUNCTION fn_game_standings(p_game_code text, p_week_start date DEFAULT NULL, p_limit int DEFAULT NULL)
RETURNS TABLE (rank_position int, user_id uuid, best_score int, reached_at timestamptz, best_level game_level_enum)
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
#variable_conflict use_column
BEGIN
    IF p_week_start = fn_game_week_start(fn_local_today()) THEN
        RETURN QUERY
        SELECT (row_number() OVER (ORDER BY g.week_score DESC, g.week_score_at, g.user_id))::int, g.user_id, g.week_score, g.week_score_at, g.week_level
          FROM user_game_progress g JOIN users u ON u.id = g.user_id
         WHERE g.game_code = p_game_code AND g.week_start = p_week_start AND g.week_score > 0
           AND u.role = 'STUDENT' AND u.is_active AND NOT u.is_blocked
         ORDER BY g.week_score DESC, g.week_score_at, g.user_id LIMIT p_limit;
    ELSIF p_week_start IS NULL THEN
        RETURN QUERY
        SELECT (row_number() OVER (ORDER BY g.best_score DESC, g.best_score_at, g.user_id))::int, g.user_id, g.best_score, g.best_score_at, g.best_level
          FROM user_game_progress g JOIN users u ON u.id = g.user_id
         WHERE g.game_code = p_game_code AND g.best_score > 0
           AND u.role = 'STUDENT' AND u.is_active AND NOT u.is_blocked
         ORDER BY g.best_score DESC, g.best_score_at, g.user_id LIMIT p_limit;
    ELSE
        RETURN QUERY
        SELECT (row_number() OVER (ORDER BY b.score DESC, b.finished_at, b.user_id))::int, b.user_id, b.score, b.finished_at, b.level
          FROM (SELECT DISTINCT ON (s.user_id) s.user_id, s.score, s.finished_at, s.level
                  FROM game_sessions s
                  JOIN users u ON u.id = s.user_id
                 WHERE s.game_code = p_game_code AND s.status = 'FINISHED' AND NOT s.flagged AND s.voided_at IS NULL
                   AND s.score > 0
                   AND s.started_at >= fn_local_midnight(p_week_start) AND s.started_at < fn_local_midnight(p_week_start + 7)
                   AND u.role = 'STUDENT' AND u.is_active AND NOT u.is_blocked
                 ORDER BY s.user_id, s.score DESC, s.finished_at) b
         ORDER BY b.score DESC, b.finished_at, b.user_id LIMIT p_limit;
    END IF;
END $$;

-- Mejor puntaje y puesto de esta semana del estudiante de la sesión: lo mismo que fn_game_standings, pero
-- solo cuenta en el índice a quienes lo superan y resta a los pocos que no participan (personal,
-- bloqueados y cuentas cerradas), sin leer a todos cada vez que alguien abre los juegos.
CREATE FUNCTION fn_my_game_week(p_game_code text) RETURNS TABLE (best_score int, rank_position int)
LANGUAGE plpgsql STABLE SECURITY DEFINER ROWS 1 AS $$
#variable_conflict use_column
DECLARE
    v_me   uuid := fn_app_user_id();
    v_week date := fn_game_week_start(fn_local_today());
    me     record;
BEGIN
    SELECT g.week_score, g.week_score_at INTO me
      FROM user_game_progress g JOIN users u ON u.id = g.user_id
     WHERE g.user_id = v_me AND g.game_code = p_game_code AND g.week_start = v_week AND g.week_score > 0
       AND u.role = 'STUDENT' AND u.is_active AND NOT u.is_blocked;
    IF NOT FOUND THEN
        RETURN;                                      -- todavía no jugó esta semana
    END IF;
    RETURN QUERY
    SELECT me.week_score, 1
         + (SELECT count(*) FROM user_game_progress g
             WHERE g.game_code = p_game_code AND g.week_start = v_week AND g.week_score > me.week_score)::int
         + (SELECT count(*) FROM user_game_progress g
             WHERE g.game_code = p_game_code AND g.week_start = v_week AND g.week_score > 0 AND g.week_score = me.week_score
               AND (g.week_score_at, g.user_id) < (me.week_score_at, v_me))::int
         - (SELECT count(*) FROM users u JOIN user_game_progress g ON g.user_id = u.id
             WHERE NOT (u.role = 'STUDENT' AND u.is_active AND NOT u.is_blocked)
               AND g.game_code = p_game_code AND g.week_start = v_week AND g.week_score > 0 AND g.week_score >= me.week_score
               AND (g.week_score > me.week_score OR (g.week_score_at, g.user_id) < (me.week_score_at, v_me)))::int;
END $$;


-- ============================================================================
-- 13. PROCEDIMIENTOS BATCH (idempotentes)
-- ============================================================================

-- 13.1 Para el cron: pedidos con el plazo vencido (pickup_until) y partidas viejas.
--      Lo pagado por DeUna no se toca: pasa a vw_admin_unclaimed_orders y lo resuelve un
--      administrador, con el producto guardado.
CREATE PROCEDURE sp_close_finished_shifts()
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_ids uuid[];
BEGIN
    -- Los que alguien está despachando o anulando en este instante quedan para el siguiente ciclo.
    SELECT array_agg(x.id) INTO v_ids
      FROM (SELECT id FROM orders
             WHERE (pickup_until <= now() AND (status IN ('PENDING_CASH', 'PENDING_VERIFICATION')
                                               OR (status = 'VERIFIED' AND payment_method = 'STORE_COIN')))
                -- DeUna solo digital que nadie validó a tiempo.
                OR (status = 'PENDING_VERIFICATION' AND schedule_id IS NULL
                    AND created_at < now() - make_interval(hours => fn_setting_int('deuna_unscheduled_expiry_hours')))
             ORDER BY id FOR UPDATE SKIP LOCKED) x;
    -- Primero las cuentas que recuperan monedas o suman una falta y después el stock, como los pedidos nuevos (8.6).
    PERFORM fn_lock_accounts(ARRAY(SELECT user_id FROM orders WHERE id = ANY (v_ids) AND payment_method <> 'DEUNA'));
    PERFORM fn_lock_order_stock(v_ids);

    -- Nadie abrió la caja: el carrito no atendió y el estudiante no tiene la culpa.
    UPDATE orders o SET status = 'CANCELLED', cancel_reason = 'NO_SERVICE'
     WHERE o.id = ANY (v_ids) AND o.status = 'PENDING_CASH'
       AND NOT fn_turn_was_served(o.schedule_id, o.service_date);
    -- TiendaCoin: se guardó hasta el último turno de su último día. Si ese día no atendió ningún carrito de la escuela, tampoco es su culpa.
    UPDATE orders o SET status = 'CANCELLED', cancel_reason = 'NO_SERVICE'
     WHERE o.id = ANY (v_ids) AND o.status = 'VERIFIED'
       AND NOT EXISTS (SELECT 1 FROM cash_sessions cs JOIN schedules s ON s.id = cs.schedule_id
                        WHERE s.location_id = o.location_id
                          AND cs.service_date = ((o.pickup_until - make_interval(mins => fn_setting_int('pickup_grace_minutes'))) AT TIME ZONE fn_app_tz())::date);
    -- Solo digital y sin pagar: no había nada guardado (salvo una edición limitada), se anula sin falta.
    UPDATE orders o SET status = 'CANCELLED', cancel_reason = 'NOT_PAID'
     WHERE o.id = ANY (v_ids) AND o.status = 'PENDING_CASH'
       AND NOT EXISTS (SELECT 1 FROM order_items oi JOIN products p ON p.id = oi.product_id WHERE oi.order_id = o.id AND (p.type = 'PHYSICAL' OR p.max_supply IS NOT NULL));
    -- No retirado: es una falta. Lo pagado con TiendaCoin, además, vuelve solo a su saldo.
    UPDATE orders SET status = 'ABANDONED' WHERE id = ANY (v_ids) AND status IN ('PENDING_CASH', 'VERIFIED');
    -- Comprobantes que nadie validó a tiempo: se anulan sin penalizar y quedan por revisar.
    UPDATE orders SET status = 'CANCELLED', cancel_reason = 'NOT_VERIFIED_IN_TIME'
     WHERE id = ANY (v_ids) AND status = 'PENDING_VERIFICATION';

    -- Partidas que nadie terminó: cuentan como perdidas (el corazón ya se descontó al empezar).
    UPDATE game_sessions SET status = 'EXPIRED'
     WHERE id IN (SELECT id FROM game_sessions WHERE status = 'STARTED' AND expires_at <= now() FOR UPDATE SKIP LOCKED);
END $$;

-- 13.2 Suelta lo apartado que nadie pagó. Corre cada minuto y no toca lo que alguien está enviando en ese instante.
CREATE PROCEDURE sp_expire_receipt_holds()
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_ids uuid[];
BEGIN
    SELECT array_agg(x.id) INTO v_ids
      FROM (SELECT id FROM orders WHERE status = 'PENDING_VERIFICATION' AND receipt_sha256 IS NULL AND receipt_due_at <= now()
             ORDER BY id FOR UPDATE SKIP LOCKED) x;
    IF v_ids IS NULL THEN
        RETURN;
    END IF;
    PERFORM fn_lock_order_stock(v_ids);
    UPDATE orders SET status = 'CANCELLED', cancel_reason = 'NOT_PAID' WHERE id = ANY (v_ids);
END $$;

-- 13.3 Vencimiento de premios físicos no retirados. No recibe parámetros ni depende
--      del actor: solo vence lo que ya venció.
CREATE PROCEDURE sp_expire_rewards()
LANGUAGE sql SECURITY DEFINER AS $$
  UPDATE user_rewards SET status = 'EXPIRED'
   WHERE status = 'AVAILABLE' AND expires_at IS NOT NULL AND expires_at <= now();
$$;

-- 13.4 Cierre de un ranking: semanal por puntos, mensual del mejor avatar o semanal de cada
--      juego (WEEKLY_GAME cierra un podio por juego). Por defecto cierra el último periodo
--      completo y, si el servidor estuvo caído, también los que quedaron pendientes: hasta 8
--      semanas o 2 meses atrás. Un juego solo recupera semanas si sus reglas no cambiaron desde
--      entonces; las demás las cierra el ADMIN indicando la fecha. Es idempotente y el premio sale
--      de app_settings o del juego: la tarea programada no elige premios.
CREATE PROCEDURE sp_close_ranking(p_kind ranking_kind_enum, p_period_start date DEFAULT NULL)
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    v_monthly boolean := p_kind = 'MONTHLY_AVATAR';
    v_step    interval := CASE WHEN p_kind = 'MONTHLY_AVATAR' THEN interval '1 month' ELSE interval '7 days' END;
    -- La semana de los juegos termina el sábado; se cierra desde las 00:25 del domingo, cuando ya terminó
    -- cualquier ronda empezada antes de la medianoche (15 minutos y 10 de tolerancia, como máximo).
    v_last    date := CASE p_kind WHEN 'MONTHLY_AVATAR' THEN fn_month_start(fn_local_today())
                                  WHEN 'WEEKLY_GAME' THEN fn_game_week_start((fn_local_now() - interval '25 minutes')::date)
                                  ELSE fn_week_start(fn_local_today()) END - v_step;
    v_starts  date[] := ARRAY[COALESCE(p_period_start, v_last)];     -- periodos por cerrar
    v_start   date;
    v_source  reward_source_enum := CASE p_kind WHEN 'WEEKLY_POINTS' THEN 'WEEKLY_RANKING' WHEN 'MONTHLY_AVATAR' THEN 'MONTHLY_AVATAR_RANKING'
                                                ELSE 'GAME_RANKING' END;
    v_closure uuid;
    v_key     text;
    v_given   boolean;
    c         record;     -- premio de cada ranking por cerrar
    rec       record;
BEGIN
    IF v_starts[1] <> (CASE p_kind WHEN 'MONTHLY_AVATAR' THEN fn_month_start(v_starts[1]) WHEN 'WEEKLY_GAME' THEN fn_game_week_start(v_starts[1])
                                   ELSE fn_week_start(v_starts[1]) END) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP012', MESSAGE = 'El periodo empieza un lunes (puntos), un domingo (juegos) o el primer día del mes (avatar)';
    END IF;
    IF v_starts[1] > v_last THEN
        RAISE EXCEPTION USING ERRCODE = 'AP012', MESSAGE = format('El periodo del %s aún no termina', v_starts[1]);
    END IF;
    IF p_period_start IS NULL THEN
        v_starts := v_starts || ARRAY(
            SELECT d FROM (SELECT (v_last - n * v_step)::date AS d FROM generate_series(1, CASE WHEN v_monthly THEN 2 ELSE 8 END) n) x
             WHERE CASE p_kind
                   WHEN 'WEEKLY_GAME' THEN EXISTS (
                       SELECT 1 FROM games g WHERE g.ranking_top_n > 0 AND g.updated_at < fn_local_midnight(d + 7)
                          AND NOT EXISTS (SELECT 1 FROM ranking_closures k WHERE k.kind = p_kind AND k.period_start = d AND k.game_code = g.code)
                          AND EXISTS (SELECT 1 FROM fn_game_standings(g.code, d)))
                   ELSE NOT EXISTS (SELECT 1 FROM ranking_closures k WHERE k.kind = p_kind AND k.period_start = d)
                        AND CASE WHEN v_monthly THEN EXISTS (SELECT 1 FROM fn_monthly_avatar_standings(d))
                                 ELSE EXISTS (SELECT 1 FROM fn_weekly_standings(d)) END END);
    END IF;
    -- Las cuentas que pueden recibir un premio se bloquean juntas y en orden (8.6).
    PERFORM fn_lock_accounts(ARRAY(
        SELECT w.user_id FROM unnest(v_starts) d, fn_weekly_standings(d) w WHERE p_kind = 'WEEKLY_POINTS' AND w.rank_position <= 50
        UNION SELECT m.user_id FROM unnest(v_starts) d, fn_monthly_avatar_standings(d) m WHERE v_monthly AND m.rank_position <= 50
        UNION SELECT g.user_id FROM unnest(v_starts) d, games j, fn_game_standings(j.code, d) g
               WHERE p_kind = 'WEEKLY_GAME' AND g.rank_position <= j.ranking_top_n));
    PERFORM fn_lock_editions(ARRAY[fn_setting_uuid('weekly_ranking_reward_product_id'), fn_setting_uuid('monthly_avatar_reward_item_id')]
                             || ARRAY(SELECT ranking_reward_product_id FROM games));

    FOREACH v_start IN ARRAY v_starts LOOP
    FOR c IN
        SELECT NULL::varchar AS game, fn_setting_int('weekly_ranking_top_n') AS top_n, fn_setting_uuid('weekly_ranking_reward_product_id') AS product,
               fn_setting_int('weekly_ranking_reward_quantity') AS qty, trunc(fn_setting_numeric('weekly_ranking_reward_tc'), 6) AS coins
         WHERE p_kind = 'WEEKLY_POINTS'
        UNION ALL
        SELECT NULL, fn_setting_int('monthly_avatar_top_n'), fn_setting_uuid('monthly_avatar_reward_item_id'), 1,
               trunc(fn_setting_numeric('monthly_avatar_reward_tc'), 6)
         WHERE v_monthly
        UNION ALL
        -- También un juego apagado a media semana: quien jugó conserva su podio.
        SELECT g.code, g.ranking_top_n, g.ranking_reward_product_id, g.ranking_reward_quantity, g.ranking_reward_tc
          FROM games g
         WHERE p_kind = 'WEEKLY_GAME' AND g.ranking_top_n > 0 AND EXISTS (SELECT 1 FROM fn_game_standings(g.code, v_start))
           AND (p_period_start IS NOT NULL OR v_start = v_last OR g.updated_at < fn_local_midnight(v_start + 7))
         ORDER BY 1
    LOOP
        INSERT INTO ranking_closures (kind, period_start, game_code, closed_by) VALUES (p_kind, v_start, c.game, fn_app_user_id())
        ON CONFLICT DO NOTHING RETURNING id INTO v_closure;
        IF v_closure IS NULL THEN
            RAISE NOTICE 'El periodo del % ya estaba cerrado; no se hizo nada', v_start;
            CONTINUE;
        END IF;

        FOR rec IN
            SELECT w.rank_position, w.user_id, w.points AS score FROM fn_weekly_standings(v_start) w
             WHERE p_kind = 'WEEKLY_POINTS' AND w.rank_position <= c.top_n
            UNION ALL
            SELECT m.rank_position, m.user_id, m.total_votes FROM fn_monthly_avatar_standings(v_start) m
             WHERE v_monthly AND m.rank_position <= c.top_n
            UNION ALL
            SELECT g.rank_position, g.user_id, g.best_score FROM fn_game_standings(c.game, v_start) g
             WHERE p_kind = 'WEEKLY_GAME' AND g.rank_position <= c.top_n
             ORDER BY 1
        LOOP
            v_key := format('RANKING:%s:%s', v_closure, rec.user_id);
            -- Quien ya tiene la prenda no la recibe otra vez: el podio anota solo lo entregado.
            v_given := c.product IS NOT NULL AND fn_grant_reward(rec.user_id, c.product, c.qty, v_source, v_key);
            INSERT INTO ranking_results (closure_id, user_id, rank_position, score, reward_product_id, reward_quantity, reward_store_coin)
            VALUES (v_closure, rec.user_id, rec.rank_position, rec.score, CASE WHEN v_given THEN c.product END,
                    CASE WHEN v_given THEN c.qty END, NULLIF(c.coins, 0));
            IF c.coins > 0 THEN
                PERFORM fn_award_store_coin(rec.user_id, c.coins, v_source::text::coin_reason_enum, v_key || ':TC');
            END IF;
        END LOOP;
    END LOOP;
    END LOOP;
    -- Sin reinicio de puntos: cada semana se calcula por su rango de fechas.
END $$;

-- Última actividad del estudiante con sus monedas, pedidos o juego. Los
-- vencimientos los hace el sistema y no cuentan.
CREATE FUNCTION fn_last_coin_activity(p_user_id uuid) RETURNS timestamptz
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (
    SELECT GREATEST((SELECT max(created_at) FROM coin_ledger
                      WHERE user_id = p_user_id AND reason <> 'EXPIRED'),
                    (SELECT max(created_at) FROM orders WHERE user_id = p_user_id),
                    (SELECT max(started_at) FROM game_sessions WHERE user_id = p_user_id)));
END $$;

-- 13.6 Vencimiento del TiendaCoin sin actividad (0 días = nunca vence).
CREATE PROCEDURE sp_expire_inactive_coins()
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE r record; v_days int := fn_setting_int('coin_inactivity_days');
BEGIN
    IF v_days = 0 THEN
        RETURN;
    END IF;
    FOR r IN SELECT cb.user_id, cb.balance FROM coin_balances cb
              WHERE cb.balance > 0
                AND fn_last_coin_activity(cb.user_id) < now() - make_interval(days => v_days)
              ORDER BY cb.user_id FOR UPDATE OF cb LOOP
        -- La lista se leyó antes de tomar el saldo: si mientras tanto ganó o gastó monedas, ya no vence.
        CONTINUE WHEN fn_last_coin_activity(r.user_id) >= now() - make_interval(days => v_days);
        PERFORM fn_coin_post(r.user_id, -r.balance, 'EXPIRED',
                             'EXPIRE:' || r.user_id || ':' || fn_local_today(),
                             p_note => format('Sin actividad por %s días', v_days));
    END LOOP;
END $$;

-- 13.6.1 Siguiente temporada del Pase. Cuando faltan pass_sales_close_days días para que termine la actual
--        (o si ya terminó) y no hay otra con fecha, programa la que el ADMIN haya dejado en borrador o, si
--        no hay o está incompleta, una copia de la última. Nunca empieza la primera: esa es del ADMIN.
CREATE PROCEDURE sp_roll_pass_season()
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_last pass_seasons%ROWTYPE; v_next uuid; v_start date;
BEGIN
    IF NOT fn_setting_bool('pass_auto_renew') THEN
        RETURN;
    END IF;
    PERFORM pg_advisory_xact_lock(hashtextextended('pass-seasons', 0));
    SELECT * INTO v_last FROM pass_seasons WHERE ends_on IS NOT NULL ORDER BY ends_on DESC LIMIT 1;
    IF NOT FOUND OR v_last.ends_on - fn_setting_int('pass_sales_close_days') >= fn_local_today() THEN
        RETURN;
    END IF;
    SELECT id INTO v_next FROM pass_seasons WHERE starts_on IS NULL AND number > v_last.number ORDER BY number LIMIT 1;
    BEGIN
        IF v_next IS NULL THEN
            v_next := fn_pass_copy_season();
        END IF;
        PERFORM fn_pass_season_check(v_next);
    EXCEPTION WHEN SQLSTATE 'AP016' THEN                                -- borrador a medias: queda para después
        v_next := fn_pass_copy_season();
    END;
    v_start := GREATEST(v_last.ends_on + 1, fn_local_today());
    UPDATE pass_seasons SET starts_on = v_start, ends_on = (v_start + make_interval(months => fn_setting_int('pass_season_months')))::date - 1
     WHERE id = v_next;
    PERFORM fn_audit_security('PASS_SEASON_SCHEDULED', NULL, jsonb_build_object('season', (SELECT number FROM pass_seasons WHERE id = v_next), 'from', v_start, 'auto', TRUE));
END $$;

-- 13.7 Privacidad (LOPDP): anonimizar sin perder la contabilidad. Si quedan
--      saldos, el Admin documenta cómo se liquidaron y quedan en cero con un ajuste auditado.
--      Antes se anulan sus pedidos abiertos en efectivo o TiendaCoin (así ninguna moneda vuelve
--      después a la cuenta) y se exige resolver lo pagado por DeUna: hay dinero de por medio.
--      Exige el ingreso reciente y el PIN: no se puede deshacer, y deja en cero el saldo de esa persona.
CREATE FUNCTION fn_anonymize_user(p_user_id uuid, p_balance_note text DEFAULT NULL) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_balance numeric; v_orders uuid[];
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    PERFORM fn_assert_recent_login('eliminar los datos de una cuenta');
    IF NOT EXISTS (SELECT 1 FROM users WHERE id = p_user_id AND anonymized_at IS NULL) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El usuario no existe o ya fue anonimizado';
    END IF;
    IF EXISTS (SELECT 1 FROM orders o WHERE o.user_id = p_user_id AND o.payment_method = 'DEUNA'
                  AND (o.status IN ('PENDING_VERIFICATION', 'VERIFIED') OR fn_refund_pending(o))) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001',
            MESSAGE = 'Tiene un pedido pagado por DeUna sin entregar o una devolución pendiente: resuélvelo antes';
    END IF;
    IF EXISTS (SELECT 1 FROM receipt_claims c JOIN orders o ON o.id = c.order_id WHERE o.user_id = p_user_id AND c.status = 'OPEN') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = 'Tiene un reclamo de comprobante sin responder: respóndelo antes';
    END IF;
    v_orders := ARRAY(SELECT id FROM orders WHERE user_id = p_user_id AND status IN ('PENDING_CASH', 'VERIFIED') ORDER BY id FOR UPDATE);
    PERFORM fn_lock_accounts(ARRAY[p_user_id]);
    -- Con la cuenta tomada ya no entran pedidos: si uno entró mientras esperaba, se empieza de nuevo.
    IF EXISTS (SELECT 1 FROM orders o WHERE o.user_id = p_user_id AND o.id <> ALL (v_orders)
                  AND (o.status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED') OR fn_refund_pending(o))) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = 'Acaba de hacer un pedido: vuelve a intentarlo';
    END IF;
    IF EXISTS (SELECT 1 FROM receipt_claims c JOIN orders o ON o.id = c.order_id WHERE o.user_id = p_user_id AND c.status = 'OPEN') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = 'Acaba de abrir un reclamo: vuelve a intentarlo';
    END IF;
    PERFORM fn_lock_order_stock(v_orders);
    UPDATE orders SET status = 'CANCELLED', cancel_reason = 'ADMIN' WHERE id = ANY (v_orders);
    UPDATE user_rewards SET status = 'EXPIRED' WHERE user_id = p_user_id AND status = 'AVAILABLE';   -- nadie los retirará: que no aparten stock
    UPDATE game_sessions SET status = 'EXPIRED' WHERE user_id = p_user_id AND status = 'STARTED';
    SELECT balance INTO v_balance FROM coin_balances WHERE user_id = p_user_id FOR UPDATE;
    IF v_balance > 0 THEN
        IF NULLIF(trim(p_balance_note), '') IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP013',
                MESSAGE = format('Quedan %s %s: indica cómo se liquidaron', trim_scale(v_balance), fn_coin_name());
        END IF;
        PERFORM fn_coin_post(p_user_id, -v_balance, 'ADMIN_ADJUSTMENT', 'ANONYMIZE:' || p_user_id, p_note => p_balance_note);
    END IF;
    -- Credenciales, tokens y sesiones: fuera.
    UPDATE user_credentials SET password_hash = NULL, password_updated_at = NULL, pin_hash = NULL,
           pin_updated_at = NULL, step_up_until = NULL WHERE user_id = p_user_id;
    UPDATE auth_tokens SET revoked_at = now() WHERE user_id = p_user_id AND used_at IS NULL AND revoked_at IS NULL;
    UPDATE users
       SET full_name          = 'Usuario eliminado',
           display_name       = NULL,
           email              = 'anon+' || id || '@invalid.local',
           google_sub         = NULL,
           cedula             = NULL,
           email_verified_at  = NULL,
           is_active          = FALSE,
           anonymized_at      = now()
     WHERE id = p_user_id;
    -- Las sesiones ya se cerraron con el cambio anterior; se borra desde dónde entraba.
    UPDATE user_sessions SET ip = NULL, user_agent = NULL WHERE user_id = p_user_id;
    UPDATE auth_tokens SET created_ip = NULL WHERE user_id = p_user_id;
    UPDATE receipt_claims c SET message = NULL FROM orders o WHERE o.id = c.order_id AND o.user_id = p_user_id AND c.message IS NOT NULL;
    DELETE FROM user_avatar_equipped WHERE user_id = p_user_id;
    PERFORM fn_audit_security('USER_ANONYMIZED', p_user_id);
END $$;


-- 13.8 Minimización de datos de seguridad (LOPDP), por lotes: el backend las llama hasta que devuelven menos de p_limit. Cada llamada es
--      su propia transacción, así que lo borrado queda borrado aunque la siguiente falle. Van por separado: que una se atrase no detiene
--      a la otra.
-- Intentos de ingreso al vencer su plazo, enlaces usados o vencidos y sesiones cerradas hace más de 30 días. Devuelve cuántas filas
-- borró de la tabla que más tenía.
CREATE FUNCTION fn_purge_security_data(p_limit int) RETURNS int
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    v_days     int := fn_setting_int('login_attempts_retention_days');
    v_sessions int;
    v_attempts int;
    v_tokens   int;
BEGIN
    DELETE FROM user_sessions WHERE id IN (
        SELECT s.id FROM user_sessions s
         WHERE LEAST(COALESCE(s.revoked_at, 'infinity'), COALESCE(s.rotated_at, 'infinity'), s.expires_at) < now() - interval '30 days'
         LIMIT p_limit);
    GET DIAGNOSTICS v_sessions = ROW_COUNT;
    DELETE FROM login_attempts WHERE id IN (
        SELECT a.id FROM login_attempts a
         WHERE a.created_at < now() - make_interval(days => v_days)
           AND NOT EXISTS (SELECT 1 FROM user_sessions s WHERE s.login_attempt_id = a.id)
         ORDER BY a.created_at LIMIT p_limit);
    GET DIAGNOSTICS v_attempts = ROW_COUNT;
    DELETE FROM auth_tokens WHERE id IN (
        SELECT t.id FROM auth_tokens t
         WHERE COALESCE(t.used_at, t.revoked_at, t.expires_at) < now() - interval '7 days'
         LIMIT p_limit);
    GET DIAGNOSTICS v_tokens = ROW_COUNT;
    RETURN GREATEST(v_sessions, v_attempts, v_tokens);
END $$;

-- Los datos de las cuentas que nunca confirmaron su correo. Nadie entró nunca a ellas, así que no tienen pedidos ni saldo. El
-- correo queda libre para registrarse otra vez. Devuelve cuántas borró.
CREATE FUNCTION fn_purge_unverified_accounts(p_limit int) RETURNS int
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_user uuid; v_count int := 0;
BEGIN
    FOR v_user IN SELECT u.id FROM users u
                   WHERE u.role = 'STUDENT' AND u.email_verified_at IS NULL AND u.anonymized_at IS NULL
                     AND u.google_sub IS NULL AND u.last_login_at IS NULL
                     AND u.created_at < now() - make_interval(days => fn_setting_int('unverified_account_days'))
                     AND NOT EXISTS (SELECT 1 FROM auth_tokens t WHERE t.user_id = u.id AND t.used_at IS NULL AND t.revoked_at IS NULL
                                        AND t.expires_at > now())
                     AND NOT EXISTS (SELECT 1 FROM orders o WHERE o.user_id = u.id)
                     AND NOT EXISTS (SELECT 1 FROM coin_balances b WHERE b.user_id = u.id AND b.balance > 0)
                   ORDER BY u.created_at LIMIT p_limit FOR UPDATE SKIP LOCKED LOOP
        UPDATE users SET full_name = 'Usuario eliminado', display_name = NULL, email = 'anon+' || id || '@invalid.local',
                         cedula = NULL, is_active = FALSE, anonymized_at = now()
         WHERE id = v_user;
        UPDATE auth_tokens SET created_ip = NULL WHERE user_id = v_user;
        DELETE FROM user_avatar_equipped WHERE user_id = v_user;
        PERFORM fn_audit_security('UNVERIFIED_ACCOUNT_PURGED', v_user);
        v_count := v_count + 1;
    END LOOP;
    RETURN v_count;
END $$;

-- ============================================================================
-- 14. CATÁLOGOS
-- ============================================================================

-- Productos físicos disponibles en una escuela en un instante (por defecto, ahora).
-- Los productos que solo se venden en promoción salen en fn_get_promotions.
-- reservable_units dice cuántas puede apartar quien lo mira: sin eso, alguien transferiría y después recibiría AP013.
-- available_stock es lo que queda en el carrito.
CREATE FUNCTION fn_get_active_catalog(p_location_id uuid, p_at timestamptz DEFAULT now())
RETURNS TABLE (
    cart_id uuid, cart_name varchar, schedule_id uuid, slot_name varchar,
    start_time time, end_time time,
    product_id uuid, product_name varchar, description text, image_url text,
    price numeric, coin_price numeric, points_reward int, is_special boolean, members_only boolean,
    available_stock int, reservable_units int
)
LANGUAGE plpgsql STABLE AS $$
#variable_conflict use_column
DECLARE
    v_local  timestamp := p_at AT TIME ZONE fn_app_tz();
    v_value  numeric   := fn_setting_numeric('store_coin_usd_value');       -- los parámetros se leen una vez, no por producto
    v_points int       := fn_setting_int('points_per_usd');
    v_pass   boolean   := fn_pass_active(fn_app_user_id());                 -- lo exclusivo, solo a quien tiene el Pase
BEGIN
    RETURN QUERY
    WITH turnos AS MATERIALIZED (
        SELECT x.* FROM schedules x
         WHERE x.location_id = p_location_id AND x.day_of_week = extract(isodow FROM v_local) AND x.is_active
           AND v_local::time >= x.start_time AND v_local::time < x.end_time     -- semiabierto: sin duplicados
           AND fn_schedule_serves(x.id, v_local::date)),
    limites AS MATERIALIZED (                                                   -- una vez por carrito
        SELECT t.cart_id, r.product_id, r.units
          FROM (SELECT DISTINCT cart_id FROM turnos) t CROSS JOIN LATERAL fn_reservable_units(t.cart_id) r)
    SELECT c.id, c.name, s.id, s.slot_name, s.start_time, s.end_time,
           p.id, p.name, p.description, p.image_url, p.price,
           COALESCE(p.coin_price, round(p.price / v_value, 6)),
           COALESCE(p.points_reward, floor(p.price * v_points)::int),
           p.is_special, p.members_only, ci.stock, r.units
      FROM turnos s
      JOIN carts c           ON c.id = s.cart_id
      JOIN cart_inventory ci ON ci.cart_id = c.id
      JOIN products p        ON p.id = ci.product_id
      JOIN limites r         ON r.cart_id = ci.cart_id AND r.product_id = ci.product_id
     WHERE ci.stock > 0 AND p.is_active AND NOT p.is_exclusive AND NOT p.requires_promotion
       AND (v_pass OR NOT p.members_only)
     ORDER BY s.start_time, p.name;
END $$;

-- Productos digitales a la venta para el estudiante de la sesión: personajes, prendas, corazones, cambio de
-- personaje y el Pase, si la temporada sigue a la venta y no lo tiene (giros, solo si su salvaguarda lo
-- permite). money_allowed dice si se puede pagar por transferencia o en efectivo; si no, solo con TC. Un
-- invitado recibe solo los productos especiales: para comprarlos crea una cuenta (AP022). Excluye las prendas que ya tiene y lo
-- exclusivo del Pase si no lo tiene; informa las copias restantes de las ediciones limitadas.
CREATE FUNCTION fn_get_digital_catalog()
RETURNS TABLE (product_id uuid, product_name varchar, description text, image_url text,
               price numeric, coin_price numeric, points_reward int,
               product_type product_type_enum, digital_amount int,
               avatar_slot varchar, avatar_asset_key varchar, rarity avatar_rarity_enum,
               max_supply int, supply_left int, is_special boolean, members_only boolean, game_code varchar, money_allowed boolean)
LANGUAGE plpgsql STABLE AS $$
#variable_conflict use_column
DECLARE
    v_me     uuid    := fn_app_user_id();
    v_value  numeric := fn_setting_numeric('store_coin_usd_value');
    v_points int     := fn_setting_int('points_per_usd');
    v_change numeric := fn_setting_numeric('character_change_price_tc');
    v_money  boolean := fn_setting_bool('heart_sales_enabled');
    v_spins  boolean := fn_setting_bool('spin_sales_enabled');
    v_pass   boolean := fn_pass_active(v_me);
    v_sale   boolean;                                    -- el Pase está a la venta para él
BEGIN
    IF v_me IS NOT NULL AND NOT fn_user_has_role(v_me, 'STUDENT') THEN
        RETURN;
    END IF;
    v_sale := NOT v_pass AND EXISTS (SELECT 1 FROM pass_seasons s WHERE s.id = fn_pass_season_id()
                                        AND s.ends_on - fn_setting_int('pass_sales_close_days') >= fn_local_today());
    RETURN QUERY
    SELECT p.id, p.name, p.description, p.image_url, p.price,
           CASE WHEN p.type = 'CHARACTER_CHANGE' THEN p.digital_amount * v_change ELSE COALESCE(p.coin_price, round(p.price / v_value, 6)) END,
           COALESCE(p.points_reward, floor(p.price * v_points)::int),
           p.type, p.digital_amount, p.avatar_slot, p.avatar_asset_key, p.rarity, p.max_supply,
           CASE WHEN p.max_supply IS NOT NULL THEN GREATEST(p.max_supply - fn_avatar_supply_used(p.id), 0) END,
           p.is_special, p.members_only, p.game_code,
           NOT p.is_special AND (p.type <> 'DIGITAL_HEART' OR v_money)
      FROM products p
     WHERE p.type <> 'PHYSICAL' AND p.is_active AND NOT p.is_exclusive AND NOT p.requires_promotion AND p.price > 0
       AND (v_me IS NOT NULL OR p.is_special)
       AND (v_pass OR NOT p.members_only)
       AND (p.type <> 'PASS' OR v_sale)
       AND (p.type <> 'DIGITAL_SPIN' OR v_spins)
       AND (p.type <> 'CHARACTER_CHANGE' OR v_change > 0)
       AND (p.game_code IS NULL OR EXISTS (SELECT 1 FROM games g WHERE g.code = p.game_code AND g.is_active))
       AND NOT EXISTS (SELECT 1 FROM user_avatar_items ui WHERE ui.user_id = v_me AND ui.product_id = p.id)
     ORDER BY p.type, p.price, p.name;
END $$;

-- Promociones vigentes con sus productos, precio en TC y los cupos que le quedan al
-- estudiante de la sesión. Las exclusivas del Pase, solo a quien lo tiene. Un invitado ve las demás: para comprarlas crea una
-- cuenta (AP022).
-- La imagen de la promoción y la de cada producto van en columnas distintas.
CREATE FUNCTION fn_get_promotions(p_at timestamptz DEFAULT now())
RETURNS TABLE (promotion_id uuid, promotion_code varchar, promotion_name varchar, description text,
               promotion_image_url text, image_url text, ends_at timestamptz, product_id uuid, product_name varchar,
               product_type product_type_enum, list_price numeric, coin_price numeric,
               max_units_per_user int, units_left_for_user int, units_left_total int, members_only boolean)
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
#variable_conflict use_column
BEGIN
    RETURN QUERY
    SELECT pr.id, pr.code, pr.name, pr.description, pr.image_url, p.image_url, pr.ends_at,
           p.id, p.name, p.type, p.price, pp.coin_price,
           pp.max_units_per_user,
           CASE WHEN pp.max_units_per_user IS NOT NULL AND fn_app_user_id() IS NOT NULL THEN
                GREATEST(pp.max_units_per_user - (
                    SELECT COALESCE(SUM(oi.quantity), 0)::int FROM order_items oi JOIN orders o ON o.id = oi.order_id
                     WHERE oi.promotion_id = pr.id AND oi.product_id = p.id AND o.user_id = fn_app_user_id()
                       AND o.status NOT IN ('CANCELLED', 'ABANDONED')), 0) END,
           CASE WHEN pp.max_units_total IS NOT NULL THEN
                GREATEST(pp.max_units_total - (
                    SELECT COALESCE(SUM(oi.quantity), 0)::int FROM order_items oi JOIN orders o ON o.id = oi.order_id
                     WHERE oi.promotion_id = pr.id AND oi.product_id = p.id
                       AND o.status NOT IN ('CANCELLED', 'ABANDONED')), 0) END,
           pr.members_only OR p.members_only
      FROM promotions pr
      JOIN promotion_products pp ON pp.promotion_id = pr.id
      JOIN products p ON p.id = pp.product_id
     WHERE pr.is_active AND p.is_active AND p_at >= pr.starts_at AND p_at < pr.ends_at
       AND (NOT (pr.members_only OR p.members_only) OR (SELECT fn_pass_active(fn_app_user_id())))
     ORDER BY pr.ends_at, pp.coin_price, p.name;
END $$;

-- Juegos encendidos y lo que le toca al estudiante de la sesión: los corazones que tiene ahora (hearts) y
-- cuántos de ellos son extra, su nivel y su racha de esta semana, cuándo se reinicia cada cosa, las
-- partidas que le quedan hoy, su récord y su puesto. coins_left_today es cuánto TiendaCoin puede ganar todavía hoy entre todos los
-- juegos: la PWA lo dice antes de jugar, para que nadie espere un premio que no le llegaría. Sin sesión, lo personal sale vacío. Las
-- reglas de cada nivel están en fn_get_game_levels.
CREATE FUNCTION fn_get_games()
RETURNS TABLE (game_code varchar, game_name varchar, description varchar, image_url text, daily_hearts int,
               hearts int, extra_hearts int, hearts_reset_at timestamptz, unlocked_level game_level_enum, win_streak int, wins_to_level_up int, level_resets_at timestamptz,
               ranking_top_n int, ranking_prize_name varchar, ranking_reward_quantity int, ranking_reward_tc numeric,
               sessions_left_today int, best_score int, week_best_score int, week_position int, coins_left_today numeric)
LANGUAGE plpgsql STABLE AS $$
#variable_conflict use_column
DECLARE
    v_me   uuid := fn_app_user_id();
    v_coins numeric := CASE WHEN v_me IS NOT NULL THEN fn_game_coin_cap_left(v_me) END;
    v_day  date := fn_local_today();
    v_week date := fn_game_week_start(v_day);
    v_max  int  := fn_setting_int('game_max_sessions_per_day');
BEGIN
    RETURN QUERY
    WITH t AS MATERIALIZED (                             -- las partidas de hoy, contadas una vez
        SELECT s.game_code AS code, count(*)::int AS n FROM game_sessions s
         WHERE s.user_id = v_me AND s.started_at >= fn_local_midnight(v_day) GROUP BY s.game_code)
    SELECT g.code, g.name, g.description, g.image_url, g.daily_hearts,
           CASE WHEN v_me IS NOT NULL THEN fn_free_hearts(pr, g.daily_hearts, v_day) + COALESCE(pr.hearts, 0) END,
           CASE WHEN v_me IS NOT NULL THEN COALESCE(pr.hearts, 0) END, fn_local_midnight(v_day + 1),
           CASE WHEN v_me IS NOT NULL THEN fn_week_level(pr, v_week) END,
           CASE WHEN v_me IS NOT NULL THEN fn_week_streak(pr, v_week) END,
           l.wins_to_level_up, fn_local_midnight(v_week + 7),
           g.ranking_top_n, p.name, CASE WHEN p.id IS NOT NULL THEN g.ranking_reward_quantity END, g.ranking_reward_tc,
           CASE WHEN v_me IS NOT NULL THEN
                GREATEST(LEAST(v_max - (SELECT COALESCE(sum(t.n), 0)::int FROM t), COALESCE(g.max_sessions_per_day, v_max) - COALESCE(h.n, 0)), 0) END,
           NULLIF(pr.best_score, 0), w.best_score, w.rank_position, v_coins
      FROM games g
      LEFT JOIN user_game_progress pr ON pr.user_id = v_me AND pr.game_code = g.code
      JOIN game_levels l ON l.game_code = g.code AND l.level = fn_week_level(pr, v_week)
      LEFT JOIN t h ON h.code = g.code
      LEFT JOIN products p ON p.id = g.ranking_reward_product_id
      LEFT JOIN LATERAL fn_my_game_week(g.code) w ON g.ranking_top_n > 0 AND pr.week_start = v_week AND pr.week_score > 0
     WHERE g.is_active
     ORDER BY g.sort_order, g.name;
END $$;

-- Los tres niveles de cada juego encendido (o de uno) con su premio, y si el estudiante los abrió esta semana.
CREATE FUNCTION fn_get_game_levels(p_game_code text DEFAULT NULL)
RETURNS TABLE (game_code varchar, level game_level_enum, round_seconds int, round_hearts int, goal_score int, reward_tc numeric,
               wins_to_level_up int, bonus_product_id uuid, bonus_name varchar, bonus_image_url text, bonus_asset_key varchar,
               bonus_quantity int, bonus_available boolean, difficulty jsonb, is_unlocked boolean)
LANGUAGE plpgsql STABLE AS $$
#variable_conflict use_column
DECLARE
    v_me   uuid := fn_app_user_id();
    v_week date := fn_game_week_start(fn_local_today());
BEGIN
    RETURN QUERY
    SELECT l.game_code, l.level, l.round_seconds, l.round_hearts, l.goal_score, l.reward_tc, l.wins_to_level_up,
           p.id, p.name, p.image_url, p.avatar_asset_key, CASE WHEN p.id IS NOT NULL THEN l.bonus_quantity END,
           p.id IS NOT NULL AND fn_game_bonus_available(v_me, l), l.difficulty,
           l.level <= fn_week_level(pr, v_week)
      FROM game_levels l
      JOIN games g ON g.code = l.game_code
      LEFT JOIN user_game_progress pr ON pr.user_id = v_me AND pr.game_code = l.game_code
      LEFT JOIN products p ON p.id = l.bonus_product_id
     WHERE g.is_active AND (p_game_code IS NULL OR l.game_code = p_game_code)
     ORDER BY g.sort_order, g.name, l.level;
END $$;

-- El Pase de la temporada en curso para el estudiante de la sesión: niveles completados, misiones del
-- nivel en que va, si lo compró y si todavía se vende. Vacío si no hay temporada.
CREATE FUNCTION fn_get_pass()
RETURNS TABLE (season_id uuid, season_number int, season_name varchar, starts_on date, ends_on date, days_left int,
               level int, missions_required int, missions_done int, has_premium boolean,
               product_id uuid, price numeric, coin_price numeric, on_sale boolean, sale_ends_on date)
LANGUAGE plpgsql STABLE AS $$
#variable_conflict use_column
DECLARE v_me uuid := fn_app_user_id(); v_today date := fn_local_today(); v_close int := fn_setting_int('pass_sales_close_days');
BEGIN
    RETURN QUERY
    SELECT s.id, s.number, s.name, s.starts_on, s.ends_on, s.ends_on - v_today + 1,
           CASE WHEN v_me IS NOT NULL THEN COALESCE(p.level, 0) END,
           l.missions_required,
           CASE WHEN v_me IS NOT NULL THEN (SELECT count(*)::int FROM user_pass_missions u JOIN pass_missions m ON m.id = u.mission_id
                                             WHERE u.user_id = v_me AND u.completed_at IS NOT NULL AND m.season_id = s.id AND m.level = p.level + 1) END,
           CASE WHEN v_me IS NOT NULL THEN p.premium_at IS NOT NULL END,
           x.id, x.price, fn_line_unit_coins(x.id), x.id IS NOT NULL AND s.ends_on - v_close >= v_today, s.ends_on - v_close
      FROM pass_seasons s
      LEFT JOIN user_pass_progress p ON p.season_id = s.id AND p.user_id = v_me
      LEFT JOIN pass_levels l ON l.season_id = s.id AND l.level = COALESCE(p.level, 0) + 1
      LEFT JOIN products x ON x.type = 'PASS' AND x.is_active
     WHERE s.id = fn_pass_season_id();
END $$;

-- Las misiones de la temporada con el avance del estudiante. is_available es falso si su juego está
-- apagado o su producto ya no se vende: esa no se le exige.
CREATE FUNCTION fn_get_pass_missions()
RETURNS TABLE (mission_id uuid, level int, title varchar, kind pass_mission_enum, target int, game_code varchar, game_level game_level_enum,
               product_id uuid, product_name varchar, min_order_usd numeric, progress int, is_completed boolean, is_available boolean)
LANGUAGE plpgsql STABLE AS $$
#variable_conflict use_column
BEGIN
    RETURN QUERY
    SELECT m.id, m.level, m.title, m.kind, m.target, m.game_code, m.game_level, m.product_id, p.name, m.min_order_usd,
           COALESCE(u.progress, 0), u.completed_at IS NOT NULL, fn_mission_available(m)
      FROM pass_missions m
      LEFT JOIN products p ON p.id = m.product_id
      LEFT JOIN user_pass_missions u ON u.mission_id = m.id AND u.user_id = fn_app_user_id()
     WHERE m.season_id = fn_pass_season_id()
     ORDER BY m.level, m.sort_order, m.title;
END $$;

-- Los premios de los 10 niveles, el gratuito y el comprado, y si el estudiante ya los recibió.
CREATE FUNCTION fn_get_pass_rewards()
RETURNS TABLE (level int, track pass_track_enum, product_id uuid, product_name varchar, image_url text, avatar_asset_key varchar,
               rarity avatar_rarity_enum, units int, store_coin numeric, is_granted boolean, duplicate_tc numeric)
LANGUAGE plpgsql STABLE AS $$
#variable_conflict use_column
BEGIN
    RETURN QUERY
    SELECT r.level, r.track, p.id, p.name, p.image_url, p.avatar_asset_key, p.rarity,
           CASE WHEN p.id IS NOT NULL THEN r.quantity * COALESCE(p.digital_amount, 1) END, r.store_coin, u.id IS NOT NULL, u.duplicate_tc
      FROM pass_rewards r
      LEFT JOIN products p ON p.id = r.product_id
      LEFT JOIN user_pass_rewards u ON u.reward_id = r.id AND u.user_id = fn_app_user_id()
     WHERE r.season_id = fn_pass_season_id()
     ORDER BY r.level, r.track;
END $$;


-- ============================================================================
-- 15. VISTAS
-- ============================================================================

-- 15.2 Perfil de juego del estudiante (app). Con RLS, cada estudiante ve solo su fila.
CREATE VIEW vw_user_game_profile AS
SELECT u.id AS user_id,
       fn_public_name(u.full_name, u.display_name) AS public_name,
       u.referral_code,
       gs.spins_count, gs.daily_streak, gs.best_streak,
       (gs.last_free_spin_date IS DISTINCT FROM fn_local_today()) AS free_spin_available,
       COALESCE(wp.points, 0) AS weekly_points,
       cb.balance AS store_coin_balance,
       fn_pass_ends_at(u.id) AS member_until,
       fn_missed_pickups(u.id) AS missed_pickups,
       CASE WHEN u.cash_suspended_until > now() THEN u.cash_suspended_until END AS cash_suspended_until,
       fn_fake_receipts(u.id) AS fake_receipts,
       CASE WHEN u.deuna_suspended_until > now() THEN u.deuna_suspended_until END AS deuna_suspended_until,
       GREATEST(fn_setting_int('character_free_changes') - gs.character_changes, 0) AS free_character_changes,
       gs.character_credits
  FROM users u
  JOIN user_game_stats gs ON gs.user_id = u.id
  JOIN coin_balances cb ON cb.user_id = u.id
  LEFT JOIN LATERAL (
        SELECT SUM(w.delta)::int AS points
          FROM wallet_ledger w
         WHERE w.user_id = u.id AND w.currency = 'POINTS'
           AND w.created_at >= fn_local_midnight(fn_week_start(fn_local_today()))
  ) wp ON TRUE;

-- 15.3 Billetera del estudiante: saldo, lo ganado hoy en los juegos, el
--      vencimiento, el estado del PIN y si puede usar la moneda. La confirmación del PIN que muestra es la de esta sesión.
CREATE FUNCTION fn_wallet_security_status(p_user_id uuid)
RETURNS TABLE (has_pin boolean, pin_locked boolean, step_up_until timestamptz)
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE c user_credentials%ROWTYPE;
BEGIN
    IF p_user_id IS DISTINCT FROM fn_app_user_id() AND NOT fn_app_is_admin() THEN
        RETURN;
    END IF;
    SELECT * INTO c FROM user_credentials WHERE user_id = p_user_id;
    RETURN QUERY SELECT c.pin_hash IS NOT NULL, fn_pin_locked(c), CASE WHEN fn_step_up_active(c) THEN c.step_up_until END;
END $$;

CREATE VIEW vw_user_wallet AS
SELECT u.id AS user_id,
       fn_coin_name() AS store_coin_name,
       cb.balance,
       fn_game_coin_earned_today(u.id) AS game_earned_today,
       fn_game_coin_earned_today(u.id) + fn_game_coin_cap_left(u.id) AS game_daily_cap,   -- hasta cuánto llega hoy
       CASE WHEN cb.balance > 0 AND fn_setting_int('coin_inactivity_days') > 0 THEN
            fn_last_coin_activity(u.id) + make_interval(days => fn_setting_int('coin_inactivity_days'))
       END AS coins_expire_at,
       fn_pass_ends_at(u.id) AS member_until,
       COALESCE(sec.has_pin, FALSE) AS has_pin,
       COALESCE(sec.pin_locked, FALSE) AS pin_locked,
       sec.step_up_until,
       fn_has_consent(u.id, 'REGLAMENTO_MONEDAS') AS terms_accepted,
       fn_has_consent(u.id, 'DECLARACION_EDAD') AS age_declared
  FROM users u
  JOIN coin_balances cb ON cb.user_id = u.id
  LEFT JOIN LATERAL fn_wallet_security_status(u.id) sec ON TRUE;

-- 15.4 Historial de monedas del estudiante (estilo RollerCoin: cada fragmento).
CREATE VIEW vw_user_coin_history AS
SELECT cl.id, cl.user_id, cl.created_at,
       (cl.created_at AT TIME ZONE fn_app_tz()) AS created_at_local,
       fn_coin_name() AS coin_name, cl.amount, cl.reason, o.order_code, g.name AS game_name, cl.note
  FROM coin_ledger cl
  LEFT JOIN orders o ON o.id = cl.order_id
  LEFT JOIN game_sessions gs ON gs.id = cl.game_session_id
  LEFT JOIN games g ON g.code = gs.game_code;


-- 15.5 Ranking semanal en vivo (misma función que usa el cierre).
CREATE VIEW vw_weekly_leaderboard AS
SELECT s.rank_position, s.user_id,
       fn_public_name(u.full_name, u.display_name) AS public_name,
       s.points AS weekly_points, s.last_point_at
  FROM fn_weekly_standings(fn_week_start(fn_local_today())) s
  JOIN users u ON u.id = s.user_id;

-- 15.5b Ranking semanal en vivo de cada juego, los 100 primeros (misma función que usa el cierre). El
--       puesto propio, aunque sea más bajo, sale en fn_get_games.
CREATE VIEW vw_game_leaderboard AS
SELECT g.code AS game_code, g.name AS game_name, s.rank_position, s.user_id,
       fn_public_name(u.full_name, u.display_name) AS public_name, s.best_score, s.reached_at, s.best_level
  FROM games g
 CROSS JOIN LATERAL fn_game_standings(g.code, fn_game_week_start(fn_local_today()), 100) s
  JOIN users u ON u.id = s.user_id
 WHERE g.is_active AND g.ranking_top_n > 0;

-- 15.6 Ranking mensual de avatares en vivo.
CREATE VIEW vw_monthly_avatar_leaderboard AS
SELECT s.rank_position, s.user_id,
       fn_public_name(u.full_name, u.display_name) AS public_name,
       s.total_votes AS monthly_votes
  FROM fn_monthly_avatar_standings(fn_month_start(fn_local_today())) s
  JOIN users u ON u.id = s.user_id;

-- 15.7 Panel del vendedor: lo que hoy se retira en sus carritos, más lo ya pagado de esa
--      escuela que quedó de otro turno. No muestra el QR ni el código: los da el cliente.
--      El vendedor no lee la tabla orders: solo este panel.
--      Saber cuáles son solo digitales lee únicamente las líneas de esos pedidos, y una vez: si no, recorrería toda la historia.
CREATE VIEW vw_vendor_active_orders AS
SELECT o.id AS order_id, o.order_code, o.cart_id, o.schedule_id, o.service_date,
       COALESCE(u.full_name, 'Invitado') AS customer_name,
       fn_mask_cedula(u.cedula) AS customer_cedula_masked,
       CASE WHEN o.user_id IS NOT NULL THEN 'REGISTRADO' ELSE 'INVITADO' END AS customer_type,
       o.payment_method,
       CASE o.payment_method WHEN 'CASH' THEN 'Cobrar en efectivo'
                             WHEN 'DEUNA' THEN 'Pagado por DeUna'
                             ELSE 'Pagado con ' || fn_setting_text('store_coin_name') END AS payment_label,
       o.status, o.total_amount, o.total_coins,
       CASE WHEN o.payment_method = 'CASH' THEN o.total_amount ELSE 0 END AS amount_to_collect,
       l.name AS location_name, c.name AS cart_name, s.slot_name, s.start_time, s.end_time, o.created_at, o.pickup_until,
       ((o.service_date + s.end_time) AT TIME ZONE fn_app_tz() <= now()) AS carried_over,   -- quedó de un turno anterior
       NOT COALESCE(i.has_physical, FALSE) AS digital_only,                                 -- solo cobrar: llega a su cuenta
       i.items_summary
  FROM orders o
  LEFT JOIN users u ON u.id = o.user_id
  JOIN locations l ON l.id = o.location_id
  JOIN carts c ON c.id = o.cart_id
  JOIN schedules s ON s.id = o.schedule_id
  LEFT JOIN LATERAL (
        SELECT bool_or(p.type = 'PHYSICAL') AS has_physical,
               string_agg(oi.quantity || 'x ' || oi.product_name
                          || CASE WHEN oi.is_free_reward THEN ' (premio)'
                                  WHEN oi.promotion_id IS NOT NULL THEN ' (promoción)' ELSE '' END,
                          ', ' ORDER BY oi.product_name) AS items_summary
          FROM order_items oi JOIN products p ON p.id = oi.product_id WHERE oi.order_id = o.id) i ON TRUE
 WHERE o.status IN ('VERIFIED', 'PENDING_CASH')
   AND o.service_date <= fn_local_today() AND o.pickup_until > now()
   AND ((SELECT fn_app_is_admin())
        OR ((SELECT fn_app_is_staff())
            AND (o.cart_id IN (SELECT cs.cart_id FROM cart_staff cs WHERE cs.user_id = (SELECT fn_app_user_id()))
                 OR (o.payment_method <> 'CASH' AND (o.service_date + s.start_time) AT TIME ZONE fn_app_tz() <= now()
                     AND o.location_id IN (SELECT s2.location_id FROM cart_staff cs JOIN schedules s2 ON s2.cart_id = cs.cart_id
                                            WHERE cs.user_id = (SELECT fn_app_user_id())
                                              AND fn_schedule_serves(s2.id, fn_local_today()))))));

-- 15.8.1 Búsqueda del vendedor por el código del cliente (QR o código secreto) o por la
-- cédula completa de un registrado (RF-DSP-01.3). Recibe solo pedidos de su panel.
CREATE FUNCTION fn_vendor_find_orders(p_cedula text DEFAULT NULL, p_code text DEFAULT NULL)
RETURNS SETOF vw_vendor_active_orders
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
DECLARE v_ids uuid[];
BEGIN
    PERFORM fn_assert_actor_role('VENDOR', 'ADMIN');
    IF NULLIF(trim(p_cedula), '') IS NULL AND NULLIF(trim(p_code), '') IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Escanea el QR o escribe el código o la cédula completa';
    END IF;
    -- Primero los pocos pedidos que coinciden, por índice; después, cuáles son de su panel.
    v_ids := ARRAY(SELECT fn_order_by_code(p_code)
                   UNION SELECT o.id FROM users u JOIN orders o ON o.user_id = u.id
                          WHERE u.cedula = NULLIF(trim(p_cedula), '') AND o.status IN ('PENDING_CASH', 'VERIFIED'));
    RETURN QUERY
    SELECT v.* FROM vw_vendor_active_orders v WHERE v.order_id = ANY (v_ids) ORDER BY v.start_time, v.created_at;
END $$;

-- 15.9 Auditoría completa de pedidos para el administrador.
--      Dice también si se anuló tarde, que es una falta, y si se corrigió su validación.
CREATE VIEW vw_admin_orders_audit AS
SELECT o.id AS order_id, o.order_code, o.created_at, o.service_date,
       CASE WHEN o.user_id IS NOT NULL THEN 'REGISTRADO' ELSE 'INVITADO' END AS customer_type,
       COALESCE(u.full_name, 'Invitado') AS customer_name,
       u.cedula AS customer_cedula,
       c.name AS cart_name, l.name AS location_name, s.slot_name,
       o.total_amount, o.payment_method,
       (SELECT -SUM(cl.amount) FROM coin_ledger cl
         WHERE cl.order_id = o.id AND cl.reason = 'ORDER_PAYMENT') AS store_coin_paid,
       o.status,
       o.receipt_image_url, o.deuna_reference,
       val_u.full_name AS validated_by_name, o.validated_at,
       disp_u.full_name AS dispatched_by_name, o.dispatched_at,
       can_u.full_name AS cancelled_by_name, o.cancelled_at, o.cancel_reason,
       o.abandoned_at, o.pickup_until, dc.name AS dispatch_cart_name,
       o.refund_method, ref_u.full_name AS refunded_by_name, o.refunded_at, o.refund_reference,
       o.payment_missing_at, o.payment_missing_note, o.receipt_is_fake, rc.status AS claim_status,
       (SELECT string_agg(oi.quantity || 'x ' || oi.product_name
                          || CASE WHEN oi.is_free_reward THEN ' (premio)'
                                  WHEN oi.promotion_id IS NOT NULL THEN ' (promoción)' ELSE '' END,
                          ', ' ORDER BY oi.product_name)
          FROM order_items oi WHERE oi.order_id = o.id) AS items_detail,
       o.late_cancelled_at, o.validation_fixed_at
  FROM orders o
  LEFT JOIN users u      ON u.id = o.user_id
  LEFT JOIN users val_u  ON val_u.id = o.validated_by
  LEFT JOIN users disp_u ON disp_u.id = o.dispatched_by
  LEFT JOIN users can_u  ON can_u.id = o.cancelled_by
  LEFT JOIN users ref_u  ON ref_u.id = o.refunded_by
  LEFT JOIN carts c      ON c.id = o.cart_id
  LEFT JOIN carts dc     ON dc.id = o.dispatch_cart_id
  LEFT JOIN locations l  ON l.id = o.location_id
  LEFT JOIN schedules s  ON s.id = o.schedule_id
  LEFT JOIN receipt_claims rc ON rc.order_id = o.id;

-- 15.10 Comprobantes DeUna por validar (más antiguos primero).
--       Solo lo que ya tiene captura, con el número que escribió el cliente: el ADMIN lo busca en su DeUna en vez de copiarlo de
--       la imagen (RF-PAG-01.3, RF-PAG-01.20).
CREATE VIEW vw_admin_pending_verifications AS
SELECT o.id AS order_id, o.order_code, o.created_at,
       (extract(epoch FROM now() - o.receipt_sent_at) / 60)::int AS minutes_waiting,
       o.service_date, s.slot_name, s.end_time,
       COALESCE(u.full_name, 'Invitado') AS customer_name,
       o.total_amount, o.receipt_image_url, o.receipt_sha256, o.pickup_until AS verify_before,
       fn_fake_receipts(o.user_id) AS previous_fakes,                 -- comprobantes falsos recientes de ese estudiante
       o.receipt_sent_at, o.claimed_reference,
       fn_admin_reference_repeated(o.id, o.claimed_reference) AS reference_repeated                                      -- otro pedido lo dijo o ya se validó con él: uno de los dos no es suyo
  FROM orders o
  LEFT JOIN users u ON u.id = o.user_id
  LEFT JOIN schedules s ON s.id = o.schedule_id
 WHERE o.status = 'PENDING_VERIFICATION' AND o.receipt_sha256 IS NOT NULL
   AND NOT fn_receipt_can_change(o)                                    -- mientras el cliente la pueda cambiar, no se revisa
 ORDER BY o.receipt_sent_at;

-- 15.10.1 Pagado por DeUna y no retirado dentro del plazo. El producto sigue guardado: el
--         administrador amplía el plazo, lo entrega, o anula (UNCLAIMED) y devuelve el dinero.
CREATE VIEW vw_admin_unclaimed_orders AS
SELECT o.id AS order_id, o.order_code, COALESCE(u.full_name, 'Invitado') AS customer_name, u.email AS customer_email,
       l.name AS location_name, c.name AS cart_name, o.service_date, o.pickup_until,
       (extract(epoch FROM now() - o.pickup_until) / 86400)::int AS days_overdue,
       o.total_amount, o.deuna_reference,
       (SELECT string_agg(oi.quantity || 'x ' || oi.product_name, ', ' ORDER BY oi.product_name)
          FROM order_items oi WHERE oi.order_id = o.id) AS items_summary
  FROM orders o
  LEFT JOIN users u ON u.id = o.user_id
  JOIN locations l ON l.id = o.location_id
  JOIN carts c ON c.id = o.cart_id
 WHERE o.status = 'VERIFIED' AND o.payment_method = 'DEUNA' AND o.pickup_until <= now()
 ORDER BY o.pickup_until;

-- 15.11 Dinero DeUna que pudo recibirse y no terminó en entrega: reembolsar o
--       revisar. Incluye lo anulado antes de validar (el cliente ya pudo transferir);
--       solo se excluyen los comprobantes inválidos y los que el administrador comprobó que
--       nunca llegaron (fn_mark_payment_missing).
CREATE VIEW vw_admin_pending_refunds AS
SELECT o.id AS order_id, o.order_code, o.status, o.cancel_reason,
       o.total_amount, o.deuna_reference, o.receipt_image_url,
       COALESCE(u.full_name, 'Invitado') AS customer_name,
       u.email AS customer_email,
       CASE WHEN o.deuna_reference IS NOT NULL THEN 'PAGO CONFIRMADO'     -- validado, o encontrado por un reclamo
            ELSE 'REVISAR SI LLEGÓ EL DINERO' END AS refund_check,
       COALESCE(o.abandoned_at, o.cancelled_at) AS closed_at,
       o.claimed_reference, o.receipt_sent_at > o.cancelled_at AS receipt_was_late,     -- pagó, pero su captura llegó con el apartado ya vencido
       fn_admin_reference_repeated(o.id, o.claimed_reference) AS reference_repeated                                      -- el mismo aviso que en la cola: que no se devuelva dos veces una transferencia
  FROM orders o
  LEFT JOIN users u ON u.id = o.user_id
 WHERE o.payment_method = 'DEUNA'
   AND o.status IN ('CANCELLED', 'ABANDONED')
   AND o.refunded_at IS NULL
   AND fn_refund_pending(o);

-- 15.11.1 Panel de reclamos: comprobantes rechazados que el cliente pide revisar otra vez, con la captura que
--         ya subió, quién la rechazó y lo que sostiene su suspensión. Primero los abiertos, del más antiguo al
--         más nuevo; después, los respondidos.
CREATE VIEW vw_admin_receipt_claims AS
SELECT c.id AS claim_id, c.status, c.created_at,
       CASE WHEN c.status = 'OPEN' THEN (extract(epoch FROM now() - c.created_at) / 3600)::int END AS hours_waiting,
       o.id AS order_id, o.order_code, o.created_at AS ordered_at, o.total_amount, o.receipt_image_url,
       COALESCE(u.full_name, 'Invitado') AS customer_name, u.email AS customer_email,
       c.claimed_reference, c.message, c.was_fake,
       o.cancel_reason, COALESCE(o.payment_missing_at, o.cancelled_at) AS rejected_at,
       COALESCE(mu.full_name, cu.full_name) AS rejected_by_name, o.payment_missing_note AS rejection_note,
       fn_fake_receipts(o.user_id) AS fake_receipts,
       CASE WHEN u.deuna_suspended_until > now() THEN u.deuna_suspended_until END AS deuna_suspended_until,
       ru.full_name AS resolved_by_name, c.resolved_at, c.answer, o.deuna_reference, o.refunded_at
  FROM receipt_claims c
  JOIN orders o ON o.id = c.order_id
  LEFT JOIN users u  ON u.id = o.user_id
  LEFT JOIN users mu ON mu.id = o.payment_missing_by
  LEFT JOIN users cu ON cu.id = o.cancelled_by
  LEFT JOIN users ru ON ru.id = c.resolved_by
 ORDER BY (c.status = 'OPEN') DESC, CASE WHEN c.status = 'OPEN' THEN c.created_at END, c.resolved_at DESC;

-- 15.11.2 «Mis comprobantes rechazados» del estudiante: hasta cuándo puede reclamar cada uno (vacío = ya no o
--         ya reclamó), en qué va su reclamo, la respuesta y si ya le devolvieron el dinero.
CREATE VIEW vw_user_rejected_receipts AS
SELECT o.user_id, o.id AS order_id, o.order_code, o.total_amount, o.receipt_image_url,
       COALESCE(o.payment_missing_at, o.cancelled_at) AS rejected_at, o.receipt_is_fake,
       CASE WHEN c.id IS NULL AND fn_receipt_claim_until(o) > now() THEN fn_receipt_claim_until(o) END AS claim_until,
       c.id AS claim_id, c.status AS claim_status, c.created_at AS claimed_at, c.answer, c.resolved_at,
       o.refunded_at, o.refund_method, o.refund_reference
  FROM orders o LEFT JOIN receipt_claims c ON c.order_id = o.id
 WHERE o.payment_method = 'DEUNA' AND o.status = 'CANCELLED' AND o.validated_at IS NULL
   AND (o.cancel_reason = 'INVALID_RECEIPT' OR o.payment_missing_at IS NOT NULL);

-- 15.12 Ventas entregadas por día local. real_revenue = dinero cobrado (efectivo y
--       DeUna). Lo pagado con TC aparece a su equivalencia y con real_revenue = 0.
CREATE VIEW vw_admin_real_revenue AS
SELECT (o.dispatched_at AT TIME ZONE fn_app_tz())::date AS business_date,
       COALESCE(o.dispatch_cart_id, o.cart_id) AS cart_id,      -- el que entregó
       COALESCE(c.name, 'Venta digital') AS cart_name,
       COALESCE(l.name, 'Venta digital') AS location_name,
       o.payment_method,
       count(*) AS total_orders_delivered,
       SUM(o.total_amount) AS goods_revenue,
       COALESCE(SUM(o.total_amount) FILTER (WHERE o.payment_method IN ('CASH', 'DEUNA')), 0) AS real_revenue
  FROM orders o
  LEFT JOIN carts c ON c.id = COALESCE(o.dispatch_cart_id, o.cart_id)
  LEFT JOIN locations l ON l.id = o.location_id
 WHERE o.status = 'DELIVERED' AND o.refunded_at IS NULL
 GROUP BY 1, 2, c.name, l.name, o.payment_method;

-- 15.14 Pasivo en TiendaCoin: lo que los estudiantes todavía pueden gastar, y lo que
--       costaría en dólares si lo gastaran todo hoy.
CREATE VIEW vw_admin_coin_liability AS
SELECT COALESCE(SUM(cb.balance), 0) AS store_coin_outstanding,
       round(COALESCE(SUM(cb.balance), 0) * fn_setting_numeric('store_coin_usd_value'), 2) AS store_coin_liability_usd
  FROM coin_balances cb;

-- 15.16 Cajas por turno: con cuánto abrió, cuánto debía haber y cuánto se contó. El
--       vendedor ve las de sus carritos y el administrador, todas.
CREATE VIEW vw_cash_sessions AS
SELECT cs.id AS cash_session_id, cs.service_date AS business_date, cs.cart_id, c.name AS cart_name, l.name AS location_name,
       cs.schedule_id, s.slot_name, s.start_time, s.end_time,
       CASE WHEN cs.closed_at IS NULL THEN 'ABIERTA' ELSE 'CERRADA' END AS status,
       cs.opening_amount, x.app_cash AS app_cash_amount, x.app_orders AS app_cash_orders,
       COALESCE(cs.direct_sales_amount, d.registered) AS direct_sales_amount,
       cs.opening_amount + x.app_cash + COALESCE(cs.direct_sales_amount, d.registered) AS expected_amount,
       cs.counted_amount, cs.difference, cs.note,
       ou.full_name AS opened_by_name, cs.opened_at, cu.full_name AS closed_by_name, cs.closed_at
  FROM cash_sessions cs
  JOIN schedules s ON s.id = cs.schedule_id
  JOIN carts c ON c.id = cs.cart_id
  JOIN locations l ON l.id = s.location_id
  JOIN users ou ON ou.id = cs.opened_by
  LEFT JOIN users cu ON cu.id = cs.closed_by
  CROSS JOIN LATERAL (SELECT COALESCE(SUM(o.total_amount), 0) AS app_cash, count(*) AS app_orders FROM orders o
                       WHERE o.schedule_id = cs.schedule_id AND o.service_date = cs.service_date
                         AND o.payment_method = 'CASH' AND o.status = 'DELIVERED') x
  CROSS JOIN LATERAL (SELECT COALESCE(SUM(ds.line_total), 0) AS registered FROM direct_sales ds
                       WHERE ds.cash_session_id = cs.id AND ds.voided_at IS NULL) d
 WHERE fn_app_operates_cart(cs.cart_id);

-- 15.16.1 Lo que se contó en cada cierre y lo que debía haber (ADMIN). Una diferencia negativa es producto que falta: se vendió sin
--         registrar, se dañó o se contó mal. stock_now es lo disponible ahora: si se corrige, con fn_inventory_adjust.
CREATE VIEW vw_admin_stock_counts AS
SELECT k.id AS count_id, k.cash_session_id, cs.service_date AS business_date, cs.cart_id, c.name AS cart_name, l.name AS location_name,
       s.slot_name, k.product_id, p.name AS product_name, k.expected_units, k.counted_units, k.difference,
       k.difference * k.unit_price AS difference_amount, ci.stock AS stock_now, u.full_name AS counted_by_name, k.created_at AS counted_at
  FROM stock_counts k
  JOIN cash_sessions cs ON cs.id = k.cash_session_id
  JOIN schedules s ON s.id = cs.schedule_id
  JOIN carts c ON c.id = cs.cart_id
  JOIN locations l ON l.id = s.location_id
  JOIN products p ON p.id = k.product_id
  JOIN cart_inventory ci ON ci.cart_id = cs.cart_id AND ci.product_id = k.product_id
  JOIN users u ON u.id = cs.closed_by;

-- 15.17 Inventario con alerta de reposición.
CREATE VIEW vw_inventory_status AS
SELECT ci.cart_id, c.name AS cart_name, ci.product_id, p.name AS product_name,
       ci.stock, ci.min_stock, (ci.stock <= ci.min_stock) AS needs_restock, ci.updated_at
  FROM cart_inventory ci
  JOIN carts c ON c.id = ci.cart_id
  JOIN products p ON p.id = ci.product_id;

-- 15.18 Invariantes contables: debe estar vacía. Si no, hay un saldo que no
--       coincide con su ledger (útil en monitoreo y en las pruebas).
CREATE VIEW vw_ledger_mismatches AS
SELECT 'coin_balances' AS cache, cb.user_id::text AS key,
       cb.balance::text AS cached, COALESCE(l.total, 0)::text AS from_ledger
  FROM coin_balances cb
  LEFT JOIN (SELECT user_id, SUM(amount) AS total FROM coin_ledger GROUP BY user_id) l ON l.user_id = cb.user_id
 WHERE cb.balance <> COALESCE(l.total, 0)
UNION ALL
SELECT 'user_game_stats', gs.user_id::text,
       format('giros %s / cambios %s', gs.spins_count, gs.character_credits),
       format('giros %s / cambios %s', COALESCE(w.sp, 0), COALESCE(w.cc, 0))
  FROM user_game_stats gs
  LEFT JOIN (SELECT user_id, SUM(delta) FILTER (WHERE currency = 'SPINS') AS sp,
                    SUM(delta) FILTER (WHERE currency = 'CHARACTER_CHANGES') AS cc
               FROM wallet_ledger GROUP BY user_id) w ON w.user_id = gs.user_id
 WHERE (gs.spins_count, gs.character_credits) <> (COALESCE(w.sp, 0), COALESCE(w.cc, 0))
UNION ALL
SELECT 'user_game_progress', gp.user_id || '/' || gp.game_code, format('corazones %s / semana %s / récord %s', gp.hearts, gp.week_score, gp.best_score),
       format('corazones %s / semana %s / récord %s', COALESCE(w.total, 0), COALESCE(h.week, 0), COALESCE(h.best, 0))
  FROM user_game_progress gp
  LEFT JOIN (SELECT user_id, game_code, SUM(delta) AS total FROM wallet_ledger WHERE currency = 'HEARTS' GROUP BY 1, 2) w
         ON w.user_id = gp.user_id AND w.game_code = gp.game_code
  LEFT JOIN LATERAL (SELECT max(s.score) AS best, max(s.score) FILTER (WHERE s.started_at >= fn_local_midnight(gp.week_start)
                                                                         AND s.started_at < fn_local_midnight(gp.week_start + 7)) AS week
                       FROM game_sessions s
                      WHERE s.user_id = gp.user_id AND s.game_code = gp.game_code
                        AND s.status = 'FINISHED' AND NOT s.flagged AND s.voided_at IS NULL) h ON TRUE
 WHERE (gp.hearts, gp.week_score, gp.best_score) <> (COALESCE(w.total, 0), COALESCE(h.week, 0), COALESCE(h.best, 0))
UNION ALL
SELECT 'cart_inventory', ci.cart_id || '/' || ci.product_id, ci.stock::text, COALESCE(m.s, 0)::text
  FROM cart_inventory ci
  LEFT JOIN (SELECT cart_id, product_id, SUM(delta) AS s FROM inventory_movements GROUP BY 1, 2) m
         ON m.cart_id = ci.cart_id AND m.product_id = ci.product_id
 WHERE ci.stock <> COALESCE(m.s, 0)
   AND (fn_app_is_admin() OR fn_is_privileged());         -- los movimientos solo los ve el ADMIN: a los demás les faltarían todos


-- 15.19 Probabilidades de la ruleta (publicarlas es parte de las bases de la
--       mecánica y del reglamento aceptado). Son las mismas en el giro gratis y
--       en el extra. No aparece lo agotado ni lo que no tiene stock. Para cada estudiante se
--       excluyen además las prendas que ya posee, lo que reparte su peso entre
--       el resto.
CREATE VIEW vw_roulette_odds AS
SELECT rp.id AS prize_id, rp.label, rp.tier, rp.product_id, rp.quantity,
       round(100 * rp.weight / SUM(rp.weight) OVER (), 3) AS probability_pct
  FROM roulette_prizes rp
 WHERE rp.is_active AND fn_prize_available(rp.product_id, rp.quantity);

-- 15.22 Perfiles públicos (rankings, concurso, referidos): solo alias o
--       "Nombre I."; el avatar se lee de user_avatar_equipped, que es público. security_invoker = false a propósito: muestra a
--       otros estudiantes sin exponer su correo, cédula ni saldos. Sin los bloqueados, igual que los rankings: tampoco
--       se puede votar por ellos.
--       Sale quien confirmó su correo: registrarse no exige abrirlo, y cualquiera pondría un nombre en el concurso.
CREATE VIEW vw_public_profiles AS
SELECT u.id AS user_id, fn_public_name(u.full_name, u.display_name) AS public_name, gs.best_streak
  FROM users u
  JOIN user_game_stats gs ON gs.user_id = u.id
 WHERE u.role = 'STUDENT' AND u.is_active AND NOT u.is_blocked AND u.anonymized_at IS NULL AND u.email_verified_at IS NOT NULL;

-- 15.24 Panel de seguridad del administrador: cuentas con contraseña o PIN
--       bloqueados, con fallos en 24 horas o con eventos de los últimos 30 días. Vista del propietario
--       (lee user_credentials, que la aplicación no puede leer) con filtro
--       explícito: solo un ADMIN ve filas.
CREATE VIEW vw_admin_security_overview AS
SELECT u.id AS user_id, u.email, fn_public_name(u.full_name, u.display_name) AS public_name,
       c.password_failed_count, COALESCE(c.password_locked_until > now(), FALSE) AS password_locked, c.password_locked_at, c.password_locked_until,
       c.pin_failed_count, c.pin_locked_at IS NOT NULL AS pin_locked, c.pin_locked_at, c.lock_count,
       (SELECT count(*) FROM login_attempts a WHERE a.user_id = u.id AND NOT a.success
           AND a.created_at > now() - interval '24 hours') AS failures_24h,
       (SELECT count(*) FROM audit_log l WHERE l.subject_user_id = u.id AND l.category = 'SECURITY'
           AND l.created_at > now() - interval '30 days') AS security_events_30d,
       (SELECT count(*) FROM user_sessions s WHERE s.user_id = u.id AND s.revoked_at IS NULL
           AND s.rotated_at IS NULL AND s.expires_at > now()) AS open_sessions
  FROM users u
  LEFT JOIN user_credentials c ON c.user_id = u.id
 WHERE fn_app_is_admin()
   AND (c.password_locked_until > now() OR c.pin_locked_at IS NOT NULL OR c.lock_count > 0
        OR EXISTS (SELECT 1 FROM login_attempts a WHERE a.user_id = u.id AND NOT a.success AND a.created_at > now() - interval '24 hours')
        OR EXISTS (SELECT 1 FROM audit_log l WHERE l.subject_user_id = u.id AND l.category = 'SECURITY'
                    AND l.created_at > now() - interval '30 days'));

-- 15.25 Historial de premios: todo lo que recibió un estudiante sin pagarlo, leído
--       de los propios libros (no hay una tabla aparte que pueda desalinearse).
CREATE VIEW vw_reward_history AS
SELECT w.user_id, w.reason::text AS source, w.currency || COALESCE(' ' || w.game_code, '') AS reward, w.delta::numeric AS quantity, w.created_at
  FROM wallet_ledger w
 WHERE w.delta > 0 AND w.reason IN ('DAILY_ROULETTE', 'WEEKLY_RANKING', 'MONTHLY_AVATAR_RANKING', 'GAME_RANKING', 'PHYSICAL_CODE', 'GAME', 'PASS', 'ADMIN_GRANT')
UNION ALL
SELECT c.user_id, c.reason::text, 'TIENDACOIN', c.amount, c.created_at
  FROM coin_ledger c
 WHERE c.reason IN ('WEEKLY_RANKING', 'MONTHLY_AVATAR_RANKING', 'GAME_RANKING', 'PHYSICAL_CODE', 'GAME_REWARD', 'REFERRAL_BONUS', 'PASS_REWARD', 'ADMIN_GRANT')
UNION ALL
SELECT r.user_id, r.source::text, p.name, 1, r.created_at
  FROM user_rewards r JOIN products p ON p.id = r.product_id
UNION ALL
SELECT a.user_id, a.acquired_via::text, p.name, 1, a.acquired_at
  FROM user_avatar_items a JOIN products p ON p.id = a.product_id
 WHERE a.acquired_via NOT IN ('DEFAULT', 'PURCHASE')
UNION ALL
SELECT m.user_id, 'ADMIN_GRANT', 'Pase AmaiCoin: ' || s.name, 1, m.premium_at
  FROM user_pass_progress m JOIN pass_seasons s ON s.id = m.season_id
 WHERE m.premium_at IS NOT NULL AND m.premium_order_id IS NULL;                 -- Pases regalados

-- ============================================================================
-- 16. TRIGGERS DE updated_at RESTANTES
-- ============================================================================
CREATE TRIGGER trg_90_locations_touch      BEFORE UPDATE ON locations       FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();
CREATE TRIGGER trg_90_carts_touch          BEFORE UPDATE ON carts           FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();
CREATE TRIGGER trg_90_schedules_touch      BEFORE UPDATE ON schedules       FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();
CREATE TRIGGER trg_90_avatar_slots_touch   BEFORE UPDATE ON avatar_slots    FOR EACH ROW EXECUTE FUNCTION fn_touch_updated_at();
CREATE TRIGGER trg_90_roulette_touch       BEFORE UPDATE ON roulette_prizes FOR EACH ROW EXECUTE FUNCTION fn_touch_updated_at();
CREATE TRIGGER trg_90_promotions_touch     BEFORE UPDATE ON promotions      FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();
CREATE TRIGGER trg_90_pass_seasons_touch   BEFORE UPDATE ON pass_seasons    FOR EACH ROW EXECUTE FUNCTION fn_touch_updated_at();

-- Historiales que no se corrigen: se insertan una vez y quedan.
CREATE TRIGGER trg_roulette_spins_immutable   BEFORE UPDATE OR DELETE ON roulette_spins   FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();
CREATE TRIGGER trg_code_redemptions_immutable BEFORE UPDATE OR DELETE ON code_redemptions FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();
CREATE TRIGGER trg_ranking_closures_immutable BEFORE UPDATE OR DELETE ON ranking_closures FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();
CREATE TRIGGER trg_ranking_results_immutable  BEFORE UPDATE OR DELETE ON ranking_results  FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();

CREATE TRIGGER trg_user_avatar_items_immutable BEFORE UPDATE OR DELETE ON user_avatar_items FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();
CREATE TRIGGER trg_avatar_votes_immutable     BEFORE UPDATE OR DELETE ON avatar_votes     FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();
-- Un premio físico cambia de estado (fn_user_rewards_guard), pero no se borra.
CREATE TRIGGER trg_user_rewards_no_delete     BEFORE DELETE ON user_rewards               FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();
-- Una venta directa solo se anula, una vez (fn_void_direct_sale).
CREATE TRIGGER trg_direct_sales_voided        BEFORE UPDATE ON direct_sales               FOR EACH ROW WHEN (OLD.voided_at IS NOT NULL) EXECUTE FUNCTION fn_forbid_modification();
CREATE TRIGGER trg_direct_sales_no_delete     BEFORE DELETE ON direct_sales               FOR EACH ROW EXECUTE FUNCTION fn_forbid_modification();

-- Tablas administrativas: solo un ADMIN las escribe (trg_00_ corre antes que
-- las demás guardas) y cada cambio queda en audit_log con sus columnas.
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['locations', 'carts', 'cart_staff', 'schedules', 'service_exceptions', 'avatar_slots', 'products', 'cart_inventory',
                             'roulette_prizes', 'games', 'game_levels', 'promotions', 'promotion_products', 'physical_codes',
                             'legal_documents', 'pass_seasons', 'pass_levels', 'pass_missions', 'pass_rewards'] LOOP
        EXECUTE format('CREATE TRIGGER trg_00_%s_admin_only BEFORE INSERT OR UPDATE OR DELETE ON %I
                        FOR EACH ROW EXECUTE FUNCTION fn_require_admin_writer()', t, t);
        -- El stock cambia con cada pedido y ya tiene su libro: de esa tabla se audita solo lo demás.
        EXECUTE format('CREATE TRIGGER trg_%s_audit AFTER INSERT OR DELETE OR UPDATE%s ON %I
                        FOR EACH ROW EXECUTE FUNCTION fn_audit_row()', t, CASE WHEN t = 'cart_inventory' THEN ' OF min_stock' ELSE '' END, t);
    END LOOP;
END $$;


-- ============================================================================
-- 17. ÍNDICES
-- ============================================================================
-- Horarios y catálogo
CREATE INDEX idx_schedules_location_day   ON schedules (location_id, day_of_week) WHERE is_active;
CREATE INDEX idx_cart_inventory_product   ON cart_inventory (product_id);
CREATE INDEX idx_inventory_mov_cart_prod  ON inventory_movements (cart_id, product_id, created_at);
CREATE INDEX idx_inventory_mov_order      ON inventory_movements (order_id) WHERE order_id IS NOT NULL;
CREATE INDEX idx_inventory_mov_sale       ON inventory_movements (direct_sale_id) WHERE direct_sale_id IS NOT NULL;
CREATE INDEX idx_direct_sales_product     ON direct_sales (product_id, created_at);
CREATE INDEX idx_products_slot            ON products (avatar_slot) WHERE avatar_slot IS NOT NULL;

-- Pedidos
CREATE INDEX idx_orders_user_created      ON orders (user_id, created_at DESC) WHERE user_id IS NOT NULL;
CREATE INDEX idx_orders_created           ON orders (created_at);                 -- pedidos recientes del panel
CREATE INDEX idx_orders_schedule_date     ON orders (schedule_id, service_date);
CREATE INDEX idx_orders_active_by_cart    ON orders (cart_id, service_date) WHERE status IN ('VERIFIED', 'PENDING_CASH');
CREATE INDEX idx_orders_pending_verif     ON orders (created_at) WHERE status = 'PENDING_VERIFICATION';
CREATE INDEX idx_orders_pickup_until      ON orders (pickup_until) WHERE status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED');
CREATE INDEX idx_orders_location_paid     ON orders (location_id, service_date) WHERE status = 'VERIFIED';
CREATE INDEX idx_orders_receipts          ON orders (created_at) WHERE receipt_image_url IS NOT NULL;
CREATE INDEX idx_orders_dispatched_at     ON orders (dispatched_at) WHERE status = 'DELIVERED';
CREATE INDEX idx_orders_user_missed       ON orders (user_id, service_date) WHERE status = 'ABANDONED' OR late_cancelled_at IS NOT NULL;   -- faltas
CREATE INDEX idx_orders_pending_refunds   ON orders (created_at)
    WHERE payment_method = 'DEUNA' AND status IN ('CANCELLED', 'ABANDONED') AND refunded_at IS NULL;
CREATE INDEX idx_orders_user_fake         ON orders (user_id) WHERE receipt_is_fake;
CREATE INDEX idx_orders_unpaid_by_cart    ON orders (cart_id) WHERE status IN ('PENDING_VERIFICATION', 'PENDING_CASH');   -- topes sin pagar
CREATE INDEX idx_orders_user_paid         ON orders (user_id) WHERE status = 'DELIVERED' AND payment_method IN ('CASH', 'DEUNA') AND total_amount > 0;
CREATE INDEX idx_orders_cart_buyers       ON orders (cart_id, user_id) WHERE status = 'DELIVERED' AND payment_method IN ('CASH', 'DEUNA') AND total_amount > 0;
CREATE INDEX idx_orders_receipt_due       ON orders (receipt_due_at) WHERE status = 'PENDING_VERIFICATION' AND receipt_sha256 IS NULL;
CREATE INDEX idx_orders_receipt_sent      ON orders (receipt_sent_at) WHERE status = 'PENDING_VERIFICATION' AND receipt_sha256 IS NOT NULL;
CREATE INDEX idx_orders_discarded_receipt ON orders (id) WHERE discarded_receipt_url IS NOT NULL;
-- Completo a propósito: con uno parcial no se guarda cuántos valores distintos hay, y con una mala estimación PostgreSQL no lo elige.
CREATE INDEX idx_orders_claimed_reference ON orders (fn_reference_key(claimed_reference));
CREATE INDEX idx_receipt_claims_open      ON receipt_claims (created_at) WHERE status = 'OPEN';   -- cola del panel
CREATE INDEX idx_order_items_order        ON order_items (order_id);
CREATE INDEX idx_order_items_product      ON order_items (product_id);
CREATE INDEX idx_order_items_reward       ON order_items (reward_id) WHERE reward_id IS NOT NULL;
CREATE INDEX idx_order_items_promotion    ON order_items (promotion_id, product_id) WHERE promotion_id IS NOT NULL;
CREATE INDEX idx_order_status_hist_order  ON order_status_history (order_id, changed_at);
CREATE INDEX idx_promotions_window        ON promotions (starts_at, ends_at) WHERE is_active;
CREATE INDEX idx_promotion_products_prod  ON promotion_products (product_id);

-- Gamificación
CREATE INDEX idx_wallet_user_created      ON wallet_ledger (user_id, currency, created_at);
CREATE INDEX idx_wallet_points_period     ON wallet_ledger (created_at, user_id) WHERE currency = 'POINTS';
CREATE INDEX idx_wallet_order             ON wallet_ledger (order_id) WHERE order_id IS NOT NULL;
CREATE INDEX idx_user_rewards_available   ON user_rewards (user_id) WHERE status = 'AVAILABLE';
CREATE INDEX idx_user_rewards_product     ON user_rewards (product_id) WHERE status = 'AVAILABLE';
CREATE INDEX idx_user_rewards_order       ON user_rewards (claimed_order_id) WHERE claimed_order_id IS NOT NULL;
CREATE INDEX idx_user_rewards_expiry      ON user_rewards (expires_at) WHERE status = 'AVAILABLE';
CREATE INDEX idx_user_avatar_equipped_slot ON user_avatar_equipped (user_id, slot);
CREATE INDEX idx_code_redemptions_user    ON code_redemptions (user_id);
CREATE INDEX idx_roulette_spins_user      ON roulette_spins (user_id, created_at);
CREATE INDEX idx_game_sessions_user       ON game_sessions (user_id, started_at);
CREATE INDEX idx_game_sessions_ranking    ON game_sessions (game_code, started_at) INCLUDE (user_id, score, level, finished_at)
    WHERE status = 'FINISHED' AND NOT flagged AND voided_at IS NULL;
CREATE INDEX idx_user_game_week           ON user_game_progress (game_code, week_start, week_score DESC, week_score_at) INCLUDE (user_id, week_level)
    WHERE week_score > 0;                                                             -- ranking en vivo de cada juego
CREATE INDEX idx_users_not_ranked         ON users (id) WHERE NOT (role = 'STUDENT' AND is_active AND NOT is_blocked);   -- fuera de los rankings
CREATE INDEX idx_game_sessions_expiry     ON game_sessions (expires_at) WHERE status = 'STARTED';
CREATE INDEX idx_ranking_closures_game    ON ranking_closures (game_code) WHERE game_code IS NOT NULL;
CREATE INDEX idx_avatar_votes_month_tgt   ON avatar_votes (period_month, target_user_id);
CREATE INDEX idx_avatar_votes_voter_month ON avatar_votes (voter_id, period_month);
CREATE INDEX idx_ranking_results_user     ON ranking_results (user_id);

-- Economía monetaria
CREATE INDEX idx_coin_ledger_user_created ON coin_ledger (user_id, created_at);
CREATE INDEX idx_coin_ledger_order        ON coin_ledger (order_id) WHERE order_id IS NOT NULL;
CREATE INDEX idx_coin_ledger_game         ON coin_ledger (game_session_id) WHERE game_session_id IS NOT NULL;
CREATE INDEX idx_coin_ledger_reason_day   ON coin_ledger (user_id, reason, created_at);

-- Pase
CREATE INDEX idx_pass_missions_level      ON pass_missions (season_id, level);
CREATE INDEX idx_pass_rewards_product     ON pass_rewards (product_id) WHERE product_id IS NOT NULL;
CREATE INDEX idx_user_pass_season         ON user_pass_progress (season_id, level);
CREATE INDEX idx_user_pass_mission        ON user_pass_missions (mission_id);
CREATE INDEX idx_user_pass_reward         ON user_pass_rewards (reward_id);

-- Personal, referidos y seguridad
CREATE INDEX idx_cart_staff_user          ON cart_staff (user_id);
CREATE INDEX idx_users_referred_by        ON users (referred_by, referral_rewarded_at) WHERE referred_by IS NOT NULL;
CREATE INDEX idx_orders_user_open         ON orders (user_id) WHERE status IN ('PENDING_VERIFICATION', 'PENDING_CASH', 'VERIFIED');
CREATE INDEX idx_stock_counts_difference  ON stock_counts (created_at) WHERE difference <> 0;   -- lo que mira el ADMIN
CREATE INDEX idx_cash_sessions_cart       ON cash_sessions (cart_id, service_date);
CREATE INDEX idx_auth_tokens_user_purpose ON auth_tokens (user_id, purpose, created_at);
CREATE INDEX idx_auth_tokens_verify_created ON auth_tokens (created_at) WHERE purpose = 'EMAIL_VERIFY';
CREATE INDEX idx_auth_tokens_recovery_created ON auth_tokens (created_at) WHERE purpose <> 'EMAIL_VERIFY';
CREATE INDEX idx_users_unverified         ON users (created_at) WHERE email_verified_at IS NULL AND anonymized_at IS NULL;
CREATE INDEX idx_login_attempts_user      ON login_attempts (user_id, created_at);
CREATE INDEX idx_login_attempts_created   ON login_attempts (created_at);
CREATE INDEX idx_login_attempts_ip        ON login_attempts (ip, created_at) WHERE NOT success;
CREATE INDEX idx_sessions_user_live       ON user_sessions (user_id) WHERE revoked_at IS NULL AND rotated_at IS NULL;
CREATE INDEX idx_sessions_family          ON user_sessions (family_id);
CREATE INDEX idx_audit_log_subject        ON audit_log (subject_user_id, created_at);
CREATE INDEX idx_audit_log_table          ON audit_log (table_name, created_at);
CREATE INDEX idx_audit_log_created        ON audit_log (category, created_at);

-- Los libros solo crecen: se limpian y se analizan más seguido que con los valores de fábrica, para que
-- sus conteos sigan saliendo solo del índice y los planes no envejezcan.
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['orders', 'order_items', 'order_status_history', 'inventory_movements', 'wallet_ledger', 'coin_ledger',
                             'game_sessions', 'audit_log'] LOOP
        EXECUTE format('ALTER TABLE %I SET (autovacuum_vacuum_insert_scale_factor = 0.05, autovacuum_analyze_scale_factor = 0.02)', t);
    END LOOP;
END $$;


-- ============================================================================
-- 18. DATOS SEMILLA
-- ============================================================================
-- Los valores de la economía son iniciales: el negocio debe calibrarlos con
-- el simulador y los reportes de Java (consultas_reportes.sql). is_sensitive = mueve
-- dinero, topes o seguridad; is_locked = solo lo cambia el propietario con una migración.
INSERT INTO app_settings (key, value, value_type, min_value, max_value, is_sensitive, is_locked, description) VALUES
    -- Operación
    ('abandon_block_threshold',          '3',     'INT',     1,    20,     FALSE, FALSE, 'Faltas en la ventana que bloquean la cuenta: pedidos en efectivo o con TiendaCoin no retirados, o en efectivo anulados tarde'),
    ('abandon_cash_threshold',           '2',     'INT',     1,    20,     FALSE, FALSE, 'Faltas en la ventana que suspenden el pago en efectivo'),
    ('cash_suspension_days',             '30',    'INT',     1,    365,    FALSE, FALSE, 'Días sin poder pagar en efectivo tras la suspensión'),
    ('max_open_cash_orders',             '1',     'INT',     1,    20,     TRUE,  FALSE, 'Pedidos por pagar en efectivo que puede tener un estudiante a la vez'),
    ('pickup_grace_minutes',             '5',     'INT',     0,    60,     FALSE, FALSE, 'Minutos de tolerancia para retirar después del fin del turno'),
    ('abandon_lookback_days',            '90',    'INT',     1,    365,    FALSE, FALSE, 'Ventana (días) para contar los pedidos no retirados y los comprobantes falsos'),
    ('deuna_fake_threshold',             '2',     'INT',     1,    20,     TRUE,  FALSE, 'Comprobantes DeUna falsos en la ventana que suspenden el pago por transferencia'),
    ('deuna_suspension_days',            '30',    'INT',     1,    365,    TRUE,  FALSE, 'Días sin poder pagar por transferencia tras la suspensión'),
    ('receipt_claim_days',               '30',    'INT',     1,    90,     TRUE,  FALSE, 'Días para reclamar por un comprobante rechazado; mientras tanto su captura no se borra'),
    ('deuna_hold_minutes',               '10',    'INT',     3,    60,     TRUE,  FALSE, 'Minutos que se aparta un pedido DeUna mientras el cliente transfiere y envía su captura'),
    ('deuna_max_unpaid_holds',           '2',     'INT',     1,    100,    TRUE,  FALSE, 'Pedidos DeUna apartados sin enviar captura que admite una cuenta en un día; pasado eso, no paga por transferencia hasta el día siguiente'),
    ('late_receipt_days',                '7',     'INT',     1,    60,     TRUE,  FALSE, 'Días tras vencer un apartado en que todavía se recibe la captura, para devolver ese dinero'),
    ('receipt_retry_minutes',            '2',     'INT',     0,    10,     TRUE,  FALSE, 'Minutos en que se puede cambiar, una sola vez, la captura de una transferencia. El administrador la ve después. 0 = no se puede cambiar'),
    ('receipt_alert_minutes',            '10',    'INT',     0,    1440,   TRUE,  FALSE, 'Minutos que puede esperar una captura, con su turno cerca, antes de avisar por correo a los administradores. 0 = no avisar'),
    ('deuna_account_name',               '',      'TEXT',    NULL, NULL,   TRUE,  FALSE, 'Nombre que ve en DeUna quien transfiere, para comprobar que es la cuenta correcta'),
    ('deuna_phone',                      '',      'TEXT',    NULL, NULL,   TRUE,  FALSE, 'Celular de la cuenta DeUna que recibe los pagos'),
    ('deuna_qr_url',                     '',      'TEXT',    NULL, NULL,   TRUE,  FALSE, 'Imagen del QR de cobro de DeUna (dirección https)'),
    ('deuna_unscheduled_expiry_hours',   '48',    'INT',     1,    720,    FALSE, FALSE, 'Horas para validar un pedido DeUna solo digital antes de anularlo'),
    ('max_open_orders_per_user',         '3',     'INT',     1,    20,     TRUE,  FALSE, 'Pedidos abiertos (sin retirar) que puede tener un estudiante a la vez'),
    ('guest_max_units',                  '3',     'INT',     1,    100,    TRUE,  FALSE, 'Unidades que puede pedir un invitado en un pedido'),
    ('guest_orders_enabled',             'true',  'BOOL',    NULL, NULL,   TRUE,  FALSE, 'Si se puede pedir sin cuenta. Apagado, los pedidos de invitado ya hechos siguen su curso'),
    ('guest_stock_pct',                  '30',    'INT',     1,    100,    TRUE,  FALSE, '% del stock de cada producto de un carrito que pueden apartar, entre todos, los invitados con el pago sin validar'),
    ('student_max_units',                '20',    'INT',     1,    1500,   TRUE,  FALSE, 'Unidades que puede apartar un estudiante sin pago validado, sumando sus pedidos abiertos. También es el máximo de un pedido'),
    ('new_account_max_units',            '3',     'INT',     1,    1500,   TRUE,  FALSE, 'Unidades que puede apartar sin pago validado, sumando sus pedidos abiertos, quien aún no ha retirado ninguna compra'),
    ('unproven_stock_pct',               '60',    'INT',     1,    100,    TRUE,  FALSE, '% del stock de cada producto de un carrito que pueden apartar sin pago validado, entre todos, los invitados y las cuentas que aún no han retirado ninguna compra'),
    ('unproven_cap_from_buyers',         '30',    'INT',     0,    10000,  TRUE,  FALSE, 'Clientes distintos que deben haber retirado una compra en un carrito para que rija unproven_stock_pct. Antes, todos son nuevos y ese tope solo dejaría producto sin vender'),
    ('person_stock_pct',                 '60',    'INT',     1,    100,    TRUE,  FALSE, '% de lo que queda de un producto en un carrito que puede llevarse una sola persona, contando lo que ya tiene por retirar. 100 = sin límite'),
    ('order_window_minutes',             '60',    'INT',     5,    1440,   TRUE,  FALSE, 'Minutos antes de que empiece un turno en que ya se puede pedir para él, y durante todo el turno. El stock del carrito es uno solo para todos sus turnos: con más tiempo, lo pedido para la tarde le quita producto a la mañana'),
    ('cancel_grace_minutes',             '2',     'INT',     0,    60,     TRUE,  FALSE, 'Minutos desde que se hace un pedido en efectivo o con TiendaCoin en que se puede anular, o quitarle un producto, aunque el turno ya haya empezado'),
    ('cancel_grace_per_day',             '2',     'INT',     0,    100,    TRUE,  FALSE, 'Veces al día que un estudiante puede arrepentirse en esos minutos. Después, anular en efectivo con el turno empezado es una falta y lo pagado con TiendaCoin ya no se anula'),
    ('receipt_retention_days',           '90',    'INT',     30,   3650,   TRUE,  FALSE, 'Días que se conserva la captura de DeUna tras cerrar el pedido (LOPDP)'),
    -- Gamificación
    ('hearts_per_order',                 '1',     'INT',     0,    10,     TRUE,  FALSE, 'Corazones extra de regalo, en cada juego, por cada compra física entregada'),
    ('reward_expiry_days',               '7',     'INT',     1,    365,    FALSE, FALSE, 'Días para retirar un premio físico'),
    ('max_avatar_votes_per_month',       '1',     'INT',     1,    31,     TRUE,  FALSE, 'Votos por estudiante por mes en el concurso de avatares'),
    ('default_avatar_items',             'park_day', 'TEXT', NULL, NULL,   FALSE, FALSE, 'asset_keys equipados al registrarse, además del personaje'),
    ('character_free_changes',           '1',     'INT',     0,    20,     TRUE,  FALSE, 'Cambios gratis entre los personajes iniciales'),
    ('character_change_price_tc',        '0.25',  'NUMERIC', 0,    20,     TRUE,  FALSE, 'TiendaCoin que cuesta cada cambio de personaje después de los gratuitos'),
    ('points_per_usd',                   '10',    'INT',     1,    1000,   TRUE,  FALSE, 'Puntos de ranking por dólar cuando el producto no fija los suyos'),
    ('points_on_store_coin_orders',      'false', 'BOOL',    NULL, NULL,   TRUE,  FALSE, 'Si lo pagado con TiendaCoin también suma puntos (evita contar dos veces el mismo dólar)'),
    ('streak_bonus_every_days',          '7',     'INT',     0,    365,    TRUE,  FALSE, 'Cada cuántos días seguidos de giro gratis se gana 1 giro extra (0 = nunca)'),
    ('game_max_sessions_per_day',        '20',    'INT',     1,    100,    TRUE,  FALSE, 'Partidas por estudiante y día, sumando todos los juegos (juego responsable)'),
    ('game_grace_seconds',               '120',   'INT',     10,   600,    TRUE,  FALSE, 'Segundos extra, además de la ronda, para cargar, pausar y enviar el resultado'),
    ('games_require_purchase',           'true',  'BOOL',    NULL, NULL,   TRUE,  FALSE, 'Si para jugar hay que haber retirado antes una compra pagada en efectivo o por transferencia. No cuentan las pagadas con TiendaCoin ni los premios'),
    ('weekly_ranking_top_n',             '3',     'INT',     1,    50,     TRUE,  FALSE, 'Puestos premiados del ranking semanal'),
    ('weekly_ranking_reward_product_id', '',      'UUID',    NULL, NULL,   TRUE,  FALSE, 'Producto premio del ranking semanal (vacío = sin producto)'),
    ('weekly_ranking_reward_quantity',   '1',     'INT',     1,    10,     TRUE,  FALSE, 'Unidades del producto premio por puesto'),
    ('weekly_ranking_reward_tc',         '0.25',  'NUMERIC', 0,    10,     TRUE,  FALSE, 'TiendaCoin ganado por puesto premiado del ranking semanal'),
    ('monthly_avatar_top_n',             '3',     'INT',     1,    50,     TRUE,  FALSE, 'Puestos premiados del concurso mensual de avatares'),
    ('monthly_avatar_reward_item_id',    '',      'UUID',    NULL, NULL,   TRUE,  FALSE, 'Ítem de avatar premio del concurso (vacío = sin ítem)'),
    ('monthly_avatar_reward_tc',         '0.25',  'NUMERIC', 0,    10,     TRUE,  FALSE, 'TiendaCoin ganado por puesto premiado del concurso'),
    -- TiendaCoin
    ('store_coin_name',                  'TiendaCoin', 'TEXT',    NULL, NULL,   FALSE, FALSE, 'Nombre visible de la moneda de la tienda'),
    ('store_coin_usd_value',             '1.10',  'NUMERIC', 0.01, 100,    TRUE,  TRUE,  'Valor en USD de 1 TiendaCoin, el mismo al ganarlo y al gastarlo. Cambiarlo cambia lo que ya tienen los estudiantes'),
    ('cashback_pct',                     '2',     'NUMERIC', 0,    20,     TRUE,  FALSE, '% de cada compra pagada con dinero, salvo el Pase, que vuelve como TiendaCoin'),
    ('game_daily_coin_cap',              '0.10',  'NUMERIC', 0,    5,      TRUE,  FALSE, 'Máximo de TiendaCoin por estudiante y día, sumando todos los juegos'),
    ('game_coin_spend_pct',              '5',     'NUMERIC', 0,    100,    TRUE,  FALSE, '% de lo que un estudiante retiró pagado con dinero, salvo el Pase, que puede recuperar jugando dentro de game_coin_spend_days. 0 = los juegos no dan TiendaCoin'),
    ('game_coin_spend_days',             '30',    'INT',     1,    365,    TRUE,  FALSE, 'Días hacia atrás en que se cuentan esas compras y lo ganado jugando'),
    ('coin_inactivity_days',             '180',   'INT',     0,    3650,   TRUE,  FALSE, 'Días sin actividad tras los que vence el TiendaCoin (0 = nunca)'),
    -- Pase AmaiCoin y referidos
    ('pass_season_months',               '3',     'INT',     1,    12,     TRUE,  FALSE, 'Meses que dura una temporada del Pase'),
    ('pass_auto_renew',                  'true',  'BOOL',    NULL, NULL,   TRUE,  FALSE, 'Si la siguiente temporada se programa sola al acercarse el fin de la actual'),
    ('pass_sales_close_days',            '14',    'INT',     0,    28,     TRUE,  FALSE, 'Días antes del fin de la temporada en que el Pase deja de venderse'),
    ('pass_duplicate_tc',                '0.25',  'NUMERIC', 0,    5,      TRUE,  FALSE, 'TiendaCoin que recibe quien ya tenía la prenda de un nivel del Pase'),
    ('pass_points_multiplier',           '1.5',   'NUMERIC', 1,    3,      TRUE,  FALSE, 'Multiplicador de puntos de ranking con el Pase (1 a 3)'),
    ('pass_cashback_bonus_pct',          '1',     'NUMERIC', 0,    20,     TRUE,  FALSE, '% extra de fragmentos por compra pagada con dinero con el Pase'),
    ('pass_hearts_per_order',            '1',     'INT',     0,    10,     TRUE,  FALSE, 'Corazones extra de regalo que suma el Pase, en cada juego, por compra física entregada'),
    ('referral_enabled',                 'true',  'BOOL',    NULL, NULL,   TRUE,  FALSE, 'Programa de referidos activo'),
    ('referral_bonus_tc',                '0.25',  'NUMERIC', 0,    20,     TRUE,  FALSE, 'TiendaCoin para cada uno, quien invita y el invitado. Los dos juntos no superan la mitad de la compra mínima'),
    ('referral_min_order_usd',           '2.00',  'NUMERIC', 0,    100,    TRUE,  FALSE, 'Compra mínima pagada con dinero que activa el premio del referido'),
    ('referral_window_days',             '7',     'INT',     1,    90,     TRUE,  FALSE, 'Días desde el registro para ingresar el código de quien invitó'),
    ('referral_max_per_month',           '5',     'INT',     0,    100,    TRUE,  FALSE, 'Premios por referir que cobra un estudiante al mes'),
    -- Seguridad y autenticación (los valores de contraseña los aplica el backend)
    ('local_login_enabled',              'true',  'BOOL',    NULL, NULL,   TRUE,  FALSE, 'Permite crear cuentas e ingresar con correo y contraseña además de Google'),
    ('one_account_per_mailbox',          'true',  'BOOL',    NULL, NULL,   TRUE,  FALSE, 'Si ana+1@gmail.com y a.na@gmail.com cuentan como ana@gmail.com, porque llegan al mismo buzón. Apagado, cada variante puede tener su cuenta'),
    ('unverified_account_days',          '7',     'INT',     1,    365,    TRUE,  FALSE, 'Días tras los que se borran los datos de una cuenta de estudiante que nunca confirmó su correo'),
    ('registration_emails_per_day',      '200',   'INT',     1,    100000, TRUE,  FALSE, 'Correos de confirmación que se envían en 24 horas. Sumado a recovery_emails_per_day, déjalo por debajo del límite de tu plan de Brevo: lo que sobra es para los avisos a los administradores'),
    ('recovery_emails_per_day',          '70',    'INT',     1,    100000, TRUE,  FALSE, 'Enlaces para restablecer la contraseña, desbloquearla o definir otro PIN que se envían en 24 horas, entre todas las cuentas'),
    ('google_allowed_domains',           '',      'TEXT',    NULL, NULL,   TRUE,  FALSE, 'Dominios de correo admitidos con Google, separados por comas (vacío = cualquiera)'),
    ('login_max_failed_attempts',        '3',     'INT',     1,    10,     TRUE,  FALSE, 'Contraseñas incorrectas seguidas que bloquean el ingreso con contraseña'),
    ('login_lockout_minutes',            '5',     'INT',     1,    60,     TRUE,  FALSE, 'Minutos del primer bloqueo de la contraseña; cada bloqueo seguido dura el doble'),
    ('login_lockout_max_minutes',        '60',    'INT',     5,    1440,   TRUE,  FALSE, 'Lo máximo que dura un bloqueo de la contraseña, por muchos que se acumulen'),
    ('recent_login_minutes',             '5',     'INT',     1,    30,     TRUE,  FALSE, 'Minutos desde el ingreso en esta sesión para crear el primer PIN o unir Google y, junto con el PIN del administrador, para los cambios delicados: parámetros sensibles, personal, monedas, regalos, corregir un pago validado y eliminar una cuenta'),
    ('password_min_length',              '10',    'INT',     8,    64,     TRUE,  FALSE, 'Longitud mínima de la contraseña (la valida el backend)'),
    ('auth_token_ttl_minutes',           '30',    'INT',     5,    1440,   TRUE,  FALSE, 'Vigencia de los enlaces de verificación, desbloqueo y restablecimiento'),
    ('auth_token_max_per_hour',          '3',     'INT',     1,    20,     TRUE,  FALSE, 'Enlaces por usuario, propósito y hora (evita bombardear un correo)'),
    ('auth_token_max_per_day',           '5',     'INT',     1,    100,    TRUE,  FALSE, 'Enlaces por usuario y propósito en 24 horas'),
    ('pin_max_failed_attempts',          '3',     'INT',     1,    10,     TRUE,  FALSE, 'PIN incorrectos seguidos que bloquean las operaciones de dinero'),
    ('admin_pin_lockout_minutes',        '15',    'INT',     5,    1440,   TRUE,  FALSE, 'Minutos que se bloquea el PIN de un administrador tras 3 fallos seguidos'),
    ('wallet_pin_required',              'true',  'BOOL',    NULL, NULL,   TRUE,  FALSE, 'Pagar montos altos con TiendaCoin exige confirmar el PIN'),
    ('wallet_pin_threshold_tc',          '5',     'NUMERIC', 0,    1000,   TRUE,  FALSE, 'TiendaCoin que se puede gastar en 24 horas sin confirmar el PIN, en un pago o en varios'),
    ('wallet_step_up_minutes',           '5',     'INT',     1,    60,     TRUE,  FALSE, 'Minutos que dura la confirmación del PIN'),
    ('session_refresh_days',             '30',    'INT',     1,    90,     TRUE,  FALSE, 'Vigencia del refresh token (se renueva al usarlo)'),
    ('session_absolute_days',            '90',    'INT',     1,    365,    TRUE,  FALSE, 'Días que dura como mucho una sesión desde el ingreso, aunque se renueve'),
    ('session_rotation_grace_seconds',   '60',    'INT',     5,    120,    TRUE,  FALSE, 'Segundos en que un refresh token ya rotado se acepta otra vez, por si la respuesta se perdió; después es un robo'),
    ('session_max_per_user',             '5',     'INT',     1,    20,     TRUE,  FALSE, 'Dispositivos con sesión abierta a la vez por usuario'),
    ('login_attempts_retention_days',    '90',    'INT',     30,   365,    TRUE,  FALSE, 'Días que se conservan los intentos de ingreso (LOPDP)'),
    ('heart_sales_enabled',              'true',  'BOOL',    NULL, NULL,   TRUE,  FALSE, 'Si los corazones extra se venden por transferencia y en efectivo. Con TiendaCoin se compran siempre'),
    -- Bloqueado: solo una migración del propietario lo cambia
    ('max_preorder_days',                '0',     'INT',     0,    60,     TRUE,  TRUE,  'Con cuántos días de anticipación se puede pedir. 0 = solo para el mismo día. El stock es uno solo por carrito: un pedido para otro día dejaría sin vender lo de hoy'),
    ('spin_sales_enabled',               'false', 'BOOL',    NULL, NULL,   TRUE,  TRUE,  'Si los giros se venden. La suerte no se compra: queda apagado');

-- La casilla del registro se publica aquí porque su texto es exactamente este. El
-- REGLAMENTO_MONEDAS y la PRIVACIDAD los publica el ADMIN con fn_publish_legal_document
-- desde su panel; hasta entonces nadie usa monedas ni juega.
INSERT INTO legal_documents (code, version, title, url, content_sha256)
SELECT 'DECLARACION_EDAD', 1, t, 'https://amaicoin.app/legal/declaracion-edad-v1', fn_sha256_hex(t)
  FROM (VALUES ('Tengo 15 años o más, o mi representante me autoriza')) x(t);

-- Un corazón se pierde al chocar (Esquiva y corre), cuando las piezas llegan arriba (Bloques: se limpia el
-- tablero y se sigue) o al llegar a fallos_por_corazon parejas falladas (Cartas pares).
-- Juegos. Nacen apagados: el ADMIN enciende cada uno cuando su pantalla esté publicada en la PWA. Sus
-- niveles se crean solos y aquí se calibran: son un punto de partida para ajustar en el piloto con el
-- reporte resumen_juegos. En los tres juegos ganar da 0,005, 0,015 y 0,03 TC, hasta el tope de cada estudiante
-- (fn_game_coin_cap_left). Los tres primeros de cada ranking semanal ganan 3 corazones de ese juego: un puntaje falseado no da
-- monedas ni productos.
-- Cartas pares vale 100 puntos por pareja encontrada: la meta es encontrarlas todas. Esquiva y corre no tiene meta porque se gana al
-- llegar al final: por eso su tiempo mínimo es casi toda la ronda.
INSERT INTO games (code, name, description, sort_order) VALUES
    ('bloques',    'Bloques',           'Encaja las piezas que caen y llega al puntaje antes de que acabe el tiempo', 10),
    ('parejas',    'Cartas pares',      'Encuentra todas las parejas antes de que acabe el tiempo',                   20),
    ('obstaculos', 'Esquiva y corre',   'Corre con tu personaje, esquiva los obstáculos y llega al final',            30);

UPDATE game_levels l
   SET round_seconds = v.secs, round_hearts = v.hearts, min_seconds = v.min_s, goal_score = v.goal, max_score = v.max_s,
       max_score_per_second = v.rate, reward_tc = v.tc, difficulty = v.dif::jsonb
  FROM (VALUES
    ('obstaculos', 'EASY',   60,  3,    58,  0,    3000,  50,  0.005, '{"obstaculos_por_minuto": 40, "velocidad": 1.0}'),
    ('obstaculos', 'MEDIUM', 90,  3,    88,  0,    4500,  50,  0.015, '{"obstaculos_por_minuto": 60, "velocidad": 1.3}'),
    ('obstaculos', 'HARD',   120, 2,    118, 0,    6000,  50,  0.03,  '{"obstaculos_por_minuto": 80, "velocidad": 1.6}'),
    ('bloques',    'EASY',   120, 3,    20,  1000, 10000, 100, 0.005, '{"velocidad": 1.0}'),
    ('bloques',    'MEDIUM', 180, 3,    40,  2500, 15000, 100, 0.015, '{"velocidad": 1.4}'),
    ('bloques',    'HARD',   240, 2,    60,  5000, 20000, 100, 0.03,  '{"velocidad": 1.8}'),
    ('parejas',    'EASY',   60,  3,    15,  600,  1000,  100, 0.005, '{"parejas": 6, "fallos_por_corazon": 4}'),
    ('parejas',    'MEDIUM', 90,  3,    30,  1000, 2000,  100, 0.015, '{"parejas": 10, "fallos_por_corazon": 6}'),
    ('parejas',    'HARD',   120, 2,    45,  1500, 3000,  100, 0.03,  '{"parejas": 15, "fallos_por_corazon": 8}')
  ) AS v (game, lvl, secs, hearts, min_s, goal, max_s, rate, tc, dif)
 WHERE l.game_code = v.game AND l.level = v.lvl::game_level_enum;

-- Espacios del avatar (referencia: Roblox), en orden de capas de atrás hacia adelante.
INSERT INTO avatar_slots (code, name, max_items, default_asset_key, sort_order) VALUES
    ('BACKGROUND', 'Fondo',                1, 'park_day',      10),
    ('EFFECT',     'Aura o efecto',        1, NULL,            20),
    ('BACK',       'Espalda (alas, capa)', 1, NULL,            30),
    ('PET',        'Mascota',              1, NULL,            40),
    ('CHARACTER',  'Personaje',            1, 'dog',           50),     -- solo cambia con fn_change_character
    ('SHOES',      'Zapatos',              1, NULL,            60),
    ('OUTFIT',     'Ropa',                 1, NULL,            70),
    ('NECK',       'Cuello (bufanda)',     1, NULL,            80),
    ('FACE',       'Cara',                 1, NULL,            90),
    ('EYEWEAR',    'Gafas',                1, NULL,           100),
    ('HAIR',       'Peinado',              1, NULL,           110),
    ('HAT',        'Sombrero o gorra',     1, NULL,           120),
    ('HAND',       'Objeto en la mano',    1, NULL,           130),
    ('ACCESSORY',  'Accesorios',           3, NULL,           140),
    ('FRAME',      'Marco del perfil',     1, NULL,           150);

INSERT INTO products (name, description, price, points_reward, type, avatar_slot, avatar_asset_key, is_exclusive) VALUES
    ('Perro',                'Personaje inicial',          0.00, 0, 'AVATAR_ITEM', 'CHARACTER',  'dog',      FALSE),
    ('Gato',                 'Personaje inicial',          0.00, 0, 'AVATAR_ITEM', 'CHARACTER',  'cat',      FALSE),
    ('Fondo Parque Soleado', 'Escenario inicial gratuito', 0.00, 0, 'AVATAR_ITEM', 'BACKGROUND', 'park_day', FALSE);
-- Un personaje nuevo a la venta es otra fila igual, con precio: sale en el catálogo digital y se paga
-- como cualquier producto. avatar_asset_key es el nombre de su dibujo pixel art en la PWA.

-- Pase AmaiCoin: uno por temporada de tres meses. Abre los premios comprados de los 10 niveles y, mientras
-- dura, da los beneficios de los parámetros pass_*: puntos x1,5, +1 % de fragmentos, +1 corazón por
-- compra en cada juego y lo exclusivo. Sin giros ni monedas en su lado comprado: no se compra suerte.
INSERT INTO products (name, description, price, unit_cost, type) VALUES
    ('Pase AmaiCoin', 'Un premio extra en cada uno de los 10 niveles de la temporada, con el marco exclusivo en el último, y más puntos, fragmentos y corazones por tus compras',
     4.00, 0.00, 'PASS');

-- Corazones extra: un paquete por juego, a la venta desde el inicio. No vencen y se gastan después de los
-- gratis del día. Cada juego nuevo necesita el suyo. El suelto y el giro extra son premios: no se venden.
INSERT INTO products (name, description, price, unit_cost, type, digital_amount, game_code)
SELECT '3 corazones de ' || g.name, 'Corazones extra para ' || g.name || '. No vencen, y si ganas la ronda los recuperas', 0.50, 0.00, 'DIGITAL_HEART', 3, g.code
  FROM games g ORDER BY g.sort_order;
INSERT INTO products (name, description, price, unit_cost, points_reward, type, digital_amount, is_exclusive) VALUES
    ('Corazón',    'Un corazón extra en cada juego', 0.00, 0.00, 0, 'DIGITAL_HEART', 1, TRUE),
    ('Giro extra', 'Un giro más en la ruleta',       0.00, 0.00, 0, 'DIGITAL_SPIN',  1, TRUE);

-- Ruleta: el giro gratis de cada día. No sortea TiendaCoin ni nada comprado.
INSERT INTO roulette_prizes (label, tier, product_id, quantity, weight)
SELECT v.label, v.tier, p.id, v.qty, v.weight
  FROM (VALUES ('1 corazón en cada juego', 'COMUN', 'Corazón', 1, 50), ('2 corazones en cada juego', 'RARO', 'Corazón', 2, 20),
               ('3 corazones en cada juego', 'RARO', 'Corazón', 3, 5), ('Giro extra', 'RARO', 'Giro extra', 1, 10),
               ('Sigue participando', 'NADA', NULL, 1, 15)) AS v (label, tier, product, qty, weight)
  LEFT JOIN products p ON p.name = v.product;

-- Cambio de personaje: su precio sale del parámetro character_change_price_tc.
INSERT INTO products (name, description, price, unit_cost, points_reward, type, digital_amount) VALUES
    ('Cambio de personaje', 'Cambia entre tus personajes iniciales una vez más', 0.28, 0.00, 0, 'CHARACTER_CHANGE', 1);

-- Lo que solo da el nivel difícil: 6 corazones extra de ese juego por cada 10 victorias seguidas, una vez
-- por semana. El ADMIN puede cambiarlo por otro producto, también uno físico.
UPDATE game_levels l SET bonus_product_id = p.id, bonus_quantity = 2
  FROM products p WHERE l.level = 'HARD' AND p.type = 'DIGITAL_HEART' AND p.game_code = l.game_code;
UPDATE games g SET ranking_reward_product_id = p.id FROM products p WHERE p.type = 'DIGITAL_HEART' AND p.game_code = g.code;

-- Prendas exclusivas del Pase: tres colecciones, una por temporada. No se venden ni salen en ningún otro
-- lado; el marco, solo en el nivel 10 comprado. Cada temporada nueva toma la siguiente colección.
INSERT INTO products (name, description, price, points_reward, type, avatar_slot, avatar_asset_key, rarity, is_exclusive, pass_only)
SELECT s.item || ' ' || c.name, 'Exclusivo del Pase AmaiCoin', 0.00, 0, 'AVATAR_ITEM', s.slot, s.prefix || c.key, s.rarity::avatar_rarity_enum, TRUE, TRUE
  FROM (VALUES ('Algodón de Azúcar', 'algodon'), ('Caramelo', 'caramelo'), ('Chocolate', 'chocolate')) AS c (name, key)
 CROSS JOIN (VALUES ('Gorra', 'HAT', 'hat_', 'RARE'), ('Gafas', 'EYEWEAR', 'glasses_', 'RARE'), ('Fondo', 'BACKGROUND', 'bg_', 'EPIC'),
                    ('Capa', 'BACK', 'cape_', 'EPIC'), ('Aura', 'EFFECT', 'aura_', 'EPIC'), ('Marco', 'FRAME', 'frame_', 'LEGENDARY')) AS s (item, slot, prefix, rarity);

-- Primera temporada, en borrador: el ADMIN la revisa y le da fecha con fn_admin_schedule_pass_season
-- cuando los juegos estén publicados. Las siguientes se programan solas (sp_roll_pass_season).
INSERT INTO pass_seasons (number, name) VALUES (1, 'Temporada 1: Algodón de Azúcar');
INSERT INTO pass_levels (season_id, level, missions_required) SELECT s.id, n, 2 FROM pass_seasons s, generate_series(1, 10) n;
INSERT INTO pass_missions (season_id, level, sort_order, kind, game_code, game_level, min_order_usd, target, title)
SELECT s.id, v.level, v.ord, v.kind::pass_mission_enum, v.game, v.dif::game_level_enum, v.usd, v.target, v.title
  FROM pass_seasons s, (VALUES
    (1,  1, 'PLAY_GAMES',   NULL,         NULL,     NULL::numeric, 3,  'Juega 3 rondas de cualquier juego'),
    (1,  2, 'WIN_GAMES',    NULL,         NULL,     NULL, 1,  'Gana 1 ronda de cualquier juego'),
    (1,  3, 'BUY_PRODUCTS', NULL,         NULL,     NULL, 1,  'Compra 1 producto del carrito'),
    (2,  1, 'PLAY_GAMES',   'obstaculos', NULL,     NULL, 5,  'Juega 5 rondas de Esquiva y corre'),
    (2,  2, 'WIN_GAMES',    'parejas',    NULL,     NULL, 2,  'Gana 2 rondas de Cartas pares'),
    (2,  3, 'BUY_ORDERS',   NULL,         NULL,     1,    1,  'Haz una compra de al menos 1 dólar'),
    (3,  1, 'PLAY_GAMES',   'bloques',    NULL,     NULL, 5,  'Juega 5 rondas de Bloques'),
    (3,  2, 'WIN_GAMES',    NULL,         NULL,     NULL, 3,  'Gana 3 rondas de cualquier juego'),
    (3,  3, 'BUY_PRODUCTS', NULL,         NULL,     NULL, 3,  'Compra 3 productos del carrito'),
    (4,  1, 'PLAY_GAMES',   'parejas',    NULL,     NULL, 10, 'Juega 10 rondas de Cartas pares'),
    (4,  2, 'WIN_GAMES',    'obstaculos', NULL,     NULL, 3,  'Gana 3 rondas de Esquiva y corre'),
    (4,  3, 'BUY_ORDERS',   NULL,         NULL,     2,    1,  'Haz una compra de al menos 2 dólares'),
    (5,  1, 'PLAY_GAMES',   NULL,         NULL,     NULL, 15, 'Juega 15 rondas de cualquier juego'),
    (5,  2, 'WIN_GAMES',    'bloques',    NULL,     NULL, 5,  'Gana 5 rondas de Bloques'),
    (5,  3, 'BUY_ORDERS',   NULL,         NULL,     1,    2,  'Haz 2 compras de al menos 1 dólar'),
    (6,  1, 'PLAY_GAMES',   'obstaculos', NULL,     NULL, 20, 'Juega 20 rondas de Esquiva y corre'),
    (6,  2, 'WIN_GAMES',    NULL,         NULL,     NULL, 8,  'Gana 8 rondas de cualquier juego'),
    (6,  3, 'BUY_PRODUCTS', NULL,         NULL,     NULL, 5,  'Compra 5 productos del carrito'),
    (7,  1, 'PLAY_GAMES',   'bloques',    NULL,     NULL, 20, 'Juega 20 rondas de Bloques'),
    (7,  2, 'WIN_GAMES',    NULL,         'MEDIUM', NULL, 5,  'Gana 5 rondas en nivel medio o difícil'),
    (7,  3, 'BUY_ORDERS',   NULL,         NULL,     1,    3,  'Haz 3 compras de al menos 1 dólar'),
    (8,  1, 'PLAY_GAMES',   'parejas',    NULL,     NULL, 20, 'Juega 20 rondas de Cartas pares'),
    (8,  2, 'WIN_GAMES',    NULL,         NULL,     NULL, 10, 'Gana 10 rondas de cualquier juego'),
    (8,  3, 'BUY_ORDERS',   NULL,         NULL,     2,    2,  'Haz 2 compras de al menos 2 dólares'),
    (9,  1, 'PLAY_GAMES',   NULL,         NULL,     NULL, 30, 'Juega 30 rondas de cualquier juego'),
    (9,  2, 'WIN_GAMES',    NULL,         'MEDIUM', NULL, 10, 'Gana 10 rondas en nivel medio o difícil'),
    (9,  3, 'BUY_ORDERS',   NULL,         NULL,     1,    4,  'Haz 4 compras de al menos 1 dólar'),
    (10, 1, 'PLAY_GAMES',   NULL,         NULL,     NULL, 40, 'Juega 40 rondas de cualquier juego'),
    (10, 2, 'WIN_GAMES',    NULL,         'HARD',   NULL, 1,  'Gana 1 ronda en nivel difícil'),
    (10, 3, 'BUY_ORDERS',   NULL,         NULL,     1,    5,  'Haz 5 compras de al menos 1 dólar')
  ) AS v (level, ord, kind, game, dif, usd, target, title);
INSERT INTO pass_rewards (season_id, level, track, product_id, quantity, store_coin)
SELECT s.id, v.level, v.track::pass_track_enum, p.id, v.qty, v.tc
  FROM pass_seasons s
 CROSS JOIN (VALUES
    (1,  'FREE', 'Corazón', 1, NULL::numeric), (1,  'PREMIUM', 'hat_algodon',     1, NULL::numeric),
    (2,  'FREE', 'Corazón', 2, NULL),          (2,  'PREMIUM', 'Corazón',         3, NULL),
    (3,  'FREE', NULL,     1, 0.05),          (3,  'PREMIUM', 'glasses_algodon', 1, NULL),
    (4,  'FREE', 'Corazón', 2, NULL),          (4,  'PREMIUM', 'Cambio de personaje', 1, NULL),
    (5,  'FREE', 'Corazón', 3, NULL),          (5,  'PREMIUM', 'bg_algodon',      1, NULL),
    (6,  'FREE', NULL,     1, 0.05),          (6,  'PREMIUM', 'Corazón',         4, NULL),
    (7,  'FREE', 'Corazón', 3, NULL),          (7,  'PREMIUM', 'cape_algodon',    1, NULL),
    (8,  'FREE', 'Corazón', 3, NULL),          (8,  'PREMIUM', 'Corazón',         5, NULL),
    (9,  'FREE', NULL,     1, 0.05),          (9,  'PREMIUM', 'aura_algodon',    1, NULL),
    (10, 'FREE', 'Corazón', 5, 0.10),          (10, 'PREMIUM', 'frame_algodon',   1, NULL)
  ) AS v (level, track, item, qty, tc)
  LEFT JOIN products p ON p.avatar_asset_key = v.item OR (p.avatar_asset_key IS NULL AND p.name = v.item);

-- ============================================================================
-- 19. SEGURIDAD DE LA BASE DE DATOS (Supabase / PostgreSQL)
-- ============================================================================
--  Esta sección es idempotente: se puede volver a ejecutar sola sobre una base
--  ya creada (por ejemplo, después de agregar una tabla o una función). En
--  Flyway es la migración repetible R__amaicoin_seguridad.sql, que cambia con cada
--  migración nueva y por eso se vuelve a aplicar: una función reemplazada recupera su
--  search_path y una tabla nueva queda con RLS.
--
--   19.1 Dos roles con mínimo privilegio. amaicoin_app (canal común) escribe solo su perfil, sus votos y
--        sus prendas. amaicoin_admin (canal de administración) hereda lo anterior y suma el catálogo, los
--        parámetros, las sesiones, el ingreso y las funciones del ADMIN. Ledgers, saldos,
--        credenciales y pedidos se escriben únicamente desde funciones SECURITY DEFINER que
--        validan al actor (app.user_id).
--   19.2 Row Level Security por actor: cada estudiante ve solo sus filas; el
--        personal ve lo que su trabajo exige; las credenciales no las lee nadie.
--   19.3 Vistas con los permisos de quien consulta, salvo las públicas.
--   19.4 Funciones con search_path fijo; las internas no son ejecutables.
--   19.5 API REST de Supabase cerrada para anon, authenticated y service_role.
--   19.6 Nadie salvo el propietario crea objetos en el esquema public.
--   19.7 TRUNCATE bloqueado en tablas históricas, contables y de seguridad.
--
--   19.8 Límites de tiempo y JIT del usuario de conexión, si ya existe.
--
--  Usuarios de conexión del backend (se crean aparte para no dejar las contraseñas
--  en el script, antes de aplicar esta sección; ver db/crear_roles.sql):
--     amaicoin_backend        en el rol amaicoin_app     canal común
--     amaicoin_backend_admin  en el rol amaicoin_admin   canal de administración
-- ============================================================================

-- 19.1 Roles de la aplicación con mínimo privilegio -----------------------------
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'amaicoin_app') THEN
        CREATE ROLE amaicoin_app NOLOGIN;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'amaicoin_admin') THEN
        CREATE ROLE amaicoin_admin NOLOGIN;
    END IF;
    IF NOT pg_has_role('amaicoin_admin', 'amaicoin_app', 'USAGE') THEN
        GRANT amaicoin_app TO amaicoin_admin;
    END IF;
END $$;

GRANT USAGE ON SCHEMA public TO amaicoin_app;
REVOKE ALL ON ALL TABLES IN SCHEMA public FROM amaicoin_app, amaicoin_admin;

-- Lectura de tablas y vistas (RLS decide qué filas). Los hashes de contraseña,
-- PIN y tokens no los lee ni la aplicación: solo las funciones fn_auth_*. Las sesiones,
-- solo el canal de administración.
GRANT SELECT ON ALL TABLES IN SCHEMA public TO amaicoin_app;
REVOKE SELECT ON user_credentials, auth_tokens, user_sessions FROM amaicoin_app;
GRANT SELECT ON user_sessions TO amaicoin_admin;
DO $$
BEGIN
    IF to_regclass('public.flyway_schema_history') IS NOT NULL THEN
        REVOKE ALL ON public.flyway_schema_history FROM amaicoin_app;
    END IF;
END $$;
-- Escritura con JPA por el canal común: votos, avatar equipado y las columnas del perfil. Nada en pedidos,
-- libros, saldos, premios, autorizaciones ni credenciales: eso solo por funciones.
GRANT INSERT ON avatar_votes, user_avatar_equipped TO amaicoin_app;
GRANT DELETE ON user_avatar_equipped TO amaicoin_app;
GRANT UPDATE (full_name, display_name, cedula, gamification_paused_until, version) ON users TO amaicoin_app;
-- Por el canal de administración: además, el catálogo del ADMIN (lo verifica trg_00_*_admin_only) y las sesiones.
GRANT INSERT ON locations, carts, cart_staff, schedules, service_exceptions, avatar_slots, products, cart_inventory,
                roulette_prizes, games, promotions, promotion_products, user_sessions
   TO amaicoin_admin;
GRANT DELETE ON cart_staff, service_exceptions TO amaicoin_admin;
-- Pase: el ADMIN edita niveles, misiones y premios, y borra borradores. Crear una temporada y darle fecha,
-- solo con fn_admin_create_pass_season y fn_admin_schedule_pass_season.
GRANT INSERT, UPDATE, DELETE ON pass_levels, pass_missions, pass_rewards TO amaicoin_admin;
GRANT DELETE ON pass_seasons TO amaicoin_admin;
GRANT UPDATE (name) ON pass_seasons TO amaicoin_admin;
GRANT UPDATE ON locations, carts, schedules, products, roulette_prizes, games,
                promotions, promotion_products
   TO amaicoin_admin;
-- Permisos por columna: lo demás no se puede ni intentar (defensa contra la
-- asignación masiva de JPA). Exigen @DynamicUpdate en esas entidades.
GRANT UPDATE (value) ON app_settings TO amaicoin_admin;
GRANT UPDATE (round_seconds, round_hearts, min_seconds, goal_score, max_score, max_score_per_second, reward_tc, wins_to_level_up,
              bonus_product_id, bonus_quantity, bonus_max_per_week, difficulty, version) ON game_levels TO amaicoin_admin;
GRANT UPDATE (name, max_items, default_asset_key, sort_order, is_active) ON avatar_slots TO amaicoin_admin;
GRANT UPDATE (min_stock, version) ON cart_inventory TO amaicoin_admin;
GRANT UPDATE (is_active, expires_at) ON physical_codes TO amaicoin_admin;
GRANT UPDATE (last_used_at, rotated_at, replaced_by, revoked_at, revoke_reason) ON user_sessions TO amaicoin_admin;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO amaicoin_app;

-- 19.2 Row Level Security por actor --------------------------------------------
-- Las expresiones usan (SELECT fn...) para que PostgreSQL evalúe el actor una
-- sola vez por consulta (initplan) y no una vez por fila. El propietario y las
-- funciones SECURITY DEFINER no están sujetos a RLS; por eso las funciones que
-- deben ver a otros usuarios (rankings, cupos, ediciones limitadas) lo son.
-- El vendedor no lee pedidos ni usuarios: trabaja con su panel (vista del
-- propietario, filtrada por sus carritos y con la cédula enmascarada).
DO $$
DECLARE
    r       record;
    v_admin text := '%I = (SELECT fn_app_user_id()) OR (SELECT fn_app_is_admin())';
    v_rules jsonb := jsonb_build_object(
        -- públicas (catálogo, reglas, resultados, avatar)
        'app_settings', 'true', 'locations', 'true', 'carts', 'true', 'schedules', 'true',
        'service_exceptions', 'true', 'avatar_slots', 'true', 'products', 'true', 'cart_inventory', 'true', 'promotions', 'true',
        'promotion_products', 'true', 'roulette_prizes', 'true', 'games', 'true', 'game_levels', 'true', 'legal_documents', 'true',
        'ranking_closures', 'true', 'ranking_results', 'true',
        -- una temporada en borrador solo la ve el ADMIN, con sus niveles, misiones y premios
        'pass_seasons', 'starts_on IS NOT NULL OR (SELECT fn_app_is_admin())',
        'pass_levels', 'EXISTS (SELECT 1 FROM pass_seasons s WHERE s.id = season_id)',
        'pass_missions', 'EXISTS (SELECT 1 FROM pass_seasons s WHERE s.id = season_id)',
        'pass_rewards', 'EXISTS (SELECT 1 FROM pass_seasons s WHERE s.id = season_id)',
        -- propias o del ADMIN
        'users', format(v_admin, 'id'),
        'cart_staff', format(v_admin, 'user_id'),
        'cash_sessions', 'fn_app_operates_cart(cart_id)',
        'direct_sales', 'EXISTS (SELECT 1 FROM cash_sessions c WHERE c.id = cash_session_id)',
        'user_game_stats', format(v_admin, 'user_id'),
        'user_game_progress', format(v_admin, 'user_id'),
        'orders', format(v_admin, 'user_id'),
        'order_items', 'EXISTS (SELECT 1 FROM orders o WHERE o.id = order_id)',
        'order_status_history', 'EXISTS (SELECT 1 FROM orders o WHERE o.id = order_id)',
        'receipt_claims', 'EXISTS (SELECT 1 FROM orders o WHERE o.id = order_id)',
        'user_rewards', format(v_admin, 'user_id'),
        'coin_balances', format(v_admin, 'user_id'),
        'coin_ledger', format(v_admin, 'user_id'),
        'wallet_ledger', format(v_admin, 'user_id'),
        'user_avatar_items', format(v_admin, 'user_id'),
        'user_pass_progress', format(v_admin, 'user_id'),
        'user_pass_missions', format(v_admin, 'user_id'),
        'user_pass_rewards', format(v_admin, 'user_id'),
        'game_sessions', format(v_admin, 'user_id'),
        'roulette_spins', format(v_admin, 'user_id'),
        'code_redemptions', format(v_admin, 'user_id'),
        'avatar_votes', format(v_admin, 'voter_id'),
        'user_consents', format(v_admin, 'user_id'),
        'user_sessions', format(v_admin, 'user_id'),
        -- solo ADMIN
        'inventory_movements', '(SELECT fn_app_is_admin())',
        'stock_counts', '(SELECT fn_app_is_admin())',           -- quien contó no ve cuánto se esperaba
        'physical_codes', '(SELECT fn_app_is_admin())',
        'login_attempts', '(SELECT fn_app_is_admin())',
        'audit_log', '(SELECT fn_app_is_admin())'
        -- user_credentials y auth_tokens: RLS sin política (nadie) y sin permisos.
    );
BEGIN
    FOR r IN SELECT c.oid::regclass AS rel, c.relname
               FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
              WHERE n.nspname = 'public' AND c.relkind IN ('r', 'p')
                -- Flyway tiene en uso su historial mientras migra: alterarlo aquí la dejaría colgada.
                -- Queda sin permisos para la aplicación ni para la API de Supabase.
                AND c.relname <> 'flyway_schema_history' LOOP
        EXECUTE format('ALTER TABLE %s ENABLE ROW LEVEL SECURITY', r.rel);
        EXECUTE format('DROP POLICY IF EXISTS p_amaicoin_app ON %s', r.rel);
        CONTINUE WHEN NOT v_rules ? r.relname;
        -- La misma regla para leer y para escribir: nadie inserta filas a nombre de otro. amaicoin_admin la hereda.
        EXECUTE format('CREATE POLICY p_amaicoin_app ON %1$s FOR ALL TO amaicoin_app USING (%2$s) WITH CHECK (%2$s)',
                       r.rel, v_rules ->> r.relname);
    END LOOP;
    -- El avatar es público para leerlo, pero cada estudiante viste solo el suyo. El personaje queda
    -- fuera: se cambia con fn_change_character, que lleva la cuenta y lo cobra.
    DROP POLICY IF EXISTS p_avatar_read ON user_avatar_equipped;
    DROP POLICY IF EXISTS p_avatar_insert ON user_avatar_equipped;
    DROP POLICY IF EXISTS p_avatar_delete ON user_avatar_equipped;
    CREATE POLICY p_avatar_read   ON user_avatar_equipped FOR SELECT TO amaicoin_app USING (true);
    CREATE POLICY p_avatar_insert ON user_avatar_equipped FOR INSERT TO amaicoin_app WITH CHECK (user_id = (SELECT fn_app_user_id()) AND slot <> 'CHARACTER');
    CREATE POLICY p_avatar_delete ON user_avatar_equipped FOR DELETE TO amaicoin_app USING (user_id = (SELECT fn_app_user_id()) AND slot <> 'CHARACTER');
END $$;

-- 19.3 Vistas con los permisos de quien consulta (PostgreSQL 15 o superior) -----
-- Excepción deliberada: las vistas públicas (rankings y perfiles), el panel de
-- seguridad (filtra por fn_app_is_admin() dentro de la vista), el panel del vendedor
-- (filtra por sus carritos y enmascara la cédula) y las cajas (filtra por sus carritos).
DO $$
DECLARE r record;
BEGIN
    IF current_setting('server_version_num')::int >= 150000 THEN
        FOR r IN SELECT c.oid::regclass AS rel, c.relname
                   FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                  WHERE n.nspname = 'public' AND c.relkind = 'v' LOOP
            EXECUTE format('ALTER VIEW %s SET (security_invoker = %s)', r.rel,
                           CASE WHEN r.relname IN ('vw_weekly_leaderboard', 'vw_monthly_avatar_leaderboard', 'vw_game_leaderboard',
                                                   'vw_public_profiles', 'vw_admin_security_overview',
                                                   'vw_vendor_active_orders', 'vw_cash_sessions')
                                THEN 'false' ELSE 'true' END);
        END LOOP;
    END IF;
END $$;

-- 19.4 Funciones: search_path fijo y ejecución solo para la aplicación ----------
-- Las de una sola expresión (RETURN) no lo necesitan: PostgreSQL ya resolvió sus nombres al crearlas, y
-- fijarlo impediría incorporarlas en la consulta. El revisor de Supabase puede señalarlas; es a propósito.
-- Se excluyen las funciones de extensiones (pgcrypto, btree_gist) y las que PostgreSQL crea por
-- su cuenta para un tipo: no son del propietario y en Supabase no se pueden alterar. Las del ingreso, las
-- del ADMIN y las tareas programadas se conceden solo al canal de administración: una función nueva que
-- exija el rol ADMIN queda ahí sin tener que anotarla. Las internas no se conceden: un error o una inyección en el backend no puede acreditarse
-- monedas, puntos o premios, ni emitir tokens o borrar sesiones a voluntad.
DO $$
DECLARE
    r record;
    v_internal text[] := ARRAY['fn_admin_key', 'fn_coin_post', 'fn_award_store_coin', 'fn_store_coin_spend',
                               'fn_store_coin_refund_order', 'fn_wallet_apply', 'fn_grant_reward',
                               'fn_give_avatar_item', 'fn_auth_issue_token', 'fn_auth_consume_token',
                               'fn_auth_recent_login', 'fn_auth_store_password',
                               'fn_sessions_revoke_user', 'fn_audit_security', 'fn_give_hearts', 'fn_pass_give', 'fn_pass_activate', 'fn_pass_track',
                               'fn_pass_season_check', 'fn_pass_copy_season',
                               'fn_referral_reward', 'fn_insert_order_item',
                               'fn_assert_editable_order', 'fn_order_ticket', 'fn_order_by_code',
                               'fn_dispatch_cart', 'fn_assert_cash_allowed', 'fn_deuna_reference',
                               'fn_student_starter_items', 'fn_refresh_open_orders',
                               'fn_lock_accounts', 'fn_lock_editions', 'fn_lock_order_stock', 'fn_lock_order_accounts',
                               'fn_has_money_purchase', 'fn_assert_account_open',
                               'fn_unpaid_limits', 'fn_email_key', 'fn_find_account', 'fn_registration_emails_left', 'fn_recovery_emails_left', 'fn_assert_recent_login',
                               'fn_graces_left', 'fn_order_holds_stock', 'fn_cart_physical_units', 'fn_record_stock_count',
                               'fn_turn_was_served', 'fn_order_log_status', 'fn_order_release', 'fn_order_count_missed', 'fn_order_claim_rewards',
                               'fn_order_grant_play', 'fn_order_grant_coins', 'fn_order_deliver_digital', 'fn_order_track_pass',
                               'fn_receipt_order', 'fn_receipt_accepted', 'fn_step_up_active', 'fn_pin_locked', 'fn_assert_pin_unlocked', 'fn_is_owner_connection',
                               -- comprobaciones que solo llaman las funciones de la API
                               'fn_assert_can_play', 'fn_assert_step_up', 'fn_game_open_session',
                               -- azar y hashes: los usan las funciones; Java tiene los suyos
                               'fn_random_code', 'fn_random_token', 'fn_random_uniform', 'fn_sha256_hex',
                               'fn_game_advance'];
BEGIN
    FOR r IN SELECT p.oid::regprocedure AS fn, p.proname, p.prokind, p.prorettype = 'trigger'::regtype AS is_trigger, p.prosqlbody IS NOT NULL AS is_expression,
                    p.proname ~ '^(fn_auth_|fn_admin_|fn_session_|fn_purge_|sp_)' OR p.proname IN ('fn_receipts_to_purge', 'fn_mark_receipts_purged')
                    OR p.prosrc LIKE '%fn_assert_actor_role(''ADMIN'')%' AS is_admin
               FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
              WHERE n.nspname = 'public'
                AND NOT EXISTS (SELECT 1 FROM pg_depend d WHERE d.objid = p.oid AND d.deptype IN ('e', 'i')) LOOP
        IF NOT r.is_expression THEN
            EXECUTE format('ALTER %s %s SET search_path = public, extensions, pg_temp',
                           CASE r.prokind WHEN 'p' THEN 'PROCEDURE' ELSE 'FUNCTION' END, r.fn);
        END IF;
        EXECUTE format('REVOKE EXECUTE ON %s %s FROM PUBLIC',
                       CASE r.prokind WHEN 'p' THEN 'PROCEDURE' ELSE 'FUNCTION' END, r.fn);
        IF r.proname = ANY (v_internal) OR r.is_trigger THEN
            EXECUTE format('REVOKE EXECUTE ON FUNCTION %s FROM amaicoin_app, amaicoin_admin', r.fn);
        ELSE
            EXECUTE format('REVOKE EXECUTE ON %s %s FROM amaicoin_app, amaicoin_admin',
                           CASE r.prokind WHEN 'p' THEN 'PROCEDURE' ELSE 'FUNCTION' END, r.fn);
            EXECUTE format('GRANT EXECUTE ON %s %s TO %I',
                           CASE r.prokind WHEN 'p' THEN 'PROCEDURE' ELSE 'FUNCTION' END, r.fn,
                           CASE WHEN r.is_admin THEN 'amaicoin_admin' ELSE 'amaicoin_app' END);
        END IF;
    END LOOP;
END $$;
ALTER DEFAULT PRIVILEGES REVOKE EXECUTE ON ROUTINES FROM PUBLIC;   -- sin IN SCHEMA: así sí alcanza a las futuras

-- 19.5 API REST de Supabase: sin acceso para anon, authenticated ni service_role --
-- service_role es la clave de servicio de Supabase. El backend no la usa y se salta RLS, así
-- que tampoco lee, escribe ni ejecuta nada: si se filtrara, no sirve en este esquema.
DO $$
DECLARE r record; v_role text;
BEGIN
    FOREACH v_role IN ARRAY ARRAY['anon', 'authenticated', 'service_role'] LOOP
        CONTINUE WHEN NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = v_role);
        EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA public FROM %I', v_role);
        EXECUTE format('REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM %I', v_role);
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON TABLES FROM %I', v_role);
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON SEQUENCES FROM %I', v_role);
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON ROUTINES FROM %I', v_role);
        FOR r IN SELECT p.oid::regprocedure AS fn, p.prokind
                   FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
                  WHERE n.nspname = 'public'
                    AND NOT EXISTS (SELECT 1 FROM pg_depend d WHERE d.objid = p.oid AND d.deptype IN ('e', 'i')) LOOP
            EXECUTE format('REVOKE ALL ON %s %s FROM %I',
                           CASE r.prokind WHEN 'p' THEN 'PROCEDURE' ELSE 'FUNCTION' END, r.fn, v_role);
        END LOOP;
    END LOOP;
END $$;

-- 19.6 Solo el propietario crea objetos en el esquema public -------------------
DO $$
BEGIN
    REVOKE CREATE ON SCHEMA public FROM PUBLIC;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE CREATE ON SCHEMA public FROM anon, authenticated, service_role;
    END IF;
EXCEPTION WHEN insufficient_privilege THEN
    RAISE NOTICE 'No se pudo revocar CREATE en public: ejecútalo con el propietario del esquema';
END $$;

-- 19.7 TRUNCATE bloqueado en tablas históricas, contables y de seguridad --------
-- Los triggers de fila no se disparan con TRUNCATE; estos sí.
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['users', 'user_game_stats', 'cart_inventory', 'physical_codes', 'user_avatar_items', 'avatar_votes',
                             'orders', 'order_items', 'cash_sessions', 'direct_sales', 'stock_counts', 'order_status_history', 'receipt_claims', 'inventory_movements',
                             'wallet_ledger', 'roulette_spins', 'user_rewards', 'code_redemptions',
                             'ranking_closures', 'ranking_results',
                             'coin_ledger', 'coin_balances', 'games', 'game_levels', 'user_game_progress', 'game_sessions', 'app_settings',
                             'legal_documents', 'user_consents', 'pass_seasons', 'pass_levels', 'pass_missions', 'pass_rewards',
                             'user_pass_progress', 'user_pass_missions', 'user_pass_rewards', 'user_credentials',
                             'auth_tokens', 'user_sessions', 'login_attempts', 'audit_log'] LOOP
        EXECUTE format('DROP TRIGGER IF EXISTS trg_%s_no_truncate ON %I', t, t);
        EXECUTE format('CREATE TRIGGER trg_%s_no_truncate BEFORE TRUNCATE ON %I
                        FOR EACH STATEMENT EXECUTE FUNCTION fn_forbid_modification()', t, t);
    END LOOP;
END $$;

-- 19.8 Límites de tiempo de los usuarios del backend (RNF-REN-03) ----------------
-- Van en el usuario que se conecta: PostgreSQL no los hereda del rol de grupo.
DO $$
DECLARE v_user text;
BEGIN
    FOREACH v_user IN ARRAY ARRAY['amaicoin_backend', 'amaicoin_backend_admin'] LOOP
        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = v_user) THEN
            EXECUTE format('ALTER ROLE %I SET statement_timeout = %L', v_user, '5s');
            EXECUTE format('ALTER ROLE %I SET lock_timeout = %L', v_user, '2s');
            EXECUTE format('ALTER ROLE %I SET idle_in_transaction_session_timeout = %L', v_user, '30s');
            -- Consultas cortas y muchas: compilarlas (JIT) tarda más que ejecutarlas.
            EXECUTE format('ALTER ROLE %I SET jit = off', v_user);
        ELSE
            RAISE NOTICE 'Crea % (db/crear_roles.sql) y vuelve a aplicar la sección 19 para fijar sus límites de tiempo', v_user;
        END IF;
    END LOOP;
END $$;

-- ============================================================================
-- 20. DICCIONARIO EN EL CATÁLOGO (COMMENT ON)
-- ============================================================================
--  Cada tabla dice para qué sirve y por dónde se escribe. Así el diccionario de
--  datos del SAD y la guía de mapeo JPA se generan del propio catálogo y no se
--  desalinean del esquema. "API" = solo por funciones; "JPA" = la aplicación
--  puede escribir esas columnas con su entidad.
-- ============================================================================
COMMENT ON TABLE app_settings IS 'Parámetros del negocio con tipo, rango admitido y protección (sensible o bloqueado). Escritura: JPA solo la columna value (ADMIN); el propietario crea y bloquea. Su historial está en audit_log.';
COMMENT ON TABLE audit_log IS 'Bitácora de auditoría: cambios de datos administrativos (columnas antes/después, sin valores personales) y eventos de seguridad. Solo inserción; la escriben triggers y funciones.';
COMMENT ON TABLE auth_tokens IS 'Enlaces de un solo uso enviados por correo (verificar correo, desbloquear o restablecer la contraseña, definir un PIN nuevo). Guarda solo el SHA-256. El de verificar el correo define también la contraseña. API fn_auth_*; la aplicación no la lee.';
COMMENT ON TABLE avatar_slots IS 'Espacios del avatar (estilo Roblox) con capacidad y orden de capas. CHARACTER, el personaje, siempre está activo y admite uno. Escritura: JPA (ADMIN).';
COMMENT ON TABLE avatar_votes IS 'Votos del concurso mensual de avatares. Inmutable. Escritura: INSERT por JPA (el votante es el actor; un trigger valida cupo y elegibilidad).';
COMMENT ON TABLE cart_inventory IS 'Stock por carrito (caché de inventory_movements). Escritura: JPA solo min_stock (ADMIN, auditado); el stock cambia con fn_inventory_adjust y los pedidos.';
COMMENT ON TABLE cart_staff IS 'Vendedores asignados a cada carrito. Escritura: JPA (INSERT y DELETE, ADMIN), auditada.';
COMMENT ON TABLE ranking_results IS 'Podio de cada cierre de ranking (por compras, de avatares o de un juego) con su premio. La escribe sp_close_ranking.';
COMMENT ON TABLE roulette_spins IS 'Todos los giros de la ruleta (gratis y extra) con su resultado. Un índice único permite un giro gratis por usuario y día local. API fn_spin_roulette.';
COMMENT ON TABLE service_exceptions IS 'Días o turnos sin atención (feriados, suspensiones). Escritura: JPA (INSERT y DELETE, ADMIN), auditada. Al insertarla se anula el efectivo de ese turno sin penalizar y se amplía lo pagado (igual que al cambiar o desactivar una franja, un carrito o una escuela).';
COMMENT ON TABLE cash_sessions IS 'Caja de cada turno: apertura, ventas y conteo al cerrar. Cerrada es inmutable. API fn_open_cash_session y fn_close_cash_session.';
COMMENT ON TABLE stock_counts IS 'Conteo de los productos del carrito al cerrar cada caja: lo esperado, lo contado y la diferencia. Inmutable; solo lo lee el ADMIN. API fn_stock_to_count y fn_close_cash_session.';
COMMENT ON TABLE direct_sales IS 'Ventas en el carrito sin pedido, producto por producto: bajan el stock y cuadran la caja. API fn_register_direct_sale y fn_void_direct_sale.';
COMMENT ON TABLE carts IS 'Carritos de venta. Escritura: JPA (ADMIN).';
COMMENT ON TABLE code_redemptions IS 'Quién canjeó cada código físico (uno por usuario y código). API fn_redeem_code.';
COMMENT ON TABLE coin_balances IS 'Saldo de TiendaCoin: caché de coin_ledger. Solo lectura para la aplicación.';
COMMENT ON TABLE coin_ledger IS 'Libro de solo inserción de TiendaCoin, con 6 decimales, motivo, origen e idempotencia. Lo escriben solo funciones SECURITY DEFINER.';
COMMENT ON TABLE games IS 'Juegos de la PWA: corazones gratis de cada día, partidas por día y ranking semanal; las reglas de cada nivel están en game_levels. Nacen apagados. Escritura: JPA (ADMIN), auditada; no se borran.';
COMMENT ON TABLE game_levels IS 'Los tres niveles de cada juego (fácil, medio, difícil): duración, corazones de la ronda, puntaje, premio y ajustes de dificultad. Escritura: JPA (ADMIN), auditada; no se borran.';
COMMENT ON TABLE user_game_progress IS 'Avance de cada estudiante en cada juego: corazones extra (caché de wallet_ledger) y gratis usados hoy, nivel y victorias seguidas de la semana (vuelven a cero cada domingo) y mejores puntajes (caché de game_sessions). Solo lectura para la aplicación; la escriben las funciones de partida.';
COMMENT ON TABLE game_sessions IS 'Partidas de cada juego, con copia de las reglas al empezar, si ganó, puntaje, detalle y premio. API fn_game_start, fn_game_finish, fn_game_abandon y fn_admin_void_game_session.';
COMMENT ON TABLE inventory_movements IS 'Ledger del stock (reposición, reserva, liberación, venta directa, ajuste, merma). Solo inserción. API fn_inventory_adjust, fn_register_direct_sale y triggers de pedidos.';
COMMENT ON TABLE legal_documents IS 'Versiones publicadas de la declaración de edad, del reglamento de monedas y de la política de privacidad, con el SHA-256 de su texto. Inmutable. API fn_publish_legal_document.';
COMMENT ON TABLE locations IS 'Escuelas atendidas. Escritura: JPA (ADMIN).';
COMMENT ON TABLE login_attempts IS 'Intentos de inicio de sesión (Google, contraseña) con éxito o motivo de fallo; el correo como hash. Solo inserción; solo se borran al vencer su plazo (90 días). API fn_auth_*.';
COMMENT ON TABLE order_items IS 'Líneas del pedido con copias históricas (nombre, precio, puntos, cantidades, costo). API fn_create_order, fn_add_order_item y fn_remove_order_item.';
COMMENT ON TABLE order_status_history IS 'Bitácora de estados de cada pedido. Solo inserción; la escribe un trigger.';
COMMENT ON TABLE receipt_claims IS 'Reclamos de comprobantes DeUna rechazados: el cliente pide que se revise otra vez la captura que ya subió. Uno por pedido, con la respuesta del ADMIN. API fn_open_receipt_claim y fn_resolve_receipt_claim.';
COMMENT ON TABLE orders IS 'Pre-órdenes con método de pago, máquina de estados, auditoría y reembolso. Solo lectura para JPA: se crean y cambian con fn_create_order, fn_validate_deuna_payment, fn_dispatch_order, fn_cancel_order, fn_admin_extend_pickup, fn_register_refund y fn_mark_payment_missing.';
COMMENT ON TABLE pass_seasons IS 'Temporadas del Pase, una a la vez; sin fechas es un borrador. API fn_admin_create_pass_season y fn_admin_schedule_pass_season; sp_roll_pass_season programa la siguiente. JPA solo name, y borrar borradores (ADMIN).';
COMMENT ON TABLE pass_levels IS 'Los 10 niveles de cada temporada y cuántas misiones pide cada uno. Escritura: JPA (ADMIN), auditada; empezada la temporada, solo se hacen más fáciles.';
COMMENT ON TABLE pass_missions IS 'Misiones de cada nivel del Pase: jugar, ganar o comprar. Escritura: JPA (ADMIN), auditada; empezada la temporada, solo se hacen más fáciles.';
COMMENT ON TABLE pass_rewards IS 'Premio de cada nivel del Pase, uno gratuito y uno comprado: producto, TiendaCoin o ambos. Escritura: JPA (ADMIN), auditada; empezada la temporada, no cambia.';
COMMENT ON TABLE physical_codes IS 'Códigos impresos (O2O) que entregan bienes digitales o TiendaCoin. Solo los ve el ADMIN. API fn_generate_physical_codes; JPA solo is_active y expires_at.';
COMMENT ON TABLE products IS 'Catálogo: físicos, corazones, giros, personajes y prendas del avatar, cambio de personaje y el Pase. Escritura: JPA (ADMIN), auditada.';
COMMENT ON TABLE promotion_products IS 'Productos de cada promoción con precio en TiendaCoin y cupos. Escritura: JPA (ADMIN).';
COMMENT ON TABLE promotions IS 'Campañas con vigencia (p. ej. San Valentín), opcionalmente exclusivas del Pase. Escritura: JPA (ADMIN).';
COMMENT ON TABLE ranking_closures IS 'Un cierre por periodo, tipo de ranking y juego: hace los cierres idempotentes. La escribe sp_close_ranking.';
COMMENT ON TABLE roulette_prizes IS 'Premios de la ruleta con su peso (nunca TiendaCoin). Escritura: JPA (ADMIN), auditada.';
COMMENT ON TABLE schedules IS 'Franjas de atención por carrito, escuela y día ISO; sin solapamiento por carrito. Escritura: JPA (ADMIN).';
COMMENT ON TABLE user_avatar_equipped IS 'Ítems que el avatar lleva puestos por espacio. Lectura pública; escritura: JPA (INSERT y DELETE, solo el propio), salvo el personaje: fn_change_character.';
COMMENT ON TABLE user_avatar_items IS 'Armario: ítems de avatar de cada usuario con número de copia en ediciones limitadas. Inmutable; lo escriben solo funciones.';
COMMENT ON TABLE user_consents IS 'Aceptación de cada versión de los documentos publicados (evidencia del consentimiento). Inmutable. API fn_accept_legal_document (nadie acepta por otro).';
COMMENT ON TABLE user_credentials IS 'Hashes de contraseña y PIN (formato {id} de Spring Security), contadores de fallos, bloqueos (el de la contraseña vence solo y crece; el del PIN no) y confirmación reciente del PIN. Un ADMIN no tiene contraseña. Nadie la lee fuera de las funciones fn_auth_*.';
COMMENT ON TABLE user_game_stats IS 'Giros, cambios de personaje y racha de la ruleta (caché de wallet_ledger y de la ruleta) y personaje inicial. Solo lectura para la aplicación.';
COMMENT ON TABLE user_pass_progress IS 'Niveles completados por cada estudiante en cada temporada y si compró el Pase. Solo lectura para la aplicación; la escriben las partidas, las entregas y fn_admin_grant_pass.';
COMMENT ON TABLE user_pass_missions IS 'Avance de cada estudiante en cada misión del Pase. Solo lectura para la aplicación.';
COMMENT ON TABLE user_pass_rewards IS 'Premios del Pase ya entregados, una sola vez cada uno. Solo inserción; la escriben solo funciones.';
COMMENT ON TABLE user_rewards IS 'Premios físicos ganados, por retirar en un pedido, con máquina de estados. Lo escriben solo funciones y triggers; el ADMIN amplía su plazo con fn_admin_extend_reward.';
COMMENT ON TABLE user_sessions IS 'Sesiones con refresh token rotativo (solo su hash), familia para detectar reuso, revocación y dispositivo. Escritura: JPA por el canal de administración (alta, rotación y revocación); un trigger impide fabricarlas y recorta su vencimiento.';
COMMENT ON TABLE users IS 'Cuentas (estudiantes y personal): identidad, rol, bloqueo, autoexclusión y referidos. JPA solo full_name, display_name, cedula y gamification_paused_until; lo demás por funciones.';
COMMENT ON TABLE wallet_ledger IS 'Ledger de puntos, corazones extra de cada juego, giros y cambios de personaje (idempotente). Solo inserción; lo escriben solo funciones. Los puntos de la semana salen de aquí.';

COMMENT ON COLUMN users.role IS 'Rol. Solo cambia con fn_admin_set_user_role; el cambio cierra las sesiones.';
COMMENT ON COLUMN users.referral_code IS 'Código para invitar amigos (se genera al crear la cuenta).';
COMMENT ON COLUMN users.referred_by IS 'Quién lo invitó; se fija una vez con fn_set_referrer dentro de referral_window_days.';
COMMENT ON COLUMN users.gamification_paused_until IS 'Autoexclusión de ruleta y juegos: el estudiante solo la alarga; acortarla es del ADMIN.';
COMMENT ON COLUMN orders.pickup_code IS 'Código secreto de 6 caracteres para retirar sin el QR. Lo ve solo el cliente; no sale en el panel del vendedor.';
COMMENT ON COLUMN orders.pickup_until IS 'Hasta cuándo se guarda: fin del turno + tolerancia (efectivo), fin del siguiente turno (DeUna sin validar) o del último turno del siguiente día de clases (pagado). Lo calcula fn_pickup_until.';
COMMENT ON COLUMN orders.dispatch_cart_id IS 'Carrito que lo entregó; puede no ser el del pedido si ya estaba pagado.';
COMMENT ON COLUMN users.cash_suspended_until IS 'Sin pago en efectivo hasta esta fecha por no retirar pedidos (abandon_cash_threshold).';
COMMENT ON COLUMN orders.payment_missing_at IS 'El administrador comprobó que el dinero de un DeUna anulado sin validar nunca llegó: sale de devoluciones y su captura se borra al vencer su plazo. Si un reclamo lo encuentra después, deuna_reference lo devuelve a la lista.';
COMMENT ON COLUMN games.code IS 'Con este código la PWA reconoce el juego (p. ej. bloques). No cambia.';
COMMENT ON COLUMN games.daily_hearts IS 'Corazones gratis que cada estudiante vuelve a tener a medianoche en ese juego. 0 = solo juega con los extra.';
COMMENT ON COLUMN game_levels.round_hearts IS 'Corazones con los que se juega la ronda (o con los que queden, si son menos). Si no los pierde todos, la siguiente empieza con todos otra vez.';
COMMENT ON COLUMN game_levels.min_seconds IS 'Lo mínimo creíble para ganar. Si hay que aguantar toda la ronda, casi round_seconds: 2 segundos menos, por el reloj del teléfono.';
COMMENT ON COLUMN game_levels.goal_score IS 'Puntaje que hay que alcanzar para ganar (0 = basta con llegar al final).';
COMMENT ON COLUMN game_levels.max_score IS 'Puntaje más alto posible en una partida. Si se supera, la partida queda marcada, sin premio y fuera del ranking.';
COMMENT ON COLUMN game_levels.wins_to_level_up IS 'Victorias seguidas que abren el siguiente nivel; en el más alto, las que dan el premio extra.';
COMMENT ON COLUMN game_levels.bonus_product_id IS 'Premio extra al completar la racha, hasta bonus_max_per_week veces por semana: cualquier producto menos los giros, el Pase y sus premios.';
COMMENT ON COLUMN game_levels.difficulty IS 'Ajustes que lee la PWA (obstáculos por minuto, velocidad, parejas...). La base solo los guarda.';
COMMENT ON COLUMN game_sessions.round_hearts IS 'Corazones que puso en la ronda: los del nivel o los que le quedaban. free_hearts son los que salieron de los gratis del día; el resto, de los extra.';
COMMENT ON COLUMN game_sessions.hearts_left IS 'Corazones con los que terminó. Más de cero: los recupera todos. Cero, o una partida abandonada o vencida: los perdió todos.';
COMMENT ON COLUMN game_sessions.unlocked_level IS 'Nivel que abrió esta partida, si completó la racha.';
COMMENT ON COLUMN products.game_code IS 'Solo en DIGITAL_HEART: juego al que pertenecen los corazones. NULL = los da en cada juego encendido.';
COMMENT ON COLUMN wallet_ledger.game_code IS 'Juego de los corazones: obligatorio en HEARTS y solo en HEARTS.';
COMMENT ON COLUMN user_game_progress.hearts IS 'Corazones extra, comprados o ganados: no vencen y se gastan después de los gratis. Caché de wallet_ledger.';
COMMENT ON COLUMN user_game_progress.hearts_used IS 'Corazones gratis que gastó o tiene en juego el día hearts_day. Si no es hoy, ya no cuenta: los tiene todos.';
COMMENT ON COLUMN user_game_progress.week_start IS 'Domingo en que empezó la semana a la que pertenecen el nivel, la racha y week_score. Si no es la semana en curso, ya no valen: nivel fácil y racha en cero.';
COMMENT ON COLUMN pass_levels.missions_required IS 'Misiones que hay que cumplir de las que tiene el nivel. Las de un juego apagado o un producto retirado no se exigen.';
COMMENT ON COLUMN pass_missions.min_order_usd IS 'Compra mínima en productos del carrito, pagada con dinero y ya entregada (solo BUY_ORDERS).';
COMMENT ON COLUMN user_pass_progress.level IS 'Niveles completados (0 a 10): el que está jugando es el siguiente.';
COMMENT ON COLUMN user_pass_rewards.duplicate_tc IS 'Ya tenía la prenda de ese nivel: recibió este TiendaCoin en su lugar (pass_duplicate_tc).';
COMMENT ON COLUMN orders.receipt_is_fake IS 'El ADMIN comprobó que el comprobante no correspondía a un pago: cuenta para suspender la transferencia. Se quita sola si el dinero se devuelve o si un reclamo se resuelve a favor del cliente.';
COMMENT ON COLUMN users.deuna_suspended_until IS 'Sin pago por transferencia hasta esta fecha por enviar comprobantes falsos (deuna_fake_threshold). La levanta fn_unblock_user y, sola, la devolución o el reclamo que deja menos falsos que el límite.';
COMMENT ON COLUMN user_game_stats.character_credits IS 'Cambios de personaje comprados y sin usar: caché de wallet_ledger (CHARACTER_CHANGES).';
COMMENT ON COLUMN games.max_sessions_per_day IS 'Partidas de este juego por estudiante y día. NULL: solo rige game_max_sessions_per_day, que suma todos los juegos.';
COMMENT ON COLUMN games.ranking_top_n IS 'Puestos del podio semanal del juego (0 = sin ranking). Sin premio configurado, el podio es honorífico.';
COMMENT ON COLUMN game_sessions.details IS 'Datos propios del juego (nivel, líneas, pares, movimientos) en un objeto de hasta 2.000 bytes, sin datos personales.';
COMMENT ON COLUMN game_sessions.voided_at IS 'Un ADMIN la sacó del ranking con una nota (fn_admin_void_game_session).';
COMMENT ON COLUMN app_settings.min_value IS 'Mínimo admitido (con max_value). Obligatorio en INT y NUMERIC; solo lo cambia el propietario.';
COMMENT ON COLUMN orders.request_key IS 'Clave de idempotencia de la PWA: reintentar con la misma clave devuelve el mismo pedido (también a un invitado).';
COMMENT ON COLUMN orders.member_at_order IS 'El cliente tenía el Pase al pedir: fija los beneficios aunque el Pase venza antes del despacho.';
COMMENT ON COLUMN orders.status IS 'Máquina de estados: PENDING_VERIFICATION, PENDING_CASH, VERIFIED, DELIVERED, CANCELLED, ABANDONED (los tres últimos son finales).';
COMMENT ON COLUMN order_items.line_total IS 'Columna generada (quantity × unit_price). En JPA: insertable = false, updatable = false.';
COMMENT ON COLUMN products.coin_price IS 'Precio en TiendaCoin de un producto especial; el precio en dólares se calcula como equivalencia.';
COMMENT ON COLUMN orders.total_coins IS 'TiendaCoin que cuesta el pedido (solo payment_method = STORE_COIN); total_amount es su equivalencia en dólares.';
COMMENT ON COLUMN order_items.unit_coins IS 'Precio de la unidad en TiendaCoin al pedir (solo payment_method = STORE_COIN).';
COMMENT ON COLUMN user_credentials.step_up_until IS 'Hasta cuándo vale la última confirmación del PIN (wallet_step_up_minutes).';
COMMENT ON COLUMN user_sessions.family_id IS 'Agrupa las rotaciones de un inicio de sesión; reusar un token rotado hace más de session_rotation_grace_seconds revoca la familia.';
COMMENT ON COLUMN user_sessions.family_started_at IS 'Cuándo ingresó. La familia no pasa de session_absolute_days desde aquí, por más que se renueve.';
COMMENT ON COLUMN user_credentials.password_locked_until IS 'Hasta cuándo dura el bloqueo de la contraseña. Se levanta solo, con el enlace del correo o por un ADMIN.';
COMMENT ON COLUMN user_credentials.password_lock_level IS 'Bloqueos seguidos en 24 horas: cada uno dura el doble, hasta login_lockout_max_minutes. Vuelve a 0 al entrar bien o al cambiar la contraseña.';
COMMENT ON COLUMN user_game_stats.base_character_id IS 'Personaje inicial que tiene ahora (perro, gato…): le tocó al azar al registrarse o lo eligió después. Volver a él desde uno comprado no cuesta.';
COMMENT ON COLUMN user_game_stats.character_changes IS 'Cambios entre personajes iniciales ya hechos: los primeros character_free_changes son gratis.';
COMMENT ON COLUMN products.members_only IS 'Solo lo compran quienes tienen el Pase AmaiCoin vigente al pedir.';

COMMENT ON VIEW vw_admin_stock_counts IS 'ADMIN: lo contado en cada cierre de caja frente a lo que debía haber, con quién contó y cuánto dinero representa la diferencia.';
COMMENT ON VIEW vw_cash_sessions IS 'Vendedor (sus carritos) y ADMIN: cajas por turno con lo esperado, lo contado y la diferencia.';
COMMENT ON VIEW vw_admin_unclaimed_orders IS 'ADMIN: pedidos pagados por DeUna que nadie retiró dentro del plazo; el producto sigue guardado.';
COMMENT ON VIEW vw_reward_history IS 'Estudiante (los suyos) y ADMIN: todos los premios recibidos, leídos de los libros. Filtra por user_id: así usa sus índices.';
COMMENT ON VIEW vw_admin_coin_liability IS 'ADMIN: TiendaCoin por gastar y su equivalencia en dólares.';
COMMENT ON VIEW vw_admin_orders_audit IS 'ADMIN: auditoría completa de pedidos con quién validó, despachó, anuló o reembolsó.';
COMMENT ON VIEW vw_admin_receipt_claims IS 'Panel de reclamos del ADMIN: comprobantes rechazados que el cliente pide revisar otra vez, con la captura ya subida, lo que explica, quién lo rechazó y cuántos falsos sostienen su suspensión. Primero los abiertos. Se responde con fn_resolve_receipt_claim.';
COMMENT ON VIEW vw_user_rejected_receipts IS 'Comprobantes rechazados del estudiante: hasta cuándo puede reclamar cada uno, en qué va su reclamo, la respuesta y si ya le devolvieron el dinero.';
COMMENT ON VIEW vw_admin_pending_refunds IS 'ADMIN: dinero DeUna que llegó o pudo llegar y no terminó en entrega.';
COMMENT ON VIEW vw_admin_pending_verifications IS 'ADMIN: comprobantes DeUna por validar, los más antiguos primero.';
COMMENT ON VIEW vw_admin_real_revenue IS 'ADMIN: ventas entregadas por día, carrito y método; real_revenue = dinero cobrado.';
COMMENT ON VIEW vw_admin_security_overview IS 'ADMIN: cuentas con contraseña o PIN bloqueados y eventos de seguridad de 30 días (filtra por fn_app_is_admin).';
COMMENT ON VIEW vw_inventory_status IS 'Personal: stock por carrito con alerta de reposición.';
COMMENT ON VIEW vw_ledger_mismatches IS 'Monitoreo: saldos que no coinciden con su ledger (debe estar vacía).';
COMMENT ON VIEW vw_game_leaderboard IS 'Público: los 100 primeros del ranking semanal en vivo de cada juego encendido, con alias.';
COMMENT ON VIEW vw_monthly_avatar_leaderboard IS 'Público: concurso de avatares del mes en vivo.';
COMMENT ON VIEW vw_public_profiles IS 'Público: alias o "Nombre I." y avatar de los estudiantes activos y no bloqueados (sin correo, cédula ni saldos).';
COMMENT ON VIEW vw_roulette_odds IS 'Público: probabilidad vigente de cada premio de la ruleta.';
COMMENT ON VIEW vw_user_coin_history IS 'Estudiante: su historial de monedas, fragmento por fragmento. Filtra por user_id: así usa su índice.';
COMMENT ON VIEW vw_user_game_profile IS 'Estudiante: su perfil (giros, racha, puntos, saldo, Pase, faltas y suspensiones, cambios de personaje, código de invitación). Sus corazones y niveles, en fn_get_games; su Pase, en fn_get_pass.';
COMMENT ON VIEW vw_user_wallet IS 'Estudiante: su saldo de TiendaCoin, tope diario de los juegos, vencimiento, Pase, estado del PIN y reglamento.';
COMMENT ON VIEW vw_vendor_active_orders IS 'Vendedor: lo que hoy se retira en sus carritos y lo pagado de otros turnos de la escuela, con la cédula enmascarada.';
COMMENT ON VIEW vw_weekly_leaderboard IS 'Público: ranking semanal en vivo con alias y avatar.';
