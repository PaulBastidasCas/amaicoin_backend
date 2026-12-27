package ec.amaicoin.domain.view.security;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** Lo único que un estudiante ve de otro: su nombre público y su mejor racha. */
@Entity
@Immutable
@Table(name = "vw_public_profiles")
public class PublicProfilesView {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "public_name")
    private String publicName;

    @Column(name = "best_streak")
    private Integer bestStreak;

    /** Lo usa Hibernate. */
    protected PublicProfilesView() {
    }

    public UUID getUserId() {
        return userId;
    }

    public String getPublicName() {
        return publicName;
    }

    public Integer getBestStreak() {
        return bestStreak;
    }
}
