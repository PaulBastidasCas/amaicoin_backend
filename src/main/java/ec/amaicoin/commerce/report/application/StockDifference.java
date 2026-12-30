package ec.amaicoin.commerce.report.application;

import ec.amaicoin.domain.view.commerce.AdminStockCountsView;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Un producto que no cuadró al cerrar una caja. Con {@code difference} negativa falta: se vendió sin registrar, se dañó o se contó mal;
 * {@code differenceAmount} es cuánto dinero representa. {@code stockNow} es lo disponible hoy: si hay que corregirlo, con un movimiento
 * {@code ADJUSTMENT} o {@code SHRINKAGE}.
 */
public record StockDifference(UUID cashSessionId, LocalDate businessDate, UUID cartId, String cartName, String locationName,
        String slotName, UUID productId, String productName, int expectedUnits, int countedUnits, int difference,
        BigDecimal differenceAmount, int stockNow, String countedByName, OffsetDateTime countedAt) {

    static StockDifference of(AdminStockCountsView v) {
        return new StockDifference(v.getCashSessionId(), v.getBusinessDate(), v.getCartId(), v.getCartName(),
                v.getLocationName(), v.getSlotName(), v.getProductId(), v.getProductName(), v.getExpectedUnits(),
                v.getCountedUnits(), v.getDifference(), v.getDifferenceAmount(), v.getStockNow(), v.getCountedByName(),
                v.getCountedAt());
    }
}
