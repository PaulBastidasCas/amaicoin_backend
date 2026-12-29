-- Con un panel que quedó abierto no se podía cambiar la cuenta DeUna, pero sí crear otro administrador que la cambiara, o
-- regalarse monedas. Y un vendedor podía dar por entregado un pedido ya pagado sin que el cliente mostrara nada.
-- Las funciones de V1 que se repiten aquí son las mismas; el comentario de cada una dice qué cambia.

-- ============================================================================
-- 1. INGRESO RECIENTE PARA DAR PERMISOS O MONEDAS (RF-AUT-02.13, RF-MON-08.10)
-- ============================================================================
-- La misma condición que ya protege la cuenta DeUna: recent_login_minutes. INTERNA.
CREATE FUNCTION fn_assert_recent_login(p_action text) RETURNS void
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
BEGIN
    IF NOT fn_auth_recent_login(fn_app_user_id()) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP018', MESSAGE = format('Entra otra vez con Google para %s', p_action);
    END IF;
END $$;

UPDATE app_settings SET description = 'Minutos desde un ingreso correcto para crear el primer PIN, unir una cuenta de Google, cambiar la cuenta DeUna que recibe los pagos, crear, activar o cambiar de rol al personal y ajustar monedas'
 WHERE key = 'recent_login_minutes';

-- Exige el ingreso reciente.
CREATE OR REPLACE FUNCTION fn_admin_create_user(p_email text, p_full_name text, p_role user_role_enum DEFAULT 'VENDOR')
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

-- Exige el ingreso reciente.
CREATE OR REPLACE FUNCTION fn_admin_set_user_role(p_user_id uuid, p_role user_role_enum) RETURNS users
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

-- Exige el ingreso reciente para volver a activar a alguien del personal: un administrador anterior recuperaría su acceso.
CREATE OR REPLACE FUNCTION fn_admin_set_user_active(p_user_id uuid, p_active boolean) RETURNS users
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

-- Exige el ingreso reciente.
CREATE OR REPLACE FUNCTION fn_coin_admin_adjust(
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

-- ============================================================================
-- 2. LO YA PAGADO SE ENTREGA CON EL CÓDIGO DEL CLIENTE (RF-DSP-01.11, RN-71)
-- ============================================================================
-- Era obligatorio solo para los invitados. Ahora, para todo pedido que ya no hay que cobrar: por transferencia, con
-- TiendaCoin o solo con premios. En efectivo no hace falta, porque quien lo entrega recibe el dinero en ese momento.
-- Un administrador puede entregar sin código, por ejemplo si el cliente perdió su teléfono, y queda en la bitácora.
CREATE OR REPLACE FUNCTION fn_dispatch_order(p_order_id uuid DEFAULT NULL, p_code text DEFAULT NULL, p_cart_id uuid DEFAULT NULL)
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
        IF v_paid AND v_code IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'Ya está pagado: pide al cliente su QR o su código secreto';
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
    IF v_paid AND v_code IS NULL THEN                    -- solo un administrador llega aquí: queda quién fue
        PERFORM fn_audit_security('DISPATCHED_WITHOUT_CODE', NULL, jsonb_build_object('order_code', o.order_code));
    END IF;
    RETURN fn_order_ticket(o.id);
END $$;
