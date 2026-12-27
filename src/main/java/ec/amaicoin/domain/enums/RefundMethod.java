package ec.amaicoin.domain.enums;

/** Cómo se devolvió lo pagado. Tipo {@code refund_method_enum} de la base. */
public enum RefundMethod {
    /** Dinero devuelto por DeUna (exige referencia). */
    DEUNA,
    /** Dinero devuelto en efectivo (exige número de recibo). */
    CASH,
    /** TiendaCoin devuelto solo, únicamente si el pedido se pagó con TiendaCoin. */
    STORE_COIN
}
