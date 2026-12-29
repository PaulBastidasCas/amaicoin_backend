-- Jugar era gratis desde el registro: quien abría varias cuentas cobraba en cada una los premios y el podio de la
-- semana sin haber comprado nunca. Ahora los juegos se abren con la primera compra pagada con dinero.

INSERT INTO app_settings (key, value, value_type, is_sensitive, description) VALUES
    ('games_require_purchase', 'true', 'BOOL', TRUE, 'Si para jugar hay que haber retirado antes una compra pagada en efectivo o por transferencia. No cuentan las pagadas con TiendaCoin ni los premios');

-- ============================================================================
-- LA PRIMERA COMPRA ABRE LOS JUEGOS (RF-GAM-06.12, RN-70)
-- ============================================================================
-- ¿Le falta esa compra a este estudiante? La misma condición que ya usan los referidos y los cupos sin pagar: un
-- pedido entregado, en efectivo o por DeUna, de más de 0. Lo digital pagado por transferencia se entrega al validar el
-- comprobante, así que unos corazones o el Pase también sirven como primera compra.
CREATE FUNCTION fn_games_need_purchase(p_user_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY DEFINER AS $$
BEGIN
    PERFORM fn_assert_self(p_user_id);
    RETURN fn_setting_bool('games_require_purchase') AND NOT fn_has_money_purchase(p_user_id);
END $$;

-- Igual que en V1, y además exige esa primera compra. Solo al empezar: una partida en curso se termina igual.
CREATE OR REPLACE FUNCTION fn_game_start(p_user_id uuid, p_game_code text, p_level game_level_enum DEFAULT NULL) RETURNS game_sessions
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
