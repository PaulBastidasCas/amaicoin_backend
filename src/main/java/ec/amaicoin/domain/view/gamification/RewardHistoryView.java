package ec.amaicoin.domain.view.gamification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * Estudiante (los suyos) y ADMIN: todos los premios recibidos, leídos de los libros. Filtra por {@code user_id}:
 * así usa sus índices.
 * <p>La vista no tiene una clave de una columna y el identificador es nominal: leída como entidad, Hibernate
 * repetiría filas. Se lee como {@link RewardHistoryRow}.
 */
@Entity
@Immutable
@Table(name = "vw_reward_history")
public class RewardHistoryView {

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "source")
    private String source;

    @Column(name = "reward")
    private String reward;

    @Column(name = "quantity")
    private BigDecimal quantity;

    @Id
    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    /** Lo usa Hibernate. */
    protected RewardHistoryView() {
    }

    public UUID getUserId() {
        return userId;
    }

    public String getSource() {
        return source;
    }

    public String getReward() {
        return reward;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
