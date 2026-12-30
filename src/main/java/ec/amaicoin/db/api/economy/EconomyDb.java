package ec.amaicoin.db.api.economy;

import ec.amaicoin.db.api.DbCall;
import ec.amaicoin.domain.enums.CoinReason;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Las funciones de la base que usa la economía: TiendaCoin, promociones, referidos, el Pase y los documentos. */
@Component
public class EconomyDb {

    private final JdbcTemplate jdbc;

    public EconomyDb(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Regala o corrige TiendaCoin. Es falso si esa solicitud ya se había aplicado. */
    public boolean adjustCoins(UUID userId, BigDecimal amount, String note, CoinReason reason, String requestKey) {
        return DbCall.of("fn_coin_admin_adjust").with("p_user_id", userId).with("p_amount", amount)
                .with("p_note", note).withEnum("p_reason", "coin_reason_enum", reason).with("p_request_key", requestKey)
                .one(jdbc, (fila, n) -> fila.getBoolean(1));
    }

    /** Las promociones vigentes, con los cupos que le quedan al actor. */
    public List<PromotionRow> promotions() {
        return DbCall.of("fn_get_promotions").list(jdbc, PromotionRow.class);
    }

    /** Publica la versión siguiente y devuelve su número. */
    public int publishLegalDocument(String code, String title, String url, String sha256) {
        return DbCall.of("fn_publish_legal_document").with("p_code", code).with("p_title", title).with("p_url", url)
                .with("p_sha256", sha256).one(jdbc, (fila, n) -> fila.getInt("version"));
    }

    /** Con 0 días levanta la pausa, y solo lo puede hacer un administrador. */
    public OffsetDateTime pauseGamification(UUID userId, int days) {
        return DbCall.of("fn_pause_gamification").with("p_user_id", userId).with("p_days", days)
                .one(jdbc, (fila, n) -> fila.getObject("gamification_paused_until", OffsetDateTime.class));
    }

    public void setReferrer(UUID userId, String referralCode) {
        DbCall.of("fn_set_referrer").with("p_user_id", userId).with("p_referral_code", referralCode).run(jdbc);
    }

    /** Vacío si no hay una temporada en curso. */
    public Optional<PassRow> myPass() {
        return DbCall.of("fn_get_pass").list(jdbc, PassRow.class).stream().findFirst();
    }

    public List<PassMissionRow> myPassMissions() {
        return DbCall.of("fn_get_pass_missions").list(jdbc, PassMissionRow.class);
    }

    public List<PassRewardRow> myPassRewards() {
        return DbCall.of("fn_get_pass_rewards").list(jdbc, PassRewardRow.class);
    }

    /** Un borrador copiado de la última temporada. Sin nombre, lo pone la base. */
    public UUID createPassSeason(String name) {
        return DbCall.of("fn_admin_create_pass_season").withOptional("p_name", name)
                .one(jdbc, (fila, n) -> fila.getObject("id", UUID.class));
    }

    /** Sin {@code startsOn} le quita la fecha; sin {@code endsOn} dura lo que diga el parámetro. */
    public void schedulePassSeason(UUID seasonId, LocalDate startsOn, LocalDate endsOn) {
        DbCall.of("fn_admin_schedule_pass_season").with("p_season_id", seasonId)
                .withCast("p_starts_on", "date", startsOn == null ? null : startsOn.toString())
                .withOptional("p_ends_on", endsOn).run(jdbc);
    }

    /** Es falso si ya lo tenía. */
    public boolean grantPass(UUID userId, String note) {
        return DbCall.of("fn_admin_grant_pass").with("p_user_id", userId).with("p_note", note)
                .one(jdbc, (fila, n) -> fila.getBoolean(1));
    }

    /** Programa la siguiente temporada del Pase si ya toca. */
    public void rollPassSeason() {
        jdbc.execute("CALL sp_roll_pass_season()");
    }

    public void expireInactiveCoins() {
        jdbc.execute("CALL sp_expire_inactive_coins()");
    }

    public void acceptLegalDocument(UUID userId, String code) {
        DbCall.of("fn_accept_legal_document").with("p_user_id", userId).with("p_code", code).run(jdbc);
    }
}
