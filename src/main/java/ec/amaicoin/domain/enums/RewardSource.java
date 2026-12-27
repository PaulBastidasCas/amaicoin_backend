package ec.amaicoin.domain.enums;

/** De dónde salió un premio o una prenda. Tipo {@code reward_source_enum} de la base. */
public enum RewardSource {
    DEFAULT,
    PURCHASE,
    DAILY_ROULETTE,
    WEEKLY_RANKING,
    MONTHLY_AVATAR_RANKING,
    GAME_RANKING,
    PHYSICAL_CODE,
    ADMIN_GRANT,
    GAME,
    /** Premio de un nivel del Pase. */
    PASS
}
