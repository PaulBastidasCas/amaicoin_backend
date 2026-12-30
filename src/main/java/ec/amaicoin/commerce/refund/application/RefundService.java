package ec.amaicoin.commerce.refund.application;

import ec.amaicoin.db.api.commerce.CommerceDb;
import ec.amaicoin.db.api.commerce.OrderTicketRow;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.enums.RefundMethod;
import ec.amaicoin.domain.repository.commerce.AdminPendingRefundsRepository;
import ec.amaicoin.web.support.PageResponse;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Las devoluciones (RF-PAG-03). El administrador devuelve el dinero por fuera, en DeUna o en efectivo, y aquí queda
 * registrado con su referencia. Lo pagado con TiendaCoin lo devuelve la base sola.
 */
@Service
@DbRetry
@Transactional
public class RefundService {

    private final CommerceDb db;
    private final AdminPendingRefundsRepository pendientes;

    public RefundService(CommerceDb db, AdminPendingRefundsRepository pendientes) {
        this.db = db;
        this.pendientes = pendientes;
    }

    /** De la más antigua a la más nueva. */
    @Transactional(readOnly = true)
    public PageResponse<PendingRefund> pending(Pageable pagina) {
        return PageResponse.of(pendientes.findAllByOrderByClosedAt(pagina), PendingRefund::of);
    }

    /** @param referencia el número de transacción o el del recibo; una vez registrada, no se cambia */
    public OrderTicketRow register(UUID orderId, RefundMethod metodo, String referencia) {
        return db.registerRefund(orderId, metodo, referencia);
    }

    /**
     * Cierra la revisión porque el dinero nunca llegó.
     *
     * @param falso si el comprobante no era de un pago; puede suspender la transferencia de esa cuenta
     */
    public OrderTicketRow markMissing(UUID orderId, String nota, boolean falso) {
        return db.markPaymentMissing(orderId, nota, falso);
    }
}
