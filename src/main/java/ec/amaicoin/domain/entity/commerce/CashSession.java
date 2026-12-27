package ec.amaicoin.domain.entity.commerce;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * Caja de cada turno: apertura, ventas y conteo al cerrar. Cerrada es inmutable. API {@code fn_open_cash_session} y
 * {@code fn_close_cash_session}.
 */
@Entity
@Immutable
@Table(name = "cash_sessions")
public class CashSession {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "schedule_id")
    private UUID scheduleId;

    @Column(name = "cart_id")
    private UUID cartId;

    @Column(name = "service_date")
    private LocalDate serviceDate;

    @Column(name = "opening_amount")
    private BigDecimal openingAmount;

    @Column(name = "opened_by")
    private UUID openedBy;

    @Column(name = "opened_at")
    private OffsetDateTime openedAt;

    @Column(name = "app_cash_amount")
    private BigDecimal appCashAmount;

    @Column(name = "direct_sales_amount")
    private BigDecimal directSalesAmount;

    @Column(name = "counted_amount")
    private BigDecimal countedAmount;

    @Column(name = "difference")
    private BigDecimal difference;

    @Column(name = "note")
    private String note;

    @Column(name = "closed_by")
    private UUID closedBy;

    @Column(name = "closed_at")
    private OffsetDateTime closedAt;

    /** Lo usa Hibernate. */
    protected CashSession() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getScheduleId() {
        return scheduleId;
    }

    public UUID getCartId() {
        return cartId;
    }

    public LocalDate getServiceDate() {
        return serviceDate;
    }

    public BigDecimal getOpeningAmount() {
        return openingAmount;
    }

    public UUID getOpenedBy() {
        return openedBy;
    }

    public OffsetDateTime getOpenedAt() {
        return openedAt;
    }

    public BigDecimal getAppCashAmount() {
        return appCashAmount;
    }

    public BigDecimal getDirectSalesAmount() {
        return directSalesAmount;
    }

    public BigDecimal getCountedAmount() {
        return countedAmount;
    }

    public BigDecimal getDifference() {
        return difference;
    }

    public String getNote() {
        return note;
    }

    public UUID getClosedBy() {
        return closedBy;
    }

    public OffsetDateTime getClosedAt() {
        return closedAt;
    }
}
