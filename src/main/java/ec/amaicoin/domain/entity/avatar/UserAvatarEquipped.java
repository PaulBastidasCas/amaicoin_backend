package ec.amaicoin.domain.entity.avatar;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UuidGenerator;

/**
 * Ítems que el avatar lleva puestos por espacio. Lectura pública; escritura: JPA (INSERT y DELETE, solo el propio),
 * salvo el personaje: {@code fn_change_character}.
 * <p>Cambiar una prenda es borrar la que lleva y guardar la nueva.
 */
@Entity
@DynamicUpdate
@Table(name = "user_avatar_equipped")
public class UserAvatarEquipped {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(name = "id")
    private UUID id;

    @Column(name = "user_id", updatable = false)
    private UUID userId;

    @Column(name = "product_id", updatable = false)
    private UUID productId;

    @Column(name = "slot", updatable = false)
    private String slot;

    @Column(name = "equipped_at", insertable = false, updatable = false)
    private OffsetDateTime equippedAt;

    /** Lo usa Hibernate. */
    protected UserAvatarEquipped() {
    }

    public UserAvatarEquipped(UUID userId, UUID productId, String slot) {
        this.userId = userId;
        this.productId = productId;
        this.slot = slot;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getProductId() {
        return productId;
    }

    public String getSlot() {
        return slot;
    }

    public OffsetDateTime getEquippedAt() {
        return equippedAt;
    }
}
