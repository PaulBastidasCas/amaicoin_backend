package ec.amaicoin.commerce.cash.infrastructure;

import java.util.List;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Los turnos de hoy en los carritos de quien pregunta; un administrador ve todos. */
@Component
public class CartTurnReader {

    private static final String CONSULTA = """
            SELECT s.id AS schedule_id, s.slot_name, s.start_time, s.end_time, c.id AS cart_id, c.name AS cart_name,
                   l.name AS location_name, cs.id AS cash_session_id, cs.closed_at AS cash_closed_at
              FROM schedules s
              JOIN carts c ON c.id = s.cart_id
              JOIN locations l ON l.id = s.location_id
              LEFT JOIN cash_sessions cs ON cs.schedule_id = s.id AND cs.service_date = fn_local_today()
             WHERE s.day_of_week = extract(isodow FROM fn_local_today())
               AND fn_schedule_serves(s.id, fn_local_today()) AND fn_app_operates_cart(s.cart_id)
             ORDER BY s.start_time, c.name""";

    private final JdbcTemplate jdbc;

    public CartTurnReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<CartTurn> findToday() {
        return jdbc.query(CONSULTA, DataClassRowMapper.newInstance(CartTurn.class));
    }
}
