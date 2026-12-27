package ec.amaicoin.domain.enums;

/**
 * Motivo de un movimiento de puntos, corazones, giros o cambios de personaje. Tipo {@code ledger_reason_enum} de la base.
 */
public enum LedgerReason {
    /** Puntos por compra despachada. */
    ORDER_DELIVERED,
    /** Corazones extra de regalo por una compra física. */
    ORDER_BONUS,
    /** Corazones, giros o cambios de personaje comprados. */
    PURCHASE,
    DAILY_ROULETTE,
    WEEKLY_RANKING,
    MONTHLY_AVATAR_RANKING,
    GAME_RANKING,
    PHYSICAL_CODE,
    GAME,
    /** Premio de un nivel del Pase. */
    PASS,
    SPIN_USED,
    HEART_USED,
    /** No perdió la ronda: recupera los que puso. */
    HEART_RETURNED,
    /** Usó un cambio de personaje comprado. */
    CHARACTER_CHANGE_USED,
    ADMIN_GRANT,
    ADMIN_ADJUSTMENT
}
