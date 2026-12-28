package ec.amaicoin.gamification.reward.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Los premios físicos de un estudiante: los que puede retirar, primero el que vence antes, y los de los últimos 90 días. */
@Component
public class RewardReader {

    private static final String CONSULTA = """
            SELECT r.id, r.product_id, p.name AS product_name, p.image_url, r.source, r.status, r.created_at, r.expires_at,
                   r.claimed_at
              FROM user_rewards r JOIN products p ON p.id = r.product_id
             WHERE r.user_id = ? AND (r.status IN ('AVAILABLE', 'RESERVED') OR r.created_at > now() - interval '90 days')
             ORDER BY r.status, r.expires_at, r.id""";

    private final JdbcTemplate jdbc;

    public RewardReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<PhysicalReward> findByUser(UUID userId) {
        return jdbc.query(CONSULTA, DataClassRowMapper.newInstance(PhysicalReward.class), userId);
    }
}
