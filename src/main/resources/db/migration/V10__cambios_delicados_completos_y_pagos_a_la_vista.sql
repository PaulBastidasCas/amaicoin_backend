-- Cierra lo que la V9 dejó a medias. No agrega reglas: hace que las que ya hay se cumplan también donde se escapaban.
--   1. El ingreso reciente y el PIN protegían la cuenta DeUna, el personal y el ajuste de monedas. Con un panel que quedó
--      abierto todavía se podían crear códigos con TiendaCoin, apagar el PIN de los pagos y eliminar la cuenta de cualquiera.
--   2. Confirmar el PIN en un teléfono ponía en cero, en los demás, lo gastado sin confirmarlo.
--   3. Una captura cuyo número ya estaba validado en otro pedido se rechazaba sin guardar nada: si el dinero llegó de verdad,
--      nadie se enteraba.
-- Las funciones y las vistas de V1 y V9 que se repiten aquí son las mismas; el comentario de cada una dice qué cambia.
-- Sirve también para el código anterior: lo nuevo que devuelve va al final.

-- ============================================================================
-- 1. LOS CAMBIOS DELICADOS, TODOS (RF-AUT-02.13, RF-AUT-05.8, RF-PAG-01.13)
-- ============================================================================
-- Un código con TiendaCoin es dinero: vale lo mismo que ajustar monedas, que ya lo pedía. Los de productos digitales no cambian.
CREATE OR REPLACE FUNCTION fn_generate_physical_codes(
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

-- No se puede deshacer, y deja en cero el saldo de esa persona.
CREATE OR REPLACE FUNCTION fn_anonymize_user(p_user_id uuid, p_balance_note text DEFAULT NULL) RETURNS void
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

-- Los parámetros de dinero o de seguridad: los que ya estaban marcados con is_sensitive, entre ellos los tres de la cuenta DeUna,
-- que eran los únicos que lo pedían. Va después de trg_10, que revisa quién es, el rango y si el parámetro está bloqueado.
DROP TRIGGER trg_06_payment_settings_recent_login ON app_settings;
DROP FUNCTION fn_payment_settings_recent_login();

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

UPDATE app_settings SET description = 'Minutos desde el ingreso en esta misma sesión para crear el primer PIN o unir una cuenta de Google y, junto con el PIN del administrador, para los cambios delicados: parámetros marcados como sensibles, personal, monedas y eliminar una cuenta'
 WHERE key = 'recent_login_minutes';

-- ============================================================================
-- 2. EL PIN DE UN TELÉFONO NO ABRE LOS DEMÁS (RF-AUT-05.7)
-- ============================================================================
-- La suma de lo gastado vuelve a empezar cuando termina una confirmación. Mientras la de otra sesión sigue vigente todavía no
-- empieza: en esta cuentan las 24 horas completas. Antes empezaba en ese instante, así que cada pago se medía solo.
CREATE OR REPLACE FUNCTION fn_coin_ledger_pin_guard() RETURNS trigger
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

-- ============================================================================
-- 3. NINGÚN PAGO SIN RASTRO (RF-PAG-01.16, RF-PAG-01.19)
-- ============================================================================
-- Un número ya validado en otro pedido no rechaza la captura: se guarda y se señala, igual que uno repetido. Puede que el
-- equivocado sea el otro pedido, y solo el ADMIN lo ve en su cuenta. Validar dos con el mismo número sigue siendo imposible
-- (uq_orders_deuna_reference, RN-11).
CREATE OR REPLACE FUNCTION fn_submit_deuna_receipt(p_receipt_image_url text, p_receipt_sha256 text, p_reference text,
                                                   p_order_id uuid DEFAULT NULL, p_qr_token text DEFAULT NULL)
RETURNS TABLE (order_id uuid, receipt_image_url text, is_late boolean)
LANGUAGE plpgsql SECURITY DEFINER AS $$
#variable_conflict use_column
DECLARE
    o     orders%ROWTYPE := fn_receipt_order(p_order_id, p_qr_token);
    v_ref text           := fn_deuna_reference(p_reference);
BEGIN
    IF fn_receipt_accepted(o, p_receipt_sha256) THEN
        IF v_ref IS NULL OR p_receipt_image_url IS NULL OR p_receipt_sha256 IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Envía la captura y el número de transacción que muestra DeUna';
        END IF;
        UPDATE orders SET receipt_image_url = p_receipt_image_url, receipt_sha256 = lower(p_receipt_sha256), receipt_sent_at = now(),
               claimed_reference = v_ref
         WHERE id = o.id RETURNING * INTO o;
    END IF;
    RETURN QUERY SELECT o.id, o.receipt_image_url, COALESCE(o.receipt_sent_at > o.cancelled_at, FALSE);
END $$;

CREATE OR REPLACE VIEW vw_admin_pending_verifications AS
SELECT o.id AS order_id, o.order_code, o.created_at,
       (extract(epoch FROM now() - o.receipt_sent_at) / 60)::int AS minutes_waiting,
       o.service_date, s.slot_name, s.end_time,
       COALESCE(u.full_name, 'Invitado') AS customer_name,
       o.total_amount, o.receipt_image_url, o.receipt_sha256, o.pickup_until AS verify_before,
       fn_fake_receipts(o.user_id) AS previous_fakes,                 -- comprobantes falsos recientes de ese estudiante
       o.receipt_sent_at, o.claimed_reference,
       EXISTS (SELECT 1 FROM orders x WHERE x.id <> o.id
                  AND (fn_reference_key(x.claimed_reference) = fn_reference_key(o.claimed_reference)
                       OR fn_reference_key(x.deuna_reference) = fn_reference_key(o.claimed_reference)))
           AS reference_repeated                                      -- otro pedido lo dijo o ya se validó con él: uno de los dos no es suyo
  FROM orders o
  LEFT JOIN users u ON u.id = o.user_id
  LEFT JOIN schedules s ON s.id = o.schedule_id
 WHERE o.status = 'PENDING_VERIFICATION' AND o.receipt_sha256 IS NOT NULL
 ORDER BY o.receipt_sent_at;

CREATE OR REPLACE VIEW vw_admin_pending_refunds AS
SELECT o.id AS order_id, o.order_code, o.status, o.cancel_reason,
       o.total_amount, o.deuna_reference, o.receipt_image_url,
       COALESCE(u.full_name, 'Invitado') AS customer_name,
       u.email AS customer_email,
       CASE WHEN o.deuna_reference IS NOT NULL THEN 'PAGO CONFIRMADO'     -- validado, o encontrado por un reclamo
            ELSE 'REVISAR SI LLEGÓ EL DINERO' END AS refund_check,
       COALESCE(o.abandoned_at, o.cancelled_at) AS closed_at,
       o.claimed_reference, o.receipt_sent_at > o.cancelled_at AS receipt_was_late,     -- pagó, pero su captura llegó con el apartado ya vencido
       EXISTS (SELECT 1 FROM orders x WHERE x.id <> o.id
                  AND (fn_reference_key(x.claimed_reference) = fn_reference_key(o.claimed_reference)
                       OR fn_reference_key(x.deuna_reference) = fn_reference_key(o.claimed_reference)))
           AS reference_repeated                                      -- el mismo aviso que en la cola: que no se devuelva dos veces una transferencia
  FROM orders o
  LEFT JOIN users u ON u.id = o.user_id
 WHERE o.payment_method = 'DEUNA'
   AND o.status IN ('CANCELLED', 'ABANDONED')
   AND o.refunded_at IS NULL
   AND fn_refund_pending(o);
