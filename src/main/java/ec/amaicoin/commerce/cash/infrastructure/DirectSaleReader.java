package ec.amaicoin.commerce.cash.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Las ventas directas de una caja y lo que se puede vender en ella. La RLS oculta las cajas de otros carritos. */
@Component
public class DirectSaleReader {

    private static final String VENTAS = """
            SELECT d.id, d.product_id, p.name AS product_name, d.quantity, d.unit_price, d.line_total, d.created_at,
                   d.voided_at, d.void_note
              FROM direct_sales d JOIN products p ON p.id = d.product_id
             WHERE d.cash_session_id = ?""";

    /** Las mismas condiciones de fn_register_direct_sale, que es la que decide. */
    private static final String VENDIBLES = """
            SELECT p.id AS product_id, p.name AS product_name, p.image_url, p.price, ci.stock
              FROM cash_sessions cs
              JOIN cart_inventory ci ON ci.cart_id = cs.cart_id
              JOIN products p ON p.id = ci.product_id
             WHERE cs.id = ? AND p.type = 'PHYSICAL' AND p.is_active
               AND NOT (p.is_exclusive OR p.is_special OR p.requires_promotion OR p.members_only)
             ORDER BY p.name""";

    private final JdbcTemplate jdbc;

    public DirectSaleReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<DirectSaleRow> findBySession(UUID sessionId) {
        return jdbc.query(VENTAS + " ORDER BY d.created_at DESC, p.name",
                DataClassRowMapper.newInstance(DirectSaleRow.class), sessionId);
    }

    /** Los productos de una sola venta. */
    public List<DirectSaleRow> findByRequest(UUID sessionId, String requestKey) {
        return jdbc.query(VENTAS + " AND d.request_key = ? ORDER BY p.name",
                DataClassRowMapper.newInstance(DirectSaleRow.class), sessionId, requestKey);
    }

    public List<SellableProduct> findSellable(UUID sessionId) {
        return jdbc.query(VENDIBLES, DataClassRowMapper.newInstance(SellableProduct.class), sessionId);
    }
}
