package ec.amaicoin.security.auth.infrastructure;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Las contraseñas más usadas de las filtraciones conocidas (SecLists, licencia MIT: AVISOS.md): son las primeras que se prueban. */
@Component
public class LeakedPasswords {

    private final Set<String> conocidas;

    public LeakedPasswords() {
        try (BufferedReader lista = new BufferedReader(new InputStreamReader(
                new ClassPathResource("security/contrasenas-filtradas.txt").getInputStream(), StandardCharsets.UTF_8))) {
            this.conocidas = lista.lines().collect(Collectors.toUnmodifiableSet());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** Sin distinguir mayúsculas: «Password123» es tan fácil como «password123». */
    public boolean contains(String clave) {
        return conocidas.contains(PasswordHasher.normalizar(clave).toLowerCase(Locale.ROOT));
    }
}
