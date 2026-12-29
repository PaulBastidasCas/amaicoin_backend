-- A dónde transfiere quien paga con DeUna, y la imagen propia de cada producto de una promoción.

-- 1. La PWA muestra estos datos antes de pedir la captura (RF-PAG-01.13). El administrador los escribe en el panel;
--    mientras falten el celular y el QR, la PWA no ofrece ese medio de pago.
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

INSERT INTO app_settings (key, value, value_type, is_sensitive, description) VALUES
    ('deuna_account_name', '', 'TEXT', TRUE, 'Nombre que ve en DeUna quien transfiere, para comprobar que es la cuenta correcta'),
    ('deuna_phone',        '', 'TEXT', TRUE, 'Celular de la cuenta DeUna que recibe los pagos'),
    ('deuna_qr_url',       '', 'TEXT', TRUE, 'Imagen del QR de cobro de DeUna (dirección https)');

-- 2. La imagen de la promoción tapaba la de sus productos. Ahora van las dos, cada una en su columna.
DROP FUNCTION fn_get_promotions(timestamptz);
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
