package ec.amaicoin.security.privacy.infrastructure;

import java.util.UUID;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Cuenta lo mismo que revisa {@code fn_anonymize_user}, para mostrarlo antes de decidir. */
@Component
public class PendingMattersReader {

    private static final String CONSULTA = """
            SELECT (SELECT count(*) FROM orders o WHERE o.user_id = u.id AND o.payment_method = 'DEUNA'
                       AND (o.status IN ('PENDING_VERIFICATION', 'VERIFIED') OR fn_refund_pending(o))) AS deuna_orders,
                   (SELECT count(*) FROM receipt_claims c JOIN orders o ON o.id = c.order_id
                     WHERE o.user_id = u.id AND c.status = 'OPEN') AS open_claims,
                   (SELECT count(*) FROM orders o WHERE o.user_id = u.id AND o.payment_method <> 'DEUNA'
                       AND o.status IN ('PENDING_CASH', 'VERIFIED')) AS open_orders,
                   (SELECT count(*) FROM user_rewards r WHERE r.user_id = u.id AND r.status = 'AVAILABLE') AS rewards_to_expire,
                   COALESCE((SELECT b.balance FROM coin_balances b WHERE b.user_id = u.id), 0) AS store_coin_balance
              FROM users u WHERE u.id = ?""";

    private final JdbcTemplate jdbc;

    public PendingMattersReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public PendingMatters read(UUID userId) {
        return jdbc.queryForObject(CONSULTA, DataClassRowMapper.newInstance(PendingMatters.class), userId);
    }
}
