package ec.amaicoin.security.audit.infrastructure;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.SliceImpl;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** La bitácora con los nombres de quien hizo cada cambio y de la cuenta afectada. Del último al primero. */
@Component
public class AuditReader {

    private static final String CONSULTA = """
            SELECT a.id, a.created_at, a.category, a.action, a.actor_id, q.full_name AS actor_name,
                   a.subject_user_id AS subject_id, s.full_name AS subject_name, a.table_name, a.row_key, a.changes, a.detail
              FROM audit_log a
              LEFT JOIN users q ON q.id = a.actor_id
              LEFT JOIN users s ON s.id = a.subject_user_id
             WHERE (CAST(:desde AS date) IS NULL OR a.created_at >= fn_local_midnight(CAST(:desde AS date)))
               AND (CAST(:hasta AS date) IS NULL OR a.created_at < fn_local_midnight(CAST(:hasta AS date) + 1))
               AND (CAST(:clase AS audit_category_enum) IS NULL OR a.category = CAST(:clase AS audit_category_enum))
               AND (CAST(:tabla AS text) IS NULL OR a.table_name = CAST(:tabla AS text))
               AND (CAST(:autor AS uuid) IS NULL OR a.actor_id = CAST(:autor AS uuid))
               AND (CAST(:cuenta AS uuid) IS NULL OR a.subject_user_id = CAST(:cuenta AS uuid))
             ORDER BY a.id DESC
             LIMIT :filas OFFSET :salto""";

    private final NamedParameterJdbcTemplate jdbc;

    public AuditReader(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Slice<AuditEntry> find(AuditFilter filtro, Pageable pagina) {
        int tamano = pagina.getPageSize();
        List<AuditEntry> filas = jdbc.query(CONSULTA, new MapSqlParameterSource()
                .addValue("desde", texto(filtro.from())).addValue("hasta", texto(filtro.to()))
                .addValue("clase", texto(filtro.category())).addValue("tabla", filtro.table())
                .addValue("autor", texto(filtro.actorId())).addValue("cuenta", texto(filtro.subjectId()))
                .addValue("filas", tamano + 1).addValue("salto", pagina.getOffset()),
                DataClassRowMapper.newInstance(AuditEntry.class));    // una fila de más, para saber si hay otra página
        return new SliceImpl<>(filas.stream().limit(tamano).toList(), pagina, filas.size() > tamano);
    }

    private static String texto(Object valor) {
        return valor == null ? null : valor.toString();
    }
}
