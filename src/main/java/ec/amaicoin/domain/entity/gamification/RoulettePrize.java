package ec.amaicoin.domain.entity.gamification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UuidGenerator;

/** Premios de la ruleta con su peso (nunca TiendaCoin). Escritura: JPA (ADMIN), auditada. */
@Entity
@DynamicUpdate
@Table(name = "roulette_prizes")
public class RoulettePrize {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(name = "id")
    private UUID id;

    @Column(name = "label")
    private String label;

    @Column(name = "tier")
    private String tier;

    @Column(name = "product_id")
    private UUID productId;

    @Column(name = "quantity")
    private int quantity = 1;

    @Column(name = "weight")
    private BigDecimal weight;

    @Column(name = "is_active")
    private boolean isActive = true;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected RoulettePrize() {
    }

    /**
     * {@code weight} es relativo: la probabilidad es su parte del total de los premios activos. Sin producto, no
     * entrega nada.
     */
    public RoulettePrize(String label, BigDecimal weight) {
        this.label = label;
        this.weight = weight;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public void setTier(String tier) {
        this.tier = tier;
    }

    public void setProductId(UUID productId) {
        this.productId = productId;
    }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
    }

    public void setWeight(BigDecimal weight) {
        this.weight = weight;
    }

    public void setActive(boolean active) {
        this.isActive = active;
    }

    public UUID getId() {
        return id;
    }

    public String getLabel() {
        return label;
    }

    public String getTier() {
        return tier;
    }

    public UUID getProductId() {
        return productId;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getWeight() {
        return weight;
    }

    public boolean isActive() {
        return isActive;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
