package ec.amaicoin.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

/** Una escuela con un carrito que atiende mañana de 08:00 a 20:00, y agua a 0,75 en su inventario. */
public abstract class StoreTest extends ApiTest {

    protected record Tienda(UUID escuela, UUID carrito, UUID turno, UUID producto, LocalDate dia, OffsetDateTime apertura) {
    }

    protected static Tienda nuevaTienda(int existencias) throws SQLException {
        try (Connection base = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            UUID admin = id(base, "SELECT id FROM users WHERE role = 'ADMIN'");
            texto(base, "SELECT set_config('app.user_id', ?::text, false)", admin);
            UUID escuela = id(base, "INSERT INTO locations (name) VALUES ('Escuela de prueba') RETURNING id");
            UUID carrito = id(base, "INSERT INTO carts (name) VALUES ('Carrito de prueba') RETURNING id");
            UUID turno = id(base, "INSERT INTO schedules (cart_id, location_id, slot_name, day_of_week, start_time, end_time)"
                    + " VALUES (?, ?, 'Entrada', extract(isodow FROM fn_local_today() + 1), '08:00', '20:00') RETURNING id",
                    carrito, escuela);
            UUID producto = id(base, "INSERT INTO products (name, price, type) VALUES ('Agua', 0.75, 'PHYSICAL') RETURNING id");
            id(base, "INSERT INTO cart_inventory (cart_id, product_id, min_stock) VALUES (?, ?, 1) RETURNING id", carrito, producto);
            texto(base, "SELECT fn_inventory_adjust(?, ?, ?, 'RESTOCK', 'prueba')::text", carrito, producto, existencias);
            LocalDate dia = LocalDate.parse(texto(base, "SELECT (fn_local_today() + 1)::text"));
            OffsetDateTime apertura = dia.atTime(8, 0).atZone(ZoneId.of("America/Guayaquil")).toOffsetDateTime();
            return new Tienda(escuela, carrito, turno, producto, dia, apertura);
        }
    }

    /** Ejecuta algo como el administrador, por fuera de la API. */
    protected static String comoAdministrador(String sql, Object... valores) throws SQLException {
        try (Connection base = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            texto(base, "SELECT set_config('app.user_id', (SELECT id::text FROM users WHERE role = 'ADMIN'), false)");
            return texto(base, sql, valores);
        }
    }

    /** Sin la declaración de edad, un estudiante no puede pedir. */
    protected void marcarCasilla(Dispositivo estudiante) throws Exception {
        api.perform(con(estudiante, put("/api/student/consents/DECLARACION_EDAD"))).andExpect(status().isNoContent());
    }

    private static UUID id(Connection base, String sql, Object... valores) throws SQLException {
        return UUID.fromString(texto(base, sql, valores));
    }

    private static String texto(Connection base, String sql, Object... valores) throws SQLException {
        try (PreparedStatement sentencia = base.prepareStatement(sql)) {
            for (int i = 0; i < valores.length; i++) {
                sentencia.setObject(i + 1, valores[i]);
            }
            try (ResultSet fila = sentencia.executeQuery()) {
                fila.next();
                return fila.getString(1);
            }
        }
    }
}
