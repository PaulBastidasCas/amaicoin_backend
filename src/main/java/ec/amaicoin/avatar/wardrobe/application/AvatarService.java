package ec.amaicoin.avatar.wardrobe.application;

import ec.amaicoin.avatar.wardrobe.infrastructure.AvatarLayer;
import ec.amaicoin.avatar.wardrobe.infrastructure.AvatarLayerReader;
import ec.amaicoin.avatar.wardrobe.infrastructure.WardrobeItem;
import ec.amaicoin.avatar.wardrobe.infrastructure.WardrobeReader;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.avatar.AvatarSlot;
import ec.amaicoin.domain.entity.avatar.UserAvatarEquipped;
import ec.amaicoin.domain.repository.avatar.AvatarSlotRepository;
import ec.amaicoin.domain.repository.avatar.UserAvatarEquippedRepository;
import ec.amaicoin.web.error.ApiException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Vestir al personaje, espacio por espacio (RF-AVA-01). La base comprueba que la prenda sea suya, vaya en ese espacio y
 * quepa.
 */
@Service
@DbRetry
@Transactional
public class AvatarService {

    private static final String PERSONAJE = "CHARACTER";

    private final UserAvatarEquippedRepository puestas;
    private final AvatarSlotRepository espacios;
    private final WardrobeReader lectorArmario;
    private final AvatarLayerReader lectorCapas;

    public AvatarService(UserAvatarEquippedRepository puestas, AvatarSlotRepository espacios,
            WardrobeReader lectorArmario, AvatarLayerReader lectorCapas) {
        this.puestas = puestas;
        this.espacios = espacios;
        this.lectorArmario = lectorArmario;
        this.lectorCapas = lectorCapas;
    }

    /** Las capas que dibuja la PWA, de atrás hacia adelante. */
    @Transactional(readOnly = true)
    public List<AvatarLayer> layers(UUID userId) {
        return capas(userId);
    }

    @Transactional(readOnly = true)
    public List<WardrobeItem> wardrobe(UUID userId) {
        return lectorArmario.findByUser(userId);
    }

    /**
     * En un espacio de una sola prenda reemplaza la que lleva. En uno de varias, si está lleno, hay que quitar una antes.
     * Ponerse la que ya lleva no hace nada.
     */
    public List<AvatarLayer> equip(UUID userId, UUID productId) {
        String espacio = espacioDe(userId, productId);
        List<UserAvatarEquipped> enEseEspacio = puestas.findByUserId(userId).stream()
                .filter(prenda -> prenda.getSlot().equals(espacio)).toList();
        if (enEseEspacio.stream().noneMatch(prenda -> prenda.getProductId().equals(productId))) {
            if (espacios.findById(espacio).map(AvatarSlot::getMaxItems).orElse(1) == 1) {
                enEseEspacio.forEach(puestas::delete);
            }
            puestas.save(new UserAvatarEquipped(userId, productId, espacio));
        }
        return capas(userId);
    }

    /** Quitar una prenda que no lleva no hace nada. */
    public List<AvatarLayer> unequip(UUID userId, UUID productId) {
        espacioDe(userId, productId);
        puestas.findByUserId(userId).stream().filter(prenda -> prenda.getProductId().equals(productId))
                .forEach(puestas::delete);
        puestas.flush();                                // las capas se leen por JDBC, que no espera a Hibernate
        return capas(userId);
    }

    private String espacioDe(UUID userId, UUID productId) {
        String espacio = lectorArmario.findSlot(userId, productId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "ITEM_NOT_OWNED", "Esa prenda no está en tu armario"));
        if (espacio.equals(PERSONAJE)) {
            throw new ApiException(HttpStatus.CONFLICT, "USE_CHARACTER_CHANGE",
                    "El personaje no se quita: cámbialo desde tu lista de personajes");
        }
        return espacio;
    }

    private List<AvatarLayer> capas(UUID userId) {
        return lectorCapas.findByUsers(List.of(userId)).getOrDefault(userId, List.of());
    }
}
