package ec.amaicoin.domain.enums;

/** Qué pide una misión del Pase. Tipo {@code pass_mission_enum} de la base. */
public enum PassMissionKind {
    /** Jugar rondas, ganadas o perdidas. */
    PLAY_GAMES,
    /** Ganar rondas. */
    WIN_GAMES,
    /** Compras de al menos min_order_usd. */
    BUY_ORDERS,
    /** Unidades de un producto o, sin producto, de cualquiera del carrito. */
    BUY_PRODUCTS
}
