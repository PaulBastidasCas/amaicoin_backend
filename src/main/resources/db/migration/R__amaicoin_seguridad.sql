-- ============================================================================
--  AMAICOIN · R: SEGURIDAD (sección 19, repetible)
--  Archivo generado desde schema.sql, que es la fuente: no lo edites aquí.
--  Huella de las migraciones V: f5ebd50bc04ff37c69fb8c693567ff166bf65375caae9a0eb523a277b6711fd2
-- ============================================================================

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
