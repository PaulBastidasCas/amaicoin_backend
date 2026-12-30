package ec.amaicoin.commerce.shift.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Los turnos de una escuela que todavía no terminan: los de hoy (RN-08). Desde cuándo se pide para cada uno viene en orders_open_at. Las fechas las calcula la base, en hora de Ecuador. */
@Component
public class UpcomingTurnReader {

    private static final String CONSULTA = """
            SELECT s.id AS schedule_id, s.slot_name, d.dia::date AS service_date, s.start_time, s.end_time,
                   (d.dia::date + s.start_time) AT TIME ZONE fn_app_tz() AS starts_at,
                   fn_orders_open_at(s.id, d.dia::date) AS orders_open_at, c.id AS cart_id, c.name AS cart_name,
                   fn_pickup_until(s.id, d.dia::date, 'PENDING_CASH') AS cash_pickup_until,
                   fn_pickup_until(s.id, d.dia::date, 'VERIFIED') AS paid_pickup_until
              FROM schedules s
              JOIN carts c ON c.id = s.cart_id
             CROSS JOIN generate_series(fn_local_today(), fn_local_today() + fn_setting_int('max_preorder_days'),
                                        interval '1 day') AS d(dia)
             WHERE s.location_id = ? AND s.day_of_week = extract(isodow FROM d.dia)
               AND (d.dia::date + s.end_time) AT TIME ZONE fn_app_tz() > now()
               AND fn_schedule_serves(s.id, d.dia::date)
             ORDER BY starts_at, c.name""";

    private final JdbcTemplate jdbc;

    public UpcomingTurnReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<UpcomingTurn> findByLocation(UUID locationId) {
        return jdbc.query(CONSULTA, DataClassRowMapper.newInstance(UpcomingTurn.class), locationId);
    }
}
