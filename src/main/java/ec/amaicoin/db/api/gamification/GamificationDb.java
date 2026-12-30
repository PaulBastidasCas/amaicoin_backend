package ec.amaicoin.db.api.gamification;

import ec.amaicoin.db.api.DbCall;
import ec.amaicoin.domain.enums.GameDifficulty;
import ec.amaicoin.domain.enums.RankingKind;
import ec.amaicoin.domain.enums.WalletCurrency;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Las funciones de la base que usa la gamificación: juegos, ruleta, códigos, premios y rankings. */
@Component
public class GamificationDb {

    /** El mejor puntaje de la semana en un juego y su puesto. */
    public record GameWeek(int bestScore, int rankPosition) {
    }

    private final JdbcTemplate jdbc;

    public GamificationDb(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Los juegos encendidos y lo que le toca al actor en cada uno. */
    public List<GameRow> games() {
        return DbCall.of("fn_get_games").list(jdbc, GameRow.class);
    }

    /** Los niveles de todos los juegos encendidos, del más fácil al más difícil. */
    public List<GameLevelRow> gameLevels() {
        return DbCall.of("fn_get_game_levels").list(jdbc, GameLevelRow.class);
    }

    /** Vacío si el actor todavía no puntúa esta semana en ese juego. */
    public Optional<GameWeek> myGameWeek(String gameCode) {
        return DbCall.of("fn_my_game_week").with("p_game_code", gameCode).list(jdbc, GameWeek.class).stream().findFirst();
    }

    /** ¿Todavía no puede jugar porque le falta retirar una compra pagada con dinero? */
    public boolean gamesNeedPurchase(UUID userId) {
        return DbCall.of("fn_games_need_purchase").with("p_user_id", userId).one(jdbc, (fila, n) -> fila.getBoolean(1));
    }

    public GameSessionRow startGame(UUID userId, String gameCode, GameDifficulty level) {
        return DbCall.of("fn_game_start").with("p_user_id", userId).with("p_game_code", gameCode)
                .withOptionalEnum("p_level", "game_level_enum", level).list(jdbc, GameSessionRow.class).getFirst();
    }

    /** @param detailsJson un objeto JSON, o {@code null} */
    public GameSessionRow finishGame(UUID sessionId, UUID userId, boolean won, int score, Integer heartsLeft,
            String detailsJson) {
        DbCall llamada = DbCall.of("fn_game_finish").with("p_session_id", sessionId).with("p_user_id", userId)
                .with("p_won", won).with("p_score", score).withOptional("p_hearts_left", heartsLeft);
        if (detailsJson != null) {
            llamada.withCast("p_details", "jsonb", detailsJson);
        }
        return llamada.list(jdbc, GameSessionRow.class).getFirst();
    }

    public GameSessionRow abandonGame(UUID sessionId, UUID userId) {
        return DbCall.of("fn_game_abandon").with("p_session_id", sessionId).with("p_user_id", userId)
                .list(jdbc, GameSessionRow.class).getFirst();
    }

    public void voidGameSession(UUID sessionId, String note) {
        DbCall.of("fn_admin_void_game_session").with("p_session_id", sessionId).with("p_note", note).run(jdbc);
    }

    public void resetGameProgress(UUID userId, String gameCode, String note) {
        DbCall.of("fn_admin_reset_game_progress").with("p_user_id", userId).with("p_game_code", gameCode)
                .with("p_note", note).run(jdbc);
    }

    public SpinRow spinRoulette(UUID userId, boolean extraSpin) {
        return DbCall.of("fn_spin_roulette").with("p_user_id", userId).with("p_use_extra_spin", extraSpin)
                .list(jdbc, SpinRow.class).getFirst();
    }

    public RedeemedCodeRow redeemCode(UUID userId, String code) {
        return DbCall.of("fn_redeem_code").with("p_user_id", userId).with("p_code", code)
                .list(jdbc, RedeemedCodeRow.class).getFirst();
    }

    /** Va con un producto digital o con TiendaCoin, no con los dos. */
    public List<String> generateCodes(UUID productId, int count, int quantity, OffsetDateTime expiresAt,
            int maxRedemptions, String prefix, BigDecimal storeCoin) {
        return DbCall.of("fn_generate_physical_codes")
                .withCast("p_reward_product_id", "uuid", productId == null ? null : productId.toString())
                .with("p_count", count).with("p_reward_quantity", quantity).withOptional("p_expires_at", expiresAt)
                .with("p_max_redemptions", maxRedemptions).with("p_prefix", prefix)
                .withOptional("p_reward_store_coin", storeCoin).list(jdbc, (fila, n) -> fila.getString(1));
    }

    /** Regala un producto. Es falso si esa solicitud ya se había aplicado. */
    public boolean grantReward(UUID userId, UUID productId, int quantity, String note, String requestKey) {
        return DbCall.of("fn_admin_grant_reward").with("p_user_id", userId).with("p_product_id", productId)
                .with("p_quantity", quantity).with("p_note", note).with("p_request_key", requestKey)
                .one(jdbc, (fila, n) -> fila.getBoolean(1));
    }

    public void extendReward(UUID rewardId, int days, String note) {
        DbCall.of("fn_admin_extend_reward").with("p_reward_id", rewardId).with("p_days", days).with("p_note", note)
                .run(jdbc);
    }

    /** @param gameCode solo con los corazones; con lo demás, {@code null} */
    public boolean adjustWallet(UUID userId, WalletCurrency currency, int delta, String note, String requestKey,
            String gameCode) {
        return DbCall.of("fn_admin_wallet_adjust").with("p_user_id", userId)
                .withEnum("p_currency", "wallet_currency_enum", currency).with("p_delta", delta).with("p_note", note)
                .with("p_request_key", requestKey).withOptional("p_game_code", gameCode)
                .one(jdbc, (fila, n) -> fila.getBoolean(1));
    }

    public void expireRewards() {
        jdbc.execute("CALL sp_expire_rewards()");
    }

    /** Cierra el último periodo y los anteriores que quedaron pendientes. Repetirlo no premia dos veces. */
    public void closeRanking(RankingKind kind) {
        jdbc.update("CALL sp_close_ranking(?::ranking_kind_enum)", kind.name());
    }
}
