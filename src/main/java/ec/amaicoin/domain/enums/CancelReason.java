package ec.amaicoin.domain.enums;

/** Por qué se anuló un pedido. Tipo {@code cancel_reason_enum} de la base. */
public enum CancelReason {
    /** Comprobante DeUna inválido (Admin). */
    INVALID_RECEIPT,
    /** El cliente lo anuló. */
    CUSTOMER_REQUEST,
    /** No se pudo surtir. */
    OUT_OF_STOCK,
    /** Se venció sin validar el pago (revisar reembolso). */
    NOT_VERIFIED_IN_TIME,
    /** El carrito no atendió ese turno (feriado, cambio de franja o caja sin abrir). */
    NO_SERVICE,
    /** Pagado y nunca retirado: el administrador cerró el caso. */
    UNCLAIMED,
    /** Solo digital en efectivo que nadie pagó en su turno (sin falta). */
    NOT_PAID,
    /** Otra decisión administrativa. */
    ADMIN
}
