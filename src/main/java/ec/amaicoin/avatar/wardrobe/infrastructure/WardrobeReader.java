package ec.amaicoin.avatar.wardrobe.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** El armario de un estudiante, por espacios. Sin los personajes, que tienen su propia lista. */
@Component
public class WardrobeReader {

    private static final String CONSULTA = """
            SELECT p.id AS product_id, p.name, p.description, p.image_url, s.code AS slot, s.name AS slot_name,
                   p.avatar_asset_key AS asset_key, p.rarity, i.serial_number, p.max_supply, i.acquired_via, i.acquired_at,
                   e.id IS NOT NULL AS equipped, s.is_active AS wearable
              FROM user_avatar_items i
              JOIN products p ON p.id = i.product_id
              JOIN avatar_slots s ON s.code = p.avatar_slot
              LEFT JOIN user_avatar_equipped e ON e.user_id = i.user_id AND e.product_id = i.product_id
             WHERE i.user_id = ? AND s.code <> 'CHARACTER'
             ORDER BY s.sort_order, s.code, p.name, p.id""";

    private final JdbcTemplate jdbc;

    public WardrobeReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<WardrobeItem> findByUser(UUID userId) {
        return jdbc.query(CONSULTA, DataClassRowMapper.newInstance(WardrobeItem.class), userId);
    }

    /** En qué espacio va una prenda, o el personaje, del estudiante. Vacío si no es suya. */
    public Optional<String> findSlot(UUID userId, UUID productId) {
        return jdbc.queryForList("SELECT p.avatar_slot FROM user_avatar_items i JOIN products p ON p.id = i.product_id"
                + " WHERE i.user_id = ? AND i.product_id = ?", String.class, userId, productId).stream().findFirst();
    }
}
