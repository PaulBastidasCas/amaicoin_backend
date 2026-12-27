package ec.amaicoin.domain.enums;

/** Con qué se paga un pedido. Tipo {@code payment_method_enum} de la base. */
public enum PaymentMethod {
    /** Transferencia con comprobante validado por el Admin. */
    DEUNA,
    /** Efectivo al retirar en el carrito. */
    CASH,
    /** TiendaCoin: se debita al crear el pedido. */
    STORE_COIN
}
