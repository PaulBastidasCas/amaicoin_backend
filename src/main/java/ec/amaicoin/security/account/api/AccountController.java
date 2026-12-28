package ec.amaicoin.security.account.api;

import ec.amaicoin.security.account.application.AccountService;
import ec.amaicoin.security.account.application.Profile;
import ec.amaicoin.security.account.application.ProfileData;
import ec.amaicoin.web.support.ClientInfo;
import ec.amaicoin.web.support.CurrentSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/account")
public class AccountController {

    private final AccountService cuenta;

    public AccountController(AccountService cuenta) {
        this.cuenta = cuenta;
    }

    @GetMapping("/profile")
    public Profile profile(JwtAuthenticationToken sesion) {
        return cuenta.get(CurrentSession.of(sesion).userId());
    }

    @PutMapping("/profile")
    public Profile update(@Valid @RequestBody ProfileData datos, JwtAuthenticationToken sesion) {
        return cuenta.update(CurrentSession.of(sesion).userId(), datos);
    }

    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@Valid @RequestBody PasswordChangeRequest datos, JwtAuthenticationToken sesion,
            HttpServletRequest request) {
        cuenta.changePassword(CurrentSession.of(sesion), datos.currentPassword(), datos.newPassword(),
                ClientInfo.of(request));
    }

    /** Une su cuenta de Google, que debe tener el mismo correo. */
    @PutMapping("/google")
    public Profile linkGoogle(@Valid @RequestBody GoogleLinkRequest datos, JwtAuthenticationToken sesion,
            HttpServletRequest request) {
        return cuenta.linkGoogle(CurrentSession.of(sesion).userId(), datos.idToken(), datos.password(),
                ClientInfo.of(request));
    }
}
