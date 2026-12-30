package ec.amaicoin.commerce.report.application;

import ec.amaicoin.commerce.report.infrastructure.ProductSales;
import ec.amaicoin.commerce.report.infrastructure.ProductSalesReader;
import ec.amaicoin.commerce.report.infrastructure.StatusChange;
import ec.amaicoin.commerce.report.infrastructure.StatusHistoryReader;
import ec.amaicoin.db.api.CommonDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.repository.commerce.AdminOrdersAuditRepository;
import ec.amaicoin.domain.repository.commerce.AdminRealRevenueRepository;
import ec.amaicoin.domain.repository.commerce.AdminStockCountsRepository;
import ec.amaicoin.domain.view.commerce.RealRevenueRow;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.DateRange;
import ec.amaicoin.web.support.PageResponse;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los reportes de ventas (RF-FIN-01 y RF-FIN-02), siempre con un rango de fechas en hora de Ecuador. */
@Service
@DbRetry
@Transactional(readOnly = true)
public class SalesReportService {

    private final CommonDb db;
    private final AdminOrdersAuditRepository auditoria;
    private final AdminRealRevenueRepository ingresos;
    private final StatusHistoryReader historial;
    private final ProductSalesReader productos;
    private final AdminStockCountsRepository conteos;

    public SalesReportService(CommonDb db, AdminOrdersAuditRepository auditoria, AdminRealRevenueRepository ingresos,
            StatusHistoryReader historial, ProductSalesReader productos,
            AdminStockCountsRepository conteos) {
        this.db = db;
        this.auditoria = auditoria;
        this.ingresos = ingresos;
        this.historial = historial;
        this.productos = productos;
        this.conteos = conteos;
    }

    /**
     * Los pedidos hechos en esas fechas, del último al primero.
     *
     * @param cliente solo los de ese estudiante; sin él, los de todos
     */
    public PageResponse<OrderAudit> orders(UUID cliente, LocalDate desde, LocalDate hasta, Pageable pagina) {
        DateRange dias = DateRange.of(desde, hasta, db.today());
        OffsetDateTime inicio = db.midnight(dias.from());
        OffsetDateTime fin = db.midnight(dias.to().plusDays(1));
        return PageResponse.of(cliente != null ? auditoria.findByCustomer(cliente, inicio, fin, pagina)
                : auditoria.findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDescOrderIdDesc(inicio, fin,
                        pagina), OrderAudit::of);
    }

    /** @param codigo el que dicta el cliente, como ORD-57, de cualquier fecha */
    public OrderAudit order(String codigo) {
        return auditoria.findByOrderCode(codigo.strip().toUpperCase(Locale.ROOT)).map(OrderAudit::of).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Ningún pedido tiene ese código"));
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

    /** Los productos que no cuadraron al cerrar una caja en esas fechas, y quién los contó (RF-TUR-02.11). */
    public PageResponse<StockDifference> stockDifferences(LocalDate desde, LocalDate hasta, Pageable pagina) {
        DateRange dias = DateRange.of(desde, hasta, db.today());
        return PageResponse.of(conteos.findDifferences(db.midnight(dias.from()), db.midnight(dias.to().plusDays(1)), pagina),
                StockDifference::of);
    }

    public List<ProductSales> products(int dias) {
        return productos.findLastDays(dias);
    }
}
