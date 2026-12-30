package ec.amaicoin.avatar.character.application;

import ec.amaicoin.db.api.avatar.AvatarDb;
import ec.amaicoin.db.api.avatar.CharacterChangeRow;
import ec.amaicoin.db.error.DbRetry;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** El personaje del estudiante (RF-AVA-03). Los que están a la venta salen en el catálogo digital. */
@Service
@DbRetry
@Transactional
public class CharacterService {

    private final AvatarDb db;

    public CharacterService(AvatarDb db) {
        this.db = db;
    }

    /** Primero el que lleva puesto. */
    @Transactional(readOnly = true)
    public List<CharacterOption> list() {
        return db.myCharacters().stream().map(CharacterOption::of).toList();
    }

    /** Usa primero los cambios gratis, después los comprados y al final TiendaCoin. Pedir el que ya lleva no cobra. */
    public CharacterChangeRow change(UUID userId, UUID productId, BigDecimal precioVisto) {
        return db.changeCharacter(userId, productId, precioVisto);
    }
}
