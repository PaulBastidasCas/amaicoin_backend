package ec.amaicoin.commerce.order.application;

import ec.amaicoin.commerce.payment.application.PaymentStrategy;
import ec.amaicoin.commerce.payment.application.PreparedPayment;
import ec.amaicoin.db.error.DbErrorCode;
import ec.amaicoin.domain.enums.PaymentMethod;
import ec.amaicoin.files.ImageFile;
import ec.amaicoin.web.error.ApiException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Confirma un pedido: prepara el pago, lo crea y, si la captura no se usó, la borra. No abre la transacción, porque subir
 * la captura puede tardar varios segundos y retendría una conexión.
 */
@Service
public class CheckoutService {

    private static final Logger log = LoggerFactory.getLogger(CheckoutService.class);

    /** Sin cuenta, quien adivine la clave recibiría el pedido de otro. La base exige lo mismo. */
    private static final int CLAVE_DE_INVITADO = 16;

    private final Map<PaymentMethod, PaymentStrategy> pagos = new EnumMap<>(PaymentMethod.class);
    private final OrderService pedidos;
    private final GuestOrderService invitados;

    public CheckoutService(List<PaymentStrategy> pagos, OrderService pedidos, GuestOrderService invitados) {
        pagos.forEach(pago -> this.pagos.put(pago.method(), pago));
        this.pedidos = pedidos;
        this.invitados = invitados;
    }

    /** @param captura la de la transferencia, o {@code null} si no paga con DeUna */
    public OrderDetail student(UUID userId, NewOrder nuevo, ImageFile captura) {
        return confirmar(nuevo, captura, pago -> pedidos.create(userId, nuevo, pago));
    }

    /** @param captura la de la transferencia, o {@code null} si no la envió */
    public GuestOrder guest(NewOrder nuevo, ImageFile captura) {
        if (nuevo.requestKey().length() < CLAVE_DE_INVITADO) {   // antes de subir la captura, que se perdería
            throw new ApiException(HttpStatus.BAD_REQUEST, "AP007",
                    "La clave del pedido de un invitado debe ser un secreto de 16 caracteres o más");
        }
        if (!invitados.enabled()) {      // no se sube nada: la base lo rechaza o, si es un reintento, devuelve el que ya existía
            return invitados.create(nuevo, PreparedPayment.SIN_CAPTURA).order();
        }
        return confirmar(nuevo, captura, pago -> invitados.create(nuevo, pago));
    }

    private <T> T confirmar(NewOrder nuevo, ImageFile captura, Function<PreparedPayment, Placed<T>> crear) {
        PaymentStrategy forma = pagos.get(nuevo.paymentMethod());
        PreparedPayment pago = forma.prepare(captura);
        Placed<T> creado;
        try {
            creado = crear.apply(pago);
        } catch (RuntimeException ex) {
            if (noSeCreo(ex)) {
                forma.discard(pago);
            } else if (pago.receiptUrl() != null) {
                log.warn("No se sabe si el pedido {} quedó con su captura: {}", nuevo.requestKey(), pago.receiptUrl());
            }
            throw ex;
        }
        if (!Objects.equals(creado.receiptUrl(), pago.receiptUrl())) {
            forma.discard(pago);                        // era un reintento: el pedido ya tenía su captura
        }
        return creado.order();
    }

    /** Si se cortó la conexión no se sabe si el pedido quedó: borrar su captura lo dejaría sin comprobante. */
    private static boolean noSeCreo(RuntimeException error) {
        DbErrorCode codigo = DbErrorCode.of(error);
        return codigo != DbErrorCode.UNEXPECTED && codigo != DbErrorCode.UNAVAILABLE;
    }
}
