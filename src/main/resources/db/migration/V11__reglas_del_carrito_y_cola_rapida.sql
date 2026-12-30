-- Lo que pasa cuando algo sale mal en el carrito, y una base que no se vuelve lenta con la historia.
--   1. Con el turno empezado se podía anular un pedido en efectivo sin falta, después de tener el producto apartado todo el turno.
--   2. Una sola persona podía apartar todo lo que quedaba de un producto.
--   3. Una captura equivocada no se podía cambiar.
--   4. Un pedido en efectivo se entregaba sin el código: bastaba con tocar la fila de al lado.
--   5. Validar el pedido de otra persona no avisaba ni se podía corregir.
--   6. Regalar productos, el Pase, giros o puntos no pedía el PIN, y una caja olvidada seguía vendiendo días después.
--   7. La cola de capturas recorría todos los pedidos por cada una: con un año de historia tardaba segundos.
-- Las funciones y las vistas de las migraciones anteriores que se repiten aquí son las mismas; el comentario de cada una dice qué
-- cambia. Sirve también para el código anterior: lo nuevo que devuelve va al final y lo nuevo que recibe es opcional.

INSERT INTO app_settings (key, value, value_type, min_value, max_value, is_sensitive, description) VALUES
    ('person_stock_pct',          '60', 'INT', 1, 100,  TRUE, '% de lo que queda de un producto en un carrito que puede llevarse una sola persona, contando lo que ya tiene por retirar. 100 = sin límite'),
    ('cancel_grace_minutes',      '2',  'INT', 0, 60,   TRUE, 'Minutos desde que se hace un pedido en efectivo en que se puede anular sin falta aunque el turno ya haya empezado'),
    ('receipt_retry_minutes',     '2',  'INT', 0, 10,   TRUE, 'Minutos en que se puede cambiar, una sola vez, la captura de una transferencia. El administrador la ve después. 0 = no se puede cambiar');

ALTER TABLE orders ADD COLUMN free_cancel_until     TIMESTAMPTZ,
                   ADD COLUMN late_cancelled_at     TIMESTAMPTZ,
                   ADD COLUMN receipt_retry_until   TIMESTAMPTZ,
                   ADD COLUMN discarded_receipt_url TEXT,
                   ADD COLUMN validation_fixed_at   TIMESTAMPTZ,
    ADD CONSTRAINT chk_late_cancel   CHECK (late_cancelled_at IS NULL OR (status = 'CANCELLED' AND payment_method = 'CASH')),
    ADD CONSTRAINT chk_receipt_retry  CHECK (num_nonnulls(receipt_retry_until, discarded_receipt_url) = 0
                                             OR (payment_method = 'DEUNA' AND receipt_sha256 IS NOT NULL));
COMMENT ON COLUMN orders.free_cancel_until IS 'Efectivo: hasta cuándo se anula sin falta. El inicio del turno, o cancel_grace_minutes después de pedir si ya había empezado';
COMMENT ON COLUMN orders.late_cancelled_at IS 'Efectivo: cuándo lo anuló el estudiante, si el turno ya había empezado. Cuenta como un pedido no retirado';
COMMENT ON COLUMN orders.receipt_retry_until IS 'DeUna: hasta cuándo el cliente puede cambiar su captura. Vacío si ya la cambió. Mientras no pase, el ADMIN no la ve';
COMMENT ON COLUMN orders.discarded_receipt_url IS 'DeUna: la captura que se cambió, hasta que Cloudinary confirme que la borró';
COMMENT ON COLUMN orders.validation_fixed_at IS 'DeUna: cuándo corrigió un ADMIN una validación equivocada. El motivo está en audit_log';

-- ============================================================================
-- 1. ANULAR CON EL TURNO EMPEZADO ES NO RETIRAR (RF-PED-03.9, RF-TUR-01.4)
-- ============================================================================
-- Antes del turno, anular libera el producto para otro estudiante y no cuesta nada. Después ya no le sirve a nadie.
CREATE FUNCTION fn_free_cancel_until(p_schedule_id uuid, p_service_date date, p_created_at timestamptz) RETURNS timestamptz
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (SELECT GREATEST((p_service_date + s.start_time) AT TIME ZONE fn_app_tz(),
                            p_created_at + make_interval(mins => fn_setting_int('cancel_grace_minutes')))
              FROM schedules s WHERE s.id = p_schedule_id);
END $$;

CREATE FUNCTION fn_orders_free_cancel() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    NEW.free_cancel_until := fn_free_cancel_until(NEW.schedule_id, NEW.service_date, NEW.created_at);
    RETURN NEW;
END $$;

-- Después de trg_10, que pone la hora del pedido.
CREATE TRIGGER trg_20_orders_free_cancel
    BEFORE INSERT ON orders
    FOR EACH ROW WHEN (NEW.payment_method = 'CASH')
    EXECUTE FUNCTION fn_orders_free_cancel();

UPDATE orders SET free_cancel_until = fn_free_cancel_until(schedule_id, service_date, created_at) WHERE status = 'PENDING_CASH';

-- Una falta es un efectivo no retirado o anulado con el turno empezado.
CREATE INDEX idx_orders_user_missed ON orders (user_id, service_date) WHERE status = 'ABANDONED' OR late_cancelled_at IS NOT NULL;
DROP INDEX idx_orders_user_abandoned;

CREATE OR REPLACE FUNCTION fn_missed_pickups(p_user_id uuid) RETURNS int
LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN (
    SELECT count(*)::int FROM orders o JOIN users u ON u.id = o.user_id
     WHERE o.user_id = p_user_id AND (o.status = 'ABANDONED' OR o.late_cancelled_at IS NOT NULL) AND o.payment_method = 'CASH' AND o.total_amount > 0
       AND o.service_date >= fn_local_today() - fn_setting_int('abandon_lookback_days')
       AND (u.unblocked_at IS NULL OR COALESCE(o.abandoned_at, o.late_cancelled_at) > u.unblocked_at));
END $$;

-- Agrega la falta de quien anula tarde. Lo demás no cambia.
CREATE OR REPLACE FUNCTION fn_orders_after_status_change() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    r              record;
    v_points       int;
    v_goods        numeric;              -- lo comprado en productos del carrito, sin premios; NULL = nada
    v_cashback     numeric;              -- lo que devuelve fragmentos: todo menos el Pase, que no da monedas por comprarlo
    v_bonus        int;
    v_recent       int;
    v_money        boolean;
BEGIN
    IF TG_OP = 'INSERT' THEN
        INSERT INTO order_status_history (order_id, from_status, to_status, changed_by)
        VALUES (NEW.id, NULL, NEW.status, COALESCE(fn_app_user_id(), NEW.user_id));
        IF NEW.payment_method = 'STORE_COIN' THEN
            PERFORM fn_store_coin_spend(NEW.user_id, NEW.total_coins, NEW.id);
        END IF;
        RETURN NULL;
    END IF;

    -- Historial (el pedido digital validado registra los dos pasos).
    IF OLD.status = 'PENDING_VERIFICATION' AND NEW.status = 'DELIVERED' THEN
        INSERT INTO order_status_history (order_id, from_status, to_status, changed_by)
        VALUES (NEW.id, OLD.status, 'VERIFIED', NEW.validated_by),
               (NEW.id, 'VERIFIED', 'DELIVERED', NEW.dispatched_by);
    ELSE
        INSERT INTO order_status_history (order_id, from_status, to_status, changed_by)
        VALUES (NEW.id, OLD.status, NEW.status,
                COALESCE(fn_app_user_id(),
                         CASE NEW.status WHEN 'VERIFIED'  THEN NEW.validated_by
                                         WHEN 'DELIVERED' THEN NEW.dispatched_by
                                         WHEN 'CANCELLED' THEN NEW.cancelled_by END));
    END IF;

    IF NEW.status = 'DELIVERED' THEN
        UPDATE user_rewards SET status = 'CLAIMED', claimed_at = now()
         WHERE claimed_order_id = NEW.id AND status = 'RESERVED';

        IF NEW.user_id IS NOT NULL THEN
            v_money := NEW.payment_method IN ('CASH', 'DEUNA');

            -- Puntos del ranking: copia guardada en cada línea al crear el pedido.
            SELECT COALESCE(SUM(oi.points_each * oi.quantity) FILTER (WHERE NOT oi.is_free_reward), 0),
                   SUM(oi.line_total) FILTER (WHERE p.type = 'PHYSICAL' AND NOT oi.is_free_reward),
                   SUM(oi.line_total) FILTER (WHERE p.type <> 'PASS' AND NOT oi.is_free_reward)
              INTO v_points, v_goods, v_cashback
              FROM order_items oi JOIN products p ON p.id = oi.product_id
             WHERE oi.order_id = NEW.id;

            -- El Pase multiplica los puntos (estado copiado al pedir: member_at_order).
            IF NEW.member_at_order THEN
                v_points := floor(v_points * fn_setting_numeric('pass_points_multiplier'))::int;
            END IF;
            IF v_points > 0 AND (v_money OR fn_setting_bool('points_on_store_coin_orders')) THEN
                PERFORM fn_wallet_apply(NEW.user_id, 'POINTS', v_points, 'ORDER_DELIVERED',
                                        'ORDER:' || NEW.id || ':POINTS', NEW.id);
            END IF;

            -- Corazones extra de regalo por comprar en el carrito, en cada juego: más si tiene el Pase.
            IF v_goods IS NOT NULL THEN
                v_bonus := fn_setting_int('hearts_per_order')
                         + CASE WHEN NEW.member_at_order THEN fn_setting_int('pass_hearts_per_order') ELSE 0 END;
                IF v_bonus > 0 THEN
                    PERFORM fn_give_hearts(NEW.user_id, NULL, v_bonus, 'ORDER_BONUS', 'ORDER:' || NEW.id || ':HEARTS', NEW.id);
                END IF;
            END IF;

            -- Fragmentos de TiendaCoin por cada compra pagada con dinero real.
            IF v_money THEN
                PERFORM fn_award_store_coin(NEW.user_id,
                            trunc(fn_usd_to_store_coin(v_cashback) * fn_setting_numeric('cashback_pct') / 100, 6),
                            'PURCHASE_CASHBACK', 'ORDER:' || NEW.id || ':CASHBACK', FALSE, NEW.id);
                -- Fragmentos extra del Pase.
                IF NEW.member_at_order THEN
                    PERFORM fn_award_store_coin(NEW.user_id,
                                trunc(fn_usd_to_store_coin(v_cashback) * fn_setting_numeric('pass_cashback_bonus_pct') / 100, 6),
                                'PASS_BONUS', 'ORDER:' || NEW.id || ':PASS_BONUS', FALSE, NEW.id);
                END IF;
                -- Programa de referidos: primera compra pagada con dinero.
                PERFORM fn_referral_reward(NEW.id);
            END IF;

            -- Entrega de productos digitales comprados (cantidades copiadas al pedir).
            FOR r IN SELECT oi.id AS item_id, oi.quantity, oi.reward_amount_each, p.id AS product_id, p.type, p.game_code
                       FROM order_items oi JOIN products p ON p.id = oi.product_id
                      WHERE oi.order_id = NEW.id AND p.type <> 'PHYSICAL'
            LOOP
                IF r.type = 'AVATAR_ITEM' THEN
                    -- No puede tenerlo ya: ni se vende a quien lo tiene ni se regala a quien lo
                    -- está comprando. Si aun así pasara, el pedido no se entrega y se reembolsa.
                    IF NOT fn_give_avatar_item(NEW.user_id, r.product_id, 'PURCHASE', NEW.id, TRUE) THEN
                        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El cliente ya tiene ese ítem: anula y reembolsa el pedido';
                    END IF;
                ELSIF r.type = 'PASS' THEN
                    IF NOT fn_pass_activate(NEW.user_id, NEW.id) THEN
                        RAISE EXCEPTION USING ERRCODE = 'AP007', MESSAGE = 'El cliente ya tiene el Pase de esta temporada: anula y reembolsa el pedido';
                    END IF;
                ELSIF r.type = 'DIGITAL_HEART' THEN
                    PERFORM fn_give_hearts(NEW.user_id, r.game_code, r.quantity * r.reward_amount_each, 'PURCHASE',
                                           'ORDER:' || NEW.id || ':ITEM:' || r.item_id, NEW.id);
                ELSE
                    PERFORM fn_wallet_apply(NEW.user_id, fn_digital_currency(r.type), r.quantity * r.reward_amount_each, 'PURCHASE',
                                            'ORDER:' || NEW.id || ':ITEM:' || r.item_id, NEW.id);
                END IF;
            END LOOP;

            -- Misiones de compra del Pase: solo cuentan los productos pagados con dinero.
            IF v_money AND v_goods IS NOT NULL THEN
                PERFORM fn_pass_track(NEW.user_id, p_order_id => NEW.id);
            END IF;
        END IF;

    ELSIF NEW.status IN ('CANCELLED', 'ABANDONED') THEN
        -- Devolver el stock reservado.
        INSERT INTO inventory_movements (cart_id, product_id, delta, reason, order_id)
        SELECT NEW.cart_id, oi.product_id, SUM(oi.quantity), 'ORDER_RELEASED', NEW.id
          FROM order_items oi JOIN products p ON p.id = oi.product_id
         WHERE oi.order_id = NEW.id AND p.type = 'PHYSICAL'
         GROUP BY oi.product_id ORDER BY oi.product_id;           -- siempre en el mismo orden: sin interbloqueos

        -- Liberar premios reservados.
        UPDATE user_rewards
           SET status = CASE WHEN expires_at IS NOT NULL AND expires_at <= now()
                             THEN 'EXPIRED'::reward_status_enum ELSE 'AVAILABLE'::reward_status_enum END,
               claimed_order_id = NULL
         WHERE claimed_order_id = NEW.id AND status = 'RESERVED';

        -- Penalización gradual por no retirar un pedido en efectivo, o por anularlo tarde. Lo pagado no penaliza.
        IF (NEW.status = 'ABANDONED' OR NEW.late_cancelled_at IS NOT NULL) AND NEW.payment_method = 'CASH' AND NEW.total_amount > 0 THEN
            PERFORM 1 FROM users WHERE id = NEW.user_id FOR NO KEY UPDATE;     -- dos faltas a la vez se cuentan las dos
            v_recent := fn_missed_pickups(NEW.user_id);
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
             WHERE id = NEW.user_id;
        END IF;
    END IF;

    RETURN NULL;
END $$;

-- La cuenta se toma antes que el stock, en el orden de siempre (8.6): ahora anular también puede cambiarla.
CREATE OR REPLACE FUNCTION fn_cancel_order(p_order_id uuid, p_reason cancel_reason_enum DEFAULT 'CUSTOMER_REQUEST') RETURNS order_ticket
LANGUAGE plpgsql SECURITY DEFINER AS $$
DECLARE
    o         orders%ROWTYPE;
    v_actor   uuid    := fn_app_user_id();
    v_admin   boolean := fn_app_is_admin();
    v_overdue boolean;                       -- venció su plazo de retiro
BEGIN
    SELECT * INTO o FROM orders WHERE id = p_order_id FOR UPDATE;
    IF NOT FOUND OR v_actor IS NULL OR NOT (o.user_id IS NOT DISTINCT FROM v_actor OR COALESCE(fn_app_operates_cart(o.cart_id), FALSE)) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP010', MESSAGE = 'No puedes anular este pedido';
    END IF;
    PERFORM fn_assert_self(v_actor);                         -- una cuenta inactiva no opera (AP003)
    IF o.status IN ('DELIVERED', 'CANCELLED', 'ABANDONED') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = format('El pedido %s ya está cerrado (%s)', o.order_code, o.status);
    END IF;
    IF p_reason IN ('NOT_VERIFIED_IN_TIME', 'NOT_PAID') OR (NOT v_admin AND p_reason NOT IN ('CUSTOMER_REQUEST', 'OUT_OF_STOCK')) THEN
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
    PERFORM fn_lock_accounts(ARRAY[o.user_id]);
    UPDATE orders SET status = 'CANCELLED', cancel_reason = p_reason WHERE id = p_order_id;
    RETURN fn_order_ticket(p_order_id);
END $$;

-- Si cambia la hora del turno, también cambia hasta cuándo se anula sin falta.
CREATE OR REPLACE FUNCTION fn_refresh_open_orders(p_location_ids uuid[] DEFAULT NULL) RETURNS void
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
    UPDATE orders o SET free_cancel_until = fn_free_cancel_until(o.schedule_id, o.service_date, o.created_at)
     WHERE o.id = ANY (v_open) AND o.status = 'PENDING_CASH'
       AND o.free_cancel_until IS DISTINCT FROM fn_free_cancel_until(o.schedule_id, o.service_date, o.created_at);
    UPDATE orders o SET pickup_until = fn_pickup_until(o.schedule_id, o.service_date, o.status)
     WHERE o.id = ANY (v_open) AND o.status IN ('VERIFIED', 'PENDING_VERIFICATION') AND o.pickup_until > now()
       AND o.pickup_until < fn_pickup_until(o.schedule_id, o.service_date, o.status);
END $$;

DROP TRIGGER trg_schedules_service_change ON schedules;
CREATE TRIGGER trg_schedules_service_change
    AFTER UPDATE ON schedules
    FOR EACH ROW WHEN (OLD.is_active IS DISTINCT FROM NEW.is_active OR OLD.day_of_week IS DISTINCT FROM NEW.day_of_week
                       OR OLD.start_time IS DISTINCT FROM NEW.start_time OR OLD.end_time IS DISTINCT FROM NEW.end_time)
    EXECUTE FUNCTION fn_service_changes_after_update();

-- ============================================================================
-- 2. NADIE SE LLEVA TODO (RF-PED-01.23)
-- ============================================================================
-- De 10, una persona lleva hasta 6. Quedan 4, que son el 100 % para la siguiente. Rige para todos y con cualquier medio de pago, y
-- cuenta lo que esa persona ya tiene por retirar: si no, en tres pedidos se llevaría los 10. Se redondea hacia arriba, porque si no la
-- última unidad no se vendería nunca. Los premios no cuentan. Los topes de las cuentas nuevas y de los invitados siguen igual.
DROP FUNCTION fn_unpaid_limits(uuid, uuid, uuid);
-- Además se llama por cada línea de cada pedido, así que cuenta de una sola vez lo de esa persona, no mira los pedidos de los demás si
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

CREATE OR REPLACE FUNCTION fn_reservable_units(p_cart_id uuid) RETURNS TABLE (product_id uuid, units int)
LANGUAGE sql STABLE SECURITY DEFINER AS $$
  SELECT l.product_id, LEAST(l.stock, l.account_left, l.shared_left, l.guest_left, l.person_left)
    FROM fn_unpaid_limits(fn_app_user_id(), p_cart_id) l
$$;

-- Los topes de lo que no está pagado siguen siendo solo para eso; el de cada persona es para todo pedido.
CREATE OR REPLACE FUNCTION fn_order_items_unpaid_guard() RETURNS trigger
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

-- ============================================================================
-- 3. CAMBIAR UNA CAPTURA EQUIVOCADA (RF-PAG-01.21)
-- ============================================================================
-- Una sola vez y en los primeros minutos, mientras el pedido siga por validar. También sirve para corregir solo el número. La anterior se
-- borra de Cloudinary enseguida; si no responde, queda anotada y se reintenta cada minuto. Su huella se libera: esa imagen pudo ser la de
-- otro pedido suyo.
CREATE FUNCTION fn_receipt_can_change(o orders) RETURNS boolean
LANGUAGE sql STABLE
RETURN COALESCE(o.status = 'PENDING_VERIFICATION' AND o.receipt_retry_until > now(), FALSE);

CREATE OR REPLACE FUNCTION fn_receipt_accepted(o orders, p_receipt_sha256 text) RETURNS boolean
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

DROP FUNCTION fn_submit_deuna_receipt(text, text, text, uuid, text);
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

CREATE INDEX idx_orders_discarded_receipt ON orders (id) WHERE discarded_receipt_url IS NOT NULL;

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

-- Las mismas que ve en la cola: la que todavía se puede cambiar no espera a nadie.
CREATE OR REPLACE FUNCTION fn_receipts_waiting() RETURNS TABLE (waiting int, oldest_minutes int, urgent int)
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

DROP FUNCTION fn_guest_order(text);
CREATE FUNCTION fn_guest_order(p_qr_token text)
RETURNS TABLE (order_code varchar, status order_status_enum, cancel_reason cancel_reason_enum, total_amount numeric,
               pickup_code varchar, service_date date, slot_name varchar, start_time time, end_time time,
               location_name varchar, cart_name varchar, pickup_until timestamptz, refunded_at timestamptz, items_summary text,
               claim_until timestamptz, claim_status receipt_claim_status_enum, claim_answer varchar,
               receipt_due_at timestamptz, receipt_sent boolean, receipt_retry_until timestamptz)
LANGUAGE sql STABLE SECURITY DEFINER AS $$
  SELECT o.order_code, o.status, o.cancel_reason, o.total_amount, o.pickup_code, o.service_date,
         s.slot_name, s.start_time, s.end_time, l.name, c.name, o.pickup_until, o.refunded_at,
         (SELECT string_agg(oi.quantity || 'x ' || oi.product_name, ', ' ORDER BY oi.product_name)
            FROM order_items oi WHERE oi.order_id = o.id),
         CASE WHEN rc.id IS NULL THEN fn_receipt_claim_until(o) END, rc.status, rc.answer,
         CASE WHEN fn_awaits_receipt(o) THEN o.receipt_due_at END, o.receipt_sha256 IS NOT NULL,
         CASE WHEN fn_receipt_can_change(o) THEN o.receipt_retry_until END
    FROM orders o JOIN schedules s ON s.id = o.schedule_id JOIN locations l ON l.id = o.location_id JOIN carts c ON c.id = o.cart_id
    LEFT JOIN receipt_claims rc ON rc.order_id = o.id
   WHERE o.user_id IS NULL AND o.qr_token = trim(p_qr_token)
$$;

-- ============================================================================
-- 4. TODA COMPRA SE ENTREGA CON SU CÓDIGO (RF-DSP-01.11, RN-71)
-- ============================================================================
-- También en efectivo: así nadie recibe, ni suma puntos y monedas, por el pedido de otro. La cédula solo sirve para encontrarlo. Sin código
-- lo entrega únicamente un administrador, y queda en la bitácora.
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

-- ============================================================================
-- 5. UNA VALIDACIÓN EQUIVOCADA AVISA Y SE CORRIGE (RF-PAG-01.22, RF-PAG-01.23)
-- ============================================================================
-- Avisa con AP021 si el número no es el que escribió ese cliente, o si otro pedido dice ese mismo: hay que confirmarlo. Uno ya validado
-- en otro pedido se sigue rechazando siempre (uq_orders_deuna_reference).
DROP FUNCTION fn_validate_deuna_payment(uuid, text);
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
    IF fn_receipt_can_change(o) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP001', MESSAGE = format('El cliente del pedido %s todavía puede cambiar su captura: espera un momento', o.order_code);
    END IF;
    -- Un comprobante falso marca la cuenta y además devuelve stock: la cuenta va antes (8.6).
    PERFORM fn_lock_accounts(ARRAY[o.user_id]);
    UPDATE orders SET status = 'CANCELLED', cancel_reason = 'INVALID_RECEIPT', receipt_is_fake = COALESCE(p_fake, TRUE) WHERE id = p_order_id;
    RETURN fn_order_ticket(p_order_id);
END $$;

-- Con p_reference, el pago sí era suyo y solo cambia el número. Sin él, el dinero era de otro: el pedido vuelve a la cola, con una hora
-- por lo menos para resolverlo, y uno ya anulado deja de figurar como pagado. Lo que ya se entregó no vuelve: solo se corrige su número.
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

-- Permite lo anterior y nada más: cambiar una vez la captura a tiempo, y que un administrador corrija una validación.
CREATE OR REPLACE FUNCTION fn_orders_before_update() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_pending boolean := OLD.status IN ('PENDING_VERIFICATION', 'PENDING_CASH');
    v_final   boolean := OLD.status IN ('DELIVERED', 'CANCELLED', 'ABANDONED');
    v_actor   uuid    := fn_app_user_id();
    v_staff   boolean;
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
        -- Con el turno empezado cuenta como no retirarlo, salvo que el carrito no haya atendido o no hubiera nada guardado.
        IF OLD.payment_method = 'CASH' AND NEW.total_amount > 0 AND NEW.cancelled_by = NEW.user_id AND now() > OLD.free_cancel_until
            AND EXISTS (SELECT 1 FROM cash_sessions cs WHERE cs.schedule_id = NEW.schedule_id AND cs.service_date = NEW.service_date)
            AND EXISTS (SELECT 1 FROM order_items oi JOIN products p ON p.id = oi.product_id
                         WHERE oi.order_id = NEW.id AND (p.type = 'PHYSICAL' OR p.max_supply IS NOT NULL)) THEN
            NEW.late_cancelled_at := NEW.cancelled_at;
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

-- ============================================================================
-- 6. EL PIN TAMBIÉN PARA REGALAR, Y CAJAS OLVIDADAS (RF-AUT-02.13, RF-TUR-02.9)
-- ============================================================================
-- Un producto, el Pase, unos giros o los puntos del ranking valen dinero: con un panel abierto se podían regalar sin PIN.
CREATE OR REPLACE FUNCTION fn_admin_grant_reward(p_user_id uuid, p_product_id uuid, p_quantity int, p_note text,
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

CREATE OR REPLACE FUNCTION fn_admin_grant_pass(p_user_id uuid, p_note text) RETURNS boolean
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

CREATE OR REPLACE FUNCTION fn_admin_wallet_adjust(p_user_id uuid, p_currency wallet_currency_enum, p_delta int, p_note text,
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

UPDATE app_settings SET description = 'Minutos desde el ingreso en esta sesión para crear el primer PIN o unir Google y, junto con el PIN del administrador, para los cambios delicados: parámetros sensibles, personal, monedas, regalos, corregir un pago validado y eliminar una cuenta'
 WHERE key = 'recent_login_minutes';

-- Una caja que nadie cerró ya no vende al día siguiente: mezclaría el dinero de dos días.
CREATE OR REPLACE FUNCTION fn_register_direct_sale(p_session_id uuid, p_items jsonb, p_request_key text) RETURNS SETOF direct_sales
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

-- Las que siguen abiertas una hora después de su turno, para avisar.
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

-- ============================================================================
-- 7. LA COLA DEL ADMINISTRADOR, IGUAL DE RÁPIDA CON AÑOS DE HISTORIA (RNF-REN-06)
-- ============================================================================
-- Buscar si un número se repite recorría todos los pedidos por cada captura: con RLS, PostgreSQL no usa un índice cuya función no está
-- marcada como segura. Dentro de una función del propietario sí lo usa. El índice va completo: con uno parcial no se guarda cuántos valores
-- distintos hay, y con una mala estimación tampoco lo elige.
DROP INDEX idx_orders_claimed_reference;
CREATE INDEX idx_orders_claimed_reference ON orders (fn_reference_key(claimed_reference));

CREATE FUNCTION fn_admin_reference_repeated(p_order_id uuid, p_reference text) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
BEGIN
    RETURN EXISTS (SELECT 1 FROM orders x WHERE x.id <> p_order_id AND fn_reference_key(x.claimed_reference) = fn_reference_key(p_reference))
        OR EXISTS (SELECT 1 FROM orders x WHERE x.id <> p_order_id AND fn_reference_key(x.deuna_reference) = fn_reference_key(p_reference));
END $$;

CREATE OR REPLACE VIEW vw_admin_pending_verifications AS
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

CREATE OR REPLACE VIEW vw_admin_pending_refunds AS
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

-- Agrega si se anuló tarde, que es una falta, y si se corrigió su validación.
CREATE OR REPLACE VIEW vw_admin_orders_audit AS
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

-- Con muchos pedidos por retirar, el panel del vendedor leía las líneas de toda la historia para saber cuáles son solo digitales. Ahora lee
-- solo las de esos pedidos, y una vez. Muestra lo mismo.
CREATE OR REPLACE VIEW vw_vendor_active_orders AS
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
