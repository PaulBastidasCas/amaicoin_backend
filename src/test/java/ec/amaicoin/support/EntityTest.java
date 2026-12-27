package ec.amaicoin.support;

import ec.amaicoin.db.channel.DbChannel;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Para probar entidades con las reglas reales de la base: cuentas, actor, canal y transacción. */
public abstract class EntityTest extends DatabaseTest {

    protected record Ingreso(UUID usuario, long intento) {
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transacciones;

    private TransactionTemplate transaccion;

    @BeforeEach
    void prepararTransaccion() {
        transaccion = new TransactionTemplate(transacciones);
    }

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    /** Un estudiante nuevo que acaba de entrar con Google. */
    protected Ingreso nuevoEstudiante() {
        String unico = UUID.randomUUID().toString();
        Map<String, Object> fila = admin(() -> jdbc.queryForMap(
                "SELECT user_id, login_attempt_id FROM fn_auth_google_login(?, ?, true, 'Ana Prueba')",
                unico, unico + "@gmail.com"));
        return new Ingreso((UUID) fila.get("user_id"), (Long) fila.get("login_attempt_id"));
    }

    protected static void actuarComoEstudiante(UUID usuario) {
        actuarComo(usuario.toString(), "ROLE_STUDENT");
    }

    protected static void actuarComoAdministrador() throws Exception {
        actuarComo(consultaComoPropietario("SELECT id FROM users WHERE role = 'ADMIN'"), "ROLE_ADMIN");
    }

    private static void actuarComo(String usuario, String rol) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(usuario, null, rol));
    }

    /** Una transacción por el canal común. */
    protected <T> T comun(Supplier<T> accion) {
        return transaccion.execute(estado -> accion.get());
    }

    /** Una transacción por el canal de administración. */
    protected <T> T admin(Supplier<T> accion) {
        return DbChannel.ADMIN.call(() -> comun(accion));
    }
}
