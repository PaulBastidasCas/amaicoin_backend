package ec.amaicoin.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/** Una escuela con un carrito y agua a 0,75 en su inventario, y lo que hace falta para pedir y atender. */
public abstract class StoreTest extends ApiTest {

    protected record Tienda(UUID escuela, UUID carrito, UUID turno, UUID producto, LocalDate dia, OffsetDateTime apertura) {
    }

    /**
     * Atiende mañana de 08:00 a 20:00: así su turno todavía no empieza, a cualquier hora que se corran las pruebas. En producción no
     * se pide para otro día (RN-08), y por eso aquí se abre esa puerta.
     */
    protected static Tienda nuevaTienda(int existencias) throws SQLException {
        return nuevaTienda(existencias, 1, "08:00", "20:00");
    }

    /** Atiende hoy, a cualquier hora. */
    protected static Tienda tiendaAbierta(int existencias) throws SQLException {
        return nuevaTienda(existencias, 0, "00:00", "23:59:59");
    }

    /** Atiende hoy, pero empieza dentro de esos minutos. {@code null} si para entonces ya sería mañana. */
    protected static Tienda tiendaQueAbreEn(int minutos) throws SQLException {
        LocalTime ahora = LocalTime.now(ZoneId.of("America/Guayaquil")).truncatedTo(ChronoUnit.MINUTES);
        LocalTime inicio = ahora.plusMinutes(minutos);
        return inicio.isAfter(ahora) && inicio.isBefore(LocalTime.of(23, 59)) ? nuevaTienda(5, 0, inicio.toString(), "23:59:59") : null;
    }

    private static Tienda nuevaTienda(int existencias, int dias, String inicio, String fin) throws SQLException {
        try (Connection base = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            UUID admin = id(base, "SELECT id FROM users WHERE role = 'ADMIN'");
            texto(base, "SELECT set_config('app.user_id', ?::text, false)", admin);
            if (dias > 0) {
                texto(base, "UPDATE app_settings SET value = '7' WHERE key = 'max_preorder_days' RETURNING value");
            }
            UUID escuela = id(base, "INSERT INTO locations (name) VALUES ('Escuela de prueba') RETURNING id");
            UUID carrito = id(base, "INSERT INTO carts (name) VALUES ('Carrito de prueba') RETURNING id");
            UUID turno = id(base, "INSERT INTO schedules (cart_id, location_id, slot_name, day_of_week, start_time, end_time)"
                    + " VALUES (?, ?, 'Entrada', extract(isodow FROM fn_local_today() + ?), ?::time, ?::time) RETURNING id",
                    carrito, escuela, dias, inicio, fin);
            UUID producto = id(base, "INSERT INTO products (name, price, type) VALUES ('Agua', 0.75, 'PHYSICAL') RETURNING id");
            id(base, "INSERT INTO cart_inventory (cart_id, product_id, min_stock) VALUES (?, ?, 1) RETURNING id", carrito, producto);
            texto(base, "SELECT fn_inventory_adjust(?, ?, ?, 'RESTOCK', 'prueba')::text", carrito, producto, existencias);
            LocalDate dia = LocalDate.parse(texto(base, "SELECT (fn_local_today() + ?)::text", dias));
            OffsetDateTime apertura = dia.atTime(LocalTime.parse(inicio)).atZone(ZoneId.of("America/Guayaquil")).toOffsetDateTime();
            return new Tienda(escuela, carrito, turno, producto, dia, apertura);
        }
    }

    /** Ejecuta algo como el administrador, por fuera de la API. Anota antes un ingreso suyo: hay cosas que lo exigen reciente. */
    protected static String comoAdministrador(String sql, Object... valores) throws SQLException {
        try (Connection base = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            texto(base, "SELECT set_config('app.user_id', (SELECT id::text FROM users WHERE role = 'ADMIN'), false)");
            texto(base, "INSERT INTO login_attempts (user_id, email_hash, method, success)"
                    + " SELECT id, repeat('0', 64), 'GOOGLE', TRUE FROM users WHERE role = 'ADMIN' RETURNING id::text");
            return texto(base, sql, valores);
        }
    }

    /** Sin la declaración de edad, un estudiante no puede pedir. */
    protected void marcarCasilla(Dispositivo estudiante) throws Exception {
        api.perform(con(estudiante, put("/api/student/consents/DECLARACION_EDAD"))).andExpect(status().isNoContent());
    }

    /** Un vendedor asignado a ese carrito, con su sesión. */
    protected Dispositivo nuevoVendedor(UUID carrito) throws Exception {
        String unico = UUID.randomUUID().toString();
        String email = unico + "@gmail.com";
        UUID usuario = ingresar(unico, email).usuario();
        comoAdministrador("SELECT role::text FROM fn_admin_set_user_role(?, 'VENDOR')", usuario);
        comoAdministrador("INSERT INTO cart_staff (cart_id, user_id) VALUES (?, ?) RETURNING id", carrito, usuario);
        return ingresar(unico, email);                  // el rol nuevo viene en el siguiente JWT
    }

    /** Un estudiante que ya marcó la casilla. */
    protected Dispositivo clienteNuevo() throws Exception {
        Dispositivo estudiante = nuevoEstudiante();
        marcarCasilla(estudiante);
        return estudiante;
    }

    /** Un estudiante que aceptó el reglamento y tiene ese saldo en TiendaCoin. */
    protected Dispositivo clienteConMonedas(String saldo) throws Exception {
        if ("0".equals(consultaComoPropietario("SELECT count(*) FROM legal_documents WHERE code = 'REGLAMENTO_MONEDAS'"))) {
            comoAdministrador("SELECT version::text FROM fn_publish_legal_document('REGLAMENTO_MONEDAS', 'Reglamento',"
                    + " 'https://example.com/reglamento', repeat('a', 64))");
        }
        Dispositivo estudiante = clienteNuevo();
        api.perform(con(estudiante, put("/api/student/consents/REGLAMENTO_MONEDAS"))).andExpect(status().isNoContent());
        comoAdministrador("SELECT fn_coin_admin_adjust(?, ?::numeric, 'Prueba', 'ADMIN_GRANT')::text",
                estudiante.usuario(), saldo);
        return estudiante;
    }

    /** Un pedido de agua, como lo envía la PWA. */
    protected static String pedidoDeAgua(Tienda tienda, String pago, int cantidad, String clave) {
        return """
                {"paymentMethod":"%s","requestKey":"%s","scheduleId":"%s","serviceDate":"%s",
                 "items":[{"productId":"%s","quantity":%d,"unitPrice":0.75}]}"""
                .formatted(pago, clave, tienda.turno(), tienda.dia(), tienda.producto(), cantidad);
    }

    /** Un pedido en efectivo ya creado. Devuelve su id. */
    protected String pedirEnEfectivo(Dispositivo estudiante, Tienda tienda, int cantidad) throws Exception {
        return valor(api.perform(con(estudiante, conJson(post("/api/student/orders"),
                        pedidoDeAgua(tienda, "CASH", cantidad, UUID.randomUUID().toString()))))
                .andExpect(status().isCreated()).andReturn().getResponse(), "id");
    }

    /** Abre la caja de esa tienda, que debe atender hoy, cobra el pedido y lo entrega. */
    protected void entregarEnElCarrito(Tienda tienda, String pedido) throws Exception {
        Dispositivo vendedor = nuevoVendedor(tienda.carrito());
        api.perform(con(vendedor, conJson(post("/api/vendor/cash-sessions"),
                "{\"scheduleId\":\"" + tienda.turno() + "\",\"openingAmount\":0}"))).andExpect(status().isCreated());
        entregarConCodigo(vendedor, pedido, codigoDe(pedido)).andExpect(status().isOk());
    }

    /** Abre la caja de esa tienda, que debe atender hoy: desde ahí se sabe que el carrito atendió ese turno. */
    protected static void abrirCaja(Tienda tienda) throws SQLException {
        comoAdministrador("SELECT id::text FROM fn_open_cash_session(?, 0)", tienda.turno());
    }

    /** El código secreto que el cliente ve en su teléfono: sin él, un vendedor no entrega nada. */
    protected static String codigoDe(String pedido) throws SQLException {
        return consultaComoPropietario("SELECT pickup_code FROM orders WHERE id = '" + pedido + "'");
    }

    protected ResultActions entregarConCodigo(Dispositivo quien, String pedido, String codigo) throws Exception {
        return api.perform(con(quien, conJson(post("/api/vendor/orders/{id}/dispatch", pedido), "{\"code\":\"" + codigo + "\"}")));
    }

    /** Una botella de agua en efectivo, ya retirada: con esa primera compra el estudiante puede jugar. */
    protected void comprarYRetirar(Dispositivo estudiante) throws Exception {
        Tienda tienda = tiendaAbierta(5);
        entregarEnElCarrito(tienda, pedirEnEfectivo(estudiante, tienda, 1));
    }

    /** Un pedido de invitado con su captura de DeUna ya enviada, por validar. Devuelve su id. */
    protected String pedirComoInvitado(Tienda tienda) throws Exception {
        String qr = valor(api.perform(conJson(post("/api/guest/orders"),
                        pedidoDeAgua(tienda, "DEUNA", 1, UUID.randomUUID().toString())))
                .andExpect(status().isCreated()).andReturn().getResponse(), "qrToken");
        enviarCapturaDeInvitado(qr, captura(), transaccion()).andExpect(status().isOk());
        String pedido = consultaComoPropietario("SELECT id FROM orders WHERE qr_token = '" + qr + "'");
        yaNoSeCambia(pedido);
        return pedido;
    }

    /** Un pedido apartado para pagarlo con DeUna: todavía no se transfiere. Devuelve su id. */
    protected String apartarConDeUna(Dispositivo estudiante, Tienda tienda, int cantidad) throws Exception {
        return valor(api.perform(con(estudiante, conJson(post("/api/student/orders"),
                        pedidoDeAgua(tienda, "DEUNA", cantidad, UUID.randomUUID().toString()))))
                .andExpect(status().isCreated()).andReturn().getResponse(), "id");
    }

    /** Un pedido con su captura de DeUna ya enviada, por validar. Devuelve su id. */
    protected String pagarConDeUna(Dispositivo estudiante, Tienda tienda, int cantidad) throws Exception {
        String pedido = apartarConDeUna(estudiante, tienda, cantidad);
        enviarCaptura(estudiante, pedido, captura(), transaccion()).andExpect(status().isOk());
        yaNoSeCambia(pedido);
        return pedido;
    }

    /** Pasan los minutos en que el cliente puede cambiar su captura: desde ahí la ve el administrador. */
    protected static void yaNoSeCambia(String pedido) throws SQLException {
        envejecer(pedido, "receipt_retry_until = now() - interval '1 second'");
    }

    protected ResultActions enviarCaptura(Dispositivo estudiante, String pedido, byte[] captura, String numero)
            throws Exception {
        return api.perform(conArchivo("/api/student/orders/" + pedido + "/receipt",
                "{\"reference\":\"" + numero + "\"}", captura).header("Authorization", "Bearer " + estudiante.jwt()));
    }

    protected ResultActions enviarCapturaDeInvitado(String qr, byte[] captura, String numero) throws Exception {
        return api.perform(conArchivo("/api/guest/orders/receipt",
                "{\"qrToken\":\"" + qr + "\",\"reference\":\"" + numero + "\"}", captura));
    }

    private static MockMultipartHttpServletRequestBuilder conArchivo(String ruta, String datos, byte[] captura) {
        return multipart(ruta)
                .file(new MockMultipartFile("data", "", "application/json", datos.getBytes(StandardCharsets.UTF_8)))
                .file(new MockMultipartFile("receipt", "captura.png", "image/png", captura));
    }

    /** Un número de transacción de DeUna que nadie usó. */
    protected static String transaccion() {
        return "TX" + UUID.randomUUID().toString().substring(0, 13);
    }

    /** Distinta cada vez, porque la base no acepta dos iguales. */
    protected static byte[] captura() {
        return ("\u0089PNG\r\n\u001a\n" + UUID.randomUUID()).getBytes(StandardCharsets.ISO_8859_1);
    }

    /** Cambia la fecha de un pedido sin pasar por las reglas de la base, como si hubiera pasado el tiempo. */
    protected static void envejecer(String pedido, String cambio) throws SQLException {
        sinReglas("UPDATE orders SET " + cambio + " WHERE id = ?::uuid RETURNING id", pedido);
    }

    /** Ejecuta un cambio que devuelve algo, sin los triggers de la base. */
    protected static void sinReglas(String sql, Object... valores) throws SQLException {
        try (Connection base = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            texto(base, "SELECT set_config('session_replication_role', 'replica', false)");
            texto(base, sql, valores);
        }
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
