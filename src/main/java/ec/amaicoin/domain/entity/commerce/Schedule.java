package ec.amaicoin.domain.entity.commerce;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UuidGenerator;

/** Franjas de atención por carrito, escuela y día ISO; sin solapamiento por carrito. Escritura: JPA (ADMIN). */
@Entity
@DynamicUpdate
@Table(name = "schedules")
public class Schedule {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(name = "id")
    private UUID id;

    @Column(name = "cart_id")
    private UUID cartId;

    @Column(name = "location_id")
    private UUID locationId;

    @Column(name = "slot_name")
    private String slotName;

    @Column(name = "day_of_week")
    private int dayOfWeek;

    @Column(name = "start_time")
    private LocalTime startTime;

    @Column(name = "end_time")
    private LocalTime endTime;

    @Column(name = "is_active")
    private boolean isActive = true;

    @Version
    @Column(name = "version")
    private long version;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected Schedule() {
    }

    /** {@code dayOfWeek} va de 1 (lunes) a 7 (domingo). */
    public Schedule(UUID cartId, UUID locationId, String slotName, int dayOfWeek, LocalTime startTime,
            LocalTime endTime) {
        this.cartId = cartId;
        this.locationId = locationId;
        this.slotName = slotName;
        this.dayOfWeek = dayOfWeek;
        this.startTime = startTime;
        this.endTime = endTime;
    }

    public void setCartId(UUID cartId) {
        this.cartId = cartId;
    }

    public void setLocationId(UUID locationId) {
        this.locationId = locationId;
    }

    public void setSlotName(String slotName) {
        this.slotName = slotName;
    }

    public void setDayOfWeek(int dayOfWeek) {
        this.dayOfWeek = dayOfWeek;
    }

    public void setStartTime(LocalTime startTime) {
        this.startTime = startTime;
    }

    public void setEndTime(LocalTime endTime) {
        this.endTime = endTime;
    }

    public void setActive(boolean active) {
        this.isActive = active;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCartId() {
        return cartId;
    }

    public UUID getLocationId() {
        return locationId;
    }

    public String getSlotName() {
        return slotName;
    }

    public int getDayOfWeek() {
        return dayOfWeek;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public boolean isActive() {
        return isActive;
    }

    public long getVersion() {
        return version;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
