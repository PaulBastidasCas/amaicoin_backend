package ec.amaicoin.security.auth.api;

import ec.amaicoin.web.support.PersonName;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(@NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(min = 2, max = 120) @Pattern(regexp = PersonName.PATTERN, message = PersonName.MESSAGE)
        String fullName) {
}
