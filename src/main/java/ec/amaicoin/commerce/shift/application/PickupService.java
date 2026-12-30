package ec.amaicoin.commerce.shift.application;

import ec.amaicoin.db.api.commerce.CommerceDb;
import ec.amaicoin.db.api.commerce.OrderTicketRow;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.repository.commerce.AdminUnclaimedOrdersRepository;
import ec.amaicoin.web.support.PageResponse;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lo pagado y no retirado: el administrador amplía el plazo, o anula el pedido con UNCLAIMED y devuelve el dinero. */
@Service
@DbRetry
@Transactional
public class PickupService {

    private final CommerceDb db;
    private final AdminUnclaimedOrdersRepository vencidos;

    public PickupService(CommerceDb db, AdminUnclaimedOrdersRepository vencidos) {
        this.db = db;
        this.vencidos = vencidos;
    }

    @Transactional(readOnly = true)
    public PageResponse<UnclaimedOrder> unclaimed(Pageable pagina) {
        return PageResponse.of(vencidos.findAllByOrderByPickupUntil(pagina), UnclaimedOrder::of);
    }

    /** Guarda el pedido hasta el último turno de ese día. Nunca acorta el plazo. */
    public OrderTicketRow extend(UUID orderId, LocalDate dia, String nota) {
        return db.extendPickup(orderId, dia, nota);
    }
}
