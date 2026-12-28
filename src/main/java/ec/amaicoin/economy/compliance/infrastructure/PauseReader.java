package ec.amaicoin.economy.compliance.infrastructure;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Hasta cuándo un estudiante tiene en pausa la ruleta y los juegos. */
@Component
public class PauseReader {

    private static final String CONSULTA =
            "SELECT gamification_paused_until FROM users WHERE id = ? AND gamification_paused_until > now()";

    private final JdbcTemplate jdbc;

    public PauseReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<OffsetDateTime> findActive(UUID userId) {
        return jdbc.queryForList(CONSULTA, OffsetDateTime.class, userId).stream().findFirst();
    }
}
