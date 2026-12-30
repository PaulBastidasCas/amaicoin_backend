package ec.amaicoin.security.account.application;

import ec.amaicoin.web.support.PersonName;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Un {@code displayName} vacío quita el alias; qué puede llevar lo decide {@link ec.amaicoin.web.support.PublicName}. */
public record ProfileData(
        @NotBlank @Size(max = 120) @Pattern(regexp = PersonName.PATTERN, message = PersonName.MESSAGE) String fullName,
        @Size(max = 40) String displayName) {
}
