package ec.amaicoin.domain.enums;

/** Estados de un pedido. Entregado, anulado y no retirado son finales. Tipo {@code order_status_enum} de la base. */
public enum OrderStatus {
    /** DeUna: comprobante subido, falta validación del Admin. */
    PENDING_VERIFICATION,
    /** Efectivo: se cobra al entregar. */
    PENDING_CASH,
    /** Pago confirmado (DeUna validado o TiendaCoin debitado). */
    VERIFIED,
    /** Entregado (cierra la venta y dispara recompensas). */
    DELIVERED,
    /** Anulado (ver cancel_reason). */
    CANCELLED,
    /** No retirado al cierre del turno. */
    ABANDONED
}
