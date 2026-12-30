-- ============================================================================
--  AMAICOIN · CONSULTAS QUE EJECUTA JAVA (NamedParameterJdbcTemplate o JdbcClient)
-- ============================================================================
--  No crean nada en la base. Van en src/main/resources/reports/ y se ejecutan dentro de
--  una transacción con el actor declarado: por RLS, solo un ADMIN ve los datos de
--  todos. Cada bloque empieza con "-- name:" para cargarlo por su nombre.
-- ============================================================================

-- name: flujo_dinero
-- Dinero que entra y dinero que se devuelve, por día local (RF-MON-08.4). El efectivo entra al
-- entregar; una transferencia, el día en que el ADMIN la confirma, se entregue o no. Así, un pago
-- devuelto suma y resta lo mismo. VENTA_DIGITAL son prendas, personajes, corazones y cambios de
-- personaje. VENTA_DIRECTA es lo vendido sin la app, registrado o declarado al
-- cerrar la caja; COBRO_SIN_VALIDAR, una transferencia que no llegó a validarse: entra el día en que un reclamo
-- la encontró o, si no hubo reclamo, el día en que se devolvió.
WITH ev AS (
    SELECT (CASE o.payment_method WHEN 'CASH' THEN o.dispatched_at ELSE o.validated_at END AT TIME ZONE fn_app_tz())::date AS business_date,
           CASE p.type WHEN 'PHYSICAL' THEN 'VENTA_BIENES' WHEN 'PASS' THEN 'VENTA_PASE' ELSE 'VENTA_DIGITAL' END AS concept,
           o.payment_method::text AS method, oi.line_total AS amount_usd, o.id AS op_id
      FROM orders o JOIN order_items oi ON oi.order_id = o.id JOIN products p ON p.id = oi.product_id
     WHERE oi.line_total > 0
       AND ((o.payment_method = 'CASH' AND o.status = 'DELIVERED') OR (o.payment_method = 'DEUNA' AND o.validated_at IS NOT NULL))
    UNION ALL
    SELECT (COALESCE(c.resolved_at, o.refunded_at) AT TIME ZONE fn_app_tz())::date, 'COBRO_SIN_VALIDAR', 'DEUNA', o.total_amount, o.id
      FROM orders o LEFT JOIN receipt_claims c ON c.order_id = o.id AND c.status = 'PAYMENT_FOUND'
     WHERE o.validated_at IS NULL AND (o.refund_method IN ('DEUNA', 'CASH') OR c.id IS NOT NULL)
    UNION ALL
    SELECT (o.refunded_at AT TIME ZONE fn_app_tz())::date, 'REEMBOLSO_PEDIDO',
           o.refund_method::text, -o.total_amount, o.id
      FROM orders o
     WHERE o.refund_method IN ('DEUNA', 'CASH')
    UNION ALL
    SELECT cs.service_date, 'VENTA_DIRECTA', 'CASH', cs.direct_sales_amount, cs.id
      FROM cash_sessions cs
     WHERE cs.closed_at IS NOT NULL AND cs.direct_sales_amount > 0
)
SELECT business_date, concept, method,
       count(DISTINCT op_id) AS operations, SUM(amount_usd) AS amount_usd
  FROM ev
 GROUP BY business_date, concept, method
 ORDER BY business_date DESC, concept;

-- name: rentabilidad_mensual
-- Rentabilidad por mes (RF-MON-08.5). net_cash_usd es el dinero de lo entregado: bienes, Pase y
-- ventas sin la app; lo cobrado y no entregado está en flujo_dinero. De las ventas sin la app solo entran
-- en el margen las registradas producto por producto: de las demás no se sabe qué se vendió.
WITH sales AS (
    SELECT fn_month_start((o.dispatched_at AT TIME ZONE fn_app_tz())::date) AS month,
           SUM(oi.line_total) FILTER (WHERE o.payment_method IN ('CASH', 'DEUNA')
                                        AND p.type <> 'PASS') AS goods_money,
           SUM(oi.line_total) FILTER (WHERE o.payment_method = 'STORE_COIN' AND p.type <> 'PASS') AS goods_store_coin,
           SUM(oi.line_total) FILTER (WHERE p.type = 'PASS') AS pass_sold,
           SUM(oi.line_total) FILTER (WHERE p.type = 'PASS' AND o.payment_method IN ('CASH', 'DEUNA')) AS pass_money,
           SUM(oi.quantity * oi.unit_cost) FILTER (WHERE p.type <> 'PASS') AS cost_of_goods,
           SUM(oi.line_total) FILTER (WHERE o.payment_method IN ('CASH', 'DEUNA') AND p.type NOT IN ('PHYSICAL', 'PASS')) AS digital_money,
           count(*) FILTER (WHERE oi.unit_cost IS NULL AND p.type = 'PHYSICAL') AS lines_without_cost
      FROM orders o JOIN order_items oi ON oi.order_id = o.id JOIN products p ON p.id = oi.product_id
     WHERE o.status = 'DELIVERED' AND o.refunded_at IS NULL
     GROUP BY 1
), coins AS (
    SELECT fn_month_start((created_at AT TIME ZONE fn_app_tz())::date) AS month,
           SUM(amount) FILTER (WHERE amount > 0 AND reason <> 'ORDER_PAYMENT_REFUND') AS issued,
           SUM(amount) FILTER (WHERE reason IN ('GAME_REWARD', 'GAME_RANKING')) AS game_issued,
           SUM(amount) FILTER (WHERE reason = 'REFERRAL_BONUS') AS referral_issued,
           -SUM(amount) FILTER (WHERE reason IN ('ORDER_PAYMENT', 'ORDER_PAYMENT_REFUND', 'CHARACTER_CHANGE')) AS spent,
           -SUM(amount) FILTER (WHERE reason = 'EXPIRED') AS expired
      FROM coin_ledger GROUP BY 1
), direct AS (
    SELECT fn_month_start(cs.service_date) AS month, SUM(cs.direct_sales_amount) AS direct_sales, SUM(d.revenue) AS registered, SUM(d.cost) AS cost
      FROM cash_sessions cs
     CROSS JOIN LATERAL (SELECT COALESCE(SUM(line_total), 0) AS revenue, COALESCE(SUM(quantity * unit_cost), 0) AS cost
                           FROM direct_sales WHERE cash_session_id = cs.id AND voided_at IS NULL) d
     WHERE cs.closed_at IS NOT NULL GROUP BY 1
), months AS (
    SELECT month FROM sales UNION SELECT month FROM coins UNION SELECT month FROM direct
)
SELECT m.month,
       COALESCE(s.goods_money, 0)      AS goods_sold_money_usd,
       COALESCE(s.goods_store_coin, 0) AS goods_sold_store_coin_usd,
       COALESCE(s.pass_sold, 0)        AS pass_sold_usd,
       COALESCE(s.cost_of_goods, 0)    AS cost_of_goods_usd,
       COALESCE(s.goods_money, 0) + COALESCE(s.goods_store_coin, 0) + COALESCE(s.pass_sold, 0)
           - COALESCE(s.cost_of_goods, 0) + COALESCE(d.registered - d.cost, 0) AS gross_margin_usd,
       COALESCE(s.lines_without_cost, 0) AS lines_without_cost,
       COALESCE(c.issued, 0)           AS store_coin_issued,
       COALESCE(c.game_issued, 0)      AS store_coin_game_issued,
       COALESCE(c.referral_issued, 0)  AS store_coin_referral_issued,
       COALESCE(c.spent, 0)            AS store_coin_spent,
       COALESCE(c.expired, 0)          AS store_coin_expired,
       COALESCE(d.direct_sales, 0)     AS direct_sales_usd,
       COALESCE(d.registered, 0)       AS direct_registered_usd,          -- de ellas, las registradas producto por producto
       COALESCE(d.cost, 0)             AS direct_cost_usd,
       COALESCE(s.goods_money, 0) + COALESCE(s.pass_money, 0) + COALESCE(d.direct_sales, 0) AS net_cash_usd,
       COALESCE(s.digital_money, 0)    AS digital_sold_money_usd          -- ya incluido en goods_sold_money_usd
  FROM months m
  LEFT JOIN sales s ON s.month = m.month
  LEFT JOIN coins c ON c.month = m.month
  LEFT JOIN direct d ON d.month = m.month
 ORDER BY m.month DESC;

-- name: simulador_economico
-- Costo de la fidelización con los parámetros vigentes (RF-MON-08.6). Parámetros con ":".
WITH p AS (            -- supuestos que ajusta el negocio
    SELECT CAST(:ventas AS numeric)              AS ventas,         -- ventas de productos del mes (USD)
           CAST(:margen_pct AS numeric)          AS margen_pct,     -- margen bruto (p. ej. 40)
           CAST(:no_usado_pct AS numeric)        AS no_usado_pct,   -- % de TC que vence o no se usa (20)
           CAST(:tc_extra AS numeric)            AS tc_extra,       -- TC del juego, los rankings y los códigos
           CAST(:miembros AS numeric)            AS miembros,       -- estudiantes con el Pase
           CAST(:ventas_miembros_pct AS numeric) AS ventas_miembros_pct,
           CAST(:referidos AS numeric)           AS referidos,      -- referidos premiados en el mes
           fn_setting_numeric('store_coin_usd_value') AS valor
), a AS (
    SELECT p.*, 1 - margen_pct / 100 AS costo_ratio, ventas * margen_pct / 100 AS margen,
           miembros * COALESCE((SELECT min(price) / fn_setting_int('pass_season_months') FROM products WHERE type = 'PASS' AND is_active), 0) AS pase,
           (ventas * fn_setting_numeric('cashback_pct') / 100
            + ventas * ventas_miembros_pct / 100 * fn_setting_numeric('pass_cashback_bonus_pct') / 100) / valor
             + referidos * 2 * fn_setting_numeric('referral_bonus_tc') + tc_extra AS emitido
      FROM p
), b AS (
    SELECT a.*, emitido * (1 - no_usado_pct / 100) AS gastado,
           emitido * (1 - no_usado_pct / 100) * valor * costo_ratio AS costo
      FROM a
)
SELECT round(ventas, 2) AS ventas_usd, round(margen, 2) AS margen_bruto_usd, round(pase, 2) AS ingreso_pase_usd,
       round(emitido, 2) AS tc_emitido, round(gastado, 2) AS tc_gastado, round(emitido - gastado, 2) AS tc_no_usado,
       round(gastado * valor, 2) AS valor_entregado_usd, round(costo, 2) AS costo_fidelizacion_usd,
       round(margen + pase - costo, 2) AS margen_final_usd, round(100 * costo / NULLIF(ventas, 0), 2) AS costo_pct_ventas
  FROM b;

-- name: guardarrailes
-- Ocho reglas que mantienen la economía sana y lejos del juego de azar: OK, REVISAR o ALERTA (RF-MON-08.8).
WITH s AS (
    SELECT fn_setting_numeric('store_coin_usd_value') AS usd,
           2 * fn_setting_numeric('referral_bonus_tc') * fn_setting_numeric('store_coin_usd_value') AS ref_bonus,   -- lo cobran los dos
           fn_setting_numeric('referral_min_order_usd') AS ref_min,
           fn_setting_numeric('cashback_pct') + fn_setting_numeric('pass_cashback_bonus_pct') AS loyalty_pct,
           (SELECT 100 * (1 - SUM(oi.quantity * oi.unit_cost) / NULLIF(SUM(oi.line_total), 0))
              FROM orders o JOIN order_items oi ON oi.order_id = o.id JOIN products p ON p.id = oi.product_id
             WHERE o.status = 'DELIVERED' AND p.type = 'PHYSICAL' AND oi.unit_cost IS NOT NULL
               AND o.dispatched_at > now() - interval '90 days') AS margin_pct,
           fn_setting_bool('heart_sales_enabled') AS sells_hearts
), h AS (            -- lo que cuesta un corazón de cada juego
    SELECT g.code, min(COALESCE(p.coin_price * fn_setting_numeric('store_coin_usd_value'), p.price) / p.digital_amount) AS heart_usd
      FROM games g JOIN products p ON p.type = 'DIGITAL_HEART' AND p.is_active AND NOT p.is_exclusive AND (p.game_code = g.code OR p.game_code IS NULL)
     GROUP BY g.code
), j AS (            -- niveles de juegos encendidos que pagarían más de lo que cuestan los corazones que arriesgan
    SELECT string_agg(format('%s (%s): gana %s USD y arriesga %s USD', g.name, l.level, round(l.reward_tc * s.usd, 4),
                             round(h.heart_usd * l.round_hearts, 4)), '; ' ORDER BY g.sort_order, l.level) AS malos
      FROM games g JOIN game_levels l ON l.game_code = g.code JOIN h ON h.code = g.code CROSS JOIN s
     WHERE g.is_active AND l.reward_tc > 0 AND l.reward_tc * s.usd >= h.heart_usd * l.round_hearts
), z AS (            -- juegos encendidos que solo se podrían jugar pagando
    SELECT string_agg(name, ', ' ORDER BY sort_order) AS sin_gratis FROM games WHERE is_active AND daily_hearts = 0
), t AS (            -- la temporada en curso y, si no hay, la próxima
    SELECT format('%s, hasta el %s', name, to_char(ends_on, 'DD/MM/YYYY')) AS season FROM pass_seasons
     WHERE ends_on >= fn_local_today() ORDER BY starts_on LIMIT 1
), f AS (            -- marcos que ninguna temporada ha usado
    SELECT count(*) AS libres FROM products p
     WHERE p.avatar_slot = 'FRAME' AND p.is_active AND NOT EXISTS (SELECT 1 FROM pass_rewards r WHERE r.product_id = p.id)
), d AS (            -- desde cuándo se cuentan las compras y lo ganado jugando
    SELECT now() - make_interval(days => fn_setting_int('game_coin_spend_days')) AS desde
), g AS (            -- lo que pagan los juegos frente a lo que compraron los estudiantes con dinero, sin el Pase
    SELECT (SELECT COALESCE(SUM(c.amount), 0) FROM coin_ledger c WHERE c.reason = 'GAME_REWARD' AND c.created_at >= d.desde) * s.usd AS pagado,
           (SELECT COALESCE(SUM(oi.line_total), 0) FROM orders o JOIN order_items oi ON oi.order_id = o.id JOIN products p ON p.id = oi.product_id
             WHERE o.user_id IS NOT NULL AND o.status = 'DELIVERED' AND o.payment_method IN ('CASH', 'DEUNA') AND p.type <> 'PASS'
               AND o.dispatched_at >= d.desde) AS ventas
      FROM d, s
)
SELECT 1 AS rule_no, 'En ningún nivel una victoria paga más de lo que cuestan los corazones que arriesga' AS rule,
       COALESCE(malos, 'todos los juegos encendidos cumplen') AS current_value,
       CASE WHEN malos IS NOT NULL THEN 'ALERTA' ELSE 'OK' END AS status
  FROM j
UNION ALL
SELECT 2, 'Los dos premios por referido juntos no superan la mitad de la compra mínima',
       format('%s USD en monedas por una compra de %s USD', round(ref_bonus, 2), ref_min),
       CASE WHEN ref_bonus <= ref_min / 2 THEN 'OK' ELSE 'ALERTA' END FROM s
UNION ALL
SELECT 3, 'Fragmentos (base + Pase) por debajo de un cuarto del margen de 90 días',
       format('%s %% de fragmentos; margen %s', loyalty_pct, COALESCE(round(margin_pct, 1) || ' %', 'sin datos')),
       CASE WHEN margin_pct IS NULL THEN 'SIN DATOS' WHEN loyalty_pct <= margin_pct / 4 THEN 'OK' ELSE 'ALERTA' END FROM s
UNION ALL
SELECT 4, 'Salvaguardas legales en su valor seguro',
       (SELECT string_agg(key || '=' || value, ', ' ORDER BY key) FROM app_settings WHERE is_locked),
       CASE WHEN fn_setting_bool('spin_sales_enabled') THEN 'ALERTA' ELSE 'OK' END
UNION ALL
SELECT 5, 'Todo juego encendido da corazones gratis cada día: nadie necesita pagar para jugar',
       COALESCE('sin corazones gratis: ' || sin_gratis, CASE WHEN sells_hearts THEN 'cumple; los extra se venden por dinero' ELSE 'cumple; los extra, solo con TiendaCoin' END),
       CASE WHEN sin_gratis IS NOT NULL THEN 'ALERTA' ELSE 'OK' END FROM s, z
UNION ALL
SELECT 6, 'Hay una temporada del Pase en curso o programada',
       COALESCE((SELECT season FROM t), 'ninguna: dale fecha a la siguiente'), CASE WHEN EXISTS (SELECT 1 FROM t) THEN 'OK' ELSE 'REVISAR' END
UNION ALL
SELECT 7, 'Hay un marco sin usar para la siguiente temporada del Pase',
       format('%s marcos sin usar', libres), CASE WHEN libres = 0 THEN 'REVISAR' ELSE 'OK' END FROM f
UNION ALL
-- Puede pasar un poco del tope al terminar una temporada de clases: las compras salen de la cuenta antes que lo ganado con ellas.
SELECT 8, 'Los juegos devuelven a los estudiantes, como mucho, game_coin_spend_pct de lo que compran con dinero',
       format('%s USD en monedas por %s USD en compras de %s días; el tope es %s %%', round(pagado, 2), round(ventas, 2),
              fn_setting_int('game_coin_spend_days'), trim_scale(fn_setting_numeric('game_coin_spend_pct'))),
       CASE WHEN ventas = 0 THEN 'SIN DATOS'
            WHEN pagado <= ventas * fn_setting_numeric('game_coin_spend_pct') / 100 THEN 'OK'
            WHEN pagado <= ventas * fn_setting_numeric('game_coin_spend_pct') / 50 THEN 'REVISAR' ELSE 'ALERTA' END FROM g
 ORDER BY rule_no;

-- name: indicadores_mensuales
-- Compradores, pedidos, ticket medio, miembros, altas y referidos por mes (RF-MON-08.9).
WITH d AS (
    SELECT fn_month_start((o.dispatched_at AT TIME ZONE fn_app_tz())::date) AS month, o.*
      FROM orders o WHERE o.status = 'DELIVERED' AND o.refunded_at IS NULL
)
SELECT d.month,
       count(DISTINCT d.user_id) AS active_buyers,
       count(*) AS orders_delivered,
       round(avg(d.total_amount) FILTER (WHERE d.payment_method IN ('CASH', 'DEUNA')), 2) AS avg_money_ticket_usd,
       round(avg(d.total_amount) FILTER (WHERE d.payment_method = 'STORE_COIN'), 2) AS avg_store_coin_ticket_usd,
       round(100.0 * count(*) FILTER (WHERE d.payment_method = 'STORE_COIN') / count(*), 1) AS store_coin_orders_pct,
       (SELECT count(DISTINCT m.user_id) FROM user_pass_progress m JOIN pass_seasons t ON t.id = m.season_id
         WHERE m.premium_at < fn_local_midnight((d.month + interval '1 month')::date)
           AND t.starts_on < (d.month + interval '1 month')::date AND t.ends_on >= d.month) AS members,
       (SELECT count(*) FROM users u WHERE u.created_at >= fn_local_midnight(d.month)
           AND u.created_at < fn_local_midnight((d.month + interval '1 month')::date)) AS new_users,
       (SELECT count(*) FROM users u WHERE u.referral_rewarded_at >= fn_local_midnight(d.month)
           AND u.referral_rewarded_at < fn_local_midnight((d.month + interval '1 month')::date)) AS referrals_rewarded
  FROM d
 GROUP BY d.month
 ORDER BY d.month DESC;

-- name: resumen_juegos
-- Uso de cada nivel de cada juego en los últimos :dias días, para calibrar sus reglas (RF-GAM-07.7).
-- win_pct dice si está bien puesto: si casi todos ganan, es demasiado fácil; si casi nadie, demasiado
-- difícil. hearts_lost son los corazones que se perdieron de verdad.
SELECT g.code AS game_code, g.name AS game_name, l.level, g.is_active,
       count(s.id) AS sessions, count(DISTINCT s.user_id) AS players,
       count(*) FILTER (WHERE s.won) AS won,
       count(*) FILTER (WHERE s.status = 'FINISHED' AND NOT s.won) AS lost,
       count(*) FILTER (WHERE s.status = 'ABANDONED') AS abandoned,
       count(*) FILTER (WHERE s.status = 'EXPIRED') AS expired,
       count(*) FILTER (WHERE s.flagged) AS flagged,
       count(*) FILTER (WHERE s.voided_at IS NOT NULL) AS voided,
       round(100.0 * count(*) FILTER (WHERE s.won) / NULLIF(count(*) FILTER (WHERE s.status <> 'STARTED'), 0), 1) AS win_pct,
       round(avg(extract(epoch FROM s.finished_at - s.started_at)) FILTER (WHERE s.status = 'FINISHED')) AS avg_seconds,
       round(avg(s.score) FILTER (WHERE s.status = 'FINISHED' AND NOT s.flagged)) AS avg_score,
       max(s.score) FILTER (WHERE s.status = 'FINISHED' AND NOT s.flagged AND s.voided_at IS NULL) AS best_score,
       COALESCE(sum(s.reward_store_coin), 0) AS store_coin_paid,
       COALESCE(sum(s.round_hearts) FILTER (WHERE s.status <> 'STARTED' AND COALESCE(s.hearts_left, 0) = 0), 0) AS hearts_lost,
       count(s.unlocked_level) AS level_ups, count(s.bonus_product_id) AS bonus_prizes
  FROM games g
  JOIN game_levels l ON l.game_code = g.code
  LEFT JOIN game_sessions s ON s.game_code = g.code AND s.level = l.level AND s.started_at > now() - make_interval(days => CAST(:dias AS int))
 GROUP BY g.code, g.name, g.is_active, g.sort_order, l.level
 ORDER BY g.sort_order, l.level;

-- name: partidas_por_revisar
-- Partidas de los últimos :dias días marcadas por puntaje imposible o que rozan el límite creíble
-- (90 % o más). Conviene mirarla antes del cierre del domingo: fn_admin_void_game_session saca
-- del ranking las que tengan trampa (RF-GAM-07.8).
SELECT s.id AS session_id, g.name AS game_name, u.full_name, u.email, s.score,
       round(extract(epoch FROM s.finished_at - s.started_at)) AS seconds,
       round(100.0 * GREATEST(s.score::numeric / s.max_score,
                              s.score / (GREATEST(extract(epoch FROM s.finished_at - s.started_at), 0.001) * s.max_score_per_second)), 1) AS limit_pct,
       s.flagged, s.reward_store_coin, s.details, s.finished_at, s.level, s.won
  FROM game_sessions s JOIN games g ON g.code = s.game_code JOIN users u ON u.id = s.user_id
 WHERE s.status = 'FINISHED' AND s.voided_at IS NULL AND s.score > 0
   AND s.finished_at > now() - make_interval(days => CAST(:dias AS int))
   AND (s.flagged OR s.score >= 0.9 * s.max_score
        OR s.score >= 0.9 * extract(epoch FROM s.finished_at - s.started_at) * s.max_score_per_second)
 ORDER BY limit_pct DESC, s.finished_at;

-- name: jugadores_por_revisar
-- Quien gana demasiado para ser verdad: 95 % o más en el nivel medio o difícil, con 20 partidas o más
-- en los últimos :dias días. Quién ganó lo dice la PWA, así que un tramposo se nota por su constancia.
-- Con fn_admin_reset_game_progress el ADMIN lo devuelve al nivel fácil (RF-GAM-07.10).
SELECT u.id AS user_id, u.full_name, u.email, g.name AS game_name, s.level,
       count(*) AS sessions, count(*) FILTER (WHERE s.won) AS won,
       round(100.0 * count(*) FILTER (WHERE s.won) / count(*), 1) AS win_pct,
       sum(s.reward_store_coin) AS store_coin_paid, count(s.bonus_product_id) AS bonus_prizes
  FROM game_sessions s JOIN games g ON g.code = s.game_code JOIN users u ON u.id = s.user_id
 WHERE s.status <> 'STARTED' AND s.level <> 'EASY' AND s.started_at > now() - make_interval(days => CAST(:dias AS int))
 GROUP BY u.id, u.full_name, u.email, g.name, s.level
HAVING count(*) >= 20 AND count(*) FILTER (WHERE s.won) >= 0.95 * count(*)
 ORDER BY won DESC, u.full_name;

-- name: avatar_por_capas
-- Avatar de uno o varios estudiantes en orden de capas, de atrás hacia adelante (RF-AVA-01.7).
-- :usuarios es un arreglo de PostgreSQL con sus id: {id1,id2}.
SELECT u.user_id, s.code AS slot, s.name AS slot_name, s.max_items, s.sort_order,
       COALESCE(array_agg(p.avatar_asset_key ORDER BY e.equipped_at) FILTER (WHERE p.id IS NOT NULL),
                CASE WHEN s.default_asset_key IS NULL THEN ARRAY[]::varchar[] ELSE ARRAY[s.default_asset_key] END) AS assets
  FROM unnest(CAST(:usuarios AS uuid[])) AS u (user_id)
 CROSS JOIN avatar_slots s
  LEFT JOIN user_avatar_equipped e ON e.slot = s.code AND e.user_id = u.user_id
  LEFT JOIN products p ON p.id = e.product_id
 WHERE s.is_active
 GROUP BY u.user_id, s.code
 ORDER BY u.user_id, s.sort_order, s.code;

-- name: avance_pase
-- Hasta qué nivel llegan los estudiantes en la temporada :temporada (su número), con y sin el Pase
-- comprado, para calibrar sus misiones (RF-PAS-01.9).
WITH u AS (
    SELECT p.level, p.premium_at IS NOT NULL AS premium FROM user_pass_progress p JOIN pass_seasons s ON s.id = p.season_id
     WHERE s.number = CAST(:temporada AS int)
)
SELECT l.level, l.missions_required,
       count(*) FILTER (WHERE u.level >= l.level) AS reached,
       count(*) FILTER (WHERE u.level >= l.level AND u.premium) AS reached_premium,
       round(100.0 * count(*) FILTER (WHERE u.level >= l.level) / NULLIF(count(u.level), 0), 1) AS reached_pct
  FROM pass_seasons s
  JOIN pass_levels l ON l.season_id = s.id
  LEFT JOIN u ON TRUE
 WHERE s.number = CAST(:temporada AS int)
 GROUP BY l.level, l.missions_required
 ORDER BY l.level;

-- name: productos_vendidos
-- Lo vendido de cada producto en los últimos :dias días, por la app y sin ella, con su margen (RF-FIN-02.4).
WITH v AS (
    SELECT oi.product_id, oi.quantity AS app_units, 0 AS direct_units, oi.line_total AS revenue, oi.quantity * oi.unit_cost AS cost
      FROM orders o JOIN order_items oi ON oi.order_id = o.id
     WHERE o.status = 'DELIVERED' AND o.refunded_at IS NULL AND NOT oi.is_free_reward AND o.dispatched_at > now() - make_interval(days => CAST(:dias AS int))
    UNION ALL
    SELECT product_id, 0, quantity, line_total, quantity * unit_cost
      FROM direct_sales WHERE voided_at IS NULL AND created_at > now() - make_interval(days => CAST(:dias AS int))
)
SELECT p.name AS product_name, p.type AS product_type, SUM(v.app_units) AS app_units, SUM(v.direct_units) AS direct_units,
       SUM(v.revenue) AS revenue_usd, SUM(v.cost) AS cost_usd, SUM(v.revenue) - SUM(v.cost) AS margin_usd
  FROM v JOIN products p ON p.id = v.product_id
 GROUP BY p.id, p.name, p.type
 ORDER BY revenue_usd DESC, p.name;
