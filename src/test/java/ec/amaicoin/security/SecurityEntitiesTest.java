package ec.amaicoin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.amaicoin.db.error.DbErrorCode;
import ec.amaicoin.domain.entity.security.AppUser;
import ec.amaicoin.domain.entity.security.UserSession;
import ec.amaicoin.domain.enums.UserRole;
import ec.amaicoin.domain.repository.security.AppUserRepository;
import ec.amaicoin.domain.repository.security.PublicProfilesRepository;
import ec.amaicoin.domain.repository.security.UserSessionRepository;
import ec.amaicoin.support.EntityTest;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Las cuentas y las sesiones, escritas con JPA contra las reglas reales de la base. */
class SecurityEntitiesTest extends EntityTest {

    @Autowired
    AppUserRepository usuarios;

    @Autowired
    UserSessionRepository sesiones;

    @Autowired
    PublicProfilesRepository perfiles;

    UUID estudiante;
    long ingreso;

    @BeforeEach
    void ingresar() {
        Ingreso nuevo = nuevoEstudiante();
        estudiante = nuevo.usuario();
        ingreso = nuevo.intento();
        actuarComoEstudiante(estudiante);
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
        UserSession sesion = admin(() -> sesiones.save(nuevaSesion()));
        assertThat(sesion.getIp()).isEqualTo("192.168.1.20");
        assertThat(sesion.getCreatedAt()).isNotNull();
        assertThat(sesion.getFamilyStartedAt()).isNotNull();
        assertThat(sesion.getExpiresAt()).isBefore(OffsetDateTime.now().plusDays(31));   // se pidió un año
    }

    @Test
    void rotarDejaUnaSolaSesionAbierta() {
        UUID primera = admin(() -> sesiones.save(nuevaSesion())).getId();
        UserSession segunda = admin(() -> {
            UserSession anterior = sesiones.findById(primera).orElseThrow();
            return sesiones.save(anterior.rotate(hash(), enUnAnio(), "192.168.1.21", "Prueba", OffsetDateTime.now()));
        });
        assertThat(admin(() -> sesiones.findOpen(estudiante, OffsetDateTime.now()))).extracting(UserSession::getId)
                .containsExactly(segunda.getId());
        UserSession anterior = admin(() -> sesiones.findById(primera).orElseThrow());
        assertThat(anterior.getReplacedBy()).isEqualTo(segunda.getId());
        assertThat(anterior.getFamilyId()).isEqualTo(segunda.getFamilyId());
    }

    @Test
    void unaSesionQueNoVieneDeUnIngresoLaRechazaLaBase() {
        assertThatThrownBy(() -> admin(() -> sesiones.save(
                UserSession.open(estudiante, ingreso + 1_000_000, hash(), enUnAnio(), null, null))))
                .satisfies(error -> assertThat(DbErrorCode.of(error)).isEqualTo(DbErrorCode.AP020));
    }

    @Test
    void revocarLaFamiliaLaCierraEntera() {
        UserSession sesion = admin(() -> sesiones.save(nuevaSesion()));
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

    private static OffsetDateTime enUnAnio() {
        return OffsetDateTime.now().plusYears(1);
    }

    /** 64 dígitos hexadecimales, como un SHA-256. */
    private static String hash() {
        return (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "");
    }
}
