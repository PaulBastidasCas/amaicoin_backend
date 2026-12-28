package ec.amaicoin.economy.referral.infrastructure;

import java.util.UUID;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Los premios salen del libro de monedas del propio estudiante: a quiénes invitó no lo puede ver. */
@Component
public class ReferralReader {

    private static final String CONSULTA = """
            SELECT u.referral_code, fn_setting_bool('referral_enabled') AS enabled,
                   fn_setting_numeric('referral_bonus_tc') AS bonus_tc,
                   fn_setting_numeric('referral_min_order_usd') AS min_order_usd,
                   CASE WHEN fn_setting_bool('referral_enabled') AND u.referred_by IS NULL AND l.hasta >= now()
                             AND NOT EXISTS (SELECT 1 FROM orders o
                                              WHERE o.user_id = u.id AND o.status = 'DELIVERED' AND o.total_amount > 0
                                                AND o.payment_method IN ('CASH', 'DEUNA')) THEN l.hasta END AS enter_code_until,
                   p.public_name AS invited_by, u.referral_rewarded_at IS NOT NULL AS welcome_bonus_paid,
                   c.este_mes AS rewards_this_month, fn_setting_int('referral_max_per_month') AS max_rewards_per_month,
                   c.total AS total_earned_tc
              FROM users u
             CROSS JOIN LATERAL (
                   SELECT u.created_at + make_interval(days => fn_setting_int('referral_window_days')) AS hasta) l
              LEFT JOIN vw_public_profiles p ON p.user_id = u.referred_by
             CROSS JOIN LATERAL (
                   SELECT count(*) FILTER (WHERE m.idempotency_key LIKE 'REFERRAL:%:REFERRER'
                              AND m.created_at >= fn_local_midnight(fn_month_start(fn_local_today())))::int AS este_mes,
                          COALESCE(sum(m.amount), 0) AS total
                     FROM coin_ledger m WHERE m.user_id = u.id AND m.reason = 'REFERRAL_BONUS') c
             WHERE u.id = ?""";

    private final JdbcTemplate jdbc;

    public ReferralReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public ReferralInfo read(UUID userId) {
        return jdbc.queryForObject(CONSULTA, DataClassRowMapper.newInstance(ReferralInfo.class), userId);
    }
}
