package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.view.commerce.InventoryStatusRow;
import ec.amaicoin.domain.view.commerce.InventoryStatusView;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface InventoryStatusRepository extends Repository<InventoryStatusView, UUID> {

    @Query("""
            select new ec.amaicoin.domain.view.commerce.InventoryStatusRow(
                   v.cartId, v.cartName, v.productId, v.productName, v.stock, v.minStock,
                   v.needsRestock, v.updatedAt)
              from InventoryStatusView v
             where v.cartId = :cartId
             order by v.productName""")
    List<InventoryStatusRow> findByCart(UUID cartId);

    @Query("""
            select new ec.amaicoin.domain.view.commerce.InventoryStatusRow(
                   v.cartId, v.cartName, v.productId, v.productName, v.stock, v.minStock,
                   v.needsRestock, v.updatedAt)
              from InventoryStatusView v
             where v.needsRestock = true
             order by v.cartName, v.productName""")
    List<InventoryStatusRow> findNeedingRestock();
}
