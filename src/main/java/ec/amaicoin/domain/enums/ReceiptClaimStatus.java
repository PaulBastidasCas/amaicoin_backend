package ec.amaicoin.domain.enums;

/** En qué va el reclamo de un comprobante rechazado. Tipo {@code receipt_claim_status_enum} de la base. */
public enum ReceiptClaimStatus {
    /** El cliente pidió que se revise otra vez su captura. */
    OPEN,
    /** El dinero sí llegó: la marca se quita y se le devuelve. */
    PAYMENT_FOUND,
    /** No llegó, pero fue un error sin mala fe: deja de contar como falso. */
    HONEST_MISTAKE,
    /** La captura no era de un pago: todo queda como estaba. */
    REJECTED
}
