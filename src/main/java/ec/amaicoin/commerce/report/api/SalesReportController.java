package ec.amaicoin.commerce.report.api;

import ec.amaicoin.commerce.report.application.OrderAudit;
import ec.amaicoin.commerce.report.application.SalesReportService;
import ec.amaicoin.commerce.report.application.StockDifference;
import ec.amaicoin.commerce.report.infrastructure.ProductSales;
import ec.amaicoin.commerce.report.infrastructure.StatusChange;
import ec.amaicoin.domain.view.commerce.RealRevenueRow;
import ec.amaicoin.web.support.PageResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Las fechas van como 2026-12-31, incluidas las dos. Sin ellas, son los últimos 30 días. */
@RestController
@RequestMapping("/api/admin/reports/sales")
public class SalesReportController {

    private static final int MAX_DIAS = 366;

    private final SalesReportService ventas;

    public SalesReportController(SalesReportService ventas) {
        this.ventas = ventas;
    }

    /** @param customerId solo los de ese estudiante */
    @GetMapping("/orders")
    public PageResponse<OrderAudit> orders(@RequestParam(required = false) UUID customerId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return ventas.orders(customerId, from, to, PageResponse.request(page, size));
    }

    /** Por el código que dicta el cliente, como ORD-57. */
    @GetMapping("/orders/by-code/{code}")
    public OrderAudit order(@PathVariable String code) {
        return ventas.order(code);
    }

    @GetMapping("/orders/{id}/history")
    public List<StatusChange> history(@PathVariable UUID id) {
        return ventas.history(id);
    }

    @GetMapping("/revenue")
    public List<RealRevenueRow> revenue(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ventas.revenue(from, to);
    }

    /** Los productos que faltaron o sobraron al cerrar cada caja, con quién los contó. */
    @GetMapping("/stock-differences")
    public PageResponse<StockDifference> stockDifferences(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return ventas.stockDifferences(from, to, PageResponse.request(page, size));
    }

    /** De los últimos días. Fuera de rango usa el valor permitido más cercano. */
    @GetMapping("/products")
    public List<ProductSales> products(@RequestParam(defaultValue = "30") int days) {
        return ventas.products(Math.clamp(days, 1, MAX_DIAS));
    }
}
