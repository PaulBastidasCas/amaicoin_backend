package ec.amaicoin.domain.entity.commerce;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UuidGenerator;

/** Vendedores asignados a cada carrito. Escritura: JPA (INSERT y DELETE, ADMIN), auditada. */
@Entity
@DynamicUpdate
@Table(name = "cart_staff")
public class CartStaff {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(name = "id")
    private UUID id;

    @Column(name = "cart_id", updatable = false)
    private UUID cartId;

    @Column(name = "user_id", updatable = false)
    private UUID userId;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    /** Lo usa Hibernate. */
    protected CartStaff() {
    }

    public CartStaff(UUID cartId, UUID userId) {
        this.cartId = cartId;
        this.userId = userId;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCartId() {
        return cartId;
    }

    public UUID getUserId() {
        return userId;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
