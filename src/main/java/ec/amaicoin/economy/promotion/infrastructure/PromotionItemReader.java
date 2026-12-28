package ec.amaicoin.economy.promotion.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Los productos de una promoción con lo que se ha vendido de cada uno, para el administrador. */
@Component
public class PromotionItemReader {

    private static final String CONSULTA = """
            SELECT p.id AS product_id, p.name AS product_name, p.price AS list_price, pp.coin_price,
                   pp.max_units_per_user, pp.max_units_total,
                   (SELECT COALESCE(SUM(oi.quantity), 0) FROM order_items oi JOIN orders o ON o.id = oi.order_id
                     WHERE oi.promotion_id = pp.promotion_id AND oi.product_id = pp.product_id
                       AND o.status NOT IN ('CANCELLED', 'ABANDONED')) AS units_sold
              FROM promotion_products pp JOIN products p ON p.id = pp.product_id
             WHERE pp.promotion_id = ?
             ORDER BY p.name""";

    private final JdbcTemplate jdbc;

    public PromotionItemReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<PromotionItem> findByPromotion(UUID promotionId) {
        return jdbc.query(CONSULTA, DataClassRowMapper.newInstance(PromotionItem.class), promotionId);
    }
}
