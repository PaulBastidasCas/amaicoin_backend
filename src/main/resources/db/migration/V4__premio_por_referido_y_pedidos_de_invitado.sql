-- El premio por referido se paga dos veces y se controlaba una sola, y un invitado podía apartar todo el stock.

-- 1. Premio por referido (RF-MON-10.5). Lo cobran quien invita y el invitado: la regla cuenta los dos. Es la misma
--    función de V1; solo cambian esa comparación y su mensaje.
CREATE OR REPLACE FUNCTION fn_app_settings_guard() RETURNS trigger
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

-- El valor inicial, 0,50 TC a cada uno, devolvía 1,10 USD por una compra de 2,00. Si el que rige ya no cumple, baja a
-- 0,25 TC, o a lo que admita la compra mínima. Lo ya pagado no cambia.
UPDATE app_settings b
   SET value = trim_scale(LEAST(0.25, trunc(m.value::numeric / 4 / u.value::numeric, 2)))::text
  FROM app_settings m, app_settings u
 WHERE b.key = 'referral_bonus_tc' AND m.key = 'referral_min_order_usd' AND u.key = 'store_coin_usd_value'
   AND b.value::numeric * 2 * u.value::numeric > m.value::numeric / 2;
UPDATE app_settings
   SET description = 'TiendaCoin para cada uno, quien invita y el invitado. Los dos juntos no superan la mitad de la compra mínima'
 WHERE key = 'referral_bonus_tc';

-- 2. Pedidos de invitado (RF-PED-02.7). No hay cuenta que suspender y la captura puede ser inventada: hasta que un
--    administrador la valide, entre todos los invitados apartan solo una parte de cada producto de un carrito.
INSERT INTO app_settings (key, value, value_type, min_value, max_value, is_sensitive, description) VALUES
    ('guest_orders_enabled', 'true', 'BOOL', NULL, NULL, TRUE, 'Si se puede pedir sin cuenta. Apagado, los pedidos de invitado ya hechos siguen su curso'),
    ('guest_stock_pct',      '30',   'INT',  1,    100,  TRUE, '% del stock de cada producto de un carrito que pueden apartar, entre todos, los invitados con el pago sin validar');

CREATE FUNCTION fn_orders_guest_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NOT fn_setting_bool('guest_orders_enabled') THEN
        RAISE EXCEPTION USING ERRCODE = 'AP014', MESSAGE = 'Por ahora solo se pide con una cuenta: ingresa o regístrate';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_05_orders_guest_guard
    BEFORE INSERT ON orders
    FOR EACH ROW WHEN (NEW.user_id IS NULL)
    EXECUTE FUNCTION fn_orders_guest_guard();

-- Va antes que trg_order_items_before_insert, que descuenta el stock. Bloquea la misma fila que él, así que no agrega
-- otro orden de bloqueo y dos invitados a la vez no pasan juntos el tope.
CREATE FUNCTION fn_order_items_guest_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_cart  uuid;
    v_stock int;                                         -- lo que queda, ya sin lo apartado
    v_held  int;                                         -- lo que apartaron invitados sin validar, con este pedido
BEGIN
    SELECT cart_id INTO v_cart FROM orders WHERE id = NEW.order_id AND user_id IS NULL;
    IF v_cart IS NULL THEN
        RETURN NEW;                                      -- tiene cuenta, o le falta el horario y lo dice el siguiente
    END IF;
    SELECT stock INTO v_stock FROM cart_inventory WHERE cart_id = v_cart AND product_id = NEW.product_id FOR UPDATE;
    IF NOT FOUND OR v_stock < NEW.quantity THEN
        RETURN NEW;                                      -- no hay tantos: AP008, como a cualquiera
    END IF;
    SELECT COALESCE(SUM(oi.quantity), 0) INTO v_held
      FROM orders o JOIN order_items oi ON oi.order_id = o.id
     WHERE o.status = 'PENDING_VERIFICATION' AND o.user_id IS NULL AND o.cart_id = v_cart AND oi.product_id = NEW.product_id;
    IF v_held + NEW.quantity > ceil((v_stock + v_held) * fn_setting_int('guest_stock_pct') / 100.0) THEN
        RAISE EXCEPTION USING ERRCODE = 'AP013',
            MESSAGE = format('Sin una cuenta no se pueden apartar más unidades de "%s" por ahora: pide menos o ingresa',
                             (SELECT name FROM products WHERE id = NEW.product_id));
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_05_order_items_guest_guard
    BEFORE INSERT ON order_items
    FOR EACH ROW EXECUTE FUNCTION fn_order_items_guest_guard();
