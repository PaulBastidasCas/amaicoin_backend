package ec.amaicoin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.amaicoin.db.channel.DbChannel;
import ec.amaicoin.db.error.DbErrorCode;
import ec.amaicoin.domain.entity.security.AppUser;
import ec.amaicoin.domain.entity.security.UserSession;
import ec.amaicoin.domain.enums.UserRole;
import ec.amaicoin.domain.repository.security.AppUserRepository;
import ec.amaicoin.domain.repository.security.PublicProfilesRepository;
import ec.amaicoin.domain.repository.security.UserSessionRepository;
import ec.amaicoin.support.DatabaseTest;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Las cuentas y las sesiones, escritas con JPA contra las reglas reales de la base. */
class SecurityEntitiesTest extends DatabaseTest {

    @Autowired
    AppUserRepository usuarios;

    @Autowired
    UserSessionRepository sesiones;

    @Autowired
    PublicProfilesRepository perfiles;

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager transacciones;

    TransactionTemplate transaccion;
    UUID estudiante;
    long ingreso;

    /** Cada prueba empieza con un estudiante nuevo que acaba de entrar con Google. */
    @BeforeEach
    void ingresar() {
        transaccion = new TransactionTemplate(transacciones);
        String unico = UUID.randomUUID().toString();
        Map<String, Object> resultado = admin(() -> jdbc.queryForMap(
                "SELECT user_id, login_attempt_id FROM fn_auth_google_login(?, ?, true, 'Ana Prueba')",
                unico, unico + "@gmail.com"));
        estudiante = (UUID) resultado.get("user_id");
        ingreso = (Long) resultado.get("login_attempt_id");
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken(estudiante.toString(), null, "ROLE_STUDENT"));
    }

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void elEstudianteLeeYCambiaSuPerfil() {
        long version = comun(() -> {
            AppUser yo = usuarios.findById(estudiante).orElseThrow();
            assertThat(yo.getRole()).isEqualTo(UserRole.STUDENT);
            assertThat(yo.isActive()).isTrue();
            yo.setDisplayName("Anita");
            return yo.getVersion();
        });
        AppUser despues = comun(() -> usuarios.findById(estudiante).orElseThrow());
        assertThat(despues.getDisplayName()).isEqualTo("Anita");
        assertThat(despues.getVersion()).isEqualTo(version + 1);
        assertThat(comun(() -> perfiles.findById(estudiante).orElseThrow()).getPublicName()).isEqualTo("Anita");
    }

    @Test
    void unEstudianteNoVeLaCuentaDeOtro() throws Exception {
        UUID otro = UUID.fromString(consultaComoPropietario("SELECT id FROM users WHERE role = 'ADMIN'"));
        assertThat(comun(() -> usuarios.findById(otro))).isEmpty();
    }

    @Test
    void seAbreUnaSesionYLaBaseRecortaSuVencimiento() {
        UserSession sesion = admin(() -> guardar(nuevaSesion()));
        assertThat(sesion.getIp()).isEqualTo("192.168.1.20");
        assertThat(sesion.getCreatedAt()).isNotNull();
        assertThat(sesion.getFamilyStartedAt()).isNotNull();
        assertThat(sesion.getExpiresAt()).isBefore(OffsetDateTime.now().plusDays(31));   // se pidió un año
    }

    @Test
    void rotarDejaUnaSolaSesionAbierta() {
        UUID primera = admin(() -> guardar(nuevaSesion())).getId();
        UserSession segunda = admin(() -> {
            UserSession anterior = sesiones.findById(primera).orElseThrow();
            UserSession siguiente = anterior.rotate(hash(), enUnAnio(), "192.168.1.21", "Prueba", OffsetDateTime.now());
            sesiones.flush();
            return guardar(siguiente);
        });
        assertThat(admin(() -> sesiones.findOpen(estudiante, OffsetDateTime.now()))).extracting(UserSession::getId)
                .containsExactly(segunda.getId());
        UserSession anterior = admin(() -> sesiones.findById(primera).orElseThrow());
        assertThat(anterior.getReplacedBy()).isEqualTo(segunda.getId());
        assertThat(anterior.getFamilyId()).isEqualTo(segunda.getFamilyId());
    }

    @Test
    void rotarSinEnviarAntesElCambioLoRechazaLaBase() {
        UUID primera = admin(() -> guardar(nuevaSesion())).getId();
        assertThatThrownBy(() -> admin(() -> {
            UserSession anterior = sesiones.findById(primera).orElseThrow();
            return guardar(anterior.rotate(hash(), enUnAnio(), null, null, OffsetDateTime.now()));
        })).satisfies(error -> assertThat(DbErrorCode.of(error)).isEqualTo(DbErrorCode.AP020));
    }

    @Test
    void revocarLaFamiliaLaCierraEntera() {
        UserSession sesion = admin(() -> guardar(nuevaSesion()));
        admin(() -> {
            sesiones.findByFamilyIdAndRevokedAtIsNull(sesion.getFamilyId())
                    .forEach(s -> s.revoke("LOGOUT", OffsetDateTime.now()));
            return null;
        });
        assertThat(admin(() -> sesiones.findOpen(estudiante, OffsetDateTime.now()))).isEmpty();
        assertThat(admin(() -> sesiones.findById(sesion.getId()).orElseThrow()).getRevokeReason()).isEqualTo("LOGOUT");
    }

    @Test
    void elCanalComunNoLeeLasSesiones() {
        assertThatThrownBy(() -> comun(() -> sesiones.findById(UUID.randomUUID())))
                .satisfies(error -> assertThat(DbErrorCode.of(error)).isEqualTo(DbErrorCode.PERMISSION_DENIED));
    }

    private UserSession nuevaSesion() {
        return UserSession.open(estudiante, ingreso, hash(), enUnAnio(), "192.168.1.20", "Prueba");
    }

    private UserSession guardar(UserSession sesion) {
        UserSession guardada = sesiones.save(sesion);
        sesiones.flush();
        em.refresh(guardada);
        return guardada;
    }

    private static OffsetDateTime enUnAnio() {
        return OffsetDateTime.now().plusYears(1);
    }

    /** 64 dígitos hexadecimales, como un SHA-256. */
    private static String hash() {
        return (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "");
    }

    private <T> T comun(Supplier<T> accion) {
        return transaccion.execute(estado -> accion.get());
    }

    private <T> T admin(Supplier<T> accion) {
        return DbChannel.ADMIN.call(() -> comun(accion));
    }
}
