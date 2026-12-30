package ec.amaicoin.db.api.avatar;

import ec.amaicoin.db.api.DbCall;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Las funciones de la base que usa el avatar: los personajes. */
@Component
public class AvatarDb {

    private final JdbcTemplate jdbc;

    public AvatarDb(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<CharacterRow> myCharacters() {
        return DbCall.of("fn_my_characters").list(jdbc, CharacterRow.class);
    }

    /** @param priceTc el precio que vio el estudiante: si cambió, no se le cobra */
    public CharacterChangeRow changeCharacter(UUID userId, UUID productId, BigDecimal priceTc) {
        return DbCall.of("fn_change_character").with("p_user_id", userId).with("p_product_id", productId)
                .with("p_price_tc", priceTc).list(jdbc, CharacterChangeRow.class).getFirst();
    }
}
