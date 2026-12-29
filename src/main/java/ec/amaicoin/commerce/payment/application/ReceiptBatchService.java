package ec.amaicoin.commerce.payment.application;

import ec.amaicoin.db.error.DbErrorCode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * Rechaza varios comprobantes de una vez, por si alguien aparta stock con capturas inventadas (RF-PAG-01). No abre una
 * transacción: cada uno va en la suya, así uno que falla no deshace los demás ni retiene el stock de todos.
 */
@Service
public class ReceiptBatchService {

    /** {@code code}: por qué no se rechazó, como AP001 si ya no estaba por validar. */
    public record SkippedReceipt(UUID orderId, String code) {
    }

    public record RejectedReceipts(List<UUID> rejected, List<SkippedReceipt> skipped) {
    }

    private final ReceiptService comprobantes;

    public ReceiptBatchService(ReceiptService comprobantes) {
        this.comprobantes = comprobantes;
    }

    /** @param falso si cuentan como comprobantes falsos; una foto borrosa o equivocada, no */
    public RejectedReceipts reject(List<UUID> pedidos, boolean falso) {
        List<UUID> rechazados = new ArrayList<>();
        List<SkippedReceipt> omitidos = new ArrayList<>();
        for (UUID pedido : new LinkedHashSet<>(pedidos)) {
            try {
                comprobantes.reject(pedido, falso);
                rechazados.add(pedido);
            } catch (DataAccessException ex) {
                DbErrorCode codigo = DbErrorCode.of(ex);
                if (!codigo.isBusinessRule()) {
                    throw ex;                           // la base no responde: los que faltan tampoco pasarían
                }
                omitidos.add(new SkippedReceipt(pedido, codigo.name()));
            }
        }
        return new RejectedReceipts(rechazados, omitidos);
    }
}
