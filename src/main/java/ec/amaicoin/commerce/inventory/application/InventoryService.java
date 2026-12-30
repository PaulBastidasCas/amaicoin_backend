package ec.amaicoin.commerce.inventory.application;

import ec.amaicoin.db.api.commerce.CommerceDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.commerce.CartInventory;
import ec.amaicoin.domain.entity.commerce.InventoryMovement;
import ec.amaicoin.domain.repository.commerce.CartInventoryRepository;
import ec.amaicoin.domain.repository.commerce.InventoryMovementRepository;
import ec.amaicoin.domain.repository.commerce.InventoryStatusRepository;
import ec.amaicoin.domain.view.commerce.InventoryStatusRow;
import ec.amaicoin.web.support.PageResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** El inventario de cada carrito (RF-INV-01). El stock nunca se escribe: cambia solo con movimientos. */
@Service
@DbRetry
@Transactional
public class InventoryService {

    private final CommerceDb db;
    private final InventoryStatusRepository existencias;
    private final CartInventoryRepository inventario;
    private final InventoryMovementRepository movimientos;

    public InventoryService(CommerceDb db, InventoryStatusRepository existencias, CartInventoryRepository inventario,
            InventoryMovementRepository movimientos) {
        this.db = db;
        this.existencias = existencias;
        this.inventario = inventario;
        this.movimientos = movimientos;
    }

    @Transactional(readOnly = true)
    public List<InventoryStatusRow> status(UUID cartId) {
        return existencias.findByCart(cartId);
    }

    /** Lo que llegó a su mínimo, en todos los carritos. */
    @Transactional(readOnly = true)
    public List<InventoryStatusRow> alerts() {
        return existencias.findNeedingRestock();
    }

    /** @param productId solo los de ese producto; sin él, los de todo el carrito */
    @Transactional(readOnly = true)
    public PageResponse<MovementSummary> movements(UUID cartId, UUID productId, Pageable pagina) {
        Slice<InventoryMovement> encontrados = productId == null
                ? movimientos.findByCartIdOrderByIdDesc(cartId, pagina)
                : movimientos.findByCartIdAndProductIdOrderByIdDesc(cartId, productId, pagina);
        return PageResponse.of(encontrados, MovementSummary::of);
    }

    /** Aplica un movimiento y devuelve cuánto queda. La primera reposición agrega el producto al carrito. */
    public int adjust(StockChange cambio) {
        return db.adjustInventory(cambio.cartId(), cambio.productId(), cambio.delta(), cambio.reason(), cambio.note(),
                cambio.requestKey());
    }

    /** Con cuántas unidades avisar que hay que reponer. Si el producto no estaba en el carrito, lo agrega sin stock. */
    public void setMinimum(UUID cartId, UUID productId, int minimo) {
        CartInventory fila = inventario.findByCartIdAndProductId(cartId, productId)
                .orElseGet(() -> new CartInventory(cartId, productId, minimo));
        fila.setMinStock(minimo);
        inventario.save(fila);
    }
}
