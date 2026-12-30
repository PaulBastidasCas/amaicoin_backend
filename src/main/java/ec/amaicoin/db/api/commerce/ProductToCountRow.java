package ec.amaicoin.db.api.commerce;

import java.util.UUID;

/** Un producto que hay que contar para cerrar una caja. No trae cuántas unidades se esperan. */
public record ProductToCountRow(UUID productId, String productName, String imageUrl) {
}
