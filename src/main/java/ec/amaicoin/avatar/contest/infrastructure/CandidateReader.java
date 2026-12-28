package ec.amaicoin.avatar.contest.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.SliceImpl;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Los estudiantes por los que se puede votar. Cada votante los ve en un orden al azar que no cambia en todo el mes: así
 * nadie sale siempre primero y las páginas no se cruzan.
 */
@Component
public class CandidateReader {

    /** De otro estudiante, solo su nombre público. */
    public record Candidate(UUID userId, String publicName) {
    }

    private static final String CONSULTA = """
            SELECT p.user_id, p.public_name
              FROM vw_public_profiles p
             WHERE p.user_id <> ?
             ORDER BY md5(p.user_id::text || ?::text || fn_month_start(fn_local_today())), p.user_id
             LIMIT ? OFFSET ?""";

    private final JdbcTemplate jdbc;

    public CandidateReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Slice<Candidate> findFor(UUID votante, Pageable pagina) {
        int tamano = pagina.getPageSize();
        List<Candidate> filas = jdbc.query(CONSULTA, DataClassRowMapper.newInstance(Candidate.class), votante, votante,
                tamano + 1, pagina.getOffset());              // una de más, para saber si hay otra página
        return new SliceImpl<>(filas.stream().limit(tamano).toList(), pagina, filas.size() > tamano);
    }

    /** A quiénes votó este mes. */
    public List<UUID> findVotedBy(UUID votante) {
        return jdbc.queryForList("SELECT target_user_id FROM avatar_votes WHERE voter_id = ?"
                + " AND period_month = fn_month_start(fn_local_today())", UUID.class, votante);
    }
}
