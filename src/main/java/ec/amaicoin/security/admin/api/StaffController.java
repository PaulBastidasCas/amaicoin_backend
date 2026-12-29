package ec.amaicoin.security.admin.api;

import ec.amaicoin.domain.enums.UserRole;
import ec.amaicoin.security.admin.application.StaffService;
import ec.amaicoin.security.admin.application.UserDetail;
import ec.amaicoin.security.admin.infrastructure.StaffAccount;
import ec.amaicoin.web.support.ClientInfo;
import ec.amaicoin.web.support.PersonName;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/staff")
public class StaffController {

    public record NewStaff(@NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(max = 120) @Pattern(regexp = PersonName.PATTERN, message = PersonName.MESSAGE) String fullName,
            @NotNull UserRole role) {
    }

    private final StaffService personal;

    public StaffController(StaffService personal) {
        this.personal = personal;
    }

    @GetMapping
    public List<StaffAccount> list() {
        return personal.staff();
    }

    /** Si la persona ya tiene cuenta, se le cambia el rol en {@code /api/admin/users}. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserDetail create(@Valid @RequestBody NewStaff datos, HttpServletRequest request) {
        return personal.create(datos.email(), datos.fullName(), datos.role(), ClientInfo.of(request));
    }
}
