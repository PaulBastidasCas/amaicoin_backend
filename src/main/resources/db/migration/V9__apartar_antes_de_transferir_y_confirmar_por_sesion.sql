-- Pagar con DeUna pasa a dos pasos: primero se aparta el pedido y después se transfiere y se envía la captura. Antes el
-- cliente transfería sin saber si quedaba producto: si se lo ganaba otro, el pedido se rechazaba, su captura se borraba y no
-- quedaba nada que reclamar. Además, el ingreso reciente y el PIN valían para toda la cuenta y no para la sesión que los
-- confirmó, y un administrador no tenía nada propio que confirmar. Las funciones de V1, V5 y V8 que se repiten aquí son las
-- mismas; el comentario de cada una dice qué cambia.

INSERT INTO app_settings (key, value, value_type, min_value, max_value, is_sensitive, description) VALUES
    ('deuna_hold_minutes',        '10', 'INT', 3, 60,    TRUE, 'Minutos que se aparta un pedido DeUna mientras el cliente transfiere y envía su captura'),
    ('deuna_max_unpaid_holds',    '5',  'INT', 1, 100,   TRUE, 'Pedidos DeUna apartados sin enviar captura que admite una cuenta en una hora; pasado eso, espera'),
    ('late_receipt_days',         '7',  'INT', 1, 60,    TRUE, 'Días tras vencer un apartado en que todavía se recibe la captura, para devolver ese dinero'),
    ('receipt_alert_minutes',     '10', 'INT', 0, 1440,  TRUE, 'Minutos que puede esperar una captura, con su turno cerca, antes de avisar por correo a los administradores. 0 = no avisar'),
    ('unproven_cap_from_buyers',  '30', 'INT', 0, 10000, TRUE, 'Clientes distintos que deben haber retirado una compra en un carrito para que rija unproven_stock_pct. Antes, todos son nuevos y ese tope solo dejaría producto sin vender'),
    ('admin_pin_lockout_minutes', '15', 'INT', 5, 1440,  TRUE, 'Minutos que se bloquea el PIN de un administrador tras 3 fallos seguidos');

-- ============================================================================
-- 1. APARTAR PRIMERO, TRANSFERIR DESPUÉS (RF-PED-01.22, RF-PAG-01.16 a RF-PAG-01.19)
-- ============================================================================
-- El pedido DeUna sin captura sigue en PENDING_VERIFICATION: aparta stock y cuenta en los topes como cualquiera sin pagar. Lo
-- distingue receipt_sha256 vacío. Vence en receipt_due_at, no en pickup_until, que sigue siendo el plazo para validarlo.
ALTER TABLE orders
    ADD COLUMN receipt_due_at    TIMESTAMPTZ,
    ADD COLUMN receipt_sent_at   TIMESTAMPTZ,
    ADD COLUMN claimed_reference VARCHAR(40) CHECK (claimed_reference ~ '[A-Za-z0-9]');
COMMENT ON COLUMN orders.receipt_due_at IS 'DeUna: hasta cuándo se aparta el pedido mientras llega la captura. Vacío si nació con ella';
COMMENT ON COLUMN orders.receipt_sent_at IS 'DeUna: cuándo llegó la captura. Después de cancelled_at: el apartado ya había vencido y hay que devolver el dinero';
COMMENT ON COLUMN orders.claimed_reference IS 'DeUna: número de transacción que escribió el cliente. El comprobado por el ADMIN es deuna_reference';

UPDATE orders SET receipt_sent_at = created_at WHERE receipt_sha256 IS NOT NULL;

ALTER TABLE orders DROP CONSTRAINT chk_deuna_receipt;
ALTER TABLE orders ADD CONSTRAINT chk_deuna_receipt CHECK (payment_method <> 'DEUNA'
    OR (receipt_sha256 IS NOT NULL AND receipt_sent_at IS NOT NULL AND (receipt_image_url IS NULL) = (receipt_purged_at IS NOT NULL))
    OR (num_nonnulls(receipt_sha256, receipt_image_url, receipt_purged_at, receipt_sent_at, claimed_reference, deuna_reference) = 0
        AND receipt_due_at IS NOT NULL AND status IN ('PENDING_VERIFICATION', 'CANCELLED')));
ALTER TABLE orders ADD CONSTRAINT chk_receipt_steps_only_deuna CHECK (payment_method = 'DEUNA'
    OR num_nonnulls(receipt_due_at, receipt_sent_at, claimed_reference) = 0);

-- Un número de transacción sin mayúsculas, espacios ni guiones: así lo compara uq_orders_deuna_reference desde V1.
CREATE FUNCTION fn_reference_key(p_reference text) RETURNS text
LANGUAGE sql IMMUTABLE PARALLEL SAFE RETURN upper(regexp_replace(p_reference, '[^A-Za-z0-9]', '', 'g'));

CREATE INDEX idx_orders_receipt_due       ON orders (receipt_due_at) WHERE status = 'PENDING_VERIFICATION' AND receipt_sha256 IS NULL;
CREATE INDEX idx_orders_receipt_sent      ON orders (receipt_sent_at) WHERE status = 'PENDING_VERIFICATION' AND receipt_sha256 IS NOT NULL;
CREATE INDEX idx_orders_claimed_reference ON orders (fn_reference_key(claimed_reference)) WHERE claimed_reference IS NOT NULL;
CREATE INDEX idx_orders_cart_buyers       ON orders (cart_id, user_id) WHERE status = 'DELIVERED' AND payment_method IN ('CASH', 'DEUNA') AND total_amount > 0;

-- ¿Está apartado y todavía espera su captura?
CREATE FUNCTION fn_awaits_receipt(o orders) RETURNS boolean
LANGUAGE sql STABLE
RETURN o.payment_method = 'DEUNA' AND o.status = 'PENDING_VERIFICATION' AND o.receipt_sha256 IS NULL;

CREATE FUNCTION fn_orders_receipt_hold() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.receipt_sha256 IS NOT NULL THEN
        NEW.receipt_due_at  := NULL;
        NEW.receipt_sent_at := now();
        RETURN NEW;
    END IF;
    -- Apartar no cuesta nada: quien lo repite sin pagar espera. A los invitados los limita Java por IP, y a todos, los cupos.
    IF NEW.user_id IS NOT NULL AND (SELECT count(*) FROM orders o
                                     WHERE o.user_id = NEW.user_id AND o.created_at > now() - interval '1 hour' AND o.payment_method = 'DEUNA'
                                       AND o.status = 'CANCELLED' AND o.receipt_sha256 IS NULL) >= fn_setting_int('deuna_max_unpaid_holds') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP003',
            MESSAGE = 'Apartaste varios pedidos seguidos sin pagarlos: espera un rato, o paga en efectivo';
    END IF;
    NEW.receipt_due_at  := now() + make_interval(mins => fn_setting_int('deuna_hold_minutes'));
    NEW.receipt_sent_at := NULL;
    RETURN NEW;
END $$;

-- Va después de trg_10, que toma la cuenta: dos pedidos a la vez no pasan juntos el límite.
CREATE TRIGGER trg_20_orders_receipt_hold
    BEFORE INSERT ON orders
    FOR EACH ROW WHEN (NEW.payment_method = 'DEUNA')
    EXECUTE FUNCTION fn_orders_receipt_hold();

-- Admite la captura que llega tarde, y que el estudiante anule lo que apartó y todavía no pagó.
CREATE OR REPLACE FUNCTION fn_orders_before_update() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_pending boolean := OLD.status IN ('PENDING_VERIFICATION', 'PENDING_CASH');
    v_final   boolean := OLD.status IN ('DELIVERED', 'CANCELLED', 'ABANDONED');
    v_actor   uuid    := fn_app_user_id();
    v_staff   boolean;
    -- Una captura que llega cuando el apartado ya venció: el pedido no revive, pero el pago queda por revisar.
    v_late    boolean := OLD.status = 'CANCELLED' AND OLD.payment_method = 'DEUNA' AND OLD.receipt_sha256 IS NULL AND NEW.receipt_sha256 IS NOT NULL;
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
                                               OR NEW.claimed_reference IS DISTINCT FROM OLD.claimed_reference))
       OR (OLD.deuna_reference IS NOT NULL AND NEW.deuna_reference IS DISTINCT FROM OLD.deuna_reference)
       OR (OLD.validated_at IS NOT NULL AND (NEW.validated_at IS DISTINCT FROM OLD.validated_at
                                             OR NEW.validated_by IS DISTINCT FROM OLD.validated_by))
       -- En un pedido cerrado no se reescribe quién validó, despachó o anuló.
       OR (v_final AND (NEW.dispatched_by IS DISTINCT FROM OLD.dispatched_by
                        OR NEW.dispatched_at IS DISTINCT FROM OLD.dispatched_at
                        OR NEW.dispatch_cart_id IS DISTINCT FROM OLD.dispatch_cart_id
                        OR NEW.cancelled_by IS DISTINCT FROM OLD.cancelled_by
                        OR NEW.cancelled_at IS DISTINCT FROM OLD.cancelled_at
                        OR NEW.cancel_reason IS DISTINCT FROM OLD.cancel_reason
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
        v_staff := fn_user_has_role(NEW.cancelled_by, 'VENDOR', 'ADMIN');
        IF NEW.cancel_reason = 'INVALID_RECEIPT'
           AND (OLD.payment_method <> 'DEUNA' OR NOT fn_user_has_role(NEW.cancelled_by, 'ADMIN')) THEN
            RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'Solo un administrador rechaza comprobantes DeUna';
        END IF;
        IF NEW.cancelled_by IS NOT NULL AND NOT v_staff THEN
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
CREATE FUNCTION fn_submit_deuna_receipt(p_receipt_image_url text, p_receipt_sha256 text, p_reference text,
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
        IF EXISTS (SELECT 1 FROM orders x WHERE x.deuna_reference IS NOT NULL
                      AND upper(regexp_replace(x.deuna_reference, '[^A-Za-z0-9]', '', 'g')) = fn_reference_key(v_ref)) THEN
            RAISE EXCEPTION USING ERRCODE = 'AP013', MESSAGE = 'Ese número de transacción ya se usó en otro pedido: revisa el de esta transferencia';
        END IF;
        UPDATE orders SET receipt_image_url = p_receipt_image_url, receipt_sha256 = lower(p_receipt_sha256), receipt_sent_at = now(),
               claimed_reference = v_ref
         WHERE id = o.id RETURNING * INTO o;
    END IF;
    RETURN QUERY SELECT o.id, o.receipt_image_url, COALESCE(o.receipt_sent_at > o.cancelled_at, FALSE);
END $$;

-- Exigen que la captura ya haya llegado.
CREATE OR REPLACE FUNCTION fn_validate_deuna_payment(p_order_id uuid, p_deuna_reference text) RETURNS order_ticket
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
    PERFORM fn_lock_order_accounts(o.user_id);
    PERFORM fn_lock_editions(ARRAY(SELECT product_id FROM order_items WHERE order_id = o.id));
    UPDATE orders SET status = 'VERIFIED', deuna_reference = fn_deuna_reference(p_deuna_reference) WHERE id = p_order_id;
    RETURN fn_order_ticket(p_order_id);
END $$;

CREATE OR REPLACE FUNCTION fn_reject_deuna_receipt(p_order_id uuid, p_fake boolean DEFAULT TRUE) RETURNS order_ticket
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
    -- Un comprobante falso marca la cuenta y además devuelve stock: la cuenta va antes (8.6).
    PERFORM fn_lock_accounts(ARRAY[o.user_id]);
    UPDATE orders SET status = 'CANCELLED', cancel_reason = 'INVALID_RECEIPT', receipt_is_fake = COALESCE(p_fake, TRUE) WHERE id = p_order_id;
    RETURN fn_order_ticket(p_order_id);
END $$;

-- Un apartado que venció sin captura no tiene nada que devolver: no entra en la lista.
CREATE OR REPLACE FUNCTION fn_refund_pending(o orders) RETURNS boolean
LANGUAGE sql STABLE
RETURN o.payment_method = 'DEUNA' AND o.status IN ('CANCELLED', 'ABANDONED')
   AND o.refunded_at IS NULL AND o.receipt_sha256 IS NOT NULL
   AND (o.deuna_reference IS NOT NULL OR (o.payment_missing_at IS NULL AND o.cancel_reason IS DISTINCT FROM 'INVALID_RECEIPT'));

-- Suelta lo apartado que nadie pagó. Corre cada minuto y no toca lo que alguien está enviando en ese instante.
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

-- El invitado ve además hasta cuándo tiene para enviar su captura, y si ya llegó.
DROP FUNCTION fn_guest_order(text);
CREATE FUNCTION fn_guest_order(p_qr_token text)
RETURNS TABLE (order_code varchar, status order_status_enum, cancel_reason cancel_reason_enum, total_amount numeric,
               pickup_code varchar, service_date date, slot_name varchar, start_time time, end_time time,
               location_name varchar, cart_name varchar, pickup_until timestamptz, refunded_at timestamptz, items_summary text,
               claim_until timestamptz, claim_status receipt_claim_status_enum, claim_answer varchar,
               receipt_due_at timestamptz, receipt_sent boolean)
LANGUAGE sql STABLE SECURITY DEFINER AS $$
  SELECT o.order_code, o.status, o.cancel_reason, o.total_amount, o.pickup_code, o.service_date,
         s.slot_name, s.start_time, s.end_time, l.name, c.name, o.pickup_until, o.refunded_at,
         (SELECT string_agg(oi.quantity || 'x ' || oi.product_name, ', ' ORDER BY oi.product_name)
            FROM order_items oi WHERE oi.order_id = o.id),
         CASE WHEN rc.id IS NULL THEN fn_receipt_claim_until(o) END, rc.status, rc.answer,
         CASE WHEN fn_awaits_receipt(o) THEN o.receipt_due_at END, o.receipt_sha256 IS NOT NULL
    FROM orders o JOIN schedules s ON s.id = o.schedule_id JOIN locations l ON l.id = o.location_id JOIN carts c ON c.id = o.cart_id
    LEFT JOIN receipt_claims rc ON rc.order_id = o.id
   WHERE o.user_id IS NULL AND o.qr_token = trim(p_qr_token)
$$;

-- ============================================================================
-- 2. LA COLA DEL ADMINISTRADOR (RF-PAG-01.3, RF-PAG-01.20)
-- ============================================================================
-- Solo lo que ya tiene captura, con el número que escribió el cliente: el ADMIN lo busca en su DeUna en vez de copiarlo de la imagen.
CREATE OR REPLACE VIEW vw_admin_pending_verifications AS
SELECT o.id AS order_id, o.order_code, o.created_at,
       (extract(epoch FROM now() - o.receipt_sent_at) / 60)::int AS minutes_waiting,
       o.service_date, s.slot_name, s.end_time,
       COALESCE(u.full_name, 'Invitado') AS customer_name,
       o.total_amount, o.receipt_image_url, o.receipt_sha256, o.pickup_until AS verify_before,
       fn_fake_receipts(o.user_id) AS previous_fakes,                 -- comprobantes falsos recientes de ese estudiante
       o.receipt_sent_at, o.claimed_reference,
       EXISTS (SELECT 1 FROM orders x WHERE x.id <> o.id AND fn_reference_key(x.claimed_reference) = fn_reference_key(o.claimed_reference))
           AS reference_repeated                                      -- otro pedido dice el mismo número: uno de los dos no es suyo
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
       o.claimed_reference, o.receipt_sent_at > o.cancelled_at AS receipt_was_late      -- pagó, pero su captura llegó con el apartado ya vencido
  FROM orders o
  LEFT JOIN users u ON u.id = o.user_id
 WHERE o.payment_method = 'DEUNA'
   AND o.status IN ('CANCELLED', 'ABANDONED')
   AND o.refunded_at IS NULL
   AND fn_refund_pending(o);

-- Cuántas capturas esperan y cuántas son urgentes: llevan receipt_alert_minutes y su turno ya empezó o empieza en 2 horas.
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
     WHERE o.status = 'PENDING_VERIFICATION' AND o.receipt_sha256 IS NOT NULL;
END $$;

-- También la llama la tarea que avisa de esas capturas, que no tiene actor.
CREATE OR REPLACE FUNCTION fn_admin_alert_recipients() RETURNS TABLE (email varchar, full_name varchar, is_actor boolean)
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
#variable_conflict use_column
BEGIN
    IF fn_app_user_id() IS NOT NULL THEN                 -- sin nadie: una tarea programada
        PERFORM fn_assert_actor_role('ADMIN');
    END IF;
    RETURN QUERY SELECT u.email, u.full_name, u.id = fn_app_user_id() FROM users u WHERE u.role = 'ADMIN' AND u.is_active ORDER BY u.created_at;
END $$;

-- ============================================================================
-- 3. EL TOPE DE LAS CUENTAS NUEVAS, CUANDO YA HAY CLIENTES (RF-PED-01.21)
-- ============================================================================
-- El primer día todas las cuentas son nuevas: el 40 % del stock quedaba guardado para clientes que todavía no existían. El tope
-- compartido rige desde que unproven_cap_from_buyers clientes ya retiraron una compra en ese carrito. El de cada cuenta y el de los
-- invitados rigen siempre.
CREATE OR REPLACE FUNCTION fn_unpaid_limits(p_user_id uuid, p_cart_id uuid, p_product_id uuid DEFAULT NULL)
RETURNS TABLE (product_id uuid, stock int, account_max int, account_left int, shared_left int, guest_left int)
LANGUAGE plpgsql STABLE AS $$
#variable_conflict use_column
DECLARE
    v_new  boolean := p_user_id IS NULL OR NOT fn_has_money_purchase(p_user_id);
    v_max  int;
    v_mine int := 0;
    v_from int := fn_setting_int('unproven_cap_from_buyers');
    v_cap  boolean;                                      -- ¿ya hay a quién guardarle el resto del stock?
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
    v_cap := v_new AND (SELECT count(*) FROM (SELECT DISTINCT y.user_id FROM orders y
                                               WHERE y.cart_id = p_cart_id AND y.user_id IS NOT NULL AND y.status = 'DELIVERED'
                                                 AND y.payment_method IN ('CASH', 'DEUNA') AND y.total_amount > 0
                                               LIMIT v_from) b) >= v_from;
    RETURN QUERY
    SELECT ci.product_id, ci.stock, v_max, GREATEST(v_max - v_mine, 0),
           CASE WHEN v_cap THEN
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

-- ============================================================================
-- 4. LO QUE SE CONFIRMA VALE PARA ESA SESIÓN (RF-AUT-02.13, RF-AUT-05.1, RF-AUT-05.7 a RF-AUT-05.9)
-- ============================================================================
-- Java declara en cada transacción, junto al usuario, la familia de su sesión (sid del JWT).
CREATE FUNCTION fn_app_session_id() RETURNS uuid
LANGUAGE sql STABLE PARALLEL SAFE RETURN NULLIF(current_setting('app.session_id', true), '')::uuid;

ALTER TABLE login_attempts ADD COLUMN session_family_id UUID;
COMMENT ON COLUMN login_attempts.session_family_id IS 'La sesión ya abierta desde la que se repitió la contraseña. Vacío en un ingreso: su sesión lo cita en user_sessions.login_attempt_id';
ALTER TABLE user_credentials ADD COLUMN step_up_session UUID;
COMMENT ON COLUMN user_credentials.step_up_session IS 'La sesión que confirmó el PIN: en otro dispositivo hay que confirmarlo otra vez';

-- Quien se conecta como propietario no tiene sesión y ya puede todo: las comprobaciones de abajo no son para él. INTERNA.
CREATE FUNCTION fn_is_owner_connection() RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN pg_has_role(session_user, (SELECT proowner FROM pg_proc WHERE oid = 'public.fn_is_owner_connection()'::regprocedure), 'MEMBER');
END $$;

-- Anota desde qué sesión se repitió la contraseña.
CREATE OR REPLACE FUNCTION fn_auth_register_login_success(p_user_id uuid, p_ip inet DEFAULT NULL, p_user_agent text DEFAULT NULL)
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

-- El ingreso debe ser el que abrió esta sesión, o la contraseña escrita desde ella, y la sesión debe seguir abierta. Antes
-- bastaba cualquier ingreso de la cuenta: si el dueño entraba en su casa, el panel abierto en la escuela quedaba habilitado.
CREATE OR REPLACE FUNCTION fn_auth_recent_login(p_user_id uuid, p_method login_method_enum DEFAULT NULL) RETURNS boolean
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

-- Miran la sesión y, en el caso de un ADMIN, un bloqueo que vence solo y sin enlace al correo.
CREATE OR REPLACE FUNCTION fn_auth_set_pin(p_user_id uuid, p_pin_hash text) RETURNS void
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

CREATE OR REPLACE FUNCTION fn_auth_pin_material(p_user_id uuid)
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

CREATE OR REPLACE FUNCTION fn_auth_register_pin_failure(p_user_id uuid, p_ip inet DEFAULT NULL)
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

CREATE OR REPLACE FUNCTION fn_auth_register_pin_success(p_user_id uuid) RETURNS timestamptz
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

CREATE OR REPLACE FUNCTION fn_auth_reset_pin(p_token text, p_new_hash text) RETURNS uuid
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
               WHEN 'PIN_RESET'      THEN c.pin_hash IS NOT NULL AND u.role <> 'ADMIN' END) THEN
        RETURN QUERY SELECT NULL::uuid, NULL::text; RETURN;
    END IF;
    RETURN QUERY SELECT u.id, fn_auth_issue_token(u.id, p_purpose, p_ip);
END $$;

CREATE OR REPLACE FUNCTION fn_assert_step_up(p_user_id uuid) RETURNS void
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
       AND l.created_at > GREATEST(now() - interval '24 hours', LEAST(COALESCE(c.step_up_until, '-infinity'), now()))
       AND NOT EXISTS (SELECT 1 FROM coin_ledger r WHERE r.order_id = l.order_id AND r.reason = 'ORDER_PAYMENT_REFUND');
    IF v_spent - NEW.amount > fn_setting_numeric('wallet_pin_threshold_tc') THEN
        PERFORM fn_assert_step_up(NEW.user_id);
    END IF;
    RETURN NEW;
END $$;

-- La confirmación que muestra es la de esta sesión.
CREATE OR REPLACE FUNCTION fn_wallet_security_status(p_user_id uuid)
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

-- ¿Esta sesión ingresó hace poco? Con eso la PWA sabe, ante un AP018, si pedir Google o el PIN.
CREATE FUNCTION fn_auth_my_recent_login() RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
BEGIN
    RETURN fn_auth_recent_login(fn_app_user_id());
END $$;

-- Lo que puede desviar dinero o dar permisos exige las dos cosas: haber ingresado hace poco en esta sesión y el PIN del
-- administrador. Google no vuelve a pedir la contraseña si su sesión sigue abierta en ese navegador; el PIN sí hay que saberlo.
CREATE OR REPLACE FUNCTION fn_assert_recent_login(p_action text) RETURNS void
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

-- La cuenta DeUna pasa por la misma comprobación.
CREATE OR REPLACE FUNCTION fn_payment_settings_recent_login() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
BEGIN
    IF fn_app_user_id() IS NOT NULL THEN
        PERFORM fn_assert_recent_login('cambiar la cuenta que recibe los pagos');
    END IF;
    RETURN NEW;
END $$;

-- Nadie se desbloquea a sí mismo: con el panel abierto se podría probar PIN tras PIN.
CREATE OR REPLACE FUNCTION fn_admin_unlock_credentials(p_user_id uuid) RETURNS void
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

UPDATE app_settings SET description = 'Minutos desde el ingreso en esta misma sesión para crear el primer PIN o unir una cuenta de Google y, junto con el PIN del administrador, para cambiar la cuenta DeUna, dar permisos al personal y ajustar monedas'
 WHERE key = 'recent_login_minutes';

-- Al ascender a alguien, su PIN de estudiante no le sirve como administrador.
CREATE OR REPLACE FUNCTION fn_users_after_update() RETURNS trigger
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

-- La sesión que confirmó el PIN no es un cambio que auditar.
CREATE OR REPLACE FUNCTION fn_audit_row() RETURNS trigger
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
