package ec.amaicoin.commerce.report.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** El historial de un pedido, con el nombre de quien hizo cada cambio. */
@Component
public class StatusHistoryReader {

    private static final String CONSULTA = """
            SELECT h.from_status, h.to_status, u.full_name AS changed_by_name, h.changed_at
              FROM order_status_history h LEFT JOIN users u ON u.id = h.changed_by
             WHERE h.order_id = ?
             ORDER BY h.id""";

    private final JdbcTemplate jdbc;

    public StatusHistoryReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<StatusChange> findByOrder(UUID orderId) {
        return jdbc.query(CONSULTA, DataClassRowMapper.newInstance(StatusChange.class), orderId);
    }
}
