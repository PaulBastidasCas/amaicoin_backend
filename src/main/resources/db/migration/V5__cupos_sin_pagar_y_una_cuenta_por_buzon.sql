-- Una sola cuenta vaciaba un producto sin pagar, un mismo buzón servía para crear cuentas sin límite, una cuenta sin
-- confirmar mostraba su nombre a todos y el registro por correo no tenía un tope diario. Además, el PIN se saltaba
-- partiendo un pago en varios, y la cuenta que recibe los pagos se cambiaba con un panel que quedó abierto.
-- Las funciones de V1 que se repiten aquí son las mismas; el comentario de cada una dice qué cambia.

INSERT INTO app_settings (key, value, value_type, min_value, max_value, is_sensitive, description) VALUES
    ('new_account_max_units',       '10',   'INT',  1,    1500,   TRUE, 'Unidades que puede apartar sin pago validado, sumando sus pedidos abiertos, quien aún no ha retirado ninguna compra'),
    ('unproven_stock_pct',          '60',   'INT',  1,    100,    TRUE, '% del stock de cada producto de un carrito que pueden apartar sin pago validado, entre todos, los invitados y las cuentas que aún no han retirado ninguna compra'),
    ('one_account_per_mailbox',     'true', 'BOOL', NULL, NULL,   TRUE, 'Si ana+1@gmail.com y a.na@gmail.com cuentan como ana@gmail.com, porque llegan al mismo buzón. Apagado, cada variante puede tener su cuenta'),
    ('unverified_account_days',     '7',    'INT',  1,    365,    TRUE, 'Días tras los que se borran los datos de una cuenta de estudiante que nunca confirmó su correo'),
    ('registration_emails_per_day', '250',  'INT',  1,    100000, TRUE, 'Correos de confirmación que se envían en 24 horas. Déjalo por debajo del límite de tu plan de Brevo: lo que sobra es para contraseñas, desbloqueos y PIN');

UPDATE app_settings SET description = 'Unidades que puede apartar un estudiante sin pago validado, sumando sus pedidos abiertos. También es el máximo de un pedido'
 WHERE key = 'student_max_units';
UPDATE app_settings SET description = 'TiendaCoin que se puede gastar en 24 horas sin confirmar el PIN, en un pago o en varios'
 WHERE key = 'wallet_pin_threshold_tc';
UPDATE app_settings SET description = 'Minutos desde un ingreso correcto para crear el primer PIN, unir una cuenta de Google o cambiar la cuenta DeUna que recibe los pagos'
 WHERE key = 'recent_login_minutes';

-- ============================================================================
-- 1. STOCK APARTADO SIN PAGAR (RF-PED-01, RF-PED-02.7)
-- ============================================================================
-- Un pedido en efectivo o con la captura sin validar aparta stock sin que haya llegado dinero. Hay dos límites:
--   · Por cuenta: student_max_units en total, sumando todos sus pedidos abiertos; antes era en cada uno. Quien todavía
--     no ha retirado ninguna compra, new_account_max_units.
--   · Entre todos los que no han retirado ninguna compra, invitados incluidos: unproven_stock_pct de cada producto del
--     carrito. Dentro de eso, los invitados conservan su propio tope, guest_stock_pct.
-- Lo pagado con TiendaCoin, lo ya validado y los premios no cuentan.
CREATE INDEX idx_orders_unpaid_by_cart ON orders (cart_id) WHERE status IN ('PENDING_VERIFICATION', 'PENDING_CASH');
CREATE INDEX idx_orders_user_paid ON orders (user_id) WHERE status = 'DELIVERED' AND payment_method IN ('CASH', 'DEUNA') AND total_amount > 0;

-- Cuánto puede apartar todavía esa persona de cada producto de un carrito. Un límite vacío no se le aplica. Es la única
-- definición: la usan el catálogo, para avisar antes de que alguien transfiera, y el trigger de abajo. INTERNA.
CREATE FUNCTION fn_unpaid_limits(p_user_id uuid, p_cart_id uuid, p_product_id uuid DEFAULT NULL)
RETURNS TABLE (product_id uuid, stock int, account_max int, account_left int, shared_left int, guest_left int)
LANGUAGE plpgsql STABLE AS $$
#variable_conflict use_column
DECLARE
    v_new  boolean := p_user_id IS NULL OR NOT fn_has_money_purchase(p_user_id);
    v_max  int;
    v_mine int := 0;
BEGIN
    IF p_user_id IS NULL THEN
        v_max := fn_setting_int('guest_max_units');
    ELSE
        v_max := fn_setting_int('student_max_units');
        IF v_new THEN
            v_max := LEAST(v_max, fn_setting_int('new_account_max_units'));
        END IF;
        SELECT COALESCE(SUM(oi.quantity), 0) INTO v_mine
          FROM orders o JOIN order_items oi ON oi.order_id = o.id JOIN products p ON p.id = oi.product_id
         WHERE o.user_id = p_user_id AND o.status IN ('PENDING_VERIFICATION', 'PENDING_CASH')
           AND (o.pickup_until IS NULL OR o.pickup_until > now())
           AND p.type = 'PHYSICAL' AND NOT oi.is_free_reward;
    END IF;
    RETURN QUERY
    SELECT ci.product_id, ci.stock, v_max, GREATEST(v_max - v_mine, 0),
           CASE WHEN v_new THEN
                GREATEST(ceil((ci.stock + COALESCE(h.units, 0)) * fn_setting_int('unproven_stock_pct') / 100.0)::int - COALESCE(h.units, 0), 0) END,
           CASE WHEN p_user_id IS NULL THEN
                GREATEST(ceil((ci.stock + COALESCE(h.units, 0)) * fn_setting_int('guest_stock_pct') / 100.0)::int - COALESCE(h.guest_units, 0), 0) END
      FROM cart_inventory ci
      LEFT JOIN (SELECT oi.product_id, SUM(oi.quantity)::int AS units,
                        COALESCE(SUM(oi.quantity) FILTER (WHERE o.user_id IS NULL), 0)::int AS guest_units
                   FROM orders o JOIN order_items oi ON oi.order_id = o.id
                  WHERE v_new AND o.cart_id = p_cart_id AND o.status IN ('PENDING_VERIFICATION', 'PENDING_CASH')
                    AND NOT oi.is_free_reward AND (p_product_id IS NULL OR oi.product_id = p_product_id)
                    -- la condición de fn_has_money_purchase, para todos los pedidos de una vez
                    AND NOT EXISTS (SELECT 1 FROM orders y WHERE y.user_id = o.user_id AND y.status = 'DELIVERED'
                                       AND y.payment_method IN ('CASH', 'DEUNA') AND y.total_amount > 0)
                  GROUP BY oi.product_id) h ON h.product_id = ci.product_id
     WHERE ci.cart_id = p_cart_id AND (p_product_id IS NULL OR ci.product_id = p_product_id);
END $$;

-- Lo mismo para quien consulta el catálogo, en un solo número por producto.
CREATE FUNCTION fn_reservable_units(p_cart_id uuid) RETURNS TABLE (product_id uuid, units int)
LANGUAGE sql STABLE SECURITY DEFINER AS $$
  SELECT l.product_id, LEAST(l.stock, l.account_left, l.shared_left, l.guest_left)
    FROM fn_unpaid_limits(fn_app_user_id(), p_cart_id) l
$$;

-- Reemplaza al que solo miraba a los invitados. Va antes que trg_order_items_before_insert, que descuenta el stock. Bloquea
-- la cuenta y después la fila del inventario, el mismo orden de todo el esquema: dos pedidos a la vez no pasan juntos el tope.
DROP TRIGGER trg_05_order_items_guest_guard ON order_items;
DROP FUNCTION fn_order_items_guest_guard();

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
    SELECT x.user_id, x.cart_id INTO o FROM orders x
     WHERE x.id = NEW.order_id AND x.status IN ('PENDING_VERIFICATION', 'PENDING_CASH') AND x.cart_id IS NOT NULL;
    IF NOT FOUND THEN
        RETURN NEW;                                      -- ya está pagado, o le falta el horario y lo dice el siguiente
    END IF;
    SELECT name INTO v_name FROM products WHERE id = NEW.product_id AND type = 'PHYSICAL';
    IF NOT FOUND THEN
        RETURN NEW;
    END IF;
    PERFORM 1 FROM user_game_stats WHERE user_id = o.user_id FOR UPDATE;
    PERFORM 1 FROM cart_inventory WHERE cart_id = o.cart_id AND product_id = NEW.product_id FOR UPDATE;
    SELECT * INTO l FROM fn_unpaid_limits(o.user_id, o.cart_id, NEW.product_id);
    IF NOT FOUND OR l.stock < NEW.quantity THEN
        RETURN NEW;                                      -- no hay tantos: AP008, como a cualquiera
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

CREATE TRIGGER trg_05_order_items_unpaid_guard
    BEFORE INSERT ON order_items
    FOR EACH ROW EXECUTE FUNCTION fn_order_items_unpaid_guard();

-- El catálogo dice además cuántas puede apartar quien lo mira (reservable_units). Sin eso, alguien transferiría y después
-- recibiría AP013. available_stock sigue siendo lo que queda en el carrito.
DROP FUNCTION fn_get_active_catalog(uuid, timestamptz);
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

-- ============================================================================
-- 2. UNA CUENTA POR BUZÓN (RF-AUT-01, RF-AUT-03)
-- ============================================================================
-- El buzón al que llega un correo: sin lo que sigue a un «+» y, en Gmail, sin puntos.
CREATE FUNCTION fn_email_key(p_email text) RETURNS text
LANGUAGE sql IMMUTABLE PARALLEL SAFE
RETURN (SELECT CASE WHEN d IN ('gmail.com', 'googlemail.com') THEN replace(l, '.', '') || '@gmail.com' ELSE l || '@' || d END
          FROM (SELECT COALESCE(NULLIF(split_part(split_part(e, '@', 1), '+', 1), ''), split_part(e, '@', 1)) AS l, split_part(e, '@', 2) AS d
                  FROM (SELECT lower(trim(p_email)) AS e) x) y);

ALTER TABLE users ADD COLUMN email_key VARCHAR(255);
CREATE UNIQUE INDEX uq_users_email_key ON users (email_key);
CREATE INDEX idx_users_unverified ON users (created_at) WHERE email_verified_at IS NULL AND anonymized_at IS NULL;
COMMENT ON COLUMN users.email_key IS 'Buzón al que llega el correo, para no crear dos cuentas con el mismo. Vacío si la cuenta se eliminó o si la regla estaba apagada';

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

-- La bitácora no guarda el correo, así que tampoco esta copia. Es la de V1; cambia solo la lista de lo que se omite.
CREATE OR REPLACE FUNCTION fn_audit_row() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    v_old  jsonb := CASE WHEN TG_OP <> 'INSERT' THEN to_jsonb(OLD) END;
    v_new  jsonb := CASE WHEN TG_OP <> 'DELETE' THEN to_jsonb(NEW) END;
    v_skip text[] := ARRAY['updated_at', 'updated_by', 'version', 'password_hash', 'pin_hash', 'token_hash', 'refresh_hash',
                           'step_up_until', 'last_login_at', 'redemptions_count', 'stock', 'email_key'];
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

-- Las cuentas que ya comparten un buzón siguen todas; la regla queda en la más antigua.
UPDATE users u SET email_key = fn_email_key(u.email)
  FROM (SELECT DISTINCT ON (fn_email_key(email)) id FROM users WHERE anonymized_at IS NULL ORDER BY fn_email_key(email), created_at, id) p
 WHERE p.id = u.id;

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

-- Cuántos correos de confirmación se pueden enviar todavía hoy: el plan del proveedor es uno solo para todos los correos, y
-- quien lo agota registrando correos ajenos dejaría a los demás sin recuperar su contraseña o su PIN. INTERNA.
CREATE INDEX idx_auth_tokens_verify_created ON auth_tokens (created_at) WHERE purpose = 'EMAIL_VERIFY';
CREATE FUNCTION fn_registration_emails_left() RETURNS int
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
BEGIN
    RETURN fn_setting_int('registration_emails_per_day')
         - (SELECT count(*)::int FROM auth_tokens WHERE purpose = 'EMAIL_VERIFY' AND created_at > now() - interval '24 hours');
END $$;

-- Las seis que buscan una cuenta por su correo ahora usan fn_find_account.
-- Al unir Google, la cuenta se queda con el correo que Google confirmó.
CREATE OR REPLACE FUNCTION fn_auth_google_login(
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

CREATE OR REPLACE FUNCTION fn_auth_link_google(p_user_id uuid, p_google_sub text, p_email text, p_email_verified boolean) RETURNS void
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

-- Una cuenta sin confirmar se queda con el último correo y el último nombre que se escribieron: el enlace va a ese correo.
CREATE OR REPLACE FUNCTION fn_auth_register_local(p_email text, p_full_name text, p_ip inet DEFAULT NULL)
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

CREATE OR REPLACE FUNCTION fn_auth_password_login_material(p_email text)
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

CREATE OR REPLACE FUNCTION fn_auth_register_login_failure(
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

CREATE OR REPLACE FUNCTION fn_auth_request_link(p_email text, p_purpose auth_token_purpose_enum, p_ip inet DEFAULT NULL)
RETURNS TABLE (user_id uuid, token text)
LANGUAGE plpgsql SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE u users%ROWTYPE; c user_credentials%ROWTYPE;
BEGIN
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
               WHEN 'PIN_RESET'      THEN c.pin_hash IS NOT NULL END) THEN
        RETURN QUERY SELECT NULL::uuid, NULL::text; RETURN;
    END IF;
    RETURN QUERY SELECT u.id, fn_auth_issue_token(u.id, p_purpose, p_ip);
END $$;

-- ============================================================================
-- 3. NOMBRES A LA VISTA DE TODOS (RF-AUT-01.10, RF-AVA)
-- ============================================================================
-- Registrarse no exige abrir el correo, así que cualquiera ponía un nombre en el concurso. Sale quien confirmó su correo.
CREATE OR REPLACE VIEW vw_public_profiles AS
SELECT u.id AS user_id, fn_public_name(u.full_name, u.display_name) AS public_name, gs.best_streak
  FROM users u
  JOIN user_game_stats gs ON gs.user_id = u.id
 WHERE u.role = 'STUDENT' AND u.is_active AND NOT u.is_blocked AND u.anonymized_at IS NULL AND u.email_verified_at IS NOT NULL;

-- Solo se vota por quien sale en esa lista.
CREATE OR REPLACE FUNCTION fn_avatar_votes_before_insert() RETURNS trigger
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

-- Además, borra los datos de las cuentas que nunca confirmaron su correo. El correo queda libre para registrarse otra vez.
CREATE OR REPLACE PROCEDURE sp_purge_security_data()
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE v_days int := fn_setting_int('login_attempts_retention_days'); v_user uuid;
BEGIN
    DELETE FROM user_sessions s
     WHERE LEAST(COALESCE(s.revoked_at, 'infinity'), COALESCE(s.rotated_at, 'infinity'), s.expires_at)
           < now() - interval '30 days';
    DELETE FROM login_attempts a
     WHERE a.created_at < now() - make_interval(days => v_days)
       AND NOT EXISTS (SELECT 1 FROM user_sessions s WHERE s.login_attempt_id = a.id);
    DELETE FROM auth_tokens WHERE COALESCE(used_at, revoked_at, expires_at) < now() - interval '7 days';
    -- Nadie entró nunca a estas cuentas, así que no tienen pedidos ni saldo. De a 500: el resto, en la siguiente vuelta.
    FOR v_user IN SELECT u.id FROM users u
                   WHERE u.role = 'STUDENT' AND u.email_verified_at IS NULL AND u.anonymized_at IS NULL
                     AND u.google_sub IS NULL AND u.last_login_at IS NULL
                     AND u.created_at < now() - make_interval(days => fn_setting_int('unverified_account_days'))
                     AND NOT EXISTS (SELECT 1 FROM auth_tokens t WHERE t.user_id = u.id AND t.used_at IS NULL AND t.revoked_at IS NULL
                                        AND t.expires_at > now())
                     AND NOT EXISTS (SELECT 1 FROM orders o WHERE o.user_id = u.id)
                     AND NOT EXISTS (SELECT 1 FROM coin_balances b WHERE b.user_id = u.id AND b.balance > 0)
                   ORDER BY u.created_at LIMIT 500 FOR UPDATE SKIP LOCKED LOOP
        UPDATE users SET full_name = 'Usuario eliminado', display_name = NULL, email = 'anon+' || id || '@invalid.local',
                         cedula = NULL, is_active = FALSE, anonymized_at = now()
         WHERE id = v_user;
        UPDATE auth_tokens SET created_ip = NULL WHERE user_id = v_user;
        DELETE FROM user_avatar_equipped WHERE user_id = v_user;
        PERFORM fn_audit_security('UNVERIFIED_ACCOUNT_PURGED', v_user);
    END LOOP;
END $$;

-- ============================================================================
-- 4. PIN DE LA BILLETERA (RF-MON-08.2)
-- ============================================================================
-- El tope era por pago: tres de 4 TC no pedían nada. Ahora cuenta lo gastado en 24 horas, desde que venció la última
-- confirmación del PIN. Un pedido anulado no cuenta, porque sus monedas volvieron.
CREATE FUNCTION fn_coin_ledger_pin_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE v_until timestamptz; v_spent numeric;
BEGIN
    SELECT step_up_until INTO v_until FROM user_credentials WHERE user_id = NEW.user_id;
    IF v_until > now() THEN
        RETURN NEW;                                      -- acaba de confirmarlo
    END IF;
    SELECT COALESCE(-SUM(l.amount), 0) INTO v_spent FROM coin_ledger l
     WHERE l.user_id = NEW.user_id AND l.reason IN ('ORDER_PAYMENT', 'CHARACTER_CHANGE')
       AND l.created_at > GREATEST(now() - interval '24 hours', COALESCE(v_until, '-infinity'))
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

-- ============================================================================
-- 5. LA CUENTA QUE RECIBE LOS PAGOS (RF-PAG-01.13)
-- ============================================================================
-- Cambiar el celular o el QR de DeUna desvía el dinero de todos. Exige haber ingresado hace poco: un panel que quedó
-- abierto no basta. Va después de trg_05, que revisa el formato.
CREATE FUNCTION fn_payment_settings_recent_login() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    IF fn_app_user_id() IS NOT NULL AND NOT fn_auth_recent_login(fn_app_user_id()) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP018', MESSAGE = 'Entra otra vez con Google para cambiar la cuenta que recibe los pagos';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_06_payment_settings_recent_login
    BEFORE UPDATE ON app_settings
    FOR EACH ROW WHEN (NEW.key IN ('deuna_account_name', 'deuna_phone', 'deuna_qr_url') AND NEW.value IS DISTINCT FROM OLD.value)
    EXECUTE FUNCTION fn_payment_settings_recent_login();

-- A quién avisar de ese cambio: a todos los administradores activos, también al que lo hizo.
CREATE FUNCTION fn_admin_alert_recipients() RETURNS TABLE (email varchar, full_name varchar, is_actor boolean)
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
#variable_conflict use_column
BEGIN
    PERFORM fn_assert_actor_role('ADMIN');
    RETURN QUERY SELECT u.email, u.full_name, u.id = fn_app_user_id() FROM users u WHERE u.role = 'ADMIN' AND u.is_active ORDER BY u.created_at;
END $$;
