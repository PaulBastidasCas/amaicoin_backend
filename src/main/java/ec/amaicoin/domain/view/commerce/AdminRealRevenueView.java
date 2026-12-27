package ec.amaicoin.domain.view.commerce;

import ec.amaicoin.domain.enums.PaymentMethod;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * ADMIN: ventas entregadas por día, carrito y método; {@code real_revenue} = dinero cobrado.
 * <p>La vista no tiene una clave de una columna y el identificador es nominal: leída como entidad, Hibernate
 * repetiría filas. Se lee como {@link RealRevenueRow}.
 */
@Entity
@Immutable
@Table(name = "vw_admin_real_revenue")
public class AdminRealRevenueView {

    @Id
    @Column(name = "business_date")
    private LocalDate businessDate;

    @Column(name = "cart_id")
    private UUID cartId;

    @Column(name = "cart_name")
    private String cartName;

    @Column(name = "location_name")
    private String locationName;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "payment_method")
    private PaymentMethod paymentMethod;

    @Column(name = "total_orders_delivered")
    private Long totalOrdersDelivered;

    @Column(name = "goods_revenue")
    private BigDecimal goodsRevenue;

    @Column(name = "real_revenue")
    private BigDecimal realRevenue;

    /** Lo usa Hibernate. */
    protected AdminRealRevenueView() {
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

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public Long getTotalOrdersDelivered() {
        return totalOrdersDelivered;
    }

    public BigDecimal getGoodsRevenue() {
        return goodsRevenue;
    }

    public BigDecimal getRealRevenue() {
        return realRevenue;
    }
}
