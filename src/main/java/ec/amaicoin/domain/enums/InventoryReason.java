package ec.amaicoin.domain.enums;

/** Motivo de un movimiento de stock. Tipo {@code inventory_reason_enum} de la base. */
public enum InventoryReason {
    RESTOCK,
    ORDER_RESERVED,
    ORDER_RELEASED,
    ADJUSTMENT,
    SHRINKAGE,
    /** (−) vendido en el carrito sin pedido. */
    DIRECT_SALE,
    /** (+) venta directa anulada. */
    DIRECT_SALE_VOID
}
