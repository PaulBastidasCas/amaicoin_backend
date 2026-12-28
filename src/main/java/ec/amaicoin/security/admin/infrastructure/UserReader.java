package ec.amaicoin.security.admin.infrastructure;

import ec.amaicoin.domain.enums.UserRole;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.SliceImpl;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Las cuentas, para el administrador. Las eliminadas no salen: ya no tienen datos de nadie. */
@Component
public class UserReader {

    private static final String BUSQUEDA = """
            SELECT u.id, u.full_name, u.email, u.role, u.is_active AS active, u.is_blocked AS blocked, u.created_at,
                   u.last_login_at
              FROM users u
             WHERE u.anonymized_at IS NULL
               AND (CAST(:rol AS user_role_enum) IS NULL OR u.role = CAST(:rol AS user_role_enum))
               AND (CAST(:activa AS boolean) IS NULL OR u.is_active = CAST(:activa AS boolean))
               AND (CAST(:bloqueada AS boolean) IS NULL OR u.is_blocked = CAST(:bloqueada AS boolean))
               AND (CAST(:texto AS text) IS NULL OR u.cedula = CAST(:texto AS text)
                    OR u.full_name || ' ' || COALESCE(u.display_name, '') || ' ' || u.email ILIKE CAST(:patron AS text))
             ORDER BY u.full_name, u.id
             LIMIT :filas OFFSET :desde""";

    private static final String PERSONAL = """
            SELECT u.id, u.full_name, u.email, u.role, u.is_active, u.last_login_at,
                   COALESCE(array_agg(c.name ORDER BY c.name) FILTER (WHERE c.id IS NOT NULL), ARRAY[]::varchar[]) AS carts
              FROM users u
              LEFT JOIN cart_staff s ON s.user_id = u.id
              LEFT JOIN carts c ON c.id = s.cart_id
             WHERE u.role <> 'STUDENT' AND u.anonymized_at IS NULL
             GROUP BY u.id
             ORDER BY u.is_active DESC, u.role DESC, u.full_name, u.id""";

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate conNombres;

    public UserReader(JdbcTemplate jdbc, NamedParameterJdbcTemplate conNombres) {
        this.jdbc = jdbc;
        this.conNombres = conNombres;
    }

    public Slice<UserSummary> search(UserFilter filtro, Pageable pagina) {
        String texto = filtro.text() == null || filtro.text().isBlank() ? null : filtro.text().strip();
        int tamano = pagina.getPageSize();
        List<UserSummary> filas = conNombres.query(BUSQUEDA, new MapSqlParameterSource()
                .addValue("rol", filtro.role() == null ? null : filtro.role().name())
                .addValue("activa", filtro.active()).addValue("bloqueada", filtro.blocked())
                .addValue("texto", texto).addValue("patron", texto == null ? null : "%" + sinComodines(texto) + "%")
                .addValue("filas", tamano + 1).addValue("desde", pagina.getOffset()),
                DataClassRowMapper.newInstance(UserSummary.class));   // una fila de más, para saber si hay otra página
        return new SliceImpl<>(filas.stream().limit(tamano).toList(), pagina, filas.size() > tamano);
    }

    /** Todo el personal. Primero los activos, y entre ellos los administradores. */
    public List<StaffAccount> findStaff() {
        return jdbc.query(PERSONAL, (fila, n) -> empleado(fila));
    }

    private static StaffAccount empleado(ResultSet fila) throws SQLException {
        return new StaffAccount(fila.getObject("id", UUID.class), fila.getString("full_name"), fila.getString("email"),
                UserRole.valueOf(fila.getString("role")), fila.getBoolean("is_active"),
                fila.getObject("last_login_at", OffsetDateTime.class),
                List.of((String[]) fila.getArray("carts").getArray()));
    }

    /** Para que un % o un _ se busquen tal cual. */
    private static String sinComodines(String texto) {
        return texto.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
