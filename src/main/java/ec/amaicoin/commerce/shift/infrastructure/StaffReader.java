package ec.amaicoin.commerce.shift.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Los vendedores de un carrito, con su nombre. Solo por el canal de administración. */
@Component
public class StaffReader {

    private static final String CONSULTA = """
            SELECT u.id AS user_id, u.full_name, u.email, cs.created_at AS assigned_at
              FROM cart_staff cs JOIN users u ON u.id = cs.user_id
             WHERE cs.cart_id = ?
             ORDER BY u.full_name""";

    private final JdbcTemplate jdbc;

    public StaffReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<StaffMember> findByCart(UUID cartId) {
        return jdbc.query(CONSULTA, DataClassRowMapper.newInstance(StaffMember.class), cartId);
    }
}
