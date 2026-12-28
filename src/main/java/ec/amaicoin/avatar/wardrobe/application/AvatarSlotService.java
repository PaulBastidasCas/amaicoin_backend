package ec.amaicoin.avatar.wardrobe.application;

import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.avatar.AvatarSlot;
import ec.amaicoin.domain.repository.avatar.AvatarSlotRepository;
import ec.amaicoin.web.error.ApiException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los espacios del avatar, que configura el administrador. No se borran, porque hay prendas que los usan: se apagan. */
@Service
@DbRetry
@Transactional
public class AvatarSlotService {

    private static final String PERSONAJE = "CHARACTER";

    private final AvatarSlotRepository espacios;

    public AvatarSlotService(AvatarSlotRepository espacios) {
        this.espacios = espacios;
    }

    /** De atrás hacia adelante. */
    @Transactional(readOnly = true)
    public List<SlotDetail> list() {
        return espacios.findAllByOrderBySortOrderAscCodeAsc().stream().map(SlotDetail::of).toList();
    }

    public SlotDetail create(SlotData datos) {
        if (espacios.existsById(datos.code())) {
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE", "Ya hay un espacio con ese código");
        }
        return guardar(new AvatarSlot(datos.code(), datos.name()), datos);
    }

    public SlotDetail update(String code, SlotData datos) {
        if (!code.equals(datos.code())) {
            throw new ApiException(HttpStatus.CONFLICT, "SLOT_CODE_IMMUTABLE", "El código de un espacio no cambia");
        }
        if (code.equals(PERSONAJE) && (!datos.active() || datos.maxItems() != 1)) {
            throw new ApiException(HttpStatus.CONFLICT, "CHARACTER_SLOT_FIXED",
                    "El espacio del personaje siempre está encendido y admite uno solo");
        }
        return guardar(espacios.findById(code).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "SLOT_NOT_FOUND", "Ese espacio no existe")), datos);
    }

    private SlotDetail guardar(AvatarSlot espacio, SlotData datos) {
        espacio.setName(datos.name().strip());
        espacio.setMaxItems(datos.maxItems());
        espacio.setDefaultAssetKey(datos.defaultAssetKey());
        espacio.setSortOrder(datos.sortOrder());
        espacio.setActive(datos.active());
        return SlotDetail.of(espacios.save(espacio));
    }
}
