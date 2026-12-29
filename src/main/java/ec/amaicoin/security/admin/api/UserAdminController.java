package ec.amaicoin.security.admin.api;

import ec.amaicoin.domain.enums.UserRole;
import ec.amaicoin.security.admin.application.StaffService;
import ec.amaicoin.security.admin.application.UserDetail;
import ec.amaicoin.security.admin.infrastructure.UserFilter;
import ec.amaicoin.security.admin.infrastructure.UserSummary;
import ec.amaicoin.web.support.CurrentSession;
import ec.amaicoin.web.support.PageResponse;
import ec.amaicoin.web.support.PersonName;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/users")
public class UserAdminController {

    public record Role(@NotNull UserRole role) {
    }

    public record Active(@NotNull Boolean active) {
    }

    /** Vacía, la quita. */
    public record NewCedula(String cedula) {
    }

    public record NewFullName(
            @NotBlank @Size(max = 120) @Pattern(regexp = PersonName.PATTERN, message = PersonName.MESSAGE) String fullName) {
    }

    private final StaffService cuentas;

    public UserAdminController(StaffService cuentas) {
        this.cuentas = cuentas;
    }

    /** Es un POST para que los correos y las cédulas no queden en la dirección. */
    @PostMapping("/search")
    public PageResponse<UserSummary> search(@Valid @RequestBody UserFilter filtro,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return cuentas.search(filtro, PageResponse.request(page, size));
    }

    @GetMapping("/{id}")
    public UserDetail get(@PathVariable UUID id) {
        return cuentas.get(id);
    }

    /** Cierra sus sesiones: el rol nuevo vale desde que vuelva a ingresar. */
    @PutMapping("/{id}/role")
    public UserDetail setRole(@PathVariable UUID id, @Valid @RequestBody Role datos, JwtAuthenticationToken sesion) {
        return cuentas.setRole(CurrentSession.of(sesion).userId(), id, datos.role());
    }

    @PutMapping("/{id}/active")
    public UserDetail setActive(@PathVariable UUID id, @Valid @RequestBody Active datos,
            JwtAuthenticationToken sesion) {
        return cuentas.setActive(CurrentSession.of(sesion).userId(), id, datos.active());
    }

    @PutMapping("/{id}/cedula")
    public UserDetail setCedula(@PathVariable UUID id, @RequestBody NewCedula datos) {
        return cuentas.setCedula(id, datos.cedula() == null || datos.cedula().isBlank() ? null : datos.cedula().strip());
    }

    /** Corrige un nombre ofensivo o falso: abreviado, lo ven los demás estudiantes cuando no hay alias. */
    @PutMapping("/{id}/full-name")
    public UserDetail setFullName(@PathVariable UUID id, @Valid @RequestBody NewFullName datos) {
        return cuentas.setFullName(id, datos.fullName().strip());
    }

    /** Le quita el alias: lo ven los demás estudiantes, y puede ser ofensivo. */
    @DeleteMapping("/{id}/display-name")
    public UserDetail removeAlias(@PathVariable UUID id) {
        return cuentas.removeAlias(id);
    }

    /** Vuelve a dejarlo pedir y pagar como antes. */
    @PostMapping("/{id}/unblock")
    public UserDetail unblock(@PathVariable UUID id) {
        return cuentas.unblock(id);
    }

    /** Desbloquea su contraseña y su PIN, que no cambian. */
    @PostMapping("/{id}/unlock-credentials")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlockCredentials(@PathVariable UUID id) {
        cuentas.unlockCredentials(id);
    }

    /** Le quita el PIN a otro administrador que lo olvidó: a él no se le envía un enlace por correo. */
    @DeleteMapping("/{id}/pin")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearPin(@PathVariable UUID id) {
        cuentas.clearPin(id);
    }
}
