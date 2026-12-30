package ec.amaicoin.avatar.character.api;

import ec.amaicoin.avatar.character.application.CharacterOption;
import ec.amaicoin.avatar.character.application.CharacterService;
import ec.amaicoin.db.api.avatar.CharacterChangeRow;
import ec.amaicoin.web.support.CurrentSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student/character")
public class CharacterController {

    /** {@code priceTc}: el precio que vio en la lista. Si ya es otro, responde {@code AP007} y no cobra. */
    public record CharacterChange(@NotNull UUID productId, @NotNull @PositiveOrZero
            @Digits(integer = 6, fraction = 6) BigDecimal priceTc) {
    }

    private final CharacterService personajes;

    public CharacterController(CharacterService personajes) {
        this.personajes = personajes;
    }

    @GetMapping
    public List<CharacterOption> list() {
        return personajes.list();
    }

    @PutMapping
    public CharacterChangeRow change(@Valid @RequestBody CharacterChange datos, JwtAuthenticationToken sesion) {
        return personajes.change(CurrentSession.of(sesion).userId(), datos.productId(), datos.priceTc());
    }
}
