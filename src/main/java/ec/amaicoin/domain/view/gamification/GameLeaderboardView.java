package ec.amaicoin.domain.view.gamification;

import ec.amaicoin.domain.enums.GameDifficulty;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Público: los 100 primeros del ranking semanal en vivo de cada juego encendido, con alias.
 * <p>La vista no tiene una clave de una columna y el identificador es nominal: leída como entidad, Hibernate
 * repetiría filas. Se lee como {@link GameLeaderboardRow}.
 */
@Entity
@Immutable
@Table(name = "vw_game_leaderboard")
public class GameLeaderboardView {

    @Column(name = "game_code")
    private String gameCode;

    @Column(name = "game_name")
    private String gameName;

    @Column(name = "rank_position")
    private Integer rankPosition;

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "public_name")
    private String publicName;

    @Column(name = "best_score")
    private Integer bestScore;

    @Column(name = "reached_at")
    private OffsetDateTime reachedAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "best_level")
    private GameDifficulty bestLevel;

    /** Lo usa Hibernate. */
    protected GameLeaderboardView() {
    }

    public String getGameCode() {
        return gameCode;
    }

    public String getGameName() {
        return gameName;
    }

    public Integer getRankPosition() {
        return rankPosition;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getPublicName() {
        return publicName;
    }

    public Integer getBestScore() {
        return bestScore;
    }

    public OffsetDateTime getReachedAt() {
        return reachedAt;
    }

    public GameDifficulty getBestLevel() {
        return bestLevel;
    }
}
