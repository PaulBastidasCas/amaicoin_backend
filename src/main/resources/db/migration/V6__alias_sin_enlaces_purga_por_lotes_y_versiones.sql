-- El alias, que es lo que más ven los demás, aceptaba enlaces; la purga de cada noche borraba todo de una vez y, con muchos
-- intentos de ingreso acumulados, pasaba de los 5 s que tiene el backend y no volvía a terminar nunca; y dos administradores
-- podían pisarse los cambios de una escuela, un carrito, una franja o una promoción.

-- ============================================================================
-- 1. NOMBRES A LA VISTA DE TODOS (RF-AUT-01.5, RF-PRI-01.6)
-- ============================================================================
-- Un alias con un enlace o un teléfono se quita: vuelve a salir «Nombre I.». Del nombre, que pudo llegar de Google, se
-- quitan solo los signos que forman un enlace.
UPDATE users SET display_name = NULL
 WHERE display_name ~ '[/:@\\<>]|\.\S|(\d\D*){5}';
UPDATE users SET full_name = COALESCE(NULLIF(trim(regexp_replace(full_name, '([/:@\\<>]|\.(?=\S)|\s)+', ' ', 'g')), ''), 'Usuario')
 WHERE anonymized_at IS NULL AND full_name ~ '[/:@\\<>]|\.\S';

-- Es la segunda barrera: Java revisa además las letras y las palabras reservadas, y explica qué está mal (PublicName).
ALTER TABLE users ADD CONSTRAINT chk_users_display_name CHECK (display_name !~ '[/:@\\<>]|\.\S|(\d\D*){5}');

-- ============================================================================
-- 2. PURGA DE CADA NOCHE, POR LOTES (RF-AUT-01.12, RNF-PRV-06)
-- ============================================================================
-- El backend las llama hasta que devuelven menos de p_limit. Cada llamada es su propia transacción, así que lo borrado queda
-- borrado aunque la siguiente falle. Van por separado: que una se atrase no detiene a la otra.
DROP PROCEDURE sp_purge_security_data();

-- Sesiones, intentos de ingreso y enlaces viejos. Devuelve cuántas filas borró de la tabla que más tenía.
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
-- 3. EDICIONES SIMULTÁNEAS (RNF-INT-09)
-- ============================================================================
-- Como en products y games: la versión sube con cada cambio, y quien guarda sobre una vieja recibe 409.
ALTER TABLE locations  ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE carts      ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE schedules  ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE promotions ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
COMMENT ON COLUMN locations.version  IS 'Versión para el bloqueo optimista: sube con cada cambio';
COMMENT ON COLUMN carts.version      IS 'Versión para el bloqueo optimista: sube con cada cambio';
COMMENT ON COLUMN schedules.version  IS 'Versión para el bloqueo optimista: sube con cada cambio';
COMMENT ON COLUMN promotions.version IS 'Versión para el bloqueo optimista: sube con cada cambio';

DROP TRIGGER trg_90_locations_touch  ON locations;
DROP TRIGGER trg_90_carts_touch      ON carts;
DROP TRIGGER trg_90_schedules_touch  ON schedules;
DROP TRIGGER trg_90_promotions_touch ON promotions;
CREATE TRIGGER trg_90_locations_touch  BEFORE UPDATE ON locations  FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();
CREATE TRIGGER trg_90_carts_touch      BEFORE UPDATE ON carts      FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();
CREATE TRIGGER trg_90_schedules_touch  BEFORE UPDATE ON schedules  FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();
CREATE TRIGGER trg_90_promotions_touch BEFORE UPDATE ON promotions FOR EACH ROW EXECUTE FUNCTION fn_touch_versioned();
