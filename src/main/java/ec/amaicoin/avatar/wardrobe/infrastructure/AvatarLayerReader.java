package ec.amaicoin.avatar.wardrobe.infrastructure;

import ec.amaicoin.db.report.ReportQueries;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** La consulta {@code avatar_por_capas}. Lo que lleva puesto un estudiante lo puede ver cualquiera. */
@Component
public class AvatarLayerReader {

    private record Fila(UUID userId, AvatarLayer capa) {
    }

    private final ReportQueries consultas;

    public AvatarLayerReader(ReportQueries consultas) {
        this.consultas = consultas;
    }

    /** Las capas de cada estudiante, de atrás hacia adelante, con una sola consulta para todos. */
    public Map<UUID, List<AvatarLayer>> findByUsers(Collection<UUID> usuarios) {
        String ids = usuarios.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}"));
        return consultas.list("avatar_por_capas", (fila, n) -> leer(fila), Map.of("usuarios", ids)).stream()
                .collect(Collectors.groupingBy(Fila::userId, Collectors.mapping(Fila::capa, Collectors.toList())));
    }

    private static Fila leer(ResultSet fila) throws SQLException {
        return new Fila(fila.getObject("user_id", UUID.class), new AvatarLayer(fila.getString("slot"),
                fila.getString("slot_name"), fila.getInt("max_items"), fila.getInt("sort_order"),
                List.of((String[]) fila.getArray("assets").getArray())));
    }
}
