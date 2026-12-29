package ec.amaicoin.commerce.order.application;

import ec.amaicoin.domain.enums.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Un pedido por confirmar. {@code requestKey} la genera la PWA una vez por intento: repetirla devuelve el mismo pedido y
 * no cobra dos veces. La de un invitado tiene 16 caracteres o más. El turno sobra solo si todo es digital y se paga con
 * TiendaCoin o por transferencia.
 */
public record NewOrder(
        @NotNull PaymentMethod paymentMethod,
        @NotEmpty @Size(max = 30) List<@NotNull @Valid OrderLine> items,
        @NotNull @Pattern(regexp = "[A-Za-z0-9_.:-]{8,80}") String requestKey,
        UUID scheduleId,
        LocalDate serviceDate) {
}
