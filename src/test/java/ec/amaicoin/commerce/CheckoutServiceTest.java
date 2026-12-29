package ec.amaicoin.commerce;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.amaicoin.commerce.order.application.CheckoutService;
import ec.amaicoin.commerce.order.application.NewOrder;
import ec.amaicoin.domain.enums.PaymentMethod;
import ec.amaicoin.web.error.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** RF-PED-02: la clave de un invitado es su único secreto, así que una corta se rechaza. */
class CheckoutServiceTest {

    /** Sin ninguna forma de pago registrada: si intentara preparar la captura, fallaría con otro error. */
    @Test
    void unaClaveCortaDeInvitadoSeRechazaAntesDeSubirLaCaptura() {
        CheckoutService caja = new CheckoutService(List.of(), null, null);
        NewOrder pedido = new NewOrder(PaymentMethod.DEUNA, List.of(), "corta-123456789", null, null);
        assertThatThrownBy(() -> caja.guest(pedido, null)).isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("code", "AP007");
    }
}
