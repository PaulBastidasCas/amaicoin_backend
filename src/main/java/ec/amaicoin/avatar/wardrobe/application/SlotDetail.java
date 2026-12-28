package ec.amaicoin.avatar.wardrobe.application;

import ec.amaicoin.domain.entity.avatar.AvatarSlot;

/** Un espacio como lo ve el administrador, encendido o no. */
public record SlotDetail(String code, String name, int maxItems, String defaultAssetKey, int sortOrder, boolean active) {

    static SlotDetail of(AvatarSlot e) {
        return new SlotDetail(e.getCode(), e.getName(), e.getMaxItems(), e.getDefaultAssetKey(), e.getSortOrder(),
                e.isActive());
    }
}
