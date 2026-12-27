package ec.amaicoin.domain.entity.economy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;

/**
 * Parámetros del negocio con tipo, rango admitido y protección (sensible o bloqueado). Escritura: JPA solo la
 * columna value (ADMIN); el propietario crea y bloquea. Su historial está en {@code audit_log}.
 */
@Entity
@DynamicUpdate
@Table(name = "app_settings")
public class AppSetting {

    @Id
    @Column(name = "key")
    private String key;

    @Column(name = "value", insertable = false)
    private String value;

    @Column(name = "value_type", insertable = false, updatable = false)
    private String valueType;

    @Column(name = "min_value", insertable = false, updatable = false)
    private BigDecimal minValue;

    @Column(name = "max_value", insertable = false, updatable = false)
    private BigDecimal maxValue;

    @Column(name = "is_sensitive", insertable = false, updatable = false)
    private boolean isSensitive;

    @Column(name = "is_locked", insertable = false, updatable = false)
    private boolean isLocked;

    @Column(name = "description", insertable = false, updatable = false)
    private String description;

    @Column(name = "updated_by", insertable = false, updatable = false)
    private UUID updatedBy;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected AppSetting() {
    }

    public void setValue(String value) {
        this.value = value;
    }

    public String getKey() {
        return key;
    }

    public String getValue() {
        return value;
    }

    public String getValueType() {
        return valueType;
    }

    public BigDecimal getMinValue() {
        return minValue;
    }

    public BigDecimal getMaxValue() {
        return maxValue;
    }

    public boolean isSensitive() {
        return isSensitive;
    }

    public boolean isLocked() {
        return isLocked;
    }

    public String getDescription() {
        return description;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
