package ec.amaicoin.commerce.cash.infrastructure;

import java.math.BigDecimal;
import java.util.UUID;

/** Un producto que se puede vender sin pedido en un carrito. */
public record SellableProduct(UUID productId, String productName, String imageUrl, BigDecimal price, int stock) {
}
