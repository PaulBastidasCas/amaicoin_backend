package ec.amaicoin.domain.enums;

/** Motivo de un movimiento de TiendaCoin. Tipo {@code coin_reason_enum} de la base. */
public enum CoinReason {
    /** (+) fragmentos por compra pagada con dinero. */
    PURCHASE_CASHBACK,
    /** (+) fragmentos extra del Pase AmaiCoin. */
    PASS_BONUS,
    /** (+) premio de un nivel del Pase. */
    PASS_REWARD,
    /** (+) premio por referir o ser referido. */
    REFERRAL_BONUS,
    /** (+) partida de un juego. */
    GAME_REWARD,
    /** (+) premio del ranking semanal. */
    WEEKLY_RANKING,
    /** (+) premio del concurso de avatares. */
    MONTHLY_AVATAR_RANKING,
    /** (+) premio del ranking semanal de un juego. */
    GAME_RANKING,
    /** (+) código físico canjeado. */
    PHYSICAL_CODE,
    /** (−) pago de un pedido. */
    ORDER_PAYMENT,
    /** (+) devolución de un pedido pagado con TiendaCoin. */
    ORDER_PAYMENT_REFUND,
    /** (−) cambio de personaje después del gratuito. */
    CHARACTER_CHANGE,
    /** (−) vencimiento por inactividad. */
    EXPIRED,
    /** (+) regalo del administrador. */
    ADMIN_GRANT,
    /** (±) corrección del administrador. */
    ADMIN_ADJUSTMENT
}
