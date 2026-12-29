package ec.amaicoin.security.admin.application;

import ec.amaicoin.db.api.DbApi;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.security.AppUser;
import ec.amaicoin.domain.enums.AuthTokenPurpose;
import ec.amaicoin.domain.enums.UserRole;
import ec.amaicoin.domain.repository.security.AppUserRepository;
import ec.amaicoin.mail.event.NewAdminMail;
import ec.amaicoin.security.account.application.Cedula;
import ec.amaicoin.security.admin.infrastructure.StaffAccount;
import ec.amaicoin.security.admin.infrastructure.UserFilter;
import ec.amaicoin.security.admin.infrastructure.UserReader;
import ec.amaicoin.security.admin.infrastructure.UserSummary;
import ec.amaicoin.security.auth.application.RegistrationService;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.ClientInfo;
import ec.amaicoin.web.support.PageResponse;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El personal y las cuentas (RF-AUT-02). La base audita cada cambio, cierra las sesiones afectadas y no deja que falte un
 * administrador activo. Crear personal, cambiar un rol o volver a activar a alguien del personal exige haber ingresado hace
 * poco y confirmar el PIN, y de cada administrador nuevo se avisa por correo a los que ya había.
 */
@Service
public class StaffService {

    private final DbApi db;
    private final AppUserRepository usuarios;
    private final UserReader lector;
    private final RegistrationService registro;
    private final ApplicationEventPublisher eventos;
    private final TransactionTemplate transaccion;

    public StaffService(DbApi db, AppUserRepository usuarios, UserReader lector, RegistrationService registro,
            ApplicationEventPublisher eventos, TransactionTemplate transaccion) {
        this.db = db;
        this.usuarios = usuarios;
        this.lector = lector;
        this.registro = registro;
        this.eventos = eventos;
        this.transaccion = transaccion;
    }

    @DbRetry
    @Transactional(readOnly = true)
    public List<StaffAccount> staff() {
        return lector.findStaff();
    }

    @DbRetry
    @Transactional(readOnly = true)
    public PageResponse<UserSummary> search(UserFilter filtro, Pageable pagina) {
        return PageResponse.of(lector.search(filtro, pagina), Function.identity());
    }

    @DbRetry
    @Transactional(readOnly = true)
    public UserDetail get(UUID id) {
        return detalle(id);
    }

    /**
     * Al vendedor le llega un enlace para confirmar su correo y elegir contraseña; con Gmail también puede entrar directo
     * con Google. Un administrador entra solo con Google, así que no recibe nada.
     */
    public UserDetail create(String email, String nombre, UserRole rol, ClientInfo cliente) {
        if (rol == UserRole.STUDENT) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "STAFF_ONLY",
                    "Aquí se crean vendedores y administradores: un estudiante se registra solo");
        }
        UserDetail nuevo = transaccion.execute(estado -> avisando(() -> db.createUser(email, nombre, rol)));
        registro.requestLink(nuevo.email(), AuthTokenPurpose.EMAIL_VERIFY, cliente);   // aparte: cambia de actor
        return nuevo;
    }

    @DbRetry
    @Transactional
    public UserDetail setRole(UUID adminId, UUID id, UserRole rol) {
        noEsLaPropia(adminId, id);
        return avisando(() -> {
            db.setUserRole(id, rol);
            return id;
        });
    }

    @DbRetry
    @Transactional
    public UserDetail setActive(UUID adminId, UUID id, boolean activa) {
        noEsLaPropia(adminId, id);
        return avisando(() -> {
            db.setUserActive(id, activa);
            return id;
        });
    }

    /** Corrige una cédula ya registrada. Vacía, la quita. */
    @DbRetry
    @Transactional
    public UserDetail setCedula(UUID id, String cedula) {
        AppUser usuario = buscar(id);
        if (cedula != null) {
            Cedula.check(cedula);
        }
        usuario.setCedula(cedula);
        usuarios.flush();
        return UserDetail.of(usuario);
    }

    /** Sin alias, los rankings muestran este nombre abreviado: quitar un alias no basta si el nombre también es ofensivo. */
    @DbRetry
    @Transactional
    public UserDetail setFullName(UUID id, String nombre) {
        AppUser usuario = buscar(id);
        usuario.setFullName(nombre);
        usuarios.flush();
        return UserDetail.of(usuario);
    }

    /** Quita un alias ofensivo o que se hace pasar por otro. En los rankings vuelve a salir «Nombre I.». */
    @DbRetry
    @Transactional
    public UserDetail removeAlias(UUID id) {
        AppUser usuario = buscar(id);
        usuario.setDisplayName(null);
        usuarios.flush();
        return UserDetail.of(usuario);
    }

    @DbRetry
    @Transactional
    public UserDetail unblock(UUID id) {
        db.unblockUser(id);
        return detalle(id);
    }

    @DbRetry
    @Transactional
    public void unlockCredentials(UUID id) {
        buscar(id);
        db.unlockCredentials(id);
    }

    /** Para otro administrador que olvidó el suyo: crea uno nuevo cuando vuelva a ingresar. */
    @DbRetry
    @Transactional
    public void clearPin(UUID id) {
        buscar(id);
        db.clearPin(id);
    }

    /** Hace el cambio y, si con él alguien pasó a ser administrador, les avisa a los que ya había, también a quien lo hizo. */
    private UserDetail avisando(Supplier<UUID> cambio) {
        List<DbApi.AlertRecipient> antes = db.adminAlertRecipients();
        UserDetail cuenta = detalle(cambio.get());
        if (cuenta.role() == UserRole.ADMIN && cuenta.active()
                && antes.stream().noneMatch(admin -> admin.email().equalsIgnoreCase(cuenta.email()))) {
            String quien = antes.stream().filter(DbApi.AlertRecipient::isActor).map(DbApi.AlertRecipient::fullName)
                    .findFirst().orElse("Alguien");
            antes.forEach(admin -> eventos.publishEvent(
                    new NewAdminMail(admin.email(), admin.fullName(), quien, cuenta.fullName(), cuenta.email())));
        }
        return cuenta;
    }

    /** Un descuido no debe dejarlo fuera: su propia cuenta la cambia otro administrador. */
    private static void noEsLaPropia(UUID adminId, UUID id) {
        if (adminId.equals(id)) {
            throw new ApiException(HttpStatus.CONFLICT, "OWN_ACCOUNT", "Tu propia cuenta la cambia otro administrador");
        }
    }

    private UserDetail detalle(UUID id) {
        return UserDetail.of(buscar(id));
    }

    private AppUser buscar(UUID id) {
        return usuarios.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Esa cuenta no existe"));
    }
}
