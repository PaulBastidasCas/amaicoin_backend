package ec.amaicoin.commerce.report.application;

import ec.amaicoin.commerce.report.infrastructure.ProductSales;
import ec.amaicoin.commerce.report.infrastructure.ProductSalesReader;
import ec.amaicoin.commerce.report.infrastructure.StatusChange;
import ec.amaicoin.commerce.report.infrastructure.StatusHistoryReader;
import ec.amaicoin.db.api.DbApi;
import ec.amaicoin.domain.repository.commerce.AdminOrdersAuditRepository;
import ec.amaicoin.domain.repository.commerce.AdminRealRevenueRepository;
import ec.amaicoin.domain.view.commerce.RealRevenueRow;
import ec.amaicoin.web.support.DateRange;
import ec.amaicoin.web.support.PageResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los reportes de ventas (RF-FIN-01 y RF-FIN-02), siempre con un rango de fechas en hora de Ecuador. */
@Service
@Transactional(readOnly = true)
public class SalesReportService {

    private final DbApi db;
    private final AdminOrdersAuditRepository auditoria;
    private final AdminRealRevenueRepository ingresos;
    private final StatusHistoryReader historial;
    private final ProductSalesReader productos;

    public SalesReportService(DbApi db, AdminOrdersAuditRepository auditoria, AdminRealRevenueRepository ingresos,
            StatusHistoryReader historial, ProductSalesReader productos) {
        this.db = db;
        this.auditoria = auditoria;
        this.ingresos = ingresos;
        this.historial = historial;
        this.productos = productos;
    }

    /** Los pedidos hechos en esas fechas, del último al primero. */
    public PageResponse<OrderAudit> orders(LocalDate desde, LocalDate hasta, Pageable pagina) {
        DateRange dias = DateRange.of(desde, hasta, db.today());
        return PageResponse.of(auditoria.findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDescOrderIdDesc(
                db.midnight(dias.from()), db.midnight(dias.to().plusDays(1)), pagina), OrderAudit::of);
    }

    public List<StatusChange> history(UUID orderId) {
        return historial.findByOrder(orderId);
    }

    /**
     * Lo entregado, por día, carrito y forma de pago. {@code realRevenue} solo cuenta el dinero; lo pagado con TiendaCoin
     * aparece en {@code goodsRevenue}, a su equivalencia en dólares.
     */
    public List<RealRevenueRow> revenue(LocalDate desde, LocalDate hasta) {
        DateRange dias = DateRange.of(desde, hasta, db.today());
        return ingresos.findBetween(dias.from(), dias.to());
    }

    public List<ProductSales> products(int dias) {
        return productos.findLastDays(dias);
    }
}
