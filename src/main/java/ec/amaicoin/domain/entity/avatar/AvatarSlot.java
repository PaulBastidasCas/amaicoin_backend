package ec.amaicoin.domain.entity.avatar;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import org.hibernate.annotations.DynamicUpdate;

/**
 * Espacios del avatar (estilo Roblox) con capacidad y orden de capas. CHARACTER, el personaje, siempre está activo
 * y admite uno. Escritura: JPA (ADMIN).
 */
@Entity
@DynamicUpdate
@Table(name = "avatar_slots")
public class AvatarSlot {

    @Id
    @Column(name = "code")
    private String code;

    @Column(name = "name")
    private String name;

    @Column(name = "max_items")
    private int maxItems = 1;

    @Column(name = "default_asset_key")
    private String defaultAssetKey;

    @Column(name = "sort_order")
    private int sortOrder;

    @Column(name = "is_active")
    private boolean isActive = true;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected AvatarSlot() {
    }

    /** El código no cambia después. */
    public AvatarSlot(String code, String name) {
        this.code = code;
        this.name = name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setMaxItems(int maxItems) {
        this.maxItems = maxItems;
    }

    public void setDefaultAssetKey(String defaultAssetKey) {
        this.defaultAssetKey = defaultAssetKey;
    }

    public void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }

    public void setActive(boolean active) {
        this.isActive = active;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public int getMaxItems() {
        return maxItems;
    }

    public String getDefaultAssetKey() {
        return defaultAssetKey;
    }

    public int getSortOrder() {
        return sortOrder;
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
