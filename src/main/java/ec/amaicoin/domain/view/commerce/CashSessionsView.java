package ec.amaicoin.domain.view.commerce;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** Vendedor (sus carritos) y ADMIN: cajas por turno con lo esperado, lo contado y la diferencia. */
@Entity
@Immutable
@Table(name = "vw_cash_sessions")
public class CashSessionsView {

    @Id
    @Column(name = "cash_session_id")
    private UUID cashSessionId;

    @Column(name = "business_date")
    private LocalDate businessDate;

    @Column(name = "cart_id")
    private UUID cartId;

    @Column(name = "cart_name")
    private String cartName;

    @Column(name = "location_name")
    private String locationName;

    @Column(name = "schedule_id")
    private UUID scheduleId;

    @Column(name = "slot_name")
    private String slotName;

    @Column(name = "start_time")
    private LocalTime startTime;

    @Column(name = "end_time")
    private LocalTime endTime;

    @Column(name = "status")
    private String status;

    @Column(name = "opening_amount")
    private BigDecimal openingAmount;

    @Column(name = "app_cash_amount")
    private BigDecimal appCashAmount;

    @Column(name = "app_cash_orders")
    private Long appCashOrders;

    @Column(name = "direct_sales_amount")
    private BigDecimal directSalesAmount;

    @Column(name = "registered_sales_amount")
    private BigDecimal registeredSalesAmount;

    @Column(name = "expected_amount")
    private BigDecimal expectedAmount;

    @Column(name = "counted_amount")
    private BigDecimal countedAmount;

    @Column(name = "difference")
    private BigDecimal difference;

    @Column(name = "note")
    private String note;

    @Column(name = "opened_by_name")
    private String openedByName;

    @Column(name = "opened_at")
    private OffsetDateTime openedAt;

    @Column(name = "closed_by_name")
    private String closedByName;

    @Column(name = "closed_at")
    private OffsetDateTime closedAt;

    /** Lo usa Hibernate. */
    protected CashSessionsView() {
    }

    public UUID getCashSessionId() {
        return cashSessionId;
    }

    public LocalDate getBusinessDate() {
        return businessDate;
    }

    public UUID getCartId() {
        return cartId;
    }

    public String getCartName() {
        return cartName;
    }

    public String getLocationName() {
        return locationName;
    }

    public UUID getScheduleId() {
        return scheduleId;
    }

    public String getSlotName() {
        return slotName;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public String getStatus() {
        return status;
    }

    public BigDecimal getOpeningAmount() {
        return openingAmount;
    }

    public BigDecimal getAppCashAmount() {
        return appCashAmount;
    }

    public Long getAppCashOrders() {
        return appCashOrders;
    }

    public BigDecimal getDirectSalesAmount() {
        return directSalesAmount;
    }

    public BigDecimal getRegisteredSalesAmount() {
        return registeredSalesAmount;
    }

    public BigDecimal getExpectedAmount() {
        return expectedAmount;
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

    public String getOpenedByName() {
        return openedByName;
    }

    public OffsetDateTime getOpenedAt() {
        return openedAt;
    }

    public String getClosedByName() {
        return closedByName;
    }

    public OffsetDateTime getClosedAt() {
        return closedAt;
    }
}
