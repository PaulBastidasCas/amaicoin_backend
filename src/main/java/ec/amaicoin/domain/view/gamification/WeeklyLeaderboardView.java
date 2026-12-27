package ec.amaicoin.domain.view.gamification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** Público: ranking semanal en vivo con alias y avatar. */
@Entity
@Immutable
@Table(name = "vw_weekly_leaderboard")
public class WeeklyLeaderboardView {

    @Column(name = "rank_position")
    private Integer rankPosition;

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "public_name")
    private String publicName;

    @Column(name = "weekly_points")
    private Integer weeklyPoints;

    @Column(name = "last_point_at")
    private OffsetDateTime lastPointAt;

    /** Lo usa Hibernate. */
    protected WeeklyLeaderboardView() {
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

    public Integer getWeeklyPoints() {
        return weeklyPoints;
    }

    public OffsetDateTime getLastPointAt() {
        return lastPointAt;
    }
}
