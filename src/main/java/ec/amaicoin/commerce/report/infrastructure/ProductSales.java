package ec.amaicoin.commerce.report.infrastructure;

import ec.amaicoin.domain.enums.ProductType;
import java.math.BigDecimal;

/** Lo vendido de un producto, por la app y sin ella. Sin costo registrado, no hay margen. */
public record ProductSales(String productName, ProductType productType, long appUnits, long directUnits,
        BigDecimal revenueUsd, BigDecimal costUsd, BigDecimal marginUsd) {
}
