package ec.amaicoin.avatar.wardrobe.infrastructure;

import java.util.List;

/**
 * Un espacio del avatar con los dibujos que lleva, o el de por defecto si no lleva nada. {@code assets} son los nombres de
 * los dibujos en la PWA.
 */
public record AvatarLayer(String slot, String slotName, int maxItems, int sortOrder, List<String> assets) {
}
