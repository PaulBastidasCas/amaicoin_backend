package ec.amaicoin.domain.view.avatar;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** Público: concurso de avatares del mes en vivo. */
@Entity
@Immutable
@Table(name = "vw_monthly_avatar_leaderboard")
public class MonthlyAvatarLeaderboardView {

    @Column(name = "rank_position")
    private Integer rankPosition;

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "public_name")
    private String publicName;

    @Column(name = "monthly_votes")
    private Integer monthlyVotes;

    /** Lo usa Hibernate. */
    protected MonthlyAvatarLeaderboardView() {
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

    public Integer getMonthlyVotes() {
        return monthlyVotes;
    }
}
