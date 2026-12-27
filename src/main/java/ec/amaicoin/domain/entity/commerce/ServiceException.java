package ec.amaicoin.domain.entity.commerce;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UuidGenerator;

/**
 * Días o turnos sin atención (feriados, suspensiones). Escritura: JPA (INSERT y DELETE, ADMIN), auditada. Al
 * insertarla se anula el efectivo de ese turno sin penalizar y se amplía lo pagado (igual que al cambiar o
 * desactivar una franja, un carrito o una escuela).
 */
@Entity
@DynamicUpdate
@Table(name = "service_exceptions")
public class ServiceException {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(name = "id")
    private UUID id;

    @Column(name = "service_day", updatable = false)
    private LocalDate serviceDay;

    @Column(name = "location_id", updatable = false)
    private UUID locationId;

    @Column(name = "schedule_id", updatable = false)
    private UUID scheduleId;

    @Column(name = "reason", updatable = false)
    private String reason;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    /** Lo usa Hibernate. */
    protected ServiceException() {
    }

    /** Sin escuela ni turno, el día se suspende en todas partes. */
    public ServiceException(LocalDate serviceDay, UUID locationId, UUID scheduleId, String reason) {
        this.serviceDay = serviceDay;
        this.locationId = locationId;
        this.scheduleId = scheduleId;
        this.reason = reason;
    }

    public UUID getId() {
        return id;
    }

    public LocalDate getServiceDay() {
        return serviceDay;
    }

    public UUID getLocationId() {
        return locationId;
    }

    public UUID getScheduleId() {
        return scheduleId;
    }

    public String getReason() {
        return reason;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
